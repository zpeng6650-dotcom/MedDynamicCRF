package com.medcrf.module1_template.service;

import com.medcrf.common.BusinessException;
import com.medcrf.config.MongoIndexAndSeedInitializer;
import com.medcrf.module1_template.model.*;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;

/**
 * 【成员1】动态表单元数据与 Schema 版本演进核心服务。
 * 严格遵循单节点 MongoDB 原子性红线：不使用 @Transactional，全部写操作均采用单文档原子更新。
 */
@Service
public class FormTemplateService {

    private static final Pattern CODE_PATTERN = Pattern.compile("^[A-Za-z][A-Za-z0-9_]{1,48}$");
    private static final Pattern FIELD_KEY_PATTERN = Pattern.compile("^[a-zA-Z][a-zA-Z0-9_]{0,48}$");
    private static final Set<String> VALID_FIELD_TYPES = Set.of(
            "TEXT", "TEXTAREA", "NUMBER", "DATE", "RADIO", "CHECKBOX", "SELECT", "COMPUTED"
    );

    private final MongoTemplate mongoTemplate;
    private final MongoIndexAndSeedInitializer seedInitializer;

    public FormTemplateService(MongoTemplate mongoTemplate, MongoIndexAndSeedInitializer seedInitializer) {
        this.mongoTemplate = mongoTemplate;
        this.seedInitializer = seedInitializer;
    }

    /**
     * 查询所有表单模板（按创建时间升序）。
     */
    public List<FormTemplate> listTemplates() {
        Query query = new Query().with(Sort.by(Sort.Direction.ASC, "createdAt"));
        return mongoTemplate.find(query, FormTemplate.class);
    }

    /**
     * 按模板编码获取单个完整模板定义。
     */
    public FormTemplate getByCode(String templateCode) {
        Query query = Query.query(Criteria.where("templateCode").is(templateCode));
        FormTemplate template = mongoTemplate.findOne(query, FormTemplate.class);
        if (template == null) {
            throw new BusinessException(404, "未找到表单模板：" + templateCode);
        }
        return template;
    }

    /**
     * 创建全新的自定义表单模板。
     */
    public FormTemplate createTemplate(FormTemplate req) {
        if (req == null) {
            throw new BusinessException("模板内容不能为空");
        }
        String code = req.getTemplateCode() == null ? "" : req.getTemplateCode().trim();
        if (!CODE_PATTERN.matcher(code).matches()) {
            throw new BusinessException("模板编码必须以字母开头，仅含字母、数字或下划线（2~49位）");
        }
        if (req.getName() == null || req.getName().isBlank()) {
            throw new BusinessException("模板名称不能为空");
        }
        if (mongoTemplate.exists(Query.query(Criteria.where("templateCode").is(code)), FormTemplate.class)) {
            throw new BusinessException("模板编码已存在：" + code);
        }

        Instant now = Instant.now();
        req.setId(null);
        req.setTemplateCode(code);
        req.setName(req.getName().trim());
        req.setCategory(req.getCategory() == null || req.getCategory().isBlank() ? "自定义临床表单" : req.getCategory().trim());
        req.setCurrentVersion(1);
        req.setCreatedAt(now);
        req.setUpdatedAt(now);

        if (req.getSections() == null || req.getSections().isEmpty()) {
            req.setSections(Collections.singletonList(new SectionDef("basic", "基础采集信息", 1)));
        }
        String defaultSectionKey = req.getSections().get(0).getSectionKey();

        Set<String> seenKeys = new HashSet<>();
        int ord = 10;
        if (req.getFields() != null) {
            for (FieldDef f : req.getFields()) {
                normalizeAndValidateField(f, defaultSectionKey, 1, ord);
                if (!seenKeys.add(f.getFieldKey())) {
                    throw new BusinessException("模板字段编码重复：" + f.getFieldKey());
                }
                ord += 10;
            }
        }
        if (req.getAlertRules() != null) {
            for (AlertRuleDef alert : req.getAlertRules()) {
                if (alert.getRuleId() == null || alert.getRuleId().isBlank()) {
                    alert.setRuleId("ALERT_" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
                }
            }
        }
        return mongoTemplate.insert(req);
    }

    /**
     * 在线动态追加新数据项：通过 MongoDB findAndModify 单文档原子执行 $push + $inc。
     * 无需任何表结构迁移（ALTER），前期 v1 历史病例原样保留且互不影响。
     */
    public FormTemplate appendField(String templateCode, FieldDef newField) {
        FormTemplate existing = getByCode(templateCode);
        if (newField == null) {
            throw new BusinessException("追加字段定义不能为空");
        }
        String key = newField.getFieldKey() == null ? "" : newField.getFieldKey().trim();
        boolean duplicate = existing.getFields().stream()
                .anyMatch(f -> key.equals(f.getFieldKey()));
        if (duplicate) {
            throw new BusinessException("字段编码已存在，无法重复追加：" + key);
        }

        int nextVersion = (existing.getCurrentVersion() == null ? 1 : existing.getCurrentVersion()) + 1;
        String defaultSection = existing.getSections().isEmpty() ? "basic" : existing.getSections().get(0).getSectionKey();
        int maxOrder = existing.getFields().stream()
                .map(FieldDef::getOrder)
                .filter(Objects::nonNull)
                .max(Integer::compareTo)
                .orElse(0);

        normalizeAndValidateField(newField, defaultSection, nextVersion, maxOrder + 10);

        Query query = Query.query(Criteria.where("templateCode").is(templateCode));
        Update update = new Update()
                .push("fields", newField)
                .inc("currentVersion", 1)
                .set("updatedAt", Instant.now());
        FindAndModifyOptions options = FindAndModifyOptions.options().returnNew(true);
        FormTemplate updated = mongoTemplate.findAndModify(query, update, options, FormTemplate.class);
        if (updated == null) {
            throw new BusinessException(404, "模板更新失败，未找到：" + templateCode);
        }
        return updated;
    }

    /**
     * 修改指定字段的数据域范围、必填项或关联关系（单文档原子更新并递增版本号）。
     */
    public FormTemplate updateField(String templateCode, String fieldKey, FieldDef patch) {
        FormTemplate existing = getByCode(templateCode);
        List<FieldDef> fields = new ArrayList<>(existing.getFields());
        int idx = -1;
        for (int i = 0; i < fields.size(); i++) {
            if (fieldKey.equals(fields.get(i).getFieldKey())) {
                idx = i;
                break;
            }
        }
        if (idx < 0) {
            throw new BusinessException(404, "模板[" + templateCode + "]中未找到字段：" + fieldKey);
        }

        FieldDef target = fields.get(idx);
        if (patch.getLabel() != null && !patch.getLabel().isBlank()) {
            target.setLabel(patch.getLabel().trim());
        }
        if (patch.getSectionKey() != null && !patch.getSectionKey().isBlank()) {
            target.setSectionKey(patch.getSectionKey().trim());
        }
        if (patch.getFieldType() != null && !patch.getFieldType().isBlank()) {
            String type = patch.getFieldType().trim().toUpperCase();
            if (!VALID_FIELD_TYPES.contains(type)) {
                throw new BusinessException("不支持的字段类型：" + type);
            }
            target.setFieldType(type);
        }
        if (patch.getRequired() != null) {
            target.setRequired(patch.getRequired());
        }
        if (patch.getPlaceholder() != null) {
            target.setPlaceholder(patch.getPlaceholder());
        }
        if (patch.getOrder() != null) {
            target.setOrder(patch.getOrder());
        }
        if (patch.getActive() != null) {
            target.setActive(patch.getActive());
        }
        if (patch.getDomain() != null) {
            validateDomain(target.getFieldType(), patch.getDomain());
            target.setDomain(patch.getDomain());
        }
        if (patch.getRelation() != null) {
            target.setRelation(patch.getRelation());
        }

        Query query = Query.query(Criteria.where("templateCode").is(templateCode));
        Update update = new Update()
                .set("fields", fields)
                .inc("currentVersion", 1)
                .set("updatedAt", Instant.now());
        return mongoTemplate.findAndModify(query, update, FindAndModifyOptions.options().returnNew(true), FormTemplate.class);
    }

    /**
     * 软停用字段（绝不物理删除，保障历史病例列字典可读），单文档原子更新。
     */
    public FormTemplate softDisableField(String templateCode, String fieldKey) {
        FormTemplate existing = getByCode(templateCode);
        boolean found = existing.getFields().stream().anyMatch(f -> fieldKey.equals(f.getFieldKey()));
        if (!found) {
            throw new BusinessException(404, "模板[" + templateCode + "]中未找到字段：" + fieldKey);
        }

        Query query = Query.query(Criteria.where("templateCode").is(templateCode).and("fields.fieldKey").is(fieldKey));
        Update update = new Update()
                .set("fields.$.active", false)
                .inc("currentVersion", 1)
                .set("updatedAt", Instant.now());
        return mongoTemplate.findAndModify(query, update, FindAndModifyOptions.options().returnNew(true), FormTemplate.class);
    }

    /**
     * 新增跨指标临床异常预警规则（单文档原子 $push + $inc）。
     */
    public FormTemplate addAlertRule(String templateCode, AlertRuleDef rule) {
        getByCode(templateCode);
        if (rule == null || rule.getTitle() == null || rule.getTitle().isBlank()) {
            throw new BusinessException("预警规则标题不能为空");
        }
        if (rule.getConditions() == null || rule.getConditions().isEmpty()) {
            throw new BusinessException("预警规则至少需要一条触发条件");
        }
        if (rule.getRuleId() == null || rule.getRuleId().isBlank()) {
            rule.setRuleId("ALERT_" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        }
        if (rule.getLevel() == null || rule.getLevel().isBlank()) {
            rule.setLevel("WARNING");
        }
        if (rule.getLogic() == null || rule.getLogic().isBlank()) {
            rule.setLogic("AND");
        }
        if (rule.getMessage() == null || rule.getMessage().isBlank()) {
            rule.setMessage("触发临床风险预警：" + rule.getTitle());
        }

        Query query = Query.query(Criteria.where("templateCode").is(templateCode));
        Update update = new Update()
                .push("alertRules", rule)
                .inc("currentVersion", 1)
                .set("updatedAt", Instant.now());
        return mongoTemplate.findAndModify(query, update, FindAndModifyOptions.options().returnNew(true), FormTemplate.class);
    }

    /**
     * 一键恢复演示初始种子数据（双模板 + 10 条种子病例）。
     */
    public Map<String, Object> resetDemoData() {
        return seedInitializer.resetDemoData();
    }

    private void normalizeAndValidateField(FieldDef f, String defaultSection, int version, int defaultOrder) {
        String key = f.getFieldKey() == null ? "" : f.getFieldKey().trim();
        if (!FIELD_KEY_PATTERN.matcher(key).matches()) {
            throw new BusinessException("字段编码[" + key + "]不合法：需以英文字母开头，仅含字母、数字或下划线");
        }
        if (f.getLabel() == null || f.getLabel().isBlank()) {
            throw new BusinessException("字段中文名称不能为空：" + key);
        }
        String type = f.getFieldType() == null ? "TEXT" : f.getFieldType().trim().toUpperCase();
        if (!VALID_FIELD_TYPES.contains(type)) {
            throw new BusinessException("不支持的字段类型：" + type);
        }

        f.setFieldKey(key);
        f.setLabel(f.getLabel().trim());
        f.setFieldType(type);
        f.setSectionKey(f.getSectionKey() == null || f.getSectionKey().isBlank() ? defaultSection : f.getSectionKey().trim());
        if (f.getRequired() == null) {
            f.setRequired(Boolean.FALSE);
        }
        if (f.getOrder() == null) {
            f.setOrder(defaultOrder);
        }
        f.setAddedInVersion(version);
        f.setActive(Boolean.TRUE);
        validateDomain(type, f.getDomain());
    }

    private void validateDomain(String fieldType, DomainConstraint domain) {
        if (domain == null) {
            return;
        }
        if (domain.getMin() != null && domain.getMax() != null && domain.getMin() > domain.getMax()) {
            throw new BusinessException("数值数据域下限（min）不能大于上限（max）");
        }
        if (domain.getRegexPattern() != null && !domain.getRegexPattern().isBlank()) {
            try {
                Pattern.compile(domain.getRegexPattern());
            } catch (Exception ex) {
                throw new BusinessException("正则表达式语法无效：" + domain.getRegexPattern());
            }
        }
        if (("RADIO".equals(fieldType) || "CHECKBOX".equals(fieldType) || "SELECT".equals(fieldType))
                && (domain.getOptions() == null || domain.getOptions().isEmpty())) {
            throw new BusinessException("单选/多选/下拉类型字段必须至少配置一个枚举选项");
        }
    }
}

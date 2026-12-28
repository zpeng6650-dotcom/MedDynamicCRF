package com.medcrf.module3_record.service;

import com.medcrf.common.BusinessException;
import com.medcrf.module1_template.model.FieldDef;
import com.medcrf.module1_template.model.FormTemplate;
import com.medcrf.module1_template.service.FormTemplateService;
import com.medcrf.module2_rule.dto.RuleEvaluationResult;
import com.medcrf.module2_rule.service.RuleEvaluationService;
import com.medcrf.module3_record.dto.*;
import com.medcrf.module3_record.model.FormRecord;
import com.mongodb.client.MongoCollection;
import org.bson.Document;
import org.bson.json.JsonMode;
import org.bson.json.JsonWriterSettings;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;

/**
 * 【成员3】动态病例 CRUD、元数据感知类型安全组合查询与 MongoDB explain 索引透视服务。
 */
@Service
public class FormRecordService {

    private static final JsonWriterSettings PRETTY_JSON = JsonWriterSettings.builder()
            .outputMode(JsonMode.RELAXED)
            .indent(true)
            .build();

    private final MongoTemplate mongoTemplate;
    private final FormTemplateService templateService;
    private final RuleEvaluationService ruleEvaluationService;

    public FormRecordService(MongoTemplate mongoTemplate,
                             FormTemplateService templateService,
                             RuleEvaluationService ruleEvaluationService) {
        this.mongoTemplate = mongoTemplate;
        this.templateService = templateService;
        this.ruleEvaluationService = ruleEvaluationService;
    }

    /**
     * 分页组合查询动态病例记录（自动适配新增动态字段及 BSON 类型）。
     */
    public PageResult<FormRecord> queryRecords(DynamicQueryRequest req) {
        if (req == null || req.getTemplateCode() == null || req.getTemplateCode().isBlank()) {
            throw new BusinessException("查询必须指定模板编码 templateCode");
        }
        FormTemplate template = templateService.getByCode(req.getTemplateCode());
        Query query = buildMongoQuery(template, req);

        long total = mongoTemplate.count(query, FormRecord.class);
        int page = (req.getPage() == null || req.getPage() < 1) ? 1 : req.getPage();
        int size = (req.getSize() == null || req.getSize() < 1) ? 10 : Math.min(req.getSize(), 200);

        query.with(Sort.by(Sort.Direction.DESC, "createdAt"))
                .skip((long) (page - 1) * size)
                .limit(size);

        List<FormRecord> items = mongoTemplate.find(query, FormRecord.class);
        return new PageResult<>(page, size, total, items);
    }

    /**
     * 获取单条病例详情并附带 MongoDB 原始 BSON 文档 JSON 视图。
     */
    public Map<String, Object> getRecordDetail(String id) {
        FormRecord record = mongoTemplate.findById(id, FormRecord.class);
        if (record == null) {
            throw new BusinessException(404, "未找到病例记录：" + id);
        }
        Document rawDoc = findRawDocumentById(id);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("record", record);
        result.put("rawBsonJson", rawDoc != null ? rawDoc.toJson(PRETTY_JSON) : "{}");
        return result;
    }

    /**
     * 新增动态病例记录：经规则引擎四步清洗、重算与校验后安全入库。
     */
    public Map<String, Object> createRecord(RecordSaveRequest req) {
        if (req == null || req.getTemplateCode() == null || req.getTemplateCode().isBlank()) {
            throw new BusinessException("必须指定模板编码 templateCode");
        }
        if (req.getSubjectNo() == null || req.getSubjectNo().isBlank()) {
            throw new BusinessException("住院号/受试者编号不能为空");
        }
        if (req.getSubjectName() == null || req.getSubjectName().isBlank()) {
            throw new BusinessException("患者姓名不能为空");
        }

        FormTemplate template = templateService.getByCode(req.getTemplateCode());
        RuleEvaluationResult eval = ruleEvaluationService.evaluate(template, req.getValues());
        if (!eval.isValid()) {
            throw new BusinessException(400, "表单校验未通过：" + String.join("；", eval.getValidationErrors()),
                    eval.getValidationErrors());
        }

        Instant now = Instant.now();
        FormRecord record = new FormRecord();
        record.setTemplateCode(template.getTemplateCode());
        record.setTemplateVersionAtSubmit(template.getCurrentVersion());
        record.setSubjectNo(req.getSubjectNo().trim());
        record.setSubjectName(req.getSubjectName().trim());
        record.setCreatedBy(req.getCreatedBy() == null || req.getCreatedBy().isBlank() ? "临床科研员" : req.getCreatedBy().trim());
        record.setValues(eval.getSanitizedValues());
        record.setTriggeredAlerts(eval.getTriggeredAlertTitles());
        record.setCreatedAt(now);
        record.setUpdatedAt(now);

        FormRecord saved = mongoTemplate.insert(record);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("record", saved);
        out.put("triggeredAlerts", eval.getTriggeredAlerts());
        out.put("computedValues", eval.getComputedValues());
        return out;
    }

    /**
     * 编辑更新动态病例记录，同步刷新触发预警与提交版本号。
     */
    public Map<String, Object> updateRecord(String id, RecordSaveRequest req) {
        FormRecord existing = mongoTemplate.findById(id, FormRecord.class);
        if (existing == null) {
            throw new BusinessException(404, "未找到待更新的病例记录：" + id);
        }
        FormTemplate template = templateService.getByCode(existing.getTemplateCode());
        RuleEvaluationResult eval = ruleEvaluationService.evaluate(template, req.getValues());
        if (!eval.isValid()) {
            throw new BusinessException(400, "表单校验未通过：" + String.join("；", eval.getValidationErrors()),
                    eval.getValidationErrors());
        }

        if (req.getSubjectNo() != null && !req.getSubjectNo().isBlank()) {
            existing.setSubjectNo(req.getSubjectNo().trim());
        }
        if (req.getSubjectName() != null && !req.getSubjectName().isBlank()) {
            existing.setSubjectName(req.getSubjectName().trim());
        }
        existing.setValues(eval.getSanitizedValues());
        existing.setTriggeredAlerts(eval.getTriggeredAlertTitles());
        existing.setTemplateVersionAtSubmit(template.getCurrentVersion());
        existing.setUpdatedAt(Instant.now());

        FormRecord saved = mongoTemplate.save(existing);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("record", saved);
        out.put("triggeredAlerts", eval.getTriggeredAlerts());
        out.put("computedValues", eval.getComputedValues());
        return out;
    }

    /**
     * 删除单条病例记录。
     */
    public void deleteRecord(String id) {
        Query query = Query.query(Criteria.where("_id").is(id));
        long deleted = mongoTemplate.remove(query, FormRecord.class).getDeletedCount();
        if (deleted == 0) {
            throw new BusinessException(404, "未找到待删除的病例记录：" + id);
        }
    }

    /**
     * 对动态组合查询运行 MongoDB explain("executionStats") 透视执行计划，
     * 并附带 v1 老文档 vs 最新版本文档原始 BSON 对照与集合索引清单，供前端可视化演示。
     */
    public Map<String, Object> explainDynamicQuery(DynamicQueryRequest req) {
        if (req == null || req.getTemplateCode() == null || req.getTemplateCode().isBlank()) {
            throw new BusinessException("执行计划透视必须指定模板编码 templateCode");
        }
        FormTemplate template = templateService.getByCode(req.getTemplateCode());
        Query mongoQuery = buildMongoQuery(template, req);
        Document queryDoc = mongoQuery.getQueryObject();

        Document findCmd = new Document("find", "form_records").append("filter", queryDoc);
        // 若无动态字段筛选，附加 createdAt 倒序以便直观验证 ESR 复合索引；有动态字段筛选时验证通配符索引
        boolean hasDynamicFilter = req.getFilters() != null && req.getFilters().stream()
                .anyMatch(f -> f != null && f.getFieldKey() != null && !f.getFieldKey().isBlank() && !isEmptyFilter(f));
        if (!hasDynamicFilter) {
            findCmd.append("sort", new Document("createdAt", -1));
        }

        Document command = new Document("explain", findCmd).append("verbosity", "executionStats");
        Document explainRes = mongoTemplate.getDb().runCommand(command);

        Document queryPlanner = explainRes.get("queryPlanner", Document.class);
        Document winningPlan = queryPlanner != null ? queryPlanner.get("winningPlan", Document.class) : null;
        Document execStats = explainRes.get("executionStats", Document.class);

        List<String> ixscanIndexes = new ArrayList<>();
        List<String> stages = new ArrayList<>();
        collectPlanStages(winningPlan, stages, ixscanIndexes);

        String winningStage = ixscanIndexes.isEmpty()
                ? (stages.isEmpty() ? "UNKNOWN" : stages.get(stages.size() - 1))
                : "IXSCAN";
        String indexName = ixscanIndexes.isEmpty() ? "NONE (COLLSCAN)" : String.join(", ", ixscanIndexes);

        // 读取集合全部索引清单
        List<Map<String, Object>> indexList = new ArrayList<>();
        MongoCollection<Document> col = mongoTemplate.getDb().getCollection("form_records");
        for (Document idx : col.listIndexes()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", idx.getString("name"));
            item.put("key", idx.get("key"));
            indexList.add(item);
        }

        // 抓取 1 条最早版本（如 v1）与 1 条最新版本（如 v2）真实 BSON 文档供前端并排对照
        Document oldestDoc = col.find(new Document("templateCode", template.getTemplateCode()))
                .sort(new Document("templateVersionAtSubmit", 1).append("createdAt", 1))
                .first();
        Document newestDoc = col.find(new Document("templateCode", template.getTemplateCode()))
                .sort(new Document("templateVersionAtSubmit", -1).append("createdAt", -1))
                .first();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("mongoQueryJson", queryDoc.toJson(PRETTY_JSON));
        result.put("winningStage", winningStage);
        result.put("planStages", stages);
        result.put("indexName", indexName);
        result.put("nReturned", execStats != null ? execStats.get("nReturned") : 0);
        result.put("keysExamined", execStats != null ? execStats.get("totalKeysExamined") : 0);
        result.put("docsExamined", execStats != null ? execStats.get("totalDocsExamined") : 0);
        result.put("executionTimeMs", execStats != null ? execStats.get("executionTimeMillis") : 0);
        result.put("indexes", indexList);
        result.put("rawExplainSummary", winningPlan != null ? winningPlan.toJson(PRETTY_JSON) : "{}");
        result.put("oldestBsonSample", oldestDoc != null ? oldestDoc.toJson(PRETTY_JSON) : null);
        result.put("newestBsonSample", newestDoc != null ? newestDoc.toJson(PRETTY_JSON) : null);
        result.put("templateCurrentVersion", template.getCurrentVersion());
        return result;
    }

    /**
     * 根据模板字段元数据构建类型安全的 MongoDB Query 对象。
     */
    public Query buildMongoQuery(FormTemplate template, DynamicQueryRequest req) {
        Map<String, FieldDef> fieldMap = new HashMap<>();
        for (FieldDef f : template.getFields()) {
            fieldMap.put(f.getFieldKey(), f);
        }

        List<Criteria> criteriaList = new ArrayList<>();
        criteriaList.add(Criteria.where("templateCode").is(template.getTemplateCode()));

        if (req.getKeyword() != null && !req.getKeyword().isBlank()) {
            String escaped = Pattern.quote(req.getKeyword().trim());
            criteriaList.add(new Criteria().orOperator(
                    Criteria.where("subjectNo").regex(escaped, "i"),
                    Criteria.where("subjectName").regex(escaped, "i")
            ));
        }

        if (Boolean.TRUE.equals(req.getAlertOnly())) {
            criteriaList.add(Criteria.where("triggeredAlerts.0").exists(true));
        }

        if (req.getFilters() != null) {
            for (DynamicFilterItem item : req.getFilters()) {
                if (item == null || item.getFieldKey() == null || item.getFieldKey().isBlank() || isEmptyFilter(item)) {
                    continue;
                }
                FieldDef fieldDef = fieldMap.get(item.getFieldKey());
                boolean isNumeric = fieldDef != null && ("NUMBER".equalsIgnoreCase(fieldDef.getFieldType())
                        || "COMPUTED".equalsIgnoreCase(fieldDef.getFieldType()));

                String path = "values." + item.getFieldKey();
                String op = item.getOperator() == null ? "EQ" : item.getOperator().toUpperCase();

                switch (op) {
                    case "EQ": {
                        Object typed = convertQueryValue(item.getValue(), isNumeric);
                        if (typed != null) {
                            criteriaList.add(Criteria.where(path).is(typed));
                        }
                        break;
                    }
                    case "CONTAINS": {
                        String str = String.valueOf(item.getValue()).trim();
                        if (!str.isEmpty()) {
                            criteriaList.add(Criteria.where(path).regex(Pattern.quote(str), "i"));
                        }
                        break;
                    }
                    case "GTE": {
                        Object typed = convertQueryValue(item.getValue(), isNumeric);
                        if (typed != null) {
                            criteriaList.add(Criteria.where(path).gte(typed));
                        }
                        break;
                    }
                    case "LTE": {
                        Object typed = convertQueryValue(item.getValue(), isNumeric);
                        if (typed != null) {
                            criteriaList.add(Criteria.where(path).lte(typed));
                        }
                        break;
                    }
                    case "BETWEEN": {
                        Object lo = convertQueryValue(item.getValue(), isNumeric);
                        Object hi = convertQueryValue(item.getSecondValue(), isNumeric);
                        if (lo != null && hi != null) {
                            criteriaList.add(Criteria.where(path).gte(lo).lte(hi));
                        } else if (lo != null) {
                            criteriaList.add(Criteria.where(path).gte(lo));
                        } else if (hi != null) {
                            criteriaList.add(Criteria.where(path).lte(hi));
                        }
                        break;
                    }
                    case "IN": {
                        List<Object> vals = new ArrayList<>();
                        if (item.getValue() instanceof Collection) {
                            for (Object v : (Collection<?>) item.getValue()) {
                                Object typed = convertQueryValue(v, isNumeric);
                                if (typed != null) {
                                    vals.add(typed);
                                }
                            }
                        } else if (item.getValue() != null) {
                            for (String s : String.valueOf(item.getValue()).split("[,，]")) {
                                Object typed = convertQueryValue(s, isNumeric);
                                if (typed != null) {
                                    vals.add(typed);
                                }
                            }
                        }
                        if (!vals.isEmpty()) {
                            criteriaList.add(Criteria.where(path).in(vals));
                        }
                        break;
                    }
                    default:
                        break;
                }
            }
        }

        Criteria combined = criteriaList.size() == 1
                ? criteriaList.get(0)
                : new Criteria().andOperator(criteriaList.toArray(new Criteria[0]));
        return new Query(combined);
    }

    private Object convertQueryValue(Object raw, boolean isNumeric) {
        if (raw == null) {
            return null;
        }
        if (isNumeric) {
            return ruleEvaluationService.parseDouble(raw);
        }
        String s = String.valueOf(raw).trim();
        return s.isEmpty() ? null : s;
    }

    private boolean isEmptyFilter(DynamicFilterItem f) {
        boolean v1Empty = f.getValue() == null
                || (f.getValue() instanceof String && ((String) f.getValue()).trim().isEmpty())
                || (f.getValue() instanceof Collection && ((Collection<?>) f.getValue()).isEmpty());
        boolean v2Empty = f.getSecondValue() == null
                || (f.getSecondValue() instanceof String && ((String) f.getSecondValue()).trim().isEmpty());
        return v1Empty && v2Empty;
    }

    @SuppressWarnings("unchecked")
    private void collectPlanStages(Document planNode, List<String> stages, List<String> ixscanIndexes) {
        if (planNode == null) {
            return;
        }
        String stage = planNode.getString("stage");
        if (stage != null) {
            stages.add(stage);
            if ("IXSCAN".equals(stage)) {
                String idxName = planNode.getString("indexName");
                if (idxName != null && !ixscanIndexes.contains(idxName)) {
                    ixscanIndexes.add(idxName);
                }
            }
        }
        Object inputStage = planNode.get("inputStage");
        if (inputStage instanceof Document) {
            collectPlanStages((Document) inputStage, stages, ixscanIndexes);
        }
        Object queryPlan = planNode.get("queryPlan");
        if (queryPlan instanceof Document) {
            collectPlanStages((Document) queryPlan, stages, ixscanIndexes);
        }
        Object inputStages = planNode.get("inputStages");
        if (inputStages instanceof List) {
            for (Object sub : (List<Object>) inputStages) {
                if (sub instanceof Document) {
                    collectPlanStages((Document) sub, stages, ixscanIndexes);
                }
            }
        }
    }

    private Document findRawDocumentById(String id) {
        MongoCollection<Document> col = mongoTemplate.getDb().getCollection("form_records");
        if (ObjectId.isValid(id)) {
            Document byOid = col.find(new Document("_id", new ObjectId(id))).first();
            if (byOid != null) {
                return byOid;
            }
        }
        return col.find(new Document("_id", id)).first();
    }
}

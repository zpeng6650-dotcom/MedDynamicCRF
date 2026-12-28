package com.medcrf.module5_ai.service;

import com.medcrf.common.BusinessException;
import com.medcrf.module1_template.model.FieldDef;
import com.medcrf.module1_template.model.FormTemplate;
import com.medcrf.module1_template.service.FormTemplateService;
import com.medcrf.module3_record.model.FormRecord;
import com.medcrf.module4_analytics.service.DynamicAnalyticsService;
import com.medcrf.module5_ai.dto.*;
import com.medcrf.module5_ai.engine.OfflineClinicalRuleEngine;
import com.medcrf.module5_ai.engine.OnlineOpenAiCompatibleEngine;
import com.medcrf.module5_ai.model.AiAssistLog;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;

/**
 * 【成员5】双模 AI 临床助手编排服务（在线大模型优先，无 Key 或异常时无缝降级至离线临床规则引擎，全程落库审计）。
 */
@Service
public class AiClinicalService {

    private final MongoTemplate mongoTemplate;
    private final FormTemplateService templateService;
    private final DynamicAnalyticsService analyticsService;
    private final OnlineOpenAiCompatibleEngine onlineEngine;
    private final OfflineClinicalRuleEngine offlineEngine;

    public AiClinicalService(MongoTemplate mongoTemplate,
                             FormTemplateService templateService,
                             DynamicAnalyticsService analyticsService,
                             OnlineOpenAiCompatibleEngine onlineEngine,
                             OfflineClinicalRuleEngine offlineEngine) {
        this.mongoTemplate = mongoTemplate;
        this.templateService = templateService;
        this.analyticsService = analyticsService;
        this.onlineEngine = onlineEngine;
        this.offlineEngine = offlineEngine;
    }

    /**
     * 语音转写或查房病历自由文本智能结构化提取并自动适配最新表单元数据。
     */
    public AiExtractResponse extractForm(AiExtractRequest req, String apiKey, String baseUrl, String model) {
        if (req == null || req.getTemplateCode() == null || req.getTemplateCode().isBlank()) {
            throw new BusinessException("AI 提取必须指定模板编码 templateCode");
        }
        if (req.getRawText() == null || req.getRawText().isBlank()) {
            throw new BusinessException("请输入需要解析的查房病历或语音转写文本");
        }

        long startMs = System.currentTimeMillis();
        FormTemplate template = templateService.getByCode(req.getTemplateCode());

        AiExtractResponse response = null;
        Optional<Map<String, Object>> onlineOpt = onlineEngine.extractForm(
                template, req.getRawText(), apiKey, baseUrl, model);
        if (onlineOpt.isPresent()) {
            response = buildOnlineExtractResponse(template, onlineOpt.get());
        } else {
            response = offlineEngine.extractForm(template, req.getRawText());
        }

        long durationMs = System.currentTimeMillis() - startMs;
        saveAuditLog(template.getTemplateCode(), "EXTRACT_FORM", response.getEngineMode(),
                truncate(req.getRawText(), 120),
                "提取命中 " + response.getMatchedFields().size() + " 个字段", durationMs);
        return response;
    }

    /**
     * 生成单病例（传入 recordId）或全队列（不传 recordId）临床风险 AI 分析报告。
     */
    public AiAnalyzeResponse analyzeData(AiAnalyzeRequest req, String apiKey, String baseUrl, String model) {
        if (req == null || req.getTemplateCode() == null || req.getTemplateCode().isBlank()) {
            throw new BusinessException("AI 分析必须指定模板编码 templateCode");
        }

        long startMs = System.currentTimeMillis();
        FormTemplate template = templateService.getByCode(req.getTemplateCode());

        AiAnalyzeResponse response;
        String inputSummary;
        if (req.getRecordId() != null && !req.getRecordId().isBlank()) {
            FormRecord record = mongoTemplate.findById(req.getRecordId(), FormRecord.class);
            if (record == null) {
                throw new BusinessException(404, "未找到待分析的病例记录：" + req.getRecordId());
            }
            inputSummary = "单病例分析：" + record.getSubjectName() + "(" + record.getSubjectNo() + ")";
            String context = "单病例数据：\n患者：" + record.getSubjectName() + "，编号：" + record.getSubjectNo()
                    + "，提交版本：v" + record.getTemplateVersionAtSubmit()
                    + "\n触发预警：" + record.getTriggeredAlerts()
                    + "\n字段值：" + record.getValues();

            response = onlineEngine.analyzeData(template, context, apiKey, baseUrl, model)
                    .orElseGet(() -> offlineEngine.analyzeSingleRecord(template, record));
        } else {
            Map<String, Object> overview = analyticsService.getOverview(template.getTemplateCode());
            List<FormRecord> records = mongoTemplate.find(
                    Query.query(Criteria.where("templateCode").is(template.getTemplateCode()))
                            .with(Sort.by(Sort.Direction.DESC, "createdAt")),
                    FormRecord.class
            );
            inputSummary = "全队列分析：共 " + records.size() + " 条病例";
            String context = "全队列统计概览：\n" + overview + "\n最近 5 条病例快照：\n"
                    + records.subList(0, Math.min(5, records.size())).stream()
                    .map(r -> r.getSubjectName() + "(" + r.getSubjectNo() + ") alerts=" + r.getTriggeredAlerts() + " values=" + r.getValues())
                    .toList();

            response = onlineEngine.analyzeData(template, context, apiKey, baseUrl, model)
                    .orElseGet(() -> offlineEngine.analyzeCohort(template, overview, records));
        }

        long durationMs = System.currentTimeMillis() - startMs;
        saveAuditLog(template.getTemplateCode(), "ANALYZE_DATA", response.getEngineMode(),
                inputSummary, "风险等级=" + response.getRiskLevel() + "，发现数=" + response.getKeyFindings().size(), durationMs);
        return response;
    }

    /**
     * 查询最近的 AI 辅助使用审计记录。
     */
    public List<AiAssistLog> listRecentLogs(String templateCode) {
        Query q = new Query();
        if (templateCode != null && !templateCode.isBlank()) {
            q.addCriteria(Criteria.where("templateCode").is(templateCode));
        }
        q.with(Sort.by(Sort.Direction.DESC, "createdAt")).limit(20);
        return mongoTemplate.find(q, AiAssistLog.class);
    }

    private AiExtractResponse buildOnlineExtractResponse(FormTemplate template, Map<String, Object> rawParsed) {
        AiExtractResponse resp = new AiExtractResponse();
        resp.setEngineMode("ONLINE_LLM");

        if (rawParsed.get("_subjectName") != null) {
            resp.setSubjectName(String.valueOf(rawParsed.get("_subjectName")).trim());
        }
        if (rawParsed.get("_subjectNo") != null) {
            resp.setSubjectNo(String.valueOf(rawParsed.get("_subjectNo")).trim());
        }

        Map<String, Object> extracted = new LinkedHashMap<>();
        List<AiExtractResponse.MatchedField> matched = new ArrayList<>();
        for (FieldDef f : template.getFields()) {
            if (Boolean.FALSE.equals(f.getActive()) || "COMPUTED".equalsIgnoreCase(f.getFieldType())) {
                continue;
            }
            Object val = rawParsed.get(f.getFieldKey());
            if (val != null && !String.valueOf(val).isBlank()) {
                extracted.put(f.getFieldKey(), val);
                matched.add(new AiExtractResponse.MatchedField(f.getFieldKey(), f.getLabel(), val, f.getAddedInVersion()));
            }
        }
        resp.setExtractedValues(extracted);
        resp.setMatchedFields(matched);
        resp.setExplanation("在线大模型（OpenAI 兼容接口）已成功根据当前 v" + template.getCurrentVersion()
                + " 模板动态解析出 " + matched.size() + " 个字段。");
        return resp;
    }

    private void saveAuditLog(String templateCode, String actionType, String engineMode,
                              String inputSummary, String outputSummary, long durationMs) {
        AiAssistLog logEntry = new AiAssistLog();
        logEntry.setTemplateCode(templateCode);
        logEntry.setActionType(actionType);
        logEntry.setEngineMode(engineMode);
        logEntry.setInputSummary(inputSummary);
        logEntry.setOutputSummary(outputSummary);
        logEntry.setDurationMs(durationMs);
        logEntry.setCreatedAt(Instant.now());
        mongoTemplate.insert(logEntry);
    }

    private String truncate(String s, int maxLen) {
        if (s == null) return "";
        return s.length() <= maxLen ? s : s.substring(0, maxLen) + "...";
    }
}

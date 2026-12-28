package com.medcrf;

import com.medcrf.module1_template.model.*;
import com.medcrf.module1_template.service.FormTemplateService;
import com.medcrf.module3_record.dto.*;
import com.medcrf.module3_record.model.FormRecord;
import com.medcrf.module3_record.service.FormRecordService;
import com.medcrf.module4_analytics.dto.FieldStatsResponse;
import com.medcrf.module4_analytics.service.DynamicAnalyticsService;
import com.medcrf.module5_ai.dto.*;
import com.medcrf.module5_ai.model.AiAssistLog;
import com.medcrf.module5_ai.service.AiClinicalService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.charset.StandardCharsets;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 核心自动化测试套件二：
 * 验证动态追加字段命中 values.$** 通配符索引 (IXSCAN)、MongoDB 原生聚合管道统计、动态列 CSV 导出，
 * 以及离线双模 AI 元数据动态感知提取新字段与临床风险分析。
 */
@SpringBootTest
class WildcardQueryAnalyticsAndAiTest {

    @Autowired
    private FormTemplateService templateService;

    @Autowired
    private FormRecordService recordService;

    @Autowired
    private DynamicAnalyticsService analyticsService;

    @Autowired
    private AiClinicalService aiClinicalService;

    @BeforeEach
    void setUp() {
        templateService.resetDemoData();
    }

    @AfterEach
    void tearDown() {
        templateService.resetDemoData();
    }

    @Test
    @DisplayName("1. 新追加动态字段区间筛选命中 values.$** 通配符索引 (IXSCAN)")
    void testWildcardIndexHitOnNewlyAppendedField() {
        appendPctField();
        FormRecord savedV2 = createV2RecordWithPct(4.6);
        assertEquals(2, savedV2.getTemplateVersionAtSubmit());
        assertEquals(4.6, (Double) savedV2.getValues().get("pct_level"), 0.001);

        DynamicQueryRequest req = new DynamicQueryRequest();
        req.setTemplateCode("ERCP_CRF_V2");
        req.setFilters(Collections.singletonList(new DynamicFilterItem("pct_level", "GTE", "2.0", null)));

        PageResult<FormRecord> page = recordService.queryRecords(req);
        assertEquals(1, page.getTotal(), "按新追加字段 pct_level >= 2.0 应精准命中刚录入的 v2 病例");
        assertEquals("ERCP2026099", page.getItems().get(0).getSubjectNo());

        Map<String, Object> explain = recordService.explainDynamicQuery(req);
        assertEquals("IXSCAN", explain.get("winningStage"), "动态未知字段查询应命中索引扫描而非 COLLSCAN");
        String indexName = String.valueOf(explain.get("indexName"));
        assertTrue(indexName.contains("idx_dynamic_values_wildcard"),
                "期望命中通配符索引 idx_dynamic_values_wildcard，实际命中：" + indexName);
        assertNotNull(explain.get("oldestBsonSample"));
        assertNotNull(explain.get("newestBsonSample"));
    }

    @Test
    @DisplayName("2. 原生聚合管道 ($facet / $bucketAuto / $unwind) 统计新老动态字段与 UTF-8 BOM CSV 导出")
    void testDynamicAggregationPipelinesAndCsvExport() {
        appendPctField();
        createV2RecordWithPct(4.6);

        // 验证 $facet 概览
        Map<String, Object> overview = analyticsService.getOverview("ERCP_CRF_V2");
        assertEquals(7L, overview.get("totalRecords"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> verDist = (List<Map<String, Object>>) overview.get("versionDistribution");
        assertEquals(2, verDist.size(), "版本分布应同时包含 v1 与 v2");
        assertTrue(String.valueOf(overview.get("pipelineJson")).contains("$facet"));

        // 验证现场新追加字段 pct_level 的动态聚合
        FieldStatsResponse pctStats = analyticsService.getFieldStats("ERCP_CRF_V2", "pct_level");
        assertEquals(1L, pctStats.getCount());
        assertEquals(4.6, pctStats.getAvg(), 0.01);
        assertEquals(2, pctStats.getAddedInVersion());
        assertTrue(pctStats.getPipelineJson().contains("$bucketAuto"));

        // 验证多选数组字段 stone_locations 的 $unwind 聚合
        FieldStatsResponse locStats = analyticsService.getFieldStats("ERCP_CRF_V2", "stone_locations");
        assertTrue(locStats.getOptionCounts().stream().anyMatch(m -> "胆总管".equals(m.get("option"))));
        assertTrue(locStats.getPipelineJson().contains("$unwind"));

        // 验证动态列 CSV 导出含 UTF-8 BOM、新字段列头以及老数据优雅标注
        byte[] csvBytes = analyticsService.exportCsv("ERCP_CRF_V2");
        String csv = new String(csvBytes, StandardCharsets.UTF_8);
        assertTrue(csv.startsWith("\uFEFF"), "CSV 必须带 UTF-8 BOM 防止 Excel 中文乱码");
        assertTrue(csv.contains("降钙素原(PCT)(ng/mL)[v2新增]"));
        assertTrue(csv.contains("未采集(v1)"));
    }

    @Test
    @DisplayName("3. 无 API Key 离线 AI 动态感知并提取新追加字段 + 生成临床分析报告与审计落库")
    void testOfflineAiDynamicFieldExtractionAndClinicalAnalysis() {
        appendPctField();
        FormRecord savedV2 = createV2RecordWithPct(4.6);

        String wardRoundText = "患者林雪梅，住院号 ERCP2026108，女，48岁，未孕，身高 163cm，体重 62kg。"
                + "入院日期 2026-12-01，出院日期 2026-12-08。伴有右上腹疼痛及寒战高热，最高体温 39.1℃，"
                + "降钙素原 5.1 ng/mL，皮肤巩膜黄疸明显，影像学发现胆胰结石，最大结石直径 14mm，位于胆总管。"
                + "行 EST联合EPBD，手术难度级别 3级，放置金属支架。术后血清淀粉酶 450 U/L，伴术后持续性腹痛。";

        AiExtractResponse extract = aiClinicalService.extractForm(
                new AiExtractRequest("ERCP_CRF_V2", wardRoundText), null, null, null);
        assertEquals("OFFLINE_RULE_ENGINE", extract.getEngineMode());
        assertEquals("林雪梅", extract.getSubjectName());
        assertEquals("ERCP2026108", extract.getSubjectNo());
        assertEquals("女", extract.getExtractedValues().get("gender"));
        assertEquals("否", extract.getExtractedValues().get("is_pregnant"));
        assertEquals(48.0, (Double) extract.getExtractedValues().get("age"), 0.01);
        assertEquals(39.1, (Double) extract.getExtractedValues().get("body_temp"), 0.01);
        assertEquals(450.0, (Double) extract.getExtractedValues().get("postop_amylase"), 0.01);
        // 核心亮点验证：动态感知刚刚追加的 v2 字段 pct_level！
        assertEquals(5.1, (Double) extract.getExtractedValues().get("pct_level"), 0.01,
                "离线 AI 引擎必须动态感知并精准提取刚追加的 v2 新字段降钙素原(PCT)");

        // 单病例与全队列临床风险分析
        AiAnalyzeResponse singleReport = aiClinicalService.analyzeData(
                new AiAnalyzeRequest("ERCP_CRF_V2", savedV2.getId()), null, null, null);
        assertEquals("OFFLINE_RULE_ENGINE", singleReport.getEngineMode());
        assertEquals("HIGH", singleReport.getRiskLevel());
        assertTrue(singleReport.getMarkdownReport().contains("降钙素原(PCT)"));

        AiAnalyzeResponse cohortReport = aiClinicalService.analyzeData(
                new AiAnalyzeRequest("ERCP_CRF_V2", null), null, null, null);
        assertEquals("OFFLINE_RULE_ENGINE", cohortReport.getEngineMode());
        assertTrue(cohortReport.getMarkdownReport().contains("队列科研数据 AI 智能分析报告"));

        // 校验审计日志落库 ai_assist_logs
        List<AiAssistLog> logs = aiClinicalService.listRecentLogs("ERCP_CRF_V2");
        assertEquals(3, logs.size(), "应完整记录 3 条 AI 辅助审计日志");
    }

    private void appendPctField() {
        FieldDef pct = new FieldDef();
        pct.setFieldKey("pct_level");
        pct.setLabel("降钙素原(PCT)");
        pct.setSectionKey("preop");
        pct.setFieldType("NUMBER");
        pct.setRequired(false);
        DomainConstraint d = new DomainConstraint();
        d.setMin(0.0);
        d.setMax(100.0);
        d.setPrecision(2);
        d.setUnit("ng/mL");
        pct.setDomain(d);
        FieldRelation rel = new FieldRelation();
        rel.setVisibility(new VisibilityRule("AND",
                Collections.singletonList(new ConditionClause("fever_high", "EQ", "是"))));
        pct.setRelation(rel);
        templateService.appendField("ERCP_CRF_V2", pct);
    }

    private FormRecord createV2RecordWithPct(double pctValue) {
        RecordSaveRequest req = new RecordSaveRequest();
        req.setTemplateCode("ERCP_CRF_V2");
        req.setSubjectNo("ERCP2026099");
        req.setSubjectName("陈志远");
        Map<String, Object> vals = new LinkedHashMap<>();
        vals.put("gender", "男");
        vals.put("age", 60);
        vals.put("admission_date", "2026-12-01");
        vals.put("discharge_date", "2026-12-09");
        vals.put("height_cm", 171);
        vals.put("weight_kg", 74);
        vals.put("charcot_pain", "是");
        vals.put("fever_high", "是");
        vals.put("body_temp", 39.3);
        vals.put("pct_level", pctValue);
        vals.put("jaundice", "是");
        vals.put("stone_exists", "是");
        vals.put("stone_diameter_mm", 13.5);
        vals.put("stone_locations", Collections.singletonList("胆总管"));
        vals.put("ercp_date", "2026-12-02");
        vals.put("procedure_type", "EST联合EPBD");
        vals.put("surgery_grade", "3级");
        vals.put("difficult_cannulation", "是");
        vals.put("biliary_stent", "是");
        vals.put("stent_material", "塑料支架");
        vals.put("postop_amylase", 480);
        vals.put("postop_pain", "是");
        vals.put("pep_occurred", "是");
        vals.put("pep_severity", "轻度");
        req.setValues(vals);
        Map<String, Object> res = recordService.createRecord(req);
        return (FormRecord) res.get("record");
    }
}

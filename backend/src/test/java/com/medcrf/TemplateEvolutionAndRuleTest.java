package com.medcrf;

import com.medcrf.module1_template.model.*;
import com.medcrf.module1_template.service.FormTemplateService;
import com.medcrf.module2_rule.dto.RuleEvaluationResult;
import com.medcrf.module2_rule.service.RuleEvaluationService;
import com.medcrf.module3_record.model.FormRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 核心自动化测试套件一：
 * 验证表单 Schema 无损动态演进、老数据兼容、条件隐藏字段豁免与脏值剥离、BSON 强类型规范化、公式计算及 PEP 临床预警。
 */
@SpringBootTest
class TemplateEvolutionAndRuleTest {

    @Autowired
    private FormTemplateService templateService;

    @Autowired
    private RuleEvaluationService ruleEvaluationService;

    @Autowired
    private MongoTemplate mongoTemplate;

    @BeforeEach
    void setUp() {
        templateService.resetDemoData();
    }

    @AfterEach
    void tearDown() {
        templateService.resetDemoData();
    }

    @Test
    @DisplayName("1. 单文档原子追加 v2 字段不破坏前期 v1 历史病例数据")
    void testAppendFieldAtomicAndBackwardCompatibility() {
        FieldDef pctField = new FieldDef();
        pctField.setFieldKey("pct_level");
        pctField.setLabel("降钙素原(PCT)");
        pctField.setSectionKey("preop");
        pctField.setFieldType("NUMBER");
        pctField.setRequired(false);
        DomainConstraint domain = new DomainConstraint();
        domain.setMin(0.0);
        domain.setMax(100.0);
        domain.setPrecision(2);
        domain.setUnit("ng/mL");
        pctField.setDomain(domain);
        FieldRelation rel = new FieldRelation();
        rel.setVisibility(new VisibilityRule("AND",
                Collections.singletonList(new ConditionClause("fever_high", "EQ", "是"))));
        pctField.setRelation(rel);

        FormTemplate evolved = templateService.appendField("ERCP_CRF_V2", pctField);
        assertEquals(2, evolved.getCurrentVersion(), "追加新字段后模板版本应原子递增为 2");

        FieldDef appended = evolved.getFields().stream()
                .filter(f -> "pct_level".equals(f.getFieldKey()))
                .findFirst()
                .orElseThrow();
        assertEquals(2, appended.getAddedInVersion(), "新追加字段应标记 addedInVersion=2");

        // 检查前期 v1 历史病例完整无损
        List<FormRecord> oldRecords = mongoTemplate.find(
                Query.query(Criteria.where("templateCode").is("ERCP_CRF_V2")), FormRecord.class);
        assertEquals(6, oldRecords.size(), "6 条 v1 历史 ERCP 病例应全部无损保留");
        for (FormRecord r : oldRecords) {
            assertEquals(1, r.getTemplateVersionAtSubmit());
            assertFalse(r.getValues().containsKey("pct_level"), "老数据无需刷库填充新字段");
        }
    }

    @Test
    @DisplayName("2. 男性患者自动豁免妊娠状态必填并剥离隐藏分支脏数据")
    void testMaleVisibilityExemptionAndDirtyValueStripping() {
        FormTemplate template = templateService.getByCode("ERCP_CRF_V2");
        Map<String, Object> raw = buildValidMaleBaseValues();
        // 故意传入隐藏分支的脏值，验证引擎会彻底剔除且不触发必填错误
        raw.put("is_pregnant", "是");
        raw.put("postpartum_pg", "P2G2");
        raw.put("body_temp", "39.5"); // fever_high=否，因此 body_temp 隐藏

        RuleEvaluationResult res = ruleEvaluationService.evaluate(template, raw);
        assertTrue(res.isValid(), "男性合法病例应通过校验，当前错误：" + res.getValidationErrors());
        assertFalse(res.getVisibleFieldKeys().contains("is_pregnant"));
        assertFalse(res.getSanitizedValues().containsKey("is_pregnant"), "隐藏分支脏值 is_pregnant 必须被剥离");
        assertFalse(res.getSanitizedValues().containsKey("postpartum_pg"), "隐藏分支脏值 postpartum_pg 必须被剥离");
        assertFalse(res.getSanitizedValues().containsKey("body_temp"), "隐藏分支脏值 body_temp 必须被剥离");

        // 切换为女性但未填妊娠状态 -> 应拦截
        raw.put("gender", "女");
        raw.remove("is_pregnant");
        RuleEvaluationResult femaleRes = ruleEvaluationService.evaluate(template, raw);
        assertFalse(femaleRes.isValid());
        assertTrue(femaleRes.getValidationErrors().stream().anyMatch(e -> e.contains("是否妊娠状态")));
    }

    @Test
    @DisplayName("3. 字符串数值转 BSON Double、BMI/住院天数自动计算、越界拦截与 PEP 临床预警")
    void testBsonCoercionFormulaDomainAndPepAlert() {
        FormTemplate template = templateService.getByCode("ERCP_CRF_V2");
        Map<String, Object> raw = buildValidMaleBaseValues();
        raw.put("height_cm", "170");
        raw.put("weight_kg", "75");
        raw.put("admission_date", "2026-11-01");
        raw.put("discharge_date", "2026-11-08");
        raw.put("postop_amylase", "420.5"); // 故意传字符串数字
        raw.put("postop_pain", "是");

        RuleEvaluationResult res = ruleEvaluationService.evaluate(template, raw);
        assertTrue(res.isValid(), "合法病例应通过校验：" + res.getValidationErrors());
        assertInstanceOf(Double.class, res.getSanitizedValues().get("postop_amylase"), "数值必须规范化为 BSON Double");
        assertEquals(420.5, (Double) res.getSanitizedValues().get("postop_amylase"), 0.001);
        assertEquals(26.0, (Double) res.getComputedValues().get("bmi"), 0.01, "170cm/75kg 的 BMI 应自动计算为 26.0");
        assertEquals(7.0, (Double) res.getComputedValues().get("stay_days"), 0.01, "住院天数应自动计算为 7 天");
        assertTrue(res.getTriggeredAlertTitles().stream().anyMatch(t -> t.contains("PEP")),
                "术后淀粉酶 > 300 且伴持续腹痛必须命中 PEP 临床高危预警");

        // 测试体温越界拦截（开启寒战高热后输入 45.0 ℃）
        raw.put("fever_high", "是");
        raw.put("body_temp", "45.0");
        RuleEvaluationResult invalidTemp = ruleEvaluationService.evaluate(template, raw);
        assertFalse(invalidTemp.isValid());
        assertTrue(invalidTemp.getValidationErrors().stream().anyMatch(e -> e.contains("最高体温") && e.contains("43")));
    }

    private Map<String, Object> buildValidMaleBaseValues() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("gender", "男");
        m.put("age", "55");
        m.put("admission_date", "2026-11-01");
        m.put("height_cm", 172);
        m.put("weight_kg", 70);
        m.put("charcot_pain", "是");
        m.put("fever_high", "否");
        m.put("jaundice", "否");
        m.put("stone_exists", "否");
        m.put("ercp_date", "2026-11-02");
        m.put("procedure_type", "单纯EST");
        m.put("surgery_grade", "2级");
        m.put("difficult_cannulation", "否");
        m.put("biliary_stent", "否");
        m.put("postop_amylase", 95);
        m.put("postop_pain", "否");
        m.put("pep_occurred", "否");
        return m;
    }
}

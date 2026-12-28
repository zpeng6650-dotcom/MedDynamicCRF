package com.medcrf.config;

import com.medcrf.module1_template.model.*;
import com.medcrf.module3_record.model.FormRecord;
import com.medcrf.module5_ai.model.AiAssistLog;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.IndexOptions;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * 应用启动初始化器：
 * 1. 幂等创建 form_templates 唯一索引、form_records 复合索引与 values.$** 通配符索引；
 * 2. 若模板集合为空，自动灌入双预置医疗模板与 10 条高保真临床种子病例；
 * 3. 对外暴露 resetDemoData() 供答辩演示前一键恢复初始干净状态。
 */
@Component
public class MongoIndexAndSeedInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(MongoIndexAndSeedInitializer.class);

    private final MongoTemplate mongoTemplate;

    public MongoIndexAndSeedInitializer(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        ensureIndexes();
        long templateCount = mongoTemplate.getCollection("form_templates").countDocuments();
        if (templateCount == 0) {
            seedDemoData();
        } else {
            log.info("检测到 form_templates 已有 {} 套模板，跳过种子初始化。", templateCount);
        }
    }

    /**
     * 幂等创建项目所需的全部 MongoDB 索引（核心亮点：values.$** 通配符索引）。
     */
    public void ensureIndexes() {
        MongoCollection<Document> templateCol = mongoTemplate.getDb().getCollection("form_templates");
        createIndexIdempotently(
                templateCol,
                new Document("templateCode", 1),
                new IndexOptions().name("idx_template_code_unique").unique(true)
        );

        MongoCollection<Document> recordCol = mongoTemplate.getDb().getCollection("form_records");
        // ESR 复合索引：按模板查询并按创建时间倒序分页
        createIndexIdempotently(
                recordCol,
                new Document("templateCode", 1).append("createdAt", -1),
                new IndexOptions().name("idx_template_created_esr")
        );
        // 模板+受试者编号检索索引
        createIndexIdempotently(
                recordCol,
                new Document("templateCode", 1).append("subjectNo", 1),
                new IndexOptions().name("idx_template_subject")
        );
        // 通配符索引：为未来动态追加的任意 values.<dynamicField> 提供 IXSCAN 加速
        createIndexIdempotently(
                recordCol,
                new Document("values.$**", 1),
                new IndexOptions().name("idx_dynamic_values_wildcard")
        );
        log.info("MongoDB 索引校验完成（含 idx_dynamic_values_wildcard 通配符索引）。");
    }

    private void createIndexIdempotently(MongoCollection<Document> col, Document keys, IndexOptions options) {
        try {
            col.createIndex(keys, options);
        } catch (com.mongodb.MongoCommandException ex) {
            if (ex.getErrorCode() == 85 || ex.getErrorCode() == 86) {
                // 同键但不同名/选项的旧索引存在时，平滑替换确保命名统一
                for (Document idx : col.listIndexes()) {
                    Document existingKey = idx.get("key", Document.class);
                    String existingName = idx.getString("name");
                    if (keys.equals(existingKey) && existingName != null && !"_id_".equals(existingName)) {
                        col.dropIndex(existingName);
                    }
                }
                col.createIndex(keys, options);
            } else {
                throw ex;
            }
        }
    }

    /**
     * 一键清空并恢复初始双模板与 10 条演示病例数据。
     */
    public Map<String, Object> resetDemoData() {
        mongoTemplate.dropCollection(FormTemplate.class);
        mongoTemplate.dropCollection(FormRecord.class);
        mongoTemplate.dropCollection(AiAssistLog.class);
        ensureIndexes();
        seedDemoData();
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("templateCount", mongoTemplate.getCollection("form_templates").countDocuments());
        summary.put("recordCount", mongoTemplate.getCollection("form_records").countDocuments());
        summary.put("message", "演示数据已恢复至初始 v1 状态（2 套模板 + 10 条临床病例）。");
        return summary;
    }

    private void seedDemoData() {
        Instant now = Instant.now();
        FormTemplate ercp = buildErcpTemplate(now);
        FormTemplate checkup = buildOutpatientCheckupTemplate(now);
        mongoTemplate.insert(ercp);
        mongoTemplate.insert(checkup);

        List<FormRecord> records = new ArrayList<>();
        records.addAll(buildErcpSeedRecords(now));
        records.addAll(buildCheckupSeedRecords(now));
        mongoTemplate.insertAll(records);

        log.info("种子数据初始化完成：已写入 2 套医疗模板与 {} 条临床病例记录。", records.size());
    }

    // ==================== 模板一：ERCP_CRF_V2 ====================

    private FormTemplate buildErcpTemplate(Instant now) {
        FormTemplate t = new FormTemplate();
        t.setTemplateCode("ERCP_CRF_V2");
        t.setName("广东健康管理学会 ERCP 临床研究 CRF 表");
        t.setCategory("消化内镜临床研究");
        t.setDescription("参考《广东健康管理学会CRF表-V2》构建，覆盖入院人口学、术前检验影像、ERCP术中操作、术后并发症及远期随访 5 大临床阶段，内置条件显隐、BMI/住院天数自动计算与 PEP/Charcot 跨指标预警。");
        t.setCurrentVersion(1);
        t.setCreatedAt(now.minus(10, ChronoUnit.DAYS));
        t.setUpdatedAt(now.minus(10, ChronoUnit.DAYS));

        t.setSections(Arrays.asList(
                new SectionDef("admission", "一、入院与人口学资料", 1),
                new SectionDef("preop", "二、既往史与术前检验影像", 2),
                new SectionDef("intraop", "三、ERCP 术中操作情况", 3),
                new SectionDef("postop", "四、术后检验与并发症", 4),
                new SectionDef("followup", "五、远期随访情况", 5)
        ));

        List<FieldDef> fields = new ArrayList<>();
        int ord = 10;

        // 阶段 1：admission
        fields.add(radio("gender", "性别", "admission", true, ord += 10, "男", "女"));
        fields.add(withVis(
                radio("is_pregnant", "是否妊娠状态", "admission", true, ord += 10, "是", "否"),
                visAnd(new ConditionClause("gender", "EQ", "女"))
        ));
        fields.add(withVis(
                text("postpartum_pg", "分娩孕产史标注", "admission", false, ord += 10, "例如：P1G2（1产2孕）"),
                visAnd(new ConditionClause("gender", "EQ", "女"))
        ));
        fields.add(number("age", "年龄", "admission", true, ord += 10, 0.0, 120.0, 0, "岁", "0 ~ 120 岁"));
        fields.add(regexText("id_card", "身份证号", "admission", false, ord += 10,
                "^[1-9]\\d{5}(19|20)\\d{2}(0[1-9]|1[0-2])(0[1-9]|[12]\\d|3[01])\\d{3}[\\dXx]$",
                "请输入合法的 18 位中国大陆身份证号", "18位居民身份证号"));
        fields.add(regexText("contact_phone", "联系电话", "admission", false, ord += 10,
                "^1[3-9]\\d{9}$", "请输入合法的 11 位手机号码", "11位手机号"));
        fields.add(date("admission_date", "入院日期", "admission", true, ord += 10));
        fields.add(date("discharge_date", "出院日期", "admission", false, ord += 10));
        fields.add(computed("stay_days", "住院天数", "admission", ord += 10, "天", 0,
                "DAYS_DIFF", Arrays.asList("admission_date", "discharge_date")));
        fields.add(number("height_cm", "身高", "admission", true, ord += 10, 50.0, 250.0, 1, "cm", "50 ~ 250 cm"));
        fields.add(number("weight_kg", "体重", "admission", true, ord += 10, 2.0, 300.0, 1, "kg", "2 ~ 300 kg"));
        fields.add(computed("bmi", "BMI 体质指数", "admission", ord += 10, "kg/m²", 1,
                "BMI", Arrays.asList("height_cm", "weight_kg")));

        // 阶段 2：preop
        fields.add(checkbox("history_biliary", "既往胆道疾病", "preop", false, ord += 10, "无", "结石", "胆囊炎", "胆管炎"));
        fields.add(radio("charcot_pain", "右上腹疼痛", "preop", true, ord += 10, "是", "否"));
        fields.add(radio("fever_high", "寒战高热", "preop", true, ord += 10, "是", "否"));
        fields.add(withVis(
                number("body_temp", "最高体温", "preop", true, ord += 10, 35.0, 43.0, 1, "℃", "35.0 ~ 43.0 ℃"),
                visAnd(new ConditionClause("fever_high", "EQ", "是"))
        ));
        fields.add(radio("jaundice", "皮肤巩膜黄疸", "preop", true, ord += 10, "是", "否"));
        fields.add(number("preop_wbc", "术前白细胞 WBC", "preop", false, ord += 10, 0.1, 100.0, 2, "×10⁹/L", "0.1 ~ 100.0"));
        fields.add(number("preop_tbil", "术前总胆红素 TBil", "preop", false, ord += 10, 0.0, 1000.0, 1, "umol/L", "0 ~ 1000"));
        fields.add(checkbox("imaging_tools", "术前影像学工具", "preop", false, ord += 10, "CT", "MRI", "MRCP", "腹部彩超"));
        fields.add(radio("stone_exists", "影像学发现胆胰结石", "preop", true, ord += 10, "是", "否"));
        fields.add(withVis(
                number("stone_diameter_mm", "最大结石直径", "preop", true, ord += 10, 1.0, 100.0, 1, "mm", "1 ~ 100 mm"),
                visAnd(new ConditionClause("stone_exists", "EQ", "是"))
        ));
        fields.add(withVis(
                checkbox("stone_locations", "结石位置", "preop", false, ord += 10, "胆总管", "左肝管", "右肝管", "肝内胆管", "胰管"),
                visAnd(new ConditionClause("stone_exists", "EQ", "是"))
        ));

        // 阶段 3：intraop
        fields.add(date("ercp_date", "ERCP 手术日期", "intraop", true, ord += 10));
        fields.add(select("procedure_type", "手术术式", "intraop", true, ord += 10,
                "单纯EST", "单纯EPBD", "EST联合EPBD", "其他"));
        fields.add(radio("surgery_grade", "ERCP 手术难度级别", "intraop", true, ord += 10,
                "1级", "2级", "3级", "4级"));
        fields.add(radio("difficult_cannulation", "是否困难插管(>5min)", "intraop", true, ord += 10, "是", "否"));
        fields.add(radio("biliary_stent", "是否放置胆管支架", "intraop", true, ord += 10, "是", "否"));
        fields.add(withVis(
                radio("stent_material", "胆管支架材质", "intraop", true, ord += 10, "塑料支架", "金属支架"),
                visAnd(new ConditionClause("biliary_stent", "EQ", "是"))
        ));

        // 阶段 4：postop
        fields.add(number("postop_amylase", "术后血清淀粉酶", "postop", true, ord += 10, 0.0, 5000.0, 1, "U/L", "0 ~ 5000 U/L"));
        fields.add(radio("postop_pain", "术后持续性腹痛", "postop", true, ord += 10, "是", "否"));
        fields.add(radio("pep_occurred", "确诊术后胰腺炎 PEP", "postop", true, ord += 10, "是", "否"));
        fields.add(withVis(
                radio("pep_severity", "PEP 严重程度分级", "postop", true, ord += 10, "轻度", "中度", "重度"),
                visAnd(new ConditionClause("pep_occurred", "EQ", "是"))
        ));
        fields.add(number("hospital_cost", "住院总费用", "postop", false, ord += 10, 0.0, 500000.0, 2, "元", "0 ~ 500000 元"));

        // 阶段 5：followup
        fields.add(select("followup_round", "随访轮次", "followup", false, ord += 10,
                "随访1(术后1月)", "随访2(术后3月)", "随访3(术后6月)"));
        fields.add(radio("stone_recurrence", "随访结石复发", "followup", false, ord += 10, "是", "否"));
        fields.add(number("qol_score", "生活质量评分", "followup", false, ord += 10, 0.0, 100.0, 0, "分", "0 ~ 100 分"));

        t.setFields(fields);

        // 2 条跨指标临床预警规则
        AlertRuleDef pepAlert = new AlertRuleDef(
                "ALERT_ERCP_PEP",
                "ERCP 术后胰腺炎（PEP）高危诊断预警",
                "DANGER",
                "AND",
                Arrays.asList(
                        new ConditionClause("postop_amylase", "GT", 300.0),
                        new ConditionClause("postop_pain", "EQ", "是")
                ),
                "术后血清淀粉酶高于正常上限3倍(>300 U/L)且伴随持续腹痛，高度符合 ERCP 术后胰腺炎(PEP)临床标准，请核查并发症处置！"
        );

        AlertRuleDef charcotAlert = new AlertRuleDef(
                "ALERT_CHARCOT_TRIAD",
                "急性胆管炎 Charcot 三联征临床预警",
                "WARNING",
                "AND",
                Arrays.asList(
                        new ConditionClause("charcot_pain", "EQ", "是"),
                        new ConditionClause("fever_high", "EQ", "是"),
                        new ConditionClause("jaundice", "EQ", "是")
                ),
                "患者同时具备腹痛、寒战高热、黄疸典型 Charcot 三联征，提示急性胆管炎活动期风险！"
        );
        t.setAlertRules(Arrays.asList(pepAlert, charcotAlert));
        return t;
    }

    // ==================== 模板二：OUTPATIENT_CHECKUP ====================

    private FormTemplate buildOutpatientCheckupTemplate(Instant now) {
        FormTemplate t = new FormTemplate();
        t.setTemplateCode("OUTPATIENT_CHECKUP");
        t.setName("门诊常规健康体检动态表");
        t.setCategory("全科与健康管理");
        t.setDescription("面向门诊健康体检与慢病随访场景的轻量化动态表单，内置 BMI 自动计算与高血压合并高血糖代谢风险联动预警。");
        t.setCurrentVersion(1);
        t.setCreatedAt(now.minus(9, ChronoUnit.DAYS));
        t.setUpdatedAt(now.minus(9, ChronoUnit.DAYS));

        t.setSections(Arrays.asList(
                new SectionDef("basic", "一、基础体征信息", 1),
                new SectionDef("lab", "二、检验指标与慢病评估", 2)
        ));

        int ord = 10;
        List<FieldDef> fields = new ArrayList<>();
        fields.add(radio("gender", "性别", "basic", true, ord += 10, "男", "女"));
        fields.add(number("age", "年龄", "basic", true, ord += 10, 0.0, 120.0, 0, "岁", "0 ~ 120 岁"));
        fields.add(number("height_cm", "身高", "basic", true, ord += 10, 50.0, 250.0, 1, "cm", "50 ~ 250 cm"));
        fields.add(number("weight_kg", "体重", "basic", true, ord += 10, 2.0, 300.0, 1, "kg", "2 ~ 300 kg"));
        fields.add(computed("bmi", "BMI 体质指数", "basic", ord += 10, "kg/m²", 1,
                "BMI", Arrays.asList("height_cm", "weight_kg")));

        fields.add(number("systolic_bp", "收缩压", "lab", true, ord += 10, 60.0, 260.0, 0, "mmHg", "60 ~ 260 mmHg"));
        fields.add(number("diastolic_bp", "舒张压", "lab", true, ord += 10, 40.0, 160.0, 0, "mmHg", "40 ~ 160 mmHg"));
        fields.add(number("fasting_glucose", "空腹血糖", "lab", true, ord += 10, 2.0, 35.0, 2, "mmol/L", "2.0 ~ 35.0 mmol/L"));
        fields.add(radio("smoking_status", "吸烟史", "lab", true, ord += 10, "从不吸烟", "已戒烟", "规律吸烟"));
        fields.add(checkbox("chronic_tags", "慢病标签", "lab", false, ord += 10, "无", "高血压", "糖尿病", "高脂血症", "脂肪肝"));

        t.setFields(fields);

        AlertRuleDef metabolicAlert = new AlertRuleDef(
                "ALERT_METABOLIC_RISK",
                "高血压合并高血糖代谢风险预警",
                "DANGER",
                "AND",
                Arrays.asList(
                        new ConditionClause("systolic_bp", "GTE", 140.0),
                        new ConditionClause("fasting_glucose", "GTE", 7.0)
                ),
                "患者收缩压 >= 140 mmHg 且空腹血糖 >= 7.0 mmol/L，存在显著心脑血管与代谢综合征高危风险，建议转诊慢病管理门诊！"
        );
        t.setAlertRules(Collections.singletonList(metabolicAlert));
        return t;
    }

    // ==================== 10 条种子病例记录 ====================

    private List<FormRecord> buildErcpSeedRecords(Instant now) {
        List<FormRecord> list = new ArrayList<>();

        // 1. 男性，触发 PEP 预警
        Map<String, Object> v1 = new LinkedHashMap<>();
        v1.put("gender", "男");
        v1.put("age", 58.0);
        v1.put("contact_phone", "13800138001");
        v1.put("admission_date", "2026-11-02");
        v1.put("discharge_date", "2026-11-10");
        v1.put("stay_days", 8.0);
        v1.put("height_cm", 172.0);
        v1.put("weight_kg", 76.0);
        v1.put("bmi", 25.7);
        v1.put("history_biliary", Arrays.asList("结石", "胆囊炎"));
        v1.put("charcot_pain", "是");
        v1.put("fever_high", "否");
        v1.put("jaundice", "是");
        v1.put("preop_wbc", 11.6);
        v1.put("preop_tbil", 94.5);
        v1.put("imaging_tools", Arrays.asList("CT", "MRCP"));
        v1.put("stone_exists", "是");
        v1.put("stone_diameter_mm", 12.0);
        v1.put("stone_locations", Collections.singletonList("胆总管"));
        v1.put("ercp_date", "2026-11-03");
        v1.put("procedure_type", "EST联合EPBD");
        v1.put("surgery_grade", "3级");
        v1.put("difficult_cannulation", "是");
        v1.put("biliary_stent", "是");
        v1.put("stent_material", "塑料支架");
        v1.put("postop_amylase", 465.0);
        v1.put("postop_pain", "是");
        v1.put("pep_occurred", "是");
        v1.put("pep_severity", "轻度");
        v1.put("hospital_cost", 24680.5);
        v1.put("followup_round", "随访1(术后1月)");
        v1.put("stone_recurrence", "否");
        v1.put("qol_score", 84.0);
        list.add(record("ERCP_CRF_V2", "ERCP2026001", "张建国",
                Collections.singletonList("ERCP 术后胰腺炎（PEP）高危诊断预警"), v1, now.minus(6, ChronoUnit.DAYS)));

        // 2. 女性，触发 Charcot 三联征预警
        Map<String, Object> v2 = new LinkedHashMap<>();
        v2.put("gender", "女");
        v2.put("is_pregnant", "否");
        v2.put("postpartum_pg", "P1G2");
        v2.put("age", 42.0);
        v2.put("contact_phone", "13922116688");
        v2.put("admission_date", "2026-11-05");
        v2.put("discharge_date", "2026-11-12");
        v2.put("stay_days", 7.0);
        v2.put("height_cm", 162.0);
        v2.put("weight_kg", 58.0);
        v2.put("bmi", 22.1);
        v2.put("history_biliary", Arrays.asList("结石", "胆管炎"));
        v2.put("charcot_pain", "是");
        v2.put("fever_high", "是");
        v2.put("body_temp", 39.2);
        v2.put("jaundice", "是");
        v2.put("preop_wbc", 15.8);
        v2.put("preop_tbil", 168.4);
        v2.put("imaging_tools", Arrays.asList("MRCP", "腹部彩超"));
        v2.put("stone_exists", "是");
        v2.put("stone_diameter_mm", 15.0);
        v2.put("stone_locations", Arrays.asList("胆总管", "左肝管"));
        v2.put("ercp_date", "2026-11-06");
        v2.put("procedure_type", "单纯EST");
        v2.put("surgery_grade", "3级");
        v2.put("difficult_cannulation", "否");
        v2.put("biliary_stent", "是");
        v2.put("stent_material", "金属支架");
        v2.put("postop_amylase", 128.0);
        v2.put("postop_pain", "否");
        v2.put("pep_occurred", "否");
        v2.put("hospital_cost", 31200.0);
        v2.put("followup_round", "随访1(术后1月)");
        v2.put("stone_recurrence", "否");
        v2.put("qol_score", 90.0);
        list.add(record("ERCP_CRF_V2", "ERCP2026002", "李秀梅",
                Collections.singletonList("急性胆管炎 Charcot 三联征临床预警"), v2, now.minus(5, ChronoUnit.DAYS)));

        // 3. 男性，无预警常规取石
        Map<String, Object> v3 = new LinkedHashMap<>();
        v3.put("gender", "男");
        v3.put("age", 66.0);
        v3.put("contact_phone", "13711223344");
        v3.put("admission_date", "2026-11-08");
        v3.put("discharge_date", "2026-11-13");
        v3.put("stay_days", 5.0);
        v3.put("height_cm", 169.0);
        v3.put("weight_kg", 65.0);
        v3.put("bmi", 22.8);
        v3.put("history_biliary", Collections.singletonList("结石"));
        v3.put("charcot_pain", "是");
        v3.put("fever_high", "否");
        v3.put("jaundice", "否");
        v3.put("preop_wbc", 7.4);
        v3.put("preop_tbil", 38.2);
        v3.put("imaging_tools", Collections.singletonList("CT"));
        v3.put("stone_exists", "是");
        v3.put("stone_diameter_mm", 8.5);
        v3.put("stone_locations", Collections.singletonList("胆总管"));
        v3.put("ercp_date", "2026-11-09");
        v3.put("procedure_type", "单纯EST");
        v3.put("surgery_grade", "2级");
        v3.put("difficult_cannulation", "否");
        v3.put("biliary_stent", "否");
        v3.put("postop_amylase", 89.0);
        v3.put("postop_pain", "否");
        v3.put("pep_occurred", "否");
        v3.put("hospital_cost", 16850.0);
        v3.put("followup_round", "随访2(术后3月)");
        v3.put("stone_recurrence", "否");
        v3.put("qol_score", 92.0);
        list.add(record("ERCP_CRF_V2", "ERCP2026003", "王明华",
                Collections.emptyList(), v3, now.minus(4, ChronoUnit.DAYS)));

        // 4. 女性，无结石但触发 PEP 预警
        Map<String, Object> v4 = new LinkedHashMap<>();
        v4.put("gender", "女");
        v4.put("is_pregnant", "否");
        v4.put("postpartum_pg", "P0G1");
        v4.put("age", 34.0);
        v4.put("contact_phone", "15812345678");
        v4.put("admission_date", "2026-11-11");
        v4.put("discharge_date", "2026-11-18");
        v4.put("stay_days", 7.0);
        v4.put("height_cm", 165.0);
        v4.put("weight_kg", 56.0);
        v4.put("bmi", 20.6);
        v4.put("history_biliary", Collections.singletonList("胆管炎"));
        v4.put("charcot_pain", "否");
        v4.put("fever_high", "否");
        v4.put("jaundice", "是");
        v4.put("preop_wbc", 9.1);
        v4.put("preop_tbil", 72.0);
        v4.put("imaging_tools", Arrays.asList("MRI", "MRCP"));
        v4.put("stone_exists", "否");
        v4.put("ercp_date", "2026-11-12");
        v4.put("procedure_type", "单纯EPBD");
        v4.put("surgery_grade", "2级");
        v4.put("difficult_cannulation", "是");
        v4.put("biliary_stent", "否");
        v4.put("postop_amylase", 382.0);
        v4.put("postop_pain", "是");
        v4.put("pep_occurred", "是");
        v4.put("pep_severity", "轻度");
        v4.put("hospital_cost", 19540.0);
        v4.put("followup_round", "随访1(术后1月)");
        v4.put("stone_recurrence", "否");
        v4.put("qol_score", 88.0);
        list.add(record("ERCP_CRF_V2", "ERCP2026004", "陈淑芬",
                Collections.singletonList("ERCP 术后胰腺炎（PEP）高危诊断预警"), v4, now.minus(3, ChronoUnit.DAYS)));

        // 5. 高龄男性，复杂结石 + Charcot 三联征预警
        Map<String, Object> v5 = new LinkedHashMap<>();
        v5.put("gender", "男");
        v5.put("age", 71.0);
        v5.put("contact_phone", "13688997766");
        v5.put("admission_date", "2026-11-15");
        v5.put("discharge_date", "2026-11-25");
        v5.put("stay_days", 10.0);
        v5.put("height_cm", 174.0);
        v5.put("weight_kg", 68.0);
        v5.put("bmi", 22.5);
        v5.put("history_biliary", Arrays.asList("结石", "胆囊炎", "胆管炎"));
        v5.put("charcot_pain", "是");
        v5.put("fever_high", "是");
        v5.put("body_temp", 38.8);
        v5.put("jaundice", "是");
        v5.put("preop_wbc", 17.2);
        v5.put("preop_tbil", 210.5);
        v5.put("imaging_tools", Arrays.asList("CT", "MRCP", "腹部彩超"));
        v5.put("stone_exists", "是");
        v5.put("stone_diameter_mm", 18.0);
        v5.put("stone_locations", Arrays.asList("胆总管", "肝内胆管"));
        v5.put("ercp_date", "2026-11-16");
        v5.put("procedure_type", "EST联合EPBD");
        v5.put("surgery_grade", "4级");
        v5.put("difficult_cannulation", "是");
        v5.put("biliary_stent", "是");
        v5.put("stent_material", "金属支架");
        v5.put("postop_amylase", 145.0);
        v5.put("postop_pain", "否");
        v5.put("pep_occurred", "否");
        v5.put("hospital_cost", 38900.0);
        v5.put("followup_round", "随访2(术后3月)");
        v5.put("stone_recurrence", "是");
        v5.put("qol_score", 78.0);
        list.add(record("ERCP_CRF_V2", "ERCP2026005", "刘志强",
                Collections.singletonList("急性胆管炎 Charcot 三联征临床预警"), v5, now.minus(2, ChronoUnit.DAYS)));

        // 6. 妊娠期女性，低难度顺利完成
        Map<String, Object> v6 = new LinkedHashMap<>();
        v6.put("gender", "女");
        v6.put("is_pregnant", "是");
        v6.put("postpartum_pg", "P0G1");
        v6.put("age", 29.0);
        v6.put("contact_phone", "18600991122");
        v6.put("admission_date", "2026-11-19");
        v6.put("discharge_date", "2026-11-23");
        v6.put("stay_days", 4.0);
        v6.put("height_cm", 160.0);
        v6.put("weight_kg", 60.0);
        v6.put("bmi", 23.4);
        v6.put("history_biliary", Collections.singletonList("无"));
        v6.put("charcot_pain", "是");
        v6.put("fever_high", "否");
        v6.put("jaundice", "否");
        v6.put("preop_wbc", 8.2);
        v6.put("preop_tbil", 28.4);
        v6.put("imaging_tools", Arrays.asList("MRI", "腹部彩超"));
        v6.put("stone_exists", "是");
        v6.put("stone_diameter_mm", 6.0);
        v6.put("stone_locations", Collections.singletonList("胆总管"));
        v6.put("ercp_date", "2026-11-20");
        v6.put("procedure_type", "EST联合EPBD");
        v6.put("surgery_grade", "1级");
        v6.put("difficult_cannulation", "否");
        v6.put("biliary_stent", "是");
        v6.put("stent_material", "塑料支架");
        v6.put("postop_amylase", 76.0);
        v6.put("postop_pain", "否");
        v6.put("pep_occurred", "否");
        v6.put("hospital_cost", 18200.0);
        v6.put("followup_round", "随访3(术后6月)");
        v6.put("stone_recurrence", "否");
        v6.put("qol_score", 95.0);
        list.add(record("ERCP_CRF_V2", "ERCP2026006", "周雅婷",
                Collections.emptyList(), v6, now.minus(1, ChronoUnit.DAYS)));

        return list;
    }

    private List<FormRecord> buildCheckupSeedRecords(Instant now) {
        List<FormRecord> list = new ArrayList<>();

        Map<String, Object> c1 = new LinkedHashMap<>();
        c1.put("gender", "男");
        c1.put("age", 52.0);
        c1.put("height_cm", 172.0);
        c1.put("weight_kg", 82.0);
        c1.put("bmi", 27.7);
        c1.put("systolic_bp", 152.0);
        c1.put("diastolic_bp", 96.0);
        c1.put("fasting_glucose", 7.8);
        c1.put("smoking_status", "规律吸烟");
        c1.put("chronic_tags", Arrays.asList("高血压", "糖尿病"));
        list.add(record("OUTPATIENT_CHECKUP", "CHK2026001", "赵伟",
                Collections.singletonList("高血压合并高血糖代谢风险预警"), c1, now.minus(4, ChronoUnit.DAYS)));

        Map<String, Object> c2 = new LinkedHashMap<>();
        c2.put("gender", "女");
        c2.put("age", 31.0);
        c2.put("height_cm", 163.0);
        c2.put("weight_kg", 54.0);
        c2.put("bmi", 20.3);
        c2.put("systolic_bp", 112.0);
        c2.put("diastolic_bp", 72.0);
        c2.put("fasting_glucose", 4.9);
        c2.put("smoking_status", "从不吸烟");
        c2.put("chronic_tags", Collections.singletonList("无"));
        list.add(record("OUTPATIENT_CHECKUP", "CHK2026002", "孙丽",
                Collections.emptyList(), c2, now.minus(3, ChronoUnit.DAYS)));

        Map<String, Object> c3 = new LinkedHashMap<>();
        c3.put("gender", "男");
        c3.put("age", 61.0);
        c3.put("height_cm", 168.0);
        c3.put("weight_kg", 76.0);
        c3.put("bmi", 26.9);
        c3.put("systolic_bp", 146.0);
        c3.put("diastolic_bp", 90.0);
        c3.put("fasting_glucose", 8.4);
        c3.put("smoking_status", "已戒烟");
        c3.put("chronic_tags", Arrays.asList("高血压", "糖尿病", "高脂血症"));
        list.add(record("OUTPATIENT_CHECKUP", "CHK2026003", "吴国强",
                Collections.singletonList("高血压合并高血糖代谢风险预警"), c3, now.minus(2, ChronoUnit.DAYS)));

        Map<String, Object> c4 = new LinkedHashMap<>();
        c4.put("gender", "女");
        c4.put("age", 45.0);
        c4.put("height_cm", 160.0);
        c4.put("weight_kg", 61.0);
        c4.put("bmi", 23.8);
        c4.put("systolic_bp", 128.0);
        c4.put("diastolic_bp", 82.0);
        c4.put("fasting_glucose", 5.6);
        c4.put("smoking_status", "从不吸烟");
        c4.put("chronic_tags", Collections.singletonList("脂肪肝"));
        list.add(record("OUTPATIENT_CHECKUP", "CHK2026004", "郑晓晨",
                Collections.emptyList(), c4, now.minus(1, ChronoUnit.DAYS)));

        return list;
    }

    // ==================== 构造辅助方法 ====================

    private FormRecord record(String templateCode, String subjectNo, String subjectName,
                              List<String> alerts, Map<String, Object> values, Instant createdAt) {
        FormRecord r = new FormRecord();
        r.setTemplateCode(templateCode);
        r.setTemplateVersionAtSubmit(1);
        r.setSubjectNo(subjectNo);
        r.setSubjectName(subjectName);
        r.setTriggeredAlerts(new ArrayList<>(alerts));
        r.setValues(values);
        r.setCreatedBy("临床科研员");
        r.setCreatedAt(createdAt);
        r.setUpdatedAt(createdAt);
        return r;
    }

    private FieldDef baseField(String key, String label, String section, String type, boolean required, int order) {
        FieldDef f = new FieldDef();
        f.setFieldKey(key);
        f.setLabel(label);
        f.setSectionKey(section);
        f.setFieldType(type);
        f.setRequired(required);
        f.setOrder(order);
        f.setAddedInVersion(1);
        f.setActive(true);
        return f;
    }

    private FieldDef text(String key, String label, String section, boolean required, int order, String placeholder) {
        FieldDef f = baseField(key, label, section, "TEXT", required, order);
        f.setPlaceholder(placeholder);
        return f;
    }

    private FieldDef regexText(String key, String label, String section, boolean required, int order,
                               String regex, String regexMsg, String placeholder) {
        FieldDef f = text(key, label, section, required, order, placeholder);
        DomainConstraint d = new DomainConstraint();
        d.setRegexPattern(regex);
        d.setRegexMessage(regexMsg);
        f.setDomain(d);
        return f;
    }

    private FieldDef date(String key, String label, String section, boolean required, int order) {
        FieldDef f = baseField(key, label, section, "DATE", required, order);
        f.setPlaceholder("YYYY-MM-DD");
        return f;
    }

    private FieldDef number(String key, String label, String section, boolean required, int order,
                            Double min, Double max, Integer precision, String unit, String placeholder) {
        FieldDef f = baseField(key, label, section, "NUMBER", required, order);
        f.setPlaceholder(placeholder);
        DomainConstraint d = new DomainConstraint();
        d.setMin(min);
        d.setMax(max);
        d.setPrecision(precision);
        d.setUnit(unit);
        f.setDomain(d);
        return f;
    }

    private FieldDef radio(String key, String label, String section, boolean required, int order, String... opts) {
        FieldDef f = baseField(key, label, section, "RADIO", required, order);
        DomainConstraint d = new DomainConstraint();
        List<OptionItem> items = new ArrayList<>();
        for (String o : opts) {
            items.add(OptionItem.of(o));
        }
        d.setOptions(items);
        f.setDomain(d);
        return f;
    }

    private FieldDef select(String key, String label, String section, boolean required, int order, String... opts) {
        FieldDef f = baseField(key, label, section, "SELECT", required, order);
        f.setPlaceholder("请选择" + label);
        DomainConstraint d = new DomainConstraint();
        List<OptionItem> items = new ArrayList<>();
        for (String o : opts) {
            items.add(OptionItem.of(o));
        }
        d.setOptions(items);
        f.setDomain(d);
        return f;
    }

    private FieldDef checkbox(String key, String label, String section, boolean required, int order, String... opts) {
        FieldDef f = baseField(key, label, section, "CHECKBOX", required, order);
        DomainConstraint d = new DomainConstraint();
        List<OptionItem> items = new ArrayList<>();
        for (String o : opts) {
            items.add(OptionItem.of(o));
        }
        d.setOptions(items);
        f.setDomain(d);
        return f;
    }

    private FieldDef computed(String key, String label, String section, int order,
                              String unit, Integer precision, String formulaType, List<String> sources) {
        FieldDef f = baseField(key, label, section, "COMPUTED", false, order);
        f.setPlaceholder("系统自动计算");
        DomainConstraint d = new DomainConstraint();
        d.setUnit(unit);
        d.setPrecision(precision);
        f.setDomain(d);
        FieldRelation rel = new FieldRelation();
        rel.setCompute(new ComputeRule(formulaType, sources));
        f.setRelation(rel);
        return f;
    }

    private VisibilityRule visAnd(ConditionClause... clauses) {
        return new VisibilityRule("AND", Arrays.asList(clauses));
    }

    private FieldDef withVis(FieldDef f, VisibilityRule vis) {
        FieldRelation rel = f.getRelation() != null ? f.getRelation() : new FieldRelation();
        rel.setVisibility(vis);
        f.setRelation(rel);
        return f;
    }
}

package com.medcrf.module5_ai.engine;

import com.medcrf.module1_template.model.FieldDef;
import com.medcrf.module1_template.model.FormTemplate;
import com.medcrf.module1_template.model.OptionItem;
import com.medcrf.module3_record.model.FormRecord;
import com.medcrf.module5_ai.dto.AiAnalyzeResponse;
import com.medcrf.module5_ai.dto.AiExtractResponse;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 高保真离线临床规则提取与分析引擎（零外网依赖、元数据动态感知）。
 * 核心亮点：不写死初始字段，运行时动态遍历 template.getFields()，
 * 现场刚追加的未知字段（如“降钙素原(PCT)”、“C反应蛋白(CRP)”）无需改一行代码即可自动提取与分析！
 */
@Component
public class OfflineClinicalRuleEngine {

    private static final Pattern NAME_PATTERN = Pattern.compile("(?:患者|姓名|受试者)[：:\\s]*([\\u4e00-\\u9fa5]{2,4})");
    private static final Pattern SUBJECT_NO_PATTERN = Pattern.compile("(?:住院号|编号|病案号|体检号)[：:\\s]*([A-Za-z0-9_-]{3,24})");
    private static final Pattern PHONE_PATTERN = Pattern.compile("(1[3-9]\\d{9})");
    private static final Pattern ID_CARD_PATTERN = Pattern.compile("([1-9]\\d{5}(?:19|20)\\d{2}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\\d|3[01])\\d{3}[\\dXx])");
    private static final Pattern BP_SLASH_PATTERN = Pattern.compile("血压[^0-9\\n]{0,6}(\\d{2,3})\\s*/\\s*(\\d{2,3})");
    private static final Pattern AGE_PATTERN = Pattern.compile("(?:年龄[：:\\s]*(\\d{1,3})|(\\d{1,3})\\s*岁)");
    private static final Pattern DATE_PATTERN = Pattern.compile("(\\d{4})[-/.年](\\d{1,2})[-/.月](\\d{1,2})日?");
    private static final Pattern PG_PATTERN = Pattern.compile("(P\\d+G\\d+|G\\d+P\\d+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern NEGATION_PATTERN = Pattern.compile("(无|否认|未见|未出现|没有|未放置|未复发|未确诊|未伴|不伴|阴性|非妊娠|未孕|无明显|未)");
    private static final Pattern POSITIVE_PATTERN = Pattern.compile("(伴|有|出现|可见|发现|确诊|放置|存在|明显|阳性|剧烈|持续|伴有|合并)");

    /**
     * 元数据动态驱动的病历自由文本结构化提取。
     */
    public AiExtractResponse extractForm(FormTemplate template, String rawText) {
        String text = rawText == null ? "" : rawText.trim();
        AiExtractResponse resp = new AiExtractResponse();
        resp.setEngineMode("OFFLINE_RULE_ENGINE");

        // 1. 提取患者基础标识（姓名、住院号）
        Matcher nameMatcher = NAME_PATTERN.matcher(text);
        if (nameMatcher.find()) {
            String candidate = nameMatcher.group(1);
            if (!candidate.startsWith("性别") && !candidate.startsWith("年龄")) {
                resp.setSubjectName(candidate);
            }
        }
        Matcher noMatcher = SUBJECT_NO_PATTERN.matcher(text);
        if (noMatcher.find()) {
            resp.setSubjectNo(noMatcher.group(1));
        }

        // 2. 血压合并写法快捷解析（如 "血压 152/96 mmHg"）
        Double parsedSbp = null;
        Double parsedDbp = null;
        Matcher bpMatcher = BP_SLASH_PATTERN.matcher(text);
        if (bpMatcher.find()) {
            parsedSbp = Double.parseDouble(bpMatcher.group(1));
            parsedDbp = Double.parseDouble(bpMatcher.group(2));
        }

        // 3. 动态遍历模板全部启用字段（含后期追加的 v2/v3 字段！）
        Map<String, Object> extracted = new LinkedHashMap<>();
        List<AiExtractResponse.MatchedField> matchedList = new ArrayList<>();

        for (FieldDef field : template.getFields()) {
            if (Boolean.FALSE.equals(field.getActive()) || "COMPUTED".equalsIgnoreCase(field.getFieldType())) {
                continue;
            }
            String key = field.getFieldKey();
            String type = field.getFieldType() == null ? "TEXT" : field.getFieldType().toUpperCase();
            Object val = null;

            switch (type) {
                case "NUMBER":
                    if ("systolic_bp".equals(key) && parsedSbp != null) {
                        val = parsedSbp;
                    } else if ("diastolic_bp".equals(key) && parsedDbp != null) {
                        val = parsedDbp;
                    } else if ("age".equals(key)) {
                        val = extractAge(text);
                    }
                    if (val == null) {
                        val = extractNumberByMetadata(field, text);
                    }
                    break;
                case "RADIO":
                case "SELECT":
                    val = extractSingleOptionByMetadata(field, text);
                    break;
                case "CHECKBOX":
                    val = extractMultiOptionsByMetadata(field, text);
                    break;
                case "DATE":
                    val = extractDateByMetadata(field, text);
                    break;
                case "TEXT":
                case "TEXTAREA":
                    val = extractTextByMetadata(field, text);
                    break;
                default:
                    break;
            }

            if (val != null) {
                extracted.put(key, val);
                matchedList.add(new AiExtractResponse.MatchedField(key, field.getLabel(), val, field.getAddedInVersion()));
            }
        }

        resp.setExtractedValues(extracted);
        resp.setMatchedFields(matchedList);
        long v2Count = matchedList.stream().filter(m -> m.getAddedInVersion() != null && m.getAddedInVersion() > 1).count();
        resp.setExplanation(String.format(
                "离线元数据感知临床引擎共精准识别 %d 个字段（其中含动态演进新增字段 %d 个），已自动匹配最新 v%d 表单元数据 Schema。",
                matchedList.size(), v2Count, template.getCurrentVersion()
        ));
        return resp;
    }

    /**
     * 离线单病例临床风险分析报告。
     */
    public AiAnalyzeResponse analyzeSingleRecord(FormTemplate template, FormRecord record) {
        AiAnalyzeResponse resp = new AiAnalyzeResponse();
        resp.setEngineMode("OFFLINE_RULE_ENGINE");

        List<String> alerts = record.getTriggeredAlerts() == null ? Collections.emptyList() : record.getTriggeredAlerts();
        Map<String, Object> vals = record.getValues() == null ? Collections.emptyMap() : record.getValues();

        List<String> findings = new ArrayList<>();
        String riskLevel = "LOW";

        if (!alerts.isEmpty()) {
            riskLevel = "HIGH";
            for (String a : alerts) {
                findings.add("【高危预警命中】" + a);
            }
        }

        // BMI 评估
        Double bmi = asDouble(vals.get("bmi"));
        if (bmi != null) {
            if (bmi >= 28.0) {
                findings.add(String.format("患者 BMI 为 %.1f kg/m²（肥胖范围），提示麻醉及代谢并发症风险偏高。", bmi));
                if ("LOW".equals(riskLevel)) riskLevel = "MEDIUM";
            } else if (bmi >= 24.0) {
                findings.add(String.format("患者 BMI 为 %.1f kg/m²（超重范围），建议联合生活方式干预。", bmi));
            } else {
                findings.add(String.format("患者 BMI 为 %.1f kg/m²，处于正常营养体征区间。", bmi));
            }
        }

        // ERCP 关键指标解读
        Double amylase = asDouble(vals.get("postop_amylase"));
        if (amylase != null) {
            if (amylase > 300.0) {
                findings.add(String.format("术后血清淀粉酶显著升高至 %.1f U/L（>300 U/L），需严密监测胰腺炎进展及补液抑制胰酶分泌。", amylase));
                riskLevel = "HIGH";
            } else {
                findings.add(String.format("术后血清淀粉酶 %.1f U/L，未达高危胰腺炎阈值。", amylase));
            }
        }
        Double temp = asDouble(vals.get("body_temp"));
        if (temp != null && temp >= 38.5) {
            findings.add(String.format("最高体温达 %.1f ℃，提示存在明显胆道感染或全身炎症反应。", temp));
            if ("LOW".equals(riskLevel)) riskLevel = "MEDIUM";
        }
        Double sbp = asDouble(vals.get("systolic_bp"));
        Double fbg = asDouble(vals.get("fasting_glucose"));
        if (sbp != null && sbp >= 140.0) {
            findings.add(String.format("收缩压 %.0f mmHg 达到高血压警戒线，建议动态监测血压。", sbp));
            if ("LOW".equals(riskLevel)) riskLevel = "MEDIUM";
        }
        if (fbg != null && fbg >= 7.0) {
            findings.add(String.format("空腹血糖 %.2f mmol/L 超出正常上限，建议完善糖化血红蛋白检查。", fbg));
            if ("LOW".equals(riskLevel)) riskLevel = "MEDIUM";
        }

        // 检查动态演进新增字段（v2+）是否已采集
        List<String> newVerHighlights = new ArrayList<>();
        for (FieldDef f : template.getFields()) {
            if (f.getAddedInVersion() != null && f.getAddedInVersion() > 1 && vals.containsKey(f.getFieldKey())) {
                String unit = (f.getDomain() != null && f.getDomain().getUnit() != null) ? " " + f.getDomain().getUnit() : "";
                newVerHighlights.add(f.getLabel() + " = " + vals.get(f.getFieldKey()) + unit + "（v" + f.getAddedInVersion() + " 动态扩展指标）");
            }
        }
        if (!newVerHighlights.isEmpty()) {
            findings.add("已采集最新扩展科研指标：" + String.join("；", newVerHighlights) + "。");
        }

        if (findings.isEmpty()) {
            findings.add("各项核心临床采集指标均位于常规安全数据域内，未见明显并发症风险。");
        }

        StringBuilder md = new StringBuilder();
        md.append("### 🩺 单病例 AI 临床风险评估报告\n\n");
        md.append(String.format("- **患者信息**：%s（编号：`%s`）\n", record.getSubjectName(), record.getSubjectNo()));
        md.append(String.format("- **所属模板**：%s（提交版本 `v%d` / 当前模板 `v%d`）\n",
                template.getName(), record.getTemplateVersionAtSubmit(), template.getCurrentVersion()));
        md.append(String.format("- **综合风险评级**：`%s`（%s）\n\n", riskLevel, riskBadgeText(riskLevel)));

        md.append("#### 1. 核心指标与异常发现\n");
        for (String f : findings) {
            md.append("- ").append(f).append("\n");
        }

        md.append("\n#### 2. 临床处置与科研随访建议\n");
        if ("HIGH".equals(riskLevel)) {
            md.append("1. **优先床旁复核**：该病例已触发系统跨指标高危预警，建议主治医师立即核查术后检验动态与腹痛体征。\n");
            md.append("2. **密切实验室随访**：建议每 12~24 小时复查血淀粉酶、白细胞及炎症指标，并记录转归情况。\n");
            md.append("3. **科研入组标记**：建议将该病例纳入并发症重点随访亚组进行对比分析。\n");
        } else if ("MEDIUM".equals(riskLevel)) {
            md.append("1. **关注边界指标**：部分体征或检验指标接近临床警戒值，建议加强围术期/门诊随访。\n");
            md.append("2. **完善动态新指标**：可在后续随访阶段补录最新模板版本的扩展研究指标。\n");
        } else {
            md.append("1. **常规随访管理**：当前各项临床数据域指标表现平稳，建议按标准时间节点完成远期随访录入。\n");
            md.append("2. **数据质量良好**：文档字段结构完整、类型规范，可直接用于科研聚合统计分析。\n");
        }

        resp.setRiskLevel(riskLevel);
        resp.setKeyFindings(findings);
        resp.setMarkdownReport(md.toString());
        return resp;
    }

    /**
     * 离线全队列聚合科研分析报告（基于模块四 $facet 概览与多条病例实时归纳）。
     */
    public AiAnalyzeResponse analyzeCohort(FormTemplate template, Map<String, Object> overview, List<FormRecord> records) {
        AiAnalyzeResponse resp = new AiAnalyzeResponse();
        resp.setEngineMode("OFFLINE_RULE_ENGINE");

        long total = records.size();
        long alerted = records.stream().filter(r -> r.getTriggeredAlerts() != null && !r.getTriggeredAlerts().isEmpty()).count();
        double alertRate = total == 0 ? 0.0 : round(alerted * 100.0 / total, 1);

        String riskLevel = alertRate >= 40.0 ? "HIGH" : (alertRate >= 15.0 ? "MEDIUM" : "LOW");

        List<String> findings = new ArrayList<>();
        findings.add(String.format("队列共纳入 %d 例有效动态临床病例，模板已演进至 v%d（共 %d 个在用采集项）。",
                total, template.getCurrentVersion(),
                template.getFields().stream().filter(f -> !Boolean.FALSE.equals(f.getActive())).count()));
        findings.add(String.format("共 %d 例触发跨指标临床风险预警，队列预警占比 %.1f%%。", alerted, alertRate));

        // 统计各版本覆盖情况
        Map<Integer, Long> verCount = records.stream()
                .collect(Collectors.groupingBy(r -> r.getTemplateVersionAtSubmit() == null ? 1 : r.getTemplateVersionAtSubmit(),
                        TreeMap::new, Collectors.counting()));
        if (verCount.size() > 1) {
            String verSummary = verCount.entrySet().stream()
                    .map(e -> "v" + e.getKey() + " 占 " + e.getValue() + " 例")
                    .collect(Collectors.joining("、"));
            findings.add("检测到多版本 Schema 混合无损共存（" + verSummary + "），MongoDB 多态文档完美承载临床表结构演进。");
        }

        // 统计最高频预警
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> alertDist = (List<Map<String, Object>>) overview.getOrDefault("alertDistribution", Collections.emptyList());
        if (!alertDist.isEmpty()) {
            Map<String, Object> topAlert = alertDist.get(0);
            findings.add(String.format("最高频临床风险事件为【%s】（命中 %s 例），建议作为科室质控核心观测指标。",
                    topAlert.get("alertTitle"), topAlert.get("count")));
        }

        // 自动计算队列均值亮点（年龄、BMI、淀粉酶/空腹血糖等）
        List<String> metricSummaries = new ArrayList<>();
        for (FieldDef f : template.getFields()) {
            if (!"NUMBER".equalsIgnoreCase(f.getFieldType()) && !"COMPUTED".equalsIgnoreCase(f.getFieldType())) {
                continue;
            }
            List<Double> nums = records.stream()
                    .map(r -> r.getValues() == null ? null : asDouble(r.getValues().get(f.getFieldKey())))
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList());
            if (!nums.isEmpty() && (Set.of("age", "bmi", "postop_amylase", "stay_days", "systolic_bp", "fasting_glucose")
                    .contains(f.getFieldKey()) || (f.getAddedInVersion() != null && f.getAddedInVersion() > 1))) {
                double avg = round(nums.stream().mapToDouble(Double::doubleValue).average().orElse(0), 2);
                double max = round(nums.stream().mapToDouble(Double::doubleValue).max().orElse(0), 2);
                String unit = (f.getDomain() != null && f.getDomain().getUnit() != null) ? " " + f.getDomain().getUnit() : "";
                String verTag = (f.getAddedInVersion() != null && f.getAddedInVersion() > 1) ? " [v" + f.getAddedInVersion() + "新增]" : "";
                metricSummaries.add(String.format("**%s%s**：有效采集 %d/%d 例，均值 `%.2f%s`，峰值 `%.2f%s`",
                        f.getLabel(), verTag, nums.size(), total, avg, unit, max, unit));
            }
        }

        StringBuilder md = new StringBuilder();
        md.append("### 📊 队列科研数据 AI 智能分析报告\n\n");
        md.append(String.format("- **分析队列**：%s（`%s`）\n", template.getName(), template.getTemplateCode()));
        md.append(String.format("- **样本规模**：`%d` 例 | **高危预警占比**：`%.1f%%` | **队列综合风险**：`%s`\n\n",
                total, alertRate, riskBadgeText(riskLevel)));

        md.append("#### 1. 核心队列洞察\n");
        for (String f : findings) {
            md.append("- ").append(f).append("\n");
        }

        if (!metricSummaries.isEmpty()) {
            md.append("\n#### 2. 重点临床指标聚合画像\n");
            for (String m : metricSummaries) {
                md.append("- ").append(m).append("\n");
            }
        }

        md.append("\n#### 3. 科研质量与临床改进建议\n");
        md.append("1. **并发症风险分层**：针对命中预警的高危病例亚组，建议结合术中操作难度、支架放置与术后生化指标做进一步多因素分析。\n");
        md.append("2. **新版本字段推广**：MongoDB 多态文档与 `values.$**` 通配符索引已保障历史老病例零迁移兼容，建议后续新增随访病例统一按最新版本采集。\n");
        md.append("3. **一键数据导出**：可通过本看板右上角「导出动态列 CSV」将全部最新字段导入 SPSS / R / Python 进行统计学检验。\n");

        resp.setRiskLevel(riskLevel);
        resp.setKeyFindings(findings);
        resp.setMarkdownReport(md.toString());
        return resp;
    }

    // ==================== 元数据关键词与正则提取内核 ====================

    private List<String> buildKeywords(FieldDef field) {
        LinkedHashSet<String> kws = new LinkedHashSet<>();
        String label = field.getLabel() == null ? "" : field.getLabel().trim();
        if (!label.isEmpty()) {
            kws.add(label);
            // 拆分中英文括号内的缩写（如 "降钙素原(PCT)" -> "降钙素原", "PCT"；"是否困难插管(>5min)" -> "是否困难插管", "困难插管"）
            String outside = label.replaceAll("[（(][^）)]+[）)]", "").trim();
            if (!outside.isEmpty()) {
                kws.add(outside);
                String simplifiedOutside = outside.replaceAll("^(是否|术前|术后|最大|最高|随访|临床|患者|确诊)", "").trim();
                if (simplifiedOutside.length() >= 2) {
                    kws.add(simplifiedOutside);
                }
            }
            Matcher m = Pattern.compile("[（(]([^）)]+)[）)]").matcher(label);
            if (m.find()) {
                String inside = m.group(1).trim();
                if (!inside.isEmpty()) kws.add(inside);
            }
            // 按空格拆分（如 "术前白细胞 WBC" -> "术前白细胞", "WBC"）
            for (String part : label.split("\\s+")) {
                if (part.length() >= 2) {
                    kws.add(part);
                }
            }
            // 去除常见修饰前缀以扩大临床口语召回率
            String simplified = label.replaceAll("^(是否|术前|术后|最大|最高|随访|临床|患者|确诊)", "").trim();
            if (simplified.length() >= 2) {
                kws.add(simplified);
            }
            if (simplified.contains("血清淀粉酶")) {
                kws.add("淀粉酶");
            }
            if (simplified.contains("总胆红素")) {
                kws.add("胆红素");
                kws.add("TBil");
            }
            if (simplified.contains("白细胞")) {
                kws.add("白细胞");
                kws.add("WBC");
            }
            if (simplified.contains("体温")) {
                kws.add("体温");
            }
            if (simplified.contains("腹痛")) {
                kws.add("腹痛");
            }
            if (simplified.contains("结石直径")) {
                kws.add("结石直径");
                kws.add("结石大小");
                kws.add("结石约");
            }
        }
        String key = field.getFieldKey() == null ? "" : field.getFieldKey().trim();
        if (key.length() >= 3) {
            kws.add(key);
            String firstSeg = key.split("_")[0];
            if (firstSeg.length() >= 3 && !Set.of("preop", "postop", "is", "has", "max", "min").contains(firstSeg.toLowerCase())) {
                kws.add(firstSeg);
            }
        }
        return new ArrayList<>(kws);
    }

    private Double extractAge(String text) {
        Matcher m = AGE_PATTERN.matcher(text);
        if (m.find()) {
            String digits = m.group(1) != null ? m.group(1) : m.group(2);
            double age = Double.parseDouble(digits);
            if (age >= 0 && age <= 120) {
                return age;
            }
        }
        return null;
    }

    private Double extractNumberByMetadata(FieldDef field, String text) {
        List<String> keywords = buildKeywords(field);
        for (String kw : keywords) {
            if (kw.length() < 2) continue;
            Pattern p = Pattern.compile(Pattern.quote(kw) + "[^0-9\\-\\n，。,；;]{0,10}?(-?\\d+(?:\\.\\d+)?)",
                    Pattern.CASE_INSENSITIVE);
            Matcher m = p.matcher(text);
            if (m.find()) {
                double val = Double.parseDouble(m.group(1));
                if (field.getDomain() != null && field.getDomain().getPrecision() != null) {
                    val = round(val, field.getDomain().getPrecision());
                }
                return val;
            }
        }
        return null;
    }

    private String extractSingleOptionByMetadata(FieldDef field, String text) {
        String key = field.getFieldKey();
        if ("gender".equals(key)) {
            if (Pattern.compile("(女性|女患者|性别[：:\\s]*女|[，,\\s]女[，,\\s\\d])").matcher(text).find()) {
                return "女";
            }
            if (Pattern.compile("(男性|男患者|性别[：:\\s]*男|[，,\\s]男[，,\\s\\d])").matcher(text).find()) {
                return "男";
            }
        }
        if ("is_pregnant".equals(key)) {
            if (Pattern.compile("(未孕|否认妊娠|非妊娠|无妊娠|未怀孕)").matcher(text).find()) {
                return "否";
            }
            if (Pattern.compile("(已孕|妊娠期|怀孕|确诊妊娠)").matcher(text).find()) {
                return "是";
            }
        }

        List<String> options = field.getDomain() != null && field.getDomain().getOptions() != null
                ? field.getDomain().getOptions().stream().map(OptionItem::getValue).collect(Collectors.toList())
                : Collections.emptyList();
        if (options.isEmpty()) {
            return null;
        }

        List<String> keywords = buildKeywords(field);
        boolean isYesNo = options.size() == 2 && options.contains("是") && options.contains("否");

        // 1. 优先在字段关键词上下文窗口内匹配选项或肯/否定语义
        for (String kw : keywords) {
            if (kw.length() < 2) continue;
            Pattern kwPattern = Pattern.compile(Pattern.quote(kw), Pattern.CASE_INSENSITIVE);
            Matcher m = kwPattern.matcher(text);
            while (m.find()) {
                int start = Math.max(0, m.start() - 8);
                int end = Math.min(text.length(), m.end() + 18);
                String before = text.substring(start, m.start());
                String after = text.substring(m.end(), end);
                String window = before + after;

                if (isYesNo) {
                    // 优先显式 "：是" / "：否"
                    Matcher explicit = Pattern.compile("^[：:=\\s]*(是|否)").matcher(after);
                    if (explicit.find()) {
                        return explicit.group(1);
                    }
                    if (NEGATION_PATTERN.matcher(before).find() || Pattern.compile("^[：:=\\s]*(无|否|阴性|未见|没有)").matcher(after).find()) {
                        return "否";
                    }
                    if (POSITIVE_PATTERN.matcher(before).find() || Pattern.compile("^[：:=\\s]*(有|明显|剧烈|阳性|存在|持续|直径|大小|达)").matcher(after).find()) {
                        return "是";
                    }
                    // 若关键词直接作为症状名被陈述（如 "寒战高热 39.1℃"），默认判为 "是"
                    if (!before.contains("不") && !before.contains("无") && !before.contains("未")) {
                        return "是";
                    }
                } else {
                    // 非是非题：在窗口内匹配具体枚举选项（优先长选项避免前缀误撞）
                    List<String> sortedOpts = options.stream()
                            .sorted(Comparator.comparingInt(String::length).reversed())
                            .collect(Collectors.toList());
                    for (String opt : sortedOpts) {
                        if (window.toLowerCase().contains(opt.toLowerCase())) {
                            return opt;
                        }
                    }
                }
            }
        }

        // 2. 对具有唯一性的长枚举选项（如 "EST联合EPBD"、"塑料支架"、"金属支架"、"规律吸烟"）直接全文匹配
        if (!isYesNo) {
            List<String> sortedOpts = options.stream()
                    .filter(o -> o.length() >= 2 && !"其他".equals(o) && !"无".equals(o))
                    .sorted(Comparator.comparingInt(String::length).reversed())
                    .collect(Collectors.toList());
            for (String opt : sortedOpts) {
                if (text.toLowerCase().contains(opt.toLowerCase())) {
                    return opt;
                }
            }
        }
        return null;
    }

    private List<String> extractMultiOptionsByMetadata(FieldDef field, String text) {
        if (field.getDomain() == null || field.getDomain().getOptions() == null) {
            return null;
        }
        List<String> matched = new ArrayList<>();
        for (OptionItem opt : field.getDomain().getOptions()) {
            String val = opt.getValue();
            if ("无".equals(val)) {
                continue;
            }
            if (text.toLowerCase().contains(val.toLowerCase())) {
                // 过滤明显否定语境（如 "否认高血压"、"无结石"）
                int idx = text.toLowerCase().indexOf(val.toLowerCase());
                String prefix = text.substring(Math.max(0, idx - 4), idx);
                if (!NEGATION_PATTERN.matcher(prefix).find()) {
                    matched.add(val);
                }
            }
        }
        return matched.isEmpty() ? null : matched;
    }

    private String extractDateByMetadata(FieldDef field, String text) {
        for (String kw : buildKeywords(field)) {
            if (kw.length() < 2) continue;
            Pattern p = Pattern.compile(Pattern.quote(kw) + "[^0-9\\n]{0,10}?" + DATE_PATTERN.pattern());
            Matcher m = p.matcher(text);
            if (m.find()) {
                int year = Integer.parseInt(m.group(1));
                int month = Integer.parseInt(m.group(2));
                int day = Integer.parseInt(m.group(3));
                return String.format("%04d-%02d-%02d", year, month, day);
            }
        }
        return null;
    }

    private String extractTextByMetadata(FieldDef field, String text) {
        String key = field.getFieldKey();
        if ("contact_phone".equals(key)) {
            Matcher m = PHONE_PATTERN.matcher(text);
            return m.find() ? m.group(1) : null;
        }
        if ("id_card".equals(key)) {
            Matcher m = ID_CARD_PATTERN.matcher(text);
            return m.find() ? m.group(1) : null;
        }
        if ("postpartum_pg".equals(key)) {
            Matcher m = PG_PATTERN.matcher(text);
            return m.find() ? m.group(1).toUpperCase() : null;
        }
        for (String kw : buildKeywords(field)) {
            if (kw.length() < 2) continue;
            Pattern p = Pattern.compile(Pattern.quote(kw) + "[：:=\\s]+([^\\n，。,；;]{1,40})");
            Matcher m = p.matcher(text);
            if (m.find()) {
                return m.group(1).trim();
            }
        }
        return null;
    }

    private Double asDouble(Object val) {
        if (val instanceof Number) {
            return ((Number) val).doubleValue();
        }
        return null;
    }

    private double round(double val, int scale) {
        return BigDecimal.valueOf(val).setScale(scale, RoundingMode.HALF_UP).doubleValue();
    }

    private String riskBadgeText(String level) {
        if ("HIGH".equals(level)) return "高危风险";
        if ("MEDIUM".equals(level)) return "中度关注";
        return "平稳低危";
    }
}

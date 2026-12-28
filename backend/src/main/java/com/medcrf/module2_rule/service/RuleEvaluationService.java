package com.medcrf.module2_rule.service;

import com.medcrf.module1_template.model.*;
import com.medcrf.module2_rule.dto.RuleEvaluationResult;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 【成员2】数据域清洗校验与三维关联联动规则引擎。
 * 严格按四步流水线执行：
 * 1. 级联可见性拓扑求值（最多 5 轮收敛，父字段不可见则子字段自动隐藏）；
 * 2. 隐藏分支脏值剥离 + 按元数据 FieldType 进行 BSON 强类型规范化；
 * 3. COMPUTED 派生公式服务端权威重算（BMI、住院天数 DAYS_DIFF、RATIO）；
 * 4. 可见字段数据域校验（必填/上下限/枚举值域/正则）+ 跨指标临床预警判定。
 */
@Service
public class RuleEvaluationService {

    /**
     * 对输入表单数据进行完整的四步规则求值、清洗与校验。
     */
    public RuleEvaluationResult evaluate(FormTemplate template, Map<String, Object> rawValues) {
        Map<String, Object> input = rawValues == null ? Collections.emptyMap() : rawValues;
        List<FieldDef> activeFields = template.getFields().stream()
                .filter(f -> !Boolean.FALSE.equals(f.getActive()))
                .sorted(Comparator.comparing(f -> f.getOrder() == null ? 0 : f.getOrder()))
                .collect(Collectors.toList());

        Map<String, FieldDef> fieldMap = new LinkedHashMap<>();
        for (FieldDef f : activeFields) {
            fieldMap.put(f.getFieldKey(), f);
        }

        // ==================== 第一步：级联可见性拓扑求值 ====================
        Set<String> visibleSet = evaluateVisibility(activeFields, input);

        // ==================== 第二步：隐藏分支脏值剥离 + BSON 强类型转换 ====================
        Map<String, Object> sanitized = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        Set<String> typeErrorKeys = new HashSet<>();

        for (FieldDef field : activeFields) {
            String key = field.getFieldKey();
            if (!visibleSet.contains(key)) {
                continue;
            }
            if ("COMPUTED".equalsIgnoreCase(field.getFieldType())) {
                continue;
            }
            Object raw = input.get(key);
            if (isBlankValue(raw)) {
                continue;
            }
            String type = field.getFieldType() == null ? "TEXT" : field.getFieldType().toUpperCase();
            switch (type) {
                case "NUMBER":
                    Double num = parseDouble(raw);
                    if (num == null) {
                        errors.add("字段[" + field.getLabel() + "]必须为有效数值");
                        typeErrorKeys.add(key);
                    } else {
                        if (field.getDomain() != null && field.getDomain().getPrecision() != null) {
                            int scale = Math.max(0, field.getDomain().getPrecision());
                            num = BigDecimal.valueOf(num).setScale(scale, RoundingMode.HALF_UP).doubleValue();
                        }
                        sanitized.put(key, num);
                    }
                    break;
                case "CHECKBOX":
                    List<String> listVal = normalizeStringList(raw);
                    if (!listVal.isEmpty()) {
                        sanitized.put(key, listVal);
                    }
                    break;
                case "DATE":
                    String dateStr = normalizeDateString(raw);
                    if (dateStr == null) {
                        errors.add("字段[" + field.getLabel() + "]日期格式无效，请使用 YYYY-MM-DD 格式");
                        typeErrorKeys.add(key);
                    } else {
                        sanitized.put(key, dateStr);
                    }
                    break;
                default:
                    String strVal = String.valueOf(raw).trim();
                    if (!strVal.isEmpty()) {
                        sanitized.put(key, strVal);
                    }
                    break;
            }
        }

        // ==================== 第三步：派生公式服务端权威重算 ====================
        Map<String, Object> computedValues = new LinkedHashMap<>();
        for (FieldDef field : activeFields) {
            String key = field.getFieldKey();
            if (!visibleSet.contains(key) || !"COMPUTED".equalsIgnoreCase(field.getFieldType())) {
                continue;
            }
            if (field.getRelation() == null || field.getRelation().getCompute() == null) {
                continue;
            }
            Double computed = computeFormula(field.getRelation().getCompute(), field.getDomain(), sanitized);
            if (computed != null) {
                sanitized.put(key, computed);
                computedValues.put(key, computed);
            }
        }

        // ==================== 第四步：可见字段数据域校验与临床预警判定 ====================
        for (FieldDef field : activeFields) {
            String key = field.getFieldKey();
            if (!visibleSet.contains(key) || typeErrorKeys.contains(key)) {
                continue;
            }
            String type = field.getFieldType() == null ? "TEXT" : field.getFieldType().toUpperCase();
            if ("COMPUTED".equals(type)) {
                continue;
            }
            Object val = sanitized.get(key);
            if (val == null) {
                if (Boolean.TRUE.equals(field.getRequired())) {
                    errors.add("必填项[" + field.getLabel() + "]不能为空");
                }
                continue;
            }

            DomainConstraint domain = field.getDomain();
            if (domain == null) {
                continue;
            }

            if ("NUMBER".equals(type) && val instanceof Number) {
                double d = ((Number) val).doubleValue();
                String unit = domain.getUnit() == null ? "" : " " + domain.getUnit();
                if (domain.getMin() != null && d < domain.getMin()) {
                    errors.add("字段[" + field.getLabel() + "]当前值 " + formatNum(d) + unit
                            + " 低于允许下限 " + formatNum(domain.getMin()) + unit);
                }
                if (domain.getMax() != null && d > domain.getMax()) {
                    errors.add("字段[" + field.getLabel() + "]当前值 " + formatNum(d) + unit
                            + " 超出允许上限 " + formatNum(domain.getMax()) + unit);
                }
            }

            if (("RADIO".equals(type) || "SELECT".equals(type)) && domain.getOptions() != null && !domain.getOptions().isEmpty()) {
                Set<String> allowed = domain.getOptions().stream()
                        .map(OptionItem::getValue)
                        .collect(Collectors.toSet());
                String s = String.valueOf(val);
                if (!allowed.contains(s)) {
                    errors.add("字段[" + field.getLabel() + "]取值[" + s + "]不在允许选项范围内");
                }
            }

            if ("CHECKBOX".equals(type) && val instanceof Collection && domain.getOptions() != null && !domain.getOptions().isEmpty()) {
                Set<String> allowed = domain.getOptions().stream()
                        .map(OptionItem::getValue)
                        .collect(Collectors.toSet());
                for (Object item : (Collection<?>) val) {
                    String s = String.valueOf(item);
                    if (!allowed.contains(s)) {
                        errors.add("字段[" + field.getLabel() + "]包含非法选项[" + s + "]");
                    }
                }
            }

            if (domain.getRegexPattern() != null && !domain.getRegexPattern().isBlank() && val instanceof String) {
                String s = (String) val;
                if (!Pattern.matches(domain.getRegexPattern(), s)) {
                    String msg = (domain.getRegexMessage() != null && !domain.getRegexMessage().isBlank())
                            ? domain.getRegexMessage()
                            : "字段[" + field.getLabel() + "]格式不符合校验规则";
                    errors.add(msg);
                }
            }
        }

        // 评估跨指标临床异常预警规则
        List<RuleEvaluationResult.TriggeredAlert> alerts = evaluateAlerts(template.getAlertRules(), visibleSet, sanitized);

        RuleEvaluationResult result = new RuleEvaluationResult();
        result.setValid(errors.isEmpty());
        result.setVisibleFieldKeys(new ArrayList<>(visibleSet));
        result.setSanitizedValues(sanitized);
        result.setComputedValues(computedValues);
        result.setValidationErrors(errors);
        result.setTriggeredAlerts(alerts);
        return result;
    }

    /**
     * 迭代计算字段可见集合，支持多层嵌套依赖（A -> B -> C），最多 5 轮稳定收敛。
     */
    private Set<String> evaluateVisibility(List<FieldDef> activeFields, Map<String, Object> rawValues) {
        Set<String> visible = new LinkedHashSet<>();
        for (FieldDef f : activeFields) {
            if (f.getRelation() == null || f.getRelation().getVisibility() == null
                    || f.getRelation().getVisibility().getConditions() == null
                    || f.getRelation().getVisibility().getConditions().isEmpty()) {
                visible.add(f.getFieldKey());
            }
        }

        for (int round = 0; round < 5; round++) {
            Set<String> nextVisible = new LinkedHashSet<>();
            for (FieldDef f : activeFields) {
                VisibilityRule vis = f.getRelation() != null ? f.getRelation().getVisibility() : null;
                if (vis == null || vis.getConditions() == null || vis.getConditions().isEmpty()) {
                    nextVisible.add(f.getFieldKey());
                    continue;
                }
                if (matchConditions(vis.getLogic(), vis.getConditions(), visible, rawValues)) {
                    nextVisible.add(f.getFieldKey());
                }
            }
            if (nextVisible.equals(visible)) {
                break;
            }
            visible = nextVisible;
        }
        return visible;
    }

    private List<RuleEvaluationResult.TriggeredAlert> evaluateAlerts(List<AlertRuleDef> rules,
                                                                     Set<String> visibleSet,
                                                                     Map<String, Object> values) {
        if (rules == null || rules.isEmpty()) {
            return Collections.emptyList();
        }
        List<RuleEvaluationResult.TriggeredAlert> triggered = new ArrayList<>();
        for (AlertRuleDef rule : rules) {
            if (rule.getConditions() == null || rule.getConditions().isEmpty()) {
                continue;
            }
            if (matchConditions(rule.getLogic(), rule.getConditions(), visibleSet, values)) {
                triggered.add(new RuleEvaluationResult.TriggeredAlert(
                        rule.getRuleId(), rule.getTitle(), rule.getLevel(), rule.getMessage()
                ));
            }
        }
        return triggered;
    }

    private boolean matchConditions(String logic, List<ConditionClause> conditions,
                                    Set<String> visibleSet, Map<String, Object> values) {
        boolean isOr = "OR".equalsIgnoreCase(logic);
        for (ConditionClause clause : conditions) {
            boolean ok = matchSingleClause(clause, visibleSet, values);
            if (isOr && ok) {
                return true;
            }
            if (!isOr && !ok) {
                return false;
            }
        }
        return !isOr;
    }

    private boolean matchSingleClause(ConditionClause clause, Set<String> visibleSet, Map<String, Object> values) {
        if (clause == null || clause.getDependsOn() == null) {
            return false;
        }
        String depKey = clause.getDependsOn();
        // 父字段本身不可见时，所有依赖它的条件一律不成立
        if (!visibleSet.contains(depKey)) {
            return false;
        }
        Object actual = values.get(depKey);
        if (isBlankValue(actual)) {
            return false;
        }
        String op = clause.getOperator() == null ? "EQ" : clause.getOperator().toUpperCase();
        Object expected = clause.getExpectedValue();

        switch (op) {
            case "EQ":
                return equalsFlexibly(actual, expected);
            case "NEQ":
                return !equalsFlexibly(actual, expected);
            case "GT":
                return compareNumbers(actual, expected) > 0;
            case "GTE":
                return compareNumbers(actual, expected) >= 0;
            case "LT":
                return compareNumbers(actual, expected) < 0;
            case "LTE":
                return compareNumbers(actual, expected) <= 0;
            case "IN":
                if (expected instanceof Collection) {
                    for (Object item : (Collection<?>) expected) {
                        if (equalsFlexibly(actual, item)) {
                            return true;
                        }
                    }
                    return false;
                }
                return equalsFlexibly(actual, expected);
            case "CONTAINS":
                if (actual instanceof Collection) {
                    for (Object item : (Collection<?>) actual) {
                        if (equalsFlexibly(item, expected)) {
                            return true;
                        }
                    }
                    return false;
                }
                return expected != null && String.valueOf(actual).contains(String.valueOf(expected));
            default:
                return false;
        }
    }

    private Double computeFormula(ComputeRule rule, DomainConstraint domain, Map<String, Object> sanitized) {
        if (rule.getFormulaType() == null || rule.getSourceFields() == null || rule.getSourceFields().size() < 2) {
            return null;
        }
        String f1 = rule.getSourceFields().get(0);
        String f2 = rule.getSourceFields().get(1);
        Object v1 = sanitized.get(f1);
        Object v2 = sanitized.get(f2);
        if (v1 == null || v2 == null) {
            return null;
        }
        String formula = rule.getFormulaType().toUpperCase();
        switch (formula) {
            case "BMI": {
                Double heightCm = parseDouble(v1);
                Double weightKg = parseDouble(v2);
                if (heightCm == null || weightKg == null || heightCm <= 0 || weightKg <= 0) {
                    return null;
                }
                double meters = heightCm / 100.0;
                double bmi = weightKg / (meters * meters);
                int scale = (domain != null && domain.getPrecision() != null) ? domain.getPrecision() : 1;
                return BigDecimal.valueOf(bmi).setScale(scale, RoundingMode.HALF_UP).doubleValue();
            }
            case "DAYS_DIFF": {
                LocalDate start = parseLocalDate(String.valueOf(v1));
                LocalDate end = parseLocalDate(String.valueOf(v2));
                if (start == null || end == null) {
                    return null;
                }
                long days = Math.max(0L, ChronoUnit.DAYS.between(start, end));
                return (double) days;
            }
            case "RATIO": {
                Double a = parseDouble(v1);
                Double b = parseDouble(v2);
                if (a == null || b == null || b == 0.0) {
                    return null;
                }
                int scale = (domain != null && domain.getPrecision() != null) ? domain.getPrecision() : 2;
                return BigDecimal.valueOf(a / b).setScale(scale, RoundingMode.HALF_UP).doubleValue();
            }
            default:
                return null;
        }
    }

    private boolean equalsFlexibly(Object a, Object b) {
        if (a == null || b == null) {
            return false;
        }
        Double da = parseDouble(a);
        Double db = parseDouble(b);
        if (da != null && db != null) {
            return Double.compare(da, db) == 0;
        }
        return String.valueOf(a).trim().equals(String.valueOf(b).trim());
    }

    private int compareNumbers(Object a, Object b) {
        Double da = parseDouble(a);
        Double db = parseDouble(b);
        if (da == null || db == null) {
            return Integer.MIN_VALUE;
        }
        return Double.compare(da, db);
    }

    public Double parseDouble(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof Number) {
            double v = ((Number) raw).doubleValue();
            return Double.isNaN(v) || Double.isInfinite(v) ? null : v;
        }
        String s = String.valueOf(raw).trim();
        if (s.isEmpty()) {
            return null;
        }
        try {
            double v = Double.parseDouble(s);
            return Double.isNaN(v) || Double.isInfinite(v) ? null : v;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private List<String> normalizeStringList(Object raw) {
        List<String> out = new ArrayList<>();
        if (raw instanceof Collection) {
            for (Object item : (Collection<?>) raw) {
                if (item != null) {
                    String s = String.valueOf(item).trim();
                    if (!s.isEmpty() && !out.contains(s)) {
                        out.add(s);
                    }
                }
            }
        } else if (raw instanceof String) {
            String[] parts = ((String) raw).split("[,，、;；]");
            for (String p : parts) {
                String s = p.trim();
                if (!s.isEmpty() && !out.contains(s)) {
                    out.add(s);
                }
            }
        }
        return out;
    }

    private String normalizeDateString(Object raw) {
        String s = String.valueOf(raw).trim();
        if (s.length() >= 10) {
            String candidate = s.substring(0, 10).replace('/', '-');
            if (parseLocalDate(candidate) != null) {
                return candidate;
            }
        }
        return null;
    }

    private LocalDate parseLocalDate(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(s.trim().substring(0, Math.min(10, s.trim().length())));
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    private boolean isBlankValue(Object val) {
        if (val == null) {
            return true;
        }
        if (val instanceof String) {
            return ((String) val).trim().isEmpty();
        }
        if (val instanceof Collection) {
            return ((Collection<?>) val).isEmpty();
        }
        return false;
    }

    private String formatNum(double d) {
        if (d == Math.rint(d)) {
            return String.valueOf((long) d);
        }
        return String.valueOf(d);
    }
}

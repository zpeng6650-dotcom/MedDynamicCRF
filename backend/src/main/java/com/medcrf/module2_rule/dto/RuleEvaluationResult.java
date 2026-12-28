package com.medcrf.module2_rule.dto;

import java.util.*;

/**
 * 规则试算与入库清洗校验统一结果。
 */
public class RuleEvaluationResult {

    private boolean valid;
    private List<String> visibleFieldKeys = new ArrayList<>();
    private Map<String, Object> sanitizedValues = new LinkedHashMap<>();
    private Map<String, Object> computedValues = new LinkedHashMap<>();
    private List<String> validationErrors = new ArrayList<>();
    private List<TriggeredAlert> triggeredAlerts = new ArrayList<>();

    public static class TriggeredAlert {
        private String ruleId;
        private String title;
        private String level;
        private String message;

        public TriggeredAlert() {
        }

        public TriggeredAlert(String ruleId, String title, String level, String message) {
            this.ruleId = ruleId;
            this.title = title;
            this.level = level;
            this.message = message;
        }

        public String getRuleId() {
            return ruleId;
        }

        public void setRuleId(String ruleId) {
            this.ruleId = ruleId;
        }

        public String getTitle() {
            return title;
        }

        public void setTitle(String title) {
            this.title = title;
        }

        public String getLevel() {
            return level;
        }

        public void setLevel(String level) {
            this.level = level;
        }

        public String getMessage() {
            return message;
        }

        public void setMessage(String message) {
            this.message = message;
        }
    }

    public List<String> getTriggeredAlertTitles() {
        List<String> titles = new ArrayList<>();
        for (TriggeredAlert alert : triggeredAlerts) {
            titles.add(alert.getTitle());
        }
        return titles;
    }

    public boolean isValid() {
        return valid;
    }

    public void setValid(boolean valid) {
        this.valid = valid;
    }

    public List<String> getVisibleFieldKeys() {
        return visibleFieldKeys;
    }

    public void setVisibleFieldKeys(List<String> visibleFieldKeys) {
        this.visibleFieldKeys = visibleFieldKeys == null ? new ArrayList<>() : visibleFieldKeys;
    }

    public Map<String, Object> getSanitizedValues() {
        return sanitizedValues;
    }

    public void setSanitizedValues(Map<String, Object> sanitizedValues) {
        this.sanitizedValues = sanitizedValues == null ? new LinkedHashMap<>() : sanitizedValues;
    }

    public Map<String, Object> getComputedValues() {
        return computedValues;
    }

    public void setComputedValues(Map<String, Object> computedValues) {
        this.computedValues = computedValues == null ? new LinkedHashMap<>() : computedValues;
    }

    public List<String> getValidationErrors() {
        return validationErrors;
    }

    public void setValidationErrors(List<String> validationErrors) {
        this.validationErrors = validationErrors == null ? new ArrayList<>() : validationErrors;
    }

    public List<TriggeredAlert> getTriggeredAlerts() {
        return triggeredAlerts;
    }

    public void setTriggeredAlerts(List<TriggeredAlert> triggeredAlerts) {
        this.triggeredAlerts = triggeredAlerts == null ? new ArrayList<>() : triggeredAlerts;
    }
}

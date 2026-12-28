package com.medcrf.module5_ai.dto;

import java.util.*;

/**
 * 病历自由文本智能结构化提取响应。
 */
public class AiExtractResponse {

    /** ONLINE_LLM | OFFLINE_RULE_ENGINE */
    private String engineMode;
    private String subjectNo;
    private String subjectName;
    private Map<String, Object> extractedValues = new LinkedHashMap<>();
    private List<MatchedField> matchedFields = new ArrayList<>();
    private String explanation;

    public static class MatchedField {
        private String fieldKey;
        private String label;
        private Object value;
        private Integer addedInVersion;

        public MatchedField() {
        }

        public MatchedField(String fieldKey, String label, Object value, Integer addedInVersion) {
            this.fieldKey = fieldKey;
            this.label = label;
            this.value = value;
            this.addedInVersion = addedInVersion;
        }

        public String getFieldKey() {
            return fieldKey;
        }

        public void setFieldKey(String fieldKey) {
            this.fieldKey = fieldKey;
        }

        public String getLabel() {
            return label;
        }

        public void setLabel(String label) {
            this.label = label;
        }

        public Object getValue() {
            return value;
        }

        public void setValue(Object value) {
            this.value = value;
        }

        public Integer getAddedInVersion() {
            return addedInVersion;
        }

        public void setAddedInVersion(Integer addedInVersion) {
            this.addedInVersion = addedInVersion;
        }
    }

    public String getEngineMode() {
        return engineMode;
    }

    public void setEngineMode(String engineMode) {
        this.engineMode = engineMode;
    }

    public String getSubjectNo() {
        return subjectNo;
    }

    public void setSubjectNo(String subjectNo) {
        this.subjectNo = subjectNo;
    }

    public String getSubjectName() {
        return subjectName;
    }

    public void setSubjectName(String subjectName) {
        this.subjectName = subjectName;
    }

    public Map<String, Object> getExtractedValues() {
        return extractedValues;
    }

    public void setExtractedValues(Map<String, Object> extractedValues) {
        this.extractedValues = extractedValues == null ? new LinkedHashMap<>() : extractedValues;
    }

    public List<MatchedField> getMatchedFields() {
        return matchedFields;
    }

    public void setMatchedFields(List<MatchedField> matchedFields) {
        this.matchedFields = matchedFields == null ? new ArrayList<>() : matchedFields;
    }

    public String getExplanation() {
        return explanation;
    }

    public void setExplanation(String explanation) {
        this.explanation = explanation;
    }
}

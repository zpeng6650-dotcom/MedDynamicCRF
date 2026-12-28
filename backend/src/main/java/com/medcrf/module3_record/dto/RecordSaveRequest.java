package com.medcrf.module3_record.dto;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 新增或编辑动态病例记录请求参数。
 */
public class RecordSaveRequest {

    private String templateCode;
    private String subjectNo;
    private String subjectName;
    private String createdBy;
    private Map<String, Object> values = new LinkedHashMap<>();

    public RecordSaveRequest() {
    }

    public String getTemplateCode() {
        return templateCode;
    }

    public void setTemplateCode(String templateCode) {
        this.templateCode = templateCode;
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

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    public Map<String, Object> getValues() {
        return values;
    }

    public void setValues(Map<String, Object> values) {
        this.values = values == null ? new LinkedHashMap<>() : values;
    }
}

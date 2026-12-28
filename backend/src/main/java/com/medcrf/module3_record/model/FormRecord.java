package com.medcrf.module3_record.model;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * MongoDB 集合 form_records：多态临床病例数据文档。
 * 动态扩展字段全部存入 values 嵌套文档，并通过 values.$** 通配符索引加速未知新增字段检索。
 */
@Document(collection = "form_records")
public class FormRecord {

    @Id
    private String id;

    private String templateCode;
    private Integer templateVersionAtSubmit;
    private String subjectNo;
    private String subjectName;
    private List<String> triggeredAlerts = new ArrayList<>();
    private Map<String, Object> values = new LinkedHashMap<>();
    private String createdBy = "临床科研员";
    private Instant createdAt;
    private Instant updatedAt;

    public FormRecord() {
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getTemplateCode() {
        return templateCode;
    }

    public void setTemplateCode(String templateCode) {
        this.templateCode = templateCode;
    }

    public Integer getTemplateVersionAtSubmit() {
        return templateVersionAtSubmit;
    }

    public void setTemplateVersionAtSubmit(Integer templateVersionAtSubmit) {
        this.templateVersionAtSubmit = templateVersionAtSubmit;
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

    public List<String> getTriggeredAlerts() {
        return triggeredAlerts;
    }

    public void setTriggeredAlerts(List<String> triggeredAlerts) {
        this.triggeredAlerts = triggeredAlerts == null ? new ArrayList<>() : triggeredAlerts;
    }

    public Map<String, Object> getValues() {
        return values;
    }

    public void setValues(Map<String, Object> values) {
        this.values = values == null ? new LinkedHashMap<>() : values;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}

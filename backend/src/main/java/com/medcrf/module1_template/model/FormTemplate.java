package com.medcrf.module1_template.model;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * MongoDB 集合 form_templates：动态临床表单模板与字段元数据定义。
 */
@Document(collection = "form_templates")
public class FormTemplate {

    @Id
    private String id;

    /** 模板唯一编码（唯一索引 idx_template_code_unique 由 MongoIndexAndSeedInitializer 统一创建） */
    private String templateCode;

    private String name;
    private String category;
    private String description;
    private Integer currentVersion = 1;
    private List<SectionDef> sections = new ArrayList<>();
    private List<FieldDef> fields = new ArrayList<>();
    private List<AlertRuleDef> alertRules = new ArrayList<>();
    private Instant createdAt;
    private Instant updatedAt;

    public FormTemplate() {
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

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Integer getCurrentVersion() {
        return currentVersion;
    }

    public void setCurrentVersion(Integer currentVersion) {
        this.currentVersion = currentVersion;
    }

    public List<SectionDef> getSections() {
        return sections;
    }

    public void setSections(List<SectionDef> sections) {
        this.sections = sections == null ? new ArrayList<>() : sections;
    }

    public List<FieldDef> getFields() {
        return fields;
    }

    public void setFields(List<FieldDef> fields) {
        this.fields = fields == null ? new ArrayList<>() : fields;
    }

    public List<AlertRuleDef> getAlertRules() {
        return alertRules;
    }

    public void setAlertRules(List<AlertRuleDef> alertRules) {
        this.alertRules = alertRules == null ? new ArrayList<>() : alertRules;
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

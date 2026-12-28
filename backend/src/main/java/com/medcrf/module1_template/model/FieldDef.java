package com.medcrf.module1_template.model;

/**
 * 动态表单单个字段元数据定义。
 */
public class FieldDef {

    private String fieldKey;
    private String label;
    private String sectionKey;
    /** TEXT | TEXTAREA | NUMBER | DATE | RADIO | CHECKBOX | SELECT | COMPUTED */
    private String fieldType;
    private Boolean required = Boolean.FALSE;
    private String placeholder;
    private Integer order;
    /** 该字段被引入时的模板版本号（v1 为初始字段，>1 为后期动态追加字段） */
    private Integer addedInVersion = 1;
    /** 是否启用（软停用时置为 false，保障历史数据表头不丢失） */
    private Boolean active = Boolean.TRUE;
    private DomainConstraint domain;
    private FieldRelation relation;

    public FieldDef() {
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

    public String getSectionKey() {
        return sectionKey;
    }

    public void setSectionKey(String sectionKey) {
        this.sectionKey = sectionKey;
    }

    public String getFieldType() {
        return fieldType;
    }

    public void setFieldType(String fieldType) {
        this.fieldType = fieldType;
    }

    public Boolean getRequired() {
        return required;
    }

    public void setRequired(Boolean required) {
        this.required = required;
    }

    public String getPlaceholder() {
        return placeholder;
    }

    public void setPlaceholder(String placeholder) {
        this.placeholder = placeholder;
    }

    public Integer getOrder() {
        return order;
    }

    public void setOrder(Integer order) {
        this.order = order;
    }

    public Integer getAddedInVersion() {
        return addedInVersion;
    }

    public void setAddedInVersion(Integer addedInVersion) {
        this.addedInVersion = addedInVersion;
    }

    public Boolean getActive() {
        return active;
    }

    public void setActive(Boolean active) {
        this.active = active;
    }

    public DomainConstraint getDomain() {
        return domain;
    }

    public void setDomain(DomainConstraint domain) {
        this.domain = domain;
    }

    public FieldRelation getRelation() {
        return relation;
    }

    public void setRelation(FieldRelation relation) {
        this.relation = relation;
    }
}

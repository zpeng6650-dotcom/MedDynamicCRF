package com.medcrf.module3_record.dto;

/**
 * 单个动态字段筛选条件。
 */
public class DynamicFilterItem {

    private String fieldKey;
    /** EQ | CONTAINS | GTE | LTE | BETWEEN | IN */
    private String operator;
    private Object value;
    private Object secondValue;

    public DynamicFilterItem() {
    }

    public DynamicFilterItem(String fieldKey, String operator, Object value, Object secondValue) {
        this.fieldKey = fieldKey;
        this.operator = operator;
        this.value = value;
        this.secondValue = secondValue;
    }

    public String getFieldKey() {
        return fieldKey;
    }

    public void setFieldKey(String fieldKey) {
        this.fieldKey = fieldKey;
    }

    public String getOperator() {
        return operator;
    }

    public void setOperator(String operator) {
        this.operator = operator;
    }

    public Object getValue() {
        return value;
    }

    public void setValue(Object value) {
        this.value = value;
    }

    public Object getSecondValue() {
        return secondValue;
    }

    public void setSecondValue(Object secondValue) {
        this.secondValue = secondValue;
    }
}

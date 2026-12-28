package com.medcrf.module1_template.model;

/**
 * 单条条件判定子句，供条件显隐规则与跨指标临床预警规则共用。
 */
public class ConditionClause {

    /** 依赖字段的 fieldKey */
    private String dependsOn;
    /** 比较运算符：EQ | NEQ | GT | GTE | LT | LTE | IN | CONTAINS */
    private String operator;
    /** 期望阈值或匹配值 */
    private Object expectedValue;

    public ConditionClause() {
    }

    public ConditionClause(String dependsOn, String operator, Object expectedValue) {
        this.dependsOn = dependsOn;
        this.operator = operator;
        this.expectedValue = expectedValue;
    }

    public String getDependsOn() {
        return dependsOn;
    }

    public void setDependsOn(String dependsOn) {
        this.dependsOn = dependsOn;
    }

    public String getOperator() {
        return operator;
    }

    public void setOperator(String operator) {
        this.operator = operator;
    }

    public Object getExpectedValue() {
        return expectedValue;
    }

    public void setExpectedValue(Object expectedValue) {
        this.expectedValue = expectedValue;
    }
}

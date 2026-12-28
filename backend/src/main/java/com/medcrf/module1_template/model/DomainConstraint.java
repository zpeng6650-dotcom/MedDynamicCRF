package com.medcrf.module1_template.model;

import java.util.ArrayList;
import java.util.List;

/**
 * 字段数据域约束：支持数值上下限、精度、单位、枚举值域与正则表达式校验。
 */
public class DomainConstraint {

    private Double min;
    private Double max;
    private Integer precision;
    private String unit;
    private List<OptionItem> options = new ArrayList<>();
    private String regexPattern;
    private String regexMessage;

    public DomainConstraint() {
    }

    public Double getMin() {
        return min;
    }

    public void setMin(Double min) {
        this.min = min;
    }

    public Double getMax() {
        return max;
    }

    public void setMax(Double max) {
        this.max = max;
    }

    public Integer getPrecision() {
        return precision;
    }

    public void setPrecision(Integer precision) {
        this.precision = precision;
    }

    public String getUnit() {
        return unit;
    }

    public void setUnit(String unit) {
        this.unit = unit;
    }

    public List<OptionItem> getOptions() {
        return options;
    }

    public void setOptions(List<OptionItem> options) {
        this.options = options == null ? new ArrayList<>() : options;
    }

    public String getRegexPattern() {
        return regexPattern;
    }

    public void setRegexPattern(String regexPattern) {
        this.regexPattern = regexPattern;
    }

    public String getRegexMessage() {
        return regexMessage;
    }

    public void setRegexMessage(String regexMessage) {
        this.regexMessage = regexMessage;
    }
}

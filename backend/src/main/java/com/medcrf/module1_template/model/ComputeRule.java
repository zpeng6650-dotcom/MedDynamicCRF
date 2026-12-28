package com.medcrf.module1_template.model;

import java.util.ArrayList;
import java.util.List;

/**
 * 字段自动公式计算规则（支持 BMI、DAYS_DIFF、RATIO）。
 */
public class ComputeRule {

    /** 公式类型：BMI | DAYS_DIFF | RATIO */
    private String formulaType;
    /** 参与计算的源字段 key 列表 */
    private List<String> sourceFields = new ArrayList<>();

    public ComputeRule() {
    }

    public ComputeRule(String formulaType, List<String> sourceFields) {
        this.formulaType = formulaType;
        this.sourceFields = sourceFields == null ? new ArrayList<>() : sourceFields;
    }

    public String getFormulaType() {
        return formulaType;
    }

    public void setFormulaType(String formulaType) {
        this.formulaType = formulaType;
    }

    public List<String> getSourceFields() {
        return sourceFields;
    }

    public void setSourceFields(List<String> sourceFields) {
        this.sourceFields = sourceFields == null ? new ArrayList<>() : sourceFields;
    }
}

package com.medcrf.module1_template.model;

/**
 * 字段关联关系封装（包含条件显隐级联与派生公式计算）。
 */
public class FieldRelation {

    private VisibilityRule visibility;
    private ComputeRule compute;

    public FieldRelation() {
    }

    public FieldRelation(VisibilityRule visibility, ComputeRule compute) {
        this.visibility = visibility;
        this.compute = compute;
    }

    public VisibilityRule getVisibility() {
        return visibility;
    }

    public void setVisibility(VisibilityRule visibility) {
        this.visibility = visibility;
    }

    public ComputeRule getCompute() {
        return compute;
    }

    public void setCompute(ComputeRule compute) {
        this.compute = compute;
    }
}

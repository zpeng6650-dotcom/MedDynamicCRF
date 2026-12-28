package com.medcrf.module1_template.model;

import java.util.ArrayList;
import java.util.List;

/**
 * 字段条件显隐规则（支持 AND / OR 组合判定）。
 */
public class VisibilityRule {

    /** 组合逻辑：AND | OR */
    private String logic = "AND";
    private List<ConditionClause> conditions = new ArrayList<>();

    public VisibilityRule() {
    }

    public VisibilityRule(String logic, List<ConditionClause> conditions) {
        this.logic = logic == null ? "AND" : logic;
        this.conditions = conditions == null ? new ArrayList<>() : conditions;
    }

    public String getLogic() {
        return logic;
    }

    public void setLogic(String logic) {
        this.logic = logic;
    }

    public List<ConditionClause> getConditions() {
        return conditions;
    }

    public void setConditions(List<ConditionClause> conditions) {
        this.conditions = conditions == null ? new ArrayList<>() : conditions;
    }
}

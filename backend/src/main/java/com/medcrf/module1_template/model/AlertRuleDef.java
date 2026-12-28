package com.medcrf.module1_template.model;

import java.util.ArrayList;
import java.util.List;

/**
 * 跨指标临床异常预警规则定义（例如 ERCP 术后胰腺炎 PEP 高危预警）。
 */
public class AlertRuleDef {

    private String ruleId;
    private String title;
    /** WARNING | DANGER */
    private String level = "WARNING";
    /** AND | OR */
    private String logic = "AND";
    private List<ConditionClause> conditions = new ArrayList<>();
    private String message;

    public AlertRuleDef() {
    }

    public AlertRuleDef(String ruleId, String title, String level, String logic,
                        List<ConditionClause> conditions, String message) {
        this.ruleId = ruleId;
        this.title = title;
        this.level = level;
        this.logic = logic;
        this.conditions = conditions == null ? new ArrayList<>() : conditions;
        this.message = message;
    }

    public String getRuleId() {
        return ruleId;
    }

    public void setRuleId(String ruleId) {
        this.ruleId = ruleId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getLevel() {
        return level;
    }

    public void setLevel(String level) {
        this.level = level;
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

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }
}

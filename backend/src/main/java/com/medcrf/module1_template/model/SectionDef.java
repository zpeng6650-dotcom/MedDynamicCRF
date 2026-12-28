package com.medcrf.module1_template.model;

/**
 * 表单阶段分组定义（如：入院资料、术前检验、术中操作、术后并发症、随访）。
 */
public class SectionDef {

    private String sectionKey;
    private String title;
    private Integer order;

    public SectionDef() {
    }

    public SectionDef(String sectionKey, String title, Integer order) {
        this.sectionKey = sectionKey;
        this.title = title;
        this.order = order;
    }

    public String getSectionKey() {
        return sectionKey;
    }

    public void setSectionKey(String sectionKey) {
        this.sectionKey = sectionKey;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public Integer getOrder() {
        return order;
    }

    public void setOrder(Integer order) {
        this.order = order;
    }
}

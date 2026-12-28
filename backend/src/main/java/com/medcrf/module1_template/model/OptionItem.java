package com.medcrf.module1_template.model;

/**
 * 单选、多选或下拉字段的枚举选项项定义。
 */
public class OptionItem {

    private String label;
    private String value;

    public OptionItem() {
    }

    public OptionItem(String label, String value) {
        this.label = label;
        this.value = value;
    }

    public static OptionItem of(String text) {
        return new OptionItem(text, text);
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public String getValue() {
        return value;
    }

    public void setValue(String value) {
        this.value = value;
    }
}

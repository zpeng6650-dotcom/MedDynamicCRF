package com.medcrf.module4_analytics.dto;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 任意动态字段 MongoDB 原生聚合管道统计结果。
 */
public class FieldStatsResponse {

    private String fieldKey;
    private String label;
    private String fieldType;
    private String unit;
    private Integer addedInVersion;
    private long count;
    private long totalRecords;
    private double coverageRate;

    // 数值型统计
    private Double avg;
    private Double min;
    private Double max;
    private List<Map<String, Object>> buckets = new ArrayList<>();

    // 枚举/多选/分类统计
    private List<Map<String, Object>> optionCounts = new ArrayList<>();

    /** 底层真实执行的 MongoDB Aggregation Pipeline JSON，用于前端透明展示 */
    private String pipelineJson;

    public FieldStatsResponse() {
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

    public String getFieldType() {
        return fieldType;
    }

    public void setFieldType(String fieldType) {
        this.fieldType = fieldType;
    }

    public String getUnit() {
        return unit;
    }

    public void setUnit(String unit) {
        this.unit = unit;
    }

    public Integer getAddedInVersion() {
        return addedInVersion;
    }

    public void setAddedInVersion(Integer addedInVersion) {
        this.addedInVersion = addedInVersion;
    }

    public long getCount() {
        return count;
    }

    public void setCount(long count) {
        this.count = count;
    }

    public long getTotalRecords() {
        return totalRecords;
    }

    public void setTotalRecords(long totalRecords) {
        this.totalRecords = totalRecords;
    }

    public double getCoverageRate() {
        return coverageRate;
    }

    public void setCoverageRate(double coverageRate) {
        this.coverageRate = coverageRate;
    }

    public Double getAvg() {
        return avg;
    }

    public void setAvg(Double avg) {
        this.avg = avg;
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

    public List<Map<String, Object>> getBuckets() {
        return buckets;
    }

    public void setBuckets(List<Map<String, Object>> buckets) {
        this.buckets = buckets == null ? new ArrayList<>() : buckets;
    }

    public List<Map<String, Object>> getOptionCounts() {
        return optionCounts;
    }

    public void setOptionCounts(List<Map<String, Object>> optionCounts) {
        this.optionCounts = optionCounts == null ? new ArrayList<>() : optionCounts;
    }

    public String getPipelineJson() {
        return pipelineJson;
    }

    public void setPipelineJson(String pipelineJson) {
        this.pipelineJson = pipelineJson;
    }
}

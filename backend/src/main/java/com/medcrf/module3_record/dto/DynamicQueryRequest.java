package com.medcrf.module3_record.dto;

import java.util.ArrayList;
import java.util.List;

/**
 * 动态病例分页组合查询请求参数。
 */
public class DynamicQueryRequest {

    private String templateCode;
    private String keyword;
    private Boolean alertOnly = Boolean.FALSE;
    private Integer page = 1;
    private Integer size = 10;
    private List<DynamicFilterItem> filters = new ArrayList<>();

    public DynamicQueryRequest() {
    }

    public String getTemplateCode() {
        return templateCode;
    }

    public void setTemplateCode(String templateCode) {
        this.templateCode = templateCode;
    }

    public String getKeyword() {
        return keyword;
    }

    public void setKeyword(String keyword) {
        this.keyword = keyword;
    }

    public Boolean getAlertOnly() {
        return alertOnly;
    }

    public void setAlertOnly(Boolean alertOnly) {
        this.alertOnly = alertOnly;
    }

    public Integer getPage() {
        return page;
    }

    public void setPage(Integer page) {
        this.page = page;
    }

    public Integer getSize() {
        return size;
    }

    public void setSize(Integer size) {
        this.size = size;
    }

    public List<DynamicFilterItem> getFilters() {
        return filters;
    }

    public void setFilters(List<DynamicFilterItem> filters) {
        this.filters = filters == null ? new ArrayList<>() : filters;
    }
}

package com.medcrf.module5_ai.dto;

import java.util.ArrayList;
import java.util.List;

/**
 * AI 临床风险分析报告响应。
 */
public class AiAnalyzeResponse {

    /** ONLINE_LLM | OFFLINE_RULE_ENGINE */
    private String engineMode;
    /** LOW | MEDIUM | HIGH */
    private String riskLevel;
    private List<String> keyFindings = new ArrayList<>();
    private String markdownReport;

    public String getEngineMode() {
        return engineMode;
    }

    public void setEngineMode(String engineMode) {
        this.engineMode = engineMode;
    }

    public String getRiskLevel() {
        return riskLevel;
    }

    public void setRiskLevel(String riskLevel) {
        this.riskLevel = riskLevel;
    }

    public List<String> getKeyFindings() {
        return keyFindings;
    }

    public void setKeyFindings(List<String> keyFindings) {
        this.keyFindings = keyFindings == null ? new ArrayList<>() : keyFindings;
    }

    public String getMarkdownReport() {
        return markdownReport;
    }

    public void setMarkdownReport(String markdownReport) {
        this.markdownReport = markdownReport;
    }
}

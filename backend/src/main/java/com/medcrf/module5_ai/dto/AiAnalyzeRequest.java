package com.medcrf.module5_ai.dto;

/**
 * AI 临床风险与队列科研分析请求（传 recordId 分析单病例，不传则分析全队列）。
 */
public class AiAnalyzeRequest {

    private String templateCode;
    private String recordId;

    public AiAnalyzeRequest() {
    }

    public AiAnalyzeRequest(String templateCode, String recordId) {
        this.templateCode = templateCode;
        this.recordId = recordId;
    }

    public String getTemplateCode() {
        return templateCode;
    }

    public void setTemplateCode(String templateCode) {
        this.templateCode = templateCode;
    }

    public String getRecordId() {
        return recordId;
    }

    public void setRecordId(String recordId) {
        this.recordId = recordId;
    }
}

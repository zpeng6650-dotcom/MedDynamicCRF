package com.medcrf.module5_ai.dto;

/**
 * 语音转写或查房病历自由文本 AI 提取请求。
 */
public class AiExtractRequest {

    private String templateCode;
    private String rawText;

    public AiExtractRequest() {
    }

    public AiExtractRequest(String templateCode, String rawText) {
        this.templateCode = templateCode;
        this.rawText = rawText;
    }

    public String getTemplateCode() {
        return templateCode;
    }

    public void setTemplateCode(String templateCode) {
        this.templateCode = templateCode;
    }

    public String getRawText() {
        return rawText;
    }

    public void setRawText(String rawText) {
        this.rawText = rawText;
    }
}

package com.medcrf.module5_ai.controller;

import com.medcrf.common.ApiResponse;
import com.medcrf.module5_ai.dto.*;
import com.medcrf.module5_ai.model.AiAssistLog;
import com.medcrf.module5_ai.service.AiClinicalService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 【成员5】双模 AI 病历填表与临床分析控制器。
 */
@RestController
@RequestMapping("/api/ai")
public class AiClinicalController {

    private final AiClinicalService aiClinicalService;

    public AiClinicalController(AiClinicalService aiClinicalService) {
        this.aiClinicalService = aiClinicalService;
    }

    @PostMapping("/extract-form")
    public ApiResponse<AiExtractResponse> extractForm(
            @RequestBody AiExtractRequest request,
            @RequestHeader(value = "X-AI-Api-Key", required = false) String apiKey,
            @RequestHeader(value = "X-AI-Base-Url", required = false) String baseUrl,
            @RequestHeader(value = "X-AI-Model", required = false) String model) {
        return ApiResponse.ok(aiClinicalService.extractForm(request, apiKey, baseUrl, model));
    }

    @PostMapping("/analyze-data")
    public ApiResponse<AiAnalyzeResponse> analyzeData(
            @RequestBody AiAnalyzeRequest request,
            @RequestHeader(value = "X-AI-Api-Key", required = false) String apiKey,
            @RequestHeader(value = "X-AI-Base-Url", required = false) String baseUrl,
            @RequestHeader(value = "X-AI-Model", required = false) String model) {
        return ApiResponse.ok(aiClinicalService.analyzeData(request, apiKey, baseUrl, model));
    }

    @GetMapping("/logs")
    public ApiResponse<List<AiAssistLog>> listLogs(
            @RequestParam(value = "templateCode", required = false) String templateCode) {
        return ApiResponse.ok(aiClinicalService.listRecentLogs(templateCode));
    }
}

package com.medcrf.module4_analytics.controller;

import com.medcrf.common.ApiResponse;
import com.medcrf.module4_analytics.dto.FieldStatsResponse;
import com.medcrf.module4_analytics.service.DynamicAnalyticsService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * 【成员4】科研动态聚合统计看板与 CSV 导出控制器。
 */
@RestController
@RequestMapping("/api/analytics")
public class AnalyticsController {

    private final DynamicAnalyticsService analyticsService;

    public AnalyticsController(DynamicAnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    @GetMapping("/{templateCode}/overview")
    public ApiResponse<Map<String, Object>> getOverview(@PathVariable("templateCode") String templateCode) {
        return ApiResponse.ok(analyticsService.getOverview(templateCode));
    }

    @GetMapping("/{templateCode}/field-stats")
    public ApiResponse<FieldStatsResponse> getFieldStats(@PathVariable("templateCode") String templateCode,
                                                         @RequestParam("fieldKey") String fieldKey) {
        return ApiResponse.ok(analyticsService.getFieldStats(templateCode, fieldKey));
    }

    @GetMapping("/{templateCode}/export.csv")
    public ResponseEntity<byte[]> exportCsv(@PathVariable("templateCode") String templateCode) {
        byte[] csvBytes = analyticsService.exportCsv(templateCode);
        String filename = URLEncoder.encode(templateCode + "_病例数据导出.csv", StandardCharsets.UTF_8)
                .replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + filename)
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(csvBytes);
    }
}

package com.medcrf.module3_record.controller;

import com.medcrf.common.ApiResponse;
import com.medcrf.module3_record.dto.DynamicQueryRequest;
import com.medcrf.module3_record.dto.PageResult;
import com.medcrf.module3_record.dto.RecordSaveRequest;
import com.medcrf.module3_record.model.FormRecord;
import com.medcrf.module3_record.service.FormRecordService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 【成员3】动态病例 CRUD 与 MongoDB 执行计划透视控制器。
 */
@RestController
@RequestMapping("/api/records")
public class FormRecordController {

    private final FormRecordService recordService;

    public FormRecordController(FormRecordService recordService) {
        this.recordService = recordService;
    }

    @PostMapping("/query")
    public ApiResponse<PageResult<FormRecord>> queryRecords(@RequestBody DynamicQueryRequest request) {
        return ApiResponse.ok(recordService.queryRecords(request));
    }

    @GetMapping("/{id}")
    public ApiResponse<Map<String, Object>> getRecordDetail(@PathVariable("id") String id) {
        return ApiResponse.ok(recordService.getRecordDetail(id));
    }

    @PostMapping
    public ApiResponse<Map<String, Object>> createRecord(@RequestBody RecordSaveRequest request) {
        return ApiResponse.ok("病例记录保存成功", recordService.createRecord(request));
    }

    @PutMapping("/{id}")
    public ApiResponse<Map<String, Object>> updateRecord(@PathVariable("id") String id,
                                                         @RequestBody RecordSaveRequest request) {
        return ApiResponse.ok("病例记录更新成功", recordService.updateRecord(id, request));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> deleteRecord(@PathVariable("id") String id) {
        recordService.deleteRecord(id);
        return ApiResponse.ok("病例记录已删除", null);
    }

    @PostMapping("/explain")
    public ApiResponse<Map<String, Object>> explainQuery(@RequestBody DynamicQueryRequest request) {
        return ApiResponse.ok(recordService.explainDynamicQuery(request));
    }
}

package com.medcrf.module1_template.controller;

import com.medcrf.common.ApiResponse;
import com.medcrf.module1_template.model.AlertRuleDef;
import com.medcrf.module1_template.model.FieldDef;
import com.medcrf.module1_template.model.FormTemplate;
import com.medcrf.module1_template.service.FormTemplateService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 【成员1】动态表单模板与字段版本演进 REST 控制器。
 */
@RestController
@RequestMapping("/api/templates")
public class FormTemplateController {

    private final FormTemplateService templateService;

    public FormTemplateController(FormTemplateService templateService) {
        this.templateService = templateService;
    }

    @GetMapping
    public ApiResponse<List<FormTemplate>> listTemplates() {
        return ApiResponse.ok(templateService.listTemplates());
    }

    @GetMapping("/{code}")
    public ApiResponse<FormTemplate> getTemplate(@PathVariable("code") String code) {
        return ApiResponse.ok(templateService.getByCode(code));
    }

    @PostMapping
    public ApiResponse<FormTemplate> createTemplate(@RequestBody FormTemplate request) {
        return ApiResponse.ok("表单模板创建成功", templateService.createTemplate(request));
    }

    @PostMapping("/{code}/fields")
    public ApiResponse<FormTemplate> appendField(@PathVariable("code") String code,
                                                 @RequestBody FieldDef newField) {
        return ApiResponse.ok("新数据项已动态追加，模板版本已升级", templateService.appendField(code, newField));
    }

    @PutMapping("/{code}/fields/{fieldKey}")
    public ApiResponse<FormTemplate> updateField(@PathVariable("code") String code,
                                                 @PathVariable("fieldKey") String fieldKey,
                                                 @RequestBody FieldDef patch) {
        return ApiResponse.ok("字段配置已更新", templateService.updateField(code, fieldKey, patch));
    }

    @DeleteMapping("/{code}/fields/{fieldKey}")
    public ApiResponse<FormTemplate> disableField(@PathVariable("code") String code,
                                                  @PathVariable("fieldKey") String fieldKey) {
        return ApiResponse.ok("字段已软停用（历史数据完整保留）", templateService.softDisableField(code, fieldKey));
    }

    @PostMapping("/{code}/alerts")
    public ApiResponse<FormTemplate> addAlertRule(@PathVariable("code") String code,
                                                  @RequestBody AlertRuleDef alertRule) {
        return ApiResponse.ok("跨指标临床预警规则已新增", templateService.addAlertRule(code, alertRule));
    }

    @PostMapping("/reset-demo")
    public ApiResponse<Map<String, Object>> resetDemoData() {
        return ApiResponse.ok("演示数据重置成功", templateService.resetDemoData());
    }
}

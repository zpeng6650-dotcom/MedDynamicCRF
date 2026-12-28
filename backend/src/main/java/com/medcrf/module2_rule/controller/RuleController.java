package com.medcrf.module2_rule.controller;

import com.medcrf.common.ApiResponse;
import com.medcrf.module1_template.model.FormTemplate;
import com.medcrf.module1_template.service.FormTemplateService;
import com.medcrf.module2_rule.dto.RuleEvaluationResult;
import com.medcrf.module2_rule.service.RuleEvaluationService;
import org.springframework.web.bind.annotation.*;

import java.util.Collections;
import java.util.Map;

/**
 * 【成员2】数据域与关联规则独立试算接口。
 */
@RestController
@RequestMapping("/api/rules")
public class RuleController {

    private final FormTemplateService templateService;
    private final RuleEvaluationService ruleEvaluationService;

    public RuleController(FormTemplateService templateService, RuleEvaluationService ruleEvaluationService) {
        this.templateService = templateService;
        this.ruleEvaluationService = ruleEvaluationService;
    }

    @PostMapping("/{templateCode}/evaluate")
    public ApiResponse<RuleEvaluationResult> evaluateRules(
            @PathVariable("templateCode") String templateCode,
            @RequestBody(required = false) Map<String, Object> body) {
        FormTemplate template = templateService.getByCode(templateCode);
        @SuppressWarnings("unchecked")
        Map<String, Object> values = (body != null && body.get("values") instanceof Map)
                ? (Map<String, Object>) body.get("values")
                : Collections.emptyMap();
        return ApiResponse.ok(ruleEvaluationService.evaluate(template, values));
    }
}

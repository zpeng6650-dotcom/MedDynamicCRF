package com.medcrf.module5_ai.engine;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.medcrf.module1_template.model.FieldDef;
import com.medcrf.module1_template.model.FormTemplate;
import com.medcrf.module1_template.model.OptionItem;
import com.medcrf.module5_ai.dto.AiAnalyzeResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 在线 OpenAI / DeepSeek 兼容大模型引擎。
 * 密钥仅从请求头或环境变量动态读取，源码零硬编码；任何网络/超时/配额失败均安全回退离线引擎。
 */
@Component
public class OnlineOpenAiCompatibleEngine {

    private static final Logger log = LoggerFactory.getLogger(OnlineOpenAiCompatibleEngine.class);

    private final ObjectMapper objectMapper;
    private final String defaultBaseUrl;
    private final String defaultModel;
    private final String envApiKey;
    private final int timeoutSeconds;

    public OnlineOpenAiCompatibleEngine(
            ObjectMapper objectMapper,
            @Value("${medcrf.ai.default-base-url:https://api.deepseek.com/v1}") String defaultBaseUrl,
            @Value("${medcrf.ai.default-model:deepseek-chat}") String defaultModel,
            @Value("${medcrf.ai.api-key:}") String envApiKey,
            @Value("${medcrf.ai.timeout-seconds:12}") int timeoutSeconds) {
        this.objectMapper = objectMapper;
        this.defaultBaseUrl = defaultBaseUrl;
        this.defaultModel = defaultModel;
        this.envApiKey = envApiKey;
        this.timeoutSeconds = timeoutSeconds;
    }

    public String resolveApiKey(String headerApiKey) {
        if (headerApiKey != null && !headerApiKey.isBlank()) {
            return headerApiKey.trim();
        }
        return (envApiKey != null && !envApiKey.isBlank()) ? envApiKey.trim() : null;
    }

    /**
     * 调用在线大模型根据最新模板 Schema 从病历自由文本中提取结构化字段值。
     */
    public Optional<Map<String, Object>> extractForm(FormTemplate template, String rawText,
                                                     String headerApiKey, String headerBaseUrl, String headerModel) {
        String apiKey = resolveApiKey(headerApiKey);
        if (apiKey == null) {
            return Optional.empty();
        }
        try {
            StringBuilder schemaDesc = new StringBuilder();
            for (FieldDef f : template.getFields()) {
                if (Boolean.FALSE.equals(f.getActive()) || "COMPUTED".equalsIgnoreCase(f.getFieldType())) {
                    continue;
                }
                schemaDesc.append("- fieldKey=\"").append(f.getFieldKey())
                        .append("\", label=\"").append(f.getLabel())
                        .append("\", type=").append(f.getFieldType());
                if (f.getDomain() != null) {
                    if (f.getDomain().getUnit() != null && !f.getDomain().getUnit().isBlank()) {
                        schemaDesc.append(", unit=\"").append(f.getDomain().getUnit()).append("\"");
                    }
                    if (f.getDomain().getOptions() != null && !f.getDomain().getOptions().isEmpty()) {
                        String opts = f.getDomain().getOptions().stream()
                                .map(OptionItem::getValue)
                                .collect(Collectors.joining("/"));
                        schemaDesc.append(", options=[").append(opts).append("]");
                    }
                }
                schemaDesc.append("\n");
            }

            String systemPrompt = "你是专业临床医学科研数据录入助手。请根据下方动态表单字段 Schema，从用户提供的病历/语音文本中精准提取对应字段值。"
                    + "必须仅输出一个合法的纯 JSON 对象，不要附加任何解释或 Markdown 标记。"
                    + "额外可提取可选键 _subjectName（患者姓名）与 _subjectNo（住院号/编号）。"
                    + "NUMBER 字段必须输出纯数字；CHECKBOX 字段输出字符串数组；DATE 字段输出 YYYY-MM-DD；未提及的字段不要输出。";

            String userPrompt = "【当前表单模板】" + template.getName() + " (v" + template.getCurrentVersion() + ")\n"
                    + "【字段 Schema】\n" + schemaDesc
                    + "\n【待解析临床文本】\n" + rawText;

            String content = callChatCompletion(apiKey, headerBaseUrl, headerModel, systemPrompt, userPrompt);
            String jsonText = stripMarkdownFence(content);
            Map<String, Object> parsed = objectMapper.readValue(jsonText, new TypeReference<>() {});
            return Optional.of(parsed);
        } catch (Exception ex) {
            log.warn("在线大模型提取失败，将自动无缝降级至离线临床规则引擎：{}", ex.getMessage());
            return Optional.empty();
        }
    }

    /**
     * 调用在线大模型生成单病例或全队列临床科研分析报告。
     */
    public Optional<AiAnalyzeResponse> analyzeData(FormTemplate template, String structuredContext,
                                                   String headerApiKey, String headerBaseUrl, String headerModel) {
        String apiKey = resolveApiKey(headerApiKey);
        if (apiKey == null) {
            return Optional.empty();
        }
        try {
            String systemPrompt = "你是资深消化内镜与临床科研数据分析专家。请基于提供的表单数据与 MongoDB 统计摘要，"
                    + "返回严格 JSON 对象：{\"riskLevel\":\"LOW|MEDIUM|HIGH\",\"keyFindings\":[\"要点1\",\"要点2\",\"要点3\"],\"markdownReport\":\"中文Markdown临床分析报告\"}。"
                    + "不要输出额外文本。";
            String userPrompt = "【模板】" + template.getName() + " (" + template.getTemplateCode() + ", v" + template.getCurrentVersion() + ")\n"
                    + structuredContext;

            String content = callChatCompletion(apiKey, headerBaseUrl, headerModel, systemPrompt, userPrompt);
            String cleaned = stripMarkdownFence(content);

            AiAnalyzeResponse resp = new AiAnalyzeResponse();
            resp.setEngineMode("ONLINE_LLM");
            try {
                JsonNode node = objectMapper.readTree(cleaned);
                resp.setRiskLevel(node.path("riskLevel").asText("MEDIUM"));
                List<String> findings = new ArrayList<>();
                if (node.path("keyFindings").isArray()) {
                    for (JsonNode f : node.path("keyFindings")) {
                        findings.add(f.asText());
                    }
                }
                resp.setKeyFindings(findings);
                resp.setMarkdownReport(node.path("markdownReport").asText(content));
            } catch (Exception parseEx) {
                resp.setRiskLevel("MEDIUM");
                resp.setKeyFindings(Collections.singletonList("已由在线大模型生成临床分析报告"));
                resp.setMarkdownReport(content);
            }
            return Optional.of(resp);
        } catch (Exception ex) {
            log.warn("在线大模型临床分析失败，将自动无缝降级至离线临床规则引擎：{}", ex.getMessage());
            return Optional.empty();
        }
    }

    private String callChatCompletion(String apiKey, String headerBaseUrl, String headerModel,
                                      String systemPrompt, String userPrompt) throws Exception {
        String baseUrl = (headerBaseUrl != null && !headerBaseUrl.isBlank()) ? headerBaseUrl.trim() : defaultBaseUrl;
        if (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        String endpoint = baseUrl.endsWith("/chat/completions") ? baseUrl : baseUrl + "/chat/completions";
        String model = (headerModel != null && !headerModel.isBlank()) ? headerModel.trim() : defaultModel;

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("model", model);
        payload.put("temperature", 0.15);
        payload.put("messages", Arrays.asList(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", userPrompt)
        ));

        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(Math.min(timeoutSeconds, 8)))
                .build();

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException("HTTP " + response.statusCode() + ": " + response.body());
        }

        JsonNode root = objectMapper.readTree(response.body());
        JsonNode contentNode = root.path("choices").path(0).path("message").path("content");
        if (contentNode.isMissingNode() || contentNode.asText().isBlank()) {
            throw new IllegalStateException("模型未返回有效 content 字段");
        }
        return contentNode.asText().trim();
    }

    private String stripMarkdownFence(String text) {
        String s = text == null ? "" : text.trim();
        if (s.startsWith("```")) {
            int firstNewline = s.indexOf('\n');
            if (firstNewline > 0) {
                s = s.substring(firstNewline + 1);
            }
            if (s.endsWith("```")) {
                s = s.substring(0, s.length() - 3);
            }
        }
        int start = s.indexOf('{');
        int end = s.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return s.substring(start, end + 1);
        }
        return s.trim();
    }
}

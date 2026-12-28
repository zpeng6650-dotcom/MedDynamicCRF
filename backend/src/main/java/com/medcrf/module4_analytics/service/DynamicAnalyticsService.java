package com.medcrf.module4_analytics.service;

import com.medcrf.common.BusinessException;
import com.medcrf.module1_template.model.FieldDef;
import com.medcrf.module1_template.model.FormTemplate;
import com.medcrf.module1_template.service.FormTemplateService;
import com.medcrf.module3_record.model.FormRecord;
import com.medcrf.module4_analytics.dto.FieldStatsResponse;
import com.mongodb.client.MongoCollection;
import org.bson.Document;
import org.bson.json.JsonMode;
import org.bson.json.JsonWriterSettings;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 【成员4】基于 MongoDB 8.0 原生 Aggregation Pipeline 的科研聚合统计看板与动态 CSV 导出服务。
 */
@Service
public class DynamicAnalyticsService {

    private static final JsonWriterSettings PRETTY_JSON = JsonWriterSettings.builder()
            .outputMode(JsonMode.RELAXED)
            .indent(true)
            .build();

    private static final DateTimeFormatter CSV_TIME_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.of("Asia/Shanghai"));

    private final MongoTemplate mongoTemplate;
    private final FormTemplateService templateService;

    public DynamicAnalyticsService(MongoTemplate mongoTemplate, FormTemplateService templateService) {
        this.mongoTemplate = mongoTemplate;
        this.templateService = templateService;
    }

    /**
     * 使用单次 $facet 聚合管道统计模板总病例数、预警命中数、Schema 版本分布与预警类型分布。
     */
    public Map<String, Object> getOverview(String templateCode) {
        FormTemplate template = templateService.getByCode(templateCode);
        MongoCollection<Document> col = mongoTemplate.getDb().getCollection("form_records");

        List<Document> pipeline = Arrays.asList(
                new Document("$match", new Document("templateCode", templateCode)),
                new Document("$facet", new Document()
                        .append("total", Collections.singletonList(new Document("$count", "count")))
                        .append("alerted", Arrays.asList(
                                new Document("$match", new Document("triggeredAlerts.0", new Document("$exists", true))),
                                new Document("$count", "count")
                        ))
                        .append("versionDistribution", Arrays.asList(
                                new Document("$group", new Document("_id", "$templateVersionAtSubmit")
                                        .append("count", new Document("$sum", 1))),
                                new Document("$sort", new Document("_id", 1))
                        ))
                        .append("alertDistribution", Arrays.asList(
                                new Document("$unwind", "$triggeredAlerts"),
                                new Document("$group", new Document("_id", "$triggeredAlerts")
                                        .append("count", new Document("$sum", 1))),
                                new Document("$sort", new Document("count", -1))
                        ))
                )
        );

        Document facetRes = col.aggregate(pipeline).first();
        long totalRecords = extractFacetCount(facetRes, "total");
        long alertRecordCount = extractFacetCount(facetRes, "alerted");

        List<Map<String, Object>> versionDist = new ArrayList<>();
        if (facetRes != null && facetRes.get("versionDistribution") instanceof List) {
            @SuppressWarnings("unchecked")
            List<Document> rawList = (List<Document>) facetRes.get("versionDistribution");
            for (Document d : rawList) {
                Map<String, Object> item = new LinkedHashMap<>();
                Object ver = d.get("_id");
                item.put("version", ver == null ? 1 : ver);
                item.put("count", d.getInteger("count", 0));
                versionDist.add(item);
            }
        }

        List<Map<String, Object>> alertDist = new ArrayList<>();
        if (facetRes != null && facetRes.get("alertDistribution") instanceof List) {
            @SuppressWarnings("unchecked")
            List<Document> rawList = (List<Document>) facetRes.get("alertDistribution");
            for (Document d : rawList) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("alertTitle", String.valueOf(d.get("_id")));
                item.put("count", d.getInteger("count", 0));
                alertDist.add(item);
            }
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("templateCode", templateCode);
        out.put("templateName", template.getName());
        out.put("currentVersion", template.getCurrentVersion());
        out.put("activeFieldCount", template.getFields().stream().filter(f -> !Boolean.FALSE.equals(f.getActive())).count());
        out.put("totalRecords", totalRecords);
        out.put("alertRecordCount", alertRecordCount);
        out.put("alertRate", totalRecords == 0 ? 0.0 : round(alertRecordCount * 100.0 / totalRecords, 1));
        out.put("versionDistribution", versionDist);
        out.put("alertDistribution", alertDist);
        out.put("pipelineJson", formatPipelineJson(pipeline));
        return out;
    }

    /**
     * 对任意动态字段（含现场刚追加的 v2/v3 字段）执行原生 MongoDB Aggregation Pipeline 统计。
     */
    public FieldStatsResponse getFieldStats(String templateCode, String fieldKey) {
        FormTemplate template = templateService.getByCode(templateCode);
        FieldDef field = template.getFields().stream()
                .filter(f -> fieldKey.equals(f.getFieldKey()))
                .findFirst()
                .orElseThrow(() -> new BusinessException(404, "模板[" + templateCode + "]中未找到字段：" + fieldKey));

        MongoCollection<Document> col = mongoTemplate.getDb().getCollection("form_records");
        long totalRecords = col.countDocuments(new Document("templateCode", templateCode));

        FieldStatsResponse resp = new FieldStatsResponse();
        resp.setFieldKey(field.getFieldKey());
        resp.setLabel(field.getLabel());
        resp.setFieldType(field.getFieldType());
        resp.setUnit(field.getDomain() != null ? field.getDomain().getUnit() : null);
        resp.setAddedInVersion(field.getAddedInVersion());
        resp.setTotalRecords(totalRecords);

        String path = "values." + fieldKey;
        String dollarPath = "$" + path;
        String type = field.getFieldType() == null ? "TEXT" : field.getFieldType().toUpperCase();

        if ("NUMBER".equals(type) || "COMPUTED".equals(type)) {
            List<Document> pipeline = Arrays.asList(
                    new Document("$match", new Document("templateCode", templateCode)
                            .append(path, new Document("$type", "number"))),
                    new Document("$facet", new Document()
                            .append("summary", Collections.singletonList(
                                    new Document("$group", new Document("_id", null)
                                            .append("count", new Document("$sum", 1))
                                            .append("avg", new Document("$avg", dollarPath))
                                            .append("min", new Document("$min", dollarPath))
                                            .append("max", new Document("$max", dollarPath)))
                            ))
                            .append("buckets", Collections.singletonList(
                                    new Document("$bucketAuto", new Document("groupBy", dollarPath)
                                            .append("buckets", 5))
                            ))
                    )
            );

            Document facetRes = col.aggregate(pipeline).first();
            long validCount = 0;
            if (facetRes != null && facetRes.get("summary") instanceof List) {
                @SuppressWarnings("unchecked")
                List<Document> summaries = (List<Document>) facetRes.get("summary");
                if (!summaries.isEmpty()) {
                    Document s = summaries.get(0);
                    validCount = s.getInteger("count", 0);
                    resp.setAvg(toRoundedDouble(s.get("avg"), 2));
                    resp.setMin(toRoundedDouble(s.get("min"), 2));
                    resp.setMax(toRoundedDouble(s.get("max"), 2));
                }
            }

            List<Map<String, Object>> buckets = new ArrayList<>();
            if (facetRes != null && facetRes.get("buckets") instanceof List) {
                @SuppressWarnings("unchecked")
                List<Document> rawBuckets = (List<Document>) facetRes.get("buckets");
                for (Document b : rawBuckets) {
                    Document id = b.get("_id", Document.class);
                    Double lo = id != null ? toRoundedDouble(id.get("min"), 2) : null;
                    Double hi = id != null ? toRoundedDouble(id.get("max"), 2) : null;
                    String rangeLabel = (lo != null && hi != null && Double.compare(lo, hi) == 0)
                            ? formatCleanNum(lo)
                            : formatCleanNum(lo) + " ~ " + formatCleanNum(hi);
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("range", rangeLabel);
                    item.put("count", b.getInteger("count", 0));
                    buckets.add(item);
                }
            }
            resp.setCount(validCount);
            resp.setCoverageRate(totalRecords == 0 ? 0.0 : round(validCount * 100.0 / totalRecords, 1));
            resp.setBuckets(buckets);
            resp.setPipelineJson(formatPipelineJson(pipeline));
        } else if ("CHECKBOX".equals(type)) {
            List<Document> pipeline = Arrays.asList(
                    new Document("$match", new Document("templateCode", templateCode)
                            .append(path, new Document("$exists", true).append("$ne", null))),
                    new Document("$unwind", dollarPath),
                    new Document("$group", new Document("_id", dollarPath)
                            .append("count", new Document("$sum", 1))),
                    new Document("$sort", new Document("count", -1)),
                    new Document("$limit", 20)
            );
            long docsWithField = col.countDocuments(new Document("templateCode", templateCode)
                    .append(path + ".0", new Document("$exists", true)));
            List<Map<String, Object>> optionCounts = new ArrayList<>();
            for (Document d : col.aggregate(pipeline)) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("option", String.valueOf(d.get("_id")));
                item.put("count", d.getInteger("count", 0));
                optionCounts.add(item);
            }
            resp.setCount(docsWithField);
            resp.setCoverageRate(totalRecords == 0 ? 0.0 : round(docsWithField * 100.0 / totalRecords, 1));
            resp.setOptionCounts(optionCounts);
            resp.setPipelineJson(formatPipelineJson(pipeline));
        } else {
            List<Document> pipeline = Arrays.asList(
                    new Document("$match", new Document("templateCode", templateCode)
                            .append(path, new Document("$exists", true).append("$nin", Arrays.asList(null, "")))),
                    new Document("$group", new Document("_id", dollarPath)
                            .append("count", new Document("$sum", 1))),
                    new Document("$sort", new Document("count", -1)),
                    new Document("$limit", 20)
            );
            long validCount = 0;
            List<Map<String, Object>> optionCounts = new ArrayList<>();
            for (Document d : col.aggregate(pipeline)) {
                int c = d.getInteger("count", 0);
                validCount += c;
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("option", String.valueOf(d.get("_id")));
                item.put("count", c);
                optionCounts.add(item);
            }
            resp.setCount(validCount);
            resp.setCoverageRate(totalRecords == 0 ? 0.0 : round(validCount * 100.0 / totalRecords, 1));
            resp.setOptionCounts(optionCounts);
            resp.setPipelineJson(formatPipelineJson(pipeline));
        }
        return resp;
    }

    /**
     * 导出包含最新全部动态字段列的 UTF-8 with BOM CSV 文件（Excel 双击零乱码）。
     */
    public byte[] exportCsv(String templateCode) {
        FormTemplate template = templateService.getByCode(templateCode);
        List<FieldDef> fields = template.getFields().stream()
                .sorted(Comparator.comparing(f -> f.getOrder() == null ? 0 : f.getOrder()))
                .collect(Collectors.toList());

        Query query = Query.query(Criteria.where("templateCode").is(templateCode))
                .with(Sort.by(Sort.Direction.DESC, "createdAt"));
        List<FormRecord> records = mongoTemplate.find(query, FormRecord.class);

        StringBuilder sb = new StringBuilder();
        // UTF-8 BOM 防止 Windows Excel 打开中文乱码
        sb.append('\uFEFF');

        // 写动态表头
        List<String> headers = new ArrayList<>(Arrays.asList("受试者编号", "患者姓名", "提交表单版本", "触发临床预警", "录入时间"));
        for (FieldDef f : fields) {
            String unit = (f.getDomain() != null && f.getDomain().getUnit() != null && !f.getDomain().getUnit().isBlank())
                    ? "(" + f.getDomain().getUnit() + ")"
                    : "";
            String verTag = (f.getAddedInVersion() != null && f.getAddedInVersion() > 1)
                    ? "[v" + f.getAddedInVersion() + "新增]"
                    : "";
            headers.add(f.getLabel() + unit + verTag);
        }
        sb.append(headers.stream().map(this::escapeCsv).collect(Collectors.joining(","))).append("\r\n");

        // 写数据行
        for (FormRecord r : records) {
            List<String> row = new ArrayList<>();
            row.add(r.getSubjectNo() == null ? "" : r.getSubjectNo());
            row.add(r.getSubjectName() == null ? "" : r.getSubjectName());
            int recVer = r.getTemplateVersionAtSubmit() == null ? 1 : r.getTemplateVersionAtSubmit();
            row.add("v" + recVer);
            row.add(r.getTriggeredAlerts() == null || r.getTriggeredAlerts().isEmpty()
                    ? "无"
                    : String.join(" / ", r.getTriggeredAlerts()));
            row.add(r.getCreatedAt() == null ? "" : CSV_TIME_FMT.format(r.getCreatedAt()));

            Map<String, Object> vals = r.getValues() == null ? Collections.emptyMap() : r.getValues();
            for (FieldDef f : fields) {
                Object v = vals.get(f.getFieldKey());
                if (v == null) {
                    int fieldVer = f.getAddedInVersion() == null ? 1 : f.getAddedInVersion();
                    row.add(recVer < fieldVer ? "未采集(v" + recVer + ")" : "");
                } else if (v instanceof Collection) {
                    row.add(((Collection<?>) v).stream().map(String::valueOf).collect(Collectors.joining("、")));
                } else {
                    row.add(String.valueOf(v));
                }
            }
            sb.append(row.stream().map(this::escapeCsv).collect(Collectors.joining(","))).append("\r\n");
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private long extractFacetCount(Document facetRes, String key) {
        if (facetRes == null || !(facetRes.get(key) instanceof List)) {
            return 0L;
        }
        @SuppressWarnings("unchecked")
        List<Document> list = (List<Document>) facetRes.get(key);
        if (list.isEmpty()) {
            return 0L;
        }
        Number n = list.get(0).get("count", Number.class);
        return n == null ? 0L : n.longValue();
    }

    private Double toRoundedDouble(Object val, int scale) {
        if (!(val instanceof Number)) {
            return null;
        }
        return round(((Number) val).doubleValue(), scale);
    }

    private double round(double val, int scale) {
        if (Double.isNaN(val) || Double.isInfinite(val)) {
            return 0.0;
        }
        return BigDecimal.valueOf(val).setScale(scale, RoundingMode.HALF_UP).doubleValue();
    }

    private String formatCleanNum(Double d) {
        if (d == null) {
            return "-";
        }
        if (d == Math.rint(d)) {
            return String.valueOf(d.longValue());
        }
        return String.valueOf(d);
    }

    private String formatPipelineJson(List<Document> pipeline) {
        StringBuilder sb = new StringBuilder("[\n");
        for (int i = 0; i < pipeline.size(); i++) {
            String stageJson = pipeline.get(i).toJson(PRETTY_JSON);
            String indented = Arrays.stream(stageJson.split("\n"))
                    .map(line -> "  " + line)
                    .collect(Collectors.joining("\n"));
            sb.append(indented);
            if (i < pipeline.size() - 1) {
                sb.append(",");
            }
            sb.append("\n");
        }
        sb.append("]");
        return sb.toString();
    }

    private String escapeCsv(String cell) {
        if (cell == null) {
            return "";
        }
        boolean needQuote = cell.contains(",") || cell.contains("\"") || cell.contains("\n") || cell.contains("\r");
        if (!needQuote) {
            return cell;
        }
        return "\"" + cell.replace("\"", "\"\"") + "\"";
    }
}

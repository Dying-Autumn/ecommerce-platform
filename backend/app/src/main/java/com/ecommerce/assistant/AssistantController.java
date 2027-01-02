package com.ecommerce.assistant;

import com.ecommerce.common.ApiResponse;
import com.ecommerce.common.status.ProductShelfStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 导购助手后端代理接口，对接 SiliconFlow OpenAI 兼容 Chat Completions API。
 * API Key 仅从服务端环境变量注入，永不暴露给浏览器前端。
 */
@RestController
@RequestMapping("/api/assistant")
public class AssistantController {

    private static final Logger log = LoggerFactory.getLogger(AssistantController.class);
    private static final int MAX_MESSAGE_LEN = 500;
    private static final int MAX_HISTORY_TURNS = 8;
    private static final int MAX_CATALOG_ITEMS = 50;
    private static final int MAX_RECOMMENDATIONS = 3;
    private static final int RATE_LIMIT_PER_MIN = 20;

    public record HistoryMessage(String role, String content) {}

    public record ChatRequest(String message, List<HistoryMessage> history) {}

    public record ProductCard(
            String sku,
            String name,
            String category,
            BigDecimal price,
            int stock,
            String image,
            String description,
            String specification
    ) {}

    public record ChatResponse(
            String reply,
            List<ProductCard> recommendations,
            String mode,
            String model
    ) {}

    public record StatusResponse(String mode, String model, boolean configured) {}

    record ParsedOutput(String reply, List<String> skus) {}

    private final JdbcTemplate db;
    private final ObjectMapper mapper;
    private final ObjectProvider<StringRedisTemplate> redisProvider;
    private final boolean redisEnabled;
    private final String baseUrl;
    private final String apiKey;
    private final String model;
    private final boolean enableThinking;
    private final int maxTokens;
    private final double temperature;
    private final Duration timeout;
    private final HttpClient httpClient;

    public AssistantController(
            JdbcTemplate db,
            ObjectMapper mapper,
            ObjectProvider<StringRedisTemplate> redisProvider,
            @Value("${app.redis.enabled:false}") boolean redisEnabled,
            @Value("${app.ai.siliconflow.base-url:https://ark.cn-beijing.volces.com/api/v3/responses}") String baseUrl,
            @Value("${app.ai.siliconflow.api-key:}") String apiKey,
            @Value("${app.ai.siliconflow.model:deepseek-v4-1-flash-economy-261214}") String model,
            @Value("${app.ai.siliconflow.enable-thinking:false}") boolean enableThinking,
            @Value("${app.ai.siliconflow.max-tokens:1024}") int maxTokens,
            @Value("${app.ai.siliconflow.temperature:0.5}") double temperature,
            @Value("${app.ai.siliconflow.timeout-seconds:30}") int timeoutSeconds
    ) {
        this.db = db;
        this.mapper = mapper;
        this.redisProvider = redisProvider;
        this.redisEnabled = redisEnabled;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.apiKey = apiKey == null ? "" : apiKey.strip();
        this.model = model.strip();
        this.enableThinking = enableThinking;
        this.maxTokens = maxTokens;
        this.temperature = temperature;
        this.timeout = Duration.ofSeconds(Math.max(5, Math.min(timeoutSeconds, 55)));
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    private boolean isConfigured() {
        return !apiKey.isBlank();
    }

    @GetMapping("/status")
    public ApiResponse<StatusResponse> status() {
        boolean configured = isConfigured();
        return ApiResponse.ok(new StatusResponse(configured ? "llm" : "local", model, configured));
    }

    @PostMapping("/chat")
    public ResponseEntity<ApiResponse<ChatResponse>> chat(
            @RequestBody ChatRequest request,
            HttpServletRequest servletRequest
    ) {
        if (request == null || request.message() == null || request.message().isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error(400, "请输入咨询内容"));
        }
        String userMessage = request.message().strip();
        if (userMessage.length() > MAX_MESSAGE_LEN) {
            return ResponseEntity.badRequest().body(ApiResponse.error(400, "单条消息请控制在 500 字以内"));
        }

        if (!isConfigured()) {
            return ResponseEntity.ok(ApiResponse.ok(new ChatResponse(null, List.of(), "unconfigured", model)));
        }

        if (!allowRequest(clientIp(servletRequest))) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(ApiResponse.error(429, "提问太频繁了，请稍后再试"));
        }

        List<ProductCard> catalog = loadCatalog();
        Map<String, ProductCard> bySku = new LinkedHashMap<>();
        for (ProductCard item : catalog) {
            bySku.put(item.sku(), item);
        }

        try {
            String rawContent = callUpstream(catalog, request.history(), userMessage);
            ParsedOutput parsed = parseModelOutput(mapper, rawContent);
            List<ProductCard> recommended = new ArrayList<>();
            for (String sku : parsed.skus()) {
                ProductCard card = bySku.get(sku);
                if (card != null && !recommended.contains(card)) {
                    recommended.add(card);
                    if (recommended.size() >= MAX_RECOMMENDATIONS) {
                        break;
                    }
                }
            }
            String replyText = parsed.reply().isBlank() ? "为你找到以下可能感兴趣的商品：" : parsed.reply();
            return ResponseEntity.ok(ApiResponse.ok(new ChatResponse(replyText, recommended, "llm", model)));
        } catch (UpstreamException ex) {
            log.warn("AI upstream API error: status={}", ex.statusCode);
            String msg = switch (ex.statusCode) {
                case 401, 403 -> "AI 服务鉴权失败或无权限访问该模型，请检查 API Key 与模型名";
                case 402 -> "AI 服务余额不足，请检查账户余额";
                case 429 -> "AI 服务调用过于频繁，请稍后再试";
                default -> "AI 助手暂时开小差了（状态 " + ex.statusCode + "），请稍后重试";
            };
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(ApiResponse.error(503, msg));
        } catch (Exception ex) {
            log.warn("SiliconFlow call failed: {}", ex.getClass().getSimpleName());
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(ApiResponse.error(503, "连接 AI 服务超时或异常，请稍后重试"));
        }
    }

    private boolean allowRequest(String ip) {
        if (!redisEnabled) {
            return true;
        }
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null) {
            return true;
        }
        try {
            String key = "ecommerce:ai:rate:" + ip;
            Long count = redis.opsForValue().increment(key);
            if (count != null && count == 1L) {
                redis.expire(key, Duration.ofMinutes(1));
            }
            return count == null || count <= RATE_LIMIT_PER_MIN;
        } catch (Exception ex) {
            log.debug("Redis rate-limit skipped: {}", ex.getClass().getSimpleName());
            return true;
        }
    }

    private static String clientIp(HttpServletRequest req) {
        String cf = req.getHeader("CF-Connecting-IP");
        if (cf != null && !cf.isBlank()) {
            return cf.strip();
        }
        String real = req.getHeader("X-Real-IP");
        if (real != null && !real.isBlank()) {
            return real.strip();
        }
        return req.getRemoteAddr() == null ? "unknown" : req.getRemoteAddr();
    }

    private List<ProductCard> loadCatalog() {
        var cols = db.query("select * from t_inventory_sku where 1=0", rs -> {
            var meta = rs.getMetaData();
            var names = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
            for (int i = 1; i <= meta.getColumnCount(); i++) {
                names.add(meta.getColumnName(i));
            }
            return names;
        });
        boolean hasShelf = cols != null && cols.contains("shelf_status");
        boolean hasImage = cols != null && cols.contains("image_url");
        boolean hasDesc = cols != null && cols.contains("description");
        boolean hasSpec = cols != null && cols.contains("specification");

        String sql = "select sku, product_name, category, unit_price, available_stock, "
                + (hasImage ? "image_url" : "null") + ", "
                + (hasDesc ? "description" : "null") + ", "
                + (hasSpec ? "specification" : "null")
                + " from t_inventory_sku"
                + (hasShelf ? " where shelf_status = '" + ProductShelfStatus.ON_SHELF.name() + "'" : "")
                + " order by (available_stock > 0) desc, sku limit " + MAX_CATALOG_ITEMS;

        return db.query(sql, (rs, n) -> new ProductCard(
                rs.getString(1),
                rs.getString(2),
                rs.getString(3),
                rs.getBigDecimal(4),
                rs.getInt(5),
                rs.getString(6),
                rs.getString(7),
                rs.getString(8)
        ));
    }

    private boolean isResponsesApi() {
        return baseUrl.endsWith("/responses");
    }

    private String callUpstream(List<ProductCard> catalog, List<HistoryMessage> history, String userMessage)
            throws Exception {
        String systemPrompt = buildSystemPrompt(catalog);
        List<HistoryMessage> sanitizedHistory = sanitizeHistory(history);

        String endpoint;
        Map<String, Object> body = new LinkedHashMap<>();
        if (isResponsesApi()) {
            endpoint = baseUrl;
            List<Map<String, Object>> input = new ArrayList<>();
            input.add(responseItem("system", systemPrompt));
            for (HistoryMessage h : sanitizedHistory) {
                input.add(responseItem(h.role(), h.content()));
            }
            input.add(responseItem("user", userMessage));
            body.put("model", model);
            body.put("stream", false);
            body.put("max_output_tokens", maxTokens);
            body.put("temperature", temperature);
            body.put("input", input);
        } else {
            endpoint = baseUrl.endsWith("/chat/completions") ? baseUrl : baseUrl + "/chat/completions";
            List<Map<String, String>> messages = new ArrayList<>();
            messages.add(Map.of("role", "system", "content", systemPrompt));
            for (HistoryMessage h : sanitizedHistory) {
                messages.add(Map.of("role", h.role(), "content", h.content()));
            }
            messages.add(Map.of("role", "user", "content", userMessage));
            body.put("model", model);
            body.put("messages", messages);
            body.put("stream", false);
            body.put("enable_thinking", enableThinking);
            body.put("max_tokens", maxTokens);
            body.put("temperature", temperature);
            body.put("response_format", Map.of("type", "json_object"));
        }

        String payload = mapper.writeValueAsString(body);
        HttpRequest httpRequest = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .timeout(timeout)
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new UpstreamException(response.statusCode());
        }

        return extractAssistantText(mapper, response.body());
    }

    private static List<HistoryMessage> sanitizeHistory(List<HistoryMessage> history) {
        List<HistoryMessage> cleaned = new ArrayList<>();
        if (history == null) {
            return cleaned;
        }
        int start = Math.max(0, history.size() - MAX_HISTORY_TURNS);
        for (int i = start; i < history.size(); i++) {
            HistoryMessage h = history.get(i);
            if (h == null || h.content() == null || h.content().isBlank()) {
                continue;
            }
            if (!"user".equals(h.role()) && !"assistant".equals(h.role())) {
                continue;
            }
            String clipped = h.content().strip();
            if (clipped.length() > MAX_MESSAGE_LEN) {
                clipped = clipped.substring(0, MAX_MESSAGE_LEN);
            }
            cleaned.add(new HistoryMessage(h.role(), clipped));
        }
        return cleaned;
    }

    private static Map<String, Object> responseItem(String role, String text) {
        String contentType = "assistant".equals(role) ? "output_text" : "input_text";
        return Map.of(
                "role", role,
                "content", List.of(Map.of("type", contentType, "text", text))
        );
    }

    static String extractAssistantText(ObjectMapper mapper, String responseBody) throws Exception {
        JsonNode root = mapper.readTree(responseBody);
        // 兼容 Responses API（火山方舟 /api/v3/responses）
        JsonNode output = root.path("output");
        if (output.isArray()) {
            for (JsonNode item : output) {
                if ("message".equals(item.path("type").asText()) || "assistant".equals(item.path("role").asText())) {
                    JsonNode contentArr = item.path("content");
                    if (contentArr.isArray()) {
                        for (JsonNode part : contentArr) {
                            if ("output_text".equals(part.path("type").asText()) || part.has("text")) {
                                String t = part.path("text").asText("");
                                if (!t.isBlank()) {
                                    return t;
                                }
                            }
                        }
                    }
                }
            }
            throw new IllegalStateException("Missing assistant output_text in Responses API payload");
        }
        // 兼容 Chat Completions API
        JsonNode content = root.path("choices").path(0).path("message").path("content");
        if (content.isMissingNode() || content.isNull()) {
            throw new IllegalStateException("Missing choices[0].message.content");
        }
        return content.asText();
    }

    private static String buildSystemPrompt(List<ProductCard> catalog) {
        StringBuilder sb = new StringBuilder();
        sb.append("你是「某东电子商务平台」的智能导购助手，语气友好、简洁、专业，使用简体中文回答。\n");
        sb.append("严格规则：\n");
        sb.append("1. 只能从下方【在售商品列表】中选择推荐商品，严禁编造不存在的商品名、SKU、价格或库存。\n");
        sb.append("2. 优先推荐库存充足（stock > 0）且符合用户预算、品类、场景需求的商品，最多推荐 3 款。\n");
        sb.append("3. 如果没有完全匹配的，请坦诚说明并给出最接近的替代推荐；如果用户只是打招呼或提问使用方式，可以不推荐商品（recommendedSkus 传空数组）。\n");
        sb.append("4. 必须严格输出合法 JSON 对象，格式如下，不要输出任何额外文字或 Markdown：\n");
        sb.append("{\"reply\":\"给用户的自然语言回复（1-3句）\",\"recommendedSkus\":[\"LM-001\"]}\n\n");
        sb.append("【在售商品列表】\n");
        for (ProductCard p : catalog) {
            sb.append("- ")
                    .append(p.sku()).append(" | ")
                    .append(p.category()).append(" | ")
                    .append(p.name()).append(" | ¥")
                    .append(p.price()).append(" | 库存:")
                    .append(p.stock());
            if (p.specification() != null && !p.specification().isBlank()) {
                sb.append(" | 参数:").append(p.specification());
            }
            if (p.description() != null && !p.description().isBlank()) {
                sb.append(" | ").append(p.description());
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    static ParsedOutput parseModelOutput(ObjectMapper mapper, String raw) {
        if (raw == null || raw.isBlank()) {
            return new ParsedOutput("", List.of());
        }
        String text = raw.strip();
        if (text.startsWith("```")) {
            text = text.replaceFirst("^```(?:json)?\\s*", "").replaceFirst("\\s*```$", "").strip();
        }
        try {
            JsonNode node = mapper.readTree(text);
            if (node.isObject()) {
                String reply = node.path("reply").asText("").strip();
                List<String> skus = new ArrayList<>();
                JsonNode arr = node.path("recommendedSkus");
                if (arr.isArray()) {
                    for (JsonNode item : arr) {
                        String sku = item.asText("").strip();
                        if (!sku.isBlank()) {
                            skus.add(sku);
                        }
                    }
                }
                return new ParsedOutput(reply, skus);
            }
        } catch (Exception ignored) {
            // 若模型未按 JSON 返回，则退回纯文本回复，不报错
        }
        return new ParsedOutput(text, List.of());
    }

    private static final class UpstreamException extends RuntimeException {
        final int statusCode;

        UpstreamException(int statusCode) {
            this.statusCode = statusCode;
        }
    }
}

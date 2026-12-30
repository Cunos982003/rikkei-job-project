package com.example.ai_career_service.provider;

import com.example.ai_career_service.dto.prompt.RecommendationPrompt;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

abstract class AbstractHttpAIProvider implements AIProvider {

    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration CHAT_TIMEOUT = Duration.ofSeconds(60);
    protected static final String TRUNCATION_NOTICE =
            "\n\n_(Phản hồi đã chạm giới hạn độ dài tối đa — bạn có thể nhắn \"Tiếp tục\" để mình trả lời phần còn lại.)_";
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(AbstractHttpAIProvider.class);
    private static final String EXPLANATION_SYSTEM_PROMPT =
            "Bạn là trợ lý tuyển dụng. Giải thích ngắn gọn bằng tiếng Việt (tối đa 60 từ) "
                    + "mức độ phù hợp của ứng viên với công việc dựa trên kỹ năng đã xác thực và kỹ năng còn thiếu.";

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(REQUEST_TIMEOUT)
            .build();
    private final ObjectMapper objectMapper;
    private final String apiKey;
    private final String endpoint;

    AbstractHttpAIProvider(ObjectMapper objectMapper, String apiKey, String endpoint) {
        this.objectMapper = objectMapper;
        this.apiKey = apiKey;
        this.endpoint = endpoint;
    }

    @Override
    public final String generateExplanation(RecommendationPrompt prompt) {
        return generateText(EXPLANATION_SYSTEM_PROMPT, prompt.toUserPrompt(), 180);
    }

    @Override
    public final String generateDraft(String prompt) {
        return generateText(
                "Bạn là trợ lý viết CV. Chỉ sử dụng dữ kiện có trong dữ liệu đầu vào. "
                        + "Không suy đoán hoặc thêm thông tin. Trả về duy nhất JSON hợp lệ với dạng "
                        + "{\"content\":\"nội dung nháp\",\"skills\":[\"mọi tên kỹ năng/công nghệ "
                        + "được nhắc trong nội dung\"]}.",
                prompt,
                700);
    }

    private String generateText(String systemPrompt, String userPrompt, int maxOutputTokens) {
        return execute(systemPrompt, userPrompt, new AiExecutionOptions(null, 0.7, maxOutputTokens)).content();
    }

    @Override
    public String chat(String systemPrompt, String userPrompt) {
        return execute(systemPrompt, userPrompt, new AiExecutionOptions(null, 0.7, 2048)).content();
    }

    @Override
    public AiCallResult execute(String systemPrompt, String userPrompt, AiExecutionOptions options) {
        return sendHttpRequest(() -> createRequest(
                systemPrompt != null ? systemPrompt : "",
                userPrompt != null ? userPrompt : "",
                options));
    }

    @Override
    public AiCallResult executeMessages(String systemPrompt, List<ChatTurn> messages, AiExecutionOptions options) {
        return sendHttpRequest(() -> createRequest(
                systemPrompt != null ? systemPrompt : "",
                messages != null ? messages : List.of(),
                options));
    }

    @FunctionalInterface
    private interface RequestSupplier {
        HttpRequest get() throws IOException;
    }

    private AiCallResult sendHttpRequest(RequestSupplier requestSupplier) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("The selected AI provider API key is not configured");
        }
        try {
            HttpRequest request = requestSupplier.get();
            HttpResponse<String> response = httpClient.send(
                    request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 503) {
                LOG.warn("AI provider returned HTTP 503 (high demand); retrying once after brief backoff");
                Thread.sleep(300L);
                response = httpClient.send(requestSupplier.get(), HttpResponse.BodyHandlers.ofString());
            }
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalStateException("AI provider returned HTTP " + response.statusCode() + ": " + response.body());
            }
            JsonNode root = objectMapper.readTree(response.body());
            String content = extractText(root);
            int tokensIn = extractTokensIn(root);
            int tokensOut = extractTokensOut(root);
            return new AiCallResult(content, tokensIn, tokensOut);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not communicate with the selected AI provider", exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("AI provider request was interrupted", exception);
        }
    }

    protected HttpRequest createRequest(
            String systemPrompt,
            List<ChatTurn> messages,
            AiExecutionOptions options) throws IOException {
        return createRequest(systemPrompt, AIProvider.flattenTurns(messages), options);
    }

    protected HttpRequest createRequest(
            String systemPrompt,
            String userPrompt,
            AiExecutionOptions options) throws IOException {
        int maxTokens = options != null && options.maxTokens() > 0 ? options.maxTokens() : 2048;
        return createRequest(systemPrompt, userPrompt, maxTokens);
    }

    protected abstract HttpRequest createRequest(
            String systemPrompt,
            String userPrompt,
            int maxOutputTokens) throws IOException;

    protected HttpRequest createChatRequest(String systemPrompt, String userPrompt) throws IOException {
        return createRequest(systemPrompt != null ? systemPrompt : "", userPrompt != null ? userPrompt : "", 2048);
    }

    protected abstract String extractText(JsonNode response);

    protected int extractTokensIn(JsonNode response) {
        return 0;
    }

    protected int extractTokensOut(JsonNode response) {
        return 0;
    }

    protected final int readInt(JsonNode node, String pointer) {
        JsonNode value = node.at(pointer);
        return value.isNumber() ? value.asInt() : 0;
    }

    protected final String endpoint() {
        return endpoint;
    }

    protected final String apiKey() {
        return apiKey;
    }

    protected final ObjectMapper objectMapper() {
        return objectMapper;
    }

    protected final HttpRequest.Builder requestBuilder(String endpoint) {
        return HttpRequest.newBuilder(URI.create(endpoint))
                .timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "application/json");
    }

    protected final HttpRequest.Builder chatRequestBuilder(String endpoint) {
        return chatRequestBuilder(endpoint, null);
    }

    protected final HttpRequest.Builder chatRequestBuilder(String endpoint, AiExecutionOptions options) {
        Duration timeout = (options != null && options.timeoutSeconds() != null && options.timeoutSeconds() > 0)
                ? Duration.ofSeconds(options.timeoutSeconds())
                : CHAT_TIMEOUT;
        return HttpRequest.newBuilder(URI.create(endpoint))
                .timeout(timeout)
                .header("Content-Type", "application/json");
    }

    protected final byte[] json(Map<String, Object> body) throws IOException {
        return objectMapper.writeValueAsBytes(body);
    }

    protected final String requiredText(JsonNode node, String path) {
        JsonNode text = node.at(path);
        if (!text.isTextual() || text.asText().isBlank()) {
            throw new IllegalStateException("AI provider returned an empty explanation");
        }
        return text.asText();
    }

    protected final String appendTruncationNoticeIfNeeded(String content, boolean truncated, String provider, String reason) {
        if (!truncated) {
            return content;
        }
        LOG.warn("{} response truncated due to finish reason: {}", provider, reason);
        return content + TRUNCATION_NOTICE;
    }
}

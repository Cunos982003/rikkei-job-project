package com.example.ai_career_service.service;

import com.example.ai_career_service.client.AiNotificationClient;
import com.example.ai_career_service.dto.chat.AiQuotaResponse;
import com.example.ai_career_service.dto.interview.InterviewPracticeResponse;
import com.example.ai_career_service.dto.interview.PracticeQuestionResponse;
import com.example.ai_career_service.enums.AiFeature;
import com.example.ai_career_service.enums.PracticeStatus;
import com.example.ai_career_service.enums.QuestionType;
import com.example.ai_career_service.exception.AiDisabledException;
import com.example.ai_career_service.exception.PromptInjectionException;
import com.example.ai_career_service.exception.QuotaExceededException;
import com.example.ai_career_service.model.InterviewPractice;
import com.example.ai_career_service.model.PracticeQuestion;
import com.example.ai_career_service.repository.InterviewPracticeRepository;
import com.example.ai_career_service.repository.PracticeQuestionRepository;
import com.example.ai_career_service.utils.RequestAuthHeaderResolver;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

@Service
@Slf4j
public class InterviewPracticeService {

    private static final Pattern MARKDOWN_CODE_BLOCK = Pattern.compile("(?s)```(?:json)?\\s*(.*?)\\s*```");
    private static final int AUTO_SUBMIT_GRACE_SECONDS = 10;

    private final InterviewPracticeRepository practiceRepository;
    private final PracticeQuestionRepository questionRepository;
    private final AiGatewayService aiGatewayService;
    private final ObjectMapper objectMapper;
    private final RestClient jobClient;
    private AiNotificationClient notificationClient;
    private AiConfigService aiConfigService;

    @Autowired(required = false)
    public void setNotificationClient(AiNotificationClient notificationClient) {
        this.notificationClient = notificationClient;
    }

    @Autowired(required = false)
    public void setAiConfigService(AiConfigService aiConfigService) {
        this.aiConfigService = aiConfigService;
    }

    @Value("${app.ai.practice-max-per-user:50}")
    private int maxPracticesPerUser = 50;

    @Value("${app.ai.practice-daily-limit:5}")
    private int dailyPracticeLimit = 5;

    @Value("${app.ai.timezone:Asia/Ho_Chi_Minh}")
    private String timezone = "Asia/Ho_Chi_Minh";

    @Value("${app.ai.practice-question-seconds:300}")
    private int questionTimeLimitSeconds = 300;

    @Autowired
    public InterviewPracticeService(
            InterviewPracticeRepository practiceRepository,
            PracticeQuestionRepository questionRepository,
            AiGatewayService aiGatewayService,
            ObjectMapper objectMapper,
            @Value("${app.integrations.job-service-url:http://localhost:8085}") String jobServiceUrl) {
        this(
                practiceRepository,
                questionRepository,
                aiGatewayService,
                objectMapper,
                RestClient.builder()
                        .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                        .baseUrl(jobServiceUrl)
                        .build());
    }

    InterviewPracticeService(
            InterviewPracticeRepository practiceRepository,
            PracticeQuestionRepository questionRepository,
            AiGatewayService aiGatewayService,
            ObjectMapper objectMapper,
            RestClient jobClient) {
        this.practiceRepository = practiceRepository;
        this.questionRepository = questionRepository;
        this.aiGatewayService = aiGatewayService;
        this.objectMapper = objectMapper;
        this.jobClient = jobClient;
    }

    @Transactional(readOnly = true)
    public AiQuotaResponse getPracticeQuota(UUID userId) {
        ZoneId zone = ZoneId.of(timezone != null && !timezone.isBlank() ? timezone : "Asia/Ho_Chi_Minh");
        LocalDate today = LocalDate.now(zone);
        Instant startOfToday = today.atStartOfDay(zone).toInstant();
        int effectiveDailyLimit = effectiveDailyPracticeLimit();
        int used = (int) practiceRepository.countByUserIdAndCreatedAtGreaterThanEqual(userId, startOfToday);
        int remaining = Math.max(0, effectiveDailyLimit - used);
        ZonedDateTime resetTime = today.plusDays(1).atStartOfDay(zone);
        return new AiQuotaResponse(used, effectiveDailyLimit, remaining, resetTime.toOffsetDateTime().toString());
    }

    @Transactional
    public InterviewPracticeResponse createPractice(UUID userId, UUID jobId) {
        ZoneId zone = ZoneId.of(timezone != null && !timezone.isBlank() ? timezone : "Asia/Ho_Chi_Minh");
        LocalDate today = LocalDate.now(zone);
        Instant startOfToday = today.atStartOfDay(zone).toInstant();
        int effectiveDailyLimit = effectiveDailyPracticeLimit();
        long todayCount = practiceRepository.countByUserIdAndCreatedAtGreaterThanEqual(userId, startOfToday);
        if (todayCount >= effectiveDailyLimit) {
            ZonedDateTime resetTime = today.plusDays(1).atStartOfDay(zone);
            AiQuotaResponse quota = new AiQuotaResponse(
                    (int) todayCount,
                    effectiveDailyLimit,
                    0,
                    resetTime.toOffsetDateTime().toString());
            throw new QuotaExceededException(
                    "Bạn đã tạo tối đa " + effectiveDailyLimit + " buổi luyện phỏng vấn hôm nay. Vui lòng quay lại sau khi đặt lại lúc "
                            + quota.resetAt() + ".",
                    quota);
        }

        int effectiveLimit = Math.max(1, maxPracticesPerUser);
        if (practiceRepository.countByUserId(userId) >= effectiveLimit) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Bạn đã lưu tối đa " + effectiveLimit
                            + " buổi luyện phỏng vấn. Vui lòng tự chọn xóa bớt trong lịch sử trước khi tạo mới.");
        }

        // 1. Fetch JD info
        JobDetails jd = fetchJobDetails(jobId);

        // 2. Generate 5 questions via AI
        String systemPrompt = """
                Bạn là một chuyên gia phỏng vấn tuyển dụng CNTT chuyên nghiệp.
                Dựa trên thông tin tin tuyển dụng (JD) được cung cấp, hãy tạo đúng 5 câu hỏi phỏng vấn bằng tiếng Việt:
                - 3 câu hỏi chuyên môn kỹ thuật (TECH) xoay quanh các kỹ năng, công nghệ yêu cầu trong JD.
                - 2 câu hỏi tình huống / hành vi (BEHAVIOR) để đánh giá kỹ năng mềm, giải quyết xung đột, tinh thần học hỏi.

                BẮT BUỘC trả về đúng định dạng JSON Array chứa đúng 5 phần tử như sau, KHÔNG kèm lời dẫn, không markdown thừa:
                [
                  {"qOrder": 1, "question": "...", "type": "TECH"},
                  {"qOrder": 2, "question": "...", "type": "TECH"},
                  {"qOrder": 3, "question": "...", "type": "TECH"},
                  {"qOrder": 4, "question": "...", "type": "BEHAVIOR"},
                  {"qOrder": 5, "question": "...", "type": "BEHAVIOR"}
                ]
                """;

        String userPrompt = "Thông tin JD:\nTiêu đề: " + jd.title() + "\nMô tả: " + jd.description()
                + "\nYêu cầu: " + jd.requirements() + "\nKỹ năng: " + jd.skills();

        JsonNode questionsJson = callAiWithRetry(userId, systemPrompt, userPrompt, true);

        InterviewPractice practice = new InterviewPractice();
        practice.setUserId(userId);
        practice.setJobId(jobId);
        practice.setJobTitle(jd.title() != null && !jd.title().isBlank() ? jd.title() : "Vị trí tuyển dụng");
        practice.setStatus(PracticeStatus.IN_PROGRESS);
        practice.setCreatedAt(Instant.now());

        List<PracticeQuestion> questions = new ArrayList<>();
        if (questionsJson.isArray()) {
            for (int i = 0; i < questionsJson.size() && i < 5; i++) {
                JsonNode qNode = questionsJson.get(i);
                PracticeQuestion question = new PracticeQuestion();
                question.setPractice(practice);
                question.setQOrder(qNode.has("qOrder") ? qNode.get("qOrder").asInt(i + 1) : i + 1);
                question.setQuestion(qNode.has("question") ? qNode.get("question").asText() : "Câu hỏi phỏng vấn " + (i + 1));
                String typeStr = qNode.has("type") ? qNode.get("type").asText() : (i < 3 ? "TECH" : "BEHAVIOR");
                try {
                    question.setType(QuestionType.valueOf(typeStr.toUpperCase()));
                } catch (Exception e) {
                    question.setType(i < 3 ? QuestionType.TECH : QuestionType.BEHAVIOR);
                }
                questions.add(question);
            }
        }

        // Fallback nếu JSON không đủ 5 câu
        while (questions.size() < 5) {
            int nextOrder = questions.size() + 1;
            PracticeQuestion fallbackQ = new PracticeQuestion();
            fallbackQ.setPractice(practice);
            fallbackQ.setQOrder(nextOrder);
            fallbackQ.setType(nextOrder <= 3 ? QuestionType.TECH : QuestionType.BEHAVIOR);
            fallbackQ.setQuestion(nextOrder <= 3
                    ? "Bạn hãy trình bày kinh nghiệm và kiến thức của mình về các công nghệ yêu cầu trong vị trí " + practice.getJobTitle()
                    : "Hãy kể về một thử thách lớn bạn từng gặp trong công việc/học tập và cách bạn vượt qua.");
            questions.add(fallbackQ);
        }

        if (!questions.isEmpty()) {
            ensureTimerStarted(questions.get(0), Instant.now());
        }
        practice.setQuestions(questions);
        practice = practiceRepository.save(practice);

        return InterviewPracticeResponse.from(practice);
    }

    @Transactional
    public PracticeQuestionResponse startQuestion(UUID userId, UUID practiceId, UUID questionId) {
        InterviewPractice practice = practiceRepository.findByIdAndUserId(practiceId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy phiên luyện phỏng vấn"));

        if (practice.getStatus() == PracticeStatus.DONE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Phiên luyện tập này đã kết thúc");
        }

        PracticeQuestion question = questionRepository.findById(questionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy câu hỏi"));

        if (!question.getPractice().getId().equals(practiceId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Câu hỏi không thuộc phiên luyện tập này");
        }

        if (ensureTimerStarted(question, Instant.now())) {
            question = questionRepository.save(question);
        }
        return PracticeQuestionResponse.from(question);
    }

    @Transactional
    public PracticeQuestionResponse submitAnswer(UUID userId, UUID practiceId, UUID questionId, String answer) {
        return submitAnswer(userId, practiceId, questionId, answer, false);
    }

    @Transactional
    public PracticeQuestionResponse submitAnswer(
            UUID userId,
            UUID practiceId,
            UUID questionId,
            String answer,
            boolean autoSubmitted) {
        String trimmedAnswer = answer != null ? answer.trim() : "";
        if (!autoSubmitted && trimmedAnswer.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Câu trả lời không được để trống");
        }

        InterviewPractice practice = practiceRepository.findByIdAndUserId(practiceId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy phiên luyện phỏng vấn"));

        if (practice.getStatus() == PracticeStatus.DONE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Phiên luyện tập này đã kết thúc");
        }

        PracticeQuestion question = questionRepository.findById(questionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy câu hỏi"));

        if (!question.getPractice().getId().equals(practiceId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Câu hỏi không thuộc phiên luyện tập này");
        }

        Instant now = Instant.now();
        ensureTimerStarted(question, now);
        Instant deadlineAt = question.getDeadlineAt();
        boolean alreadyAnswered = question.getAnswer() != null && !question.getAnswer().isBlank();

        if (question.isTimedOut() || (alreadyAnswered && deadlineAt != null && now.isAfter(deadlineAt))) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Câu hỏi này đã hết thời gian " + effectiveQuestionTimeLimitSeconds() + " giây và đã bị khóa.");
        }

        if (!autoSubmitted && deadlineAt != null && now.isAfter(deadlineAt)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Đã hết thời gian " + effectiveQuestionTimeLimitSeconds()
                            + " giây cho câu hỏi này. Câu trả lời gửi muộn không được chấp nhận.");
        }

        if (autoSubmitted && deadlineAt != null && now.isAfter(deadlineAt.plusSeconds(AUTO_SUBMIT_GRACE_SECONDS))) {
            if (!trimmedAnswer.isBlank()) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Đã quá thời gian nộp tự động cho câu hỏi này.");
            }
        }

        boolean expired = autoSubmitted || (deadlineAt != null && now.isAfter(deadlineAt));

        if (trimmedAnswer.isBlank()) {
            question.setAnswer("(Hết thời gian - chưa có câu trả lời)");
            question.setScore(0);
            question.setFeedback("Hết thời gian " + effectiveQuestionTimeLimitSeconds() + " giây nhưng ứng viên chưa kịp gửi nội dung trả lời.");
            question.setSuggestion("Hãy phân bổ thời gian và ghi nhanh các ý chính ngay từ đầu câu hỏi.");
            question.setTimedOut(true);
        } else {
            // AI Chấm điểm theo 3 tiêu chí: Đúng, Đủ, Rõ ràng (thang 0-10)
            String systemPrompt = """
                    Bạn là một chuyên gia phỏng vấn tuyển dụng CNTT giàu kinh nghiệm.
                    Hãy chấm điểm câu trả lời phỏng vấn của ứng viên theo 3 tiêu chí cốt lõi:
                    1. ĐÚNG (Kiến thức chính xác, logic hợp lý)
                    2. ĐỦ (Đầy đủ ý chính, có ví dụ hoặc lập luận cụ thể)
                    3. RÕ RÀNG (Diễn đạt mạch lạc, cấu trúc câu trả lời mạch lạc)

                    Cho điểm tổng hợp từ 0 đến 10 (số nguyên). Đưa ra nhận xét ngắn gọn và gợi ý cách trả lời hoàn thiện hơn.

                    BẮT BUỘC trả về đúng định dạng JSON như sau, không kèm bất kỳ giải thích nào khác:
                    {
                      "score": 8,
                      "feedback": "Nhận xét súc tích bằng tiếng Việt...",
                      "suggestion": "Gợi ý câu trả lời tốt hơn..."
                    }
                    """;

            String userPrompt = "Vị trí tuyển dụng: " + practice.getJobTitle()
                    + "\nLoại câu hỏi: " + question.getType()
                    + "\nCâu hỏi: " + question.getQuestion()
                    + "\nCâu trả lời của ứng viên: " + trimmedAnswer;

            JsonNode gradingJson = callAiWithRetry(userId, systemPrompt, userPrompt, false);

            int score = gradingJson.has("score") ? Math.max(0, Math.min(10, gradingJson.get("score").asInt())) : 6;
            String feedback = gradingJson.has("feedback") ? gradingJson.get("feedback").asText() : "Câu trả lời đã được ghi nhận.";
            String suggestion = gradingJson.has("suggestion") ? gradingJson.get("suggestion").asText() : "Nên bổ sung thêm dẫn chứng thực tế.";

            question.setAnswer(trimmedAnswer);
            question.setScore(score);
            question.setFeedback(feedback);
            question.setSuggestion(suggestion);
            if (expired) {
                question.setTimedOut(true);
            }
        }

        question = questionRepository.save(question);
        return PracticeQuestionResponse.from(question);
    }

    @Transactional
    public InterviewPracticeResponse finishPractice(UUID userId, UUID practiceId) {
        InterviewPractice practice = practiceRepository.findByIdAndUserId(practiceId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy phiên luyện phỏng vấn"));

        if (practice.getStatus() == PracticeStatus.DONE) {
            return InterviewPracticeResponse.from(practice);
        }

        List<PracticeQuestion> questions = practice.getQuestions();
        double totalScore = 0.0;
        int count = 0;
        StringBuilder historyBuilder = new StringBuilder();

        for (PracticeQuestion q : questions) {
            int score = q.getScore() != null ? q.getScore() : 0;
            totalScore += score;
            count++;
            historyBuilder.append("- Câu ").append(q.getQOrder()).append(" (").append(q.getType()).append("): ")
                    .append(q.getQuestion()).append("\n  Điểm: ").append(score).append("/10\n  Nhận xét: ")
                    .append(q.getFeedback() != null ? q.getFeedback() : "Chưa trả lời").append("\n");
        }

        double overallScore = count > 0 ? Math.round((totalScore / count) * 10.0) / 10.0 : 0.0;

        // AI Tóm tắt điểm mạnh / điểm yếu
        String systemPrompt = """
                Bạn là chuyên gia phỏng vấn đánh giá tổng kết.
                Dựa trên điểm số và nhận xét từng câu trả lời của ứng viên, hãy viết một đoạn tóm tắt ngắn (khoảng 3-5 câu) bằng tiếng Việt nêu rõ:
                - Điểm mạnh nổi bật
                - Điểm còn hạn chế cần cải thiện
                BẮT BUỘC trả về đúng định dạng JSON:
                {"summary": "..."}
                """;

        String userPrompt = "Kết quả các câu hỏi:\n" + historyBuilder.toString();
        JsonNode summaryJson = callAiWithRetry(userId, systemPrompt, userPrompt, false);
        String summary = summaryJson.has("summary")
                ? summaryJson.get("summary").asText()
                : "Ứng viên đã hoàn thành buổi luyện phỏng vấn với điểm trung bình " + overallScore + "/10.";

        practice.setStatus(PracticeStatus.DONE);
        practice.setOverallScore(overallScore);
        practice.setSummary(summary);

        practice = practiceRepository.save(practice);
        if (notificationClient != null && userId != null) {
            notificationClient.sendNotificationAsync(
                    userId,
                    "CANDIDATE",
                    "LEARNING_MILESTONE",
                    "Hoàn thành phiên luyện phỏng vấn AI",
                    "Bạn đã hoàn thành phiên luyện phỏng vấn cho vị trí \""
                            + (practice.getJobTitle() != null ? practice.getJobTitle() : "Phỏng vấn AI")
                            + "\" với điểm trung bình " + overallScore + "/10.",
                    "/candidate/career/interviews/" + practice.getId(),
                    Map.of(
                            "kind", "AI_PRACTICE_FINISHED",
                            "practiceId", practice.getId().toString(),
                            "overallScore", String.valueOf(overallScore)),
                    "ai-practice-done:" + practice.getId());
        }
        return InterviewPracticeResponse.from(practice);
    }

    @Transactional(readOnly = true)
    public List<InterviewPracticeResponse> listPractices(UUID userId) {
        return practiceRepository.findByUserIdOrderByCreatedAtDesc(userId)
                .stream()
                .map(InterviewPracticeResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public InterviewPracticeResponse getPractice(UUID userId, UUID practiceId) {
        InterviewPractice practice = practiceRepository.findByIdAndUserId(practiceId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy phiên luyện phỏng vấn"));
        return InterviewPracticeResponse.from(practice);
    }

    private boolean ensureTimerStarted(PracticeQuestion question, Instant now) {
        if (question.getStartedAt() == null && (question.getAnswer() == null || question.getAnswer().isBlank())) {
            question.setStartedAt(now);
            question.setDeadlineAt(now.plusSeconds(effectiveQuestionTimeLimitSeconds()));
            return true;
        }
        return false;
    }

    private int effectiveDailyPracticeLimit() {
        if (aiConfigService != null) {
            return Math.max(1, aiConfigService.getCurrentConfig().getPracticeDailyLimit());
        }
        return Math.max(1, dailyPracticeLimit);
    }

    private int effectiveQuestionTimeLimitSeconds() {
        if (aiConfigService != null) {
            return Math.max(10, aiConfigService.getCurrentConfig().getPracticeQuestionSeconds());
        }
        return Math.max(10, questionTimeLimitSeconds);
    }

    @Transactional
    public void deletePractice(UUID userId, UUID practiceId) {
        InterviewPractice practice = practiceRepository.findByIdAndUserId(practiceId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy phiên luyện phỏng vấn"));
        practiceRepository.delete(practice);
    }

    private JsonNode callAiWithRetry(UUID userId, String systemPrompt, String userPrompt, boolean expectArray) {
        String rawResponse = null;
        try {
            rawResponse = aiGatewayService.execute(userId, AiFeature.PRACTICE, systemPrompt, userPrompt, null, false).content();
            return parseJson(rawResponse, expectArray);
        } catch (AiDisabledException | QuotaExceededException | PromptInjectionException ex) {
            throw ex;
        } catch (JsonProcessingException | IllegalArgumentException parseError) {
            log.warn("AI response JSON parsing failed on first attempt: {}. Retrying once...", parseError.getMessage());
            try {
                String retrySystemPrompt = systemPrompt + "\nLƯU Ý: Lần trước định dạng sai. Chỉ trả về chuỗi JSON thô hợp lệ, không thêm bất kỳ văn bản nào khác.";
                rawResponse = aiGatewayService.execute(userId, AiFeature.PRACTICE, retrySystemPrompt, userPrompt, null, false).content();
                return parseJson(rawResponse, expectArray);
            } catch (AiDisabledException | QuotaExceededException | PromptInjectionException ex) {
                throw ex;
            } catch (Exception secondError) {
                log.error("AI response failed on retry. Raw response: {}", rawResponse, secondError);
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "Dịch vụ AI tạm thời không thể phản hồi hợp lệ. Vui lòng thử lại sau.",
                        secondError);
            }
        } catch (Exception providerError) {
            log.error("AI provider call failed for interview practice: {}", providerError.getMessage(), providerError);
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Dịch vụ AI tạm thời không thể phản hồi hợp lệ. Vui lòng thử lại sau.",
                    providerError);
        }
    }

    private JsonNode parseJson(String rawText, boolean expectArray) throws JsonProcessingException {
        if (rawText == null || rawText.isBlank()) {
            throw new IllegalArgumentException("AI returned empty response");
        }
        String clean = rawText.trim();
        Matcher matcher = MARKDOWN_CODE_BLOCK.matcher(clean);
        if (matcher.find()) {
            clean = matcher.group(1).trim();
        }

        JsonNode node = objectMapper.readTree(clean);
        if (expectArray && !node.isArray()) {
            throw new IllegalArgumentException("Expected JSON array but got " + node.getNodeType());
        }
        if (!expectArray && !node.isObject()) {
            throw new IllegalArgumentException("Expected JSON object but got " + node.getNodeType());
        }
        return node;
    }

    private JobDetails fetchJobDetails(UUID jobId) {
        try {
            var spec = jobClient.get()
                    .uri("/jobs/" + jobId);
            String bearer = RequestAuthHeaderResolver.resolveBearerHeader();
            if (bearer != null) {
                spec = spec.header("Authorization", bearer);
            }
            Map<String, Object> jobResponse = spec
                    .retrieve()
                    .body(new ParameterizedTypeReference<Map<String, Object>>() {});

            if (jobResponse == null) {
                throw new ResponseStatusException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "Không thể tải thông tin tin tuyển dụng từ job-service");
            }

            // Có thể response được bọc ApiResponse envelope
            Object dataObj = jobResponse.get("data");
            Map<?, ?> map = (dataObj instanceof Map<?, ?> m) ? m : jobResponse;

            String title = stringOrNull(map.get("title"));
            String description = stringOrNull(map.get("description"));
            String requirements = stringOrNull(map.get("requirements"));

            StringBuilder skills = new StringBuilder();
            if (map.get("jobSkills") instanceof List<?> list) {
                for (Object item : list) {
                    if (item instanceof Map<?, ?> sm) {
                        skills.append(sm.get("skillName")).append(", ");
                    }
                }
            } else if (map.get("requiredSkills") instanceof List<?> list) {
                for (Object item : list) {
                    skills.append(item).append(", ");
                }
            }

            return new JobDetails(
                    title != null ? title : "Vị trí tuyển dụng",
                    description != null ? description : "",
                    requirements != null ? requirements : "",
                    skills.toString()
            );
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == HttpStatus.NOT_FOUND.value()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tin tuyển dụng (JD)", e);
            }
            log.warn("job-service returned HTTP {} for jobId {}: {}", e.getStatusCode().value(), jobId, e.getMessage());
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Không thể tải thông tin tin tuyển dụng từ job-service",
                    e);
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Could not fetch JD from job-service for jobId {}: {}", jobId, e.getMessage());
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Không thể tải thông tin tin tuyển dụng từ job-service",
                    e);
        }
    }

    private static String stringOrNull(Object value) {
        return value != null ? value.toString() : null;
    }

    private record JobDetails(String title, String description, String requirements, String skills) {}
}

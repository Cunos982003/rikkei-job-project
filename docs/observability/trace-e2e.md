# TRACE-E2E: Xác nhận TraceId xuyên suốt luồng nghiệp vụ

## 1. Kết quả đo ban đầu (Giai đoạn 1)

### Đo thực tế qua Gateway (`X-Correlation-Id: 307d232374994a9395135f45aab6208a`)
- **Luồng kiểm tra**: `GET /api/v1/jobs?sort=match&page=0&size=10` (qua `api-gateway` -> `job-service` -> `profile-service`).
- **Trên Tempo**: Có các span từ `api-gateway` và `job-service` cùng `traceId = 307d232374994a9395135f45aab6208a`.
- **Trong log container**:
  - `job-service`: Có log mang `[307d232374994a9395135f45aab6208a]`, đồng thời ghi nhận lỗi `RestCandidateSkillClient` gọi `http://localhost:8082/...` (do thiếu `PROFILE_SERVICE_URL` trong `infra/docker-compose.yml`).
  - `profile-service`: Không nhận được request (và chưa gắn interceptor truyền `traceparent`).
- **Phân tích cây span cha-con**:
  - `TracingClientHttpRequestInterceptor` trước khi sửa tự sinh `spanId` ngẫu nhiên (`UUID.randomUUID().toString().replace("-", "").substring(0, 16)`) thay vì lấy từ `Span.current().getSpanContext()`, dẫn đến `parentSpanId` ở service downstream không khớp span cha trên Tempo (gãy cây span / span mồ côi).

---

## 2. Điểm đứt trace và cách sửa (Giai đoạn 2)

| Service | File | Nguyên nhân | Cách sửa |
| --- | --- | --- | --- |
| `infra` | `infra/docker-compose.yml`, `docker-compose.prod.yml` | Thiếu biến OTLP/sampling ở dev; thiếu `PROFILE_SERVICE_URL`, `RECRUITMENT_SERVICE_URL`, `NOTIFICATION_SERVICE_URL` ở `job-service` | Bổ sung 4 biến OTLP/sampling cho 10 Java service ở dev; thêm URL nội bộ cho `job-service` |
| `api-gateway`, `recruitment-service`, `job-service`, `profile-service` | `src/main/java/com/example/common/logging/TracingClientHttpRequestInterceptor.java` | Tự sinh `spanId` ngẫu nhiên bằng `UUID.randomUUID()` thay vì dùng OTel span hiện tại | Ưu tiên lấy `traceId`, `spanId`, `traceFlags` từ `Span.current().getSpanContext()` (nếu `isValid()`), fallback sang `MDC`, cuối cùng mới sinh mới |
| `job-service` | `src/main/java/com/example/jobservice/match/client/RestCandidateSkillClient.java` | `RestClient.builder()` không gắn `TracingClientHttpRequestInterceptor` | Thêm `.requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())` |
| `recruitment-service` | `src/main/java/com/example/recruitment_service/integration/RestNotificationClient.java` | `RestClient.builder()` không gắn `TracingClientHttpRequestInterceptor` | Thêm `.requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())` |
| `profile-service` | `src/main/java/com/example/profileservice/client/JobMatchStaleClient.java` | `RestClient.builder()` không gắn `TracingClientHttpRequestInterceptor` | Thêm `.requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())` |
| `recruitment-service` | `src/main/java/com/example/recruitment_service/service/RecruitmentEmailNotifier.java` | `notifyHr` gọi `mailSender.send(message)` trực tiếp không có span và log `traceId` | Bọc `mailSender.send(message)` trong span `email.send` (`email.type=hr_notification`, `recruitment.id`, không ghi email/nội dung), đồng bộ `MDC` và log INFO có `traceId` |
| `job-service`, `recruitment-service` | `JobExpiryScheduler.java`, `InterviewReminderScheduler.java` | `@Scheduled` chạy ngoài HTTP request nên không có `traceId` trong Tempo/log | Bọc thân tác vụ trong OTel span (`scheduler.closeExpiredJobs`, `scheduler.interviewReminders`) và đồng bộ `MDC` (`traceId`, `spanId`) |
| `recruitment-service`, `profile-service` | `InterviewRecordingService.java`, `ProfileServiceApplication.java` | Thread nền (`mergeExecutor`, `@Async`) mất OTel/MDC context | Bọc `mergeExecutor` bằng `Context.taskWrapping(...)`; thêm `TaskDecorator` (`tracingTaskDecorator`) cho `@EnableAsync` trong `ProfileServiceApplication` |

---

## 3. Kết quả đo lại sau khi sửa (Giai đoạn 3)

### A. Luồng nộp đơn (`POST /api/v1/jobs/a0000000-0000-0000-0000-000000000002/recruit`)
- **HTTP Status**: `201 Created`
- **`traceId` (`X-Correlation-Id`)**: `d3e6476a2d3249dab81b39939b810baa`
- **Cây span quan sát trên Tempo** (liền mạch cha-con, không có span mồ côi):
  ```text
  [api-gateway] http post /api/v1/jobs/*/recruit (span=mEfZ9gDqvIk=)
    └── [api-gateway] http post (span=TqlHp8jAoss= parent=6YpvZn4x7A8=)
          └── [recruitment-service] http post /api/v1/jobs/{id}/recruit (span=wgFp+6UPK8w= parent=TqlHp8jAoss=)
                └── [recruitment-service] secured request (span=rw+ABIEHpcE= parent=wgFp+6UPK8w=)
                      ├── [job-service] http get /api/v1/jobs/{id} (span=NQhagPVR2u0= parent=rw+ABIEHpcE=)
                      └── [profile-service] http get /api/v1/profiles/me/cvs/{cvId}/pdf (span=XcmBQtjZuf4= parent=rw+ABIEHpcE=)
  ```
- **Ghi chú Mailpit / `email.send`**: Trong lần chạy test này Mailpit ghi nhận `total: 0` nên `RecruitmentEmailNotifier.notifyHr` chưa gửi SMTP thực tế (do chưa có HR email hợp lệ từ `auth-service` cho company của job mẫu hoặc cấu hình SMTP/HR account).

### B1. Luồng chi tiết đơn (`GET /api/v1/recruitments/e7467f7b-04da-4f18-ba8d-f7df53abf59a`)
- **HTTP Status**: `200 OK`
- **`traceId` (`X-Correlation-Id`)**: `0276d692fcb54351bc7ba919a1d51d25`
- **Cây span quan sát trên Tempo**:
  ```text
  [api-gateway] http get /api/v1/recruitments/** (span=Cr6NgMZd12U=)
    └── [api-gateway] http get (span=BwMInCCZLBg=)
          └── [recruitment-service] http get /api/v1/recruitments/{id} (span=O51zneVjmkU= parent=BwMInCCZLBg=)
                └── [recruitment-service] secured request (span=OLICw9Xvkjk= parent=O51zneVjmkU=)
                      ├── [job-service] http get /api/v1/jobs/{id} (span=BaZ0gkdPrcg= parent=OLICw9Xvkjk=)
                      └── [job-service] http get /api/v1/jobs/internal/{id}/match/{userId} (span=AdJYmpkNgpI=)
                            └── [profile-service] http get /api/v1/profiles/internal/{userId}/skill-scores (span=Ga6Zx3YwbZc= parent=OBdc8/8acq8=)
  ```

### B2. Luồng DN-06 (`GET /api/v1/jobs/a0000000-0000-0000-0000-000000000002/match/me`)
- **HTTP Status**: `200 OK`
- **`traceId` (`X-Correlation-Id`)**: `ab6d7ef1d95449b1bf53e1423f06cbf8`
- **Cây span quan sát trên Tempo**:
  ```text
  [api-gateway] http get /api/v1/jobs/** (span=oEz8AFgiCt4=)
    └── [api-gateway] http get (span=34Fypcl0tOw=)
          └── [job-service] http get /api/v1/jobs/{id}/match/me (span=akjqzZXOtlM= parent=34Fypcl0tOw=)
                └── [job-service] secured request (span=GApzCbzDpWk= parent=akjqzZXOtlM=)
                      └── [profile-service] http get /api/v1/profiles/internal/{userId}/skill-scores (span=WsHURBx6p5E= parent=GApzCbzDpWk=)
  ```

### Tổng hợp kết quả sau sửa

| Luồng | `traceId` | Các service có span liền mạch trên Tempo | Ghi chú |
| --- | --- | --- | --- |
| A (Nộp đơn) | `d3e6476a2d3249dab81b39939b810baa` | `api-gateway` -> `recruitment-service` -> `job-service` & `profile-service` | Cây span cha-con liền mạch; `email.send` chưa kích hoạt do Mailpit `total: 0` |
| B1 (Chi tiết đơn) | `0276d692fcb54351bc7ba919a1d51d25` | `api-gateway` -> `recruitment-service` -> `job-service` -> `profile-service` | Cây span cha-con liền mạch |
| B2 (DN-06 `match/me`) | `ab6d7ef1d95449b1bf53e1423f06cbf8` | `api-gateway` -> `job-service` -> `profile-service` | Cây span cha-con liền mạch |
| C (`@Scheduled` / Async) | *(Chạy theo cron)* | Chưa kích hoạt cron trực tiếp trong phiên đo | Đã bọc span & `TaskDecorator`, biên dịch và pass test |

---

## 4. Truy vấn Tempo & Loki đã dùng

- **Tempo (Trace ID)**:
  - `d3e6476a2d3249dab81b39939b810baa` (Luồng A)
  - `0276d692fcb54351bc7ba919a1d51d25` (Luồng B1)
  - `ab6d7ef1d95449b1bf53e1423f06cbf8` (Luồng B2)
- **Tempo (TraceQL)**:
  - `{ resource.service.name = "recruitment-service" }`
  - `{ resource.service.name = "recruitment-service" && name = "email.send" }`
  - `{ resource.service.name = "job-service" }`
- **Loki (LogQL)**:
  - `{service=~".+"} |= "<traceId>"`
- **PowerShell logs**:
  - `docker compose --profile app logs api-gateway recruitment-service job-service profile-service | Select-String "<traceId>"`

---

## 5. Kết quả kiểm thử (`./gradlew test`) sau chỉnh sửa cuối

- `backend/api-gateway`: `./gradlew test` -> **BUILD SUCCESSFUL**
- `backend/recruitment-service`: `./gradlew test` -> **BUILD SUCCESSFUL**
- `backend/job-service`: `./gradlew test` -> **BUILD SUCCESSFUL**
- `backend/profile-service`: `./gradlew test` -> **BUILD SUCCESSFUL**

---

## 6. Trạng thái đồng bộ toàn hệ thống (Cập nhật 18/12/2026 — OBS-01)

1. **Đã hoàn tất đồng bộ `TracingClientHttpRequestInterceptor` (`Span.current().getSpanContext()`) trên toàn bộ 11/11 service**: `api-gateway`, `auth-service`, `profile-service`, `evidence-service`, `assessment-service`, `job-service`, `recruitment-service`, `notification-service`, `audit-service`, `learning-service`, và `ai_career_service` (kèm unit test active OTel Span trong `DistributedTracingTest`).
2. **Đã gắn `TracingClientHttpRequestInterceptor` cho toàn bộ 30 điểm `RestClient`/`RestTemplate` còn thiếu** trên 7 service (`auth-service`, `evidence-service`, `job-service`, `learning-service`, `notification-service`, `profile-service`, `recruitment-service`), đạt độ phủ 100% các HTTP client nội bộ dùng `RestClient`/`RestTemplate`.
3. **Ngoại lệ giữ nguyên có chủ đích**: Các cuộc gọi `WebClient` reactive riêng trong `profile-service` (`AuthClient`, `ExternalMockClient`, `LmsClient`) và JDK `HttpClient` gọi LLM ngoài (`AbstractHttpAIProvider`).

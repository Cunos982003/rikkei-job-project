# Đặc Tả Giao Tiếp Liên Dịch Vụ (Service Communication Specification)

Tài liệu này quy định cơ chế giao tiếp giữa 11 microservice trong **Rikkei Jobs**, bao gồm giao thức, xác thực nội bộ, timeout, lan truyền trace, ranh giới transaction và chiến lược chịu lỗi.

> Xem thêm tài liệu tổng hợp đầy đủ từng endpoint & sơ đồ tuần tự dữ liệu cho mọi luồng nghiệp vụ tại: [INTER_SERVICE_DATA_FLOW.md](../INTER_SERVICE_DATA_FLOW.md).

---

## 1. Giao thức giao tiếp đang sử dụng

| Kênh giao tiếp | Công nghệ | Phạm vi sử dụng |
|---|---|---|
| **Client → Gateway** | HTTP/1.1 REST (JSON `ApiResponse<T>`) & WebSocket | Toàn bộ API từ Frontend SPA đi qua Nginx → `api-gateway` (`:8080`) |
| **Service ↔ Service (nội bộ)** | HTTP/1.1 REST đồng bộ qua Spring `RestClient` | Tra cứu dữ liệu, đồng bộ trạng thái, ghi audit, gửi thông báo |
| **Thời gian thực (Real-time)** | **SSE** (`SseEmitter`) & **WebSocket + WebRTC** (`coturn` STUN/TURN) | Đẩy thông báo in-app (`notification-service` `/api/v1/notifications/stream`), AI chat streaming (`ai-career-service`), signaling phòng phỏng vấn (`recruitment-service` `/ws/interviews`) |
| **Tích hợp ngoài** | HTTP/1.1 REST + SMTP | LMS / Khảo thí / PM (`X-Service-Key`), LLM Providers (OpenAI/Gemini/Claude), SMTP Email |

> **Lưu ý kiến trúc:** Hệ thống **không dùng Apache Kafka** ở bản triển khai hiện tại. Mọi tích hợp liên service chạy qua REST nội bộ có timeout ngắn, idempotency key và cơ chế retry/afterCommit để giữ hạ tầng gọn nhẹ trên VPS.

---

## 2. Ma trận giao tiếp liên dịch vụ (Outbound → Inbound)

```mermaid
flowchart LR
    GW["api-gateway :8080"] --> ALL["10 Backend Services"]
    REC["recruitment :8086"] -->|"JD, Private JD check"| JOB["job :8085"]
    REC -->|"CV snapshot, unlock contact"| PROF["profile :8082"]
    REC -->|"Skills, evaluations"| ASSESS["assessment :8084"]
    REC -->|"User lookup"| AUTH["auth :8081"]
    REC -->|"In-app + Email"| NOTI["notification :8087"]
    REC -->|"Audit log"| AUDIT["audit :8088"]

    JOB -->|"Public profiles"| PROF
    JOB -->|"Verified skills"| ASSESS
    JOB -->|"IOC enroll/unenroll & applied check"| REC
    JOB -->|"Notifications"| NOTI

    LEARN -->|"Resolve lmsUserId"| AUTH
    LEARN -->|"Read skills & sync LMS evidence"| ASSESS
    LEARN -->|"Read JD & check mentor scope"| JOB
    LEARN -->|"Notifications"| NOTI

    EVID -->|"Evidence/score check"| ASSESS
    EVID -->|"Disciplinary restriction & complaint saga"| JOB
    EVID -->|"Lock user / lookup"| AUTH
    EVID -->|"Notifications"| NOTI
    EVID -->|"Audit log"| AUDIT

    AI["ai-career :8090"] -->|"CV & profile (forward JWT)"| PROF
    AI -->|"Verified skills"| ASSESS
    AI -->|"Jobs list & match"| JOB
    AI -->|"Admin alerts"| NOTI
    REC -->|"AI match score & stats"| AI
```

---

## 3. Xác thực nội bộ & Lan truyền ngữ cảnh

### 3.1. Xác thực nội bộ fail-closed (`X-Internal-Service-Token`)
- Mọi endpoint thuộc `/internal/**` (hoặc `/api/v1/*/internal/**`) **bắt buộc** kiểm tra header `X-Internal-Service-Token` khớp biến môi trường `INTERNAL_SERVICE_TOKEN` (so sánh hằng thời gian `MessageDigest.isEqual`).
- **Quy tắc fail-closed**: Nếu `INTERNAL_SERVICE_TOKEN` bị bỏ trống hoặc header không khớp, service đích trả ngay **`403 Forbidden`** (tuyệt đối không fallback về giá trị mặc định hay cho qua khi có JWT thông thường).

### 3.2. Forward `Authorization` khi đọc tài nguyên theo quyền người dùng
- Khi một service thay mặt người dùng gọi service khác để đọc tài nguyên có kiểm tra quyền hiển thị (ví dụ `recruitment-service` hoặc `learning-service` gọi `job-service` đọc **Private JD**, hoặc `ai_career_service` gọi `profile-service` đọc CV của chính ứng viên), service gọi đi **bắt buộc forward header `Authorization: Bearer <JWT>`**.

### 3.3. Lan truyền Distributed Trace (`traceparent`)
- Các `RestClient` nội bộ gắn `TracingClientHttpRequestInterceptor` để tự động chèn header W3C `traceparent` / `tracestate`, giúp Grafana Tempo nối liền toàn bộ span từ `api-gateway` xuyên qua mọi service đích.

---

## 4. Timeout, Retry, Idempotency & Ranh giới Transaction

| Hạng mục | Quy chuẩn thực tế trong mã nguồn |
|---|---|
| **Connect Timeout** | `2s – 3s` (tránh treo thread Tomcat khi service đích đang khởi động lại) |
| **Read Timeout** | `3s – 5s` cho gọi nội bộ; riêng `ai_career_service` gọi LLM dùng `AI_RECOMMENDATION_TIMEOUT_SECONDS=10` (mặc định `10s`) |
| **Ranh giới `@Transactional`** | **Không** giữ `@Transactional` bao quanh các lời gọi HTTP đồng bộ sang service khác (`InterviewScheduleService.proposeSlots`/`pickSlot`/`completeInterview`, `ComplaintExecutionService.executeComplaintAction`/`getEnrolledInternsDetail`, `MentorEvaluationService.submitEvaluation`, `ContactAccessService.getContact`, `ProfileCommandService.getOrCreateProfile`, `InternComplaintService.listForHr`/`getDetail`, `HrAccountAdminService` & `UserAccountAdminService` với `CompanyStatusClient.isCompanyLocked`) và đẩy side-effect (gửi thông báo, đóng phòng WebSocket `signalingHandler.closeRoom`, gửi email, xóa tệp vật lý) sang `TransactionSynchronizationManager.registerSynchronization(afterCommit)` hoặc tác vụ bất đồng bộ. |
| **Transaction tách biệt (`REQUIRES_NEW`)** | `GapAnalysisServiceImpl.analyzeGap` dùng `@Transactional(propagation = REQUIRES_NEW, noRollbackFor = {BusinessException.class, ResourceNotFoundException.class})` để lỗi gọi `job-service`/`assessment-service` không làm rollback transaction của `LearningPathService`. |
| **Idempotency** | `notification-service` dùng khóa duy nhất `(user_id, idempotency_key)` để tránh gửi trùng thông báo khi retry. |
| **Retry có trạng thái** | `learning-service` dùng cột `enrollments.skill_synced = false` để `DailyEnrollmentSyncJob` tự động đồng bộ lại bằng chứng kỹ năng sang `assessment-service` nếu lần gọi trước thất bại. |
| **Degradation an toàn** | `AdminDashboardController` (`recruitment-service`) đánh dấu cờ `degraded: true` khi một service phụ tạm thời không phản hồi thay vì làm sập toàn bộ dashboard. `profile-service` gắn header `X-Assessments-Degraded: true` trên `/api/v1/profiles/internal/batch-public-candidates`; `job-service` (`RestPublicCandidateClient` / `CandidateSearchService`) đọc header này và **không ghi cache `match_scores`** khi upstream bị degraded. |
| **Chuẩn kích thước Batch & Mã kỹ năng** | Batch điểm năng lực giữa `job-service` → `profile-service` → `assessment-service` đồng bộ chunk = **`200`** user/request. Mã kỹ năng chuẩn duy nhất cho Java là **`JAVA_CORE`** (`assessment-service` `V10`, alias `JAVA → JAVA_CORE` và trả `422` nếu không tìm thấy tại `/lms-evidence`); `GET /jobs` xuất đồng thời cả `skillId` và `skillCode` cho `ai_career_service` (phân trang `size=100`). |
| **Cắt chu trình đệ quy `profile↔assessment`** | `InternshipSyncService` (`profile-service`) chỉ kích hoạt `assessment-service` `recomputeSkills` trong `afterCommit()`; `BadgeEvaluationService` gọi `getInternshipSummary` đúng 1 lần/user thay vì 2 lần. |
| **Saga IOC & Khiếu nại 2 vòng** | `evidence-service` đặt `readTimeout = 20s` khi gọi `job-service` (`connect=2s / read=4s`, không retry `4xx`), khóa chuyển trạng thái qua `@Version` / `FOR UPDATE` + trạng thái trung gian **`EXECUTING`** trước khi gọi `job-service`/`assessment-service` (tránh double execution), chuyển sang **`COMPENSATION_PENDING`** trước khi hoàn tác để chỉ hoàn tất hủy/trả sửa khi `POST /api/v1/jobs/internal/complaints/{complaintId}/compensate` xác nhận thành công (nếu thất bại trả `502`). Đóng Private JD, đóng Batch IOC và `completePlacement` giải phóng thực tập sinh theo 1 chiều sau commit qua 3 endpoint idempotent: `POST /api/v1/jobs/internal/ioc-enrollments/release`, `POST /api/v1/recruitments/internal/ioc-placements/release`, `POST /api/v1/profiles/internal/internships/status` (chỉ ẩn portfolio + recompute badge khi `targetStatus=REMOVED`). `POST /api/v1/recruitments/internal/ioc-enroll` trả kết quả theo từng ứng viên (`acceptedUserIds`, `rejected`) để `job-service` chỉ đồng bộ người hợp lệ sang `profile-service`. |
| **Handshake 2 chiều Private JD (`V28`)** | Thương thảo giữa `HR ↔ Staff` chạy trên `internal_internship_proposals` (`awaitingParty`, `revisionCount`, `jdDraftJson`) và đẩy thông báo qua `auth-service` + `notification-service` theo `afterCommit`; chỉ khi bên giữ lượt chốt `POST /api/v1/internal-proposals/{id}/confirm` thì `job-service` mới tạo `Job` (`PRIVATE`, `APPROVED`) và kích hoạt đồng bộ 2 pha sang `recruitment-service` / `profile-service` (xem chi tiết tại [INTER_SERVICE_DATA_FLOW.md](../INTER_SERVICE_DATA_FLOW.md#45-lu%E1%BB%93ng-jd-th%E1%BB%B1c-t%E1%BA%ADp-n%E1%BB%99i-b%E1%BB%99-private-ioc-handshake-2-chi%E1%BB%81u-hr--staff--candidate)). |
| **GDPR Erasure xuyên service** | `profile-service` điều phối `DELETE /api/v1/profiles/me/erasure` qua chuẩn `DELETE <internal-prefix>/{userId}/erasure` (`auth-service` trước, xóa `profile_db` kèm outbox `gdpr_erasure_jobs`, sau đó fan-out 8 service còn lại kèm `GdprErasureOutboxService` tự retry nền với backoff nếu downstream tạm thời lỗi). |
| **Batch kiểm tra đơn ứng tuyển (`X5-04`)** | `recruitment-service` mở `POST /api/v1/recruitment/applications/check-batch` (tối đa `500` IDs/lượt, loại trừ `WITHDRAWN` và `REJECTED`); `profile-service` (`CandidateDirectoryController`) gọi 1 lần theo batch thay vì lặp `2×N`. |
| **Chính sách `503` & Lô chi tiết thực tập sinh** | `job-service` giữ **fail-closed** cho chuyển bước tích cực (`acceptOffer`, `transition`, `pickSlot`, `InterviewRecordingService.requireCompanyHrSchedule(..., rejectClosedJob=true)`) và **fail-open** qua `JobServiceClient.getJobInternalFailOpen` cho đọc/hủy/từ chối (`withdraw`, `declineOffer`, `getRoomAccess`, `confirmAttendance`). `ComplaintExecutionService.getEnrolledInternsDetail` dùng `candidateSkillClient.getBatchSummaries` theo lô, chỉ fallback `getSkills` khi danh sách summary rỗng (chặn N+1). |
| **Batch trạng thái ứng tuyển trên tìm kiếm HR** | `recruitment-service` mở `POST /api/v1/recruitment/applications/statuses-by-job` (`X-Internal-Service-Token`, tối đa `500` IDs/lượt); `job-service` (`CandidateSearchService` qua `RestRecruitmentSyncClient`, fail-open) gọi 1 lần theo trang kết quả để gắn `applicationStatus` (`SUBMITTED`/`SCREENING`/`INTERVIEW`/`OFFER`/`HIRED`) và che `null` với `REJECTED`/`WITHDRAWN` (giữ nguyên khóa PII). |
| **Mở liên hệ PII 3 trạng thái, Ứng viên tự duyệt & Cooldown** | `profile-service` (`ContactAccessService`) dùng `resolveAccessVia` phân biệt căn cứ `APPLICATION` (ứng tuyển theo doanh nghiệp) và `APPROVED_REQUEST` (chính ứng viên chấp thuận qua `/api/v1/me/contact-requests/{id}/approve|reject`, chỉ mở khóa cho đúng tài khoản `hrId` gửi yêu cầu), trả cờ `contactAccessStatus` (`LOCKED`/`PENDING`/`UNLOCKED`) trên `GET /api/v1/candidates/{userId}`, chặn trùng đơn và tính cooldown theo từng cặp `(hrId, userId)`, đọc tham số cooldown `profile.contact_request_cooldown_days` từ `auth-service` (`UploadLimitSettingsClient`, mặc định `1` ngày/lần) trước khi mở DB transaction, đẩy thông báo yêu cầu mới/kết quả duyệt tới ứng viên/HR sau commit (`afterCommit`, không gửi thông báo mỗi lượt HR xem), và gọi batch `POST /api/v1/auth/internal/users/batch` để enrich `hrName`/`hrEmail` cho nhật ký và chế độ giám sát chỉ xem của `STAFF`. |
| **Phân tách `EXPIRED` vs `CLOSED` & Khóa cứng JD đã đóng** | `JobExpiryScheduler` (`job-service`) chuyển JD `PUBLIC` quá hạn `deadline` từ `APPROVED → EXPIRED` (ngừng nhận đơn/lời mời mới nhưng vẫn cho xử lý nốt hồ sơ đã nộp). Khi HR hoặc Staff đóng tin (`CLOSED`), `job-service` giải phóng TTS thực tập nội bộ và gọi bất đồng bộ sau commit `POST /api/v1/recruitments/internal/jobs/{jobId}/notify-closed` để thông báo cho ứng viên có đơn chưa kết thúc, ngắt ngay các phòng Meet WebSocket đang mở (`closeRoom`), kèm thông báo cho `JobInvitation` `PENDING`. Mọi thao tác mutate ở `recruitment-service` (HR chuyển bước, tạo/sửa/xóa/chấm vòng PV, đề xuất/đổi lịch, upload/finalize ghi hình, gửi Offer, xác nhận onboard; Candidate rút đơn, chọn slot PV, xác nhận tham dự `/interviews/confirmation`, vào phòng `/room-access`, chấp nhận/từ chối Offer) và `job-service` (từ chối lời mời, nhắn tin đề xuất nội bộ) đều kiểm tra **trước khi mở DB TX** và trả `409 Conflict` (`JOB_CLOSED`) nếu JD `CLOSED`, đồng thời giữ mở các API xem/tải recording (`getRecordingStatus`, `listRecordings`, `streamRecording`); các scheduler nền (`expireOverdueOffers`, `expireOverdueInterviewInvitations`, `sendDueReminders`) bỏ qua toàn bộ bản ghi thuộc JD `CLOSED`. Riêng **chấm điểm cuối đợt cho Mentor IOC**: Mentor vẫn được phép xem danh sách học viên/JD đã đóng hoặc hết hạn và chấm phiếu đánh giá bình thường trên các đợt `COMPLETED`/`CLOSED` và JD nội bộ `CLOSED`/`EXPIRED` (trừ trường hợp học viên bị gỡ kỷ luật `REMOVED`), đồng thời nhận thông báo nhắc chấm điểm (`MENTOR_EVALUATION_REMINDER` → `/mentor/evaluations`) ngay khi đợt thực tập kết thúc hoặc Private JD đóng/hết hạn. Chính sách `503 SERVICE_UNAVAILABLE` từ `job-service`: giữ **fail-closed** cho chuyển bước tích cực (`acceptOffer`, `transition`) và **fail-open** qua `JobServiceClient.getJobInternalFailOpen` cho đọc/hủy/từ chối (`withdraw`, `declineOffer`, `getRoomAccess`, `confirmAttendance`); `jobStatus` được enrich theo lô qua `POST /api/v1/jobs/internal/statuses` trên danh sách đơn và phỏng vấn HR. |
| **Lan truyền khóa / đổi vai trò (`X5-03`)** | `auth-service` (`ProfileVisibilityClient`) gọi bất đồng bộ sau commit `POST /api/v1/profiles/internal/{userId}/force-private` khi khóa user hoặc đổi role rời `CANDIDATE`; `profile-service` chuyển `visibility = PRIVATE` và đánh dấu `match_scores` stale sau commit. |

---

## 5. Quy tắc địa chỉ dịch vụ trong Docker

Trong `infra/docker-compose.yml` và `docker-compose.prod.yml`, toàn bộ biến `*_SERVICE_URL` phải trỏ tới **tên service nội bộ của Docker network** (`http://<service-name>:<port>`), tuyệt đối không để fallback về `localhost` trong container:
- `AUTH_SERVICE_URL=http://auth-service:8081`
- `PROFILE_SERVICE_URL=http://profile-service:8082`
- `EVIDENCE_SERVICE_URL=http://evidence-service:8083`
- `ASSESSMENT_SERVICE_URL=http://assessment-service:8084`
- `JOB_SERVICE_URL=http://job-service:8085`
- `RECRUITMENT_SERVICE_URL=http://recruitment-service:8086`
- `NOTIFICATION_SERVICE_URL=http://notification-service:8087`
- `AUDIT_SERVICE_URL=http://audit-service:8088`
- `LEARNING_SERVICE_URL=http://learning-service:8089`
- `AI_CAREER_SERVICE_URL=http://ai-career-service:8090`

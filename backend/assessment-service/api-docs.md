# API Documentation — `assessment-service`

| Thông tin | Chi tiết |
|---|---|
| **Service** | `assessment-service` (Java 17 / Spring Boot `4.1.2` / Gradle) |
| **Cổng nội bộ** | `:8084` (`http://assessment-service:8084` trong Docker network) |
| **Cơ sở dữ liệu** | `assessment_db` |
| **Số Controller / Endpoint** | `16` controller · `65` endpoint |
| **Trách nhiệm chính** | Danh mục kỹ năng & đề đánh giá, bằng chứng & điểm kỹ năng có trọng số, phiếu Mentor (kèm kỹ năng JD), tự đánh giá, huy hiệu |

> **Chuẩn phản hồi & bảo mật:** Toàn bộ API tuân thủ envelope `ApiResponse<T>` ([docs/quy-chuan-api-response.md](../../docs/quy-chuan-api-response.md)). Các endpoint người dùng xác thực qua `Authorization: Bearer <JWT>` (đi qua `api-gateway :8080`); các endpoint `/internal/**` bắt buộc header `X-Internal-Service-Token` (fail-closed → `403`). Xem thêm kiến trúc tổng thể tại [docs/specs/service-specifications.md](../../docs/specs/service-specifications.md).

---

## Danh sách Endpoint theo Controller

### 1. `AdminBadgeController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/admin/badges/candidates` | JWT: ADMIN | query: `q` | Tìm kiếm ứng viên |
| `GET` | `/api/v1/admin/badges/rules` | JWT: ADMIN | — | Lấy huy hiệu quy tắc |
| `GET` | `/api/v1/admin/badges/candidates/{userId}/history` | JWT: ADMIN | — | Lấy lịch sử |
| `POST` | `/api/v1/admin/badges/grant` | JWT: ADMIN | JSON body | Cấp huy hiệu |
| `POST` | `/api/v1/admin/badges/{profileBadgeId}/revoke` | JWT: ADMIN | JSON body | Thu hồi huy hiệu |

### 2. `AdminChangeLogController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/admin/change-logs` | JWT: ADMIN | query: `entity`, `entityId`, `adminIdFilter`, `adminNameFilter`, `adminName`... | Lấy thay đổi nhật ký |

### 3. `AdminEvaluationTemplateController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/admin/evaluation-templates` / `/api/v1/staff/evaluation-templates` | JWT: ADMIN | query: `batchId`, `globalOnly` | Lấy tất cả mẫu |
| `GET` | `/api/v1/admin/evaluation-templates/{id}` / `/api/v1/staff/evaluation-templates/{id}` | JWT: ADMIN | — | Lấy mẫu |
| `POST` | `/api/v1/admin/evaluation-templates` / `/api/v1/staff/evaluation-templates` | JWT: ADMIN | JSON body | Tạo mới mẫu |
| `PUT` | `/api/v1/admin/evaluation-templates/{id}` / `/api/v1/staff/evaluation-templates/{id}` | JWT: ADMIN | JSON body | Cập nhật mẫu |
| `POST` | `/api/v1/admin/evaluation-templates/{id}/clone-to-batch` / `/api/v1/staff/evaluation-templates/{id}/clone-to-batch` | JWT: ADMIN | JSON body | Tạo mới / gửi clone mẫu tới hàng loạt |
| `PATCH` | `/api/v1/admin/evaluation-templates/{id}/active` / `/api/v1/staff/evaluation-templates/{id}/active` | JWT: ADMIN | JSON body | Bật/tắt mẫu đang hoạt động |
| `DELETE` | `/api/v1/admin/evaluation-templates/{id}` / `/api/v1/staff/evaluation-templates/{id}` | JWT: ADMIN | — | Xóa mẫu |
| `POST` | `/api/v1/admin/evaluation-templates/{templateId}/criteria` / `/api/v1/staff/evaluation-templates/{templateId}/criteria` | JWT: ADMIN | JSON body | Thêm tiêu chí |
| `PUT` | `/api/v1/admin/evaluation-templates/{templateId}/criteria/{criteriaId}` / `/api/v1/staff/evaluation-templates/{templateId}/criteria/{criteriaId}` | JWT: ADMIN | JSON body | Cập nhật tiêu chí |
| `DELETE` | `/api/v1/admin/evaluation-templates/{templateId}/criteria/{criteriaId}` / `/api/v1/staff/evaluation-templates/{templateId}/criteria/{criteriaId}` | JWT: ADMIN | — | Xóa tiêu chí |

### 4. `AdminProfileEvidenceController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `PUT` | `/api/v1/admin/evidences/{evidenceId}` | JWT: ADMIN | JSON body | Cập nhật bằng chứng |
| `GET` | `/api/v1/admin/evidences/{evidenceId}/mentor` | JWT: ADMIN | — | Lấy bằng chứng Mentor |

### 5. `AdminScoreWeightController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/admin/score-weights` | JWT: ADMIN | — | Lấy tất cả trọng số |
| `PUT` | `/api/v1/admin/score-weights` | JWT: ADMIN | JSON body | Cập nhật trọng số |
| `POST` | `/api/v1/admin/score-weights/initialize` | JWT: ADMIN | — | Tạo mới / gửi initialize default trọng số |

### 6. `AdminSkillAdjustmentController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `PUT` | `/api/v1/admin/users/{id}/skills/{skillId}/score` | JWT: ADMIN | JSON body | Cập nhật adjust kỹ năng điểm số |
| `DELETE` | `/api/v1/admin/users/{id}/skills/{skillId}/score` | JWT: ADMIN | JSON body; query: `reasonParam` | Xóa kỹ năng điểm số điều chỉnh điểm |
| `GET` | `/api/v1/admin/users/{id}/skills/adjustments` | JWT: ADMIN | — | Lấy điều chỉnh điểm |

### 7. `AdminSkillController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/admin/skills` | JWT: ADMIN | query: `includeInactive` | Lấy tất cả kỹ năng |
| `POST` | `/api/v1/admin/skills` | JWT: ADMIN | JSON body | Tạo mới kỹ năng |
| `PUT` | `/api/v1/admin/skills/{id}` | JWT: ADMIN | JSON body | Cập nhật kỹ năng |
| `DELETE` | `/api/v1/admin/skills/{id}` | JWT: ADMIN | — | Vô hiệu hóa kỹ năng |

### 8. `CompetencyProfileController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/profiles/me/badges` | JWT Bearer | — | Lấy huy hiệu của tôi |
| `GET` | `/api/v1/profiles/{userId}/badges` | JWT Bearer | — | Lấy người dùng huy hiệu |
| `GET` | `/api/v1/profiles/me/competency` | JWT Bearer | — | Lấy năng lực tổng hợp của tôi |
| `GET` | `/api/v1/profiles/{userId}/competency` | JWT Bearer | — | Lấy người dùng năng lực tổng hợp |
| `GET` | `/api/v1/profiles/{userId}/evaluations` | JWT Bearer | — | Lấy ứng viên phiếu đánh giá |
| `GET` | `/api/v1/profiles/me/evaluations` | JWT Bearer | — | Lấy phiếu đánh giá của tôi |

### 9. Mentor Evaluations (DG-01) (`EvaluationController`)
*API khung đánh giá năng lực và phiếu đánh giá của mentor*

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/evaluation-templates` | JWT Bearer | query: `position`, `context` | Lấy danh sách mẫu phiếu đánh giá đang hoạt động |
| `GET` | `/api/v1/evaluations/{id}` | JWT Bearer | — | Lấy chi tiết phiếu đánh giá của mentor |
| `POST` | `/api/v1/evaluations` | JWT Bearer | — | Tạo phiếu đánh giá nháp (DRAFT) |
| `PUT` | `/api/v1/evaluations/{id}` | JWT Bearer | — | Cập nhật phiếu đánh giá nháp (DRAFT) |
| `POST` | `/api/v1/evaluations/{id}/submit` | JWT Bearer | — | Gửi (submit) phiếu đánh giá |

### 10. `InternalAssessmentController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/profiles/internal/pm-source-codes` | `X-Internal-Service-Token` (Internal) | — | Lấy pm source codes (nội bộ) |
| `PUT` | `/api/v1/profiles/internal/{userId}/self-skills-json` | `X-Internal-Service-Token` (Internal) | JSON body | Tạo hoặc cập nhật tự đánh giá kỹ năng từ json (nội bộ) |
| `GET` | `/api/v1/profiles/internal/{userId}/latest-mentor-comment` | `X-Internal-Service-Token` (Internal) | query: `batchId` | Lấy mới nhất Mentor nhận xét (nội bộ) |
| `POST` | `/api/v1/profiles/internal/{userId}/recompute` | `X-Internal-Service-Token` (Internal) | JSON body | Tính lại người dùng kỹ năng (nội bộ) |
| `GET` | `/api/v1/profiles/internal/{userId}/skills` | `X-Internal-Service-Token` (Internal) | — | Lấy người dùng kỹ năng nội bộ |
| `GET` | `/api/v1/profiles/internal/{userId}/badges` | `X-Internal-Service-Token` (Internal) | — | Lấy huy hiệu ứng viên (nội bộ) |
| `POST` | `/api/v1/profiles/internal/skills/batch` | `X-Internal-Service-Token` (Internal) | JSON body | Lấy hàng loạt người dùng bài đánh giá (nội bộ) |
| `POST` | `/api/v1/profiles/internal/evaluations/ensure-for-link` | `X-Internal-Service-Token` (Internal) | JSON body | Tạo mới / gửi ensure phiếu đánh giá cho liên kết (nội bộ) |
| `DELETE` | `/api/v1/profiles/internal/{userId}/erasure` | `X-Internal-Service-Token` (Internal) | — | Xóa toàn bộ dữ liệu năng lực, `score_adjustments` và `evaluations` của ứng viên theo GDPR (nội bộ, idempotent) |

### 11. `InternalEvidenceController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/profiles/internal/evidences/{evidenceId}` | `X-Internal-Service-Token` (Internal) | — | Lấy bằng chứng thông tin (nội bộ) |
| `PUT` | `/api/v1/profiles/internal/evidences/{evidenceId}/mentor-resolve` | `X-Internal-Service-Token` (Internal) | JSON body | Cập nhật Mentor resolve bằng chứng (nội bộ) |
| `POST` | `/api/v1/profiles/internal/lms-evidence` | `X-Internal-Service-Token` (Internal) | JSON body | Thêm LMS bằng chứng (chuẩn hóa `JAVA` → `JAVA_CORE`, trả `422` nếu không tìm thấy `skillCode`) (nội bộ) |

### 12. Mentor Tasks (DG-04) (`MentorEvaluationTaskController`)
*API danh sách ứng viên/vòng phỏng vấn cần mentor đánh giá và tóm tắt năng lực ứng viên*

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/mentor/evaluation-tasks` | JWT: MENTOR (hoặc STAFF/ADMIN) | — | Lấy danh sách phiếu cần đánh giá của mentor |
| `GET` | `/api/v1/mentor/students` | JWT: MENTOR (hoặc STAFF/ADMIN) | — | Lấy danh sách thực tập sinh IOC của mentor |
| `GET` | `/api/v1/mentor/candidates/{userId}/summary` | JWT: MENTOR (hoặc STAFF/ADMIN) | query: `batchId` | Lấy tóm tắt kỹ năng và task thực tập của ứng viên |
| `GET` | `/api/v1/mentor/students/{userId}/evaluations` | JWT: MENTOR (hoặc STAFF/ADMIN) | — | Lấy lịch sử phiếu đánh giá của mentor đối với một thực tập sinh |
| `GET` | `/api/v1/mentor/assigned-candidates` | JWT: MENTOR (hoặc STAFF/ADMIN) | query: `keyword`, `batchId` | Bước 1: Lấy danh sách ứng viên được phân công cho Mentor hiện tại |
| `GET` | `/api/v1/mentor/assigned-candidates/{userId}/jds` | JWT: MENTOR (hoặc STAFF/ADMIN) | — | Bước 2: Lấy danh sách JD ứng viên đang tham gia (tham chiếu đợt thực tập IOC) |
| `GET` | `/api/v1/mentor/jds/{jobId}/evaluation-context` | JWT: MENTOR (hoặc STAFF/ADMIN) | — | Bước 3: Lấy danh sách kỹ năng của JD và tóm tắt đợt thực tập IOC để Mentor chấm điểm |

### 13. Self-Assessment (DG-02) (`SelfAssessmentController`)
*API ứng viên tự đánh giá và so sánh với kết quả đo*

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/me/self-assessment/template` / `/me/self-assessment/template` | JWT Bearer | — | Lấy khung tiêu chí tự đánh giá |
| `POST` | `/api/v1/me/self-assessments` / `/me/self-assessments` | JWT Bearer | JSON body | Gửi bản tự đánh giá năng lực |
| `GET` | `/api/v1/me/skill-comparison` / `/me/skill-comparison` | JWT Bearer | — | So sánh điểm tự đánh giá với kết quả đo |

### 14. `SkillProfileController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/profiles/me/skills` | JWT Bearer | — | Lấy kỹ năng của tôi |
| `GET` | `/api/v1/profiles/{userId}/skills` | JWT Bearer | — | Lấy người dùng kỹ năng |
| `PUT` | `/api/v1/profiles/me/self-skills` | JWT Bearer | JSON body | Tạo hoặc cập nhật tự đánh giá kỹ năng |

### 15. `InternalSkillScoreController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/profiles/internal/{userId}/skill-scores` | `X-Internal-Service-Token` (Internal) | — | Lấy ứng viên kỹ năng điểm số (nội bộ) |

### 16. `SkillCatalogController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/skill-catalog` / `/api/v1/skills` | JWT Bearer | query: `group`, `q` | Lấy kỹ năng |

---

## Health & Observability

- `GET /actuator/health` — Kiểm tra tình trạng container (`healthcheck` Docker).
- `GET /actuator/prometheus` — Xuất metric JVM/HTTP cho Prometheus.
- Swagger UI (môi trường dev): `http://localhost:8084/swagger-ui/index.html` *(tắt ở production)*.

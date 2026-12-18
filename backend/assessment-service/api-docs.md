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
| `GET` | `/api/v1/admin/badges/candidates` | JWT: ADMIN | query: `q` | Search Candidates |
| `GET` | `/api/v1/admin/badges/rules` | JWT: ADMIN | — | Get Badge Rules |
| `GET` | `/api/v1/admin/badges/candidates/{userId}/history` | JWT: ADMIN | — | Get History |
| `POST` | `/api/v1/admin/badges/grant` | JWT: ADMIN | JSON body | Grant Badge |
| `POST` | `/api/v1/admin/badges/{profileBadgeId}/revoke` | JWT: ADMIN | JSON body | Revoke Badge |

### 2. `AdminChangeLogController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/admin/change-logs` | JWT: ADMIN | query: `entity`, `entityId`, `adminIdFilter`, `adminNameFilter`, `adminName`... | Get Change Logs |

### 3. `AdminEvaluationTemplateController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/admin/evaluation-templates` / `/api/v1/staff/evaluation-templates` | JWT: ADMIN | query: `batchId`, `globalOnly` | Get All Templates |
| `GET` | `/api/v1/admin/evaluation-templates/{id}` / `/api/v1/staff/evaluation-templates/{id}` | JWT: ADMIN | — | Get Template |
| `POST` | `/api/v1/admin/evaluation-templates` / `/api/v1/staff/evaluation-templates` | JWT: ADMIN | JSON body | Create Template |
| `PUT` | `/api/v1/admin/evaluation-templates/{id}` / `/api/v1/staff/evaluation-templates/{id}` | JWT: ADMIN | JSON body | Update Template |
| `POST` | `/api/v1/admin/evaluation-templates/{id}/clone-to-batch` / `/api/v1/staff/evaluation-templates/{id}/clone-to-batch` | JWT: ADMIN | JSON body | Clone Template To Batch |
| `PATCH` | `/api/v1/admin/evaluation-templates/{id}/active` / `/api/v1/staff/evaluation-templates/{id}/active` | JWT: ADMIN | JSON body | Toggle Template Active |
| `DELETE` | `/api/v1/admin/evaluation-templates/{id}` / `/api/v1/staff/evaluation-templates/{id}` | JWT: ADMIN | — | Delete Template |
| `POST` | `/api/v1/admin/evaluation-templates/{templateId}/criteria` / `/api/v1/staff/evaluation-templates/{templateId}/criteria` | JWT: ADMIN | JSON body | Add Criteria |
| `PUT` | `/api/v1/admin/evaluation-templates/{templateId}/criteria/{criteriaId}` / `/api/v1/staff/evaluation-templates/{templateId}/criteria/{criteriaId}` | JWT: ADMIN | JSON body | Update Criteria |
| `DELETE` | `/api/v1/admin/evaluation-templates/{templateId}/criteria/{criteriaId}` / `/api/v1/staff/evaluation-templates/{templateId}/criteria/{criteriaId}` | JWT: ADMIN | — | Delete Criteria |

### 4. `AdminProfileEvidenceController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `PUT` | `/api/v1/admin/evidences/{evidenceId}` | JWT: ADMIN | JSON body | Update Evidence |
| `GET` | `/api/v1/admin/evidences/{evidenceId}/mentor` | JWT: ADMIN | — | Get Evidence Mentor |

### 5. `AdminScoreWeightController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/admin/score-weights` | JWT: ADMIN | — | Get All Weights |
| `PUT` | `/api/v1/admin/score-weights` | JWT: ADMIN | JSON body | Update Weights |
| `POST` | `/api/v1/admin/score-weights/initialize` | JWT: ADMIN | — | Initialize Default Weights |

### 6. `AdminSkillAdjustmentController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `PUT` | `/api/v1/admin/users/{id}/skills/{skillId}/score` | JWT: ADMIN | JSON body | Adjust Skill Score |
| `DELETE` | `/api/v1/admin/users/{id}/skills/{skillId}/score` | JWT: ADMIN | JSON body; query: `reasonParam` | Remove Skill Score Adjustment |
| `GET` | `/api/v1/admin/users/{id}/skills/adjustments` | JWT: ADMIN | — | Get Adjustments |

### 7. `AdminSkillController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/admin/skills` | JWT: ADMIN | query: `includeInactive` | Get All Skills |
| `POST` | `/api/v1/admin/skills` | JWT: ADMIN | JSON body | Create Skill |
| `PUT` | `/api/v1/admin/skills/{id}` | JWT: ADMIN | JSON body | Update Skill |
| `DELETE` | `/api/v1/admin/skills/{id}` | JWT: ADMIN | — | Deactivate Skill |

### 8. `CompetencyProfileController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/profiles/me/badges` | JWT Bearer | — | Get My Badges |
| `GET` | `/api/v1/profiles/{userId}/badges` | JWT Bearer | — | Get User Badges |
| `GET` | `/api/v1/profiles/me/competency` | JWT Bearer | — | Get My Competency |
| `GET` | `/api/v1/profiles/{userId}/competency` | JWT Bearer | — | Get User Competency |
| `GET` | `/api/v1/profiles/{userId}/evaluations` | JWT Bearer | — | Get Candidate Evaluations |
| `GET` | `/api/v1/profiles/me/evaluations` | JWT Bearer | — | Get My Evaluations |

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
| `GET` | `/api/v1/profiles/internal/pm-source-codes` | `X-Internal-Service-Token` (Internal) | — | Get Pm Source Codes |
| `PUT` | `/api/v1/profiles/internal/{userId}/self-skills-json` | `X-Internal-Service-Token` (Internal) | JSON body | Upsert Self Skills From Json |
| `GET` | `/api/v1/profiles/internal/{userId}/latest-mentor-comment` | `X-Internal-Service-Token` (Internal) | query: `batchId` | Get Latest Mentor Comment |
| `POST` | `/api/v1/profiles/internal/{userId}/recompute` | `X-Internal-Service-Token` (Internal) | JSON body | Recompute User Skills |
| `GET` | `/api/v1/profiles/internal/{userId}/skills` | `X-Internal-Service-Token` (Internal) | — | Get User Skills Internal |
| `POST` | `/api/v1/profiles/internal/skills/batch` | `X-Internal-Service-Token` (Internal) | JSON body | Get Batch User Assessments |
| `POST` | `/api/v1/profiles/internal/evaluations/ensure-for-link` | `X-Internal-Service-Token` (Internal) | JSON body | Ensure Evaluation For Link |
| `DELETE` | `/api/v1/profiles/internal/{userId}/erasure` | `X-Internal-Service-Token` (Internal) | — | Erase User Assessment Data |

### 11. `InternalEvidenceController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/profiles/internal/evidences/{evidenceId}` | `X-Internal-Service-Token` (Internal) | — | Get Evidence Info |
| `PUT` | `/api/v1/profiles/internal/evidences/{evidenceId}/mentor-resolve` | `X-Internal-Service-Token` (Internal) | JSON body | Mentor Resolve Evidence |
| `POST` | `/api/v1/profiles/internal/lms-evidence` | `X-Internal-Service-Token` (Internal) | JSON body | Add Lms Evidence |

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
| `GET` | `/api/v1/profiles/me/skills` | JWT Bearer | — | Get My Skills |
| `GET` | `/api/v1/profiles/{userId}/skills` | JWT Bearer | — | Get User Skills |
| `PUT` | `/api/v1/profiles/me/self-skills` | JWT Bearer | JSON body | Upsert Self Skills |

### 15. `InternalSkillScoreController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/profiles/internal/{userId}/skill-scores` | `X-Internal-Service-Token` (Internal) | — | Get Candidate Skill Scores |

### 16. `SkillCatalogController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/skill-catalog` / `/api/v1/skills` | JWT Bearer | query: `group`, `q` | Get Skills |

---

## Health & Observability

- `GET /actuator/health` — Kiểm tra tình trạng container (`healthcheck` Docker).
- `GET /actuator/prometheus` — Xuất metric JVM/HTTP cho Prometheus.
- Swagger UI (môi trường dev): `http://localhost:8084/swagger-ui/index.html` *(tắt ở production)*.

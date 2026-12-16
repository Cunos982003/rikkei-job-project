# Kế hoạch chuyển Assessment & Skills sang `assessment-service` (Phương án 2 — Cuốn chiếu)

> Mục tiêu: Chuyển toàn bộ nghiệp vụ **Đánh giá (DG-01, DG-04), Danh mục kỹ năng, Bằng chứng, Tính điểm (HS-01) và Badge (DG-03)** từ `profile-service` (`profile_db`) về đúng `assessment-service` (`assessment_db`), giữ nguyên hợp đồng API qua `api-gateway` để Frontend không gián đoạn.

---

## Giai đoạn 1: Dựng hạ tầng `assessment-service`
- [x] Cập nhật `backend/assessment-service/build.gradle` (Spring Security, Flyway + PostgreSQL, Lombok, MapStruct, JJWT, OpenAPI, H2 test)
- [x] Cấu hình `backend/assessment-service/src/main/resources/application.yaml` (datasource, Flyway, JWT, internal token, service URLs, test profile)
- [x] Thêm `JwtTokenProvider`, `JwtAuthenticationFilter`, `SecurityConfig` và common response/exception (`ApiResponse`, `PageData`, `GlobalExceptionHandler`)
- [x] Khai báo `assessment-service` vào `docker-compose.prod.yml` (384M RAM, healthcheck, env vars)
- [x] Chạy `assessment-service` Gradle test xác nhận Phase 1 xanh

## Giai đoạn 2: Schema `assessment_db` & Script di chuyển dữ liệu
- [x] Tạo Flyway migration `V1__init_assessment_schema.sql` trong `assessment-service` cho toàn bộ bảng (`V1`–`V6`):
  - `skills`, `skill_mappings`, `skill_evidences`, `skill_scores`, `score_weights`, `score_adjustments`, `candidate_composite_scores`
  - `badge_rules`, `profile_badges`
  - `evaluation_templates`, `evaluation_criteria`, `evaluations`, `evaluation_scores`
  - `change_logs`
- [x] Tạo script SQL/shell di chuyển dữ liệu hiện có từ `profile_db` → `assessment_db` để chạy trên VPS khi deploy (`scripts/migrate-profile-to-assessment-db.sh` — đã chạy & dọn sau cutover)

## Giai đoạn 3: Di chuyển Domain, Repository, Service & Controller sang `assessment-service`
- [x] Di chuyển entities, domain value objects (`Score`, `Level`, `SourceType`), repositories
- [x] Di chuyển & kết nối các service tính điểm/badge (`SkillRecomputeService`, `CompositeScoreService`, `BadgeEvaluationService`, `EvidenceDecayCalculator`, `AdminSkillService`, `AdminScoreWeightService`, `AdminChangeLogService`, `MentorEvaluationService`...)
- [x] Di chuyển controllers:
  - `SkillProfileController`, `CompetencyProfileController`
  - `EvaluationController`, `MentorEvaluationTaskController`
  - `AdminSkillController`, `AdminScoreWeightController`, `AdminEvaluationTemplateController`, `AdminSkillAdjustmentController`, `AdminProfileEvidenceController`, `AdminBadgeController`, `AdminChangeLogController`
  - `InternalEvidenceController` (nhận đồng bộ từ `profile-service` TT-01 và `evidence-service` Mức 2)
- [x] Di chuyển & chạy pass toàn bộ unit/controller tests sang `assessment-service`

## Giai đoạn 4: Cập nhật API Gateway & Các service gọi chéo
- [x] Cập nhật `backend/api-gateway/src/main/resources/application.yaml` trỏ các route `/api/v1/skills/**`, `/api/v1/profiles/*/skills`, `/api/v1/profiles/me/skills`, `/api/v1/evaluations/**`, `/api/v1/competency/**`, `/api/v1/admin/skills/**`, `/api/v1/admin/badges/**`, `/api/v1/admin/score-weights/**`, `/api/v1/admin/evaluation-templates/**`, `/api/v1/admin/evidences/**`, `/api/v1/admin/change-logs/**` sang `assessment-service`
- [x] Cập nhật `profile-service` (`InternshipSyncService`, `CandidateDirectoryController`, `StaffProfileController`, `InternalCvDraftController`, `PublicCV`) gọi sang `assessment-service` thay vì query DB trực tiếp
- [x] Cập nhật caller các service khác: `job-service` (`RestSkillCatalogClient`), `learning-service` (`ProfileServiceClient`), `ai_career_service`, `evidence-service` (`ProfileServiceClient`)
- [x] Chạy pass toàn bộ Gradle test của các service bị chạm

## Giai đoạn 5: Dọn code/bảng cũ trên `profile-service` & Verify tổng thể
- [x] Xóa các controller/service/entity đã chuyển khỏi `profile-service` (giữ nguyên các phần thuần hồ sơ: Profile, Education, Certificate, Portfolio, Internship, Contact, File, Visibility)
- [x] Tạo Flyway migration mới ở `profile-service` (`DROP TABLE IF EXISTS ...`) sau khi dữ liệu đã chuyển sang `assessment_db` ổn định
- [x] Chạy full CI verification (`gradle test` tất cả service liên quan + `tsc` + `oxlint` + `graphify update .`)

## Giai đoạn 6: Rà soát, kiểm tra lỗi & rủi ro tiềm ẩn
- [x] Rà soát chéo toàn bộ API Gateway routes, JWT / `X-Internal-Service-Token`, và các caller liên service (`profile-service`, `job-service`, `learning-service`, `ai_career_service`, `evidence-service`)
- [x] Kiểm tra dữ liệu đối soát `profile_db` ↔ `assessment_db` (không sót bảng/cột/constraint, Flyway checksums sạch)
- [x] Kiểm tra hành vi fallback/timeout/rollback khi một trong các service tạm gián đoạn
- [x] Tổng hợp danh sách rủi ro còn lại (nếu có) và xác nhận sẵn sàng deploy production

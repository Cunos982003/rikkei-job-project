# API Documentation — `learning-service`

| Thông tin | Chi tiết |
|---|---|
| **Service** | `learning-service` (Java 17 / Spring Boot `4.1.2` / Gradle) |
| **Cổng nội bộ** | `:8089` (`http://learning-service:8089` trong Docker network) |
| **Cơ sở dữ liệu** | `learning_db` |
| **Số Controller / Endpoint** | `7` controller · `16` endpoint |
| **Trách nhiệm chính** | Phân tích Skill Gap, gợi ý khóa học & lộ trình học bù LMS, đồng bộ tiến độ (skill_synced), theo dõi upskilling cho Staff & Mentor |

> **Chuẩn phản hồi & bảo mật:** Toàn bộ API tuân thủ envelope `ApiResponse<T>` ([docs/quy-chuan-api-response.md](../../docs/quy-chuan-api-response.md)). Các endpoint người dùng xác thực qua `Authorization: Bearer <JWT>` (đi qua `api-gateway :8080`); các endpoint `/internal/**` bắt buộc header `X-Internal-Service-Token` (fail-closed → `403`). Xem thêm kiến trúc tổng thể tại [docs/specs/service-specifications.md](../../docs/specs/service-specifications.md).

---

## Danh sách Endpoint theo Controller

### 1. LMS Course Suggestions & Enrollments (`CourseEnrollmentController`)
*Gợi ý khóa học LMS theo kỹ năng thiếu, ghi danh và theo dõi tiến độ (DT-02)*

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/learning/me/course-suggestions` / `/learning/me/course-suggestions` | JWT Bearer | — | Lấy danh sách khóa học gợi ý LMS theo từng kỹ năng thiếu |
| `POST` | `/api/v1/learning/me/enrollments` / `/learning/me/enrollments` | JWT Bearer | — | Ghi danh khóa học bổ sung trên LMS |
| `GET` | `/api/v1/learning/me/enrollments` / `/learning/me/enrollments` | JWT Bearer | — | Lấy danh sách các khóa học ứng viên đã ghi danh |
| `POST` | `/api/v1/learning/me/enrollments/refresh` / `/learning/me/enrollments/refresh` | JWT Bearer | — | Làm mới và đồng bộ tiến độ học tập từ LMS (DT-02 / AC3) |

### 2. Gap Analysis & Target Selection (`GapAnalysisController`)
*Quản lý mục tiêu ứng viên và phân tích khoảng thiếu hụt năng lực (DT-01)*

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `PUT` | `/api/v1/learning/me/target` / `/learning/me/target` | JWT Bearer | JSON body | Thiết lập hoặc cập nhật mục tiêu nghề nghiệp (Vị trí hoặc JD) |
| `GET` | `/api/v1/learning/me/target` / `/learning/me/target` | JWT Bearer | — | Lấy mục tiêu nghề nghiệp hiện tại của ứng viên |
| `GET` | `/api/v1/learning/me/gap-analysis` / `/learning/me/gap-analysis` | JWT Bearer | — | Phân tích khoảng thiếu hụt năng lực theo mục tiêu hoặc JD cụ thể |

### 3. Learning Path & Upskilling Progress (`LearningPathController`)
*Sinh lộ trình học bổ sung từ kết quả phân tích khoảng thiếu hụt và theo dõi tiến độ (DT-03)*

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/learning/me/learning-path` / `/learning/me/learning-path` | JWT Bearer | — | Sinh lộ trình học tập tối ưu theo mục tiêu (DT-03) |
| `GET` | `/api/v1/learning/me/learning-path` / `/learning/me/learning-path` | JWT Bearer | — | Lấy lộ trình học tập và tiến độ hiện tại của ứng viên (DT-03) |

### 4. Mentor Learning Path View (`MentorLearningPathController`)
*Mentor xem lộ trình học bổ sung của thực tập sinh mình phụ trách*

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/learning/mentor/candidates/{candidateId}/learning-path` / `/learning/mentor/candidates/{candidateId}/learning-path` | JWT: MENTOR (hoặc STAFF/ADMIN) | — | Xem lộ trình học tập bổ sung của thực tập sinh được phân công |

### 5. Staff Upskilling Tracking (`StaffUpskillingController`)
*Cán bộ theo dõi đào tạo bổ sung theo lớp, khoá (DT-04)*

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/staff/upskilling` / `/staff/upskilling` | JWT: STAFF, ADMIN | query: `courseName`, `classCode` | Lấy danh sách theo dõi đào tạo bổ sung theo lớp, khoá (DT-04) |
| `GET` | `/api/v1/staff/upskilling/summary` / `/staff/upskilling/summary` | JWT: STAFF, ADMIN | — | Lấy thống kê tổng hợp đào tạo bổ sung (DT-04) |
| `GET` | `/api/v1/staff/upskilling/export` / `/staff/upskilling/export` | JWT: STAFF, ADMIN | query: `courseName`, `classCode` | Xuất báo cáo danh sách đào tạo bổ sung ra file Excel (.xlsx) (DT-04) |

### 6. Target Positions (`TargetPositionController`)
*Quản lý danh mục vị trí mục tiêu và bộ kỹ năng chuẩn hóa (DT-01)*

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/learning/target-positions` / `/learning/target-positions` | JWT Bearer | — | Lấy danh sách các vị trí mục tiêu |
| `GET` | `/api/v1/learning/target-positions/{id}` / `/learning/target-positions/{id}` | JWT Bearer | — | Lấy chi tiết vị trí mục tiêu theo ID |

### 7. `InternalLearningErasureController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `DELETE` | `/api/v1/learning/internal/{userId}/erasure` | `X-Internal-Service-Token` (Internal) | — | Xóa dữ liệu học tập (`learning_paths`, `gap_results`, `enrollments`, `candidate_targets`, `candidate_profiles`) theo GDPR (nội bộ, idempotent) |

---

## Health & Observability

- `GET /actuator/health` — Kiểm tra tình trạng container (`healthcheck` Docker).
- `GET /actuator/prometheus` — Xuất metric JVM/HTTP cho Prometheus.
- Swagger UI (môi trường dev): `http://localhost:8089/swagger-ui/index.html` *(tắt ở production)*.

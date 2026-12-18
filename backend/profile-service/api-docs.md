# API Documentation — `profile-service`

| Thông tin | Chi tiết |
|---|---|
| **Service** | `profile-service` (Java 17 / Spring Boot `4.1.2` / Gradle) |
| **Cổng nội bộ** | `:8082` (`http://profile-service:8082` trong Docker network) |
| **Cơ sở dữ liệu** | `profile_db` |
| **Số Controller / Endpoint** | `15` controller · `89` endpoint |
| **Trách nhiệm chính** | Hồ sơ ứng viên, CV chuẩn (PDF), portfolio, chứng chỉ, upload an toàn, consent công khai, mở khóa liên hệ, đồng bộ nguồn ngoài |

> **Chuẩn phản hồi & bảo mật:** Toàn bộ API tuân thủ envelope `ApiResponse<T>` ([docs/quy-chuan-api-response.md](../../docs/quy-chuan-api-response.md)). Các endpoint người dùng xác thực qua `Authorization: Bearer <JWT>` (đi qua `api-gateway :8080`); các endpoint `/internal/**` bắt buộc header `X-Internal-Service-Token` (fail-closed → `403`). Xem thêm kiến trúc tổng thể tại [docs/specs/service-specifications.md](../../docs/specs/service-specifications.md).

---

## Danh sách Endpoint theo Controller

### 1. `AdminProfileEvidenceController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `PUT` | `/api/v1/admin/profiles/{userId}` | JWT: ADMIN | JSON body | Update Profile |

### 2. `CandidateDirectoryController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/candidate-directory/skills` | JWT Bearer | — | List Skills |
| `GET` | `/api/v1/candidates` | JWT Bearer | query: `keyword`, `page`, `size` | List Candidates |
| `GET` | `/api/v1/candidates/{userId}` | JWT Bearer | — | Get Candidate By Id |

### 3. `CertificateController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/profiles/me/certificates` | JWT Bearer | JSON body | Create Certificate |
| `GET` | `/api/v1/profiles/me/certificates` | JWT Bearer | — | Get Certificates |
| `GET` | `/api/v1/profiles/me/certificates/{certificateId}` | JWT Bearer | — | Get Certificate |
| `PUT` | `/api/v1/profiles/me/certificates/{certificateId}` | JWT Bearer | JSON body | Update Certificate |
| `DELETE` | `/api/v1/profiles/me/certificates/{certificateId}` | JWT Bearer | — | Delete Certificate |

### 4. `ContactController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/candidates/{userId}/contact-requests` | JWT Bearer | JSON body | Has Any Role |
| `GET` | `/api/v1/candidates/{userId}/contact` | JWT Bearer | — | Has Any Role |
| `GET` | `/api/v1/me/contact-access-logs` | JWT Bearer | — | Get My Access Logs |
| `GET` | `/api/v1/staff/contact-requests` | JWT: STAFF, ADMIN | — | Get Contact Requests |
| `POST` | `/api/v1/staff/contact-requests/{id}/approve` | JWT: STAFF, ADMIN | — | Approve Request |
| `POST` | `/api/v1/staff/contact-requests/{id}/reject` | JWT: STAFF, ADMIN | JSON body | Reject Request |
| `GET` | `/api/v1/staff/contact-access-logs` | JWT: STAFF, ADMIN | query: `companyId`, `userId`, `from`, `to` | Get Staff Access Logs |

### 5. `EducationController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/profiles/me/educations` | JWT Bearer | JSON body | Create Education |
| `GET` | `/api/v1/profiles/me/educations` | JWT Bearer | — | Get Educations |
| `GET` | `/api/v1/profiles/me/educations/{educationId}` | JWT Bearer | — | Get Education |
| `PUT` | `/api/v1/profiles/me/educations/{educationId}` | JWT Bearer | JSON body | Update Education |
| `DELETE` | `/api/v1/profiles/me/educations/{educationId}` | JWT Bearer | — | Delete Education |

### 6. `FileController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/files` | JWT Bearer | multipart/form-data; query: `file`, `category` | Upload |
| `GET` | `/api/v1/files/sign` | JWT Bearer | query: `path` | Sign File Url |
| `GET` | `/api/v1/files/{storedName}` | JWT Bearer | query: `exp`, `sig` | Download |
| `GET` | `/api/v1/files/minio/{storedName:.+}` | JWT Bearer | query: `exp`, `sig` | Download From Minio |

### 7. `InternalAssessmentBridgeController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/profiles/internal/visibility/{userId}` | `X-Internal-Service-Token` (Internal) | — | Check Visibility |
| `GET` | `/api/v1/profiles/internal/candidates/{userId}` | `X-Internal-Service-Token` (Internal) | — | Get Candidate Summary |
| `POST` | `/api/v1/profiles/internal/candidates/batch` | `X-Internal-Service-Token` (Internal) | JSON body | Get Candidate Summaries |
| `GET` | `/api/v1/profiles/internal/candidates/search` | `X-Internal-Service-Token` (Internal) | query: `keyword` | Search Candidates |
| `GET` | `/api/v1/profiles/internal/internships/user/{userId}/summary` | `X-Internal-Service-Token` (Internal) | — | Get Internship Summary |
| `GET` | `/api/v1/profiles/internal/internships/mentor` | `X-Internal-Service-Token` (Internal) | query: `email` | Get Mentor Internships |
| `GET` | `/api/v1/profiles/internal/internships/user/{userId}/tasks` | `X-Internal-Service-Token` (Internal) | query: `mentorEmail`, `batchId` | Get Candidate Internship Tasks |
| `POST` | `/api/v1/profiles/internal/internships/enroll` | `X-Internal-Service-Token` (Internal) | JSON body | Enroll Private Job Internships |
| `POST` | `/api/v1/profiles/internal/internships/unenroll` | `X-Internal-Service-Token` (Internal) | JSON body | Unenroll Private Job Internship |
| `GET` | `/api/v1/profiles/internal/internships/user/{userId}` | `X-Internal-Service-Token` (Internal) | — | Get Candidate Internships |
| `GET` | `/api/v1/profiles/internal/mentor/assigned-candidates` | `X-Internal-Service-Token` (Internal) | query: `mentorId`, `mentorEmail` | Get Mentor Assigned Candidates |

### 8. `InternalCandidateCoursesController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/profiles/internal/candidate-courses` | `X-Internal-Service-Token` (Internal) | query: `userIds` | Get Candidate Courses |
| `POST` | `/api/v1/profiles/internal/candidate-courses` | `X-Internal-Service-Token` (Internal) | JSON body | Post Candidate Courses |

### 9. `InternalCvDraftController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/profiles/internal/cvs/{cvId}/snapshot` | `X-Internal-Service-Token` (Internal) | query: `userId`, `projectId` | Get Cv Draft Snapshot |
| `POST` | `/api/v1/profiles/internal/cvs/{cvId}/apply-draft` | `X-Internal-Service-Token` (Internal) | JSON body | Apply Draft To Cv |

### 10. Internships (TT-01) (`InternshipController`)
*API đồng bộ và tra cứu lịch sử thực tập IOC của ứng viên*

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/profiles/me/internships` | JWT Bearer | — | Đồng bộ và lấy danh sách thực tập IOC của tôi |
| `GET` | `/api/v1/profiles/{userId}/internships` | JWT Bearer | — | Lấy danh sách thực tập IOC theo userId ứng viên |
| `GET` | `/api/v1/profiles/{userId}/internships/{id}` | JWT Bearer | — | Lấy chi tiết 1 đợt thực tập IOC theo internshipId |
| `GET` | `/api/v1/profiles/public/{publicToken}/internships` | JWT Bearer | — | Khai |

### 11. `ProfileController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/profiles/me` | JWT Bearer | — | Get My Profile |
| `PUT` | `/api/v1/profiles/me` | JWT Bearer | JSON body | Update My Profile |
| `POST` | `/api/v1/profiles/me/publish` | JWT Bearer | JSON body | Publish |
| `POST` | `/api/v1/profiles/me/withdraw` | JWT Bearer | — | Withdraw |
| `DELETE` | `/api/v1/profiles/me/erasure` | JWT Bearer | — | Erase My Profile |
| `GET` | `/api/v1/profiles/me/review-history` | JWT Bearer | — | Review History |
| `GET` | `/api/v1/profiles/me/portfolio` | JWT Bearer | — | Get My Portfolio |
| `GET` | `/api/v1/profiles/{userId}/portfolio` | JWT Bearer | — | Get Public Portfolio |
| `POST` | `/api/v1/profiles/me/portfolio` | JWT Bearer | JSON body | Create Project |
| `PUT` | `/api/v1/profiles/me/portfolio/{projectId}` | JWT Bearer | JSON body | Update Project |
| `DELETE` | `/api/v1/profiles/me/portfolio/{projectId}` | JWT Bearer | — | Delete Project |
| `PUT` | `/api/v1/profiles/me/portfolio/order` | JWT Bearer | JSON body | Reorder Projects |
| `POST` | `/api/v1/profiles/me/portfolio/{projectId}/media` | JWT Bearer | multipart/form-data | Upload Media |
| `DELETE` | `/api/v1/profiles/me/portfolio/{projectId}/media/{mediaId}` | JWT Bearer | — | Delete Media |
| `PUT` | `/api/v1/profiles/me/portfolio/{projectId}/media/order` | JWT Bearer | JSON body | Reorder Media |
| `GET` | `/api/v1/profiles/me/cvs` | JWT Bearer | — | Get My CVs |
| `GET` | `/api/v1/profiles/me/cvs/{cvId}` | JWT Bearer | — | Get My CV |
| `POST` | `/api/v1/profiles/me/cvs` | JWT Bearer | JSON body | Create CV |
| `PUT` | `/api/v1/profiles/me/cvs/{cvId}` | JWT Bearer | JSON body | Update CV |
| `DELETE` | `/api/v1/profiles/me/cvs/{cvId}` | JWT Bearer | — | Delete CV |
| `GET` | `/api/v1/profiles/me/cvs/{cvId}/sections` | JWT Bearer | — | Get CVSections |
| `PUT` | `/api/v1/profiles/me/cvs/{cvId}/sections` | JWT Bearer | JSON body | Upsert Section |
| `DELETE` | `/api/v1/profiles/me/cvs/{cvId}/sections/{sectionType}` | JWT Bearer | — | Delete Section |
| `PUT` | `/api/v1/profiles/me/cvs/{cvId}/sections/order` | JWT Bearer | JSON body | Reorder Sections |
| `GET` | `/api/v1/profiles/me/cvs/{cvId}/preview` | JWT Bearer | — | Get CVPreview |
| `POST` | `/api/v1/profiles/me/cvs/{cvId}/generate-pdf` | JWT Bearer | query: `HttpServletRequest` | Generate PDF |
| `GET` | `/api/v1/profiles/public/{publicToken}` | JWT Bearer | — | Get Public CV |
| `GET` | `/api/v1/profiles/public/{publicToken}/preview` | JWT Bearer | — | Get Public CVPreview |
| `GET` | `/api/v1/profiles/public/{publicToken}/pdf` | JWT Bearer | query: `inline`, `HttpServletRequest` | Download Public Pdf |
| `GET` | `/api/v1/profiles/me/cvs/{cvId}/pdf` | JWT Bearer | query: `inline`, `HttpServletRequest` | Download Private Pdf |

### 12. `StaffProfileController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/staff/profile-reviews` | JWT: STAFF, ADMIN | query: `status`, `q`, `classCode`, `page`, `size` | List Profile Reviews |
| `GET` | `/api/v1/staff/profiles/{userId}/preview` | JWT: STAFF, ADMIN | — | Preview Profile |
| `PUT` | `/api/v1/staff/profiles/{userId}/self-declared` | JWT: STAFF, ADMIN | JSON body | Edit Self Declared |
| `POST` | `/api/v1/staff/profiles/{userId}/approve` | JWT: STAFF, ADMIN | — | Approve |
| `POST` | `/api/v1/staff/profiles/{userId}/reject` | JWT: STAFF, ADMIN | JSON body | Reject |

### 13. `StaffSyncController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `POST` | `/api/v1/staff/sync/{userId}` / `/staff/sync/{userId}` | JWT: STAFF, ADMIN | — | Sync Candidate |
| `POST` | `/api/v1/staff/sync/trigger-nightly` / `/staff/sync/trigger-nightly` | JWT: STAFF, ADMIN | — | Trigger Nightly Sync |
| `GET` | `/api/v1/staff/sync-runs` / `/staff/sync-runs` | JWT: STAFF, ADMIN | query: `status`, `userId`, `page`, `size` | Get Sync Runs |
| `GET` | `/api/v1/staff/external-records` / `/staff/external-records` | JWT: STAFF, ADMIN | query: `userId`, `source` | Get External Records |
| `PUT` | `/api/v1/staff/external-records/{id}/override` / `/staff/external-records/{id}/override` | JWT: STAFF, ADMIN | JSON body | Override Field |

### 14. `InternalCandidateSearchController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/profiles/internal/public-candidates` | `X-Internal-Service-Token` (Internal) | query: `skillCodes`, `page`, `size` | Search |
| `POST` | `/api/v1/profiles/internal/batch-public-candidates` | `X-Internal-Service-Token` (Internal) | JSON body | Batch By User Ids |
| `POST` | `/api/v1/profiles/internal/batch-candidate-names` | `X-Internal-Service-Token` (Internal) | JSON body | Batch Candidate Names |

### 15. `InternalSkillScoreController`

| Method | Path | Quyền / Xác thực | Đầu vào | Mô tả |
|:---:|---|---|---|---|
| `GET` | `/api/v1/profiles/internal/public-user-ids` | `X-Internal-Service-Token` (Internal) | — | Get Public User Ids |
| `POST` | `/api/v1/profiles/internal/batch-summary` | `X-Internal-Service-Token` (Internal) | JSON body | Get Batch Candidate Summaries |

---

## Health & Observability

- `GET /actuator/health` — Kiểm tra tình trạng container (`healthcheck` Docker).
- `GET /actuator/prometheus` — Xuất metric JVM/HTTP cho Prometheus.
- Swagger UI (môi trường dev): `http://localhost:8082/swagger-ui/index.html` *(tắt ở production)*.

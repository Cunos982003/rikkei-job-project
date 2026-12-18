# Báo cáo Rà soát Độ phủ Thông báo Toàn hệ thống (Rikkei Jobs)

> **Ngày rà soát:** 18/12/2026  
> **Phạm vi:** Toàn bộ 10 microservices (`auth-service`, `profile-service`, `evidence-service`, `assessment-service`, `job-service`, `recruitment-service`, `learning-service`, `ai_career_service`, `notification-service`, `audit-service`) và lớp thông báo Frontend (`NotificationBell`, `NotificationDropdown`, `NotificationsPage`, `notificationVisuals`, `useAutoReadNotificationsByRoute`).  
> **Cơ sở kiểm chứng:** Đọc trực tiếp mã nguồn Controller, Service, Client, Entity, Scheduler, Email Template (`V5__add_email_templates.sql`) và `AppRoutes.tsx`.

---

## 1. Tổng quan điều hành (Executive Summary)

Hệ thống hiện có nền tảng gửi thông báo In-App + SSE realtime (`notification-service`) và quản trị mẫu Email (`email_templates`), nhưng **độ phủ giữa các microservices rất không đồng đều**, nhiều `NotificationType` đã thiết kế sẵn nhưng chưa bao giờ được gọi trong thực tế, đồng thời tồn tại **8 lỗi nghiêm trọng** (gửi bị `403` âm thầm, bấm vào bị `404`/`403`, lỗi SMTP chặn luôn In-App, lạm dụng `SYSTEM_ANNOUNCEMENT` làm bẩn Audit Log).

### Bảng tổng hợp độ phủ theo Service

| Service | Thông báo In-App | Email | Trạng thái tổng thể | Điểm nổi bật / Thiếu hụt chính |
|---|---|---|---|---|
| `recruitment-service` | **Tốt** (nhiều luồng nhất) | **Có** (6 sự kiện + xác nhận 24h) | Trung bình–Khá (nhưng có bug) | Có 3 bug lớn (404 offer expired, SMTP 24h chặn in-app, gửi ngược email) và thiếu hoàn toàn thông báo cho **Ghép đợt thực tập IOC** & **Xóa vòng phỏng vấn**. |
| `evidence-service` | **Khá** (15 điểm gọi) | **Không (0)** | Trung bình | Lạm dụng `SYSTEM_ANNOUNCEMENT`; **không báo cho Học viên vi phạm, Học viên thay thế, hay đối tượng bị khóa/đóng tin**. |
| `job-service` | **Khá** (15 điểm gọi) | **Không (0)** | Trung bình (có bug 403) | **Thiếu hoàn toàn thông báo Duyệt/Từ chối JD cho HR**, Khóa/Mở công ty, JD hết hạn; **luồng Mentor → HR bị lỗi 403 âm thầm**; lạm dụng `SYSTEM_ANNOUNCEMENT`. |
| `assessment-service` | **Rất thấp** (chỉ 1 luồng) | **Không (0)** | Thấp | Chỉ có `MENTOR_EVALUATION_SUBMITTED`; thiếu toàn bộ thông báo **Huy hiệu (Manual/Auto)**, **Ghi đè điểm kỹ năng**, **Trọng số**, **Mẫu đánh giá**. |
| `auth-service` | **Không (0)** | **Một phần** (4 luồng) | Thấp | Có email quên MK & cấp MK tạm, nhưng **Khóa/Mở khóa/Xóa tài khoản, Đổi vai trò, Tự khóa 5 lần sai MK** không gửi cả Email lẫn In-App. |
| `profile-service` | **Không (0)** | **Không (0)** | **Trống 0%** | Có sẵn `ProfileNotificationClient` nhưng là **dead code** (không được inject ở đâu); bỏ trống cả 5 enum đã khai báo sẵn (`PROFILE_*`, `CONTACT_REQUEST_*`, `LMS_SYNC`). |
| `learning-service` | **Không (0)** | **Không (0)** | **Trống 0%** | Cron 02:00 sáng đồng bộ hoàn thành khóa học LMS & cập nhật điểm kỹ năng nhưng **không bắn `LMS_SYNC`**. |
| `ai_career_service` | **Không (0)** | **Không (0)** | **Trống 0%** | Không có thông báo khi tắt AI (`enabled=false`), cảnh báo prompt-injection `BLOCKED`, hoặc hoàn tất luyện phỏng vấn AI. |
| `notification-service` | Hạ tầng lõi (SSE + Broadcast) | Render 4 mẫu email | Khá | `16` enum trong `NotificationType` thì **7 enum chưa từng được gọi**; `createNotification` ghi Audit Log `SYSTEM_ANNOUNCEMENT` nhầm cho mọi thông báo từ `job-service` & `evidence-service`. |
| `audit-service` | Chỉ đọc/ghi nhật ký | Không | Đạt (không cần) | Là service tiêu thụ log nền. |

---

## 2. Nhóm 1 — Các lỗi nghiêm trọng (Bugs) trong luồng thông báo hiện tại

Đây là các chức năng **đã có code gửi thông báo** nhưng đang hoạt động sai, thất bại âm thầm hoặc gây lỗi trải nghiệm:

### `[NOTIF-BUG-01]` Critical — Thông báo từ Mentor gửi cho HR bị lỗi HTTP 403 âm thầm (`job-service`)
- **Vị trí:** `backend/job-service/src/main/java/com/example/jobservice/auth/client/RestAuthClient.java:95-99, 214-226` và `InternalProposalService.java:1226-1266`.
- **Nguyên nhân:** `RestAuthClient.listHrAccounts()` chuyển tiếp Bearer JWT của người gọi (`withAuth(spec)`) mà **không gửi `X-Internal-Service-Token`** sang `auth-service` (`GET /api/v1/auth/internal/hr-accounts`, vốn chỉ cho phép `STAFF`, `ADMIN`, `INTERNAL_SERVICE`).
- **Tác động:** Khi **Mentor tạo đề xuất thực tập nội bộ** hoặc **Mentor gửi tin nhắn trao đổi cho HR**, `auth-service` trả về `403`, bị `catch` nuốt lỗi tại `InternalProposalService` → **HR hoàn toàn không nhận được thông báo**.
- **Cách sửa:** Bổ sung header `X-Internal-Service-Token` trong `RestAuthClient.listHrAccounts()` (tương tự `RestAuthHrClient` bên `recruitment-service`) và lọc bỏ HR có trạng thái `LOCKED`.

### `[NOTIF-BUG-02]` High — Thông báo Offer hết hạn trỏ tới link 404 + trùng 2 thông báo + thiếu HR (`recruitment-service`)
- **Vị trí:** `backend/recruitment-service/src/main/java/com/example/recruitment_service/service/OfferService.java:392-424, 492-510`.
- **Nguyên nhân:**
  1. Phát `actionUrl = "/candidate/applications/" + recruitment.getId()` trong khi `AppRoutes.tsx:253-261` **không có route `/candidate/applications/:id`** → ứng viên bấm vào bị **404 NotFoundPage** (dù auto-read đã có Rule 4 bù lại khi vào `/candidate/recruitments`).
  2. Gửi đồng thời cả `OFFER_STATUS_CHANGED` và `RecruitmentStatusChangedEvent` (`APPLICATION_STATUS_CHANGED`) → ứng viên nhận **2 thông báo trùng lặp**.
  3. **HR hoàn toàn không nhận thông báo** khi Offer hết hạn.
- **Cách sửa:** Đổi `actionUrl` sang `"/candidate/offers"` (hoặc `"/candidate/recruitments"`), gộp tránh gửi trùng, và bổ sung thông báo In-App + Email cho HR của doanh nghiệp.

### `[NOTIF-BUG-03]` High — Lỗi gửi Email 24h chặn luôn cả In-App Reminder 24h (`recruitment-service`)
- **Vị trí:** `backend/recruitment-service/src/main/java/com/example/recruitment_service/service/InterviewScheduleService.java:764-785`.
- **Nguyên nhân:** Tại dòng `773-775`, nếu `dispatch24hConfirmationEmailIfEligible(...)` trả `false` (do lỗi SMTP hoặc tắt mail), vòng lặp chạy `continue;` và **bỏ qua luôn `publishReminder()`**, khiến **cả Ứng viên lẫn HR đều mất thông báo In-App nhắc lịch 24h**. Ngoài ra khi SMTP chạy thành công, Ứng viên nhận tới **2 email riêng biệt** tại mốc 24h (email xác nhận tham dự + email nhắc lịch).
- **Cách sửa:** Tách biệt luồng gửi In-App reminder khỏi kết quả gửi SMTP confirmation; gộp hoặc phân biệt rõ mốc `24h` vs `1h` trong email.

### `[NOTIF-BUG-04]` High — Link thông báo xử lý báo cáo vi phạm bị lỗi phân quyền 403 / `null` (`evidence-service`)
- **Vị trí:** `backend/evidence-service/src/main/java/com/example/evidenceservice/service/EvidenceReportService.java:392-403`.
- **Nguyên nhân:** `POST /violations` cho phép mọi role gửi tố cáo, nhưng khi xử lý xong lại hardcode `actionUrl = "/candidate/jobs/" + targetId` (đang bị bọc `<RoleGuard allowedRoles={["CANDIDATE"]}>` ở `AppRoutes.tsx:199,213`) → người tố cáo là `HR`/`MENTOR`/`STAFF`/`ADMIN` bấm vào bị đẩy sang `/unauthorized`. Với `COMPANY` hoặc `USER`, `actionUrl = null`.
- **Cách sửa:** Tính `actionUrl` theo vai trò của người tố cáo (`CANDIDATE` → `/candidate/jobs/{id}`, `HR` → `/hr/jobs/{id}`, `STAFF`/`ADMIN` → `/staff/jobs/{id}`) hoặc dẫn về trang lịch sử phù hợp.

### `[NOTIF-BUG-05]` High — Lạm dụng `NotificationType.SYSTEM_ANNOUNCEMENT` tại 30 điểm gọi (`job-service`, `evidence-service`)
- **Vị trí:** `backend/job-service/.../RestNotificationClient.java:42, 59, 80` (15 vị trí gọi); `backend/evidence-service/.../NotificationClient.java:45` (15 vị trí gọi); `backend/notification-service/.../NotificationService.java:159-165`.
- **Tác động:**
  1. Toàn bộ thông báo JD chờ duyệt, lời mời ứng tuyển, đề xuất thực tập nội bộ, báo sai bằng chứng, khiếu nại học viên đều mang loại `SYSTEM_ANNOUNCEMENT` → Frontend chỉ hiển thị icon chuông chung thay vì icon chuyên biệt (`Briefcase`, `AlertTriangle`, v.v.).
  2. `NotificationService.createNotification` tự động ghi Audit Log `SYSTEM_ANNOUNCEMENT_SENT` cho mọi thông báo có `type == SYSTEM_ANNOUNCEMENT`, làm **ô nhiễm nhật ký kiểm toán quản trị**.
  3. Thiếu `recipientRole`, `idempotencyKey` và cơ chế retry.
- **Cách sửa:** Dùng đúng enum đã có (`JOB_SUBMITTED`, `JOB_REVIEWED`) và bổ sung các enum nghiệp vụ mới (`JOB_INVITATION`, `INTERNAL_PROPOSAL`, `INTERN_COMPLAINT`, `EVIDENCE_REPORT`, `VIOLATION_REPORT`, `BADGE_UPDATED`, `INTERNSHIP_PLACEMENT`, `ACCOUNT_SECURITY`), chỉ giữ `SYSTEM_ANNOUNCEMENT` cho thông báo phát sóng của Admin.

### `[NOTIF-BUG-06]` Medium — Gửi ngược Email / Tự thông báo cho chính người thao tác (`recruitment-service`)
- **Vị trí:** `RecruitmentEmailNotifier.java:261-289`, `OfferService.java:280-285, 334-339`.
- **Chi tiết:**
  - Khi Ứng viên **rút đơn (`WITHDRAWN`)**, In-App gửi đúng cho HR, nhưng Email lại gửi cho chính Ứng viên (người vừa bấm nút rút) và **không gửi Email cho HR**.
  - Khi Ứng viên **Chấp nhận / Từ chối Offer**, `OfferService` bắn `RecruitmentStatusChangedEvent` kèm `candidateUserId` làm gửi ngược thêm 1 thông báo In-App + 1 Email về chính Ứng viên, trong khi **HR không nhận được Email**.

### `[NOTIF-BUG-07]` Medium — Lệch biến Email Template & 6 luồng Email hardcode ngoài hệ thống quản trị
- **4 template đã seed (`V5__add_email_templates.sql`) đang truyền sai dữ liệu tại consumer:**
  - `INTERVIEW_INVITATION` (`RecruitmentEmailNotifier.java:373-388`): truyền `candidateEmail` vào `candidateName`, truyền `roundName` vào `jobTitle`, hardcode `companyName = "Rikkei Jobs"`, và gửi chung nội dung `"Kính gửi {{candidateName}}"` cho cả HR.
  - `SCHEDULE_REMINDER` (`:454-468`): truyền `candidateEmail` vào `candidateName`, `roundName` vào `jobTitle`, không phân biệt mốc `24h` vs `1h`, gửi chung lời chào ứng viên cho cả HR.
  - `OFFER_SENT` (`:629-645`): truyền `candidateEmail` vào `candidateName`, bỏ sót `workLocation`.
  - `PASSWORD_RESET` (`SmtpEmailService.java:88-103`): truyền `toEmail` vào `userName` và `"0.5"` vào `expiryHours` (hiển thị `"0.5 giờ"` thay vì `"30 phút"`).
- **6 luồng email viết cứng (bỏ qua `email_templates` Admin quản lý):** Tạo tài khoản HR (`HrAccountAdminService`), Tạo/Reset MK tài khoản nội bộ (`UserAccountAdminService`), Đơn ứng tuyển mới (`notifyHr`, tiếng Anh + UUID thô), Đổi trạng thái đơn (`notifyCandidate`, tiếng Anh + enum thô), Kết quả vòng phỏng vấn (`notifyInterviewResult`), Email xác nhận tham dự 24h (`InterviewConfirmationEmailService`).
- **Lỗi phụ:** `EmailTemplateService.updateTemplate` & `TemplateValidationService.renderPreview` chỉ kiểm tra biến `{{...}}` ở `body`, chưa kiểm tra `subject`; `AdminEmailTemplateController` chỉ map `/api/v1/admin/email-templates` (chưa map alias `/admin/email-templates` như Gateway khai báo).

### `[NOTIF-BUG-08]` Medium — Lệch đồng bộ Frontend (`notification.api.ts`, `NotificationBell`, `NotificationContextMatcher`)
- `frontend/src/api/endpoints/notification.api.ts:4-18`: thiếu 4 enum đã có ở Backend (`PROFILE_SUBMITTED`, `JOB_SUBMITTED`, `CONTACT_REQUEST_SUBMITTED`, `CONTACT_REQUEST_RESOLVED`) và đang khai báo thừa `CONTACT_UNLOCKED` (không tồn tại ở Backend).
- `frontend/src/components/notification/NotificationBell.tsx:24-31`: khi nhận sự kiện SSE `notification`, chỉ mới invalidate 6 nhóm query (`notifications`, `companyInterviews`, `me/interviews`, `hrApplications`, `candidateRecruitments`, `candidateOffers`) — **chưa invalidate** các màn hình `mentorEvaluations`, `invitations`, `internalProposals`, `internComplaints`, `evidenceReports`, `staffJobs`.
- `NotificationContextMatcher.java`: chưa có alias cho `/profile/skills`, `/profile/internships` (khi thông báo trỏ `/candidate/profile`), chưa phủ các tab anh em `/hr/interview-invitations`, `/hr/interview-history`, và `ENTITY_QUERY_KEYS` còn thiếu `reportid`, `scheduleid`, `roundid`, `invitationid`.

---

## 3. Nhóm 2 — Danh mục đầy đủ các chức năng CHƯA CÓ thông báo (hoặc thiếu người nhận)

### Mức P0 — Rất cao (Ảnh hưởng trực tiếp quy trình nghiệp vụ cốt lõi & trải nghiệm người dùng)

| Mã | Service | Chức năng / Endpoint | File & Dòng | Người thực hiện → Người cần nhận | Hiện trạng | Đề xuất thông báo |
|---|---|---|---|---|---|---|
| **GAP-01** | `job-service` | **Duyệt tin tuyển dụng (PUBLIC & PRIVATE JD)** `POST /api/v1/staff/jobs/{id}/approve` | `JobService.java:1057-1118` | `STAFF/ADMIN` → **HR tạo/quản lý JD** | **THIẾU cho HR** (Private chỉ báo Mentor & Ứng viên; Public không báo ai) | In-App (`JOB_REVIEWED`, `actionUrl=/hr/jobs/{id}`) + Email cho HR doanh nghiệp. |
| **GAP-02** | `job-service` | **Từ chối tin tuyển dụng** `POST /api/v1/staff/jobs/{id}/reject` | `JobService.java:1125-1173` | `STAFF/ADMIN` → **HR** (+ **Mentor** nếu Private JD) | **THIẾU HOÀN TOÀN** (dù có `reason` bắt buộc) | In-App (`JOB_REVIEWED`, kèm lý do từ chối, `actionUrl=/hr/jobs/{id}`) + Email cho HR. |
| **GAP-03** | `profile-service` | **Ứng viên gửi duyệt hồ sơ (`publish`)** `POST /api/v1/profiles/me/publish` | `VisibilityService.java:77-81` | `CANDIDATE` → **STAFF / ADMIN** | **THIẾU HOÀN TOÀN** (enum `PROFILE_SUBMITTED` đã có sẵn!) | In-App (`PROFILE_SUBMITTED`, `actionUrl=/staff/candidates/{userId}`) cho reviewers. |
| **GAP-04** | `profile-service` | **Staff duyệt / từ chối hồ sơ ứng viên** `POST /api/v1/staff/profiles/{userId}/approve\|reject` | `VisibilityService.java:84-99` | `STAFF/ADMIN` → **CANDIDATE** | **THIẾU HOÀN TOÀN** (enum `PROFILE_REVIEWED` đã có sẵn!) | In-App (`PROFILE_REVIEWED`, kèm lý do nếu từ chối, `actionUrl=/candidate/profile`) + Email. |
| **GAP-05** | `profile-service` | **Yêu cầu / Duyệt / Từ chối mở khóa liên hệ** `POST .../contact-requests`, `.../approve\|reject` | `ContactAccessService.java:109-158` | `HR` ↔ `STAFF` (+ `CANDIDATE`) | **THIẾU HOÀN TOÀN** (2 enum `CONTACT_REQUEST_SUBMITTED` & `CONTACT_REQUEST_RESOLVED` đã có sẵn; entity `ContactRequest` còn thiếu cột `hrId` & `rejectReason`) | Bổ sung `hr_id` & `reject_reason` vào `ContactRequest`; gửi `CONTACT_REQUEST_SUBMITTED` cho `STAFF` (`/staff/contact-requests`) và `CONTACT_REQUEST_RESOLVED` cho `HR` (`/hr/candidates/{userId}`). |
| **GAP-06** | `recruitment-service` | **Xóa / Hủy vòng phỏng vấn** `DELETE /api/v1/recruitments/{id}/rounds/{roundId}` | `RecruitmentService.java:547-588` | `HR` → **CANDIDATE** + **Interviewer/Mentor** | **THIẾU HOÀN TOÀN** (xóa cứng lịch `SCHEDULED` không báo ai!) | In-App (`INTERVIEW_SCHEDULED` / `INTERVIEW_CANCELLED`) + Email hủy lịch cho Ứng viên & Interviewer. |
| **GAP-07** | `recruitment-service` | **Ghép / Hủy / Hoàn thành đợt thực tập IOC** `POST /api/v1/staff/internship-placements[/{id}/cancel\|complete]` | `InternshipPlacementService.java:176-263` | `STAFF/ADMIN` → **CANDIDATE** + **HR** (+ **MENTOR**) | **THIẾU HOÀN TOÀN** (`InternshipPlacementService` chưa có `NotificationClient`) | In-App cho Ứng viên (`/profile/internships`), HR (`/hr/interns`), Mentor khi ghép/hủy/hoàn thành. |
| **GAP-08** | `evidence-service` | **Thực thi kỷ luật khiếu nại thực tập sinh** `POST .../resolution-decision`, `.../retry-execution` | `InternComplaintService.java:531-560` | `STAFF/ADMIN` → **Học viên vi phạm** & **Học viên thay thế** | **THIẾU 2 đối tượng quan trọng nhất** (chỉ báo HR & Mentor; học viên bị gỡ/cấm IOC và học viên thay thế không hề biết!) | In-App + Email cho Học viên vi phạm (nêu rõ mức chế tài) và In-App cho Học viên thay thế (`/profile/internships`). |
| **GAP-09** | `auth-service` & `job-service` | **Khóa / Mở khóa / Xóa tài khoản (User, HR, Công ty)** `PATCH .../lock\|unlock`, `POST .../companies/{id}/lock\|unlock` | `UserAccountAdminService.java:234-286`; `HrAccountAdminService.java:180-251`; `CompanyService.java:275-400` | `ADMIN/STAFF` → **Tài khoản bị khóa/mở khóa/xóa** | **THIẾU HOÀN TOÀN** (người bị khóa không vào app xem được, lại không có Email!) | Bắt buộc gửi **Email** (kèm lý do khóa / thông báo mở khóa) + In-App khi mở khóa. |
| **GAP-10** | `auth-service` | **Admin đổi vai trò người dùng** `PATCH /api/v1/admin/users/{id}/role` | `UserAccountAdminService.java:323-353` | `ADMIN` → **Người dùng bị đổi role** | **THIẾU HOÀN TOÀN** (bị đá phiên JWT đột ngột không có lời giải thích) | In-App + Email thông báo vai trò mới & lý do thay đổi. |
| **GAP-11** | `learning-service` | **Đồng bộ hoàn thành khóa học LMS (Thủ công & Cron 02:00 sáng)** `POST .../enrollments/refresh`, `DailyEnrollmentSyncJob` | `CourseSuggestionServiceImpl.java`; `DailyEnrollmentSyncJob.java` | `SYSTEM` → **CANDIDATE** | **THIẾU HOÀN TOÀN** (enum `LMS_SYNC` đã có sẵn!) | Gửi In-App `LMS_SYNC` (`actionUrl=/candidate/learning`) khi có khóa học chuyển sang `COMPLETED` & cộng điểm kỹ năng. |

---

### Mức P1 — Quan trọng (Hoàn thiện vòng đời nghiệp vụ & bảo mật tài khoản)

| Mã | Service | Chức năng / Endpoint | File & Dòng | Người thực hiện → Người cần nhận | Hiện trạng / Khoảng trống |
|---|---|---|---|---|---|
| **GAP-12** | `job-service` | **JD tự động hết hạn (`JobExpiryScheduler`) & Đóng JD do vi phạm (`closeJobInternal`)** | `JobService.java:693-720, 1281-1303` | `SYSTEM` / `ADMIN` → **HR** | Đóng tin âm thầm (kể cả tham số `reason` của `closeJobInternal` bị bỏ quên), HR không nhận thông báo. |
| **GAP-13** | `job-service` | **Ứng viên từ chối lời mời ứng tuyển** `POST /api/v1/jobs/me/invitations/{id}/decline` | `InvitationService.java:114-128` | `CANDIDATE` → **HR** | HR gửi mời có thông báo cho Ứng viên, nhưng Ứng viên từ chối thì HR không biết. |
| **GAP-14** | `job-service` | **Mentor nhắn tin trong JD do Staff đề xuất & HR tạo Private JD chờ duyệt** | `InternalProposalService.java:733-735`; `JobService.java:265-277` | `MENTOR` → **STAFF**; `HR` → **MENTOR** | Khi Mentor nhắn tin vào luồng Private JD do Staff tạo, Staff không nhận thông báo; khi HR tạo Private JD gửi Staff duyệt, Mentor được gắn tên chưa được báo. |
| **GAP-15** | `job-service` | **Gỡ bỏ hạn chế/kỷ luật thực tập IOC** `POST /api/v1/staff/intern-restrictions/{id}/lift` | `ComplaintExecutionService.java:564-575` | `STAFF/ADMIN` → **CANDIDATE** | Học viên được gỡ lệnh đình chỉ/thu hồi quyền thực tập nội bộ nhưng không nhận thông báo. |
| **GAP-16** | `recruitment-service` | **Hết hạn chọn khung giờ phỏng vấn đợt 1 & 2** (`InterviewExpirationScheduler`) | `InterviewScheduleService.java:1436-1460` | `SYSTEM` → **HR** | Chỉ báo Ứng viên, **HR không biết đợt chọn lịch đã hết hạn** để gửi lại slot mới. |
| **GAP-17** | `recruitment-service` | **Email khi HR đề xuất slot & đổi lịch phỏng vấn (Reschedule)** | `InterviewScheduleService.java:276-400` | `HR` → **CANDIDATE** (+ **Interviewer** khi reschedule) | Hiện chỉ có In-App cho Ứng viên; không gửi Email nên ứng viên offline dễ quá hạn chọn lịch và bị tự động loại; Interviewer cũng không được báo khi lịch cũ bị hủy để reschedule. |
| **GAP-18** | `recruitment-service` | **Tạo vòng phỏng vấn có gắn `interviewerEmail`** `POST .../rounds` | `RecruitmentService.java:448-485` | `HR` → **MENTOR / Interviewer** | Mentor được mời phỏng vấn không nhận thông báo cho đến tận lúc ứng viên chọn slot xong (chỉ có email). |
| **GAP-19** | `evidence-service` | **Thiếu 4 nhánh thông báo phụ trong Khiếu nại & Báo cáo vi phạm** | `InternComplaintService.java:175-184, 363-369`; `EvidenceReportService.java:255, 367-378` | (1) Staff duyệt Vòng 1 → **HR**; (2) HR hủy khiếu nại → **STAFF**; (3) Admin xử lý ghi đè báo sai đang giao Mentor → **MENTOR**; (4) Admin xử lý vi phạm `closeTarget=true` → **Chủ tin/Công ty/User vi phạm** | Cả 4 nhánh đều đang thiếu người nhận tương ứng. |
| **GAP-20** | `assessment-service` | **Cấp / Thu hồi Huy hiệu (Thủ công & Tự động `AUTO`)** | `AdminBadgeService.java:122-232`; `BadgeEvaluationService.java:58-138` | `ADMIN` / `SYSTEM` → **CANDIDATE** | Ứng viên đạt hoặc bị thu hồi huy hiệu năng lực hoàn toàn không nhận thông báo. |
| **GAP-21** | `assessment-service` | **Admin ghi đè / xóa điểm kỹ năng & sửa bằng chứng trực tiếp** | `AdminSkillAdjustmentController.java:59-170`; `AdminProfileEvidenceController.java:49-97` | `ADMIN` → **CANDIDATE** | Điểm kỹ năng xác thực của ứng viên bị thay đổi trực tiếp bởi Admin nhưng ứng viên không được báo. |
| **GAP-22** | `profile-service` | **Staff/Admin chỉnh sửa hồ sơ hoặc override bản ghi ngoài + Đồng bộ dữ liệu LMS/PM** | `VisibilityService.java:207-249`; `AdminProfileEvidenceController.java:46-124`; `DataSyncService.java:58-253` | `STAFF/ADMIN` / `SYSTEM` → **CANDIDATE** (+ **STAFF** nếu nightly sync `FAILED`) | Không có thông báo khi dữ liệu hồ sơ/điểm của ứng viên bị can thiệp hoặc đồng bộ tự động (hay khi nightly sync gặp lỗi). |
| **GAP-23** | `auth-service` | **Cảnh báo bảo mật tài khoản (tự khóa 15p do sai MK 5 lần, đổi/đặt lại mật khẩu thành công)** | `HrAuthService.java:111-120, 148-174, 229-287` | `SYSTEM` / `User` → **Chủ tài khoản** | Thiếu Email cảnh báo bảo mật khi bị brute-force khóa tài khoản hoặc sau khi mật khẩu thay đổi. |

---

### Mức P2 — Bổ sung / Tùy chọn (Nâng cao trải nghiệm & quản trị vận hành)

| Mã | Service | Chức năng / Endpoint | File & Dòng | Người nhận tiềm năng | Ghi chú |
|---|---|---|---|---|---|
| **GAP-24** | `recruitment-service` | **Ghi hình phỏng vấn xử lý xong (`READY`) hoặc lỗi (`FAILED`)** | `InterviewRecordingService.java:425-524` | `HR` | Quá trình ghép video FFmpeg chạy nền, nên báo HR khi video sẵn sàng xem hoặc bị lỗi. |
| **GAP-25** | `recruitment-service` | **Tạo link đánh giá cho Mentor ngoài** `POST /integrations/pm/evaluation-links` | `EvaluationLinkService.java:59-82` | `MENTOR` ngoài (`mentorEmail`) | Hiện chỉ trả URL trong JSON, phụ thuộc hệ thống PM tự gửi mail. |
| **GAP-26** | `recruitment-service` | **Mở / Bắt đầu / Đóng đợt thực tập IOC** `POST/PATCH .../internship-batches` | `InternshipBatchService.java:109-166` | `MENTOR` / `HR` / `CANDIDATE` | Có thể báo khi đợt chuyển sang `IN_PROGRESS` hoặc `CLOSED`. |
| **GAP-27** | `job-service` | **HR đóng JD thủ công (`closeJob`) & Staff sửa hồ sơ công ty** | `JobService.java:722-753`; `CompanyService.java:457-523` | `MENTOR` (nếu Private JD) / `HR` công ty | Báo Mentor nếu Private JD bị đóng; báo HR nếu Staff chỉnh sửa thông tin công ty. |
| **GAP-28** | `assessment-service` | **Đổi trọng số điểm toàn hệ thống & Nhân bản/bật tắt mẫu đánh giá theo đợt** | `AdminScoreWeightService.java:46-97`; `AdminEvaluationTemplateService.java:84-438` | `CANDIDATE` / `MENTOR` | Trọng số thay đổi làm tính lại điểm toàn bộ ứng viên; mẫu đánh giá theo đợt nên báo Mentor phụ trách đợt. |
| **GAP-29** | `profile-service` | **HR xem/mở khóa PII liên hệ (`ContactAccessLog`) & Xác nhận xóa dữ liệu GDPR (`erasure`)** | `ContactAccessService.java:161-197`; `ProfileCommandService.java:109-155` | `CANDIDATE` | Tăng minh bạch quyền riêng tư cho ứng viên. |
| **GAP-30** | `learning-service` | **Ghi danh khóa học & Hoàn thành 100% lộ trình học** | `CourseSuggestionServiceImpl.java`; `LearningPathServiceImpl.java` | `CANDIDATE` | Thông báo chúc mừng đạt mốc 100% `LearningPath` / sẵn sàng ứng tuyển. |
| **GAP-31** | `ai_career_service` | **Bật/tắt AI (`enabled=false`), cảnh báo prompt-injection `BLOCKED`, hoàn tất luyện phỏng vấn AI** | `AiConfigService.java`; `AiGatewayService.java`; `InterviewPracticeService.java` | `ADMIN` / `CANDIDATE` | `NotificationContextMatcher` đã cài sẵn alias `/candidate/interview-practice` → `/candidate/career/interviews` nhưng chưa có emitter nào gửi. |
| **GAP-32** | `auth-service` | **Bật/tắt chế độ bảo trì hệ thống (`system.maintenance_mode`)** | `SystemSettingService.java:68-107` | Toàn bộ người dùng / `ADMIN` | Nên tự động phát `SYSTEM_ANNOUNCEMENT` hoặc thông báo cho Admin khác. |

---

## 4. Bảng đối chiếu `NotificationType` (16 Enum Backend vs Emitter vs Frontend)

| # | `NotificationType` (Backend) | Đang được phát ở Prod? | Nguồn phát thực tế | Có trong FE `notification.api.ts`? | Icon trong `notificationVisuals.ts` |
|---|---|---|---|---|---|
| 1 | `APPLICATION_SUBMITTED` | Có | `recruitment-service` | Có | `FileText` (indigo) |
| 2 | `APPLICATION_STATUS_CHANGED` | Có | `recruitment-service` | Có | `FileText` (indigo) |
| 3 | `INTERVIEW_INVITATION` | Có | `recruitment-service` | Có | `CalendarCheck` (blue) |
| 4 | `INTERVIEW_SCHEDULED` | Có | `recruitment-service` | Có | `CalendarCheck` (blue) |
| 5 | `INTERVIEW_REMINDER` | Có | `recruitment-service` | Có | `CalendarCheck` (blue) |
| 6 | `OFFER_RECEIVED` | Có | `recruitment-service` | Có | `Gift` (emerald) |
| 7 | `OFFER_STATUS_CHANGED` | Có | `recruitment-service` | Có | `Gift` (emerald) |
| 8 | `MENTOR_EVALUATION_SUBMITTED` | Có | `assessment-service` | Có | `Award` (violet) |
| 9 | `SYSTEM_ANNOUNCEMENT` | **Có (bị lạm dụng 30 chỗ)** | `notification-service` + `job-service` + `evidence-service` | Có | Fallback `Bell` (primary) |
| 10 | `PROFILE_SUBMITTED` | **CHƯA DÙNG (0)** | Không có | **THIẾU** | `UserCheck` (teal) |
| 11 | `PROFILE_REVIEWED` | **CHƯA DÙNG (0)** | Không có | Có | `UserCheck` (teal) |
| 12 | `LMS_SYNC` | **CHƯA DÙNG (0)** | Không có | Có | `GraduationCap` (cyan) |
| 13 | `JOB_SUBMITTED` | **CHƯA DÙNG (0)** | Không có (`job-service` dùng nhầm `SYSTEM_ANNOUNCEMENT`) | **THIẾU** | `Briefcase` (amber) |
| 14 | `JOB_REVIEWED` | **CHƯA DÙNG (0)** | Không có (chỉ có trong unit test) | Có | `Briefcase` (amber) |
| 15 | `CONTACT_REQUEST_SUBMITTED` | **CHƯA DÙNG (0)** | Không có | **THIẾU** | `UserCheck` (teal) |
| 16 | `CONTACT_REQUEST_RESOLVED` | **CHƯA DÙNG (0)** | Không có | **THIẾU** | `UserCheck` (teal) |
| — | `CONTACT_UNLOCKED` *(chỉ có ở FE)* | **Không tồn tại ở BE** | — | **Thừa (cũ)** | `UserCheck` (teal) |

---

## 5. Lộ trình khắc phục đề xuất (3 Giai đoạn)

### Giai đoạn 1 — Sửa các lỗi nghiêm trọng đang gây hỏng/sai lệch (Ưu tiên ngay)
1. Sửa `RestAuthClient.listHrAccounts()` (`job-service`) bổ sung `X-Internal-Service-Token` + lọc HR `ACTIVE` (`NOTIF-BUG-01`).
2. Sửa `OfferService.java:504` đổi `actionUrl` từ `/candidate/applications/{id}` → `/candidate/offers`, chống trùng thông báo Ứng viên và bổ sung báo cho HR khi Offer hết hạn (`NOTIF-BUG-02`).
3. Tách luồng `publishReminder()` khỏi lỗi SMTP 24h trong `InterviewScheduleService.java:773-775` (`NOTIF-BUG-03`).
4. Sửa `actionUrl` theo role người tố cáo trong `EvidenceReportService.java:400` (`NOTIF-BUG-04`).
5. Chặn gửi ngược email/in-app cho chính Ứng viên khi Withdraw / Accept Offer / Decline Offer (`NOTIF-BUG-06`).
6. Bỏ lạm dụng `SYSTEM_ANNOUNCEMENT` tại `job-service` & `evidence-service` (dùng đúng `JOB_SUBMITTED`, `JOB_REVIEWED` và mở rộng enum cho `INTERNAL_PROPOSAL`, `INTERN_COMPLAINT`, `EVIDENCE_REPORT`, `JOB_INVITATION`), đồng bộ `notification.api.ts`, `notificationVisuals.ts`, `NotificationBell.tsx` và `NotificationContextMatcher.java` (`NOTIF-BUG-05`, `NOTIF-BUG-08`).

### Giai đoạn 2 — Lấp đầy các luồng nghiệp vụ P0 còn trống
1. **`job-service`**: Gửi `JOB_REVIEWED` (In-App + Email) cho HR khi duyệt/từ chối JD (cả Public & Private), thông báo khi JD hết hạn/bị đóng vi phạm, ứng viên từ chối lời mời, và Mentor chat trong Private JD do Staff tạo (`GAP-01`, `GAP-02`, `GAP-12`–`GAP-15`).
2. **`profile-service`**: Kích hoạt lại `ProfileNotificationClient`, triển khai đủ 5 enum đã có sẵn (`PROFILE_SUBMITTED`, `PROFILE_REVIEWED`, `CONTACT_REQUEST_SUBMITTED`, `CONTACT_REQUEST_RESOLVED` kèm bổ sung `hr_id` cho `ContactRequest`, và `LMS_SYNC`) (`GAP-03`–`GAP-05`, `GAP-22`).
3. **`recruitment-service`**: Bổ sung thông báo khi **Xóa vòng phỏng vấn**, **Ghép/Hủy/Hoàn thành đợt thực tập IOC**, hết hạn chọn slot đợt 1–2 cho HR, và Email khi đề xuất/reschedule slot (`GAP-06`, `GAP-07`, `GAP-16`–`GAP-18`).
4. **`evidence-service`**: Gửi thông báo cho **Học viên vi phạm**, **Học viên thay thế**, **Đối tượng bị khóa/đóng tin**, HR (duyệt vòng 1), Staff (HR tự hủy), Mentor (Admin xử lý ghi đè) (`GAP-08`, `GAP-19`).
5. **`auth-service`**: Gửi Email khi Khóa/Mở khóa/Xóa tài khoản HR/User/Công ty, đổi vai trò, và cảnh báo bảo mật khi bị khóa 15 phút (`GAP-09`, `GAP-10`, `GAP-23`).
6. **`learning-service`**: Tích hợp `NotificationClient` bắn `LMS_SYNC` khi đồng bộ hoàn thành khóa học (cả thủ công lẫn cron 02:00 sáng) (`GAP-11`).

### Giai đoạn 3 — Chuẩn hóa Email Templates & Bổ sung P1/P2
1. Sửa biến truyền sai trong 4 template (`INTERVIEW_INVITATION`, `SCHEDULE_REMINDER`, `OFFER_SENT`, `PASSWORD_RESET`), tách template HR vs Candidate, validate thêm `subject` trong `TemplateValidationService`, và chuyển 6 email hardcode sang `email_templates` (`NOTIF-BUG-07`).
2. Bổ sung thông báo `assessment-service` (Huy hiệu Manual/Auto, Admin ghi đè điểm/bằng chứng, mẫu đánh giá theo đợt — `GAP-20`, `GAP-21`, `GAP-28`) và các luồng P2 của `ai_career_service` / `learning-service` (`GAP-24`–`GAP-32`).

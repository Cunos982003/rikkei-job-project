# Danh sách chức năng thông báo In-app của Recruitment Service

## 1. Mục tiêu và phạm vi

Tài liệu này tổng hợp các sự kiện nghiệp vụ từ `recruitment-service` cần
phát sinh thông báo In-app cho người dùng trong Rikkei Job Project.

Các nhóm người nhận chính:

-   **Candidate (Ứng viên):** Theo dõi hồ sơ ứng tuyển, lịch phỏng vấn
    và kết quả tuyển dụng.
-   **Recruiter/HR (Nhà tuyển dụng):** Theo dõi hồ sơ ứng tuyển, tiến
    trình tuyển dụng và tin tuyển dụng.
-   **Interviewer (Người phỏng vấn):** Theo dõi lịch được phân công và
    nhiệm vụ đánh giá.
-   **Admin/Moderator (Quản trị viên):** Theo dõi yêu cầu kiểm duyệt,
    báo cáo và hỗ trợ liên quan đến tuyển dụng.

### Nguyên tắc kiến trúc

-   `recruitment-service` chịu trách nhiệm phát sinh sự kiện nghiệp vụ.
-   `notification-service` chịu trách nhiệm xác định người nhận, tạo và
    lưu thông báo, quản lý trạng thái đã đọc và phân phối thông báo.
-   Chỉ phát sinh thông báo khi nghiệp vụ thành công và có thay đổi thực
    sự.
-   Không gửi thông báo cho các thao tác chỉ đọc dữ liệu, trừ những sự
    kiện được định nghĩa rõ như `APPLICATION_VIEWED`.
-   Mỗi sự kiện cần xác định rõ người nhận và dữ liệu điều hướng đến màn
    hình liên quan.
-   Không đưa PII hoặc dữ liệu nhạy cảm không cần thiết vào payload
    thông báo.

------------------------------------------------------------------------

## 2. Thông báo dành cho ứng viên (Candidate)

### 2.1. Quy trình ứng tuyển (Application)

  -----------------------------------------------------------------------
  Sự kiện                             Nội dung thông báo
  ----------------------------------- -----------------------------------
  Ứng tuyển thành công                Hồ sơ ứng tuyển đã được gửi thành
                                      công đến nhà tuyển dụng.

  Hồ sơ được tiếp nhận                Nhà tuyển dụng đã tiếp nhận hồ sơ
                                      ứng tuyển của bạn.

  Hồ sơ được xem                      Nhà tuyển dụng đã xem hồ sơ ứng
                                      tuyển của bạn.

  Hồ sơ chuyển vòng                   Hồ sơ của bạn đã vượt qua vòng
                                      tuyển chọn hiện tại.

  Hồ sơ bị từ chối                    Rất tiếc, hồ sơ ứng tuyển của bạn
                                      chưa phù hợp.

  Hồ sơ được khôi phục                Hồ sơ ứng tuyển của bạn đã được mở
                                      lại.

  Ứng tuyển bị hủy                    Hồ sơ ứng tuyển của bạn đã được
                                      hủy.
  -----------------------------------------------------------------------

### 2.2. Lịch phỏng vấn (Interview)

  -----------------------------------------------------------------------
  Sự kiện                             Nội dung thông báo
  ----------------------------------- -----------------------------------
  Được mời phỏng vấn                  Bạn đã được mời tham gia phỏng vấn.

  Lịch phỏng vấn được xác nhận        Lịch phỏng vấn của bạn đã được xác
                                      nhận.

  Lịch phỏng vấn thay đổi             Thời gian hoặc địa điểm phỏng vấn
                                      đã thay đổi.

  Lịch phỏng vấn bị hủy               Buổi phỏng vấn đã bị hủy.

  Sắp đến lịch phỏng vấn              Bạn có lịch phỏng vấn sắp diễn ra.

  Kết quả vòng phỏng vấn              Bạn đã vượt qua hoặc chưa vượt qua
                                      vòng phỏng vấn.

  Có vòng phỏng vấn tiếp theo         Bạn được mời tham gia vòng phỏng
                                      vấn tiếp theo.
  -----------------------------------------------------------------------

**Lưu ý triển khai:** Nếu hệ thống đang sử dụng `InterviewRound` với các
trường như tên vòng, interviewer email, `scheduledAt` và kết quả
`PENDING/PASS/FAIL`, có thể dùng dữ liệu này để phát sinh các sự kiện
lịch phỏng vấn và kết quả vòng phỏng vấn. Cần xác nhận lại schema và
trạng thái thực tế trong source code trước khi triển khai.

### 2.3. Kết quả tuyển dụng (Recruitment Result)

  -----------------------------------------------------------------------
  Sự kiện                             Nội dung thông báo
  ----------------------------------- -----------------------------------
  Được chọn                           Chúc mừng! Bạn đã được lựa chọn cho
                                      vị trí ứng tuyển.

  Nhận lời mời làm việc               Bạn đã nhận được lời mời làm việc
                                      từ nhà tuyển dụng.

  Lời mời làm việc thay đổi           Thông tin lời mời làm việc đã được
                                      cập nhật.

  Lời mời làm việc bị thu hồi         Nhà tuyển dụng đã thu hồi lời mời
                                      làm việc.

  Xác nhận nhận việc                  Nhà tuyển dụng đã ghi nhận xác nhận
                                      nhận việc của bạn.

  Không được tuyển dụng               Kết quả tuyển dụng của bạn đã được
                                      cập nhật.
  -----------------------------------------------------------------------

------------------------------------------------------------------------

## 3. Thông báo dành cho nhà tuyển dụng (Recruiter/HR)

### 3.1. Hồ sơ ứng tuyển mới (New Application)

  -----------------------------------------------------------------------
  Sự kiện                             Nội dung thông báo
  ----------------------------------- -----------------------------------
  Có ứng viên ứng tuyển mới           Có ứng viên mới ứng tuyển vào vị
                                      trí tuyển dụng của bạn.

  Có nhiều hồ sơ mới                  Bạn có thêm hồ sơ ứng tuyển cần xem
                                      xét.

  Ứng viên rút hồ sơ                  Một ứng viên đã rút hồ sơ ứng
                                      tuyển.

  Ứng viên cập nhật hồ sơ             Ứng viên đã cập nhật thông tin hồ
                                      sơ ứng tuyển.

  Ứng viên bổ sung tài liệu           Ứng viên đã bổ sung CV hoặc tài
                                      liệu liên quan.
  -----------------------------------------------------------------------

### 3.2. Quản lý tiến trình ứng tuyển

  -----------------------------------------------------------------------
  Sự kiện                             Nội dung thông báo
  ----------------------------------- -----------------------------------
  Ứng viên xác nhận phỏng vấn         Ứng viên đã xác nhận lịch phỏng
                                      vấn.

  Ứng viên từ chối phỏng vấn          Ứng viên không thể tham gia lịch
                                      phỏng vấn.

  Ứng viên yêu cầu đổi lịch           Ứng viên yêu cầu thay đổi lịch
                                      phỏng vấn.

  Ứng viên hoàn thành vòng phỏng vấn  Ứng viên đã hoàn thành vòng phỏng
                                      vấn.

  Đến hạn đánh giá                    Bạn có hồ sơ phỏng vấn cần đánh
                                      giá.

  Có kết quả phỏng vấn                Kết quả vòng phỏng vấn đã được cập
                                      nhật.

  Ứng viên được chuyển vòng           Ứng viên đã được chuyển sang vòng
                                      tiếp theo.

  Ứng viên bị từ chối                 Hồ sơ ứng viên đã được chuyển sang
                                      trạng thái từ chối.
  -----------------------------------------------------------------------

### 3.3. Quản lý lịch phỏng vấn

  -----------------------------------------------------------------------
  Sự kiện                             Nội dung thông báo
  ----------------------------------- -----------------------------------
  Có lịch phỏng vấn mới               Bạn được phân công tham gia một
                                      buổi phỏng vấn mới.

  Lịch phỏng vấn thay đổi             Lịch phỏng vấn đã được cập nhật.

  Lịch phỏng vấn bị hủy               Buổi phỏng vấn đã bị hủy.

  Sắp đến lịch phỏng vấn              Buổi phỏng vấn sắp diễn ra.

  Được phân công phỏng vấn            Bạn được phân công làm interviewer
                                      cho một ứng viên.

  Có feedback mới                     Người phỏng vấn đã gửi đánh giá ứng
                                      viên.

  Chưa hoàn thành feedback            Bạn còn feedback phỏng vấn cần hoàn
                                      thiện.
  -----------------------------------------------------------------------

### 3.4. Quản lý tin tuyển dụng (Recruitment/Job)

  -----------------------------------------------------------------------
  Sự kiện                             Nội dung thông báo
  ----------------------------------- -----------------------------------
  Tin tuyển dụng được duyệt           Tin tuyển dụng đã được phê duyệt.

  Tin tuyển dụng bị từ chối           Tin tuyển dụng chưa được phê duyệt.

  Tin tuyển dụng được yêu cầu chỉnh   Tin tuyển dụng cần cập nhật theo
  sửa                                 yêu cầu.

  Tin tuyển dụng được xuất bản        Tin tuyển dụng đã được công khai.

  Tin tuyển dụng bị tạm ngưng         Tin tuyển dụng đã bị tạm ngưng.

  Tin tuyển dụng hết hạn              Tin tuyển dụng đã hết thời gian
                                      nhận hồ sơ.

  Tin tuyển dụng sắp hết hạn          Tin tuyển dụng sắp đến ngày hết
                                      hạn.

  Tin tuyển dụng được đóng            Tin tuyển dụng đã được đóng.
  -----------------------------------------------------------------------

Thông báo duyệt tin chỉ gửi cho Recruiter sở hữu tin hoặc người quản lý
liên quan. Nếu hệ thống có Admin/Moderator thì cần phân quyền người nhận
tương ứng.

------------------------------------------------------------------------

## 4. Thông báo dành cho người phỏng vấn (Interviewer)

Nếu Interviewer là vai trò riêng trong hệ thống, nên có nhóm thông báo
riêng.

  -----------------------------------------------------------------------
  Sự kiện                             Nội dung thông báo
  ----------------------------------- -----------------------------------
  Được phân công phỏng vấn            Bạn được phân công phỏng vấn một
                                      ứng viên.

  Lịch phỏng vấn mới                  Bạn có một lịch phỏng vấn mới.

  Lịch phỏng vấn thay đổi             Lịch phỏng vấn được điều chỉnh.

  Lịch phỏng vấn bị hủy               Lịch phỏng vấn đã bị hủy.

  Sắp đến lịch phỏng vấn              Bạn có buổi phỏng vấn sắp diễn ra.

  Có yêu cầu đánh giá                 Bạn cần gửi feedback cho ứng viên.

  Nhắc nhở gửi feedback               Bạn chưa hoàn thành đánh giá sau
                                      phỏng vấn.

  Kết quả vòng phỏng vấn              Kết quả đánh giá vòng phỏng vấn đã
                                      được ghi nhận.
  -----------------------------------------------------------------------

------------------------------------------------------------------------

## 5. Thông báo dành cho Admin/Moderator

  Sự kiện                        Nội dung thông báo
  ------------------------------ ---------------------------------------------
  Có tin tuyển dụng chờ duyệt    Có tin tuyển dụng mới cần kiểm duyệt.
  Có yêu cầu chỉnh sửa           Có tin tuyển dụng cần xem xét lại.
  Có khiếu nại tuyển dụng        Có báo cáo hoặc khiếu nại mới cần xử lý.
  Có tin tuyển dụng bị báo cáo   Tin tuyển dụng có báo cáo vi phạm.
  Có yêu cầu hỗ trợ              Có yêu cầu hỗ trợ liên quan đến tuyển dụng.

------------------------------------------------------------------------

## 6. Tổng hợp mức độ ưu tiên triển khai

Không nhất thiết triển khai toàn bộ sự kiện trong một lần. Có thể chia
thành ba giai đoạn.

### Phase 1 -- Core Notifications (Bắt buộc)

Các thông báo ảnh hưởng trực tiếp đến quy trình tuyển dụng:

-   Ứng viên ứng tuyển thành công.
-   Nhà tuyển dụng nhận hồ sơ mới.
-   Hồ sơ được tiếp nhận hoặc bị từ chối.
-   Hồ sơ được chuyển vòng.
-   Ứng viên được mời phỏng vấn.
-   Lịch phỏng vấn được tạo, thay đổi hoặc hủy.
-   Nhắc lịch phỏng vấn.
-   Kết quả phỏng vấn PASS/FAIL.
-   Kết quả tuyển dụng.
-   Offer được gửi, cập nhật hoặc thu hồi.

### Phase 2 -- Workflow Notifications (Nên có)

-   Ứng viên xác nhận hoặc từ chối lịch phỏng vấn.
-   Ứng viên yêu cầu đổi lịch.
-   Interviewer được phân công.
-   Nhắc Interviewer gửi feedback.
-   Tin tuyển dụng được duyệt hoặc từ chối.
-   Tin tuyển dụng được xuất bản, đóng hoặc tạm ngưng.
-   Tin tuyển dụng sắp hết hạn hoặc hết hạn.
-   Ứng viên rút hồ sơ.

### Phase 3 -- Advanced Notifications (Mở rộng)

-   Nhà tuyển dụng xem hồ sơ ứng viên.
-   Ứng viên cập nhật hồ sơ.
-   Ứng viên bổ sung CV/tài liệu.
-   Thông báo khiếu nại.
-   Thông báo kiểm duyệt.
-   Thông báo yêu cầu hỗ trợ.
-   Nhắc HR xử lý hồ sơ tồn đọng.

------------------------------------------------------------------------

## 7. Danh sách event naming convention đề xuất

Tên event dưới đây là đề xuất để thống nhất giao tiếp giữa
`recruitment-service` và `notification-service`. Đây không phải xác nhận
rằng các event này đã tồn tại trong source code.

  ---------------------------------------------------------------------------------
  Event                             Người nhận              Mô tả
  --------------------------------- ----------------------- -----------------------
  `APPLICATION_SUBMITTED`           Recruiter               Ứng viên gửi hồ sơ ứng
                                                            tuyển thành công.

  `APPLICATION_RECEIVED`            Candidate               Hồ sơ được nhà tuyển
                                                            dụng tiếp nhận.

  `APPLICATION_VIEWED`              Candidate               Nhà tuyển dụng đã xem
                                                            hồ sơ.

  `APPLICATION_STATUS_CHANGED`      Candidate               Trạng thái hồ sơ thay
                                                            đổi.

  `APPLICATION_WITHDRAWN`           Recruiter               Ứng viên rút hồ sơ.

  `APPLICATION_DOCUMENT_UPDATED`    Recruiter               Ứng viên bổ sung/cập
                                                            nhật tài liệu.

  `INTERVIEW_SCHEDULED`             Candidate, Interviewer  Lịch phỏng vấn được
                                                            tạo.

  `INTERVIEW_CONFIRMED`             Candidate, Recruiter    Lịch phỏng vấn được xác
                                                            nhận.

  `INTERVIEW_RESCHEDULED`           Candidate, Interviewer, Lịch phỏng vấn thay
                                    Recruiter               đổi.

  `INTERVIEW_CANCELLED`             Candidate, Interviewer, Lịch phỏng vấn bị hủy.
                                    Recruiter               

  `INTERVIEW_REMINDER`              Candidate, Interviewer  Nhắc lịch phỏng vấn.

  `INTERVIEW_RESULT_UPDATED`        Candidate, Recruiter    Kết quả vòng phỏng vấn
                                                            được cập nhật.

  `INTERVIEW_FEEDBACK_REQUIRED`     Interviewer             Yêu cầu gửi đánh giá.

  `INTERVIEW_FEEDBACK_SUBMITTED`    Recruiter               Interviewer đã gửi
                                                            feedback.

  `INTERVIEWER_ASSIGNED`            Interviewer             Interviewer được phân
                                                            công.

  `JOB_APPROVED`                    Recruiter               Tin tuyển dụng được
                                                            duyệt.

  `JOB_REJECTED`                    Recruiter               Tin tuyển dụng bị từ
                                                            chối.

  `JOB_REVISION_REQUESTED`          Recruiter               Tin tuyển dụng cần
                                                            chỉnh sửa.

  `JOB_PUBLISHED`                   Recruiter               Tin tuyển dụng được
                                                            xuất bản.

  `JOB_SUSPENDED`                   Recruiter               Tin tuyển dụng bị tạm
                                                            ngưng.

  `JOB_EXPIRING_SOON`               Recruiter               Tin tuyển dụng sắp hết
                                                            hạn.

  `JOB_EXPIRED`                     Recruiter               Tin tuyển dụng hết hạn.

  `JOB_CLOSED`                      Recruiter               Tin tuyển dụng được
                                                            đóng.

  `OFFER_SENT`                      Candidate               Lời mời làm việc được
                                                            gửi.

  `OFFER_UPDATED`                   Candidate               Lời mời làm việc được
                                                            cập nhật.

  `OFFER_WITHDRAWN`                 Candidate               Lời mời làm việc bị thu
                                                            hồi.

  `OFFER_ACCEPTED`                  Recruiter               Ứng viên chấp nhận lời
                                                            mời làm việc.

  `OFFER_DECLINED`                  Recruiter               Ứng viên từ chối lời
                                                            mời làm việc.

  `RECRUITMENT_COMPLETED`           Candidate, Recruiter    Quy trình tuyển dụng
                                                            hoàn tất.

  `JOB_PENDING_REVIEW`              Admin/Moderator         Có tin tuyển dụng cần
                                                            kiểm duyệt.

  `JOB_REPORTED`                    Admin/Moderator         Tin tuyển dụng bị báo
                                                            cáo.

  `RECRUITMENT_SUPPORT_REQUESTED`   Admin/Moderator         Có yêu cầu hỗ trợ tuyển
                                                            dụng.
  ---------------------------------------------------------------------------------

**Lưu ý:** Cần rà soát event trùng nghĩa trước khi chốt contract. Ví dụ
`APPLICATION_SUBMITTED` có thể vừa là sự kiện nghiệp vụ chung vừa được
dùng để tạo thông báo cho Recruiter; không nhất thiết phải tạo thêm
`APPLICATION_RECEIVED` nếu payload và quy tắc routing đã đủ rõ. Tương
tự, tránh gửi hai thông báo cho cùng một người từ một lần chuyển trạng
thái.

------------------------------------------------------------------------

## 8. Payload mẫu gửi sang Notification Service

Ví dụ payload cho sự kiện ứng viên ứng tuyển thành công:

``` json
{
  "eventId": "uuid",
  "eventType": "APPLICATION_SUBMITTED",
  "source": "recruitment-service",
  "recipientId": "user-uuid",
  "recipientRole": "RECRUITER",
  "data": {
    "applicationId": "application-uuid",
    "recruitmentId": "recruitment-uuid",
    "candidateId": "candidate-uuid",
    "jobTitle": "Java Backend Developer"
  },
  "createdAt": "2026-12-08T10:00:00Z"
}
```

### Các trường đề xuất

  Trường            Ý nghĩa
  ----------------- ------------------------------------------------------------
  `eventId`         ID duy nhất của event, dùng chống xử lý trùng.
  `eventType`       Loại sự kiện nghiệp vụ.
  `source`          Service phát sinh event.
  `recipientId`     ID người nhận thông báo.
  `recipientRole`   Vai trò người nhận nếu cần cho routing/hiển thị.
  `data`            Dữ liệu nghiệp vụ tối thiểu để tạo nội dung và điều hướng.
  `createdAt`       Thời điểm phát sinh event, theo ISO-8601.

Có thể bổ sung `aggregateId`, `correlationId`, `schemaVersion` và
`occurredAt` nếu hệ thống cần trace, versioning hoặc xử lý event phức
tạp hơn.

**Bảo mật dữ liệu:** Không gửi CV, số điện thoại, email cá nhân, địa
chỉ, nội dung hồ sơ đầy đủ hoặc thông tin nhạy cảm trong event nếu
Notification Service không cần các dữ liệu đó. Chỉ gửi ID tham chiếu và
thông tin tối thiểu cần hiển thị.

------------------------------------------------------------------------

## 9. Luồng xử lý đề xuất

``` text
Recruitment Service
       |
       v
Business Operation
(Application / Interview / Offer / Job)
       |
       v
Business Event Publisher
       |
       v
Message Broker / Event Queue
       |
       v
Notification Service
       |
       +--> Validate event
       +--> Resolve recipient
       +--> Check idempotency
       +--> Create and persist notification
       +--> Update unread count
       |
       v
In-app Notification UI
```

### Trách nhiệm của từng thành phần

**Recruitment Service**

-   Xử lý nghiệp vụ tuyển dụng.
-   Xác định thời điểm phát sinh event.
-   Phát event sau khi giao dịch nghiệp vụ thành công.
-   Cung cấp ID tham chiếu và dữ liệu tối thiểu.
-   Không trực tiếp quản lý trạng thái đã đọc của notification.

**Message Broker / Event Queue**

-   Truyền event giữa các service.
-   Hỗ trợ retry khi consumer lỗi.
-   Có dead-letter queue (DLQ) để lưu event không thể xử lý sau nhiều
    lần retry, nếu hạ tầng hỗ trợ.

**Notification Service**

-   Validate event.
-   Xác định người nhận hoặc kiểm tra recipient được gửi kèm.
-   Chống xử lý event trùng.
-   Tạo và lưu notification.
-   Quản lý trạng thái đọc/chưa đọc.
-   Cung cấp API lấy danh sách notification, unread count và đánh dấu đã
    đọc.
-   Có thể mở rộng sang WebSocket, Email hoặc Push Notification.

**Frontend**

-   Hiển thị danh sách notification.
-   Hiển thị số lượng chưa đọc.
-   Đánh dấu đã đọc.
-   Điều hướng đến đúng trang chi tiết khi người dùng click
    notification.

------------------------------------------------------------------------

## 10. Quy tắc kỹ thuật cần có

  -----------------------------------------------------------------------
  Quy tắc                             Yêu cầu
  ----------------------------------- -----------------------------------
  Đúng người nhận                     Xác định recipient theo
                                      `candidateId`, `recruiterId`,
                                      `interviewerId` hoặc `adminId`.

  Chỉ gửi khi có sự kiện              Không gửi khi API chỉ đọc dữ liệu,
                                      ngoại trừ event được định nghĩa rõ.

  Gửi khi trạng thái thay đổi         Chỉ phát event khi có chuyển đổi
                                      trạng thái thực sự.

  Chống gửi trùng                     Một event không được tạo nhiều
                                      notification giống nhau cho cùng
                                      người nhận.

  Có điều hướng                       Notification cần có thông tin tham
                                      chiếu để mở đúng màn hình.

  Lưu lịch sử                         Người dùng có thể xem lại
                                      notification cũ theo chính sách lưu
                                      trữ.

  Đánh dấu đã đọc                     Hỗ trợ đánh dấu từng notification
                                      hoặc tất cả.

  Gửi nhiều người nhận                Hỗ trợ nhiều recipient khi sự kiện
                                      liên quan đến Candidate, Recruiter
                                      và Interviewer.

  Retry                               Có cơ chế retry khi gửi hoặc xử lý
                                      event thất bại.

  Bảo mật                             Kiểm tra quyền truy cập tài nguyên
                                      khi người dùng mở liên kết từ
                                      notification.

  Quan sát hệ thống                   Log event ID, event type, trạng
                                      thái xử lý; không log dữ liệu nhạy
                                      cảm.
  -----------------------------------------------------------------------

### Transactional Outbox

Với nghiệp vụ quan trọng như ứng tuyển, thay đổi trạng thái hồ sơ, tạo
hoặc đổi lịch phỏng vấn và gửi offer, nên cân nhắc **Transactional
Outbox**:

1.  Cập nhật dữ liệu nghiệp vụ và ghi outbox event trong cùng một
    database transaction.
2.  Một publisher đọc các bản ghi outbox chưa gửi.
3.  Publisher gửi event đến broker.
4.  Đánh dấu event đã publish sau khi broker xác nhận.
5.  Nếu gửi thất bại, giữ lại để retry.

Cách này hạn chế tình trạng database đã cập nhật thành công nhưng event
không được gửi đi.

### Idempotency

Notification Service nên dùng `eventId` kết hợp recipient ID (hoặc một
idempotency key tương đương) để đảm bảo xử lý lặp lại không tạo
notification trùng.

------------------------------------------------------------------------

## 11. Checklist triển khai

### Recruitment Service

-   [ ] Xác định các nghiệp vụ thực tế có thể phát sinh notification.
-   [ ] Đối chiếu tên event với trạng thái và entity hiện có.
-   [ ] Xác định recipient cho từng event.
-   [ ] Xác định điều kiện phát event và tránh phát trùng.
-   [ ] Định nghĩa event contract/schema dùng chung.
-   [ ] Triển khai publisher hoặc outbox publisher.
-   [ ] Thêm retry và logging.
-   [ ] Viết unit/integration test cho từng luồng quan trọng.

### Notification Service

-   [ ] Tiếp nhận event từ Recruitment Service.
-   [ ] Validate schema và event type.
-   [ ] Resolve/validate recipient.
-   [ ] Chống xử lý trùng.
-   [ ] Tạo và lưu notification.
-   [ ] Hỗ trợ unread count.
-   [ ] Hỗ trợ mark as read và mark all as read.
-   [ ] Hỗ trợ phân trang lịch sử notification.
-   [ ] Kiểm tra quyền truy cập khi điều hướng đến tài nguyên.

### Frontend

-   [ ] Hiển thị biểu tượng và danh sách notification.
-   [ ] Hiển thị số lượng chưa đọc.
-   [ ] Phân biệt đã đọc/chưa đọc.
-   [ ] Đánh dấu đã đọc khi người dùng mở notification.
-   [ ] Hỗ trợ đánh dấu tất cả đã đọc.
-   [ ] Điều hướng đến trang ứng tuyển, lịch phỏng vấn hoặc tin tuyển
    dụng tương ứng.
-   [ ] Cập nhật notification mới qua cơ chế realtime nếu hệ thống hỗ
    trợ.

------------------------------------------------------------------------

## 12. Kết luận và phạm vi đề xuất

Phạm vi chức năng nên được chia thành 6 nhóm chính:

1.  **Application Notifications:** Thông báo ứng tuyển.
2.  **Interview Notifications:** Thông báo phỏng vấn.
3.  **Recruitment Result Notifications:** Thông báo kết quả tuyển dụng.
4.  **Offer Notifications:** Thông báo lời mời làm việc.
5.  **Job Management Notifications:** Thông báo quản lý tin tuyển dụng.
6.  **Interviewer & Admin Notifications:** Thông báo phân công, đánh giá
    và kiểm duyệt.

Nguyên tắc kiến trúc quan trọng nhất: **Recruitment Service chỉ phát
sinh sự kiện nghiệp vụ; Notification Service chịu trách nhiệm tạo, lưu
trữ, phân phối và quản lý trạng thái đọc của thông báo.**

Thiết kế này giúp Rikkei Job có thể mở rộng thêm Email, Push
Notification hoặc WebSocket mà không phải thay đổi logic tuyển dụng hiện
tại.

> Đây là tài liệu đề xuất chức năng và event contract. Trước khi code,
> cần đối chiếu với source code thực tế của `recruitment-service`, các
> trạng thái entity, vai trò người dùng và cơ chế giao tiếp
> service-to-service hiện có.

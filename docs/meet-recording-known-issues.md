# Danh sách các điểm cần cải thiện & rủi ro tiềm ẩn — Rikkei Meet & Recording

Tài liệu tổng hợp các điểm rủi ro và hướng cải thiện cho hệ thống phòng họp video **Rikkei Meet**, cơ chế **ghi hình phỏng vấn** và **trang Lịch sử phỏng vấn** khi vận hành thực tế trên Local và VPS.

---

## 1. Thiếu TURN server cho WebRTC khi chạy qua Internet / VPS *(Ưu tiên: Cao)*
- **Hiện trạng:** Trong `.env.prod.example` và `backend/recruitment-service/src/main/resources/application.yaml`, `INTERVIEW_TURN_URLS` mặc định để trống, mới cấu hình Google STUN (`stun:stun.l.google.com:19302`).
- **Rủi ro:** STUN chỉ hỗ trợ NAT đơn giản. Khi HR và ứng viên ở khác mạng (4G, firewall doanh nghiệp, symmetric NAT), kết nối P2P có thể bị đen màn hình hoặc mất audio/video.
- **Hướng xử lý:** Triển khai TURN server (ví dụ Coturn) trên VPS và cấu hình `INTERVIEW_TURN_URLS`, `INTERVIEW_TURN_USERNAME`, `INTERVIEW_TURN_CREDENTIAL` trong `.env.prod`.

## 2. Request `finalize` chạy đồng bộ — dễ timeout với video dài *(Ưu tiên: Cao)*
- **Hiện trạng:** `POST /api/v1/interviews/{scheduleId}/recordings/finalize` chạy `ffmpeg` đồng bộ trong request HTTP (backend timeout 10 phút, frontend Axios timeout 3 phút, Nginx timeout 5 phút).
- **Rủi ro:** Với buổi phỏng vấn dài (30–60 phút), `ffmpeg` re-encode `libx264` có thể vượt quá 3 phút khiến frontend báo lỗi timeout trong khi server vẫn đang xử lý.
- **Hướng xử lý:** Chuyển `finalizeRecording` sang xử lý bất đồng bộ (set trạng thái `PROCESSING`, trả về ngay để frontend polling `/recordings/status` đến khi `READY` hoặc `FAILED`).

## 3. Trạng thái phòng & danh sách đã duyệt chỉ lưu trong RAM *(Ưu tiên: Cao)*
- **Hiện trạng:** `InterviewRoomSignalingHandler` lưu `rooms`, `admittedUserIds`, `recordingActive` trong `ConcurrentHashMap` trên RAM của 1 instance `recruitment-service`.
- **Rủi ro:** Nếu `recruitment-service` khởi động lại giữa buổi phỏng vấn hoặc scale ≥ 2 replica trên VPS, trạng thái đã duyệt của ứng viên và trạng thái ghi hình sẽ bị mất.
- **Hướng xử lý:** Lưu bền vững `admitted_user_ids` và `recording_active` vào database (`interview_schedules`) để tự động khôi phục lại trạng thái phòng khi server restart.

## 4. Phát video qua `fetchRecordingBlob` tải toàn bộ file về RAM trình duyệt *(Ưu tiên: Trung bình)*
- **Hiện trạng:** Dù backend `streamRecording` đã hỗ trợ `HTTP Range` (`206 Partial Content`), `InterviewRecordingPlayerModal` lại dùng `fetch(...).then(r => r.blob())` để tải toàn bộ file rồi mới phát qua `URL.createObjectURL`.
- **Rủi ro:** Với video dài (> 100MB), người dùng phải chờ tải hết toàn bộ file mới xem được và trình duyệt tốn nhiều RAM.
- **Hướng xử lý:** Cấp short-lived signed `streamToken` để `<video src=".../recording?streamToken=..." />` stream trực tiếp từng chunk bằng `HTTP Range`.

## 5. Phục hồi ghi hình khi F5 chỉ dùng `sessionStorage` & giữ chunk trên RAM quá lâu *(Ưu tiên: Trung bình)*
- **Hiện trạng:** Cờ `rikkei_meet_joined_*` và `rikkei_meet_rec_active_*` lưu trong `sessionStorage` (mất nếu lỡ đóng tab). Ngoài ra toàn bộ `chunksRef.current` vẫn giữ trên RAM cho đến khi bấm *Lưu đoạn* hoặc *Kết thúc phỏng vấn*.
- **Rủi ro:** Đóng nhầm tab rồi mở lại sẽ mất trạng thái tự vào phòng/quay tiếp; buổi họp dài không cắt đoạn dễ làm trình duyệt ngốn RAM.
- **Hướng xử lý:** Chuyển trạng thái sang `localStorage` kèm TTL (ví dụ 2 giờ, xóa khi rời/kết thúc phòng) và tự động cắt + upload đoạn định kỳ mỗi 3 phút trong lúc ghi hình.

## 6. Mỗi `scheduleId` chỉ lưu 1 file video duy nhất (ghi đè khi quay lại) *(Ưu tiên: Trung bình)*
- **Hiện trạng:** `ffmpeg` luôn xuất ra `${RECORDING_DIRECTORY}/{scheduleId}.mp4` với cờ `-y` (ghi đè), bảng `interview_schedules` chỉ lưu 1 bộ cột `recording_*`.
- **Rủi ro:** Nếu mở lại phòng của một buổi đã `finalize` để ghi thêm và `finalize` lần 2, video mới sẽ ghi đè mất video cũ.
- **Hướng xử lý:** Lưu lịch sử các phiên bản ghi hình trong bảng `interview_recordings` (`version_no`, `{scheduleId}-v{versionNo}.mp4`) và cho phép chọn phiên bản để xem/tải trong `InterviewRecordingPlayerModal`.

## 7. Chưa có cron dọn thư mục tạm `tmp/{scheduleId}` bị bỏ dở *(Ưu tiên: Thấp)*
- **Hiện trạng:** Nếu HR quay dở rồi tắt máy không bấm *Kết thúc phỏng vấn*, các đoạn `segment-*.webm` trong `tmp/{scheduleId}` chưa có job tự dọn.

## 8. Chưa có cảnh báo / giới hạn dung lượng lưu trữ trên VPS *(Ưu tiên: Thấp)*
- **Hiện trạng:** Volume `recruitment-uploads` chưa có cơ chế cảnh báo dung lượng hoặc chuyển lưu trữ dài hạn sang object storage (MinIO/S3).

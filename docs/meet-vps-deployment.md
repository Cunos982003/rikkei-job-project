# Hướng dẫn triển khai & vận hành Rikkei Meet trên VPS

Tài liệu này tổng hợp những điểm cần lưu ý và các bước cần thực hiện trên VPS để phòng họp video **Rikkei Meet** (WebRTC + WebSocket signaling + Ghi hình phỏng vấn) hoạt động ổn định trong môi trường production.

---

## 1. Các thành phần đã được cấu hình sẵn trong repo

- **TURN server (`coturn`):** Đã thêm service `coturn` (`coturn/coturn:4.6-alpine`, `network_mode: host`) vào `docker-compose.prod.yml` để relay media WebRTC khi HR và ứng viên ở khác mạng (4G, firewall doanh nghiệp, Symmetric NAT).
- **`ffmpeg` trong `recruitment-service`:** Đã cài `ffmpeg` vào `backend/recruitment-service/Dockerfile` phục vụ ghép và xuất video ghi hình phỏng vấn (`.mp4`).
- **Nginx nội bộ (`infra/docker/frontend.prod.conf`):** Đã cấu hình proxy `/ws/interviews` với `Upgrade`, `Connection "upgrade"`, `proxy_buffering off`, `proxy_read_timeout 3600s` và `client_max_body_size 250m` cho upload đoạn ghi hình.
- **Frontend WebRTC (`useInterviewWebRtcRoom.ts`):** Hỗ trợ xin/lấy lại quyền Camera & Micro khi người dùng bấm bật lại trong Lobby hoặc trong phòng, chống race condition `StrictMode`, và xử lý thông báo khi mất kết nối WebSocket ngoài ý muốn.

---

## 2. Các bước thực hiện trên VPS

### Bước 1: Cấu hình biến môi trường trong `.env.prod`

Sao chép từ `.env.prod.example` (nếu chưa có) và cập nhật các biến liên quan đến Meet & WebRTC:

```dotenv
# Domain public của frontend (BẮT BUỘC HTTPS)
FRONTEND_BASE_URL=https://app.yourdomain.com
PUBLIC_BASE_URL=https://app.yourdomain.com
GATEWAY_ALLOWED_ORIGINS=https://app.yourdomain.com
APP_CORS_ALLOWED_ORIGINS=https://app.yourdomain.com

# Rikkei Meet & WebRTC ICE servers
MEET_MODE=internal
INTERVIEW_STUN_URLS=stun:stun.l.google.com:19302,stun:stun1.l.google.com:19302

# Thay <VPS_IP_OR_DOMAIN> bằng IP public hoặc domain trỏ thẳng vào VPS (không qua proxy Cloudflare)
INTERVIEW_TURN_URLS=turn:<VPS_IP_OR_DOMAIN>:3478?transport=udp,turn:<VPS_IP_OR_DOMAIN>:3478?transport=tcp
INTERVIEW_TURN_USERNAME=rikkei
INTERVIEW_TURN_CREDENTIAL=<MAT_KHAU_TURN_MANH>
TURN_REALM=rikkei-meet

# Ghi hình phỏng vấn
RECORDING_DIRECTORY=uploads/recruitments/recordings
FFMPEG_PATH=ffmpeg
RECORDING_MAX_SEGMENT_SIZE=200MB
RECORDING_MAX_REQUEST_SIZE=250MB
```

> **Lưu ý:** Nếu dùng Cloudflare làm DNS, nên trỏ `INTERVIEW_TURN_URLS` về **IP public của VPS** (hoặc subdomain DNS-only / grey cloud), vì Cloudflare proxy mặc định không chuyển tiếp lưu lượng UDP/TURN ở cổng `3478`.

---

### Bước 2: Mở cổng Firewall trên VPS (UFW / Cloud Security Group)

Mở đủ các cổng sau để HTTPS và WebRTC TURN hoạt động:

| Cổng / Giao thức | Mục đích |
|---|---|
| `80/tcp`, `443/tcp` | HTTP/HTTPS (Reverse proxy Nginx/Caddy) |
| `3478/tcp`, `3478/udp` | Coturn STUN/TURN signaling |
| `49152:49252/udp` | Dải cổng UDP relay media của WebRTC (`TURN_MIN_PORT` – `TURN_MAX_PORT`) |

Ví dụ với `ufw` trên Ubuntu:

```bash
sudo ufw allow 80/tcp
sudo ufw allow 443/tcp
sudo ufw allow 3478/tcp
sudo ufw allow 3478/udp
sudo ufw allow 49152:49252/udp
sudo ufw reload
```

---

### Bước 3: Cấu hình Reverse Proxy HTTPS (Nginx trên host VPS)

Container `frontend` chỉ lắng nghe ở `127.0.0.1:8080`. Trình duyệt **bắt buộc HTTPS** mới cho phép bật Camera, Micro (`getUserMedia`) và Chia sẻ màn hình (`getDisplayMedia`).

Cấu hình mẫu cho Nginx trên host VPS (kết hợp Let's Encrypt / Certbot):

```nginx
server {
    listen 443 ssl http2;
    server_name app.yourdomain.com;

    ssl_certificate     /etc/letsencrypt/live/app.yourdomain.com/fullchain.pem;
    ssl_certificate_key /etc/letsencrypt/live/app.yourdomain.com/privkey.pem;

    client_max_body_size 250m;

    # WebSocket signaling cho Rikkei Meet
    location /ws/interviews {
        proxy_pass http://127.0.0.1:8080;
        proxy_http_version 1.1;
        proxy_set_header Upgrade $http_upgrade;
        proxy_set_header Connection "upgrade";
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_buffering off;
        proxy_read_timeout 3600s;
        proxy_send_timeout 3600s;
    }

    # REST API & Frontend
    location / {
        proxy_pass http://127.0.0.1:8080;
        proxy_http_version 1.1;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_read_timeout 300s;
        proxy_send_timeout 300s;
    }
}
```

Kiểm tra và reload Nginx:

```bash
sudo nginx -t && sudo systemctl reload nginx
```

---

### Bước 4: Build/Pull image và khởi động stack

Đảm bảo image `frontend` và `recruitment-service` đã được build lại với các thay đổi mới nhất (đặc biệt là `ffmpeg` trong `recruitment-service` và `useInterviewWebRtcRoom.ts` trong `frontend`), sau đó chạy trên VPS:

```bash
docker compose -f docker-compose.prod.yml --env-file .env.prod pull
docker compose -f docker-compose.prod.yml --env-file .env.prod up -d
```

Kiểm tra container `coturn`, `recruitment-service`, `frontend` đã chạy ổn định:

```bash
docker compose -f docker-compose.prod.yml ps
docker compose -f docker-compose.prod.yml logs -f coturn recruitment-service
```

Kiểm tra `ffmpeg` trong container `recruitment-service`:

```bash
docker compose -f docker-compose.prod.yml exec recruitment-service ffmpeg -version
```

---

## 3. Checklist kiểm thử sau khi triển khai

1. **Truy cập bằng HTTPS:** Mở `https://app.yourdomain.com/interviews/room/<scheduleId>` — trình duyệt phải hỏi quyền Camera/Micro (không hiện cảnh báo thiếu HTTPS).
2. **Bật/tắt Cam & Mic:** Thử từ chối quyền lúc đầu rồi bấm nút **Bật Cam / Bật Mic** lại trong Lobby hoặc trong phòng để xác nhận hệ thống xin quyền lại được.
3. **WebSocket `wss://`:** Mở DevTools → Network → WS, kiểm tra kết nối `wss://app.yourdomain.com/ws/interviews?token=...` trả về status `101 Switching Protocols`.
4. **Kết nối khác mạng (TURN):** Mở 1 máy qua Wi-Fi và 1 điện thoại qua 4G tham gia cùng phòng; xác nhận video/audio truyền 2 chiều bình thường.
5. **Ghi hình & Tải video:** Host bật ghi hình → kết thúc phỏng vấn → kiểm tra trạng thái video chuyển sang `READY` và phát/tải được file `.mp4`.

---

## 4. Lưu ý vận hành

- **Không test Cam/Mic qua HTTP IP thường:** Nếu truy cập qua `http://<VPS_IP>:8080`, trình duyệt (Chrome/Edge/Safari) sẽ khóa `navigator.mediaDevices`. Chỉ `https://` hoặc `http://localhost` mới được phép truy cập thiết bị.
- **Dung lượng đĩa & nơi lưu trữ ghi hình:** Video ghi hình lưu trong Docker volume `recruitment-uploads` (mount vào `/app/uploads/recruitments`, cấu hình qua `RECORDING_DIRECTORY=uploads/recruitments/recordings`). Mỗi buổi phỏng vấn (`scheduleId`) chỉ xuất ra **1 file video duy nhất** (`{scheduleId}.mp4`) gộp liền mạch từ đầu tới cuối qua FFmpeg `concat` filter; các đoạn tạm `tmp/{scheduleId}/segment-*.webm` tự xóa sau khi ghép xong. Cần theo dõi dung lượng ổ đĩa VPS định kỳ nếu có nhiều buổi phỏng vấn dài.
- **Xem trực tiếp & tải video trên web:**
  - Xem trực tiếp qua `<video src=".../recording?streamToken=...">` với `HTTP Range` (`206 Partial Content`, từng chunk 2MB) nên phát và tua được ngay mà không cần tải toàn bộ file về RAM.
  - Tải về máy sử dụng `window.showSaveFilePicker` để mở hộp thoại chọn thư mục & tên file trước khi lưu (fallback về `<a download>` nếu trình duyệt không hỗ trợ).
- **Quyền điều khiển kết thúc phòng của HR:** Ở thanh điều khiển trong phòng, HR chỉ có nút **Kết thúc phỏng vấn** (không có nút Rời phòng) để tránh bấm nhầm; bấm kết thúc sẽ tự động dừng ghi hình, gộp toàn bộ đoạn thành 1 video duy nhất, chốt trạng thái lịch sang `DONE` và đóng phòng.
- **Scale `recruitment-service`:** Hiện tại signaling WebSocket lưu danh sách kết nối đang hoạt động trong RAM của 1 instance `recruitment-service`, nên chỉ chạy **1 replica** cho `recruitment-service` (hoặc cần sticky session + Redis pub/sub nếu scale nhiều replica).

---

## 5. Trường hợp không có HTTPS hoặc cần test bằng HTTP

Trình duyệt hiện đại (Chrome, Edge, Firefox, Safari) khóa cứng `navigator.mediaDevices` (Camera, Micro, Chia sẻ màn hình) trên `http://<IP-VPS>` vì không phải **Secure Context**. Nếu truy cập bằng HTTP thường, người dùng vẫn vào phòng nghe và chat được nhưng **không thể bật Cam/Mic** (và `showSaveFilePicker` sẽ fallback về tải file mặc định).

Tùy nhu cầu, có các phương án sau:

1. **VPS chưa có domain riêng nhưng muốn người ngoài dùng được ngay (khuyên dùng):**
   - **Cloudflare Tunnel (`cloudflared`):** Chạy `cloudflared tunnel --url http://127.0.0.1:8080` trên VPS để nhận ngay URL `https://...trycloudflare.com` miễn phí (hỗ trợ cả HTTPS và `wss://`).
   - **Domain IP miễn phí (`sslip.io` / DuckDNS) + Caddy/Certbot:** Dùng tên miền dạng `<IP-VPS>.sslip.io` trỏ về IP VPS rồi cấp SSL Let's Encrypt miễn phí.
2. **Test qua `http://localhost` (dành cho dev/tester cá nhân):**
   - Dùng SSH port forwarding từ máy cá nhân lên VPS:
     ```bash
     ssh -L 8080:127.0.0.1:8080 user@<IP-VPS>
     ```
     Sau đó mở `http://localhost:8080` trên máy mình (trình duyệt coi `localhost` là Secure Context nên Cam/Mic hoạt động bình thường).
3. **Bật cờ trình duyệt trên máy test (chỉ Chrome / Edge, không dùng cho người dùng thật):**
   - Mở `chrome://flags/#unsafely-treat-insecure-origin-as-secure` (hoặc `edge://flags/#unsafely-treat-insecure-origin-as-secure`).
   - Nhập `http://<IP-VPS>:8080` → chọn **Enabled** → bấm **Relaunch**. (Chỉ có tác dụng trên đúng trình duyệt vừa bật cờ; Safari/iOS không hỗ trợ.)

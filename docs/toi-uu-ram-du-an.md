# Kế Hoạch Tối Ưu RAM Cho Dự Án Rikkei Jobs

> **Bối cảnh thực tế:** Hệ thống trên VPS production ([docker-compose.prod.yml](file:///e:/rikkei-job-project/docker-compose.prod.yml)) đang chạy đồng thời **25 container** (11 dịch vụ Java Spring Boot, `postgres`, `redis`, `frontend` Nginx, `coturn`, `mailpit`, và 9 container giám sát Prometheus/Loki/Promtail/Tempo/Grafana/Exporters), khiến mức sử dụng RAM luôn ở ngưỡng cao (~75%).

---

## 1. Phân Tích Nguyên Nhân Ngốn RAM Hiện Tại

1. **Quá nhiều JVM chạy song song (11 container Spring Boot):**
   - Tổng giới hạn bộ nhớ cấp riêng cho 11 container Java trong [docker-compose.prod.yml](file:///e:/rikkei-job-project/docker-compose.prod.yml) lên tới **5.5 GB** (`512M` × 5 + `640M` + `1G` + `384M` × 4), tổng `-Xmx` heap cộng lại là **~2.94 GB** — chưa tính **Metaspace, Thread Stack, CodeCache, Direct Memory và Native OTel overhead** (mỗi JVM Spring Boot thực tế thường ăn thêm 120–180 MB ngoài Heap).
   - Các service tải rất nhẹ (`audit-service`, `evidence-service`, `notification-service`) vẫn đang tốn riêng mỗi service ~250–380 MB RAM chỉ để giữ Spring Boot + Hibernate + Tomcat + OTel.
2. **Tham số JVM & Pool mặc định chưa siết cho môi trường VPS nhỏ:**
   - Thiếu `-XX:MaxMetaspaceSize`, `-Xss256k`, `-XX:ReservedCodeCacheSize`, `-XX:MaxDirectMemorySize` và `-XX:+UseSerialGC` (hoặc tinh chỉnh G1GC) cho các service nhỏ.
   - Tomcat mặc định mở tối đa **200 threads** mỗi service; HikariCP mặc định mở **10 connections** mỗi service; `postgres` đang đặt `max_connections=300` ([dòng 4](file:///e:/rikkei-job-project/docker-compose.prod.yml#L4)).
   - `springdoc-openapi` (Swagger UI) vẫn được bật ở production trên một số service (`profile-service`, `assessment-service`, `job-service`...), giữ metadata hàng trăm DTO/API trong RAM.
3. **Stack Giám sát & Tiện ích không giới hạn RAM:**
   - `loki`, `tempo`, `grafana`, `cadvisor`, `promtail`, `postgres`, `redis`, `coturn`, `mailpit` **chưa có `deploy.resources.limits.memory`**.
   - `prometheus` đang giữ dữ liệu 15 ngày / 3GB và cấp tối đa `1G` RAM.
   - `cadvisor` mặc định thu thập toàn bộ per-CPU/disk/tcp metrics với tần suất cao (thường ngốn 300–500 MB RAM).
   - `mailpit` đang chạy thường trực trên production dù chỉ phục vụ test/dev.
4. **Redis chưa có `--maxmemory`:**
   - [docker-compose.prod.yml](file:///e:/rikkei-job-project/docker-compose.prod.yml#L25) chạy `redis-server` chỉ có `--appendonly yes` mà chưa giới hạn trần RAM, có thể phình dần theo dữ liệu rate-limit và session.

---

## 2. Nhóm Giải Pháp 1 — Áp Dụng Ngay (Chỉ sửa cấu hình Compose / Env, không đụng logic nghiệp vụ)

> **Mức giảm dự kiến:** ~**1.2 GB – 2.0 GB RAM** | **Rủi ro:** Thấp

### 2.1. Tinh chỉnh `JAVA_TOOL_OPTIONS` cho 11 service Java
Thay vì chỉ đặt `-Xms64m -Xmx...` (khiến Metaspace/Thread Stack/CodeCache phình tự do), áp dụng bộ cờ tiết kiệm RAM chuẩn cho container nhỏ:

```yaml
# Cho các service nhỏ/trung bình (audit, evidence, notification, learning, assessment, ai-career):
JAVA_TOOL_OPTIONS: >-
  -Xms32m -Xmx160m
  -XX:MaxMetaspaceSize=110m
  -XX:ReservedCodeCacheSize=48m
  -Xss256k
  -XX:+UseSerialGC
  -XX:+TieredCompilation -XX:TieredStopAtLevel=1
```

> **Giải thích:**
> - `-XX:+UseSerialGC`: Giảm đáng kể bộ nhớ phụ trợ của Garbage Collector so với G1GC đối với Heap < 300 MB.
> - `-Xss256k`: Giảm kích thước stack mỗi thread từ `1MB` xuống `256KB` (tiết kiệm hàng chục MB mỗi service).
> - `-XX:TieredStopAtLevel=1` (hoặc giữ C2 JIT cho `recruitment-service`, `job-service`, `api-gateway` nếu cần CPU cao): Giảm bộ nhớ CodeCache & tăng tốc khởi động.
> - `-XX:MaxMetaspaceSize=110m`: Chặn Metaspace phình quá mức (tăng lên `140m` riêng cho `profile-service` vì có `iText7` + `Tika` + `MinIO`).

### 2.2. Đặt `memory` limit & tối ưu cho Postgres, Redis và Stack Monitoring
1. **Redis ([docker-compose.prod.yml](file:///e:/rikkei-job-project/docker-compose.prod.yml#L25)):**
   - Thêm `--maxmemory 128mb --maxmemory-policy allkeys-lru` và `deploy.resources.limits.memory: 192M`.
2. **PostgreSQL ([docker-compose.prod.yml](file:///e:/rikkei-job-project/docker-compose.prod.yml#L4)):**
   - Giảm `max_connections=300` xuống `150` (đủ cho 11 service × pool 5–8 connections + exporter).
   - Bổ sung tham số `-c shared_buffers=256MB -c work_mem=4MB -c effective_cache_size=512MB` và giới hạn container `memory: 768M`.
3. **Prometheus, Loki, Tempo, Grafana, cAdvisor:**
   - **Prometheus:** Giảm retention từ `15d`/`3GB` xuống `--storage.tsdb.retention.time=5d --storage.tsdb.retention.size=1GB` và hạ limit từ `1G` xuống `512M`.
   - **cAdvisor:** Thêm flags giảm tải RAM & CPU:
     ```yaml
     command:
       - "--housekeeping_interval=30s"
       - "--max_housekeeping_interval=60s"
       - "--docker_only=true"
       - "--disable_metrics=percpu,sched,tcp,udp,disk,diskIO,hugetlb,referenced_memory,resctrl,cpuset,advtcp,memory_numa"
     ```
     kèm limit `memory: 160M`.
   - **Loki / Tempo / Grafana / Promtail:** Đặt limit cứng (`loki: 256M`, `tempo: 256M`, `grafana: 256M`, `promtail: 128M`, mỗi `*-exporter: 48M`).
   - **Tùy chọn tách profile `monitoring`:** Nếu VPS quá chật (< 6 GB RAM), đưa `prometheus`, `loki`, `tempo`, `grafana`, `cadvisor` vào `profiles: ["monitoring"]` hoặc chạy trên một máy khác để tiết kiệm ngay **~1.2–1.5 GB RAM**.
4. **Gỡ `mailpit` khỏi stack production mặc định:**
   - Đưa `mailpit` vào `profiles: ["dev-mail"]` khi production đã dùng SMTP thật (`MAIL_HOST`) hoặc không cần webmail nội bộ.

---

## 3. Nhóm Giải Pháp 2 — Tối Ưu Trong Code & Cấu Hình Spring Boot

> **Mức giảm dự kiến:** ~**400 MB – 700 MB RAM** (cộng thêm cho 11 service) | **Rủi ro:** Thấp

### 3.1. Giảm Tomcat Thread Pool & HikariCP Connection Pool (trong `application.yaml` profile `prod`)
Thêm cấu hình chung cho profile `prod` ở các service backend:
```yaml
server:
  tomcat:
    threads:
      max: 30          # Mặc định Spring Boot là 200 -> tiết kiệm lớn thread stack & heap
      min-spare: 4
    accept-count: 50

spring:
  datasource:
    hikari:
      maximum-pool-size: 5    # 10 service * 5 = 50 connections thay vì 100+
      minimum-idle: 1
      idle-timeout: 120000
```

### 3.2. Tắt Swagger / SpringDoc & OpenTelemetry khi không cần ở Production
- Đặt mặc định trên profile `prod`:
  ```yaml
  springdoc:
    api-docs:
      enabled: false
    swagger-ui:
      enabled: false
  ```
  *(Tránh giữ metadata OpenAPI schema của hàng trăm model/controller trong Heap/Metaspace của từng service.)*
- Xem xét giảm `MANAGEMENT_TRACING_SAMPLING_PROBABILITY` xuống `0.05` (hoặc `0.0` ở các service phụ) để giảm áp lực buffer trace trong RAM và Tempo.

### 3.3. Nâng cấp JRE / Bật Virtual Threads & AppCDS
- Hiện các `Dockerfile` đang dùng `eclipse-temurin:17-jre-jammy`. Nếu nâng lên **Java 21 (`eclipse-temurin:21-jre-jammy` hoặc `-alpine`)**:
  - Có thể bật `spring.threads.virtual.enabled: true` (Spring Boot 4 hỗ trợ sẵn) giúp bỏ gần hết bộ nhớ của Tomcat platform thread stack.
  - Hỗ trợ **CDS / AppCDS** (Class Data Sharing) khi build Docker image, giảm **15–25% RAM Metaspace dùng chung** và giảm thời gian khởi động container.

### 3.4. Kiểm tra các điểm giữ bộ nhớ lớn trong code nghiệp vụ
- **`recruitment-service` (hiện đang cấp `1G` RAM / `-Xmx512m`):**
  - Khi ghép video phỏng vấn bằng FFmpeg ([InterviewRecordingService.java](file:///e:/rikkei-job-project/backend/recruitment-service/src/main/java/com/example/recruitment_service/service/InterviewRecordingService.java)), cần đảm bảo stream ghi segment ra đĩa (`/app/uploads`) thay vì giữ `byte[]` lớn trong Heap, và giới hạn số job FFmpeg chạy đồng thời (`Semaphore(1)` hoặc `2`) để tránh spike RAM OOM.
- **`profile-service` (`640M` RAM / `-Xmx320m`):**
  - Đã thêm `apache-tika-core` và `iText7`: tránh khởi tạo mới `new Tika()` nhiều lần (hiện đã dùng `static final TIKA` — tốt); khi đọc file upload, luôn giới hạn `spring.servlet.multipart.max-file-size: 5MB` để Tomcat không buffer file quá lớn vào RAM.

---

## 4. Nhóm Giải Pháp 3 — Tối Ưu Kiến Trúc (Giảm Mạnh Nhất Về Dài Hạn)

> **Mức giảm dự kiến:** ~**1.5 GB – 2.5 GB RAM**

Hiện hệ thống đang tách thành **11 Spring Boot microservice** cho một hệ thống quy mô vừa/nhỏ (khác với thiết kế ban đầu `D01` chỉ 5 service). Mỗi Spring Boot JVM có chi phí nền tối thiểu **~180–250 MB RAM** dù không có traffic.

- **Hướng hợp nhất (Modular Monolith nhẹ hơn):**
  1. Gộp `evidence-service` + `assessment-service` (hoặc gộp cả 3 dịch vụ Nhóm B nếu phù hợp).
  2. Gộp `audit-service` và `notification-service` thành 1 **platform-service** (hoặc chuyển thành module dùng chung).
  3. Chỉ cần giảm từ **11 JVM xuống 5–6 JVM**, hệ thống sẽ tiết kiệm trực tiếp **1.2–1.8 GB RAM cố định** mà vẫn giữ nguyên toàn bộ tính năng và khả năng scale các service nặng (`api-gateway`, `recruitment-service`, `job-service`).

---

## 5. Lộ Trình Thực Hiện Đề Xuất

| Giai đoạn | Việc cần làm | RAM tiết kiệm ước tính | Độ phức tạp | Trạng thái |
|---|---|---:|---|---|
| **Bước 1 (Làm ngay)** | Thêm `JAVA_TOOL_OPTIONS` (`-XX:+UseSerialGC` cho service nhẹ, `-Xss256k`, `-XX:MaxMetaspaceSize`, `-XX:+ExitOnOutOfMemoryError`), giới hạn Redis `--maxmemory 192mb --maxmemory-policy volatile-lru`, giảm Postgres `max_connections=150` + `shared_buffers=256MB`, tối ưu `cadvisor` + `prometheus` retention `5d`/`1GB`, đặt `memory` limit cho đủ 26 container | **~1.2 – 2.0 GB** | Rất thấp | ✅ Đã triển khai (`docker-compose.prod.yml`) |
| **Bước 2 (Ngắn hạn)** | Giảm Tomcat `threads.max` (`30`–`60`), HikariCP `maximum-pool-size` (`5`–`8`), tắt `springdoc` ở `prod` (qua env Docker Compose, không cần rebuild image); kiểm tra concurrency FFmpeg ở `recruitment-service` (đã giới hạn pool 2 luồng) | **~400 – 700 MB** | Thấp | ✅ Đã triển khai (`docker-compose.prod.yml`) |
| **Bước 3 (Trung hạn)** | Chuyển base image Dockerfile sang Java 21 JRE Alpine + AppCDS + Virtual Threads | **~300 – 500 MB** | Trung bình | ⏳ Chưa thực hiện |
| **Bước 4 (Dài hạn)** | Gom các microservice nhỏ ít tải (`audit`, `notification`, `evidence`) từ 11 JVM xuống 5–6 JVM | **~1.5 – 2.5 GB** | Cao | ⏳ Chưa thực hiện |

---

## 6. Rủi Ro Khi Thực Hiện & Biện Pháp Giảm Thiểu Tối Đa

| Hạng mục tối ưu | Rủi ro tiềm ẩn | Tác động nếu xảy ra | Biện pháp giảm thiểu tối đa |
|---|---|---|---|
| **Siết `-Xmx` & `-XX:MaxMetaspaceSize`** | Đặt quá thấp gây `OutOfMemoryError: Java heap space` hoặc `Metaspace` (nhất là `profile-service` dùng iText7/Tika, `recruitment-service` dùng FFmpeg/WebSocket, `ai-career-service` parse JSON lớn) | Container bị OOMKilled, tự restart liên tục, hỏng healthcheck khi deploy | - Chừa khoảng an toàn: giữ `profile-service` ở `-Xmx256m` / `MaxMetaspaceSize=140m`, `recruitment-service` ở `-Xmx384m`, `api-gateway`/`job-service` ở `-Xmx224m`; chỉ siết `-Xmx160m` cho service nhẹ (`audit`, `evidence`, `notification`).<br>- Thêm `-XX:+ExitOnOutOfMemoryError` để container restart sạch thay vì treo nửa sống.<br>- Theo dõi metric `jvm_memory_used_bytes` trên Grafana trong 24–48h sau khi chỉnh. |
| **Dùng `-XX:+UseSerialGC` & `-XX:TieredStopAtLevel=1`** | Pause-time (Stop-The-World) lâu hơn khi Heap lớn; `TieredStopAtLevel=1` tắt C2 compiler nên giảm tốc độ xử lý CPU-bound | Tăng nhẹ độ trễ P95/P99 ở các API nặng tính toán (`MatchCalculator`, tìm kiếm, WebSocket signaling) | - Chỉ áp dụng `SerialGC` + `TieredStopAtLevel=1` cho service nhẹ/ít CPU (`audit`, `evidence`, `notification`, `learning`).<br>- Giữ `G1GC` và C2 JIT đầy đủ cho `api-gateway`, `job-service`, `recruitment-service`, `assessment-service`. |
| **Đặt `deploy.resources.limits.memory` cứng cho container** | Container bị Linux OOM Killer (`Exit 137`) nếu đột biến lưu lượng hoặc `postgres`/`loki`/`tempo` cần thêm cache | Sập DB đột ngột gây lỗi dây chuyền toàn hệ thống | - Luôn đặt `memory` limit container lớn hơn tổng `-Xmx + MaxMetaspaceSize + ~100MB` (tối thiểu `320M` cho service nhỏ, `768M` cho `postgres`).<br>- Theo dõi biểu đồ `container_memory_working_set_bytes` trước khi siết tiếp. |
| **Giảm `postgres max_connections=150` & `hikari.maximum-pool-size=5`** | Khi có burst request hoặc tác vụ đồng bộ hàng loạt, service chờ kết nối DB quá `connection-timeout` gây lỗi `500` | Timeout khi nhiều người dùng truy cập hoặc chạy nightly sync cùng lúc | - Tính toán chính xác tổng kết nối tối đa: `11 services × 5 = 55` + Flyway/exporter/admin ~`25` = `80 < 150` (còn dư ~70 kết nối dự phòng).<br>- Giữ `recruitment-service` và `job-service` ở `maximum-pool-size=8`, các service còn lại `5`.<br>- Đảm bảo không gọi HTTP bên trong `@Transactional` (đã xử lý ở các bước review trước). |
| **Giảm `server.tomcat.threads.max: 30`** | Các endpoint gọi REST đồng bộ chậm hoặc SSE (`notification-service`) có thể làm nghẽn pool thread Tomcat | Request xếp hàng vượt `accept-count` bị từ chối | - Riêng `notification-service` (có SSE long-lived connections) giữ `threads.max >= 60` hoặc dùng `async` emitter timeout ngắn.<br>- Đặt `connectTimeout`/`readTimeout` ngắn (2–5s) trên mọi `RestClient` để thread không bị treo lâu. |
| **Giới hạn Redis `--maxmemory 128mb --maxmemory-policy allkeys-lru`** | Nếu Redis vừa lưu rate-limit vừa lưu dữ liệu quan trọng (như token/session revocation `auth:revoked-before`), LRU có thể evict mất key cũ | Key thu hồi JWT bị xóa sớm trước khi token hết hạn 8h | - Đặt `--maxmemory 192mb` và tách rõ hoặc theo dõi `redis_memory_used_bytes` + `evicted_keys` trên Grafana; chỉ chuyển sang `volatile-lru` (chỉ evict các key có `TTL`, ưu tiên giữ key không đặt TTL hoặc giữ TTL dài). |
| **Tối ưu `cadvisor` (`--disable_metrics`) & giảm retention `prometheus`/`loki`** | Thiếu một số metric chi tiết trên dashboard Grafana có sẵn nếu dashboard đang query metric bị tắt | Biểu đồ phụ trong Grafana hiển thị "No data" | - Đối chiếu danh sách metric thực tế trong `infra/monitoring/grafana/` trước khi tắt ở `cadvisor`.<br>- Giữ nguyên các metric cơ bản (`container_memory_working_set_bytes`, `container_cpu_usage_seconds_total`, `container_network_*`) để dashboard chính hoạt động bình thường. |
| **Tắt `springdoc`/`swagger-ui` ở `prod` & bỏ `mailpit`** | Không mở được Swagger UI trực tiếp trên server prod để debug nhanh; mất hộp thư giả lập nếu prod chưa cấu hình SMTP thật | Bất tiện khi kiểm tra API trên prod hoặc lỗi gửi mail nếu dùng `mailpit` làm relay | - Chỉ bật Swagger qua profile `dev`/`staging` hoặc SSH tunnel local.<br>- Chỉ gỡ `mailpit` khỏi `docker-compose.prod.yml` khi biến `MAIL_HOST` đã trỏ sang SMTP thật (hoặc giữ `mailpit` trong `profiles: ["dev-mail"]`). |
| **Gộp microservice dài hạn (11 -> 5–6 JVM)** | Xung đột bean, trùng Flyway migration version giữa các module, thay đổi route Gateway & CI/CD build pipeline | Mất thời gian regression test và dễ hỏng deploy nếu gộp vội | - Chỉ thực hiện theo từng cặp nhỏ (`evidence + assessment` hoặc `audit + notification`), tách schema DB hoặc tiền tố bảng rõ ràng, và giữ nguyên API path ở `api-gateway` để Frontend không bị ảnh hưởng. |

---

### Nguyên tắc triển khai an toàn (Canary / Rollback nhanh)
1. **Làm từng bước, đo trước – chỉnh sau:** Lưu ảnh chụp/giá trị RAM hiện tại của từng container (`docker stats --no-stream`) trước khi sửa, sau đó chỉ áp dụng **Bước 1** trước rồi theo dõi 24 giờ.
2. **Kiểm tra YAML strict trước khi deploy:** Luôn chạy kiểm tra duplicate key và syntax `docker-compose.prod.yml` (đã tích hợp sẵn ở job `validate-yaml` trong [ci.yml](file:///e:/rikkei-job-project/.github/workflows/ci.yml)).
3. **Chuẩn bị sẵn rollback:** Mọi thay đổi ở Bước 1 chỉ nằm trong `docker-compose.prod.yml`, nếu service nào bị OOM hoặc chậm bất thường có thể hoàn nguyên (`git revert`) trong dưới 2 phút.


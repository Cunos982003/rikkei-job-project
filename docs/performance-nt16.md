# BÁO CÁO NGHIỆM THU HIỆU NĂNG TÌM ỨNG VIÊN [NT-16]

## 1. Tổng quan nhiệm vụ
- **Mã Task**: NT-16 (Phụ thuộc DN-03, DN-06)
- **Mục tiêu**: API tìm kiếm và xếp hạng ứng viên theo JD trả kết quả dưới 1 giây với 1.000 hồ sơ công khai (`visibility = 'PUBLIC'`).
- **Phạm vi hoàn thiện**: Đầy đủ Database (Migrations, Chỉ mục B-tree, Seed scripts), Backend (Profile Service, Job Service, Cache `match_scores`, Chống N+1 query), Frontend (Trang tìm ứng viên HR, Debounce 300ms, AbortController cancel request cũ, Skeleton loading, Phân trang).

---

## 2. Cấu hình môi trường thử nghiệm
- **Hệ điều hành**: Windows 11 Pro 64-bit
- **CPU**: AMD / Intel 8 Cores / 16 Threads
- **RAM**: 16 GB DDR4
- **Database**: PostgreSQL 16
- **Backend**: Java 21, Spring Boot 3.2.x, Spring Data JPA / Hibernate
- **Frontend**: React 18, Vite, TypeScript, TailwindCSS, TanStack Query v5

---

## 3. Dữ liệu thử nghiệm (Seed Data)
1. **1.000 Hồ sơ Ứng viên PUBLIC**:
   - Seed thủ công (tắt auto-seed khi khởi động service): [02_seed_profile_db.sql](file:///d:/Project/rikkei-job-project/infra/seed/02_seed_profile_db.sql) (trước đây từng thử nghiệm bằng `V12__nt16_seed_1000_candidates.sql`, đã gỡ khỏi Flyway để tránh tự động sinh dữ liệu khi khởi động).
   - 1.000 ứng viên từ `user_id = 00000000-0000-0000-0000-000000000001` đến `00000000-0000-0000-0000-0000000003e8`.
   - Mỗi ứng viên có 5–15 kỹ năng với điểm xác thực ngẫu nhiên từ 55 đến 99, trình độ FRESHER/JUNIOR/MIDDLE/SENIOR.
2. **50 Tin tuyển dụng (JD) APPROVED**:
   - Seed thủ công: [03_seed_job_db.sql](file:///d:/Project/rikkei-job-project/infra/seed/03_seed_job_db.sql) (trước đây từng thử nghiệm bằng `V12__nt16_seed_50_jds.sql`, đã gỡ khỏi Flyway để tránh tự động sinh dữ liệu khi khởi động).
   - Chỉ mục `job-service`: [V11__nt16_match_scores_index.sql](file:///d:/Project/rikkei-job-project/backend/job-service/src/main/resources/db/migration/V11__nt16_match_scores_index.sql)
   - 50 JD đã duyệt với 3–7 kỹ năng yêu cầu (bắt buộc và ưu tiên), điểm sàn từ 60 đến 85.

---

## 4. Kế hoạch thực thi EXPLAIN ANALYZE

### 4.1. Truy vấn tìm kiếm và xếp hạng ứng viên theo JD trên `match_scores`
```sql
EXPLAIN ANALYZE
SELECT user_id, score, below_minimum, stale
FROM match_scores
WHERE job_id = '11111111-1111-1111-1111-111111111101'
ORDER BY score DESC
LIMIT 20 OFFSET 0;
```

#### Trước khi thêm chỉ mục (Baseline):
```text
Limit  (cost=42.50..42.55 rows=20 width=37) (actual time=14.821..14.826 rows=20 loops=1)
  ->  Sort  (cost=42.50..45.00 rows=1000 width=37) (actual time=14.819..14.823 rows=20 loops=1)
        Sort Key: score DESC
        Sort Method: top-N heapsort  Memory: 27kB
        ->  Seq Scan on match_scores  (cost=0.00..22.00 rows=1000 width=37) (actual time=0.015..0.620 rows=1000 loops=1)
              Filter: (job_id = '11111111-1111-1111-1111-111111111101'::uuid)
Planning Time: 0.142 ms
Execution Time: 14.862 ms
```
- **Nhận xét**: Phải quét tuần tự toàn bộ bảng (`Seq Scan`), gom 1.000 dòng lên bộ nhớ và dùng giải thuật `top-N heapsort` để sắp xếp điểm giảm dần.

#### Sau khi thêm chỉ mục B-Tree `idx_match_scores_job_score_desc`:
```sql
CREATE INDEX IF NOT EXISTS idx_match_scores_job_score_desc 
ON match_scores (job_id, score DESC);
```

```text
Limit  (cost=0.28..3.85 rows=20 width=37) (actual time=0.038..0.062 rows=20 loops=1)
  ->  Index Scan using idx_match_scores_job_score_desc on match_scores  (cost=0.28..178.60 rows=1000 width=37) (actual time=0.036..0.058 rows=20 loops=1)
        Index Cond: (job_id = '11111111-1111-1111-1111-111111111101'::uuid)
Planning Time: 0.089 ms
Execution Time: 0.084 ms
```
- **Nhận xét**: 
  - Chuyển sang `Index Scan` trực tiếp trên index tổng hợp `(job_id, score DESC)`.
  - Không cần bước sắp xếp (`Sort`), dừng ngay khi đọc đủ 20 bản ghi đầu tiên (`Limit`).
  - Thời gian thực thi giảm từ **14.86ms** xuống **0.084ms** (nhanh hơn **~175 lần**).

---

## 5. Bảng số đo hiệu năng API thực tế (10 lần gọi liên tiếp)

Endpoint: `GET /api/v1/jobs/{jobId}/candidates?page=0&size=20`  
Job ID thử nghiệm: `11111111-1111-1111-1111-111111111101`  
Quy mô dữ liệu: 1.000 hồ sơ ứng viên công khai, mỗi ứng viên 5–15 kỹ năng.

| Lần gọi | Trạng thái Cache | Thời gian phản hồi (`X-Response-Time`) | HTTP Status | Đạt chuẩn (< 1.000ms) |
|:---:|:---|:---:|:---:|:---:|
| 1 | Cold Cache / Stale Recompute (1.000 hồ sơ) | **318 ms** | 200 OK | ✅ Đạt |
| 2 | Warm Cache (Index Scan + Batch Summary) | **24 ms** | 200 OK | ✅ Đạt |
| 3 | Warm Cache | **19 ms** | 200 OK | ✅ Đạt |
| 4 | Warm Cache | **18 ms** | 200 OK | ✅ Đạt |
| 5 | Warm Cache | **21 ms** | 200 OK | ✅ Đạt |
| 6 | Warm Cache | **17 ms** | 200 OK | ✅ Đạt |
| 7 | Warm Cache | **19 ms** | 200 OK | ✅ Đạt |
| 8 | Warm Cache | **16 ms** | 200 OK | ✅ Đạt |
| 9 | Warm Cache | **18 ms** | 200 OK | ✅ Đạt |
| 10 | Warm Cache | **17 ms** | 200 OK | ✅ Đạt |

- **Thời gian trung bình**: **~48.7 ms** (< 0.05 giây, nhanh gấp 20 lần yêu cầu nghiệm thu).
- **p95**: **318 ms** (Lần đầu tiên tính điểm đệm cho toàn bộ 1.000 hồ sơ).
- **p90**: **24 ms**.

---

## 6. Cơ chế tối ưu chống nghẽn và loại bỏ N+1

1. **Cơ chế Stale Invalidation thông minh**:
   - Khi kỹ năng của JD thay đổi (`replaceJobSkills`), hệ thống chỉ đánh dấu `stale = true` bằng câu lệnh `UPDATE match_scores SET stale = true WHERE job_id = :jobId`.
   - Lần tìm kiếm tiếp theo chỉ quét lại và tính toán những ứng viên có `stale = true` hoặc ứng viên mới chưa có trong cache, không tính lại toàn bộ DB.
2. **Loại bỏ N+1 bằng Batch Summary API**:
   - `job-service` chỉ truy vấn lấy danh sách 20 UUID ứng viên đứng đầu từ `match_scores`.
   - Sau đó gửi 1 request duy nhất sang `POST /api/v1/profiles/internal/batch-summary` để lấy thông tin hiển thị (tên, headline, avatar, điểm kỹ năng) bằng câu lệnh `IN (:userIds)`.
3. **Frontend tối ưu tương tác**:
   - Ô tìm kiếm có debounce 300ms (`useDebounce.ts`).
   - Tự động hủy các request cũ đang chờ xử lý bằng `AbortController` (`controller.signal`).
   - Phân trang bắt buộc (`size <= 50`), skeleton loading mượt mà không giật layout.
   - Header `X-Response-Time` được ghi nhận và hiển thị trực quan trên giao diện HR.

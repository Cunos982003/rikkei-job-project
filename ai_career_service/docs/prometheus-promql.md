# Hướng dẫn PromQL cho AI Career Service (AI-01, AI-02, AI-03)

Endpoint metrics Prometheus: `GET /actuator/prometheus` (port `8090`, job `ai-career-service`).

---

## 1. AI-01: Metrics theo AI Provider & Fallback

Các provider được hỗ trợ: `openai`, `gemini`, `claude`, `mock`.

### Độ trễ p95 theo provider (giây)
```promql
histogram_quantile(0.95, sum(rate(ai_request_seconds_bucket[5m])) by (le, provider))
```

### Độ trễ trung bình theo provider (giây)
```promql
sum(rate(ai_request_seconds_sum[5m])) by (provider)
/ clamp_min(sum(rate(ai_request_seconds_count[5m])) by (provider), 1)
```

### Tỷ lệ fallback theo provider (0 -> 1; nhân 100 để ra %)
```promql
sum(rate(ai_fallback_total[5m])) by (provider)
/ clamp_min(sum(rate(ai_request_seconds_count[5m])) by (provider), 1)
```

### Số lỗi và timeout theo provider
```promql
sum(rate(ai_request_errors_total[5m])) by (provider, type)
```

### Tỷ lệ lỗi theo provider (gồm cả error & timeout)
```promql
sum(rate(ai_request_errors_total[5m])) by (provider)
/ clamp_min(sum(rate(ai_request_seconds_count[5m])) by (provider), 1)
```

---

## 2. AI-02: Metrics hội thoại & SSE

### Tổng số cuộc hội thoại theo loại (`buddy` | `interview_practice`)
```promql
sum by (type) (ai_conversation_total)
```

### Tốc độ tạo hội thoại mới theo loại (lượt/giây)
```promql
sum(rate(ai_conversation_total[5m])) by (type)
```

### Tỷ lệ ngắt kết nối SSE (`disconnect rate`)
```promql
sum(rate(ai_sse_stream_total{outcome="aborted"}[5m]))
/ clamp_min(sum(rate(ai_sse_stream_total[5m])), 1)
```

### Tỷ lệ ngắt kết nối SSE theo chế độ (`buddy` | `interview_practice`)
```promql
sum by (mode) (rate(ai_sse_stream_total{outcome="aborted"}[5m]))
/ clamp_min(sum by (mode) (rate(ai_sse_stream_total[5m])), 1)
```

### Kiểm tra nhanh khi test ngắn hạn (tổng tích lũy)
```promql
sum(ai_sse_stream_total{outcome="aborted"})
/ clamp_min(sum(ai_sse_stream_total{outcome="completed"}) + sum(ai_sse_stream_total{outcome="aborted"}), 1)
```

---

## 3. AI-03: Metrics Quota & Mức tiêu thụ AI

> Tất cả metric `ai_usage_total` không gắn label `userId`.

### Tổng lượt gọi AI thành công theo ngày
```promql
sum by (date) (ai_usage_total{unit="requests"})
```

### Tổng token tiêu thụ theo ngày (`tokens_in` + `tokens_out`)
```promql
sum by (date, unit) (ai_usage_total{unit=~"tokens_in|tokens_out"})
```

### Tổng số lần vượt hạn mức trả về HTTP `429`
```promql
sum(ai_quota_exceeded_total)
```

### Tốc độ chạm hạn mức `429` (lần/phút)
```promql
sum(rate(ai_quota_exceeded_total[5m])) * 60
```

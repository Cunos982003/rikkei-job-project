package com.example.recruitment_service.metrics;

import com.example.recruitment_service.enums.OfferStatus;
import com.example.recruitment_service.repository.OfferRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/**
 * REC-03: Metrics và logging vòng đời Offer (UT-07).
 * - Counter offer_total{status=sent|accepted|rejected|expired}
 * - Gauge offer_pending_count (số offer đang chờ phản hồi - SENT trong DB)
 * - Log mỗi lần đổi trạng thái chỉ ghi ID (không ghi PII/lương/lý do).
 */
@Service
public class OfferMetricsService {

    private static final Logger log = LoggerFactory.getLogger(OfferMetricsService.class);

    public static final String METRIC_OFFER_TOTAL = "offer_total";
    public static final String METRIC_OFFER_PENDING_COUNT = "offer_pending_count";

    public static final String STATUS_SENT = "sent";
    public static final String STATUS_ACCEPTED = "accepted";
    public static final String STATUS_REJECTED = "rejected";
    public static final String STATUS_EXPIRED = "expired";

    private final Map<OfferStatus, Counter> statusCounters = new EnumMap<>(OfferStatus.class);
    private final OfferRepository offerRepository;

    public OfferMetricsService(MeterRegistry meterRegistry, OfferRepository offerRepository) {
        this.offerRepository = offerRepository;

        registerCounter(meterRegistry, OfferStatus.SENT, STATUS_SENT);
        registerCounter(meterRegistry, OfferStatus.ACCEPTED, STATUS_ACCEPTED);
        registerCounter(meterRegistry, OfferStatus.DECLINED, STATUS_REJECTED);
        registerCounter(meterRegistry, OfferStatus.EXPIRED, STATUS_EXPIRED);

        Gauge.builder(METRIC_OFFER_PENDING_COUNT, this, OfferMetricsService::countPendingOffers)
                .description("Current number of offers awaiting candidate response (SENT)")
                .register(meterRegistry);
    }

    private void registerCounter(MeterRegistry meterRegistry, OfferStatus status, String tagValue) {
        Counter counter = Counter.builder(METRIC_OFFER_TOTAL)
                .description("Total offer lifecycle transitions by status")
                .tag("status", tagValue)
                .register(meterRegistry);
        statusCounters.put(status, counter);
    }

    public void recordStatusTransition(UUID offerId, UUID recruitmentId, OfferStatus fromStatus, OfferStatus toStatus) {
        if (toStatus == null) {
            return;
        }
        Counter counter = statusCounters.get(toStatus);
        if (counter != null) {
            counter.increment();
        }
        String traceId = MDC.get("traceId");
        log.info(
                "Offer status changed: offerId={}, recruitmentId={}, fromStatus={}, toStatus={}, traceId={}",
                offerId,
                recruitmentId,
                fromStatus != null ? toTagValue(fromStatus) : "none",
                toTagValue(toStatus),
                StringUtils.hasText(traceId) ? traceId : "-");
    }

    public double countPendingOffers() {
        try {
            return offerRepository != null ? offerRepository.countByStatus(OfferStatus.SENT) : 0.0;
        } catch (Exception ex) {
            log.warn("Failed to query pending offer count for gauge: {}", ex.getMessage());
            return 0.0;
        }
    }

    public static String toTagValue(OfferStatus status) {
        return switch (status) {
            case SENT -> STATUS_SENT;
            case ACCEPTED -> STATUS_ACCEPTED;
            case DECLINED -> STATUS_REJECTED;
            case EXPIRED -> STATUS_EXPIRED;
        };
    }
}

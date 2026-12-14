package com.example.recruitment_service.service;

import com.example.recruitment_service.metrics.SchedulerMetrics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class OfferExpirationScheduler {
    private static final Logger log = LoggerFactory.getLogger(OfferExpirationScheduler.class);

    private final OfferService offerService;
    private SchedulerMetrics schedulerMetrics;

    @Value("${app.offer.expiration-cron:0 0 * * * *}")
    private String expirationCron = "0 0 * * * *";

    public OfferExpirationScheduler(OfferService offerService) {
        this.offerService = offerService;
    }

    @Autowired(required = false)
    public void setSchedulerMetrics(SchedulerMetrics schedulerMetrics) {
        this.schedulerMetrics = schedulerMetrics;
    }

    @Scheduled(cron = "${app.offer.expiration-cron:0 0 * * * *}")
    public void expireOffersHourly() {
        if (schedulerMetrics != null) {
            schedulerMetrics.runGuarded(SchedulerMetrics.SchedulerName.OFFER_EXPIRATION, expirationCron, this::executeExpiration);
        } else {
            executeExpiration();
        }
    }

    private int executeExpiration() {
        int expiredCount = offerService.expireOverdueOffers();
        if (expiredCount > 0) {
            log.info("Expired {} overdue offer(s) and marked their applications REJECTED", expiredCount);
        }
        return expiredCount;
    }
}

package com.example.authservice.service;

import com.example.authservice.entity.UsedSsoTicket;
import com.example.authservice.exception.ErrorCode;
import com.example.authservice.exception.SsoException;
import com.example.authservice.repository.UsedSsoTicketRepository;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Commits single-use SSO ticket consumption in an independent REQUIRES_NEW
 * transaction so downstream business rejections (e.g. locked account or email
 * conflict) cannot roll back the consumed ticket record and allow replay.
 */
@Service
public class SsoTicketConsumptionService {

    private static final Logger log = LoggerFactory.getLogger(SsoTicketConsumptionService.class);

    private final UsedSsoTicketRepository usedSsoTicketRepository;

    public SsoTicketConsumptionService(UsedSsoTicketRepository usedSsoTicketRepository) {
        this.usedSsoTicketRepository = usedSsoTicketRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void consumeTicket(String ticket, Instant now) {
        try {
            usedSsoTicketRepository.saveAndFlush(new UsedSsoTicket(ticket, now));
        } catch (DataIntegrityViolationException ex) {
            log.warn("Security audit: SSO ticket replay prevented in concurrent request. traceId={}",
                    MDC.get("traceId"));
            throw new SsoException(ErrorCode.TICKET_ALREADY_USED, "Vé SSO đã được sử dụng");
        }
    }
}

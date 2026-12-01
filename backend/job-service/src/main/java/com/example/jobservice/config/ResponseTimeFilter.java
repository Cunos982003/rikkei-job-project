package com.example.jobservice.config;

import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ResponseTimeFilter implements Filter {

    private static final Logger log = LoggerFactory.getLogger(ResponseTimeFilter.class);

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        long startTime = System.currentTimeMillis();
        try {
            chain.doFilter(request, response);
        } finally {
            long duration = System.currentTimeMillis() - startTime;
            if (response instanceof HttpServletResponse httpResponse) {
                if (!httpResponse.isCommitted() && !httpResponse.containsHeader("X-Response-Time")) {
                    httpResponse.setHeader("X-Response-Time", duration + "ms");
                }
            }
            if (request instanceof HttpServletRequest httpRequest) {
                if (duration > 1000) {
                    log.warn("[PERF_ALERT] Slow request: {} {} took {}ms (exceeded 1000ms threshold)",
                            httpRequest.getMethod(), httpRequest.getRequestURI(), duration);
                }
            }
        }
    }
}

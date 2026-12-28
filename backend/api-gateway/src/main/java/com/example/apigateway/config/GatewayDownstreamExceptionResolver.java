package com.example.apigateway.config;

import com.example.apigateway.security.GatewayError;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.EOFException;
import java.io.IOException;
import java.net.ConnectException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.nio.channels.ClosedChannelException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;

/**
 * Translates transient downstream I/O and connection failures (e.g. notification-service restart
 * during SSE /notifications/stream connect) into clean 503 JSON responses without noisy ERROR stacktraces.
 */
@Component
public class GatewayDownstreamExceptionResolver implements HandlerExceptionResolver, Ordered {

    private static final Logger log = LoggerFactory.getLogger(GatewayDownstreamExceptionResolver.class);

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    @Override
    public ModelAndView resolveException(
            HttpServletRequest request,
            HttpServletResponse response,
            Object handler,
            Exception ex) {
        if (!isDownstreamIoFailure(ex)) {
            return null;
        }

        String method = request != null ? request.getMethod() : "?";
        String path = request != null ? request.getRequestURI() : "?";

        if (response.isCommitted()) {
            log.debug("Downstream stream closed after response committed for {} {}: {}",
                    method, path, summarizeCause(ex));
            return new ModelAndView();
        }

        log.warn("Downstream service unavailable for {} {}: {}", method, path, summarizeCause(ex));
        try {
            GatewayError.write(
                    response,
                    HttpStatus.SERVICE_UNAVAILABLE.value(),
                    "Dịch vụ đích tạm thời chưa sẵn sàng, vui lòng thử lại sau");
        } catch (IOException writeEx) {
            log.debug("Client closed connection before 503 response could be written for {} {}: {}",
                    method, path, writeEx.getMessage());
        }
        return new ModelAndView();
    }

    static boolean isDownstreamIoFailure(Throwable ex) {
        Throwable current = ex;
        int depth = 0;
        while (current != null && depth++ < 12) {
            if (current instanceof ResourceAccessException
                    || current instanceof ClosedChannelException
                    || current instanceof ConnectException
                    || current instanceof HttpConnectTimeoutException
                    || current instanceof HttpTimeoutException
                    || current instanceof EOFException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private static String summarizeCause(Throwable ex) {
        Throwable root = ex;
        int depth = 0;
        while (root.getCause() != null && root.getCause() != root && depth++ < 12) {
            root = root.getCause();
        }
        String msg = root.getMessage();
        return msg != null && !msg.isBlank()
                ? root.getClass().getSimpleName() + ": " + msg
                : root.getClass().getSimpleName();
    }
}

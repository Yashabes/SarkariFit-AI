package com.sarkarifit.auth.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sarkarifit.common.exception.ApiErrorCode;
import com.sarkarifit.common.web.CorrelationIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;

/**
 * Serializes RFC 9457 Problem Details responses directly from Spring Security filters and handlers.
 */
@Component
public class ProblemDetailResponseWriter {

    private static final String ERROR_TYPE_PREFIX = "urn:sarkarifit:error:";

    private final ObjectMapper objectMapper;
    private final Clock clock;

    public ProblemDetailResponseWriter(ObjectMapper objectMapper, Clock clock) {
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public void write(
            HttpServletRequest request,
            HttpServletResponse response,
            HttpStatus status,
            ApiErrorCode errorCode,
            String title,
            String detail) throws IOException {

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create(ERROR_TYPE_PREFIX + errorCode.code().toLowerCase(Locale.ROOT)));
        problem.setTitle(title);
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("errorCode", errorCode.code());
        problem.setProperty("timestamp", Instant.now(clock).toString());

        String requestId = MDC.get(CorrelationIdFilter.MDC_KEY);
        if (requestId != null && !requestId.isBlank()) {
            problem.setProperty("requestId", requestId);
        }

        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        objectMapper.writeValue(response.getWriter(), problem);
    }
}

package com.sarkarifit.auth.security;

import com.sarkarifit.common.exception.ApiErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.stereotype.Component;

/**
 * Returns RFC 9457 403 Forbidden responses for RBAC denials and missing/invalid CSRF tokens.
 */
@Component
public class RestAccessDeniedHandler implements AccessDeniedHandler {

    private final ProblemDetailResponseWriter responseWriter;

    public RestAccessDeniedHandler(ProblemDetailResponseWriter responseWriter) {
        this.responseWriter = responseWriter;
    }

    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException accessDeniedException) throws IOException {

        String detail = (accessDeniedException instanceof CsrfException)
                ? "Invalid or missing CSRF token."
                : "You do not have permission to perform this action.";

        responseWriter.write(
                request,
                response,
                HttpStatus.FORBIDDEN,
                ApiErrorCode.FORBIDDEN,
                "Forbidden",
                detail);
    }
}

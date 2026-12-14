package vn.nitrogen.platform.security;

import java.net.URI;
import java.util.Locale;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import vn.nitrogen.common.error.ErrorCode;

/**
 * Exception của Spring Security ném ra bên trong controller ⇒ 401/403 ProblemDetail.
 *
 * <p>{@code @PreAuthorize} (qua annotation endpoint) chạy trong lời gọi controller, nên
 * {@code AuthorizationDeniedException} đi qua {@code @RestControllerAdvice} trước khi tới
 * {@code ExceptionTranslationFilter}. Không có handler này, {@code GlobalExceptionHandler}
 * của nitrogen-common bắt nó bằng handler {@code Exception} chung và trả 500.
 *
 * <p>Cùng định dạng với {@code GlobalExceptionHandler}: {@code type} + {@code errorCode}.
 * Không ghi message của exception ra response hay log vì có thể chứa chi tiết token.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SecurityExceptionHandler {

    private static final String PROBLEM_BASE = "https://docs.nitrogen.vn/errors/";

    /** Gồm cả {@code AuthorizationDeniedException} của method security. */
    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail accessDenied(AccessDeniedException ex) {
        return problem(ErrorCode.ACCESS_DENIED, "Access denied.");
    }

    @ExceptionHandler(AuthenticationException.class)
    public ProblemDetail unauthenticated(AuthenticationException ex) {
        return problem(ErrorCode.UNAUTHENTICATED, "Authentication is required.");
    }

    private static ProblemDetail problem(ErrorCode code, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(code.status(), detail);
        problem.setType(URI.create(PROBLEM_BASE + code.name().toLowerCase(Locale.ROOT)));
        problem.setProperty("errorCode", code.name());
        return problem;
    }
}

package vn.nitrogen.platform.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.web.AuthenticationEntryPoint;
import tools.jackson.databind.json.JsonMapper;
import vn.nitrogen.common.error.ErrorCode;

/**
 * Lỗi xác thực ở tầng filter ⇒ ProblemDetail, cùng định dạng với {@code GlobalExceptionHandler}.
 *
 * <ul>
 *   <li>Phụ thuộc lỗi (không tra được tài khoản, không tải được JWKS) ⇒ 503
 *       {@code SERVICE_UNAVAILABLE}: client không nên coi token là sai.</li>
 *   <li>Còn lại ⇒ 401 {@code UNAUTHENTICATED}, giữ {@code WWW-Authenticate} của
 *       {@link BearerTokenAuthenticationEntryPoint}.</li>
 * </ul>
 * Body không chứa message của exception vì có thể mang chi tiết token.
 */
final class ProblemAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private static final String PROBLEM_BASE = "https://docs.nitrogen.vn/errors/";

    private final BearerTokenAuthenticationEntryPoint bearer = new BearerTokenAuthenticationEntryPoint();
    private final JsonMapper json = JsonMapper.builder().build();

    @Override
    public void commence(
            HttpServletRequest request, HttpServletResponse response, AuthenticationException failure)
            throws IOException {
        if (failure instanceof AccountResolutionUnavailableException
                || failure instanceof AuthenticationServiceException) {
            write(response, ErrorCode.SERVICE_UNAVAILABLE, "The service is temporarily unavailable.");
            return;
        }
        bearer.commence(request, response, failure);
        write(response, ErrorCode.UNAUTHENTICATED, "Authentication is required.");
    }

    private void write(HttpServletResponse response, ErrorCode code, String detail) throws IOException {
        HttpStatus status = code.status();
        Map<String, Object> problem = new LinkedHashMap<>();
        problem.put("type", PROBLEM_BASE + code.name().toLowerCase(Locale.ROOT));
        problem.put("title", status.getReasonPhrase());
        problem.put("status", status.value());
        problem.put("detail", detail);
        problem.put("errorCode", code.name());

        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(json.writeValueAsString(problem));
    }
}

package vn.nitrogen.platform.security;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationEntryPointFailureHandler;

import java.util.Arrays;

/**
 * Filter chain dùng chung cho cả bốn service.
 *
 * <p>API stateless, không session, không CSRF; mở actuator probe và OpenAPI, mọi URL
 * còn lại phải có access token hợp lệ. Phân quyền theo role nằm ở annotation endpoint
 * ({@code vn.nitrogen.platform.security.access}) qua {@link EnableMethodSecurity}, theo
 * chủ sở hữu nằm ở {@code AccessPolicy} trong service.
 *
 * <p>Phần khác nhau giữa các service nằm ở cấu hình:
 * <ul>
 *   <li>{@code nitrogen.security.public-post-endpoints} — endpoint POST mở cho
 *       anonymous; chỉ learner khai báo (đăng ký, xác minh email). Method tương ứng
 *       gắn {@code @PublicEndpoint}.</li>
 *   <li>{@code nitrogen.security.jwt.*} — khi có {@code issuer-uri},
 *       {@link JwtDecoderConfig} tạo {@link JwtDecoder} và filter chain bật JWT
 *       resource server với {@link NitrogenJwtAuthenticationConverter}. Token sai trả
 *       401 {@code invalid_token}; không tra được trạng thái tài khoản trả 503. Không có
 *       issuer (local, test) thì mọi URL cần đăng nhập trả 401.</li>
 * </ul>
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    /** Endpoint POST mở cho anonymous — với learner, chính chúng là cách để có tài khoản. */
    private final String[] publicPostEndpoints;

    public SecurityConfig(@Value("${nitrogen.security.public-post-endpoints:}") String[] publicPostEndpoints) {
        this.publicPostEndpoints = Arrays.stream(publicPostEndpoints)
                .map(String::strip)
                .filter(endpoint -> !endpoint.isEmpty())
                .toArray(String[]::new);
    }

    /**
     * Hash có tiền tố thuật toán ({@code {bcrypt}...}) để sau này đổi thuật toán
     * mà hash cũ vẫn kiểm được.
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    /**
     * java:S4502 — CSRF tắt cho toàn bộ API: stateless, xác thực bằng header
     * {@code Authorization: Bearer}, không có cookie hay session nào để trình duyệt tự
     * gửi kèm, nên không có gì để giả mạo. Giữ CSRF thì POST kèm bearer hợp lệ bị 403 và
     * POST ẩn danh nhận 403 thay vì 401. Nếu sau này có xác thực bằng cookie (BFF,
     * session) thì phải bật lại CSRF cho đường đó.
     */
    @SuppressWarnings("java:S4502")
    @Bean
    public SecurityFilterChain filterChain(
            HttpSecurity http,
            ObjectProvider<JwtDecoder> jwtDecoder,
            ObjectProvider<NitrogenJwtAuthenticationConverter> converter)
            throws Exception {
        AuthenticationEntryPoint entryPoint = new ProblemAuthenticationEntryPoint();
        if (jwtDecoder.getIfAvailable() != null) {
            http.oauth2ResourceServer(resourceServer -> resourceServer
                    .jwt(jwt -> jwt.jwtAuthenticationConverter(converter.getObject()))
                    .authenticationEntryPoint(entryPoint)
                    .withObjectPostProcessor(reportDependencyFailuresTo(entryPoint)));
        }
        if (publicPostEndpoints.length > 0) {
            http.authorizeHttpRequests(auth -> auth
                    .requestMatchers(HttpMethod.POST, publicPostEndpoints).permitAll());
        }
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET,
                                "/actuator/health",
                                "/actuator/health/**",
                                "/actuator/info",
                                "/actuator/prometheus").permitAll()
                        .requestMatchers(
                                "/v3/api-docs",
                                "/v3/api-docs/**",
                                "/swagger-ui.html",
                                "/swagger-ui/**").permitAll()
                        .anyRequest().authenticated())
                // Không có credential ⇒ 401, không phải 403. Mặc định của Spring
                // Security trả 403 cho anonymous, khiến client không phân biệt được
                // "chưa đăng nhập" với "đăng nhập rồi nhưng không đủ quyền".
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(entryPoint))
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .build();
    }

    /**
     * Không tải được JWKS thì Spring Security ném {@code AuthenticationServiceException}, và mặc
     * định ném tiếp ra ngoài filter thành 500. Giao cho entry point để trả 503.
     */
    private static ObjectPostProcessor<BearerTokenAuthenticationFilter> reportDependencyFailuresTo(
            AuthenticationEntryPoint entryPoint) {
        return new ObjectPostProcessor<>() {
            @Override
            public <O extends BearerTokenAuthenticationFilter> O postProcess(O filter) {
                var failureHandler = new AuthenticationEntryPointFailureHandler(entryPoint);
                failureHandler.setRethrowAuthenticationServiceException(false);
                filter.setAuthenticationFailureHandler(failureHandler);
                return filter;
            }
        };
    }
}

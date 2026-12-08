package vn.nitrogen.platform.security;

import java.util.Arrays;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

/**
 * Filter chain tối thiểu để app bootstrap được.
 *
 * <p>Phạm vi hiện tại: stateless API, không dùng cookie session, giữ CSRF mặc
 * định của Spring Security, mở actuator probe và OpenAPI, chặn phần còn lại.
 *
 * <p>Dùng chung cho cả bốn service. Phần khác nhau giữa các service nằm ở cấu hình:
 * <ul>
 *   <li>{@code nitrogen.security.public-post-endpoints} — endpoint POST mở cho
 *       anonymous; chỉ identity-service khai báo (đăng ký, xác minh email).</li>
 *   <li>JWT resource server bật khi có {@link JwtDecoder}, tức khi service được cấu
 *       hình {@code spring.security.oauth2.resourceserver.jwt.issuer-uri} hoặc
 *       {@code jwk-set-uri}. Practice/Learning/Authoring lấy user id từ claim
 *       {@code sub} thay vì gọi Identity (ADR 0004).</li>
 * </ul>
 *
 * <p>TODO: Identity chưa phát access token; ma trận quyền theo role và chính sách
 * exam integrity — sẽ bổ sung ở PR security.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    /** Endpoint POST mở cho anonymous — với Identity, chính chúng là cách để có credential. */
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

    /*
     * java:S4502 — CSRF chỉ bị bỏ cho publicPostEndpoints: request anonymous,
     * API stateless, không có session/cookie xác thực nào để trình duyệt tự gửi
     * kèm, nên không có gì để giả mạo. Mọi endpoint khác vẫn giữ CSRF mặc định.
     */
    @SuppressWarnings("java:S4502")
    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, ObjectProvider<JwtDecoder> jwtDecoder)
            throws Exception {
        if (jwtDecoder.getIfAvailable() != null) {
            http.oauth2ResourceServer(resourceServer -> resourceServer.jwt(jwt -> { }));
        }
        if (publicPostEndpoints.length > 0) {
            http.authorizeHttpRequests(auth -> auth
                            .requestMatchers(HttpMethod.POST, publicPostEndpoints).permitAll())
                    // Endpoint công khai không có session hay cookie nào để CSRF lợi dụng;
                    // client chưa đăng nhập cũng không có cách lấy CSRF token.
                    .csrf(csrf -> csrf.ignoringRequestMatchers(publicPostEndpoints));
        }
        return http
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
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .build();
    }
}

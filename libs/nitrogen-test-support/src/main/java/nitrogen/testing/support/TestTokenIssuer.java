package nitrogen.testing.support;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.math.BigInteger;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.json.JsonMapper;

/**
 * Issuer giả cho test: ký JWT và công bố JWKS qua HTTP thật, đổi được bộ khoá và mô phỏng được
 * lúc Keycloak không phản hồi. Chỉ dùng JDK để tự tạo được cả token sai chuẩn.
 */
public final class TestTokenIssuer implements AutoCloseable {

    public static final String ISSUER = "https://sso.example.test/realms/nitrogen";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Base64.Encoder BASE64 = Base64.getUrlEncoder().withoutPadding();

    private final HttpServer server;
    private volatile List<Key> published = List.of();
    private volatile boolean available = true;

    public TestTokenIssuer() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException ex) {
            throw new IllegalStateException("Không mở được JWKS server cho test", ex);
        }
        server.createContext("/certs", exchange -> {
            try (exchange) {
                if (!available) {
                    exchange.sendResponseHeaders(503, -1);
                    return;
                }
                byte[] body = JSON.writeValueAsBytes(
                        Map.of("keys", published.stream().map(Key::toJwk).toList()));
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.start();
    }

    public String jwkSetUri() {
        return "http://" + server.getAddress().getAddress().getHostAddress()
                + ":" + server.getAddress().getPort() + "/certs";
    }

    /** Thay toàn bộ khoá đang công bố. */
    public void publish(Key... keys) {
        published = List.copyOf(Arrays.asList(keys));
    }

    public void available(boolean value) {
        available = value;
    }

    @Override
    public void close() {
        server.stop(0);
    }

    /** Cặp khoá RSA kèm {@code kid}. */
    public record Key(String kid, KeyPair pair) {

        public static Key generate() {
            return withKid(UUID.randomUUID().toString());
        }

        public static Key withKid(String kid) {
            try {
                KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
                generator.initialize(2048);
                return new Key(kid, generator.generateKeyPair());
            } catch (GeneralSecurityException ex) {
                throw new IllegalStateException(ex);
            }
        }

        public String sign(Map<String, Object> claims) {
            String content = encode(Map.of("alg", "RS256", "typ", "JWT", "kid", kid)) + "." + encode(claims);
            try {
                Signature signature = Signature.getInstance("SHA256withRSA");
                signature.initSign(pair.getPrivate());
                signature.update(content.getBytes(StandardCharsets.US_ASCII));
                return content + "." + BASE64.encodeToString(signature.sign());
            } catch (GeneralSecurityException ex) {
                throw new IllegalStateException(ex);
            }
        }

        private Map<String, Object> toJwk() {
            RSAPublicKey key = (RSAPublicKey) pair.getPublic();
            return Map.of("kty", "RSA", "use", "sig", "alg", "RS256", "kid", kid,
                    "n", unsigned(key.getModulus()), "e", unsigned(key.getPublicExponent()));
        }

        private static String unsigned(BigInteger value) {
            byte[] bytes = value.toByteArray();
            int from = bytes[0] == 0 ? 1 : 0;
            return BASE64.encodeToString(Arrays.copyOfRange(bytes, from, bytes.length));
        }
    }

    /** Token {@code alg=none}, không có chữ ký. */
    public static String unsigned(Map<String, Object> claims) {
        return encode(Map.of("alg", "none", "typ", "JWT")) + "." + encode(claims) + ".";
    }

    private static String encode(Map<String, Object> value) {
        return BASE64.encodeToString(JSON.writeValueAsBytes(value));
    }
}

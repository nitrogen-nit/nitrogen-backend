package nitrogen.testing.support;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.web.util.UriComponentsBuilder;

/** API nội bộ của learner và token endpoint của Keycloak, qua HTTP thật. */
public final class FakeLearner {

    private static final String TOKEN = "service-token";

    private final HttpServer server;
    private final Map<String, String> accounts = new ConcurrentHashMap<>();
    private final Map<String, AtomicInteger> lookups = new ConcurrentHashMap<>();
    private volatile String listed = "";
    private volatile String tokenClient;
    private volatile boolean available = true;

    public FakeLearner() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        server.createContext("/token", exchange -> {
            tokenClient = exchange.getRequestHeaders().getFirst("Authorization");
            respond(exchange, 200, "{\"access_token\":\"" + TOKEN + "\",\"token_type\":\"Bearer\",\"expires_in\":300}");
        });
        server.createContext("/internal/v1/accounts/lookup", this::lookup);
        server.createContext("/internal/v1/accounts", exchange -> {
            if (authorized(exchange)) {
                respond(exchange, 200, "{\"items\":[" + listed + "],\"nextCursor\":null}");
            }
        });
        server.start();
    }

    public String baseUrl() {
        return "http://" + server.getAddress().getAddress().getHostAddress() + ":" + server.getAddress().getPort();
    }

    public void available(boolean value) {
        available = value;
    }

    /** Tài khoản trả về khi tra cứu theo subject. */
    public void account(String issuer, String subject, UUID userId, String status, long version) {
        accounts.put(subject, state(issuer, subject, userId, status, version));
    }

    /** Tài khoản duy nhất trong danh sách backfill. */
    public void listed(String issuer, String subject, UUID userId) {
        listed = state(issuer, subject, userId, "ACTIVE", 0);
    }

    public int lookups(String subject) {
        return lookups.getOrDefault(subject, new AtomicInteger()).get();
    }

    /** Header {@code Authorization} của lần xin token gần nhất. */
    public String tokenClient() {
        return tokenClient;
    }

    private void lookup(HttpExchange exchange) throws IOException {
        if (!authorized(exchange)) {
            return;
        }
        String subject = UriComponentsBuilder.fromUri(exchange.getRequestURI()).build()
                .getQueryParams().getFirst("subject");
        lookups.computeIfAbsent(subject, key -> new AtomicInteger()).incrementAndGet();
        String state = accounts.get(subject);
        respond(exchange, state == null ? 404 : 200, state == null ? "{\"errorCode\":\"ACCOUNT_NOT_FOUND\"}" : state);
    }

    private boolean authorized(HttpExchange exchange) throws IOException {
        if (!available) {
            respond(exchange, 503, "{}");
            return false;
        }
        if (!("Bearer " + TOKEN).equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
            respond(exchange, 401, "{}");
            return false;
        }
        return true;
    }

    private static String state(String issuer, String subject, UUID userId, String status, long version) {
        return """
                {"userId":"%s","issuer":"%s","subject":"%s","status":"%s","version":%d}
                """.formatted(userId, issuer, subject, status, version);
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type",
                status == 200 ? "application/json" : "application/problem+json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (var out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}

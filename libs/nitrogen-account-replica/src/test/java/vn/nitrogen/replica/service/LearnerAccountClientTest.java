package vn.nitrogen.replica.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import vn.nitrogen.replica.domain.KnownUser;

/** Client thật nói chuyện HTTP với một server giả đóng cả vai Keycloak lẫn learner. */
@Tag("unit")
class LearnerAccountClientTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID CURSOR = UUID.randomUUID();
    private static final String STATE = """
            {"userId":"%s","issuer":"https://issuer.test","subject":"a+b/c","status":"LOCKED","version":7}
            """.formatted(USER_ID);

    private final AtomicInteger tokenRequests = new AtomicInteger();
    private final List<String> requests = new CopyOnWriteArrayList<>();
    private volatile String tokenForm;
    private volatile int tokenStatus = 200;
    private volatile int status = 200;
    private volatile String body = STATE;
    private volatile long delayMillis;
    private HttpServer server;
    private LearnerAccountClient client;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/token", exchange -> {
            tokenRequests.incrementAndGet();
            tokenForm = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            respond(exchange, tokenStatus, tokenStatus == 200
                    ? "{\"access_token\":\"service-token\",\"token_type\":\"Bearer\",\"expires_in\":300}"
                    : "{\"error\":\"invalid_client\"}");
        });
        server.createContext("/internal/v1/accounts", exchange -> {
            requests.add(exchange.getRequestURI().getRawPath() + "?" + exchange.getRequestURI().getQuery()
                    + " " + exchange.getRequestHeaders().getFirst("Authorization"));
            sleep(delayMillis);
            respond(exchange, status, body);
        });
        server.start();
        String base = "http://localhost:" + server.getAddress().getPort();
        client = new LearnerAccountClient(new LearnerProperties(base, base + "/token", "delivery-service",
                "secret", Duration.ofMillis(500), Duration.ofMillis(500)));
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void looksUpWithServiceTokenAndReusesIt() {
        Instant before = Instant.now();

        KnownUser user = client.lookup("https://issuer.test", "a+b/c").orElseThrow();
        client.lookup("https://issuer.test", "a+b/c");

        assertThat(user.userId()).isEqualTo(USER_ID);
        assertThat(user.status()).isEqualTo("LOCKED");
        assertThat(user.sourceVersion()).isEqualTo(7);
        assertThat(user.verifiedAt()).isBetween(before, Instant.now());
        assertThat(requests).hasSize(2).allMatch(request -> request.equals(
                "/internal/v1/accounts/lookup?issuer=https://issuer.test&subject=a+b/c Bearer service-token"));
        assertThat(tokenRequests).hasValue(1);
        assertThat(tokenForm).contains("grant_type=client_credentials").contains("scope=accounts%3Aread");
    }

    @Test
    void onlyAccountNotFoundMeansTheAccountDoesNotExist() {
        status = 404;
        body = "{\"errorCode\":\"ACCOUNT_NOT_FOUND\"}";
        assertThat(client.lookup("i", "s")).isEmpty();

        body = "{\"errorCode\":\"NOT_FOUND\"}";
        assertUnavailable();
    }

    @Test
    void failuresAreUnavailable() {
        for (int failure : new int[] {401, 403, 500, 503}) {
            status = failure;
            assertUnavailable();
        }
        status = 200;
        body = "{\"userId\":\"" + USER_ID + "\"}";
        assertUnavailable();
        body = "not json";
        assertUnavailable();
    }

    @Test
    void slowLearnerIsUnavailable() {
        delayMillis = 1_500;
        assertUnavailable();
    }

    @Test
    void rejectedCredentialsAreUnavailable() {
        tokenStatus = 401;
        assertUnavailable();
        assertThat(requests).isEmpty();
    }

    @Test
    void revokedTokenIsReplacedOnTheNextCall() {
        status = 401;
        assertUnavailable();
        status = 200;

        assertThat(client.lookup("i", "s")).isPresent();
        assertThat(tokenRequests).hasValue(2);
    }

    @Test
    void readsPages() {
        body = "{\"items\":[" + STATE + "],\"nextCursor\":\"" + CURSOR + "\"}";
        LearnerAccountClient.Page first = client.page(null, 500);
        body = "{\"items\":[],\"nextCursor\":null}";
        LearnerAccountClient.Page last = client.page(first.nextCursor(), 500);

        assertThat(first.users()).extracting(KnownUser::userId).containsExactly(USER_ID);
        assertThat(last.users()).isEmpty();
        assertThat(last.nextCursor()).isNull();
        assertThat(requests.getLast()).contains("limit=500").contains("after=" + CURSOR);
    }

    private void assertUnavailable() {
        assertThatThrownBy(() -> client.lookup("i", "s")).isInstanceOf(LearnerUnavailableException.class);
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

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}

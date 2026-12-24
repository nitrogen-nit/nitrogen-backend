package vn.nitrogen.identity.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/** Phần Admin API mà learner dùng, qua HTTP thật và có trạng thái. */
final class FakeKeycloak {

    private static final Set<String> ROLES = Set.of("STUDENT", "TEACHER", "ADMIN");
    private static final ObjectMapper JSON = new ObjectMapper();

    private final HttpServer server;
    private final Map<String, Set<String>> roles = new ConcurrentHashMap<>();
    private final Map<String, Boolean> enabled = new ConcurrentHashMap<>();
    /** Các lệnh ghi đã nhận, ví dụ {@code "disable a"}. */
    final List<String> writes = new CopyOnWriteArrayList<>();
    /** Role đến từ group: gỡ mapping trực tiếp không làm mất. */
    final Set<String> inherited = ConcurrentHashMap.newKeySet();
    volatile boolean available;
    /** Áp dụng lệnh ghi role rồi trả lỗi, như khi mất response. */
    volatile boolean loseRoleResponse;
    /** Lệnh ghi role kế tiếp làm Keycloak ngừng trả lời. */
    volatile boolean goDownOnRoleWrite;
    volatile Runnable beforeStatusWrite;
    volatile Runnable beforeAnyReply;

    FakeKeycloak() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/token", exchange ->
                respond(exchange, 200, Map.of("access_token", "t", "token_type", "Bearer", "expires_in", 300)));
        server.createContext("/users/", this::user);
        server.start();
    }

    String url() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    void reset() {
        roles.clear();
        enabled.clear();
        writes.clear();
        inherited.clear();
        available = true;
        loseRoleResponse = false;
        goDownOnRoleWrite = false;
        beforeStatusWrite = null;
        beforeAnyReply = null;
    }

    void add(String subject, String... granted) {
        Set<String> set = ConcurrentHashMap.newKeySet();
        set.addAll(List.of(granted));
        roles.put(subject, set);
        enabled.put(subject, true);
    }

    void delete(String subject) {
        roles.remove(subject);
        enabled.remove(subject);
    }

    Set<String> roles(String subject) {
        return roles.get(subject);
    }

    boolean enabled(String subject) {
        return enabled.get(subject);
    }

    private void user(HttpExchange exchange) throws IOException {
        String[] path = exchange.getRequestURI().getPath().split("/", 4);
        String subject = path[2];
        String action = path.length > 3 ? path[3] : "";
        byte[] body = exchange.getRequestBody().readAllBytes();
        if (beforeAnyReply != null) {
            beforeAnyReply.run();
        }
        if (!available) {
            respond(exchange, 503, Map.of());
        } else if (!roles.containsKey(subject)) {
            respond(exchange, 404, Map.of("error", "User not found"));
        } else if (action.equals("logout")) {
            writes.add("logout " + subject);
            respond(exchange, 204, null);
        } else if (action.isEmpty()) {
            boolean value = JSON.readTree(body).get("enabled").asBoolean();
            if (beforeStatusWrite != null) {
                beforeStatusWrite.run();
            }
            enabled.put(subject, value);
            writes.add((value ? "enable " : "disable ") + subject);
            respond(exchange, 204, null);
        } else if (exchange.getRequestMethod().equals("GET")) {
            respond(exchange, 200, ROLES.stream()
                    .filter(role -> roles.get(subject).contains(role) != action.endsWith("available"))
                    .map(role -> Map.of("id", "id-" + role, "name", role)).toList());
        } else {
            writeRole(exchange, subject, JSON.readTree(body).get(0).get("name").asText());
        }
    }

    private void writeRole(HttpExchange exchange, String subject, String role) throws IOException {
        if (goDownOnRoleWrite) {
            available = false;
        }
        boolean grant = exchange.getRequestMethod().equals("POST");
        if (grant) {
            roles.get(subject).add(role);
        } else {
            if (!inherited.contains(role)) {
                roles.get(subject).remove(role);
            }
        }
        writes.add((grant ? "grant " : "revoke ") + role + " " + subject);
        respond(exchange, loseRoleResponse || goDownOnRoleWrite ? 504 : 204, null);
    }

    private static void respond(HttpExchange exchange, int status, Object body) throws IOException {
        byte[] bytes = body == null ? new byte[0] : JSON.writeValueAsBytes(body);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        try (exchange; var out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}

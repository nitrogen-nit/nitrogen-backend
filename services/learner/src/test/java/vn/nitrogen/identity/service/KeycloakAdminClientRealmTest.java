package vn.nitrogen.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.MountableFile;
import tools.jackson.databind.JsonNode;

/** Client thật với Keycloak thật và {@code nitrogen-realm.json}: quyền của {@code learner-service} phải đủ dùng. */
@Tag("docker")
@Tag("integration")
class KeycloakAdminClientRealmTest {

    @SuppressWarnings("resource")
    private static final GenericContainer<?> KEYCLOAK =
            new GenericContainer<>("quay.io/keycloak/keycloak:26.5.6")
                    .withEnv("KC_BOOTSTRAP_ADMIN_USERNAME", "admin")
                    .withEnv("KC_BOOTSTRAP_ADMIN_PASSWORD", "admin")
                    .withCopyFileToContainer(
                            MountableFile.forHostPath("../../infra/keycloak/realms/nitrogen-realm.json"),
                            "/opt/keycloak/data/import/nitrogen-realm.json")
                    .withCopyFileToContainer(
                            MountableFile.forHostPath("../../infra/keycloak/password-blacklists/common-passwords.txt"),
                            "/opt/keycloak/data/password-blacklists/common-passwords.txt")
                    .withCommand("start-dev", "--import-realm")
                    .withExposedPorts(8080)
                    .waitingFor(Wait.forHttp("/realms/nitrogen").withStartupTimeout(Duration.ofMinutes(3)));

    private static RestClient admin;
    private static String realmUrl;
    private static String tokenUri;
    private static KeycloakAdminClient client;

    @BeforeAll
    static void start() {
        KEYCLOAK.start();
        String base = "http://localhost:" + KEYCLOAK.getMappedPort(8080);
        realmUrl = base + "/admin/realms/nitrogen";
        tokenUri = base + "/realms/nitrogen/protocol/openid-connect/token";
        var form = new LinkedMultiValueMap<String, String>();
        form.setAll(Map.of("grant_type", "password", "client_id", "admin-cli", "username", "admin",
                "password", "admin"));
        String token = RestClient.create().post()
                .uri(base + "/realms/master/protocol/openid-connect/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form)
                .retrieve().body(JsonNode.class).get("access_token").asString();
        admin = RestClient.builder().baseUrl(realmUrl)
                .defaultHeader("Authorization", "Bearer " + token).build();
        String id = read("/clients?clientId=learner-service").get(0).get("id").asString();
        client = client(read("/clients/" + id + "/client-secret").get("value").asString());
    }

    @AfterAll
    static void stop() {
        KEYCLOAK.stop();
    }

    @Test
    void managesRolesAndStatusWithoutTouchingTheProfile() {
        String subject = createUser("a@x.vn");
        assertThat(client.roles(subject)).contains("STUDENT").doesNotContain("TEACHER");

        client.grantRole(subject, "TEACHER");
        client.grantRole(subject, "TEACHER");
        assertThat(client.roles(subject)).contains("TEACHER", "MFA-REQUIRED");

        client.revokeRole(subject, "TEACHER");
        client.revokeRole(subject, "TEACHER");
        assertThat(client.roles(subject)).contains("STUDENT").doesNotContain("TEACHER");

        client.setEnabled(subject, false);
        client.logout(subject);
        JsonNode user = read("/users/" + subject);
        assertThat(user.get("enabled").asBoolean()).isFalse();
        assertThat(user.get("email").asString()).isEqualTo("a@x.vn");
        assertThat(user.get("firstName").asString()).isEqualTo("Học");
        assertThat(user.get("emailVerified").asBoolean()).isTrue();
    }

    @Test
    void missingUserIsDistinguishedFromAnUnusableKeycloak() {
        assertThatThrownBy(() -> client.setEnabled("no-such-user", false))
                .isInstanceOf(KeycloakUserNotFoundException.class);
        assertThatThrownBy(() -> client.roles("no-such-user")).isInstanceOf(KeycloakUserNotFoundException.class);
        assertThatThrownBy(() -> client("wrong-secret").roles("no-such-user"))
                .isInstanceOf(KeycloakUnavailableException.class);
    }

    private static KeycloakAdminClient client(String secret) {
        return new KeycloakAdminClient(new KeycloakAdminProperties(realmUrl, tokenUri, "learner-service", secret,
                Duration.ofSeconds(5), Duration.ofSeconds(20)));
    }

    private static String createUser(String email) {
        admin.post().uri("/users").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("username", email, "email", email, "firstName", "Học", "lastName", "Sinh",
                        "emailVerified", true, "enabled", true, "requiredActions", List.of()))
                .retrieve().toBodilessEntity();
        return read("/users?exact=true&username=" + email).get(0).get("id").asString();
    }

    private static JsonNode read(String path) {
        return admin.get().uri(path).retrieve().body(JsonNode.class);
    }
}

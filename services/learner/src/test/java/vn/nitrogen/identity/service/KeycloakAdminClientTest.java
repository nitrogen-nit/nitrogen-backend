package vn.nitrogen.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class KeycloakAdminClientTest {

    @Test
    void unconfiguredClientReportsUnavailable() {
        var properties = new KeycloakAdminProperties(
                "", null, "learner-service", "hidden", Duration.ofSeconds(1), Duration.ofSeconds(1));

        assertThatThrownBy(() -> new KeycloakAdminClient(properties).roles("a"))
                .isInstanceOf(KeycloakUnavailableException.class);
        assertThat(properties.toString()).doesNotContain("hidden");
    }

    @Test
    void retryDelayGrowsUpToFiveMinutes() {
        assertThat(KeycloakSyncJob.delay(1)).isEqualTo(Duration.ofSeconds(5));
        assertThat(KeycloakSyncJob.delay(4)).isEqualTo(Duration.ofSeconds(40));
        assertThat(KeycloakSyncJob.delay(1000)).isEqualTo(Duration.ofMinutes(5));
    }
}

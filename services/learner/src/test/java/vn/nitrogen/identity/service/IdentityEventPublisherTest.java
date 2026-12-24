package vn.nitrogen.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import java.io.InputStream;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import vn.nitrogen.identity.domain.User;
import vn.nitrogen.identity.domain.UserStatus;
import vn.nitrogen.integration.api.OutboxApi;
import vn.nitrogen.integration.dto.AppendOutboxCommand;

@Tag("unit")
class IdentityEventPublisherTest {

    private static final Instant NOW = Instant.parse("2026-12-24T00:00:00Z");

    private final OutboxApi outbox = mock(OutboxApi.class);
    private final IdentityEventPublisher publisher = new IdentityEventPublisher(outbox);

    @Test
    void statusChangedEventMatchesContract() throws Exception {
        User user = User.provisioned("student@x.vn", "Student", NOW);
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
        user.disable();

        publisher.userStatusChanged(user, "https://issuer.test", "subject-1", UserStatus.ACTIVE, NOW);

        ArgumentCaptor<AppendOutboxCommand> captor = ArgumentCaptor.forClass(AppendOutboxCommand.class);
        verify(outbox).append(captor.capture());
        AppendOutboxCommand command = captor.getValue();
        assertThat(command.eventType()).isEqualTo("core.UserStatusChanged");
        assertThat(command.routingKey()).isEqualTo("core.user.status-changed");
        assertThat(command.schemaVersion()).isEqualTo(1);
        assertThat(command.correlationId()).isNotNull();
        assertThat(command.payload())
                .containsEntry("previousStatus", "ACTIVE")
                .containsEntry("status", "DISABLED")
                .doesNotContainKey("email");
        try (InputStream in = getClass().getResourceAsStream(
                "/json-schema/messages/core.user-status-changed.v1.json")) {
            var schema = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012).getSchema(in);
            assertThat(schema.validate(new ObjectMapper().valueToTree(command.payload()))).isEmpty();
        }
    }
}

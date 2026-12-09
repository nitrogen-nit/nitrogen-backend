package vn.nitrogen.platform.observability;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

@Tag("unit")
class CorrelationIdTest {

    @AfterEach
    void clearMdc() {
        MDC.remove(CorrelationId.MDC_KEY);
    }

    @Test
    void normalizesValidValueAfterTrimming() {
        assertThat(CorrelationId.normalize("  req-1.a:b_c  ")).contains("req-1.a:b_c");
    }

    @Test
    void rejectsMissingBlankTooLongAndMalformedValues() {
        assertThat(CorrelationId.normalize(null)).isEmpty();
        assertThat(CorrelationId.normalize("   ")).isEmpty();
        assertThat(CorrelationId.normalize("a".repeat(129))).isEmpty();
        assertThat(CorrelationId.normalize("-starts-with-dash")).isEmpty();
        assertThat(CorrelationId.normalize("has space")).isEmpty();
    }

    @Test
    void keepsValidValueOrGeneratesNewOne() {
        assertThat(CorrelationId.from("client-id")).isEqualTo("client-id");

        String generated = CorrelationId.from("bad value");

        assertThat(generated).isNotEqualTo("bad value");
        assertThat(UUID.fromString(generated)).isNotNull();
    }

    @Test
    void readsCurrentValueFromMdc() {
        assertThat(CorrelationId.current()).isEmpty();
        assertThat(UUID.fromString(CorrelationId.currentOrNew())).isNotNull();

        MDC.put(CorrelationId.MDC_KEY, "request-42");

        assertThat(CorrelationId.current()).contains("request-42");
        assertThat(CorrelationId.currentOrNew()).isEqualTo("request-42");
    }

    @Test
    void returnsCurrentUuidOrNewOne() {
        UUID correlationId = UUID.randomUUID();
        MDC.put(CorrelationId.MDC_KEY, correlationId.toString());

        assertThat(CorrelationId.currentUuidOrNew()).isEqualTo(correlationId);

        MDC.put(CorrelationId.MDC_KEY, "not-a-uuid");

        assertThat(CorrelationId.currentUuidOrNew()).isNotNull();

        MDC.remove(CorrelationId.MDC_KEY);

        assertThat(CorrelationId.currentUuidOrNew()).isNotNull();
    }
}

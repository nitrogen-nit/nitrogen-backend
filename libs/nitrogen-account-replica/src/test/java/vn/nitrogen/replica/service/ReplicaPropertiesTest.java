package vn.nitrogen.replica.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class ReplicaPropertiesTest {

    @Test
    void stalenessCannotExceedTheLockDeadline() {
        assertThatCode(() -> new ReplicaProperties(Duration.ofMinutes(5))).doesNotThrowAnyException();
        assertThatThrownBy(() -> new ReplicaProperties(Duration.ofMinutes(5).plusMillis(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ReplicaProperties(Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

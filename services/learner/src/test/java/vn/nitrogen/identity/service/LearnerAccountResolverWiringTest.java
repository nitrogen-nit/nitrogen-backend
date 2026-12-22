package vn.nitrogen.identity.service;

import static org.assertj.core.api.Assertions.assertThat;

import nitrogen.testing.support.TestcontainersBase;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import vn.nitrogen.platform.security.AccountResolver;

@SpringBootTest
@ActiveProfiles({"test", "core"})
@Tag("docker")
@Tag("integration")
class LearnerAccountResolverWiringTest
        extends TestcontainersBase {

    @Autowired
    private AccountResolver accountResolver;

    @Test
    void shouldUseLearnerAccountResolver() {

        assertThat(accountResolver)
                .isInstanceOf(LearnerAccountResolver.class);
    }
}

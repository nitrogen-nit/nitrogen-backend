package vn.nitrogen.platform.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(
        classes = LocalProfileJwtPropertiesTest.Config.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "spring.config.import=classpath:nitrogen-defaults.yml",
                "nitrogen.service.name=test",
                "nitrogen.service.database=test_db"
        })
@ActiveProfiles("local")
class LocalProfileJwtPropertiesTest {

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(NitrogenJwtProperties.class)
    static class Config {
    }

    @Autowired
    private NitrogenJwtProperties properties;

    @Test
    void localProfilePointsResourceServerAtLocalKeycloak() {
        assertThat(properties.issuerUri()).isEqualTo("http://localhost:8180/realms/nitrogen");
        assertThat(properties.jwkSetUri()).endsWith("/realms/nitrogen/protocol/openid-connect/certs");
        assertThat(properties.audience()).isEqualTo("nitrogen-api");
        assertThat(properties.userClients()).containsExactly("nitrogen-web");
        assertThat(properties.serviceClients()).containsExactlyInAnyOrder(
                "authoring-service", "delivery-service", "notification-service");
        assertThat(properties.allowClaimAccountResolver()).isFalse();
    }
}

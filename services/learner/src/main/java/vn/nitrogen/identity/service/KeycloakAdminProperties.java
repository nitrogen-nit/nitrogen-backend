package vn.nitrogen.identity.service;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Admin API của realm và credential của client {@code learner-service}, prefix {@code nitrogen.keycloak-admin}.
 *
 * @param realmUrl ví dụ {@code http://keycloak:8080/admin/realms/nitrogen}
 */
@ConfigurationProperties("nitrogen.keycloak-admin")
public record KeycloakAdminProperties(
        String realmUrl,
        String tokenUri,
        @DefaultValue("learner-service") String clientId,
        @DefaultValue("") String clientSecret,
        @DefaultValue("PT1S") Duration connectTimeout,
        @DefaultValue("PT3S") Duration readTimeout) {

    /** Record mặc định in mọi field; secret không được lọt vào log. */
    @Override
    public String toString() {
        return "KeycloakAdminProperties[realmUrl=" + realmUrl + ", clientId=" + clientId + "]";
    }
}

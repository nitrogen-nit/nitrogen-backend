package vn.nitrogen.replica.service;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Địa chỉ learner và credential client credentials của service đang chạy, prefix {@code nitrogen.learner}. */
@ConfigurationProperties("nitrogen.learner")
public record LearnerProperties(
        String baseUrl,
        String tokenUri,
        String clientId,
        @DefaultValue("") String clientSecret,
        @DefaultValue("PT1S") Duration connectTimeout,
        @DefaultValue("PT2S") Duration readTimeout) {

    /** Record mặc định in mọi field; secret không được lọt vào log. */
    @Override
    public String toString() {
        return "LearnerProperties[baseUrl=" + baseUrl + ", clientId=" + clientId + "]";
    }
}

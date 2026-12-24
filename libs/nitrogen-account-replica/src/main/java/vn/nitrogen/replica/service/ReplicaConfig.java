package vn.nitrogen.replica.service;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({ReplicaProperties.class, LearnerProperties.class})
class ReplicaConfig {
}

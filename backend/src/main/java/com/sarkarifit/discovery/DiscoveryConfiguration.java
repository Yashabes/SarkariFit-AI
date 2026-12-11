package com.sarkarifit.discovery;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration
@EnableConfigurationProperties(DiscoverySettings.class)
class DiscoveryConfiguration {

    @Bean(defaultCandidate = false)
    ThreadPoolTaskScheduler discoveryScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(2);
        scheduler.setThreadNamePrefix("discovery-");
        return scheduler;
    }
}

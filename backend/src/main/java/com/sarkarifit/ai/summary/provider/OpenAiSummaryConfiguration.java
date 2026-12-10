package com.sarkarifit.ai.summary.provider;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sarkarifit.ai.summary.SummarySettings;
import java.time.Duration;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(SummarySettings.class)
class OpenAiSummaryConfiguration {

    @Bean(defaultCandidate = false)
    ThreadPoolTaskScheduler summaryScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setThreadNamePrefix("summaries-");
        return scheduler;
    }

    @Bean
    @ConditionalOnProperty(name = "app.summaries.enabled", havingValue = "true")
    SummaryProvider openAiSummaryProvider(@Value("${app.summaries.api-key}") String key, ObjectMapper mapper) {
        if (key.isBlank()) {
            throw new IllegalStateException("Summarization requires OPENAI_API_KEY.");
        }
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(35));
        var api = OpenAiApi.builder().apiKey(key)
                .restClientBuilder(RestClient.builder().requestFactory(factory)).build();
        var chat = OpenAiChatModel.builder().openAiApi(api)
                .retryTemplate(RetryTemplate.builder().maxAttempts(1).build()).build();
        return new OpenAiSummaryProvider(chat, mapper);
    }
}

package com.sarkarifit.ai.provider;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.web.client.RestClient;

@Configuration
@ConditionalOnProperty(name = "app.extraction.enabled", havingValue = "true")
class OpenAiExtractionConfiguration {

    @Bean
    ExtractionProvider openAiExtractionProvider(
            @Value("${app.extraction.api-key}") String apiKey,
            @Value("${app.extraction.model}") String model,
            ObjectMapper mapper) {
        if (apiKey.isBlank() || model.isBlank() || model.length() > 150) {
            throw new IllegalStateException("Extraction requires OPENAI_API_KEY and a valid APP_EXTRACTION_MODEL.");
        }
        var requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(45));
        var api = OpenAiApi.builder().apiKey(apiKey)
                .restClientBuilder(RestClient.builder().requestFactory(requestFactory))
                .build();
        var chatModel = OpenAiChatModel.builder().openAiApi(api)
                .retryTemplate(RetryTemplate.builder().maxAttempts(1).build())
                .build();
        return new OpenAiExtractionProvider(chatModel, model.strip(), mapper);
    }
}

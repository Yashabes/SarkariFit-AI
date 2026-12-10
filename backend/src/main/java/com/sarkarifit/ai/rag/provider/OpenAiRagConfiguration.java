package com.sarkarifit.ai.rag.provider;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sarkarifit.ai.rag.RagSettings;
import java.time.Duration;
import org.springframework.ai.document.MetadataMode;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.ai.openai.OpenAiEmbeddingOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(RagSettings.class)
class OpenAiRagConfiguration {

    @Bean
    @ConditionalOnProperty(name = "app.rag.enabled", havingValue = "true")
    RagProvider openAiRagProvider(@Value("${app.rag.api-key}") String key,
            @Value("${app.rag.chat-model}") String model, ObjectMapper mapper) {
        if (key.isBlank() || model.isBlank() || model.length() > 150) {
            throw new IllegalStateException("RAG requires OPENAI_API_KEY and a valid APP_RAG_CHAT_MODEL.");
        }
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(25));
        var api = OpenAiApi.builder().apiKey(key)
                .restClientBuilder(RestClient.builder().requestFactory(factory)).build();
        var retry = RetryTemplate.builder().maxAttempts(1).build();
        var chat = OpenAiChatModel.builder().openAiApi(api).retryTemplate(retry).build();
        var embedding = new OpenAiEmbeddingModel(api, MetadataMode.NONE, OpenAiEmbeddingOptions.builder()
                .model(RagSettings.EMBEDDING_MODEL).dimensions(RagSettings.DIMENSIONS).build(), retry);
        return new OpenAiRagProvider(embedding, chat, model.strip(), mapper);
    }
}

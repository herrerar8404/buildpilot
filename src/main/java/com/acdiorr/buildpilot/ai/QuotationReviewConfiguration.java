package com.acdiorr.buildpilot.ai;

import java.time.Duration;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class QuotationReviewConfiguration {
    @Bean
    QuotationReviewAi quotationReviewAi(
        @Value("${BP_AI_REVIEW_ENABLED:false}") boolean enabled,
        @Value("${BP_AI_REVIEW_MODEL:}") String model,
        @Value("${OPENAI_API_KEY:}") String apiKey
    ) {
        if (!enabled || model.isBlank() || apiKey.isBlank()) return new QuotationReviewAi(null);
        var chatModel = OpenAiChatModel.builder().options(OpenAiChatOptions.builder()
            .apiKey(apiKey.trim()).model(model.trim()).timeout(Duration.ofSeconds(20)).maxRetries(0)
            .maxCompletionTokens(4096).build()).build();
        return new QuotationReviewAi(ChatClient.create(chatModel));
    }
}

package dio.budgeting.infrastructure.ai;

import dio.budgeting.domain.Category;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.model.openai.autoconfigure.OpenAiAudioTranscriptionProperties;
import org.springframework.ai.model.openai.autoconfigure.OpenAiChatProperties;
import org.springframework.ai.model.openai.autoconfigure.OpenAiConnectionProperties;
import org.springframework.ai.openai.OpenAiAudioTranscriptionModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.ai.openai.api.OpenAiAudioApi;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.util.StringUtils;
import org.springframework.web.client.DefaultResponseErrorHandler;
import org.springframework.web.client.RestClient;

import java.util.Map;

@Configuration(proxyBeanMethods = false)
class AudioProviderConfiguration {

    private static final RetryTemplate SINGLE_ATTEMPT = new RetryTemplate(RetryPolicy.builder().maxRetries(0).build());

    @Bean(defaultCandidate = false)
    OpenAiChatModel groqAudioInterpretationModel(OpenAiApi api, OpenAiChatProperties properties,
            RestClient.Builder restClientBuilder) {
        return OpenAiChatModel.builder()
                .openAiApi(api.mutate().restClientBuilder(restClientBuilder.clone())
                        .responseErrorHandler(new DefaultResponseErrorHandler()).build())
                .defaultOptions(properties.getOptions())
                .retryTemplate(SINGLE_ATTEMPT)
                .build();
    }

    @Bean(defaultCandidate = false)
    OpenAiAudioTranscriptionModel groqAudioTranscriptionModel(OpenAiConnectionProperties connection,
            OpenAiAudioTranscriptionProperties properties, RestClient.Builder restClientBuilder) {
        var api = OpenAiAudioApi.builder()
                .baseUrl(StringUtils.hasText(properties.getBaseUrl()) ? properties.getBaseUrl() : connection.getBaseUrl())
                .apiKey(StringUtils.hasText(properties.getApiKey()) ? properties.getApiKey() : connection.getApiKey())
                .transcriptionPath(properties.getTranscriptionPath())
                .restClientBuilder(restClientBuilder.clone())
                .responseErrorHandler(new DefaultResponseErrorHandler())
                .build();
        return new OpenAiAudioTranscriptionModel(api, properties.getOptions(), SINGLE_ATTEMPT);
    }

    @Bean(defaultCandidate = false)
    ChatClient groqAudioInterpretationClient(
            @Qualifier("groqAudioInterpretationModel") OpenAiChatModel model,
            @Qualifier("groqChatOptions") OpenAiChatOptions options,
            @Value("classpath:prompts/system-message.st") Resource systemPrompt) {
        return ChatClient.builder(model)
                .defaultSystem(new PromptTemplate(systemPrompt).render(Map.of("categories", Category.allowedNamesInPortuguese())))
                .defaultOptions(options)
                .build();
    }
}

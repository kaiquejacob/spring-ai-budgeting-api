package dio.budgeting.infrastructure.ai;

import dio.budgeting.application.ai.GeminiContentClient;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Map;

@Component
public class GeminiHttpClient implements GeminiContentClient {

    private final RestClient client;
    private final String model;

    public GeminiHttpClient(GeminiProperties properties, RestClient.Builder builder) {
        this.model = properties.model();
        this.client = builder.clone()
                .baseUrl(properties.baseUrl())
                .defaultHeader("x-goog-api-key", properties.apiKey())
                .build();
    }

    @Override
    public String generateContent(Map<String, ?> payload) {
        return client.post()
                .uri("/models/{model}:generateContent", model)
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .body(String.class);
    }
}

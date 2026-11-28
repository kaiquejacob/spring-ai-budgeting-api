package dio.budgeting.application.assistant;

import dio.budgeting.application.ai.TransactionAiResponse;
import dio.budgeting.domain.Category;
import dio.budgeting.infrastructure.ai.GeminiProperties;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.ObjectReader;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;

@Service
public class GeminiAudioInterpreter {

    private final GeminiProperties properties;
    private final RestClient client;
    private final ObjectMapper mapper;
    private final ObjectReader extractionReader;
    private final String systemPrompt;

    public GeminiAudioInterpreter(GeminiProperties properties, RestClient.Builder builder, ObjectMapper mapper,
            @Value("classpath:prompts/system-message.st") Resource systemPrompt) {
        this.properties = properties;
        this.mapper = mapper;
        this.client = builder.clone().baseUrl(properties.baseUrl())
                .defaultHeader("x-goog-api-key", properties.apiKey()).build();
        this.extractionReader = mapper.readerFor(AiTransactionExtraction.class)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
        this.systemPrompt = new PromptTemplate(systemPrompt)
                .render(Map.of("categories", Category.allowedNamesInPortuguese()));
    }

    public TransactionAiResponse interpret(String transcription, ZonedDateTime reference) {
        var prompt = ProcessTransactionAudioUseCase.transcriptionPrompt(transcription, reference);
        var response = client.post().uri("/models/{model}:generateContent", properties.model())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "systemInstruction", Map.of("parts", List.of(Map.of("text", systemPrompt))),
                        "contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))),
                        "generationConfig", Map.of("responseMimeType", "application/json")))
                .retrieve().body(String.class);

        try {
            var text = mapper.readTree(response).path("candidates").path(0)
                    .path("content").path("parts").path(0).path("text").asString(null);
            AiTransactionExtraction extraction = text == null ? null : extractionReader.readValue(text);
            return ProcessTransactionAudioUseCase.validate(
                    extraction == null ? null : extraction.toResponse(reference, mapper));
        } catch (JacksonException | IllegalArgumentException exception) {
            return ProcessTransactionAudioUseCase.clarification("Não foi possível interpretar a resposta do Gemini.");
        }
    }
}

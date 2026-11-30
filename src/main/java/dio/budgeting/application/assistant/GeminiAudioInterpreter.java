package dio.budgeting.application.assistant;

import dio.budgeting.application.ai.GeminiContentClient;
import dio.budgeting.application.ai.TransactionAiResponse;
import dio.budgeting.domain.Category;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.converter.MarkdownCodeBlockCleaner;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.ObjectReader;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;

@Service
public class GeminiAudioInterpreter {

    private static final MarkdownCodeBlockCleaner MARKDOWN = new MarkdownCodeBlockCleaner();

    private final GeminiContentClient gemini;
    private final ObjectMapper mapper;
    private final ObjectReader extractionReader;
    private final String systemPrompt;

    public GeminiAudioInterpreter(GeminiContentClient gemini, ObjectMapper mapper,
            @Value("classpath:prompts/system-message.st") Resource systemPrompt) {
        this.gemini = gemini;
        this.mapper = mapper;
        this.extractionReader = mapper.readerFor(AiTransactionExtraction.class)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
        this.systemPrompt = new PromptTemplate(systemPrompt)
                .render(Map.of("categories", Category.allowedNamesInPortuguese()));
    }

    public TransactionAiResponse interpret(String transcription, ZonedDateTime reference) {
        var prompt = ProcessTransactionAudioUseCase.transcriptionPrompt(transcription, reference);
        var response = gemini.generateContent(Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", systemPrompt))),
                "contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))),
                "generationConfig", Map.of("responseMimeType", "application/json")));

        try {
            var text = mapper.readTree(response).path("candidates").path(0)
                    .path("content").path("parts").path(0).path("text").asString(null);
            AiTransactionExtraction extraction = text == null ? null : extractionReader.readValue(MARKDOWN.clean(text));
            return ProcessTransactionAudioUseCase.validate(
                    extraction == null ? null : extraction.toAudioResponse(reference, mapper));
        } catch (JacksonException | IllegalArgumentException exception) {
            return ProcessTransactionAudioUseCase.clarification("Não consegui interpretar as informações do áudio.");
        }
    }
}

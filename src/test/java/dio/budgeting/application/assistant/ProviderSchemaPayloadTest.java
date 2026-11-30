package dio.budgeting.application.assistant;

import dio.budgeting.application.ai.AiProcessingException;
import dio.budgeting.application.ai.GeminiTextService;
import dio.budgeting.application.ai.TransactionIntent;
import dio.budgeting.domain.Category;
import dio.budgeting.infrastructure.ai.GeminiHttpClient;
import dio.budgeting.infrastructure.ai.GeminiProperties;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.audio.transcription.TranscriptionModel;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequest;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.SocketTimeoutException;
import java.time.Clock;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

class ProviderSchemaPayloadTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final GeminiProperties GEMINI =
            new GeminiProperties("test-fixture", "https://gemini.invalid/v1beta", "gemini-3.5-flash");
    private static final String GENERATE_CONTENT = "https://gemini.invalid/v1beta/models/gemini-3.5-flash:generateContent";
    private static final String VALID = """
            {"intent":"CREATE_TRANSACTION","description":"Compra","amountInCents":2590,"category":"GROCERIES"}
            """;

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void audioSendsSchemaOnlyWhenEnabled(boolean enabled) {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        var api = OpenAiApi.builder().baseUrl("https://groq.invalid").apiKey("test-fixture")
                .restClientBuilder(builder).build();
        var modelOptions = OpenAiChatOptions.builder().model("openai/gpt-oss-20b").temperature(0.2).build();
        var model = OpenAiChatModel.builder().openAiApi(api).defaultOptions(modelOptions).build();
        var audio = new ByteArrayResource(new byte[]{1});
        var transcription = mock(TranscriptionModel.class);
        when(transcription.transcribe(audio)).thenReturn("Compra");
        var completion = withSuccess(JSON.writeValueAsString(Map.of("choices", List.of(
                Map.of("index", 0, "finish_reason", "stop",
                        "message", Map.of("role", "assistant", "content", VALID))))), MediaType.APPLICATION_JSON);
        server.expect(requestTo("https://groq.invalid/v1/chat/completions"))
                .andExpect(request -> {
                    var payload = readPayload(request);
                    assertThat(payload.path("model").asString()).isEqualTo("openai/gpt-oss-20b");
                    assertThat(payload.path("temperature").asDouble()).isEqualTo(0.2);
                    var format = payload.path("response_format");
                    if (enabled) {
                        assertThat(format.isObject()).as("Groq response_format").isTrue();
                        assertThat(format.path("type").asString()).isEqualTo("json_schema");
                        var schema = format.path("json_schema");
                        assertThat(schema.path("strict").isBoolean()).isTrue();
                        assertThat(schema.path("strict").asBoolean()).isFalse();
                        assertSchema(schema.path("schema"), TransactionIntent.values());
                    } else {
                        assertThat(format.isMissingNode()).isTrue();
                    }
                    printCapture("Groq", enabled, "response_format", format);
                })
                .andRespond(completion);
        if (enabled) {
            server.expect(requestTo("https://groq.invalid/v1/chat/completions"))
                    .andExpect(jsonPath("$.response_format").doesNotHaveJsonPath())
                    .andRespond(completion);
        }

        try (var context = context("app.ai.chat.audio-json-schema-enabled", enabled)) {
            context.registerBean("groqAudioTranscriptionModel", TranscriptionModel.class, () -> transcription);
            context.registerBean("financialChatClient", ChatClient.class,
                    () -> ChatClient.builder(model).defaultOptions(modelOptions).build());
            context.registerBean("groqAudioInterpretationClient", ChatClient.class,
                    () -> ChatClient.builder(model).defaultOptions(modelOptions).build());
            context.registerBean("groqChatOptions", OpenAiChatOptions.class, () -> modelOptions);
            context.register(ProcessTransactionAudioUseCase.class);
            context.refresh();
            var useCase = context.getBean(ProcessTransactionAudioUseCase.class);
            var result = useCase.interpretTranscription(useCase.transcribe(audio),
                    ZonedDateTime.parse("2026-11-28T12:00:00Z"));
            if (enabled) {
                assertThat(useCase.interpret("Compra").intent()).isEqualTo(TransactionIntent.CREATE_TRANSACTION);
            }
            server.verify();
            assertThat(result.intent()).isEqualTo(TransactionIntent.CREATE_TRANSACTION);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void receiptSendsSchemaOnlyWhenEnabled(boolean enabled) throws Exception {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(GENERATE_CONTENT))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", "test-fixture"))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(request -> {
                    var payload = readPayload(request);
                    var image = payload.path("contents").path(0).path("parts").path(1).path("inline_data");
                    assertThat(image.path("mime_type").asString()).isEqualTo("image/jpeg");
                    assertThat(image.path("data").asString()).startsWith("/9j/");
                    var config = payload.path("generationConfig");
                    assertThat(config.path("responseMimeType").asString()).isEqualTo("application/json");
                    var schema = config.path("responseJsonSchema");
                    if (enabled) {
                        assertThat(schema.isObject()).as("Gemini generationConfig.responseJsonSchema").isTrue();
                        assertSchema(schema, TransactionIntent.CREATE_TRANSACTION, TransactionIntent.CLARIFICATION_NEEDED);
                    } else {
                        assertThat(schema.isMissingNode()).isTrue();
                    }
                    printCapture("Gemini", enabled, "generationConfig", config);
                })
                .andRespond(withSuccess(JSON.writeValueAsString(Map.of("candidates", List.of(
                        Map.of("content", Map.of("parts", List.of(Map.of("text", VALID))))))),
                        MediaType.APPLICATION_JSON));
        try (var context = context("app.gemini.receipt-json-schema-enabled", enabled)) {
            context.registerBean(RestClient.Builder.class, () -> builder);
            context.registerBean(GeminiProperties.class, () -> GEMINI);
            context.registerBean(ObjectMapper.class, () -> JSON);
            context.registerBean(Clock.class, Clock::systemUTC);
            context.register(GeminiHttpClient.class, ProcessReceiptImageUseCase.class);
            context.refresh();
            var result = context.getBean(ProcessReceiptImageUseCase.class)
                    .execute(receiptImage(), "image/png");
            server.verify();
            assertThat(result.intent()).isEqualTo(TransactionIntent.CLARIFICATION_NEEDED);
            assertThat(result.draft().amountInCents()).isEqualTo(2590L);
            assertThat(result.draft().type()).isNull();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void receiptWrapsHttpAndTransportFailuresWithoutRetry(boolean timeout) throws Exception {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(GENERATE_CONTENT))
                .andRespond(timeout ? withException(new SocketTimeoutException("simulated timeout"))
                        : withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        var useCase = new ProcessReceiptImageUseCase(
                new GeminiHttpClient(GEMINI, builder), JSON, Clock.systemUTC(), false);
        var image = receiptImage();

        assertThatThrownBy(() -> useCase.execute(image, "image/png"))
                .isInstanceOf(AiProcessingException.class)
                .hasCauseInstanceOf(timeout ? ResourceAccessException.class : HttpServerErrorException.ServiceUnavailable.class);
        server.verify();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void textComparatorKeepsItsFailureResponseAndCallLimit(boolean timeout) {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        var failure = timeout ? withException(new SocketTimeoutException("simulated timeout"))
                : withStatus(HttpStatus.SERVICE_UNAVAILABLE);
        server.expect(requestTo(GENERATE_CONTENT)).andRespond(failure);
        if (!timeout) {
            server.expect(requestTo(GENERATE_CONTENT)).andRespond(failure);
        }
        var service = new GeminiTextService(new GeminiHttpClient(GEMINI, builder), JSON);

        var result = service.interpret("Comprei no mercado");

        assertThat(result.intent()).isEqualTo(TransactionIntent.CLARIFICATION_NEEDED);
        assertThat(result.messageToUser()).isEqualTo(timeout
                ? "Não foi possível processar a solicitação com o Gemini."
                : "O Gemini está temporariamente indisponível. Tente novamente em instantes.");
        server.verify();
    }

    private static ByteArrayResource receiptImage() throws Exception {
        var image = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), "png", image);
        return new ByteArrayResource(image.toByteArray());
    }

    private static AnnotationConfigApplicationContext context(String flag, boolean enabled) {
        var context = new AnnotationConfigApplicationContext();
        TestPropertyValues.of(flag + "=" + enabled).applyTo(context);
        return context;
    }

    private static JsonNode readPayload(ClientHttpRequest request) {
        return JSON.readTree(((MockClientHttpRequest) request).getBodyAsString());
    }

    private static void assertSchema(JsonNode schema, TransactionIntent... intents) {
        assertThat(schema.path("type").asString()).isEqualTo("object");
        assertThat(schema.path("required")).extracting(JsonNode::asString).containsExactly("intent");
        var properties = schema.path("properties");
        assertThat(properties.path("intent").path("enum")).extracting(JsonNode::asString)
                .containsExactlyInAnyOrderElementsOf(Arrays.stream(intents).map(Enum::name).toList());
        assertThat(properties.path("amountInCents").path("type").asString()).isEqualTo("integer");
        assertThat(properties.path("category").path("enum")).extracting(JsonNode::asString)
                .containsExactlyInAnyOrderElementsOf(Arrays.stream(Category.values()).map(Enum::name).toList());
        var periodVariants = properties.path("period").path("anyOf");
        assertThat(periodVariants).hasSize(2);
        assertThat(periodVariants.get(0).path("type").asString()).isEqualTo("string");
        assertThat(periodVariants.get(0).path("enum")).extracting(JsonNode::asString)
                .containsExactly("TODAY", "YESTERDAY", "THIS_WEEK", "LAST_WEEK", "CURRENT_MONTH", "LAST_MONTH", "ALL_TIME");
        assertThat(periodVariants.get(1).path("type").asString()).isEqualTo("null");
        assertThat(properties.path("type").path("type").asString()).isEqualTo("string");
        assertThat(properties.path("occurredOn").path("type").asString()).isEqualTo("string");
    }

    private static void printCapture(String provider, boolean enabled, String field, JsonNode value) {
        System.out.printf("%s enabled=%s %s=%s%n", provider, enabled, field,
                value.isMissingNode() ? "<absent>" : value);
    }
}

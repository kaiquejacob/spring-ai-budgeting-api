package dio.budgeting.infrastructure.http;

import com.jayway.jsonpath.JsonPath;
import dio.budgeting.infrastructure.persistence.repository.PendingTransactionJpaRepository;
import dio.budgeting.infrastructure.persistence.repository.TransactionEntityRepository;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

import java.net.SocketTimeoutException;
import java.util.List;
import java.util.Map;

import static dio.budgeting.infrastructure.http.AuthenticatedTestSession.authenticated;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.ai.openai.base-url=https://groq.invalid",
        "app.gemini.base-url=https://gemini.invalid", "app.gemini.model=test", "app.gemini.api-key=audio-fixture",
        "app.ai.chat.audio-gemini-fallback-enabled=true"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({TransactionCharacterizationTest.MutableClockConfiguration.class, AiProposalDatesTest.GeminiStubConfig.class})
class AudioFallbackHttpTest {

    private static final String USER = "11111111-1111-1111-1111-111111111111";
    private static final String AUDIO = "https://groq.invalid/v1/audio/transcriptions";
    private static final String CHAT = "https://groq.invalid/v1/chat/completions";
    private static final String GEMINI = "https://gemini.invalid/models/test:generateContent";
    private static final String TRANSCRIPT = "Recebi 25,90 ontem";
    private static final String CLARIFICATION = "{\"intent\":\"CLARIFICATION_NEEDED\"}";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String VALID = """
            {"intent":"CREATE_TRANSACTION","description":"Reembolso","amountInCents":2590,
             "category":"GROCERIES","type":"INCOME","occurredOn":"2026-11-22"}
            """;

    @Autowired private MockMvc mvc;
    @Autowired private AiProposalDatesTest.GeminiStub stub;
    @Autowired private PendingTransactionJpaRepository proposals;
    @Autowired private TransactionEntityRepository transactions;
    @Autowired private TransactionCharacterizationTest.MutableClock clock;
    @Autowired private CircuitBreaker breaker;

    @BeforeEach
    void reset() {
        proposals.deleteAll();
        transactions.deleteAll();
        clock.reset();
        breaker.reset();
        stub.server().reset();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void groqTimeoutUsesGeminiOnceAndValidatesBeforePersisting(boolean valid) throws Exception {
        clock.advanceSeconds(43_170);
        expectTranscription();
        stub.server().expect(requestTo(CHAT))
                .andExpect(jsonPath("$.messages[1].content", containsString("2026-11-23")))
                .andRespond(request -> {
                    clock.advanceSeconds(60);
                    throw new SocketTimeoutException("simulated timeout");
                });
        var output = valid ? VALID : VALID.replace("2590", "\"2590\"");
        stub.server().expect(requestTo(GEMINI))
                .andExpect(header("x-goog-api-key", "audio-fixture"))
                .andExpect(jsonPath("$.systemInstruction.parts[0].text", containsString("GROCERIES")))
                .andExpect(jsonPath("$.contents[0].parts[0].text", containsString(TRANSCRIPT)))
                .andExpect(jsonPath("$.contents[0].parts[0].text", containsString("2026-11-23")))
                .andExpect(jsonPath("$.contents[0].parts[1]").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.generationConfig.responseMimeType").value("application/json"))
                .andExpect(jsonPath("$.generationConfig.responseJsonSchema").doesNotHaveJsonPath())
                .andRespond(withSuccess(JSON.writeValueAsString(Map.of(
                        "candidates", List.of(Map.of("content", Map.of("parts", List.of(Map.of("text", output))))))),
                        MediaType.APPLICATION_JSON));

        var result = mvc.perform(audio()).andExpect(status().isOk());
        var body = result.andReturn().getResponse().getContentAsString();
        stub.server().verify();
        assertThat(transactions.count()).isZero();
        if (valid) {
            assertThat(proposals.count()).isEqualTo(1);
            result.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                    .jsonPath("$.proposedTransaction.type").value("INCOME"))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                            .jsonPath("$.proposedTransaction.occurredAt").value("2026-11-22T03:00:00Z"));
            String token = JsonPath.read(body, "$.confirmationToken");
            mvc.perform(post("/transactions/{token}/confirm", token).with(authenticated(USER)))
                    .andExpect(status().isOk());
            assertThat(transactions.count()).isEqualTo(1);
            assertThat(proposals.count()).isZero();
        } else {
            result.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                            .jsonPath("$.intent").value("CLARIFICATION_NEEDED"))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                            .jsonPath("$.confirmationToken").doesNotExist());
            assertThat(proposals.count()).isZero();
        }
    }

    @Test
    void forwardsWebmToTheTranscriberAsMultipart() throws Exception {
        stub.server().expect(requestTo(AUDIO))
                .andExpect(content().contentTypeCompatibleWith(MediaType.MULTIPART_FORM_DATA))
                .andExpect(content().string(containsString("name=\"file\"; filename=\"gravacao.webm\"")))
                .andExpect(content().string(containsString("webm-fixture")))
                .andRespond(withSuccess("{\"text\":\"" + TRANSCRIPT + "\"}", MediaType.APPLICATION_JSON));
        expectGroqClarification();

        mvc.perform(multipart("/transactions/ai")
                        .file(new MockMultipartFile("file", "gravacao.webm", "audio/webm;codecs=opus",
                                "webm-fixture".getBytes(java.nio.charset.StandardCharsets.UTF_8)))
                        .with(authenticated(USER)))
                .andExpect(status().isOk());
        stub.server().verify();
    }

    @ParameterizedTest
    @CsvSource({
            "Hoje gastei duzentos reais no supermercado com compras da semana,EXPENSE",
            "Hoje recebi duzentos reais de reembolso pelas compras no supermercado,INCOME"
    })
    void interpretsExplicitTypeAndTodayWhenFallbackWrapsJsonInMarkdown(String transcript, String type) throws Exception {
        stub.server().expect(requestTo(AUDIO))
                .andRespond(withSuccess(JSON.writeValueAsString(Map.of("text", transcript)), MediaType.APPLICATION_JSON));
        stub.server().expect(requestTo(CHAT)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        var extraction = """
                ```json
                {"intent":"CREATE_TRANSACTION","description":"Compras no supermercado","amountInCents":20000,
                 "category":"GROCERIES","type":"%s","occurredOn":"2026-11-23"}
                ```
                """.formatted(type);
        stub.server().expect(requestTo(GEMINI))
                .andExpect(jsonPath("$.contents[0].parts[0].text", containsString(transcript)))
                .andExpect(jsonPath("$.contents[0].parts[0].text", containsString("2026-11-23")))
                .andRespond(withSuccess(JSON.writeValueAsString(Map.of("candidates", List.of(
                        Map.of("content", Map.of("parts", List.of(Map.of("text", extraction))))))),
                        MediaType.APPLICATION_JSON));

        var result = mvc.perform(multipart("/transactions/ai")
                        .file(new MockMultipartFile("file", "gravacao.webm", "audio/webm;codecs=opus", new byte[]{1}))
                        .with(authenticated(USER)))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .jsonPath("$.intent").value("CREATE_TRANSACTION"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .jsonPath("$.proposedTransaction.type").value(type))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .jsonPath("$.proposedTransaction.category").value("GROCERIES"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .jsonPath("$.proposedTransaction.amount").value(200.0))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .jsonPath("$.proposedTransaction.occurredAt").value("2026-11-23T03:00:00Z"))
                .andReturn().getResponse().getContentAsString();
        stub.server().verify();
        assertThat(transactions.count()).isZero();
        String token = JsonPath.read(result, "$.confirmationToken");
        mvc.perform(post("/transactions/{token}/confirm", token).with(authenticated(USER)))
                .andExpect(status().isOk());
        mvc.perform(post("/transactions/{token}/confirm", token).with(authenticated(USER)))
                .andExpect(status().isNotFound());
        assertThat(transactions.findAll()).singleElement().satisfies(transaction ->
                assertThat(transaction.getAmount()).isEqualTo(20000L));
    }

    @Test
    void validGroqResponseDoesNotCallGemini() throws Exception {
        expectTranscription();
        stub.server().expect(requestTo(CHAT))
                .andRespond(withSuccess(JSON.writeValueAsString(Map.of(
                        "choices", List.of(Map.of("index", 0, "finish_reason", "stop",
                                "message", Map.of("role", "assistant", "content", VALID))))),
                        MediaType.APPLICATION_JSON));

        mvc.perform(audio()).andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .jsonPath("$.confirmationToken").isString());
        stub.server().verify();
        assertThat(proposals.count()).isEqualTo(1);
        assertThat(transactions.count()).isZero();
    }

    @Test
    void opensAtThreeFailuresInFiveCallsAndSkipsGroqWhileOpen() throws Exception {
        for (int call = 0; call < 2; call++) {
            expectTranscription();
            expectGroqClarification();
        }
        for (int call = 0; call < 3; call++) {
            expectTranscription();
            stub.server().expect(requestTo(CHAT)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
            stub.server().expect(requestTo(GEMINI)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        }
        expectTranscription();
        stub.server().expect(requestTo(GEMINI))
                .andExpect(jsonPath("$.contents[0].parts[0].text", containsString(TRANSCRIPT)))
                .andExpect(jsonPath("$.contents[0].parts[0].text", containsString("2026-11-23")))
                .andRespond(withSuccess(JSON.writeValueAsString(Map.of("candidates", List.of(
                        Map.of("content", Map.of("parts", List.of(Map.of("text", CLARIFICATION))))))),
                        MediaType.APPLICATION_JSON));

        for (int call = 0; call < 2; call++) {
            mvc.perform(audio()).andExpect(status().isOk());
        }
        for (int call = 0; call < 2; call++) {
            mvc.perform(audio()).andExpect(status().isServiceUnavailable());
        }
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
        mvc.perform(audio()).andExpect(status().isServiceUnavailable());
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);
        assertThat(breaker.getMetrics().getFailureRate()).isEqualTo(60.0f);
        mvc.perform(audio()).andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .jsonPath("$.intent").value("CLARIFICATION_NEEDED"));
        stub.server().verify();
        assertThat(breaker.getMetrics().getNumberOfNotPermittedCalls()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void halfOpenProbeClosesOrReopensTheCircuit(boolean success) throws Exception {
        breaker.transitionToOpenState();
        breaker.transitionToHalfOpenState();
        expectTranscription();
        if (success) {
            expectGroqClarification();
        } else {
            stub.server().expect(requestTo(CHAT)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
            stub.server().expect(requestTo(GEMINI)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        }

        mvc.perform(audio()).andExpect(success ? status().isOk() : status().isServiceUnavailable());

        assertThat(breaker.getState()).isEqualTo(success ? CircuitBreaker.State.CLOSED : CircuitBreaker.State.OPEN);
        stub.server().verify();
    }

    @ParameterizedTest
    @EnumSource(value = HttpStatus.class, names = {"UNAUTHORIZED", "BAD_REQUEST"})
    void ignoresCredentialAndRequestErrors(HttpStatus error) throws Exception {
        for (int call = 0; call < 5; call++) {
            expectTranscription();
            stub.server().expect(requestTo(CHAT)).andRespond(withStatus(error));
        }
        for (int call = 0; call < 5; call++) {
            mvc.perform(audio()).andExpect(status().isServiceUnavailable());
        }

        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
        assertThat(breaker.getMetrics().getNumberOfBufferedCalls()).isZero();
        stub.server().verify();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void bothUnavailableReturnExistingPublicErrorWithoutAdditionalRequests(boolean timeout) throws Exception {
        stub.server().expect(requestTo(AUDIO)).andRespond(withException(new SocketTimeoutException("first timeout")));
        expectTranscription();
        stub.server().expect(requestTo(CHAT)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        stub.server().expect(requestTo(GEMINI))
                .andRespond(timeout ? withException(new SocketTimeoutException("Gemini timeout"))
                        : withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        mvc.perform(audio()).andExpect(status().isServiceUnavailable())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .jsonPath("$.error").value("AI_SERVICE_UNAVAILABLE"));
        stub.server().verify();
        assertThat(proposals.count()).isZero();
        assertThat(transactions.count()).isZero();
    }

    private void expectTranscription() {
        stub.server().expect(requestTo(AUDIO))
                .andRespond(withSuccess("{\"text\":\"" + TRANSCRIPT + "\"}", MediaType.APPLICATION_JSON));
    }

    private void expectGroqClarification() {
        stub.server().expect(requestTo(CHAT)).andRespond(withSuccess(JSON.writeValueAsString(Map.of(
                "choices", List.of(Map.of("index", 0, "finish_reason", "stop",
                        "message", Map.of("role", "assistant", "content", CLARIFICATION))))),
                MediaType.APPLICATION_JSON));
    }

    private static MockMultipartHttpServletRequestBuilder audio() {
        return multipart("/transactions/ai")
                .file(new MockMultipartFile("file", "audio.m4a", "audio/mp4", new byte[]{1}))
                .with(authenticated(USER));
    }
}

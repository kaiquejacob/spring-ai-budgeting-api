package dio.budgeting.infrastructure.http;

import com.jayway.jsonpath.JsonPath;
import dio.budgeting.infrastructure.persistence.repository.PendingTransactionJpaRepository;
import dio.budgeting.infrastructure.persistence.repository.TransactionEntityRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.ai.openai.base-url=https://groq.invalid",
        "app.gemini.base-url=https://gemini.invalid", "app.gemini.model=test",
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
    private static final String VALID = """
            {"intent":"CREATE_TRANSACTION","description":"Reembolso","amountInCents":2590,
             "category":"GROCERIES","type":"INCOME","occurredOn":"2026-11-22"}
            """;

    @Autowired private MockMvc mvc;
    @Autowired private AiProposalDatesTest.GeminiStub stub;
    @Autowired private PendingTransactionJpaRepository proposals;
    @Autowired private TransactionEntityRepository transactions;
    @Autowired private TransactionCharacterizationTest.MutableClock clock;

    @BeforeEach
    void reset() {
        proposals.deleteAll();
        transactions.deleteAll();
        clock.reset();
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
                .andExpect(jsonPath("$.contents[0].parts[0].text", containsString(TRANSCRIPT)))
                .andExpect(jsonPath("$.contents[0].parts[0].text", containsString("2026-11-23")))
                .andExpect(jsonPath("$.contents[0].parts[1]").doesNotHaveJsonPath())
                .andRespond(withSuccess(JsonMapper.builder().build().writeValueAsString(Map.of(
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
    void validGroqResponseDoesNotCallGemini() throws Exception {
        expectTranscription();
        stub.server().expect(requestTo(CHAT))
                .andRespond(withSuccess(JsonMapper.builder().build().writeValueAsString(Map.of(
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
    void bothUnavailableReturnExistingPublicErrorWithoutAdditionalRequests() throws Exception {
        stub.server().expect(requestTo(AUDIO)).andRespond(withException(new SocketTimeoutException("first timeout")));
        expectTranscription();
        stub.server().expect(requestTo(CHAT)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        stub.server().expect(requestTo(GEMINI)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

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

    private static MockMultipartHttpServletRequestBuilder audio() {
        return multipart("/transactions/ai")
                .file(new MockMultipartFile("file", "audio.m4a", "audio/mp4", new byte[]{1}))
                .with(authenticated(USER));
    }
}

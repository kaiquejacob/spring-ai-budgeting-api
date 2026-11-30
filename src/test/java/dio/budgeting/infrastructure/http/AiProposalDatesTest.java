package dio.budgeting.infrastructure.http;

import com.jayway.jsonpath.JsonPath;
import dio.budgeting.application.proposal.DraftFields;
import dio.budgeting.application.proposal.TransactionDraftService;
import dio.budgeting.application.proposal.TransactionDraftStore.Origin;
import dio.budgeting.domain.TransactionType;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import dio.budgeting.infrastructure.persistence.repository.ConversationSessionJpaRepository;
import dio.budgeting.infrastructure.persistence.repository.PendingTransactionJpaRepository;
import dio.budgeting.infrastructure.persistence.repository.TransactionDraftJpaRepository;
import dio.budgeting.infrastructure.persistence.repository.TransactionEntityRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.audio.transcription.TranscriptionModel;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.match.MockRestRequestMatchers;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.ResourceAccessException;
import tools.jackson.databind.json.JsonMapper;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static dio.budgeting.infrastructure.http.AuthenticatedTestSession.authenticated;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "app.gemini.base-url=https://gemini.example", "app.gemini.model=test", "app.gemini.api-key=compare-fixture",
        "app.ai.chat.audio-json-schema-enabled=true", "app.gemini.receipt-json-schema-enabled=true"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({TransactionCharacterizationTest.MutableClockConfiguration.class, AiProposalDatesTest.GeminiStubConfig.class})
class AiProposalDatesTest {

    private static final String USER = "11111111-1111-1111-1111-111111111111";
    private static final String YESTERDAY = "2026-11-22T03:00:00Z";
    private static final String CREATE_FIELDS = """
            "intent":"CREATE_TRANSACTION","description":"Compra","amountInCents":2590,"category":"GROCERIES"
            """;

    @Autowired private MockMvc mvc;
    @Autowired private TransactionEntityRepository transactions;
    @Autowired private PendingTransactionJpaRepository proposals;
    @Autowired private TransactionDraftJpaRepository drafts;
    @Autowired private TransactionDraftService draftService;
    @Autowired private ConversationSessionJpaRepository sessions;
    @Autowired private TransactionCharacterizationTest.MutableClock clock;
    @Autowired private GeminiStub gemini;
    @Autowired private CircuitBreaker breaker;
    @MockitoBean private OpenAiChatModel comparisonGroq;
    @MockitoBean(name = "groqAudioInterpretationModel") private OpenAiChatModel groq;
    @MockitoBean(name = "groqAudioTranscriptionModel") private TranscriptionModel transcription;

    @BeforeEach
    void reset() {
        transactions.deleteAll();
        proposals.deleteAll();
        drafts.deleteAll();
        sessions.deleteAll();
        clock.reset();
        breaker.reset();
        gemini.server().reset();
    }

    @Test
    void openCircuitWithoutFallbackKeepsThePublicErrorAndSkipsInterpretation() throws Exception {
        breaker.transitionToOpenState();
        when(transcription.transcribe(any(Resource.class))).thenReturn("Compra");

        mvc.perform(multipart("/transactions/ai").file(audio()).with(authenticated(USER)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("AI_SERVICE_UNAVAILABLE"));

        verify(transcription, times(1)).transcribe(any(Resource.class));
        verifyNoInteractions(groq);
        gemini.server().verify();
        assertThat(breaker.getMetrics().getNumberOfNotPermittedCalls()).isEqualTo(1);
        assertThat(proposals.count()).isZero();
        assertThat(transactions.count()).isZero();
    }

    @Test
    void retriesGroqWithoutTranscribingAgain() throws Exception {
        when(transcription.transcribe(any(Resource.class))).thenReturn("Compra");
        when(groq.call(any(Prompt.class)))
                .thenThrow(new ResourceAccessException("timeout", new java.net.SocketTimeoutException()))
                .thenReturn(groqResponse("{" + CREATE_FIELDS + "}"));

        mvc.perform(multipart("/transactions/ai").file(audio()).with(authenticated(USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmationToken").isString());

        verify(transcription, times(1)).transcribe(any(Resource.class));
        verify(groq, times(2)).call(any(Prompt.class));
    }

    @ParameterizedTest(name = "confirm by audio = {0}")
    @ValueSource(booleans = {false, true})
    void yesterdaySurvivesMidnightAndSessionReload(boolean confirmByAudio) throws Exception {
        clock.advanceSeconds(43_170);
        when(transcription.transcribe(any(Resource.class))).thenReturn("Recebi 25,90 ontem", "confirma");
        when(groq.call(any(Prompt.class))).thenReturn(
                groqResponse("{" + CREATE_FIELDS + ",\"type\":\"INCOME\",\"occurredOn\":\"2026-11-22\"}"),
                groqResponse("{\"intent\":\"CONFIRM_PENDING\"}"));

        var proposal = mvc.perform(multipart("/transactions/ai").file(audio()).with(authenticated(USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.proposedTransaction.type").value("INCOME"))
                .andExpect(jsonPath("$.proposedTransaction.occurredAt").value(YESTERDAY))
                .andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(proposal, "$.confirmationToken");
        String sessionId = JsonPath.read(proposal, "$.sessionId");
        assertThat(transactions.count()).isZero();
        assertThat(sessions.findById(UUID.fromString(sessionId)).orElseThrow().getPendingConfirmationToken())
                .isEqualTo(UUID.fromString(token));

        clock.advanceSeconds(60);
        var request = confirmByAudio
                ? multipart("/transactions/ai").file(audio()).param("sessionId", sessionId)
                : post("/transactions/{token}/confirm", token).param("sessionId", sessionId);
        var confirmed = mvc.perform(request.with(authenticated(USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.createdTransaction.type").value("INCOME"))
                .andExpect(jsonPath("$.createdTransaction.occurredAt").value(YESTERDAY))
                .andReturn().getResponse().getContentAsString();

        assertThat(transactions.findAll()).singleElement().satisfies(transaction -> {
            assertThat(transaction.getType()).isEqualTo(TransactionType.INCOME);
            assertThat(transaction.getOccurredAt()).isEqualTo(Instant.parse(YESTERDAY));
            assertThat(transaction.getCreatedAt()).isEqualTo(clock.instant());
        });
        assertThat(sessions.findById(UUID.fromString(sessionId)).orElseThrow().getPendingConfirmationToken()).isNull();
        var prompts = ArgumentCaptor.forClass(Prompt.class);
        verify(groq, times(confirmByAudio ? 2 : 1)).call(prompts.capture());
        assertThat(prompts.getAllValues().getFirst().getUserMessage().getText())
                .contains("2026-11-23", "Recebi 25,90 ontem");
        if (confirmByAudio) {
            assertThat(prompts.getValue().getUserMessage().getText()).contains("2026-11-24", "confirma");
        } else {
            System.out.println("Proposal JSON: " + proposal);
            System.out.println("Confirmed JSON: " + confirmed);
        }
    }

    @Test
    void supermarketAudioUsesTheExplicitJsonContractAndCreatesAnExpenseProposal() throws Exception {
        var phrase = "Hoje gastei duzentos reais no supermercado com compras da semana";
        when(transcription.transcribe(any(Resource.class))).thenReturn(phrase);
        when(groq.call(any(Prompt.class))).thenReturn(groqResponse("""
                {"intent":"CREATE_TRANSACTION","description":"Compras da semana","amountInCents":20000,
                 "category":"GROCERIES","type":"EXPENSE","occurredOn":"2026-11-23"}
                """));

        mvc.perform(multipart("/transactions/ai").file(audio()).with(authenticated(USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.proposedTransaction.amount").value(200.0))
                .andExpect(jsonPath("$.proposedTransaction.type").value("EXPENSE"))
                .andExpect(jsonPath("$.proposedTransaction.category").value("GROCERIES"))
                .andExpect(jsonPath("$.proposedTransaction.occurredAt").value("2026-11-23T03:00:00Z"));
        assertThat(proposals.count()).isEqualTo(1);
        assertThat(transactions.count()).isZero();
        var prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(groq).call(prompt.capture());
        assertThat(prompt.getValue().getUserMessage().getText())
                .contains(phrase, "amountInCents como inteiro JSON")
                .doesNotContain("Your response should be in JSON format.");
    }

    @Test
    void shoppingAudioWithValidExpenseAndAmountReportsThatNoCategoryFits() throws Exception {
        when(transcription.transcribe(any(Resource.class)))
                .thenReturn("Fui ao shopping e comprei duzentos reais em roupa");
        when(groq.call(any(Prompt.class))).thenReturn(groqResponse("""
                {"intent":"CREATE_TRANSACTION","description":"Compra de roupa","amountInCents":20000,"type":"EXPENSE"}
                """));

        mvc.perform(multipart("/transactions/ai").file(audio()).with(authenticated(USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.intent").value("CLARIFICATION_NEEDED"))
                .andExpect(jsonPath("$.transactionDraft.token").isString())
                .andExpect(jsonPath("$.transactionDraft.description").value("Compra de roupa"))
                .andExpect(jsonPath("$.transactionDraft.amountInCents").value(20000))
                .andExpect(jsonPath("$.transactionDraft.type").value("EXPENSE"))
                .andExpect(jsonPath("$.transactionDraft.category").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.transactionDraft.occurredOn").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.confirmationToken").doesNotExist());
        assertThat(proposals.count()).isZero();
        assertThat(transactions.count()).isZero();
    }

    @Test
    void audioClarificationKeepsItsMessageWhenUnusedFieldsContainObjects() throws Exception {
        when(transcription.transcribe(any(Resource.class))).thenReturn("Quero registrar uma compra");
        when(groq.call(any(Prompt.class))).thenReturn(groqResponse("""
                {"intent":"CLARIFICATION_NEEDED","type":{},"category":{},"amountInCents":{},
                 "messageToUser":"Informe o valor da transação em reais."}
                """));

        mvc.perform(multipart("/transactions/ai").file(audio()).with(authenticated(USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.intent").value("CLARIFICATION_NEEDED"))
                .andExpect(jsonPath("$.message").value("Informe o valor da transação em reais."))
                .andExpect(jsonPath("$.confirmationToken").doesNotExist());
        assertThat(proposals.count()).isZero();
        assertThat(transactions.count()).isZero();
    }

    @Test
    void confirmsReceiptWithReviewedFieldsAndListsOtherForItsOwner() throws Exception {
        clock.advanceSeconds(43_230);
        geminiReply("{" + CREATE_FIELDS + ",\"type\":\"EXPENSE\",\"occurredOn\":\"2026-11-20\"}", "2026-11-24");
        var proposal = mvc.perform(multipart("/transactions/ai/receipt").file(receipt()).with(authenticated(USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transactionDraft.type").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.transactionDraft.occurredOn").value("2026-11-20"))
                .andReturn().getResponse().getContentAsString();
        gemini.server().verify();
        assertThat(transactions.count()).isZero();
        String token = JsonPath.read(proposal, "$.transactionDraft.token");
        var reviewed = """
                {"description":"Serviço revisado","amountInCents":36000,"type":"INCOME",
                 "category":"OTHER","occurredOn":"2026-11-21"}
                """;
        mvc.perform(post("/transactions/drafts/{token}/confirm", token).with(authenticated(USER))
                        .contentType(MediaType.APPLICATION_JSON).content(reviewed.replace("36000", "\"36000\"")))
                .andExpect(status().isBadRequest());
        assertThat(drafts.count()).isEqualTo(1);
        assertThat(transactions.count()).isZero();
        mvc.perform(post("/transactions/drafts/{token}/confirm", token)
                        .with(authenticated("22222222-2222-2222-2222-222222222222"))
                        .contentType(MediaType.APPLICATION_JSON).content(reviewed))
                .andExpect(status().isNotFound());
        mvc.perform(post("/transactions/drafts/{token}/confirm", token).with(authenticated(USER))
                        .contentType(MediaType.APPLICATION_JSON).content(reviewed))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.createdTransaction.description").value("Serviço revisado"))
                .andExpect(jsonPath("$.createdTransaction.amount").value(36000.0))
                .andExpect(jsonPath("$.createdTransaction.type").value("INCOME"))
                .andExpect(jsonPath("$.createdTransaction.category").value("OTHER"))
                .andExpect(jsonPath("$.createdTransaction.occurredAt").value("2026-11-21T03:00:00Z"));
        mvc.perform(post("/transactions/drafts/{token}/confirm", token).with(authenticated(USER))
                        .contentType(MediaType.APPLICATION_JSON).content(reviewed))
                .andExpect(status().isNotFound());
        mvc.perform(get("/transactions/OTHER").with(authenticated(USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].category").value("OTHER"));
        assertThat(transactions.count()).isEqualTo(1);
        assertThat(drafts.count()).isZero();
    }

    @Test
    void expiredDraftReturns404AtExactlyFiveMinutesAndCanBeCleanedUp() throws Exception {
        var draft = draftService.create(UUID.fromString(USER), Origin.AUDIO,
                new DraftFields("Compra de roupa", 20000L, null, TransactionType.EXPENSE, null));
        assertThat(draft.expiresAt()).isEqualTo(clock.instant().plusSeconds(300));
        clock.advanceSeconds(300);

        mvc.perform(post("/transactions/drafts/{token}/confirm", draft.token()).with(authenticated(USER))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"description":"Compra de roupa","amountInCents":20000,
                                 "type":"EXPENSE","category":"OTHER","occurredOn":"2026-11-23"}
                                """))
                .andExpect(status().isNotFound());
        assertThat(transactions.count()).isZero();
        assertThat(draftService.deleteExpired()).isEqualTo(1);
        assertThat(drafts.count()).isZero();
    }

    @Test
    void completeAudioWithOmittedTypeAndDateKeepsTheLegacyDefaults() throws Exception {
        var proposal = mvc.perform(simulatedProposalRequest(false, "{" + CREATE_FIELDS + "}")
                        .with(authenticated(USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.proposedTransaction.type").value("EXPENSE"))
                .andExpect(jsonPath("$.proposedTransaction.occurredAt").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        gemini.server().verify();
        assertThat(transactions.count()).isZero();
        assertThat(proposals.count()).isEqualTo(1);
        clock.advanceSeconds(60);
        String token = JsonPath.read(proposal, "$.confirmationToken");
        mvc.perform(post("/transactions/{token}/confirm", token).with(authenticated(USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.createdTransaction.type").value("EXPENSE"))
                .andExpect(jsonPath("$.createdTransaction.occurredAt").value(clock.instant().toString()));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "\"occurredOn\":\"2026-11-24\"", "\"occurredOn\":\"2016-11-22\"",
            "\"occurredOn\":\"2026-02-30\"", "\"occurredOn\":\"22/11/2026\"",
            "\"type\":\"TRANSFER\"", "\"type\":1", "\"type\":null", "\"occurredOn\":null"
    })
    void invalidGroqFieldsAskForClarificationWithoutToken(String invalidField) throws Exception {
        when(transcription.transcribe(any(Resource.class))).thenReturn("Compra");
        when(groq.call(any(Prompt.class))).thenReturn(groqResponse("{" + CREATE_FIELDS + "," + invalidField + "}"));
        var response = mvc.perform(multipart("/transactions/ai").file(audio()).with(authenticated(USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.intent").value("CLARIFICATION_NEEDED"))
                .andExpect(jsonPath("$.confirmationToken").doesNotExist());
        if (invalidField.startsWith("\"type\"")) {
            response.andExpect(jsonPath("$.message").value("Informe se foi receita ou despesa."));
        }
        assertThat(transactions.count()).isZero();
        assertThat(sessions.findAll()).singleElement()
                .satisfies(session -> assertThat(session.getPendingConfirmationToken()).isNull());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidCreationOutputs")
    void invalidCreationOutputDoesNotCreateAProposal(String scenario, boolean receipt, String output) throws Exception {
        var response = mvc.perform(simulatedProposalRequest(receipt, output).with(authenticated(USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.intent").value("CLARIFICATION_NEEDED"))
                .andExpect(jsonPath("$.confirmationToken").doesNotExist())
                .andExpect(jsonPath("$.proposedTransaction").doesNotExist());
        if (scenario.equals("audio: text amount")) {
            response.andExpect(jsonPath("$.message").value("Informe o valor da transação em reais."));
        }
        gemini.server().verify();
        assertThat(proposals.count()).isZero();
        assertThat(transactions.count()).isZero();
        assertThat(sessions.findAll()).singleElement()
                .satisfies(session -> assertThat(session.getPendingConfirmationToken()).isNull());
    }

    static Stream<Arguments> invalidCreationOutputs() {
        var valid = "{" + CREATE_FIELDS.strip() + "}";
        var outputs = Map.ofEntries(
                Map.entry("malformed JSON", valid.substring(0, valid.length() - 1)),
                Map.entry("trailing JSON", valid + "{}"),
                Map.entry("text amount", valid.replace("2590", "\"2590\"")),
                Map.entry("decimal amount", valid.replace("2590", "2590.5")),
                Map.entry("amount out of range", valid.replace("2590", "9223372036854775808")),
                Map.entry("zero amount", valid.replace("2590", "0")),
                Map.entry("blank description", valid.replace("Compra", "   ")),
                Map.entry("long description", valid.replace("Compra", "a".repeat(256))),
                Map.entry("numeric description", valid.replace("\"Compra\"", "123")),
                Map.entry("unknown category", valid.replace("GROCERIES", "UNKNOWN")),
                Map.entry("numeric category", valid.replace("\"GROCERIES\"", "0")),
                Map.entry("null type", valid.replace("}", ",\"type\":null}")),
                Map.entry("null date", valid.replace("}", ",\"occurredOn\":null}")),
                Map.entry("missing description", valid.replace("\"description\":\"Compra\",", "")),
                Map.entry("missing amount", valid.replace("\"amountInCents\":2590,", "")),
                Map.entry("missing category", valid.replace(",\"category\":\"GROCERIES\"", "")));
        return outputs.entrySet().stream().flatMap(entry -> Stream.of(false, true)
                .map(receipt -> Arguments.of((receipt ? "receipt: " : "audio: ") + entry.getKey(),
                        receipt, entry.getValue())));
    }

    private MockMultipartHttpServletRequestBuilder simulatedProposalRequest(
            boolean receipt, String output) throws Exception {
        if (receipt) {
            geminiReply(output, "2026-11-23");
            return multipart("/transactions/ai/receipt").file(receipt());
        }
        when(transcription.transcribe(any(Resource.class))).thenReturn("Compra");
        when(groq.call(any(Prompt.class))).thenReturn(groqResponse(output));
        return multipart("/transactions/ai").file(audio());
    }

    @Test
    void invalidGeminiFieldsAskForClarificationWithoutToken() throws Exception {
        geminiReply("{" + CREATE_FIELDS + ",\"occurredOn\":\"2026-11-24\"}", "2026-11-23");
        mvc.perform(multipart("/transactions/ai/receipt").file(receipt()).with(authenticated(USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.intent").value("CLARIFICATION_NEEDED"))
                .andExpect(jsonPath("$.confirmationToken").doesNotExist());
        gemini.server().verify();
        assertThat(transactions.count()).isZero();
    }

    @Test
    void ignoresProposalFieldsForQueries() throws Exception {
        when(transcription.transcribe(any(Resource.class))).thenReturn("Liste compras de mercado");
        when(groq.call(any(Prompt.class))).thenReturn(groqResponse("""
                {"intent":"LIST_TRANSACTIONS","category":"GROCERIES","type":"TRANSFER","occurredOn":{}}
                """));
        mvc.perform(multipart("/transactions/ai").file(audio()).with(authenticated(USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.intent").value("LIST_TRANSACTIONS"))
                .andExpect(jsonPath("$.confirmationToken").doesNotExist());
    }

    @Test
    void providerComparisonKeepsItsOriginalResponseContract() throws Exception {
        var result = "{" + CREATE_FIELDS + ",\"type\":\"TRANSFER\",\"occurredOn\":\"2026-12-31\"}";
        when(comparisonGroq.call(any(Prompt.class))).thenReturn(groqResponse(result));
        gemini.server().expect(requestTo("https://gemini.example/models/test:generateContent"))
                .andExpect(MockRestRequestMatchers.header("x-goog-api-key", "compare-fixture"))
                .andExpect(MockRestRequestMatchers.jsonPath("$.contents[0].parts[0].text",
                        containsString("Comprei no mercado")))
                .andExpect(MockRestRequestMatchers.jsonPath("$.systemInstruction").doesNotHaveJsonPath())
                .andExpect(MockRestRequestMatchers.jsonPath("$.generationConfig.responseMimeType")
                        .value("application/json"))
                .andExpect(MockRestRequestMatchers.jsonPath("$.generationConfig.responseJsonSchema")
                        .doesNotHaveJsonPath())
                .andRespond(withSuccess(geminiBody(result), MediaType.APPLICATION_JSON));

        mvc.perform(post("/transactions/ai/compare").with(authenticated(USER))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"Comprei no mercado\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groqResponse.intent").value("CREATE_TRANSACTION"))
                .andExpect(jsonPath("$.geminiResponse.intent").value("CREATE_TRANSACTION"))
                .andExpect(jsonPath("$.groqResponse.type").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.groqResponse.occurredAt").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.geminiResponse.type").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.geminiResponse.occurredAt").doesNotHaveJsonPath());
        gemini.server().verify();
        var prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(comparisonGroq).call(prompt.capture());
        assertThat(prompt.getValue().getUserMessage().getText())
                .contains("Comprei no mercado")
                .doesNotContain("Data local de referência", "occurredOn", "occurredAt");
    }

    @ParameterizedTest
    @ValueSource(strings = {"CLARIFICATION_NEEDED", "CREATE_TRANSACTION"})
    void computerMaintenanceReceiptReturnsADraftWithoutAssumingTheUserRole(String providerIntent) throws Exception {
        var image = Files.readAllBytes(Path.of("docs", "examples", "recibo completo teste.png"));
        geminiReply("""
                {"intent":"%s","description":"Manutenção de computador","amountInCents":35000,
                 "type":"INCOME","occurredOn":"2026-10-25","messageToUser":"Categoria indefinida."}
                """.formatted(providerIntent), "2026-11-23");

        mvc.perform(multipart("/transactions/ai/receipt")
                        .file(new MockMultipartFile("file", "recibo.png", "image/png", image))
                        .with(authenticated(USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.intent").value("CLARIFICATION_NEEDED"))
                .andExpect(jsonPath("$.transactionDraft.token").isString())
                .andExpect(jsonPath("$.transactionDraft.description").value("Manutenção de computador"))
                .andExpect(jsonPath("$.transactionDraft.amountInCents").value(35000))
                .andExpect(jsonPath("$.transactionDraft.occurredOn").value("2026-10-25"))
                .andExpect(jsonPath("$.transactionDraft.type").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.transactionDraft.category").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.confirmationToken").doesNotExist())
                .andExpect(jsonPath("$.proposedTransaction").doesNotExist());
        gemini.server().verify();
        assertThat(proposals.count()).isZero();
        assertThat(transactions.count()).isZero();
    }

    private void geminiReply(String response, String referenceDate) {
        gemini.server().expect(requestTo("https://gemini.example/models/test:generateContent"))
                .andExpect(MockRestRequestMatchers.jsonPath("$.contents[0].parts[0].text", containsString(referenceDate)))
                .andRespond(withSuccess(geminiBody(response), MediaType.APPLICATION_JSON));
    }

    private static String geminiBody(String response) {
        var body = Map.of("candidates", List.of(Map.of("content", Map.of("parts", List.of(Map.of("text", response))))));
        return JsonMapper.builder().build().writeValueAsString(body);
    }

    private static ChatResponse groqResponse(String json) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(json))));
    }

    private static MockMultipartFile audio() {
        return new MockMultipartFile("file", "audio.m4a", "audio/mp4", new byte[]{1});
    }

    private static MockMultipartFile receipt() throws Exception {
        var image = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), "png", image);
        return new MockMultipartFile("file", "receipt.png", "image/png", image.toByteArray());
    }

    record GeminiStub(RestClient.Builder builder, MockRestServiceServer server) {}

    @TestConfiguration
    static class GeminiStubConfig {
        @Bean
        GeminiStub geminiStub() {
            var builder = RestClient.builder();
            return new GeminiStub(builder, MockRestServiceServer.bindTo(builder).build());
        }

        @Bean
        RestClient.Builder restClientBuilder(GeminiStub stub) {
            return stub.builder();
        }
    }
}

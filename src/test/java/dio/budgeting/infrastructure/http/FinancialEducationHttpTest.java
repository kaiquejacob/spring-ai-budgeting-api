package dio.budgeting.infrastructure.http;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static dio.budgeting.infrastructure.http.AuthenticatedTestSession.authenticated;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:education-http;MODE=MySQL")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(AiProposalDatesTest.GeminiStubConfig.class)
class FinancialEducationHttpTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String PATH = "/education/ask";
    private static final String QUESTION = "Para que serve um orçamento pessoal?";
    private static final String ACCOUNT = "12f2438e-8c29-46fa-bcf9-41e1e4c0e199";
    private static final List<JsonNode> generationRequests = new CopyOnWriteArrayList<>();
    private static HttpServer server;
    private static volatile int embeddingStatus;
    private static volatile int generationStatus;
    private static volatile List<Integer> queryVector;
    private static volatile String completion;

    @Autowired private MockMvc mvc;

    @DynamicPropertySource
    static void ollama(DynamicPropertyRegistry registry) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/embed", FinancialEducationHttpTest::embed);
        server.createContext("/api/generate", exchange -> {
            generationRequests.add(JSON.readTree(exchange.getRequestBody().readAllBytes()));
            respond(exchange, generationStatus, Map.of("response", completion));
        });
        server.start();
        registry.add("education.ollama.port", () -> server.getAddress().getPort());
        registry.add("education.ollama.generation-model", () -> "modelo-educacao-teste");
    }

    @AfterAll
    static void stopOllama() {
        server.stop(0);
    }

    @BeforeEach
    void resetOllama() {
        embeddingStatus = 200;
        generationStatus = 200;
        queryVector = List.of(1, 0, 0);
        completion = "{}";
        generationRequests.clear();
    }

    @Test
    void returnsAnswerWithBackendSourceAndSendsOnlyPublicContext() throws Exception {
        var note = firstNote();
        complete("Um orçamento ajuda a planejar receitas e despesas.", note.path("id").asString());
        ask(QUESTION).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ANSWERED"))
                .andExpect(jsonPath("$.answer").value("Um orçamento ajuda a planejar receitas e despesas."))
                .andExpect(jsonPath("$.references.length()").value(1))
                .andExpect(jsonPath("$.references[0].id").value(note.path("id").asString()))
                .andExpect(jsonPath("$.references[0].title").value(note.path("title").asString()))
                .andExpect(jsonPath("$.references[0].institution").value(note.path("institution").asString()))
                .andExpect(jsonPath("$.references[0].section").value(note.path("section").asString()))
                .andExpect(jsonPath("$.references[0].url").value(note.path("url").asString()));

        assertThat(generationRequests).singleElement().satisfies(payload -> {
            assertThat(payload.properties()).extracting(Map.Entry::getKey)
                    .containsExactlyInAnyOrder("model", "system", "prompt", "stream", "format");
            assertThat(payload.path("model").asString()).isEqualTo("modelo-educacao-teste");
            assertThat(payload.path("stream").asBoolean()).isFalse();
            assertThat(payload.path("format").asString()).isEqualTo("json");
            assertThat(payload.path("system").asString()).contains("português", "citationIds");
            assertThat(JSON.readTree(payload.path("prompt").asString())).isEqualTo(JSON.valueToTree(Map.of(
                    "question", QUESTION, "passages", List.of(Map.of(
                            "id", note.path("id").asString(), "text", note.path("text").asString())))));
        });
    }

    @Test
    void rejectsUnknownCitationEvenWhenAnotherCitationIsValid() throws Exception {
        complete("Resposta simulada.", firstNote().path("id").asString(), "id-inexistente");
        expectPassagesWithoutAnswer();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"answer\":\" \",\"citationIds\":[\"id\"]}",
            "{\"answer\":\"Resposta sem fonte\",\"citationIds\":[]}"})
    void rejectsIncompleteGeneration(String invalidCompletion) throws Exception {
        completion = invalidCompletion;
        expectPassagesWithoutAnswer();
    }

    @Test
    void returnsInsufficientEvidenceWithoutCallingGenerator() throws Exception {
        queryVector = List.of(0, 0, 1);
        ask(QUESTION).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INSUFFICIENT_EVIDENCE"))
                .andExpect(jsonPath("$.references").isEmpty())
                .andExpect(jsonPath("$.passages").isEmpty());
        assertThat(generationRequests).isEmpty();
    }

    @Test
    void returnsPassagesWhenGeneratorIsUnavailable() throws Exception {
        generationStatus = 503;
        expectPassagesWithoutAnswer();
    }

    @Test
    void distinguishesSearchFailureFromInsufficientEvidence() throws Exception {
        embeddingStatus = 503;
        ask(QUESTION).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value("SEARCH_UNAVAILABLE"));
        assertThat(generationRequests).isEmpty();
    }

    @Test
    void requiresAuthenticatedSession() throws Exception {
        mvc.perform(post(PATH).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(body(QUESTION)))
                .andExpect(status().isUnauthorized());
        assertThat(generationRequests).isEmpty();
    }

    @Test
    void requiresCsrfEvenWithAuthenticatedSession() throws Exception {
        mvc.perform(post(PATH).with(authenticated(ACCOUNT)).with(request -> {
                            request.removeHeader("X-CSRF-TOKEN");
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON).content(body(QUESTION)))
                .andExpect(status().isForbidden());
        assertThat(generationRequests).isEmpty();
    }

    @Test
    void validatesBlankAndOversizedQuestions() throws Exception {
        ask("   ").andExpect(status().isBadRequest());
        ask("a".repeat(2001)).andExpect(status().isBadRequest());
        assertThat(generationRequests).isEmpty();
        queryVector = List.of(0, 0, 1);
        ask("a".repeat(2000)).andExpect(status().isOk());
    }

    private void expectPassagesWithoutAnswer() throws Exception {
        var note = firstNote();
        ask(QUESTION).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ANSWER_NOT_GENERATED"))
                .andExpect(jsonPath("$.answer").doesNotExist())
                .andExpect(jsonPath("$.passages[0].id").value(note.path("id").asString()))
                .andExpect(jsonPath("$.passages[0].text").value(note.path("text").asString()))
                .andExpect(jsonPath("$.references[0].url").value(note.path("url").asString()));
        assertThat(generationRequests).hasSize(1);
    }

    private ResultActions ask(String question) throws Exception {
        return mvc.perform(post(PATH).with(authenticated(ACCOUNT))
                .contentType(MediaType.APPLICATION_JSON).content(body(question)));
    }

    private static String body(String question) {
        return JSON.writeValueAsString(Map.of("question", question));
    }

    private static JsonNode firstNote() throws IOException {
        try (var resource = FinancialEducationHttpTest.class
                .getResourceAsStream("/education/financial-education-pt-br.json")) {
            return JSON.readTree(resource).get(0).path("note");
        }
    }

    private static void complete(String answer, String... ids) {
        completion = JSON.writeValueAsString(Map.of("answer", answer, "citationIds", List.of(ids)));
    }

    private static void embed(HttpExchange exchange) throws IOException {
        var request = JSON.readTree(exchange.getRequestBody().readAllBytes());
        if (!"bge-m3".equals(request.path("model").asString())) {
            respond(exchange, 400, Map.of());
            return;
        }
        var input = request.path("input");
        if (input.size() > 1) {
            var vectors = new ArrayList<List<Integer>>();
            vectors.add(List.of(1, 0, 0));
            for (int i = 1; i < input.size(); i++) {
                vectors.add(List.of(0, 1, 0));
            }
            respond(exchange, 200, Map.of("embeddings", vectors));
            return;
        }
        respond(exchange, embeddingStatus, Map.of("embeddings", List.of(queryVector)));
    }

    private static void respond(HttpExchange exchange, int status, Map<String, ?> body) throws IOException {
        try (exchange) {
            var bytes = JSON.writeValueAsString(body).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
        }
    }
}

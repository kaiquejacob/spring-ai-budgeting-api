package dio.budgeting.infrastructure.http;

import com.jayway.jsonpath.JsonPath;
import dio.budgeting.application.transaction.PersistTransactionInput;
import dio.budgeting.application.transaction.PersistTransactionUseCase;
import dio.budgeting.domain.Category;
import dio.budgeting.domain.TransactionSource;
import dio.budgeting.domain.TransactionType;
import dio.budgeting.infrastructure.persistence.repository.PendingTransactionJpaRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static dio.budgeting.infrastructure.http.AuthenticatedTestSession.authenticated;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:financial-tool-isolation;MODE=MySQL",
        "spring.ai.openai.base-url=https://groq.invalid"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({AiProposalDatesTest.GeminiStubConfig.class, TransactionCharacterizationTest.MutableClockConfiguration.class})
@Sql(scripts = "/db/migration/V7__create_conversation_exchanges.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_CLASS)
class FinancialChatToolIsolationHttpTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String COMPLETIONS = "https://groq.invalid/v1/chat/completions";
    private static final String SUM = "sum-transactions-by-category";
    private static final String BY_CATEGORY = "list-transactions-by-category";
    private static final String RECENT = "list-recent-transactions";
    private static final Instant THIS_MONTH = Instant.parse("2026-11-23T12:00:00Z");
    private static final Instant LAST_MONTH = Instant.parse("2026-10-31T12:00:00Z");

    @Autowired private MockMvc mvc;
    @Autowired private PersistTransactionUseCase persist;
    @Autowired private PendingTransactionJpaRepository proposals;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private AiProposalDatesTest.GeminiStub stub;
    @Autowired private TransactionCharacterizationTest.MutableClock clock;

    @Test
    void modelReceivesOnlyReadToolsAndEachAccountSeesOnlyItsOwnResults() throws Exception {
        var alice = seed("alice", 2590, 1200, 700);
        var bob = seed("bob", 8145, 3400, 950);
        var before = transactionRows();
        assertThat(before).hasSize(6);
        assertThat(proposals.count()).isZero();

        expectToolRoundTrip(alice, 25.90);
        expectToolRoundTrip(bob, 81.45);

        for (var account : List.of(alice, bob)) {
            mvc.perform(post("/transactions/ai/chat").with(authenticated(account.id().toString()))
                            .contentType(MediaType.APPLICATION_JSON).content("""
                                    {"message":"Qual o total do mercado neste mês? Liste também as compras e as últimas transações."}
                                    """))
                    .andExpect(status().isOk());
            assertThat(transactionRows()).usingRecursiveComparison().isEqualTo(before);
            assertThat(proposals.count()).isZero();
        }
        stub.server().verify();
    }

    private Account seed(String name, long currentCents, long pastCents, long otherCents) throws Exception {
        var registration = mvc.perform(post("/auth/register").with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"displayName":"Conta de teste","email":"%s@example.invalid","password":"fixture-password"}
                                """.formatted(name)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        UUID accountId = UUID.fromString(JsonPath.read(registration, "$.id"));
        var current = save(accountId, name + " mercado do mês", currentCents, Category.GROCERIES, THIS_MONTH);
        var past = save(accountId, name + " mercado anterior", pastCents, Category.GROCERIES, LAST_MONTH);
        var other = save(accountId, name + " farmácia", otherCents, Category.PHARMA, THIS_MONTH);
        return new Account(name, accountId, List.of(current, past), List.of(other, past, current));
    }

    private Entry save(UUID accountId, String description, long cents, Category category, Instant occurredAt) {
        clock.advanceSeconds(1);
        var created = persist.execute(new PersistTransactionInput(
                accountId, description, cents, category, TransactionSource.MANUAL, TransactionType.EXPENSE, occurredAt));
        return new Entry(created.id(), description, cents, category.name());
    }

    private void expectToolRoundTrip(Account account, double expectedTotal) {
        stub.server().expect(requestTo(COMPLETIONS))
                .andExpect(request -> assertDefinitions(payload(request)))
                .andRespond(withSuccess(completion("tool_calls", Map.of(
                        "role", "assistant",
                        "tool_calls", List.of(
                                call(SUM, "{\"category\":\"GROCERIES\",\"period\":\"CURRENT_MONTH\"}"),
                                call(BY_CATEGORY, "{\"category\":\"GROCERIES\"}"),
                                call(RECENT, "{}")))), MediaType.APPLICATION_JSON));

        stub.server().expect(requestTo(COMPLETIONS))
                .andExpect(request -> assertToolResults(payload(request), account, expectedTotal))
                .andRespond(withSuccess(completion("stop", Map.of(
                        "role", "assistant", "content", "Resposta simulada.")), MediaType.APPLICATION_JSON));
    }

    private static void assertDefinitions(JsonNode payload) {
        var tools = payload.path("tools");
        assertThat(tools.isArray()).isTrue();
        assertThat(tools).extracting(tool -> tool.path("function").path("name").asString())
                .containsExactlyInAnyOrder(SUM, BY_CATEGORY, RECENT);
        var expectedParameters = Map.of(SUM, List.of("category", "period"), BY_CATEGORY, List.of("category"),
                RECENT, List.<String>of());
        for (var tool : tools) {
            assertThat(tool.path("type").asString()).isEqualTo("function");
            var definition = tool.path("function");
            var name = definition.path("name").asString();
            var schema = definition.path("parameters");
            assertThat(schema.path("type").asString()).isEqualTo("object");
            var parameters = schema.path("properties").properties().stream().map(Map.Entry::getKey).toList();
            assertThat(parameters).as("parameters of %s", name)
                    .containsExactlyInAnyOrderElementsOf(expectedParameters.get(name));
        }
    }

    private static void assertToolResults(JsonNode payload, Account account, double expectedTotal) {
        var results = new LinkedHashMap<String, JsonNode>();
        for (var message : payload.path("messages")) {
            if ("tool".equals(message.path("role").asString())) {
                var name = message.path("tool_call_id").asString();
                assertThat(results).doesNotContainKey(name);
                results.put(name, JSON.readTree(message.path("content").asString()));
            }
        }
        assertThat(results.keySet()).containsExactlyInAnyOrder(SUM, BY_CATEGORY, RECENT);
        assertThat(results.get(SUM).isNumber()).isTrue();
        assertThat(results.get(SUM).asDouble()).isEqualTo(expectedTotal);
        var category = entries(results.get(BY_CATEGORY));
        assertThat(category).containsExactlyInAnyOrderElementsOf(account.categoryEntries());
        var recent = entries(results.get(RECENT));
        assertThat(recent).containsExactlyElementsOf(account.recentEntries());
        System.out.printf("%s | total=%s | categoria=%s | recentes=%s%n",
                account.name(), results.get(SUM), summary(category), summary(recent));
    }

    private static List<Entry> entries(JsonNode result) {
        assertThat(result.isArray()).isTrue();
        return result.valueStream().map(row -> {
            assertThat(row.path("value").isNumber()).isTrue();
            return new Entry(row.path("id").asString(), row.path("description").asString(),
                    row.path("value").decimalValue().longValueExact(), row.path("category").asString());
        }).toList();
    }

    private static List<String> summary(List<Entry> entries) {
        return entries.stream().map(entry -> entry.description() + "=" + entry.cents()).toList();
    }

    private List<Map<String, Object>> transactionRows() {
        return jdbc.queryForList("SELECT * FROM transaction_entity ORDER BY id");
    }

    private static JsonNode payload(ClientHttpRequest request) {
        return JSON.readTree(((MockClientHttpRequest) request).getBodyAsString());
    }

    private static Map<String, Object> call(String name, String arguments) {
        return Map.of("id", name, "type", "function", "function", Map.of("name", name, "arguments", arguments));
    }

    private static String completion(String reason, Map<String, Object> message) {
        return JSON.writeValueAsString(Map.of("choices", List.of(
                Map.of("index", 0, "finish_reason", reason, "message", message))));
    }

    private record Account(String name, UUID id, List<Entry> categoryEntries, List<Entry> recentEntries) {}
    private record Entry(String id, String description, long cents, String category) {}
}

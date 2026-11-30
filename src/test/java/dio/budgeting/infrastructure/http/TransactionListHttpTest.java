package dio.budgeting.infrastructure.http;

import dio.budgeting.domain.Category;
import dio.budgeting.domain.TransactionSource;
import dio.budgeting.domain.TransactionType;
import dio.budgeting.infrastructure.persistence.entity.TransactionEntity;
import dio.budgeting.infrastructure.persistence.repository.TransactionEntityRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;

import static dio.budgeting.domain.Category.AUTO;
import static dio.budgeting.domain.Category.GROCERIES;
import static dio.budgeting.domain.TransactionType.EXPENSE;
import static dio.budgeting.domain.TransactionType.INCOME;
import static dio.budgeting.infrastructure.http.AuthenticatedTestSession.authenticated;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:transaction-list;MODE=MySQL")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TransactionListHttpTest.FixedTime.class)
class TransactionListHttpTest {

    private static final String PATH = "/transactions";
    private static final UUID ALICE = new UUID(0, 101);
    private static final UUID BOB = new UUID(0, 102);
    private static final Instant NOW = Instant.parse("2026-11-16T02:30:00Z");

    @Autowired private MockMvc mvc;
    @Autowired private TransactionEntityRepository transactions;

    @Test
    void currentMonthIsDefaultAndUsesSessionAccountAndHalfOpenWindow() throws Exception {
        seed();
        mvc.perform(get(PATH).with(authenticated(ALICE.toString())).header("X-User-Id", BOB.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.items[*].id").value(contains(id(3), id(4), id(2), id(1))));
        mvc.perform(get(PATH).with(authenticated(BOB.toString())).header("X-User-Id", ALICE.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id").value(contains(id(11))));
    }

    @Test
    void rejectsAnonymousEvenWithIdentityHeader() throws Exception {
        mvc.perform(get(PATH).header("X-User-Id", ALICE.toString()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void combinesFiltersBeforePaginationAndUsesStableOrder() throws Exception {
        seed();
        var request = get(PATH).with(authenticated(ALICE.toString()))
                .param("period", "CURRENT_MONTH").param("type", "EXPENSE").param("category", "GROCERIES");
        mvc.perform(request.param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(1))
                .andExpect(jsonPath("$.hasNext").value(true))
                .andExpect(jsonPath("$.items[*].id").value(contains(id(3))))
                .andExpect(jsonPath("$.items[0].description").value("Entry 3"))
                .andExpect(jsonPath("$.items[0].type").value("EXPENSE"))
                .andExpect(jsonPath("$.items[0].category").value("GROCERIES"))
                .andExpect(jsonPath("$.items[0].amountInCents").value(300))
                .andExpect(jsonPath("$.items[0].occurredAt").value("2026-11-16T02:59:59.999999Z"))
                .andDo(result -> System.out.println("Transaction page JSON: " + result.getResponse().getContentAsString()));
        mvc.perform(request.param("page", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.items[*].id").value(contains(id(1))));
    }

    @Test
    void lastMonthIncludesBothEdgesOfPreviousLocalMonth() throws Exception {
        seed();
        mvc.perform(get(PATH).with(authenticated(ALICE.toString())).param("period", "LAST_MONTH"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id").value(contains(id(7), id(6))));
    }

    @Test
    void allTimeReturnsLegacyNullsLastAndSupportsEmptyPages() throws Exception {
        seed();
        mvc.perform(get(PATH).with(authenticated(ALICE.toString())).param("period", "ALL_TIME"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id").value(contains(
                        id(5), id(3), id(4), id(2), id(1), id(7), id(6), id(8), id(9), id(10))))
                .andExpect(jsonPath("$.items[8].occurredAt").value(nullValue()))
                .andExpect(jsonPath("$.items[8].category").value(nullValue()));
        mvc.perform(get(PATH).with(authenticated(ALICE.toString())).param("period", "ALL_TIME")
                        .param("page", "2147483647").param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.hasNext").value(false));
    }

    @ParameterizedTest
    @CsvSource({"period, TODAY", "period, ''", "type, DELETE", "type, ''", "category, UNKNOWN",
            "category, ''", "page, -1", "page, a", "page, ''", "size, 0", "size, 101", "size, 1.5", "size, ''"})
    void invalidQueryParametersReturnBadRequest(String parameter, String value) throws Exception {
        mvc.perform(get(PATH).with(authenticated(ALICE.toString())).param(parameter, value))
                .andExpect(status().isBadRequest());
    }

    private void seed() {
        save(1, ALICE, GROCERIES, EXPENSE, "2026-11-01T03:00:00Z");
        save(2, ALICE, GROCERIES, INCOME, "2026-11-02T03:00:00Z");
        save(3, ALICE, GROCERIES, EXPENSE, "2026-11-16T02:59:59.999999Z");
        save(4, ALICE, AUTO, EXPENSE, "2026-11-16T02:59:59.999999Z");
        save(5, ALICE, GROCERIES, EXPENSE, "2026-11-16T03:00:00Z");
        save(6, ALICE, GROCERIES, EXPENSE, "2026-10-01T03:00:00Z");
        save(7, ALICE, GROCERIES, EXPENSE, "2026-11-01T02:59:59.999999Z");
        save(8, ALICE, GROCERIES, EXPENSE, "2026-10-01T02:59:59.999999Z");
        save(9, ALICE, null, EXPENSE, null);
        save(10, ALICE, GROCERIES, INCOME, null);
        save(11, BOB, GROCERIES, EXPENSE, "2026-11-04T03:00:00Z");
    }

    private void save(long id, UUID owner, Category category, TransactionType type, String occurredAt) {
        transactions.save(new TransactionEntity(new UUID(0, id), "Entry " + id, id * 100, category,
                TransactionSource.MANUAL, NOW, owner, type, occurredAt == null ? null : Instant.parse(occurredAt)));
    }

    private static String id(long value) {
        return new UUID(0, value).toString();
    }

    @TestConfiguration
    static class FixedTime {
        @Bean
        @Primary
        Clock transactionListTestClock(@Value("${app.timezone}") String timezone) {
            return Clock.fixed(NOW, ZoneId.of(timezone));
        }
    }
}

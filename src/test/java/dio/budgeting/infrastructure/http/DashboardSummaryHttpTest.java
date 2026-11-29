package dio.budgeting.infrastructure.http;

import dio.budgeting.domain.Category;
import dio.budgeting.domain.TransactionSource;
import dio.budgeting.domain.TransactionType;
import dio.budgeting.infrastructure.persistence.entity.TransactionEntity;
import dio.budgeting.infrastructure.persistence.repository.TransactionEntityRepository;
import org.junit.jupiter.api.Test;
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
import static dio.budgeting.domain.Category.PHARMA;
import static dio.budgeting.domain.TransactionType.EXPENSE;
import static dio.budgeting.domain.TransactionType.INCOME;
import static dio.budgeting.infrastructure.http.AuthenticatedTestSession.authenticated;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:dashboard-summary;MODE=MySQL")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(DashboardSummaryHttpTest.FixedTime.class)
class DashboardSummaryHttpTest {

    private static final String PATH = "/dashboard/summary";
    private static final UUID ALICE = new UUID(0, 101);
    private static final UUID BOB = new UUID(0, 102);
    private static final String FROM = "2026-11-01T03:00:00Z";
    private static final String TO = "2026-12-01T03:00:00Z";
    private static final Instant NOW = Instant.parse("2026-12-01T02:30:00Z");

    @Autowired private MockMvc mvc;
    @Autowired private TransactionEntityRepository transactions;

    @Test
    void rejectsAnonymousRequestEvenWithIdentityHeader() throws Exception {
        mvc.perform(get(PATH).header("X-User-Id", ALICE.toString()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void returnsZeroTotalsAndEmptyListsForEmptyPeriod() throws Exception {
        mvc.perform(get(PATH).with(authenticated(new UUID(0, 103).toString())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.period.fromInclusive").value(FROM))
                .andExpect(jsonPath("$.period.toExclusive").value(TO))
                .andExpect(jsonPath("$.incomeInCents").value(0))
                .andExpect(jsonPath("$.expenseInCents").value(0))
                .andExpect(jsonPath("$.balanceInCents").value(0))
                .andExpect(jsonPath("$.expensesByCategory").isEmpty())
                .andExpect(jsonPath("$.recentTransactions").isEmpty());
    }

    @Test
    void summarizesOnlySessionAccountWithinLocalCalendarWindow() throws Exception {
        save(1, ALICE, GROCERIES, INCOME, 600, FROM);
        save(2, ALICE, GROCERIES, INCOME, 400, "2026-11-02T03:00:00Z");
        save(3, ALICE, GROCERIES, EXPENSE, 1000, "2026-11-05T03:00:00Z");
        save(4, ALICE, AUTO, EXPENSE, 400, "2026-11-25T03:00:00Z");
        save(5, ALICE, PHARMA, EXPENSE, 400, "2026-11-25T03:00:00Z");
        save(6, ALICE, GROCERIES, EXPENSE, 300, "2026-12-01T02:59:59.999999Z");
        save(7, ALICE, GROCERIES, INCOME, 9000, "2026-11-01T02:59:59.999999Z");
        save(8, ALICE, AUTO, EXPENSE, 8000, TO);
        save(9, ALICE, PHARMA, EXPENSE, 7000, null);
        save(10, BOB, PHARMA, EXPENSE, 555, FROM);

        mvc.perform(get(PATH).with(authenticated(ALICE.toString())).header("X-User-Id", BOB.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.period.fromInclusive").value(FROM))
                .andExpect(jsonPath("$.period.toExclusive").value(TO))
                .andExpect(jsonPath("$.incomeInCents").value(1000))
                .andExpect(jsonPath("$.expenseInCents").value(2100))
                .andExpect(jsonPath("$.balanceInCents").value(-1100))
                .andExpect(jsonPath("$.expensesByCategory[*].category").value(
                        contains("GROCERIES", "AUTO", "PHARMA")))
                .andExpect(jsonPath("$.expensesByCategory[*].amountInCents").value(
                        contains(1300, 400, 400)))
                .andExpect(jsonPath("$.recentTransactions[*].id").value(
                        contains(id(6), id(4), id(5), id(3), id(2))))
                .andExpect(jsonPath("$.recentTransactions[0].description").value("Entry 6"))
                .andExpect(jsonPath("$.recentTransactions[0].category").value("GROCERIES"))
                .andExpect(jsonPath("$.recentTransactions[0].type").value("EXPENSE"))
                .andExpect(jsonPath("$.recentTransactions[0].amountInCents").value(300))
                .andExpect(jsonPath("$.recentTransactions[0].occurredAt").value("2026-12-01T02:59:59.999999Z"))
                .andDo(result -> System.out.println("Dashboard JSON: " + result.getResponse().getContentAsString()));

        mvc.perform(get(PATH).with(authenticated(BOB.toString())).header("X-User-Id", ALICE.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.incomeInCents").value(0))
                .andExpect(jsonPath("$.expenseInCents").value(555))
                .andExpect(jsonPath("$.expensesByCategory[*].category").value(contains("PHARMA")))
                .andExpect(jsonPath("$.expensesByCategory[0].amountInCents").value(555))
                .andExpect(jsonPath("$.recentTransactions[*].id").value(contains(id(10))))
                .andExpect(jsonPath("$.recentTransactions[0].occurredAt").value(FROM));
    }

    private void save(long id, UUID owner, Category category, TransactionType type, long cents, String occurredAt) {
        transactions.save(new TransactionEntity(new UUID(0, id), "Entry " + id, cents, category,
                TransactionSource.MANUAL, NOW, owner, type, occurredAt == null ? null : Instant.parse(occurredAt)));
    }

    private static String id(long value) {
        return new UUID(0, value).toString();
    }

    @TestConfiguration
    static class FixedTime {
        @Bean
        @Primary
        Clock dashboardTestClock(@Value("${app.timezone}") String timezone) {
            return Clock.fixed(NOW, ZoneId.of(timezone));
        }
    }
}

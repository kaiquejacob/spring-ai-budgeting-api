package dio.budgeting.application.dashboard;

import dio.budgeting.application.dashboard.DashboardSummary.CategoryExpense;
import dio.budgeting.application.dashboard.DashboardSummary.Period;
import dio.budgeting.application.dashboard.DashboardSummaryReader.CategoryTotal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.UUID;

import static dio.budgeting.domain.TransactionType.EXPENSE;
import static dio.budgeting.domain.TransactionType.INCOME;

@Service
public class DashboardSummaryUseCase {

    private final DashboardSummaryReader reader;
    private final Clock clock;

    public DashboardSummaryUseCase(DashboardSummaryReader reader, Clock clock) {
        this.reader = reader;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public DashboardSummary execute(UUID userId) {
        var today = LocalDate.now(clock);
        var zone = clock.getZone();
        var period = new Period(today.withDayOfMonth(1).atStartOfDay(zone).toInstant(),
                today.plusDays(1).atStartOfDay(zone).toInstant());

        var totals = reader.totals(userId, period);
        long income = totals.stream().filter(total -> total.type() == INCOME)
                .mapToLong(CategoryTotal::amountInCents).sum();
        long expense = totals.stream().filter(total -> total.type() == EXPENSE)
                .mapToLong(CategoryTotal::amountInCents).sum();

        var expensesByCategory = totals.stream()
                .filter(total -> total.type() == EXPENSE && total.category() != null)
                .map(total -> new CategoryExpense(total.category(), total.amountInCents()))
                .sorted(Comparator.comparingLong(CategoryExpense::amountInCents).reversed()
                        .thenComparing(expenseByCategory -> expenseByCategory.category().name()))
                .toList();

        return new DashboardSummary(period, income, expense, income - expense, expensesByCategory,
                reader.recentTransactions(userId, period));
    }
}

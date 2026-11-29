package dio.budgeting.application.dashboard;

import dio.budgeting.application.dashboard.DashboardSummary.Period;
import dio.budgeting.application.dashboard.DashboardSummary.RecentTransaction;
import dio.budgeting.domain.Category;
import dio.budgeting.domain.TransactionType;

import java.util.List;
import java.util.UUID;

public interface DashboardSummaryReader {
    List<CategoryTotal> totals(UUID userId, Period period);

    List<RecentTransaction> recentTransactions(UUID userId, Period period);

    record CategoryTotal(TransactionType type, Category category, long amountInCents) {}
}

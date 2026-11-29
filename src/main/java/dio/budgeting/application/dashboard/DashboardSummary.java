package dio.budgeting.application.dashboard;

import dio.budgeting.domain.Category;
import dio.budgeting.domain.TransactionType;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record DashboardSummary(
        Period period,
        long incomeInCents,
        long expenseInCents,
        long balanceInCents,
        List<CategoryExpense> expensesByCategory,
        List<RecentTransaction> recentTransactions
) {
    public record Period(Instant fromInclusive, Instant toExclusive) {}

    public record CategoryExpense(Category category, long amountInCents) {}

    public record RecentTransaction(
            UUID id, String description, Category category, TransactionType type, long amountInCents, Instant occurredAt
    ) {}
}

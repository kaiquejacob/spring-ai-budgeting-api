package dio.budgeting.infrastructure.persistence.repository;

import dio.budgeting.application.dashboard.DashboardSummary.Period;
import dio.budgeting.application.dashboard.DashboardSummary.RecentTransaction;
import dio.budgeting.application.dashboard.DashboardSummaryReader;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
class JpaDashboardSummaryReader implements DashboardSummaryReader {

    private final TransactionEntityRepository transactions;

    JpaDashboardSummaryReader(TransactionEntityRepository transactions) {
        this.transactions = transactions;
    }

    @Override
    public List<CategoryTotal> totals(UUID userId, Period period) {
        return transactions.dashboardTotals(userId, period.fromInclusive(), period.toExclusive()).stream()
                .map(row -> new CategoryTotal(row.getType(), row.getCategory(), row.getAmountInCents()))
                .toList();
    }

    @Override
    public List<RecentTransaction> recentTransactions(UUID userId, Period period) {
        return transactions.findTop5ByUserIdAndOccurredAtGreaterThanEqualAndOccurredAtLessThanOrderByOccurredAtDescIdAsc(
                        userId, period.fromInclusive(), period.toExclusive()).stream()
                .map(row -> new RecentTransaction(row.getId(), row.getDescription(), row.getCategory(), row.getType(),
                        row.getAmount(), row.getOccurredAt()))
                .toList();
    }
}

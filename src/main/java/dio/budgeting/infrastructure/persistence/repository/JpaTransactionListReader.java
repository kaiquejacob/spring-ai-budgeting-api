package dio.budgeting.infrastructure.persistence.repository;

import dio.budgeting.application.transaction.ListTransactionsUseCase.Item;
import dio.budgeting.application.transaction.TransactionListReader;
import dio.budgeting.domain.Category;
import dio.budgeting.domain.OccurrenceWindow;
import dio.budgeting.domain.TransactionType;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
class JpaTransactionListReader implements TransactionListReader {

    private final TransactionEntityRepository transactions;

    JpaTransactionListReader(TransactionEntityRepository transactions) {
        this.transactions = transactions;
    }

    @Override
    public List<Item> find(UUID userId, OccurrenceWindow window, TransactionType type, Category category,
                           long offset, int limit) {
        return transactions.listForAccount(userId, window == null ? null : window.fromInclusive(),
                        window == null ? null : window.toExclusive(), type == null ? null : type.name(),
                        category == null ? null : category.name(), offset, limit)
                .stream()
                .map(row -> new Item(row.getId(), row.getDescription(), row.getCategory(), row.getType(),
                        row.getAmount(), row.getOccurredAt()))
                .toList();
    }
}

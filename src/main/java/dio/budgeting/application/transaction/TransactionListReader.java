package dio.budgeting.application.transaction;

import dio.budgeting.application.transaction.ListTransactionsUseCase.Item;
import dio.budgeting.domain.Category;
import dio.budgeting.domain.OccurrenceWindow;
import dio.budgeting.domain.TransactionType;

import java.util.List;
import java.util.UUID;

public interface TransactionListReader {
    List<Item> find(UUID userId, OccurrenceWindow window, TransactionType type, Category category, long offset, int limit);
}

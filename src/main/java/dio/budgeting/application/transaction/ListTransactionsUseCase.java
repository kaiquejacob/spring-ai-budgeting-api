package dio.budgeting.application.transaction;

import dio.budgeting.domain.Category;
import dio.budgeting.domain.OccurrenceWindow;
import dio.budgeting.domain.TransactionType;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class ListTransactionsUseCase {

    private final TransactionListReader reader;
    private final Clock clock;

    public ListTransactionsUseCase(TransactionListReader reader, Clock clock) {
        this.reader = reader;
        this.clock = clock;
    }

    public Page execute(UUID userId, Period period, TransactionType type, Category category, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new IllegalArgumentException("page deve ser maior ou igual a 0 e size deve estar entre 1 e 100.");
        }
        var window = switch (period) {
            case CURRENT_MONTH -> OccurrenceWindow.currentMonth(clock);
            case LAST_MONTH -> OccurrenceWindow.lastMonth(clock);
            case ALL_TIME -> null;
        };
        var rows = reader.find(userId, window, type, category, (long) page * size, size + 1);
        boolean hasNext = rows.size() > size;
        return new Page(hasNext ? rows.subList(0, size) : rows, page, size, hasNext);
    }

    public enum Period { CURRENT_MONTH, LAST_MONTH, ALL_TIME }

    public record Page(List<Item> items, int page, int size, boolean hasNext) {}

    public record Item(UUID id, String description, Category category, TransactionType type,
                       long amountInCents, Instant occurredAt) {}
}

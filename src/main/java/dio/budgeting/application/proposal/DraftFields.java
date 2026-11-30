package dio.budgeting.application.proposal;

import dio.budgeting.domain.Category;
import dio.budgeting.domain.TransactionType;

import java.time.LocalDate;

public record DraftFields(String description, Long amountInCents, LocalDate occurredOn,
                          TransactionType type, Category category) {

    public boolean hasExtractedDetails() {
        return description != null || amountInCents != null || occurredOn != null || type != null || category != null;
    }
}

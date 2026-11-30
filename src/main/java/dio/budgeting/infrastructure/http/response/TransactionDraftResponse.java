package dio.budgeting.infrastructure.http.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import dio.budgeting.application.proposal.TransactionDraftStore.Draft;
import dio.budgeting.domain.Category;
import dio.budgeting.domain.TransactionType;

import java.time.LocalDate;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record TransactionDraftResponse(UUID token, String description, Long amountInCents,
                                       LocalDate occurredOn, TransactionType type, Category category) {

    public static TransactionDraftResponse from(Draft draft) {
        var fields = draft.fields();
        return new TransactionDraftResponse(draft.token(), fields.description(), fields.amountInCents(),
                fields.occurredOn(), fields.type(), fields.category());
    }
}

package dio.budgeting.infrastructure.http.request;

import dio.budgeting.application.proposal.DraftFields;
import dio.budgeting.domain.Category;
import dio.budgeting.domain.TransactionType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import tools.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

public record ConfirmTransactionDraftRequest(
        @NotNull @Schema(type = "string", maxLength = 255) JsonNode description,
        @NotNull @Schema(type = "integer", format = "int64", minimum = "1") JsonNode amountInCents,
        @NotBlank @Schema(implementation = TransactionType.class) String type,
        @NotBlank @Schema(implementation = Category.class) String category,
        @NotBlank @Schema(type = "string", format = "date") String occurredOn
) {

    public DraftFields toFields() {
        if (!description.isString()) {
            throw new IllegalArgumentException("Informe uma descrição válida.");
        }
        if (!amountInCents.isIntegralNumber() || !amountInCents.canConvertToLong()) {
            throw new IllegalArgumentException("Informe um valor inteiro em centavos.");
        }
        LocalDate date;
        try {
            date = LocalDate.parse(occurredOn);
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("Informe uma data de ocorrência válida no formato yyyy-MM-dd.");
        }
        return new DraftFields(description.stringValue(), amountInCents.longValue(), date,
                TransactionType.valueOf(type), Category.valueOf(category));
    }
}

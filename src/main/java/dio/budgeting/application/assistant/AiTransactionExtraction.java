package dio.budgeting.application.assistant;

import dio.budgeting.application.ai.TransactionAiResponse;
import dio.budgeting.application.ai.TransactionIntent;
import dio.budgeting.domain.Category;
import dio.budgeting.domain.InvalidTransactionException;
import dio.budgeting.domain.Transaction;
import dio.budgeting.domain.TransactionPeriodPreset;
import dio.budgeting.domain.TransactionType;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;

record AiTransactionExtraction(
        TransactionIntent intent,
        JsonNode description,
        JsonNode amountInCents,
        JsonNode category,
        TransactionPeriodPreset period,
        String messageToUser,
        String s,
        JsonNode type,
        JsonNode occurredOn
) {
    TransactionAiResponse toResponse(ZonedDateTime reference, ObjectMapper mapper) {
        return toResponse(reference, mapper, false);
    }

    TransactionAiResponse toAudioResponse(ZonedDateTime reference, ObjectMapper mapper) {
        return toResponse(reference, mapper, true);
    }

    private TransactionAiResponse toResponse(ZonedDateTime reference, ObjectMapper mapper, boolean audio) {
        if (intent != TransactionIntent.CREATE_TRANSACTION) {
            if (audio && intent != TransactionIntent.LIST_TRANSACTIONS
                    && intent != TransactionIntent.SUM_TRANSACTIONS_BY_CATEGORY) {
                return new TransactionAiResponse(intent, null, null, null, null, messageToUser, s);
            }
            return new TransactionAiResponse(intent, mapper.treeToValue(description, String.class),
                    mapper.treeToValue(amountInCents, Long.class), mapper.treeToValue(category, Category.class),
                    period, messageToUser, s);
        }

        TransactionType transactionType;
        try {
            transactionType = type == null ? null : TransactionType.valueOf(type.asString(""));
        } catch (IllegalArgumentException exception) {
            return clarification("Informe se foi receita ou despesa.");
        }

        LocalDate date = null;
        if (occurredOn != null) {
            var text = occurredOn.asString("");
            if (!text.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
                return clarification("Informe uma data de ocorrência válida no formato yyyy-MM-dd.");
            }
            try {
                date = LocalDate.parse(text);
            } catch (DateTimeParseException exception) {
                return clarification("Informe uma data de ocorrência válida no formato yyyy-MM-dd.");
            }
            var today = reference.toLocalDate();
            if (date.isAfter(today) || date.isBefore(today.minusYears(10))) {
                return clarification("Informe uma data de ocorrência entre hoje e os últimos 10 anos.");
            }
        }

        if (amountInCents == null || !amountInCents.isIntegralNumber() || !amountInCents.canConvertToLong()) {
            return clarification("Informe o valor da transação em reais.");
        }
        var amount = amountInCents.longValue();
        if (audio && amount > 0 && (category == null || category.isNull())) {
            return clarification("Ainda não há uma categoria para esta compra. As categorias disponíveis são "
                    + Category.labelsInPortuguese() + ".");
        }
        var transactionDescription = description != null && description.isString() ? description.stringValue() : null;
        Category transactionCategory;
        try {
            transactionCategory = category != null && category.isString()
                    ? Category.valueOf(category.stringValue()) : null;
        } catch (IllegalArgumentException exception) {
            return clarification("Informe uma categoria: " + Category.labelsInPortuguese() + ".");
        }
        try {
            Transaction.validateDetails(transactionDescription, amount, transactionCategory);
        } catch (InvalidTransactionException exception) {
            return clarification(exception.getMessage());
        }

        var occurredAt = date == null ? null : date.atStartOfDay(reference.getZone()).toInstant();
        return new TransactionAiResponse(intent, transactionDescription, amount, transactionCategory, period,
                messageToUser, s, transactionType, occurredAt);
    }

    private static TransactionAiResponse clarification(String message) {
        return new TransactionAiResponse(TransactionIntent.CLARIFICATION_NEEDED, null, null,
                null, null, message, "Não há uma proposta válida para confirmar. Gere uma nova proposta.");
    }
}

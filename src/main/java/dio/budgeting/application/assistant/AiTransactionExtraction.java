package dio.budgeting.application.assistant;

import dio.budgeting.application.ai.TransactionAiResponse;
import dio.budgeting.application.ai.TransactionIntent;
import dio.budgeting.application.proposal.DraftFields;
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
    TransactionAiResponse toReceiptResponse(ZonedDateTime reference) {
        if (intent == TransactionIntent.CREATE_TRANSACTION || intent == TransactionIntent.CLARIFICATION_NEEDED) {
            var fields = draftFields(reference, false);
            if (fields.hasExtractedDetails()) {
                return forReview(fields, "Revise os dados do recibo e informe se você pagou ou recebeu.");
            }
        }
        return clarification("Não foi possível identificar a transação no recibo.");
    }

    TransactionAiResponse toAudioResponse(ZonedDateTime reference, ObjectMapper mapper) {
        var response = interpretAudio(reference, mapper);
        if ((intent == TransactionIntent.CREATE_TRANSACTION || intent == TransactionIntent.CLARIFICATION_NEEDED)
                && (response.intent() != TransactionIntent.CREATE_TRANSACTION || response.category() == Category.OTHER)) {
            var fields = draftFields(reference, true);
            if (fields.hasExtractedDetails()) {
                var message = response.messageToUser();
                return forReview(fields, message == null || message.isBlank()
                        ? "Revise os dados extraídos do áudio e complete os campos em aberto." : message);
            }
        }
        return response;
    }

    private TransactionAiResponse interpretAudio(ZonedDateTime reference, ObjectMapper mapper) {
        if (intent != TransactionIntent.CREATE_TRANSACTION) {
            if (intent != TransactionIntent.LIST_TRANSACTIONS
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
        if (amount > 0 && (category == null || category.isNull())) {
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

    private DraftFields draftFields(ZonedDateTime reference, boolean audio) {
        var detail = description == null ? null : description.asString(null);
        if (detail != null && (detail.isBlank() || detail.length() > 255)) detail = null;
        var amount = amountInCents != null && amountInCents.isIntegralNumber()
                && amountInCents.canConvertToLong() && amountInCents.longValue() > 0
                ? amountInCents.longValue() : null;
        LocalDate date = null;
        var dateText = occurredOn == null ? null : occurredOn.asString(null);
        if (dateText != null && dateText.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
            try {
                var candidate = LocalDate.parse(dateText);
                var today = reference.toLocalDate();
                if (!candidate.isAfter(today) && !candidate.isBefore(today.minusYears(10))) date = candidate;
            } catch (DateTimeParseException ignored) {
                // Keep an invalid date open for review.
            }
        }
        var suggestedCategory = enumValue(category, Category.class);
        return new DraftFields(detail, amount, date, audio ? enumValue(type, TransactionType.class) : null,
                suggestedCategory == Category.OTHER ? null : suggestedCategory);
    }

    private static <T extends Enum<T>> T enumValue(JsonNode field, Class<T> type) {
        if (field == null || !field.isString()) return null;
        try {
            return Enum.valueOf(type, field.stringValue());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static TransactionAiResponse forReview(DraftFields fields, String message) {
        return new TransactionAiResponse(TransactionIntent.CLARIFICATION_NEEDED, null, null,
                null, null, message, null, null, null, fields);
    }

    private static TransactionAiResponse clarification(String message) {
        return new TransactionAiResponse(TransactionIntent.CLARIFICATION_NEEDED, null, null,
                null, null, message, "Não há uma proposta válida para confirmar. Gere uma nova proposta.");
    }
}

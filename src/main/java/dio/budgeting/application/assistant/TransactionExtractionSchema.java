package dio.budgeting.application.assistant;

import dio.budgeting.application.ai.TransactionAiResponse.AiPeriod;
import dio.budgeting.application.ai.TransactionIntent;
import dio.budgeting.domain.Category;
import dio.budgeting.domain.TransactionType;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

final class TransactionExtractionSchema {

    static final Map<String, Object> AUDIO = schema(TransactionIntent.values());
    static final Map<String, Object> RECEIPT = schema(
            TransactionIntent.CREATE_TRANSACTION, TransactionIntent.CLARIFICATION_NEEDED);

    private TransactionExtractionSchema() {}

    private static Map<String, Object> schema(TransactionIntent... intents) {
        return Map.of(
                "type", "object",
                "required", List.of("intent"),
                "properties", Map.of(
                        "intent", stringEnum(intents),
                        "description", Map.of("type", "string"),
                        "amountInCents", Map.of("type", "integer"),
                        "category", stringEnum(Category.values()),
                        "period", Map.of("anyOf", List.of(stringEnum(AiPeriod.values()), Map.of("type", "null"))),
                        "messageToUser", Map.of("type", List.of("string", "null")),
                        "s", Map.of("type", List.of("string", "null")),
                        "type", stringEnum(TransactionType.values()),
                        "occurredOn", Map.of("type", "string", "format", "date")
                )
        );
    }

    private static Map<String, Object> stringEnum(Enum<?>[] values) {
        return Map.of("type", "string", "enum", Arrays.stream(values).map(Enum::name).toList());
    }
}

package dio.budgeting.infrastructure.http.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import dio.budgeting.application.assistant.AiIntentResult;
import dio.budgeting.application.ai.TransactionAiResponse;
import dio.budgeting.application.transaction.TransactionOutput;
import dio.budgeting.domain.TransactionPeriodPreset;

import java.util.List;
import java.util.UUID;

public record TransactionAiHttpResponse(
        String intent,
        String message,
        UUID sessionId,
        UUID confirmationToken,
        TransactionResponse proposedTransaction,
        TransactionResponse createdTransaction,
        List<TransactionResponse> transactions,
        String category,
        String period,
        Double totalAmount,
        List<TransactionResponse> recentTransactions,
        @JsonInclude(JsonInclude.Include.NON_NULL) TransactionDraftResponse transactionDraft
) {

    public static TransactionAiHttpResponse from(AiIntentResult result) {
        return switch (result) {
            case AiIntentResult.Pending pending -> pending(
                    pending.token(),
                    pending.proposal(),
                    pending.sessionId()
            );
            case AiIntentResult.Created created -> created(
                    created.output(),
                    created.sessionId()
            );
            case AiIntentResult.Clarification clarification -> clarification(
                    clarification.response(),
                    clarification.sessionId()
            );
            case AiIntentResult.Listed listed -> listed(
                    listed.transactions(),
                    listed.sessionId()
            );
            case AiIntentResult.Summarized summarized -> summarized(
                    summarized.category(),
                    summarized.period(),
                    summarized.totalInCents(),
                    summarized.sessionId()
            );
            case AiIntentResult.Recent recent -> recent(
                    recent.transactions(),
                    recent.sessionId()
            );
        };
    }

    public static TransactionAiHttpResponse pending(
            UUID token,
            TransactionAiResponse response,
            UUID sessionId
    ) {
        return new TransactionAiHttpResponse(
                response.intent().name(),
                "Confirme a transação para registrá-la.",
                sessionId,
                token,
                new TransactionResponse(
                        null,
                        response.category().name(),
                        response.description(),
                        response.amountInCents() / 100.0,
                        response.effectiveType(),
                        response.occurredAt()
                ),
                null,
                null,
                null,
                null,
                null,
                null,
                null
        );
    }

    public static TransactionAiHttpResponse created(
            TransactionOutput output,
            UUID sessionId
    ) {
        return new TransactionAiHttpResponse(
                "CREATE_TRANSACTION",
                "Transação registrada com sucesso.",
                sessionId,
                null,
                null,
                TransactionResponse.from(output),
                null,
                null,
                null,
                null,
                null,
                null
        );
    }

    public static TransactionAiHttpResponse listed(
            List<TransactionOutput> outputs,
            UUID sessionId
    ) {
        return new TransactionAiHttpResponse(
                "LIST_TRANSACTIONS",
                "Transações encontradas.",
                sessionId,
                null,
                null,
                null,
                outputs.stream().map(TransactionResponse::from).toList(),
                null,
                null,
                null,
                null,
                null
        );
    }

    public static TransactionAiHttpResponse summarized(
            dio.budgeting.domain.Category category,
            TransactionPeriodPreset period,
            long totalInCents,
            UUID sessionId
    ) {
        return new TransactionAiHttpResponse(
                "SUM_TRANSACTIONS_BY_CATEGORY",
                "Total calculado com sucesso.",
                sessionId,
                null,
                null,
                null,
                null,
                category.name(),
                period.name(),
                totalInCents / 100.0,
                null,
                null
        );
    }

    public static TransactionAiHttpResponse recent(
            List<TransactionOutput> outputs,
            UUID sessionId
    ) {
        return new TransactionAiHttpResponse(
                "LIST_RECENT_TRANSACTIONS",
                "Últimas transações encontradas.",
                sessionId,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                outputs.stream().map(TransactionResponse::from).toList(),
                null
        );
    }

    public static TransactionAiHttpResponse clarification(
            TransactionAiResponse response,
            UUID sessionId
    ) {
        return clarification(response, sessionId, null);
    }

    public static TransactionAiHttpResponse clarification(
            TransactionAiResponse response, UUID sessionId, TransactionDraftResponse draft
    ) {
        return new TransactionAiHttpResponse(
                response.intent().name(),
                response.messageToUser(),
                sessionId,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                draft
        );
    }
}

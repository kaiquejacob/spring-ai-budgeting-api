package dio.budgeting.infrastructure.http;

import dio.budgeting.application.transaction.ListTransactionsUseCase;
import dio.budgeting.application.transaction.ListTransactionsUseCase.Page;
import dio.budgeting.application.transaction.ListTransactionsUseCase.Period;
import dio.budgeting.domain.Category;
import dio.budgeting.domain.TransactionType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;
import java.util.UUID;

@RestController
class TransactionListController {

    private final ListTransactionsUseCase transactions;

    TransactionListController(ListTransactionsUseCase transactions) {
        this.transactions = transactions;
    }

    @GetMapping("/transactions")
    Page list(
            @AuthenticationPrincipal(expression = "id") UUID userId,
            @RequestParam(required = false) String period,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String page,
            @RequestParam(required = false) String size
    ) {
        return transactions.execute(userId, Period.valueOf(Objects.requireNonNullElse(period, "CURRENT_MONTH")),
                type == null ? null : TransactionType.valueOf(type),
                category == null ? null : Category.valueOf(category),
                Integer.parseInt(Objects.requireNonNullElse(page, "0")),
                Integer.parseInt(Objects.requireNonNullElse(size, "20")));
    }
}

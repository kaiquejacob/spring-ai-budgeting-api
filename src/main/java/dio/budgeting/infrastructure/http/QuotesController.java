package dio.budgeting.infrastructure.http;

import dio.budgeting.application.quotes.GetQuotesUseCase;
import dio.budgeting.infrastructure.http.response.ErrorResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;

@RestController
class QuotesController {

    private final GetQuotesUseCase quotes;
    private final Clock clock;

    QuotesController(GetQuotesUseCase quotes, Clock clock) {
        this.quotes = quotes;
        this.clock = clock;
    }

    @GetMapping("/quotes")
    ResponseEntity<?> list() {
        return quotes.execute().<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                        .body(ErrorResponse.of(503, "QUOTES_UNAVAILABLE", "Cotações indisponíveis.", clock)));
    }
}

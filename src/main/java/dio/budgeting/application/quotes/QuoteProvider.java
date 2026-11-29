package dio.budgeting.application.quotes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface QuoteProvider {

    List<Point> closings(String currency, LocalDate from, LocalDate through);

    record Point(LocalDate date, BigDecimal value) {}

    class Unavailable extends RuntimeException {
        public Unavailable(String message, Throwable cause) {
            super(message, cause);
        }
    }
}

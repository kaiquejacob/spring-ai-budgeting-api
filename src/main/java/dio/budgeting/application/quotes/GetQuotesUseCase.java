package dio.budgeting.application.quotes;

import dio.budgeting.application.quotes.QuoteProvider.Point;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

@Service
public class GetQuotesUseCase {

    private static final Logger log = LoggerFactory.getLogger(GetQuotesUseCase.class);
    private static final Duration TTL = Duration.ofHours(1);
    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");
    private static final List<String> CURRENCIES = List.of("USD", "EUR", "GBP");

    private final QuoteProvider provider;
    private final Clock clock;
    private Snapshot last;
    private CompletableFuture<Optional<Response>> inFlight;

    public GetQuotesUseCase(QuoteProvider provider, Clock clock) {
        this.provider = provider;
        this.clock = clock;
    }

    public Optional<Response> execute() {
        CompletableFuture<Optional<Response>> attempt;
        boolean refresh;
        synchronized (this) {
            if (last != null && clock.instant().isBefore(last.fetchedAt().plus(TTL))) {
                return Optional.of(last.response(Status.CACHED));
            }
            refresh = inFlight == null;
            if (refresh) inFlight = new CompletableFuture<>();
            attempt = inFlight;
        }
        return refresh ? refresh(attempt) : attempt.join();
    }

    private Optional<Response> refresh(CompletableFuture<Optional<Response>> attempt) {
        try {
            Optional<Response> result = update();
            attempt.complete(result);
            return result;
        } catch (RuntimeException | Error failure) {
            attempt.completeExceptionally(failure);
            throw failure;
        } finally {
            synchronized (this) {
                inFlight = null;
            }
        }
    }

    private Optional<Response> update() {
        var today = LocalDate.ofInstant(clock.instant(), SAO_PAULO);
        var from = today.minusDays(29);
        try {
            var quotes = CURRENCIES.stream()
                    .map(code -> summarize(code, provider.closings(code, from, today)))
                    .toList();
            var snapshot = new Snapshot(clock.instant(), quotes);
            synchronized (this) {
                last = snapshot;
            }
            return Optional.of(snapshot.response(Status.REFRESHED));
        } catch (QuoteProvider.Unavailable failure) {
            log.warn("PTAX refresh failed: {}", failure.getMessage());
            synchronized (this) {
                return Optional.ofNullable(last).map(snapshot -> snapshot.response(Status.CACHED));
            }
        }
    }

    private static Quote summarize(String code, List<Point> series) {
        var latest = series.getLast();
        BigDecimal variation = null;
        if (series.size() > 1) {
            var previous = series.get(series.size() - 2).value();
            variation = latest.value().subtract(previous).movePointRight(2).divide(previous, 6, RoundingMode.HALF_UP);
        }
        return new Quote(code, latest.value(), latest.date(), variation, series);
    }

    private record Snapshot(Instant fetchedAt, List<Quote> quotes) {
        Response response(Status status) {
            return new Response("PTAX", "BRL", fetchedAt, status, quotes);
        }
    }

    public enum Status { REFRESHED, CACHED }

    public record Response(String source, String base, Instant fetchedAt, Status status, List<Quote> quotes) {}

    public record Quote(String code, BigDecimal value, LocalDate closingDate, BigDecimal changePercent,
                        List<Point> series) {}
}

package dio.budgeting.application.quotes;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GetQuotesUseCaseTest {

    @Test
    void concurrentRequestsShareAnInProgressRefresh() throws Exception {
        var calls = new AtomicInteger();
        var began = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var followerStarted = new CountDownLatch(1);
        QuoteProvider provider = (currency, from, through) -> {
            calls.incrementAndGet();
            if ("USD".equals(currency)) {
                began.countDown();
                try {
                    assertThat(release.await(5, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException failure) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError(failure);
                }
            }
            return List.of(new QuoteProvider.Point(through, new BigDecimal("5.123456789012345678")));
        };
        var service = new GetQuotesUseCase(provider,
                Clock.fixed(Instant.parse("2026-11-29T16:00:00Z"), ZoneOffset.UTC));

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(service::execute);
            var second = executor.submit(() -> {
                assertThat(began.await(3, TimeUnit.SECONDS)).isTrue();
                followerStarted.countDown();
                return service.execute();
            });
            try {
                assertThat(followerStarted.await(3, TimeUnit.SECONDS)).isTrue();
                assertThatThrownBy(() -> second.get(200, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
                assertThat(calls.get()).isEqualTo(1);
            } finally {
                release.countDown();
            }
            var response = first.get(3, TimeUnit.SECONDS).orElseThrow();
            assertThat(second.get(3, TimeUnit.SECONDS)).contains(response);
            assertThat(calls.get()).isEqualTo(3);
            assertThat(response.quotes().getFirst().value()).isEqualTo(new BigDecimal("5.123456789012345678"));
        }
    }
}

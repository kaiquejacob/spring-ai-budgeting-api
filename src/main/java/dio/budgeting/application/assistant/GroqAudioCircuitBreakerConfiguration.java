package dio.budgeting.application.assistant;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration(proxyBeanMethods = false)
class GroqAudioCircuitBreakerConfiguration {

    @Bean
    CircuitBreaker groqAudioCircuitBreaker() {
        var config = CircuitBreakerConfig.custom()
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(5)
                .minimumNumberOfCalls(5)
                .failureRateThreshold(60)
                // Only classified provider failures should open the circuit.
                .slowCallDurationThreshold(Duration.ofNanos(Long.MAX_VALUE))
                .waitDurationInOpenState(Duration.ofSeconds(30))
                .permittedNumberOfCallsInHalfOpenState(1)
                .ignoreException(failure -> !ProcessTransactionAudioWithRetryUseCase.isTransientProviderFailure(failure))
                .build();
        return CircuitBreaker.of("groq-audio-interpretation", config);
    }
}

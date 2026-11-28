package dio.budgeting.application.assistant;

import dio.budgeting.application.ai.AiProcessingException;
import dio.budgeting.application.ai.TransactionAiResponse;
import dio.budgeting.application.ai.TransactionIntent;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.MockClock;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.simple.SimpleConfig;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.web.client.ResourceAccessException;

import java.net.SocketTimeoutException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class AudioProviderMetricsTest {

    private static final Clock REQUEST_CLOCK = Clock.fixed(Instant.parse("2026-11-28T12:00:00Z"), ZoneOffset.UTC);
    private static final ZonedDateTime REFERENCE = ZonedDateTime.now(REQUEST_CLOCK);
    private static final ByteArrayResource AUDIO = new ByteArrayResource(new byte[]{1});
    private static final String TRANSCRIPTION = "Compra";
    private static final TransactionAiResponse CLARIFICATION = new TransactionAiResponse(
            TransactionIntent.CLARIFICATION_NEEDED, null, null, null, null, "Informe mais detalhes.", null);

    private final MockClock metricClock = new MockClock();
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry(SimpleConfig.DEFAULT, metricClock);
    private final ProcessTransactionAudioUseCase groq = mock(ProcessTransactionAudioUseCase.class);
    private final GeminiAudioInterpreter gemini = mock(GeminiAudioInterpreter.class);
    private final CircuitBreaker breaker = new GroqAudioCircuitBreakerConfiguration().groqAudioCircuitBreaker();

    @Test
    void recordsTranscriptionAndGroqResponseIncludingClarification() {
        stubTranscription();
        when(groq.interpretTranscription(TRANSCRIPTION, REFERENCE)).thenAnswer(invocation -> {
            metricClock.add(Duration.ofMillis(17));
            return CLARIFICATION;
        });

        try (var context = context(true)) {
            assertThat(context.getBean(ProcessTransactionAudioWithRetryUseCase.class).execute(AUDIO)).isSameAs(CLARIFICATION);
            assertTimer("groq", "transcription", "response", 1, 11);
            assertTimer("groq", "interpretation", "response", 1, 17);
            assertNoEvent("ai.audio.circuit.blocked");
            assertNoEvent("ai.audio.fallback");
            verifyNoInteractions(gemini);
        }
    }

    @Test
    void countsEachGroqInterpretationRetryAndTimesItsOwnOutcome() {
        stubTranscription();
        when(groq.interpretTranscription(TRANSCRIPTION, REFERENCE))
                .thenAnswer(invocation -> {
                    metricClock.add(Duration.ofMillis(23));
                    throw timeout();
                })
                .thenAnswer(invocation -> {
                    metricClock.add(Duration.ofMillis(17));
                    return CLARIFICATION;
                });

        try (var context = context(false)) {
            assertThat(context.getBean(ProcessTransactionAudioWithRetryUseCase.class).execute(AUDIO)).isSameAs(CLARIFICATION);
            assertTimer("groq", "transcription", "response", 1, 11);
            assertTimer("groq", "interpretation", "failure", 1, 23);
            assertTimer("groq", "interpretation", "response", 1, 17);
            assertNoEvent("ai.audio.circuit.blocked");
            assertNoEvent("ai.audio.fallback");
            verify(groq).transcribe(AUDIO);
            verify(groq, times(2)).interpretTranscription(TRANSCRIPTION, REFERENCE);
            verifyNoInteractions(gemini);
        }
    }

    @Test
    void countsEachTranscriptionRetry() {
        when(groq.transcribe(AUDIO))
                .thenAnswer(invocation -> {
                    metricClock.add(Duration.ofMillis(23));
                    throw timeout();
                })
                .thenAnswer(invocation -> {
                    metricClock.add(Duration.ofMillis(11));
                    return TRANSCRIPTION;
                });
        when(groq.interpretTranscription(TRANSCRIPTION, REFERENCE)).thenReturn(CLARIFICATION);

        try (var context = context(false)) {
            assertThat(context.getBean(ProcessTransactionAudioWithRetryUseCase.class).execute(AUDIO)).isSameAs(CLARIFICATION);
            assertTimer("groq", "transcription", "failure", 1, 23);
            assertTimer("groq", "transcription", "response", 1, 11);
            assertTimer("groq", "interpretation", "response", 1, 0);
            assertNoEvent("ai.audio.circuit.blocked");
            assertNoEvent("ai.audio.fallback");
            verify(groq, times(2)).transcribe(AUDIO);
            verifyNoInteractions(gemini);
        }
    }

    @Test
    void openCircuitWithoutFallbackOnlyCountsTheBlockAndTranscription() {
        breaker.transitionToOpenState();
        stubTranscription();

        try (var context = context(false)) {
            assertThatThrownBy(() -> context.getBean(ProcessTransactionAudioWithRetryUseCase.class).execute(AUDIO))
                    .isInstanceOf(AiProcessingException.class);
            assertTimer("groq", "transcription", "response", 1, 11);
            assertNoInterpretationTimer("groq");
            assertNoInterpretationTimer("gemini");
            assertEvent("ai.audio.circuit.blocked", "groq", "blocked");
            assertNoEvent("ai.audio.fallback");
            verify(groq).transcribe(AUDIO);
            verifyNoMoreInteractions(groq);
            verifyNoInteractions(gemini);
        }
    }

    @Test
    void openCircuitWithFallbackCountsOneGeminiCallAndNoGroqInterpretation() {
        breaker.transitionToOpenState();
        stubTranscription();
        when(gemini.interpret(TRANSCRIPTION, REFERENCE)).thenAnswer(invocation -> {
            metricClock.add(Duration.ofMillis(31));
            return CLARIFICATION;
        });

        try (var context = context(true)) {
            assertThat(context.getBean(ProcessTransactionAudioWithRetryUseCase.class).execute(AUDIO)).isSameAs(CLARIFICATION);
            assertTimer("groq", "transcription", "response", 1, 11);
            assertNoInterpretationTimer("groq");
            assertTimer("gemini", "interpretation", "response", 1, 31);
            assertEvent("ai.audio.circuit.blocked", "groq", "blocked");
            assertEvent("ai.audio.fallback", "gemini", "triggered");
            verify(groq).transcribe(AUDIO);
            verifyNoMoreInteractions(groq);
            verify(gemini).interpret(TRANSCRIPTION, REFERENCE);
        }
    }

    private static ResourceAccessException timeout() {
        return new ResourceAccessException("simulated timeout", new SocketTimeoutException());
    }

    private void stubTranscription() {
        when(groq.transcribe(AUDIO)).thenAnswer(invocation -> {
            metricClock.add(Duration.ofMillis(11));
            return TRANSCRIPTION;
        });
    }

    private AnnotationConfigApplicationContext context(boolean fallbackEnabled) {
        var context = new AnnotationConfigApplicationContext();
        TestPropertyValues.of("app.ai.chat.audio-gemini-fallback-enabled=" + fallbackEnabled).applyTo(context);
        context.registerBean(ProcessTransactionAudioUseCase.class, () -> groq);
        context.registerBean(GeminiAudioInterpreter.class, () -> gemini);
        context.registerBean("groqAudioCircuitBreaker", CircuitBreaker.class, () -> breaker);
        context.registerBean(Clock.class, () -> REQUEST_CLOCK);
        context.registerBean(MeterRegistry.class, () -> registry);
        context.register(ProcessTransactionAudioWithRetryUseCase.class);
        context.refresh();
        return context;
    }

    private void assertTimer(String provider, String stage, String result, long count, double millis) {
        var timer = registry.find("ai.audio.provider.call")
                .tags("provider", provider, "stage", stage, "result", result).timer();
        assertThat(timer).as("timer for %s/%s/%s", provider, stage, result).isNotNull();
        assertThat(timer.getId().getTags()).containsExactlyInAnyOrder(
                Tag.of("provider", provider), Tag.of("stage", stage), Tag.of("result", result));
        assertThat(timer.count()).isEqualTo(count);
        assertThat(timer.totalTime(TimeUnit.MILLISECONDS)).isEqualTo(millis);
    }

    private void assertNoInterpretationTimer(String provider) {
        assertThat(registry.find("ai.audio.provider.call").tags("provider", provider, "stage", "interpretation")
                .timers()).isEmpty();
    }

    private void assertNoEvent(String name) {
        assertThat(registry.find(name).counters()).isEmpty();
    }

    private void assertEvent(String name, String provider, String result) {
        var counter = registry.get(name).tags("provider", provider, "stage", "interpretation", "result", result).counter();
        assertThat(counter.getId().getTags()).containsExactlyInAnyOrder(
                Tag.of("provider", provider), Tag.of("stage", "interpretation"), Tag.of("result", result));
        assertThat(counter.count()).isEqualTo(1);
    }
}

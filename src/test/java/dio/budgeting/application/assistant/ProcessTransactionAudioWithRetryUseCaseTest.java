package dio.budgeting.application.assistant;

import dio.budgeting.application.ai.AiProcessingException;
import dio.budgeting.application.ai.TransactionAiResponse;
import dio.budgeting.application.ai.TransactionIntent;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.http.HttpStatus;

import java.net.SocketTimeoutException;
import java.net.ConnectException;
import java.net.http.HttpTimeoutException;
import java.util.stream.Stream;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProcessTransactionAudioWithRetryUseCaseTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-23T15:00:00Z"), ZoneId.of("America/Sao_Paulo"));
    private static final ZonedDateTime REFERENCE = ZonedDateTime.now(CLOCK);
    private static final String TRANSCRIPT = "Compra";

    private ProcessTransactionAudioUseCase audioUseCase;
    private GeminiAudioInterpreter gemini;
    private CircuitBreaker breaker;
    private SimpleMeterRegistry meters;
    private ProcessTransactionAudioWithRetryUseCase useCase;
    private ByteArrayResource audio;
    private TransactionAiResponse response;

    @BeforeEach
    void setUp() {
        audioUseCase = mock(ProcessTransactionAudioUseCase.class);
        gemini = mock(GeminiAudioInterpreter.class);
        breaker = new GroqAudioCircuitBreakerConfiguration().groqAudioCircuitBreaker();
        meters = new SimpleMeterRegistry();
        useCase = new ProcessTransactionAudioWithRetryUseCase(audioUseCase, gemini, breaker, meters, CLOCK, false);
        audio = new ByteArrayResource(new byte[]{1, 2, 3});
        when(audioUseCase.transcribe(audio)).thenReturn(TRANSCRIPT);
        response = new TransactionAiResponse(
                TransactionIntent.CLARIFICATION_NEEDED,
                null,
                null,
                null,
                null,
                "Informe mais detalhes.",
                null
        );
    }

    @Test
    void shouldReturnResponseWhenFirstAttemptSucceeds() {
        when(audioUseCase.interpretTranscription(TRANSCRIPT, REFERENCE)).thenReturn(response);

        assertSame(response, useCase.execute(audio));

        verify(audioUseCase).interpretTranscription(TRANSCRIPT, REFERENCE);
    }

    @Test
    void shouldRetryAfterTransientFailureAndReturnSecondResponse() {
        when(audioUseCase.interpretTranscription(TRANSCRIPT, REFERENCE))
                .thenThrow(new ResourceAccessException("temporary"))
                .thenReturn(response);

        assertSame(response, useCase.execute(audio));

        verify(audioUseCase, times(2)).interpretTranscription(TRANSCRIPT, REFERENCE);
        verify(audioUseCase).transcribe(audio);
        verifyNoInteractions(gemini);
    }

    @Test
    void shouldFailWithUnavailableMessageAfterTwoTransientFailures() {
        when(audioUseCase.interpretTranscription(TRANSCRIPT, REFERENCE))
                .thenThrow(new ResourceAccessException("first"))
                .thenThrow(new ResourceAccessException("second"));

        var exception = assertThrows(
                AiProcessingException.class,
                () -> useCase.execute(audio)
        );

        assertEquals("AI provider is unavailable after retry.", exception.getMessage());
        verify(audioUseCase, times(2)).interpretTranscription(TRANSCRIPT, REFERENCE);
    }

    @Test
    void circuitAppliesToEachAttemptAndDoesNotRetryARejectedCall() {
        when(audioUseCase.interpretTranscription(TRANSCRIPT, REFERENCE)).thenThrow(timeout());
        for (int request = 0; request < 2; request++) {
            assertThrows(AiProcessingException.class, () -> useCase.execute(audio));
        }
        assertEquals(CircuitBreaker.State.CLOSED, breaker.getState());
        assertEquals(4, breaker.getMetrics().getNumberOfFailedCalls());

        var rejectedRetry = assertThrows(AiProcessingException.class, () -> useCase.execute(audio));
        assertEquals(CallNotPermittedException.class, rejectedRetry.getCause().getClass());
        assertEquals(CircuitBreaker.State.OPEN, breaker.getState());
        assertEquals(1, breaker.getMetrics().getNumberOfNotPermittedCalls());

        var rejectedFirstAttempt = assertThrows(AiProcessingException.class, () -> useCase.execute(audio));
        assertEquals(CallNotPermittedException.class, rejectedFirstAttempt.getCause().getClass());
        assertEquals(2, breaker.getMetrics().getNumberOfNotPermittedCalls());
        verify(audioUseCase, times(4)).transcribe(audio);
        verify(audioUseCase, times(5)).interpretTranscription(TRANSCRIPT, REFERENCE);
        verifyNoInteractions(gemini);
    }

    @Test
    void shouldPropagateAiProcessingExceptionWithoutRetry() {
        var expected = new AiProcessingException("provider rejected request");
        when(audioUseCase.interpretTranscription(TRANSCRIPT, REFERENCE)).thenThrow(expected);

        var actual = assertThrows(
                AiProcessingException.class,
                () -> useCase.execute(audio)
        );

        assertSame(expected, actual);
        verify(audioUseCase).interpretTranscription(TRANSCRIPT, REFERENCE);
    }

    @Test
    void shouldWrapOtherExceptionsWithoutRetry() {
        when(audioUseCase.interpretTranscription(TRANSCRIPT, REFERENCE)).thenThrow(new IllegalStateException("unexpected"));

        var exception = assertThrows(
                AiProcessingException.class,
                () -> useCase.execute(audio)
        );

        assertEquals("Failed to process transaction audio.", exception.getMessage());
        verify(audioUseCase).interpretTranscription(TRANSCRIPT, REFERENCE);
    }

    @Test
    void retriesTranscriptionOnceBeforeInterpreting() {
        when(audioUseCase.transcribe(audio)).thenThrow(timeout()).thenReturn(TRANSCRIPT);
        when(audioUseCase.interpretTranscription(TRANSCRIPT, REFERENCE)).thenReturn(response);

        assertSame(response, withFallback().execute(audio));

        var order = inOrder(audioUseCase);
        order.verify(audioUseCase, times(2)).transcribe(audio);
        order.verify(audioUseCase).interpretTranscription(TRANSCRIPT, REFERENCE);
        verifyNoInteractions(gemini);
    }

    @Test
    void groqClarificationDoesNotCallGemini() {
        when(audioUseCase.interpretTranscription(TRANSCRIPT, REFERENCE)).thenReturn(response);

        assertSame(response, withFallback().execute(audio));

        verify(audioUseCase).transcribe(audio);
        verify(audioUseCase).interpretTranscription(TRANSCRIPT, REFERENCE);
        verifyNoInteractions(gemini);
    }

    @ParameterizedTest
    @MethodSource("transientFailures")
    void groqTransientFailureUsesGeminiOnceWithTheSameTranscriptAndReference(RuntimeException failure) {
        when(audioUseCase.interpretTranscription(TRANSCRIPT, REFERENCE)).thenThrow(failure);
        when(gemini.interpret(TRANSCRIPT, REFERENCE)).thenReturn(response);

        assertSame(response, withFallback().execute(audio));

        var order = inOrder(audioUseCase, gemini);
        order.verify(audioUseCase).transcribe(audio);
        order.verify(audioUseCase).interpretTranscription(TRANSCRIPT, REFERENCE);
        order.verify(gemini).interpret(TRANSCRIPT, REFERENCE);
        verifyNoMoreInteractions(audioUseCase, gemini);
    }

    @Test
    void unavailableProvidersProduceAiProcessingExceptionWithoutMoreAttempts() {
        when(audioUseCase.interpretTranscription(TRANSCRIPT, REFERENCE)).thenThrow(
                HttpServerErrorException.create(HttpStatus.SERVICE_UNAVAILABLE, "", null, null, null));
        when(gemini.interpret(TRANSCRIPT, REFERENCE)).thenThrow(timeout());

        assertThrows(AiProcessingException.class, () -> withFallback().execute(audio));

        verify(audioUseCase).transcribe(audio);
        verify(audioUseCase).interpretTranscription(TRANSCRIPT, REFERENCE);
        verify(gemini).interpret(TRANSCRIPT, REFERENCE);
        verifyNoMoreInteractions(audioUseCase, gemini);
    }

    @ParameterizedTest
    @EnumSource(value = HttpStatus.class, names = {"BAD_REQUEST", "UNAUTHORIZED"})
    void doesNotFallbackForNonTransientErrors(HttpStatus status) {
        when(audioUseCase.interpretTranscription(TRANSCRIPT, REFERENCE)).thenThrow(
                HttpClientErrorException.create(status, "", null, null, null));

        assertThrows(AiProcessingException.class, () -> withFallback().execute(audio));

        verify(audioUseCase).transcribe(audio);
        verify(audioUseCase).interpretTranscription(TRANSCRIPT, REFERENCE);
        verifyNoInteractions(gemini);
    }

    private ProcessTransactionAudioWithRetryUseCase withFallback() {
        return new ProcessTransactionAudioWithRetryUseCase(audioUseCase, gemini, breaker, meters, CLOCK, true);
    }

    private static ResourceAccessException timeout() {
        return new ResourceAccessException("timeout", new SocketTimeoutException());
    }

    private static Stream<RuntimeException> transientFailures() {
        return Stream.of(timeout(),
                new ResourceAccessException("timeout", new HttpTimeoutException("timeout")),
                new ResourceAccessException("connection refused", new ConnectException()),
                HttpServerErrorException.create(HttpStatus.BAD_GATEWAY, "", null, null, null),
                HttpServerErrorException.create(HttpStatus.SERVICE_UNAVAILABLE, "", null, null, null),
                HttpServerErrorException.create(HttpStatus.GATEWAY_TIMEOUT, "", null, null, null));
    }
}

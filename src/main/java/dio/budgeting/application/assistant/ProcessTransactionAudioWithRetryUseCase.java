package dio.budgeting.application.assistant;

import dio.budgeting.application.ai.AiProcessingException;
import dio.budgeting.application.ai.TransactionAiResponse;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.HttpServerErrorException;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Clock;
import java.time.ZonedDateTime;
import java.util.function.Supplier;

@Service
public class ProcessTransactionAudioWithRetryUseCase {

    private final ProcessTransactionAudioUseCase processTransactionAudioUseCase;
    private final GeminiAudioInterpreter gemini;
    private final CircuitBreaker groqAudioCircuitBreaker;
    private final Clock clock;
    private final boolean fallbackEnabled;

    public ProcessTransactionAudioWithRetryUseCase(
            ProcessTransactionAudioUseCase processTransactionAudioUseCase,
            GeminiAudioInterpreter gemini,
            @Qualifier("groqAudioCircuitBreaker") CircuitBreaker groqAudioCircuitBreaker,
            Clock clock,
            @Value("${app.ai.chat.audio-gemini-fallback-enabled:false}") boolean fallbackEnabled
    ) {
        this.processTransactionAudioUseCase = processTransactionAudioUseCase;
        this.gemini = gemini;
        this.groqAudioCircuitBreaker = groqAudioCircuitBreaker;
        this.clock = clock;
        this.fallbackEnabled = fallbackEnabled;
    }

    public TransactionAiResponse execute(Resource audio) {
        var reference = ZonedDateTime.now(clock);
        try {
            var transcription = retryOnce(() -> processTransactionAudioUseCase.transcribe(audio));
            if (!fallbackEnabled) {
                return retryOnce(() -> interpretWithGroq(transcription, reference));
            }
            return interpretWithFallback(transcription, reference);
        } catch (AiProcessingException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new AiProcessingException(
                    "Failed to process transaction audio.",
                    exception
            );
        }
    }

    private TransactionAiResponse interpretWithFallback(String transcription, ZonedDateTime reference) {
        try {
            return interpretWithGroq(transcription, reference);
        } catch (RuntimeException exception) {
            if (!(exception instanceof CallNotPermittedException) && !isTransientProviderFailure(exception)) {
                throw exception;
            }
            try {
                return gemini.interpret(transcription, reference);
            } catch (RuntimeException fallbackFailure) {
                throw new AiProcessingException("AI provider is unavailable after fallback.", fallbackFailure);
            }
        }
    }

    private TransactionAiResponse interpretWithGroq(String transcription, ZonedDateTime reference) {
        return groqAudioCircuitBreaker.executeSupplier(
                () -> processTransactionAudioUseCase.interpretTranscription(transcription, reference));
    }

    private static <T> T retryOnce(Supplier<T> attempt) {
        try {
            return attempt.get();
        } catch (RuntimeException exception) {
            if (!isRetryable(exception)) {
                throw exception;
            }
            try {
                return attempt.get();
            } catch (RuntimeException retryFailure) {
                if (isRetryable(retryFailure)) {
                    throw new AiProcessingException("AI provider is unavailable after retry.", retryFailure);
                }
                throw retryFailure;
            }
        }
    }

    private static boolean isRetryable(RuntimeException exception) {
        // The transcription model wraps transport exceptions in Spring AI 2.0.0-M4.
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof ResourceAccessException) {
                return true;
            }
        }
        return isTransientProviderFailure(exception);
    }

    static boolean isTransientProviderFailure(Throwable exception) {
        var cause = NestedExceptionUtils.getMostSpecificCause(exception);
        return cause instanceof SocketTimeoutException || cause instanceof HttpTimeoutException
                || cause instanceof ConnectException || cause instanceof HttpServerErrorException.BadGateway
                || cause instanceof HttpServerErrorException.ServiceUnavailable
                || cause instanceof HttpServerErrorException.GatewayTimeout;
    }
}

package dio.budgeting.application.education;

import java.util.List;

@FunctionalInterface
public interface FinancialEducationEmbedder {

    List<double[]> embed(List<String> texts);

    class EmbeddingServiceUnavailableException extends RuntimeException {
        public EmbeddingServiceUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    class InvalidEmbeddingResponseException extends RuntimeException {
        public InvalidEmbeddingResponseException(String message) {
            super(message);
        }
    }
}

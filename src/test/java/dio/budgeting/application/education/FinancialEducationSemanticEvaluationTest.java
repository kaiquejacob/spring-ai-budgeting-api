package dio.budgeting.application.education;

import dio.budgeting.infrastructure.ai.OllamaEducationEmbedder;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Locale;

@Tag("education-semantic-evaluation")
class FinancialEducationSemanticEvaluationTest {

    @Test
    void compareWithKeywordBaseline() throws IOException {
        try (var embedder = new OllamaEducationEmbedder()) {
            long started = System.nanoTime();
            var threshold = FinancialEducationSemanticSearch.DEFAULT_THRESHOLD;
            var search = new FinancialEducationSemanticSearch(embedder, threshold);
            System.out.printf(Locale.ROOT, "modelo=%s | limiar > %.2f | indexação em lote=%.2f ms%n",
                    OllamaEducationEmbedder.MODEL, threshold, elapsedMillis(started));
            int hits = 0;
            int emptyOutsideScope = 0;
            for (var question : FinancialEducationKeywordEvaluationTest.loadQuestions()) {
                started = System.nanoTime();
                var results = search.search(question.question());
                double latency = elapsedMillis(started);
                var retrieved = results.stream()
                        .map(result -> String.format(Locale.ROOT, "%s=%.6f", result.note().id(), result.similarity()))
                        .toList();
                if (question.expectedIds().isEmpty()) {
                    if (results.isEmpty()) {
                        emptyOutsideScope++;
                    }
                } else if (results.stream().anyMatch(result -> question.expectedIds().contains(result.note().id()))) {
                    hits++;
                }
                System.out.printf(Locale.ROOT, "%s | %s | esperados=%s | recuperados=%s | %.2f ms%n",
                        question.id(), question.question(), question.expectedIds(), retrieved, latency);
            }
            System.out.printf("Semântica: %d/8 acertos no top 3, %d/2 fora do escopo vazias.%n", hits, emptyOutsideScope);
            System.out.println("Palavras-chave (Fase 5.8): 6/8 acertos no top 3, 2/2 fora do escopo vazias.");
        }
    }

    private static double elapsedMillis(long started) {
        return (System.nanoTime() - started) / 1_000_000.0;
    }
}

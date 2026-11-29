package dio.budgeting.application.education;

import dio.budgeting.application.education.FinancialEducationEmbedder.EmbeddingServiceUnavailableException;
import dio.budgeting.application.education.FinancialEducationEmbedder.InvalidEmbeddingResponseException;
import dio.budgeting.application.education.FinancialEducationKeywordSearch.Note;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;

import static dio.budgeting.application.education.FinancialEducationSemanticSearch.DEFAULT_THRESHOLD;

public final class FinancialEducationQuestion {

    private final FinancialEducationEmbedder embedder;
    private final Generator generator;
    private FinancialEducationSemanticSearch search;

    public FinancialEducationQuestion(FinancialEducationEmbedder embedder, Generator generator) {
        this.embedder = embedder;
        this.generator = generator;
    }

    public Result ask(String question) {
        List<Note> notes;
        try {
            notes = semanticSearch().search(question).stream()
                    .map(FinancialEducationSemanticSearch.Result::note).toList();
        } catch (EmbeddingServiceUnavailableException | InvalidEmbeddingResponseException exception) {
            return new Result(Status.SEARCH_UNAVAILABLE, null, List.of(), List.of());
        }
        if (notes.isEmpty()) {
            return new Result(Status.INSUFFICIENT_EVIDENCE, null, List.of(), List.of());
        }

        var passages = notes.stream().map(note -> new Passage(note.id(), note.text())).toList();
        var references = new LinkedHashMap<String, Reference>();
        for (var note : notes) {
            references.put(note.id(), new Reference(note.id(), note.title(), note.institution(),
                    note.url(), note.section()));
        }

        return generator.generate(question, passages)
                .filter(generation -> generation.answer() != null && !generation.answer().isBlank()
                        && !generation.citationIds().isEmpty()
                        && generation.citationIds().stream().allMatch(references::containsKey))
                .map(generation -> new Result(Status.ANSWERED, generation.answer().strip(),
                        generation.citationIds().stream().distinct().map(references::get).toList(), List.of()))
                .orElseGet(() -> new Result(Status.ANSWER_NOT_GENERATED, null,
                        List.copyOf(references.values()), passages));
    }

    private synchronized FinancialEducationSemanticSearch semanticSearch() {
        if (search == null) {
            search = new FinancialEducationSemanticSearch(embedder, DEFAULT_THRESHOLD);
        }
        return search;
    }

    @FunctionalInterface
    public interface Generator {
        Optional<Generation> generate(String question, List<Passage> passages);
    }

    public enum Status {
        ANSWERED, INSUFFICIENT_EVIDENCE, ANSWER_NOT_GENERATED, SEARCH_UNAVAILABLE
    }

    public record Generation(String answer, List<String> citationIds) {}
    public record Passage(String id, String text) {}
    public record Reference(String id, String title, String institution, String url, String section) {}
    public record Result(Status status, String answer, List<Reference> references, List<Passage> passages) {}
}

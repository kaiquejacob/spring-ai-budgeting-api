package dio.budgeting.application.education;

import dio.budgeting.application.education.FinancialEducationKeywordSearch.Note;
import dio.budgeting.application.education.FinancialEducationEmbedder.InvalidEmbeddingResponseException;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class FinancialEducationSemanticSearch {

    public static final double DEFAULT_THRESHOLD = 0.55;
    private static final int RESULT_LIMIT = 3;

    private final FinancialEducationEmbedder embedder;
    private final double threshold;
    private final List<IndexedNote> index;
    private final int dimensions;

    public FinancialEducationSemanticSearch(FinancialEducationEmbedder embedder, double threshold) {
        this(FinancialEducationKeywordSearch.loadNotes(), embedder, threshold);
    }

    FinancialEducationSemanticSearch(List<Note> notes, FinancialEducationEmbedder embedder, double threshold) {
        if (!Double.isFinite(threshold) || threshold < -1 || threshold > 1) {
            throw new IllegalArgumentException("O limiar de cosseno deve estar entre -1 e 1.");
        }
        if (notes.isEmpty()) {
            throw new IllegalArgumentException("A base deve conter pelo menos uma nota.");
        }
        this.embedder = embedder;
        this.threshold = threshold;
        var vectors = embedder.embed(notes.stream().map(Note::text).toList());
        requireVectorCount(vectors, notes.size());
        var indexed = new ArrayList<IndexedNote>(notes.size());
        var first = normalize(vectors.getFirst());
        dimensions = first.length;
        indexed.add(new IndexedNote(notes.getFirst(), first));
        for (int i = 1; i < notes.size(); i++) {
            indexed.add(new IndexedNote(notes.get(i), normalizeWithExpectedDimensions(vectors.get(i))));
        }
        index = List.copyOf(indexed);
    }

    public List<Result> search(String question) {
        if (question == null || question.isBlank()) {
            return List.of();
        }
        var vectors = embedder.embed(List.of(question));
        requireVectorCount(vectors, 1);
        var query = normalizeWithExpectedDimensions(vectors.getFirst());
        return index.stream()
                .map(entry -> new Result(entry.note(), cosine(entry.normalized(), query)))
                .filter(hit -> hit.similarity() > threshold)
                .sorted(Comparator.comparingDouble(Result::similarity).reversed().thenComparing(hit -> hit.note().id()))
                .limit(RESULT_LIMIT)
                .toList();
    }

    private static void requireVectorCount(List<double[]> vectors, int expected) {
        if (vectors == null || vectors.size() != expected) {
            throw new InvalidEmbeddingResponseException("Quantidade de vetores diferente da quantidade de textos.");
        }
    }

    private double[] normalizeWithExpectedDimensions(double[] vector) {
        if (vector == null || vector.length != dimensions) {
            throw new InvalidEmbeddingResponseException("Dimensão do vetor incompatível com o índice.");
        }
        return normalize(vector);
    }

    private static double[] normalize(double[] vector) {
        if (vector == null || vector.length == 0) {
            throw new InvalidEmbeddingResponseException("Vetor ausente ou vazio.");
        }
        double norm = 0;
        for (double value : vector) {
            norm = Math.hypot(norm, value);
        }
        if (!Double.isFinite(norm) || norm == 0) {
            throw new InvalidEmbeddingResponseException("Vetor com norma nula ou não finita.");
        }
        var normalized = new double[vector.length];
        for (int i = 0; i < vector.length; i++) {
            normalized[i] = vector[i] / norm;
        }
        return normalized;
    }

    private static double cosine(double[] left, double[] right) {
        double sum = 0;
        for (int i = 0; i < left.length; i++) {
            sum += left[i] * right[i];
        }
        return Math.clamp(sum, -1.0, 1.0);
    }

    private record IndexedNote(Note note, double[] normalized) {}

    public record Result(Note note, double similarity) {}
}

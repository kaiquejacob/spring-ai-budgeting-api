package dio.budgeting.application.education;

import dio.budgeting.application.education.FinancialEducationEmbedder.EmbeddingServiceUnavailableException;
import dio.budgeting.application.education.FinancialEducationEmbedder.InvalidEmbeddingResponseException;
import dio.budgeting.application.education.FinancialEducationKeywordSearch.Note;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.data.Offset.offset;

class FinancialEducationSemanticSearchTest {

    @Test
    void embedsNotesInOneBatchAndRanksByCosineWithStableTiesAndLimit() {
        var notes = List.of(note("d"), note("b"), note("a"), note("c"));
        var calls = new ArrayList<List<String>>();
        FinancialEducationEmbedder embedder = input -> {
            calls.add(input);
            return input.size() == 4
                    ? List.of(new double[]{8, 6}, new double[]{4, 3}, new double[]{2, 0}, new double[]{3, 4})
                    : List.of(new double[]{10, 0});
        };
        var search = new FinancialEducationSemanticSearch(notes, embedder, 0.5);

        var result = search.search("pergunta");

        assertThat(result).extracting(hit -> hit.note().id()).containsExactly("a", "b", "d");
        assertThat(result.getFirst().note()).isEqualTo(notes.get(2));
        assertThat(result.get(1).similarity()).isCloseTo(0.8, offset(1e-12));
        assertThat(search.search("outra pergunta")).isEqualTo(result);
        assertThat(calls).containsExactly(List.of("texto d", "texto b", "texto a", "texto c"),
                List.of("pergunta"), List.of("outra pergunta"));
    }

    @Test
    void returnsEmptyForBlankQuestionsAndSimilarityAtOrBelowThreshold() {
        var search = new FinancialEducationSemanticSearch(List.of(note("a")),
                input -> List.of(input.getFirst().equals("texto a") ? new double[]{1, 0} : new double[]{0, 1}), 0);

        assertThat(search.search("sem evidência")).isEmpty();
        assertThat(search.search("  ")).isEmpty();
    }

    @Test
    void surfacesServiceFailureDuringIndexingAndSearch() {
        var failure = new EmbeddingServiceUnavailableException("offline", null);
        assertThatThrownBy(() -> new FinancialEducationSemanticSearch(List.of(note("a")), input -> {
            throw failure;
        }, 0.5)).isSameAs(failure);
        var search = new FinancialEducationSemanticSearch(List.of(note("a")), input -> {
            if (input.getFirst().equals("texto a")) {
                return List.of(new double[]{1});
            }
            throw failure;
        }, 0.5);
        assertThatThrownBy(() -> search.search("pergunta")).isSameAs(failure);
    }

    @Test
    void rejectsZeroNonFiniteWrongCountAndWrongDimension() {
        for (var invalid : List.of(List.<double[]>of(), List.of(new double[]{0, 0}),
                List.of(new double[]{Double.NaN, 1}))) {
            assertThatThrownBy(() -> new FinancialEducationSemanticSearch(List.of(note("a")), input -> invalid, 0.5))
                    .isInstanceOf(InvalidEmbeddingResponseException.class);
        }
        var search = new FinancialEducationSemanticSearch(List.of(note("a")),
                input -> List.of(input.getFirst().equals("texto a") ? new double[]{1, 0} : new double[]{1}), 0.5);
        assertThatThrownBy(() -> search.search("pergunta")).isInstanceOf(InvalidEmbeddingResponseException.class);
    }

    private static Note note(String id) {
        return new Note(id, "Título " + id, "Instituição", "https://example.invalid", "Seção", "texto " + id);
    }
}

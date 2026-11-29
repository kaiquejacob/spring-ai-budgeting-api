package dio.budgeting.application.education;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class FinancialEducationKeywordSearchTest {

    @Test
    void matchesWithoutCaseOrAccentDifferencesAndReturnsMetadata() {
        var entry = entry("nota-1", "orçamento", "mensal");

        assertThat(new FinancialEducationKeywordSearch(List.of(entry)).search("ORCAMENTO?"))
                .containsExactly(entry.note());
    }

    @Test
    void ranksByDistinctMatchesThenIdAndLimitsToThree() {
        var search = new FinancialEducationKeywordSearch(List.of(
                entry("d", "orçamento"), entry("c", "orçamento"),
                entry("b", "orçamento"), entry("a", "orçamento"), entry("e", "orçamento", "mensal")));

        assertThat(search.search("ORÇAMENTO orçamento mensal"))
                .extracting(FinancialEducationKeywordSearch.Note::id).containsExactly("e", "a", "b");
    }

    @Test
    void returnsNothingForUnmatchedTokensOrEmptyQueries() {
        var search = new FinancialEducationKeywordSearch(List.of(entry("nota-1", "juros")));

        assertThat(search.search("jurosidade fotossíntese")).isEmpty();
        assertThat(search.search(" ?! ")).isEmpty();
    }

    private static FinancialEducationKeywordSearch.IndexedNote entry(String id, String... keywords) {
        var note = new FinancialEducationKeywordSearch.Note(
                id, "Título de teste", "Instituição de teste", "https://example.invalid", "Seção", "Texto de teste");
        return new FinancialEducationKeywordSearch.IndexedNote(note, Set.of(keywords));
    }
}

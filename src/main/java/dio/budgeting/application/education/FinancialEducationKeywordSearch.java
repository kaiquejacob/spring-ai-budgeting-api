package dio.budgeting.application.education;

import org.springframework.core.io.ClassPathResource;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public final class FinancialEducationKeywordSearch {

    private static final int RESULT_LIMIT = 3;
    private static final String CORPUS = "education/financial-education-pt-br.json";
    private static final Pattern ACCENTS = Pattern.compile("\\p{M}+");
    private static final Pattern SEPARATORS = Pattern.compile("[^\\p{L}\\p{N}]+");

    private final List<IndexedNote> notes;

    public FinancialEducationKeywordSearch() {
        this(loadCorpus());
    }

    static List<Note> loadNotes() {
        return loadCorpus().stream().map(IndexedNote::note).toList();
    }

    FinancialEducationKeywordSearch(List<IndexedNote> notes) {
        this.notes = List.copyOf(notes);
    }

    public List<Note> search(String query) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        var queryWords = words(query);
        return notes.stream()
                .map(entry -> new Match(entry.note(), queryWords.stream().filter(entry.terms()::contains).count()))
                .filter(match -> match.score() > 0)
                .sorted(Comparator.comparingLong(Match::score).reversed().thenComparing(match -> match.note().id()))
                .limit(RESULT_LIMIT)
                .map(Match::note)
                .toList();
    }

    private static List<IndexedNote> loadCorpus() {
        try (var input = new ClassPathResource(CORPUS).getInputStream()) {
            return JsonMapper.builder().build().readValue(input, new TypeReference<>() {});
        } catch (IOException exception) {
            throw new IllegalStateException("Não foi possível carregar a base de educação financeira.", exception);
        }
    }

    private static Set<String> words(String value) {
        var decomposed = Normalizer.normalize(value.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        var normalized = ACCENTS.matcher(decomposed).replaceAll("");
        return Arrays.stream(SEPARATORS.split(normalized))
                .filter(word -> !word.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    public record Note(String id, String title, String institution, String url, String section, String text) {}

    record IndexedNote(Note note, Set<String> terms) {
        IndexedNote {
            terms = terms.stream().flatMap(term -> words(term).stream()).collect(Collectors.toUnmodifiableSet());
        }
    }

    private record Match(Note note, long score) {}
}

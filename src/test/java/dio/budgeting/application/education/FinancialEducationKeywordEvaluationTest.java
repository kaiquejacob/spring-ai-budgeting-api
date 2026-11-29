package dio.budgeting.application.education;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FinancialEducationKeywordEvaluationTest {

    @Test
    void reportsTopThreeAgainstPredefinedExpectedIds() throws IOException {
        var search = new FinancialEducationKeywordSearch();
        var questions = loadQuestions();
        assertThat(questions).hasSize(10).extracting(Question::id).doesNotHaveDuplicates();
        assertThat(questions.stream().filter(question -> question.expectedIds().isEmpty())).hasSize(2);
        int hits = 0;
        int emptyOutsideScope = 0;
        for (var question : questions) {
            var notes = search.search(question.question());
            assertThat(notes).allSatisfy(note -> {
                assertThat(note.title()).isNotBlank();
                assertThat(note.institution()).isNotBlank();
                assertThat(note.url()).startsWith("https://");
                assertThat(note.section()).isNotBlank();
                assertThat(note.text()).isNotBlank();
            });
            var retrieved = notes.stream().map(FinancialEducationKeywordSearch.Note::id).toList();
            if (question.expectedIds().isEmpty()) {
                if (retrieved.isEmpty()) {
                    emptyOutsideScope++;
                }
            } else if (retrieved.stream().anyMatch(question.expectedIds()::contains)) {
                hits++;
            }
            System.out.printf("AVALIAÇÃO %s | %s | %s | esperados=%s | recuperados=%s%n",
                    question.id(), question.kind(), question.question(), question.expectedIds(), retrieved);
        }
        System.out.printf("AVALIAÇÃO resumo | acertos no top 3=%d/8 | fora do escopo vazias=%d/2%n",
                hits, emptyOutsideScope);
        assertThat(emptyOutsideScope).isEqualTo(2);
    }

    static List<Question> loadQuestions() throws IOException {
        try (var input = new ClassPathResource("education/keyword-evaluation.json").getInputStream()) {
            return JsonMapper.builder().build().readValue(input, new TypeReference<>() {});
        }
    }

    record Question(String id, String kind, String question, List<String> expectedIds) {}
}

package dio.budgeting.infrastructure.http;

import dio.budgeting.application.education.FinancialEducationQuestion;
import dio.budgeting.application.education.FinancialEducationQuestion.Result;
import dio.budgeting.application.education.FinancialEducationQuestion.Status;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class FinancialEducationController {

    private final FinancialEducationQuestion education;

    FinancialEducationController(FinancialEducationQuestion education) {
        this.education = education;
    }

    @PostMapping("/education/ask")
    ResponseEntity<Result> ask(@Valid @RequestBody AskRequest request) {
        var result = education.ask(request.question());
        if (result.status() == Status.SEARCH_UNAVAILABLE) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(result);
        }
        return ResponseEntity.ok(result);
    }

    record AskRequest(
            @NotBlank(message = "Informe uma pergunta não vazia.")
            @Size(max = 2000, message = "A pergunta deve ter no máximo 2000 caracteres.")
            String question
    ) {}
}

package dio.budgeting.infrastructure.http;

import dio.budgeting.application.dashboard.DashboardSummary;
import dio.budgeting.application.dashboard.DashboardSummaryUseCase;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
class DashboardController {

    private final DashboardSummaryUseCase summary;

    DashboardController(DashboardSummaryUseCase summary) {
        this.summary = summary;
    }

    @GetMapping("/dashboard/summary")
    DashboardSummary summary(@AuthenticationPrincipal(expression = "id") UUID userId) {
        return summary.execute(userId);
    }
}

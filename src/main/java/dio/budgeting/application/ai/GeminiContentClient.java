package dio.budgeting.application.ai;

import java.util.Map;

public interface GeminiContentClient {

    String generateContent(Map<String, ?> payload);
}

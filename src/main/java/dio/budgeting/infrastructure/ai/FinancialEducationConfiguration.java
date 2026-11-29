package dio.budgeting.infrastructure.ai;

import dio.budgeting.application.education.FinancialEducationQuestion;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class FinancialEducationConfiguration {

    @Bean
    OllamaEducationEmbedder educationEmbedder(@Value("${education.ollama.port:11434}") int port) {
        return new OllamaEducationEmbedder(port);
    }

    @Bean
    OllamaEducationGenerator educationGenerator(
            @Value("${education.ollama.port:11434}") int port,
            @Value("${education.ollama.generation-model:}") String model) {
        return new OllamaEducationGenerator(port, model);
    }

    @Bean
    FinancialEducationQuestion financialEducationQuestion(OllamaEducationEmbedder embedder,
                                                           OllamaEducationGenerator generator) {
        return new FinancialEducationQuestion(embedder, generator);
    }
}

package dio.budgeting.application.assistant;

import dio.budgeting.application.ai.AiProcessingException;
import dio.budgeting.application.ai.TransactionAiResponse;
import dio.budgeting.application.ai.TransactionIntent;
import dio.budgeting.domain.Category;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.audio.transcription.TranscriptionModel;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.ResponseFormat;
import org.springframework.ai.retry.NonTransientAiException;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.time.ZonedDateTime;
import java.util.function.Supplier;

@Service
public class ProcessTransactionAudioUseCase {

    private static final JsonMapper EXTRACTION_MAPPER = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();
    private static final BeanOutputConverter<AiTransactionExtraction> EXTRACTION_CONVERTER =
            new BeanOutputConverter<>(AiTransactionExtraction.class, EXTRACTION_MAPPER);

    private final TranscriptionModel transcriptionModel;
    private final ChatClient chatClient;
    private final ChatClient audioChatClient;
    private final OpenAiChatOptions structuredAudioOptions;
    private static final Logger log =
            LoggerFactory.getLogger(ProcessTransactionAudioUseCase.class);

    public ProcessTransactionAudioUseCase(
            @Qualifier("groqAudioTranscriptionModel") TranscriptionModel transcriptionModel,
            @Qualifier("financialChatClient") ChatClient chatClient,
            @Qualifier("groqAudioInterpretationClient") ChatClient audioChatClient,
            @Qualifier("groqChatOptions") OpenAiChatOptions groqChatOptions,
            @Value("${app.ai.chat.audio-json-schema-enabled:false}") boolean schemaEnabled
    ) {
        this.transcriptionModel = transcriptionModel;
        this.chatClient = chatClient;
        this.audioChatClient = audioChatClient;
        this.structuredAudioOptions = schemaEnabled ? groqChatOptions.copy() : null;
        if (structuredAudioOptions != null) {
            structuredAudioOptions.setResponseFormat(ResponseFormat.builder()
                    .type(ResponseFormat.Type.JSON_SCHEMA)
                    .jsonSchema(ResponseFormat.JsonSchema.builder()
                            .name("audio_transaction_extraction")
                            .strict(false)
                            .schema(TransactionExtractionSchema.AUDIO)
                            .build())
                    .build());
        }
    }

    public String transcribe(Resource audio) {
        return transcriptionModel.transcribe(audio);
    }

    public TransactionAiResponse interpretTranscription(String transcription, ZonedDateTime reference) {
        return interpret(() -> {
            var request = audioChatClient.prompt().user(transcriptionPrompt(transcription, reference));
            if (structuredAudioOptions != null) {
                request.options(structuredAudioOptions.copy());
            }
            var content = request.call().content();
            // Use the explicit audio contract rather than a schema inferred from validation's JsonNode fields.
            var extraction = content == null ? null : EXTRACTION_CONVERTER.convert(content);
            return extraction == null ? null : extraction.toAudioResponse(reference, EXTRACTION_MAPPER);
        });
    }

    static String transcriptionPrompt(String transcription, ZonedDateTime reference) {
        return """
                            Data local de referência: %s.
                            Retorne apenas um objeto JSON. Em CREATE_TRANSACTION, envie description como texto
                            e amountInCents como inteiro JSON, sem aspas (por exemplo, "amountInCents": 20000).
                            Converta valores em reais para centavos, inclusive quando ditos por extenso:
                            "duzentos reais" ou "200 reais" correspondem a 20000.
                            Use GROCERIES para compras de supermercado, PHARMA para farmácia e AUTO para automóvel.
                            Se a transação for clara e nenhuma categoria se aplicar (por exemplo, compra de roupa),
                            mantenha CREATE_TRANSACTION e os campos identificados e omita category.
                            Nesse caso, o aplicativo vai explicar a limitação das categorias disponíveis.
                            Somente para CREATE_TRANSACTION, inclua type (INCOME ou EXPENSE) e occurredOn
                            (data civil no formato yyyy-MM-dd) quando houver evidência para cada campo.
                            "Gastei", "paguei" ou "comprei" indicam EXPENSE; "recebi" indicando entrada de dinheiro indica INCOME.
                            Resolva "hoje" como a data local de referência e "ontem" como o dia anterior.
                            Em "hoje ... compras da semana", a ocorrência é hoje. "Da semana" descreve as compras.
                            Omita cada campo cuja informação não estiver presente. Não preencha campos ausentes
                            com null ou objetos vazios. Não invente tipo nem data.
                            Para as demais intenções, omita type e occurredOn e siga as regras de consulta.
                            Escreva messageToUser em português brasileiro, em texto simples e sem códigos internos.
                            Se faltar informação para lançar, oriente a gravar ou anexar outro áudio com os dados completos.

                            Transcrição:
                            %s
                            """.formatted(reference.toLocalDate(), transcription);
    }

    public TransactionAiResponse interpret(String userMessage) {
        return interpret(() -> chatClient.prompt()
                .user(userMessage)
                .call()
                .entity(TransactionAiResponse.class));
    }

    private TransactionAiResponse interpret(Supplier<TransactionAiResponse> request) {
        try {
            return validate(request.get());
        } catch (
                NonTransientAiException
                | org.springframework.web.client.ResourceAccessException
                | RestClientResponseException
                | AiProcessingException exception
        ) {
            throw exception;
        } catch (Exception exception) {
            log.warn("Falha ao interpretar resposta da IA", exception);

            return clarification(
                    "Não consegui interpretar a solicitação. Tente novamente com mais detalhes."
            );
        }
    }

    static TransactionAiResponse validate(TransactionAiResponse response) {
        if (response == null || response.intent() == null) {
            return new TransactionAiResponse(
                    TransactionIntent.CLARIFICATION_NEEDED,
                    null,
                    null,
                    null,
                    null,
                    "Não consegui entender a solicitação. Informe se foi receita ou despesa e diga o valor.",
                    "Não há uma proposta válida para confirmar. Gere uma nova proposta.");
        }

        return switch (response.intent()) {
            case CREATE_TRANSACTION -> validateCreation(response);
            case LIST_TRANSACTIONS -> validateListing(response);
            case SUM_TRANSACTIONS_BY_CATEGORY -> validateSummary(response);
            case LIST_RECENT_TRANSACTIONS -> normalizeRecentTransactions(response);
            case CONFIRM_PENDING -> response;
            case CLARIFICATION_NEEDED, UNSUPPORTED_REQUEST ->
                    normalizeNonActionable(response);
        };
    }

    private static TransactionAiResponse normalizeNonActionable(TransactionAiResponse response) {
        if (response.draft() != null) return response;
        return new TransactionAiResponse(
                response.intent(),
                null,
                null,
                null,
                null,
                response.messageToUser(),
                "Não há uma proposta válida para confirmar. Gere uma nova proposta.");
    }

    private static TransactionAiResponse validateCreation(TransactionAiResponse response) {
        if (response.description() == null || response.description().isBlank()) {
            return clarification("Informe uma descrição para a transação.");
        }

        if (response.amountInCents() == null || response.amountInCents() <= 0) {
            return clarification("Informe um valor maior que zero.");
        }

        if (response.category() == null) {
            return clarification("Informe uma categoria: " + Category.labelsInPortuguese() + ".");
        }

        return response;
    }

    private static TransactionAiResponse validateListing(TransactionAiResponse response) {
        if (response.category() == null) {
            return clarification("Informe a categoria que deseja consultar.");
        }

        return response;
    }

    static TransactionAiResponse clarification(String message) {
        return new TransactionAiResponse(
                TransactionIntent.CLARIFICATION_NEEDED,
                null,
                null,
                null,
                null,
                message,
                "Não há uma proposta válida para confirmar. Gere uma nova proposta.");
    }

    private static TransactionAiResponse validateSummary(TransactionAiResponse response) {
        if (response.category() == null) {
            return clarification("Informe a categoria que deseja consultar.");
        }

        return response;
    }

    private static TransactionAiResponse normalizeRecentTransactions(TransactionAiResponse response) {
        return new TransactionAiResponse(
                TransactionIntent.LIST_RECENT_TRANSACTIONS,
                null,
                null,
                null,
                null,
                response.messageToUser(),
                "Não há uma proposta válida para confirmar. Gere uma nova proposta.");
    }
}

package dio.budgeting.infrastructure.ai;

import dio.budgeting.application.education.FinancialEducationEmbedder;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class OllamaEducationEmbedder implements FinancialEducationEmbedder, AutoCloseable {

    public static final String MODEL = "bge-m3";
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration DEFAULT_REQUEST_TIMEOUT = Duration.ofSeconds(60);
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();

    private final HttpClient client;
    private final URI endpoint;
    private final Duration requestTimeout;

    public OllamaEducationEmbedder() {
        this(11434);
    }

    OllamaEducationEmbedder(int port) {
        this(URI.create("http://127.0.0.1:" + port + "/api/embed"), DEFAULT_REQUEST_TIMEOUT);
    }

    OllamaEducationEmbedder(URI endpoint, Duration requestTimeout) {
        this.endpoint = endpoint;
        this.requestTimeout = requestTimeout;
        this.client = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT)
                .proxy(HttpClient.Builder.NO_PROXY)
                .followRedirects(HttpClient.Redirect.NEVER).build();
    }

    @Override
    public List<double[]> embed(List<String> texts) {
        var body = JSON.writeValueAsString(Map.of("model", MODEL, "input", texts));
        var request = HttpRequest.newBuilder(endpoint)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        var pending = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        HttpResponse<String> response;
        try {
            response = pending.get(requestTimeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException exception) {
            pending.cancel(true);
            throw new EmbeddingServiceUnavailableException("Venceu o prazo da requisição ao Ollama local.", exception);
        } catch (InterruptedException exception) {
            pending.cancel(true);
            Thread.currentThread().interrupt();
            throw new EmbeddingServiceUnavailableException("A requisição ao Ollama local foi interrompida.", exception);
        } catch (ExecutionException exception) {
            throw new EmbeddingServiceUnavailableException("O Ollama local não respondeu.", exception.getCause());
        }
        if (response.statusCode() != 200) {
            throw new EmbeddingServiceUnavailableException(
                    "O Ollama local retornou HTTP " + response.statusCode() + " para o modelo " + MODEL + ".", null);
        }
        return parseVectors(response.body(), texts.size());
    }

    private static List<double[]> parseVectors(String body, int expected) {
        JsonNode root;
        try {
            root = JSON.readTree(body);
        } catch (JacksonException exception) {
            throw new InvalidEmbeddingResponseException("O Ollama retornou JSON inválido.");
        }
        var embeddings = root == null ? null : root.path("embeddings");
        if (embeddings == null || !embeddings.isArray() || embeddings.size() != expected) {
            throw new InvalidEmbeddingResponseException("A resposta do Ollama não contém um vetor por texto.");
        }
        var vectors = new ArrayList<double[]>(expected);
        for (var embedding : embeddings) {
            if (!embedding.isArray() || embedding.isEmpty()) {
                throw new InvalidEmbeddingResponseException("O Ollama retornou um vetor vazio ou inválido.");
            }
            var vector = new double[embedding.size()];
            for (int i = 0; i < vector.length; i++) {
                var value = embedding.get(i);
                if (!value.isNumber() || !Double.isFinite(value.asDouble())) {
                    throw new InvalidEmbeddingResponseException("O vetor do Ollama contém um valor não numérico ou não finito.");
                }
                vector[i] = value.asDouble();
            }
            vectors.add(vector);
        }
        return vectors;
    }

    @Override
    public void close() {
        client.close();
    }
}

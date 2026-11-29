package dio.budgeting.infrastructure.ai;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import dio.budgeting.application.education.FinancialEducationEmbedder.EmbeddingServiceUnavailableException;
import dio.budgeting.application.education.FinancialEducationEmbedder.InvalidEmbeddingResponseException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OllamaEducationEmbedderTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void postsOneBatchAndOneQuestionToEmbedUsingTheSameModel() throws IOException {
        var requests = new CopyOnWriteArrayList<Request>();
        var endpoint = serve(exchange -> {
            var request = new Request(exchange.getRequestMethod(), exchange.getRequestURI().getPath(),
                    JSON.readTree(exchange.getRequestBody().readAllBytes()));
            requests.add(request);
            respond(exchange, 200, request.body().path("input").size() == 2
                    ? "{\"embeddings\":[[1,0],[0,1]]}" : "{\"embeddings\":[[0.5,0.5]]}");
        });

        try (var embedder = new OllamaEducationEmbedder(endpoint, Duration.ofSeconds(3))) {
            assertThat(embedder.embed(List.of("nota um", "nota dois"))).hasSize(2)
                    .first().satisfies(vector -> assertThat(vector).containsExactly(1, 0));
            assertThat(embedder.embed(List.of("pergunta"))).singleElement()
                    .satisfies(vector -> assertThat(vector).containsExactly(0.5, 0.5));
        }
        assertThat(requests).containsExactly(
                new Request("POST", "/api/embed", JSON.readTree("{\"model\":\"bge-m3\",\"input\":[\"nota um\",\"nota dois\"]}")),
                new Request("POST", "/api/embed", JSON.readTree("{\"model\":\"bge-m3\",\"input\":[\"pergunta\"]}")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "not-json", "{\"embeddings\":[[\"1\"]]}", "{\"embeddings\":[]}"})
    void rejectsMalformedOrInvalidVectors(String body) throws IOException {
        var endpoint = serve(exchange -> respond(exchange, 200, body));
        try (var embedder = new OllamaEducationEmbedder(endpoint, Duration.ofSeconds(3))) {
            assertThatThrownBy(() -> embedder.embed(List.of("pergunta")))
                    .isInstanceOf(InvalidEmbeddingResponseException.class);
        }
    }

    @Test
    void surfacesServiceUnavailability() throws IOException {
        var endpoint = serve(exchange -> respond(exchange, 503, "{}"));
        try (var embedder = new OllamaEducationEmbedder(endpoint, Duration.ofSeconds(3))) {
            assertThatThrownBy(() -> embedder.embed(List.of("pergunta")))
                    .isInstanceOf(EmbeddingServiceUnavailableException.class).hasMessageContaining("503");
        }
    }

    private URI serve(HttpHandler handler) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/embed", handler);
        server.start();
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/api/embed");
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        try (exchange) {
            var bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
        }
    }

    private record Request(String method, String path, JsonNode body) {}
}

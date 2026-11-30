package dio.budgeting.infrastructure.http;

import com.jayway.jsonpath.JsonPath;
import dio.budgeting.application.ai.TransactionAiResponse;
import dio.budgeting.application.ai.TransactionIntent;
import dio.budgeting.application.assistant.ProcessReceiptImageUseCase;
import dio.budgeting.application.assistant.ProcessTransactionAudioWithRetryUseCase;
import dio.budgeting.application.conversation.ConversationSessionService;
import dio.budgeting.domain.Category;
import dio.budgeting.infrastructure.persistence.repository.ConversationSessionJpaRepository;
import dio.budgeting.infrastructure.persistence.repository.PendingTransactionJpaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static dio.budgeting.infrastructure.http.AuthenticatedTestSession.authenticated;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TransactionUploadValidationTest {

    private static final String USER = "11111111-1111-1111-1111-111111111111";
    private static final int LIMIT = 9 * 1024 * 1024;
    private static final TransactionAiResponse PROPOSAL = new TransactionAiResponse(
            TransactionIntent.CREATE_TRANSACTION, "Compra", 2590L, Category.GROCERIES, null, null, null);

    @LocalServerPort private int port;
    @Autowired private MockMvc mvc;
    @Autowired private ConversationSessionJpaRepository sessions;
    @Autowired private PendingTransactionJpaRepository proposals;
    @Autowired private ConversationSessionService conversationSessionService;
    @MockitoSpyBean private GlobalExceptionHandler errors;
    @MockitoBean private ProcessTransactionAudioWithRetryUseCase audio;
    @MockitoBean private ProcessReceiptImageUseCase receipt;

    @BeforeEach
    void reset() {
        proposals.deleteAll();
        sessions.deleteAll();
    }

    @ParameterizedTest
    @EnumSource(Route.class)
    void rejectsEmptyFilesBeforeCreatingAConversationOrCallingAProvider(Route route) throws Exception {
        mvc.perform(multipart(route.path).file(route.file(0)).with(authenticated(USER)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("INVALID_REQUEST"));
        assertNoEffects();
    }

    @ParameterizedTest
    @EnumSource(Route.class)
    void rejectsWrongExtensionAndMimeBeforeCreatingAConversationOrCallingAProvider(Route route) throws Exception {
        var wrongExtension = new MockMultipartFile("file", "attachment.ogg", route.mime, new byte[]{1});
        var wrongMime = new MockMultipartFile("file", route.filename, "application/pdf", new byte[]{1});
        for (var file : new MockMultipartFile[]{wrongExtension, wrongMime}) {
            mvc.perform(multipart(route.path).file(file).with(authenticated(USER)))
                    .andExpect(status().isUnsupportedMediaType())
                    .andExpect(jsonPath("$.status").value(415))
                    .andExpect(jsonPath("$.error").value("UNSUPPORTED_MEDIA_TYPE"));
            assertNoEffects();
        }
    }

    @ParameterizedTest
    @EnumSource(Route.class)
    void rejectsOneByteAboveLimitBeforeCreatingOrRenewingAConversationOrCallingAProvider(Route route) throws Exception {
        var file = route.file(LIMIT + 1);
        mvc.perform(multipart(route.path).file(file).with(authenticated(USER)))
                .andExpect(status().is(413))
                .andExpect(jsonPath("$.status").value(413))
                .andExpect(jsonPath("$.error").value("PAYLOAD_TOO_LARGE"));
        assertNoEffects();

        var sessionId = conversationSessionService.getOrCreate(null, UUID.fromString(USER)).id();
        var session = sessions.findById(sessionId).orElseThrow();
        var earlierExpiry = session.getExpiresAt().truncatedTo(ChronoUnit.SECONDS).minusSeconds(60);
        session.setExpiresAt(earlierExpiry);
        sessions.save(session);
        mvc.perform(multipart(route.path).file(file).param("sessionId", sessionId.toString()).with(authenticated(USER)))
                .andExpect(status().is(413));
        assertThat(sessions.findAll()).singleElement()
                .satisfies(unchanged -> assertThat(unchanged.getExpiresAt()).isEqualTo(earlierExpiry));
        assertThat(proposals.count()).isZero();
        verifyNoInteractions(audio, receipt);
    }

    @ParameterizedTest
    @EnumSource(Route.class)
    void acceptsExactlyTheLimit(Route route) throws Exception {
        stubProposal(route);
        mvc.perform(multipart(route.path).file(route.file(LIMIT)).with(authenticated(USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmationToken").isString());
        assertThat(sessions.count()).isEqualTo(1);
        assertThat(proposals.count()).isEqualTo(1);
    }

    @ParameterizedTest
    @EnumSource(Route.class)
    void multipartParserRejectsOneByteAboveLimitAndAcceptsTheLimit(Route route) throws Exception {
        try (var client = HttpClient.newBuilder().cookieHandler(new CookieManager())
                .connectTimeout(Duration.ofSeconds(5)).version(HttpClient.Version.HTTP_1_1).build()) {
            var csrf = login(client);
            var oversized = sendUpload(client, csrf, route, LIMIT + 1);
            assertThat(oversized.statusCode()).isEqualTo(413);
            assertThat(JsonPath.<String>read(oversized.body(), "$.error")).isEqualTo("PAYLOAD_TOO_LARGE");
            verify(errors).handleMaxUploadSizeExceededException(argThat(exception -> exception.getCause() != null),
                    any(), any(), any());
            assertNoEffects();

            stubProposal(route);
            var accepted = sendUpload(client, csrf, route, LIMIT);
            assertThat(accepted.statusCode()).isEqualTo(200);
            assertThat(JsonPath.<String>read(accepted.body(), "$.confirmationToken")).isNotBlank();
            assertThat(sessions.count()).isEqualTo(1);
            assertThat(proposals.count()).isEqualTo(1);
        }
    }

    private void stubProposal(Route route) {
        if (route != Route.RECEIPT) {
            when(audio.execute(any())).thenReturn(PROPOSAL);
        } else {
            when(receipt.execute(any(), eq(route.mime))).thenReturn(PROPOSAL);
        }
    }

    private Csrf login(HttpClient client) throws Exception {
        var email = UUID.randomUUID() + "@example.invalid";
        var password = "test-upload-password";
        var csrf = csrf(client);
        var registration = client.send(request("/auth/register")
                .header(csrf.header(), csrf.token()).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("""
                        {"displayName":"Conta de teste","email":"%s","password":"%s"}
                        """.formatted(email, password))).build(), HttpResponse.BodyHandlers.discarding());
        assertThat(registration.statusCode()).isEqualTo(201);
        var login = client.send(request("/auth/login")
                .header(csrf.header(), csrf.token()).header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("email=" + email + "&password=" + password))
                .build(), HttpResponse.BodyHandlers.discarding());
        assertThat(login.statusCode()).isEqualTo(204);
        return csrf(client);
    }

    private Csrf csrf(HttpClient client) throws Exception {
        var response = client.send(request("/auth/csrf").GET().build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        return new Csrf(JsonPath.read(response.body(), "$.headerName"), JsonPath.read(response.body(), "$.token"));
    }

    private HttpResponse<String> sendUpload(HttpClient client, Csrf csrf, Route route, int size) throws Exception {
        var boundary = "fixture-boundary";
        var prefix = "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"file\"; filename=\"" + route.filename + "\"\r\n"
                + "Content-Type: " + route.mime + "\r\n\r\n";
        var body = HttpRequest.BodyPublishers.concat(HttpRequest.BodyPublishers.ofString(prefix),
                HttpRequest.BodyPublishers.ofByteArray(new byte[size]),
                HttpRequest.BodyPublishers.ofString("\r\n--" + boundary + "--\r\n"));
        return client.send(request(route.path).header(csrf.header(), csrf.token())
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(body).build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).timeout(Duration.ofSeconds(15));
    }

    private record Csrf(String header, String token) {}

    private void assertNoEffects() {
        assertThat(sessions.count()).isZero();
        assertThat(proposals.count()).isZero();
        verifyNoInteractions(audio, receipt);
    }

    enum Route {
        AUDIO("/transactions/ai", "audio.m4a", "audio/mp4"),
        MP3("/transactions/ai", "audio.mp3", "audio/mpeg"),
        WAV("/transactions/ai", "audio.wav", "audio/wav"),
        WEBM("/transactions/ai", "audio.webm", "audio/webm;codecs=opus"),
        RECEIPT("/transactions/ai/receipt", "receipt.png", "image/png");

        final String path;
        final String filename;
        final String mime;

        Route(String path, String filename, String mime) {
            this.path = path;
            this.filename = filename;
            this.mime = mime;
        }

        MockMultipartFile file(int size) {
            return new MockMultipartFile("file", filename, mime, new byte[size]);
        }
    }
}

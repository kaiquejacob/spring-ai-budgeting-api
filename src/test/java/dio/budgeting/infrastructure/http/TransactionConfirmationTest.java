package dio.budgeting.infrastructure.http;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import dio.budgeting.application.conversation.ConversationSession;
import dio.budgeting.application.conversation.ConversationSessionService;
import dio.budgeting.application.proposal.ConfirmPendingTransactionUseCase;
import dio.budgeting.application.assistant.HandleAiIntentUseCase;
import dio.budgeting.application.proposal.PendingTransactionException;
import dio.budgeting.application.proposal.PendingTransactionService;
import dio.budgeting.application.transaction.PersistTransactionUseCase;
import dio.budgeting.application.assistant.ProcessTransactionAudioUseCase;
import dio.budgeting.application.assistant.ProcessTransactionAudioWithRetryUseCase;
import dio.budgeting.application.ai.TransactionAiResponse;
import dio.budgeting.application.ai.TransactionIntent;
import dio.budgeting.application.transaction.TransactionOutput;
import dio.budgeting.domain.Category;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.mock.web.MockMultipartFile;

import java.util.UUID;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@SpringBootTest
@ActiveProfiles("test")
class TransactionConfirmationTest {

    @Autowired
    private PendingTransactionService pendingService;
    @MockitoBean
    private PersistTransactionUseCase persistUseCase;
    @Autowired
    private ConfirmPendingTransactionUseCase confirmPendingTransactionUseCase;
    private ProcessTransactionAudioUseCase audioUseCase;
    private ConversationSessionService sessionService;
    private TransactionController controller;

    private UUID userId;
    private UUID token;
    private ConversationSession session;
    private MockMultipartFile audioFile;

    @BeforeEach
    void setUp() throws Exception {
        var clock = Clock.fixed(Instant.parse("2026-11-23T15:00:00Z"), ZoneId.of("America/Sao_Paulo"));
        audioUseCase = mock(ProcessTransactionAudioUseCase.class);
        sessionService = mock(ConversationSessionService.class);
        audioFile = new MockMultipartFile("file", "audio.m4a", "audio/mp4", new byte[]{1});

        controller = new TransactionController(
                persistUseCase,
                null,
                new ProcessTransactionAudioWithRetryUseCase(
                        audioUseCase, null, CircuitBreaker.ofDefaults("test-audio"),
                        new SimpleMeterRegistry(), clock, false),
                new HandleAiIntentUseCase(
                        null,
                        confirmPendingTransactionUseCase,
                        null,
                        null,
                        null,
                        sessionService
                ),
                sessionService,
                null,
                confirmPendingTransactionUseCase,
                null,
                null,
                null,
                null
        );

        userId = UUID.randomUUID();
        session = new ConversationSession(
                UUID.randomUUID(),
                userId,
                clock
        );

        var proposal = new TransactionAiResponse(
                TransactionIntent.CREATE_TRANSACTION,
                "Compra no mercado",
                2590L,
                Category.GROCERIES,
                null,
                "",
                null
        );

        token = pendingService.save(userId, proposal);

        session.setPendingProposal(proposal);
        session.setPendingConfirmationToken(token);

        when(sessionService.getOrCreate(session.id(), userId))
                .thenReturn(session);

        when(audioUseCase.interpretTranscription(any(), any()))
                .thenReturn(new TransactionAiResponse(
                        TransactionIntent.CONFIRM_PENDING,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null
                ));

        when(persistUseCase.execute(any()))
                .thenReturn(mock(TransactionOutput.class));
    }

    @Test
    void shouldRejectTokenAfterConfirmationByAudio() {
        var response = controller.processAudio(
                userId,
                audioFile,
                session.id()
        );

        assertEquals("CREATE_TRANSACTION", response.intent());
        assertNull(session.pendingProposal());
        assertNull(session.pendingConfirmationToken());

        assertThrows(
                PendingTransactionException.class,
                () -> controller.confirmTransaction(
                        userId,
                        token,
                        session.id()
                )
        );

        verify(persistUseCase, times(1)).execute(any());
    }

    @Test
    void shouldNotPersistAgainAfterConfirmationByToken() {
        controller.confirmTransaction(userId, token, session.id());

        var response = controller.processAudio(
                userId,
                audioFile,
                session.id()
        );

        assertEquals("CLARIFICATION_NEEDED", response.intent());
        verify(persistUseCase, times(1)).execute(any());
    }

    @Test
    void shouldRejectSessionConfirmationAfterTokenUsedWithoutSessionId() {
        controller.confirmTransaction(userId, token, null);

        assertThrows(
                PendingTransactionException.class,
                () -> controller.processAudio(
                        userId,
                        audioFile,
                        session.id()
                )
        );

        verify(persistUseCase, times(1)).execute(any());
    }
}

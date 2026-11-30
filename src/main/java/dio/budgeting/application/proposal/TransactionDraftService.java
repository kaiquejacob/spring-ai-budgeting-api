package dio.budgeting.application.proposal;

import dio.budgeting.application.proposal.TransactionDraftStore.Draft;
import dio.budgeting.application.proposal.TransactionDraftStore.Origin;
import dio.budgeting.application.transaction.PersistTransactionInput;
import dio.budgeting.application.transaction.PersistTransactionUseCase;
import dio.budgeting.application.transaction.TransactionOutput;
import dio.budgeting.domain.TransactionSource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Service
public class TransactionDraftService {

    private final TransactionDraftStore drafts;
    private final PersistTransactionUseCase persist;
    private final Clock clock;

    public TransactionDraftService(TransactionDraftStore drafts, PersistTransactionUseCase persist, Clock clock) {
        this.drafts = drafts;
        this.persist = persist;
        this.clock = clock;
    }

    @Transactional
    public Draft create(UUID userId, Origin origin, DraftFields fields) {
        var expiresAt = clock.instant().truncatedTo(ChronoUnit.MICROS).plusSeconds(300);
        var draft = new Draft(UUID.randomUUID(), userId, origin, expiresAt, fields);
        drafts.save(draft);
        return draft;
    }

    @Transactional
    public TransactionOutput confirm(UUID token, UUID userId, DraftFields reviewed) {
        var draft = drafts.findForUpdate(token, userId).orElseThrow(TransactionDraftService::unavailable);
        var now = clock.instant();
        if (!now.isBefore(draft.expiresAt())) throw unavailable();

        if (reviewed.amountInCents() == null || reviewed.type() == null || reviewed.occurredOn() == null) {
            throw new IllegalArgumentException("Informe o valor, o tipo e a data da transação.");
        }
        var today = LocalDate.ofInstant(now, clock.getZone());
        if (reviewed.occurredOn().isAfter(today) || reviewed.occurredOn().isBefore(today.minusYears(10))) {
            throw new IllegalArgumentException("Informe uma data de ocorrência entre hoje e os últimos 10 anos.");
        }
        var output = persist.execute(new PersistTransactionInput(userId, reviewed.description(),
                reviewed.amountInCents(), reviewed.category(), TransactionSource.AI, reviewed.type(),
                reviewed.occurredOn().atStartOfDay(clock.getZone()).toInstant()));
        drafts.delete(token);
        return output;
    }

    @Scheduled(fixedDelayString = "${budgeting.proposal.cleanup.interval:PT5M}",
            initialDelayString = "${budgeting.proposal.cleanup.interval:PT5M}")
    @Transactional
    public int deleteExpired() {
        return drafts.deleteExpiredAtOrBefore(clock.instant().truncatedTo(ChronoUnit.MICROS));
    }

    private static PendingTransactionException unavailable() {
        return new PendingTransactionException("Rascunho não encontrado ou indisponível para este usuário.");
    }
}

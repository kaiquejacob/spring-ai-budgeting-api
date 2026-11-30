package dio.budgeting.application.proposal;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface TransactionDraftStore {

    enum Origin { AUDIO, RECEIPT }

    record Draft(UUID token, UUID userId, Origin origin, Instant expiresAt, DraftFields fields) {}

    void save(Draft draft);

    Optional<Draft> findForUpdate(UUID token, UUID userId);

    void delete(UUID token);

    int deleteExpiredAtOrBefore(Instant cutoff);
}

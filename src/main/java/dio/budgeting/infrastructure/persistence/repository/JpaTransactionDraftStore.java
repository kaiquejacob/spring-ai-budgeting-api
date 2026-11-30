package dio.budgeting.infrastructure.persistence.repository;

import dio.budgeting.application.proposal.TransactionDraftStore;
import dio.budgeting.infrastructure.persistence.entity.TransactionDraftEntity;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaTransactionDraftStore implements TransactionDraftStore {

    private final TransactionDraftJpaRepository drafts;

    public JpaTransactionDraftStore(TransactionDraftJpaRepository drafts) {
        this.drafts = drafts;
    }

    @Override
    public void save(Draft draft) {
        drafts.save(new TransactionDraftEntity(draft));
    }

    @Override
    public Optional<Draft> findForUpdate(UUID token, UUID userId) {
        return drafts.findByTokenAndUserId(token, userId).map(TransactionDraftEntity::toDraft);
    }

    @Override
    public void delete(UUID token) {
        drafts.deleteById(token);
    }

    @Override
    public int deleteExpiredAtOrBefore(Instant cutoff) {
        return drafts.deleteExpiredAtOrBefore(cutoff);
    }
}

package dio.budgeting.infrastructure.persistence.repository;

import dio.budgeting.infrastructure.persistence.entity.TransactionDraftEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface TransactionDraftJpaRepository extends CrudRepository<TransactionDraftEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<TransactionDraftEntity> findByTokenAndUserId(UUID token, UUID userId);

    @Modifying
    @Query("delete from TransactionDraftEntity draft where draft.expiresAt <= :cutoff")
    int deleteExpiredAtOrBefore(Instant cutoff);
}

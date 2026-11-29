package dio.budgeting.infrastructure.persistence.repository;

import dio.budgeting.domain.Category;
import dio.budgeting.domain.TransactionType;
import dio.budgeting.infrastructure.persistence.entity.TransactionEntity;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface TransactionEntityRepository
        extends CrudRepository<TransactionEntity, UUID> {

    List<TransactionEntity> findByUserIdAndCategory(
            UUID userId,
            Category category
    );

    @Query("""
        select coalesce(sum(t.amount), 0)
        from TransactionEntity t
        where t.userId = :userId
          and t.category = :category
          and t.occurredAt between :startDate and :endDate
        """)
    long sumAmountByUserIdCategoryAndOccurredAtBetween(
            @Param("userId") UUID userId,
            @Param("category") Category category,
            @Param("startDate") Instant startDate,
            @Param("endDate") Instant endDate
    );

    List<TransactionEntity> findTop5ByUserIdOrderByCreatedAtDesc(UUID userId);

    @Query(value = """
        select t.*
        from transaction_entity t
        where t.user_id = :userId
          and (:fromInclusive is null or t.occurred_at >= :fromInclusive)
          and (:toExclusive is null or t.occurred_at < :toExclusive)
          and (:type is null or t.type = :type)
          and (:category is null or t.category = :category)
        order by case when t.occurred_at is null then 1 else 0 end, t.occurred_at desc, t.id asc
        limit :limit offset :offset
        """, nativeQuery = true)
    List<TransactionEntity> listForAccount(
            @Param("userId") UUID userId,
            @Param("fromInclusive") Instant fromInclusive,
            @Param("toExclusive") Instant toExclusive,
            @Param("type") String type,
            @Param("category") String category,
            @Param("offset") long offset,
            @Param("limit") int limit
    );

    @Query("""
        select t.type as type, t.category as category, sum(t.amount) as amountInCents
        from TransactionEntity t
        where t.userId = :userId
          and t.occurredAt >= :fromInclusive
          and t.occurredAt < :toExclusive
        group by t.type, t.category
        """)
    List<DashboardCategoryTotal> dashboardTotals(
            @Param("userId") UUID userId,
            @Param("fromInclusive") Instant fromInclusive,
            @Param("toExclusive") Instant toExclusive
    );

    List<TransactionEntity> findTop5ByUserIdAndOccurredAtGreaterThanEqualAndOccurredAtLessThanOrderByOccurredAtDescIdAsc(
            UUID userId, Instant fromInclusive, Instant toExclusive
    );

    interface DashboardCategoryTotal {
        TransactionType getType();
        Category getCategory();
        long getAmountInCents();
    }
}

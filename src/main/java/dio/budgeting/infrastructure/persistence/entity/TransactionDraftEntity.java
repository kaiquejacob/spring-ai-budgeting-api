package dio.budgeting.infrastructure.persistence.entity;

import dio.budgeting.application.proposal.DraftFields;
import dio.budgeting.application.proposal.TransactionDraftStore.Draft;
import dio.budgeting.application.proposal.TransactionDraftStore.Origin;
import dio.budgeting.domain.Category;
import dio.budgeting.domain.TransactionType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "transaction_drafts")
public class TransactionDraftEntity {

    @Id
    private UUID token;

    @Column(nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Origin origin;

    @Column(nullable = false)
    private Instant expiresAt;

    private String description;
    private Long amountInCents;
    private LocalDate occurredOn;

    @Enumerated(EnumType.STRING)
    private TransactionType type;

    @Enumerated(EnumType.STRING)
    private Category category;

    protected TransactionDraftEntity() {}

    public TransactionDraftEntity(Draft draft) {
        token = draft.token();
        userId = draft.userId();
        origin = draft.origin();
        expiresAt = draft.expiresAt();
        var fields = draft.fields();
        description = fields.description();
        amountInCents = fields.amountInCents();
        occurredOn = fields.occurredOn();
        type = fields.type();
        category = fields.category();
    }

    public Draft toDraft() {
        return new Draft(token, userId, origin, expiresAt,
                new DraftFields(description, amountInCents, occurredOn, type, category));
    }
}

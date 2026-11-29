package dio.budgeting.infrastructure.auth;

import org.springframework.security.core.userdetails.User;

import java.io.Serial;
import java.util.List;
import java.util.UUID;

public final class AccountPrincipal extends User {

    @Serial
    private static final long serialVersionUID = 1L;

    private final UUID id;
    private final String displayName;

    public AccountPrincipal(UUID id, String email, String displayName, String passwordHash) {
        super(email, passwordHash, List.of());
        this.id = id;
        this.displayName = displayName;
    }

    public UUID getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }
}

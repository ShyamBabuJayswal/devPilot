package devPilot.backend.security;

import java.io.Serial;
import java.io.Serializable;
import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

import devPilot.backend.entity.User;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.core.user.OAuth2User;

/** Saved with the login in the database, so everything in it must be serializable. */
public class AppUserPrinciple implements OAuth2User, Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    private final UUID id;
    private final String userName;
    private final boolean newAccount;
    private final Instant loggedInAt = Instant.now();
    private final Map<String, Object> attributes;

    public AppUserPrinciple(User user, Map<String, Object> attributes) {
        this.id = user.getId();
        this.userName = user.getUserName();
        this.newAccount = user.isNewAccount();
        this.attributes = Map.copyOf(withoutNulls(attributes));
    }

    public UUID getId() {
        return id;
    }

    public Instant getLoggedInAt() {
        return loggedInAt;
    }

    /** True when this login created the account. */
    public boolean isNewAccount() {
        return newAccount;
    }

    @Override
    public Map<String, Object> getAttributes() {
        return attributes;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return AuthorityUtils.createAuthorityList("ROLE_USER");
    }

    @Override
    public String getName() {
        return userName;
    }

    /** GitHub sends null for empty profile fields, which Map.copyOf does not accept. */
    private static Map<String, Object> withoutNulls(Map<String, Object> source) {
        Map<String, Object> result = new java.util.HashMap<>(source);
        result.values().removeIf(java.util.Objects::isNull);
        return result;
    }
}

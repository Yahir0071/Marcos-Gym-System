package pe.edu.utp.Grupo04.security;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.User;

import java.util.Collection;

public final class VersionedUserDetails extends User {
    private final long tokenVersion;

    public VersionedUserDetails(String username, String password, Collection<? extends GrantedAuthority> authorities,
                                long tokenVersion) {
        super(username, password, authorities);
        this.tokenVersion = tokenVersion;
    }

    public long tokenVersion() {
        return tokenVersion;
    }
}

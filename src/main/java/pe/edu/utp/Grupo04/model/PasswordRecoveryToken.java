package pe.edu.utp.Grupo04.model;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "password_recovery_tokens")
public class PasswordRecoveryToken {
    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(nullable = false, unique = true, length = 64)
    private String digest;

    @Column(nullable = false)
    private String username;

    @Column(name = "account_version", nullable = false)
    private long accountVersion;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    protected PasswordRecoveryToken() {}

    public PasswordRecoveryToken(Long userId) {
        this.userId = userId;
    }

    public void replace(String digest, Usuario user, Instant expiresAt) {
        this.digest = digest;
        this.username = user.getUsername();
        this.accountVersion = user.getTokenVersion();
        this.expiresAt = expiresAt;
    }

    public boolean belongsTo(Usuario user) {
        return userId.equals(user.getId()) && accountVersion == user.getTokenVersion()
                && username.equals(user.getUsername());
    }

    public String getDigest() { return digest; }
    public Instant getExpiresAt() { return expiresAt; }
}

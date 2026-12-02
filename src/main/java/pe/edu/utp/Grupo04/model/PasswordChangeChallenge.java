package pe.edu.utp.Grupo04.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "password_change_challenges")
@Getter
@NoArgsConstructor
public class PasswordChangeChallenge {
    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(nullable = false, length = 64)
    private String digest;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(nullable = false)
    private int failures;

    public PasswordChangeChallenge(Long userId, String digest, Instant expiresAt) {
        this.userId = userId;
        this.digest = digest;
        this.expiresAt = expiresAt;
    }

    public void recordFailure() {
        failures++;
    }
}

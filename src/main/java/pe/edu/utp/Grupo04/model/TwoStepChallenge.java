package pe.edu.utp.Grupo04.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "two_step_challenges", uniqueConstraints = @UniqueConstraint(columnNames = {"username", "purpose"}))
@Getter
@NoArgsConstructor
public class TwoStepChallenge {
    @Id private UUID id;
    @Column(nullable = false) private String username;
    @Column(nullable = false, length = 32) private String purpose;
    @Column(nullable = false, length = 64) private String digest;
    @Column(nullable = false) private long version;
    @Column(name = "expires_at", nullable = false) private Instant expiresAt;
    @Column(nullable = false) private int failures;

    public TwoStepChallenge(UUID id, String username, String purpose, String digest, long version, Instant expiresAt) {
        this.id = id;
        this.username = username;
        this.purpose = purpose;
        this.digest = digest;
        this.version = version;
        this.expiresAt = expiresAt;
    }

    public void fail() { failures++; }
}

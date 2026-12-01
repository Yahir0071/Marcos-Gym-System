package pe.edu.utp.Grupo04.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import pe.edu.utp.Grupo04.model.TwoStepChallenge;
import java.util.Optional;
import java.util.UUID;

public interface TwoStepChallengeRepository extends JpaRepository<TwoStepChallenge, UUID> {
    @Query("select c.username from TwoStepChallenge c where c.id = :id")
    Optional<String> usernameFor(UUID id);

    Optional<TwoStepChallenge> findByUsernameAndPurpose(String username, String purpose);
}

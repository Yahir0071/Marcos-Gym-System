package pe.edu.utp.Grupo04.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import pe.edu.utp.Grupo04.model.PasswordRecoveryToken;

import java.util.Optional;

public interface PasswordRecoveryTokenRepository extends JpaRepository<PasswordRecoveryToken, Long> {
    // Do not load the entity until after acquiring the account lock.
    @Query("select t.userId from PasswordRecoveryToken t where t.digest = :digest")
    Optional<Long> findOwnerByDigest(String digest);
}

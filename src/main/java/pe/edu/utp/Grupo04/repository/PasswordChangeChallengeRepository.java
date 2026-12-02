package pe.edu.utp.Grupo04.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import pe.edu.utp.Grupo04.model.PasswordChangeChallenge;

public interface PasswordChangeChallengeRepository extends JpaRepository<PasswordChangeChallenge, Long> {}

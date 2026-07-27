package pt.finances.management.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import pt.finances.management.entity.User;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);
}

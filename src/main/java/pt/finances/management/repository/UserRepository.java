package pt.finances.management.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import pt.finances.management.entity.User;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    /** The members who joined the account of the given owner (the owner itself not included, #94). */
    List<User> findAllByAccountOwnerIdOrderByNameAscIdAsc(Long accountOwnerId);

    Optional<User> findByIdAndAccountOwnerId(Long userId, Long accountOwnerId);
}

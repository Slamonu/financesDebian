package pt.finances.management.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import pt.finances.management.entity.AccountInvite;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface AccountInviteRepository extends JpaRepository<AccountInvite, Long> {

    Optional<AccountInvite> findByTokenHash(String tokenHash);

    Optional<AccountInvite> findByIdAndAccountOwnerId(Long inviteId, Long accountOwnerId);

    List<AccountInvite> findAllByAccountOwnerIdAndUsedAtIsNullAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDescIdDesc(
            Long accountOwnerId,
            Instant now
    );
}

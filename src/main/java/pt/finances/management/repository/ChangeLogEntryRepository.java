package pt.finances.management.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import pt.finances.management.entity.ChangeLogEntry;
import pt.finances.management.enums.ChangeEntityType;

import java.util.List;

/** The change history, newest first through the {@link Pageable}'s sort; one method per filter combination. */
public interface ChangeLogEntryRepository extends JpaRepository<ChangeLogEntry, Long> {

    @EntityGraph(attributePaths = "actor")
    List<ChangeLogEntry> findAllByAccountOwnerId(Long accountOwnerId, Pageable pageable);

    @EntityGraph(attributePaths = "actor")
    List<ChangeLogEntry> findAllByAccountOwnerIdAndActorId(Long accountOwnerId, Long actorId, Pageable pageable);

    @EntityGraph(attributePaths = "actor")
    List<ChangeLogEntry> findAllByAccountOwnerIdAndEntityType(Long accountOwnerId,
                                                              ChangeEntityType entityType,
                                                              Pageable pageable);

    @EntityGraph(attributePaths = "actor")
    List<ChangeLogEntry> findAllByAccountOwnerIdAndActorIdAndEntityType(Long accountOwnerId,
                                                                        Long actorId,
                                                                        ChangeEntityType entityType,
                                                                        Pageable pageable);
}

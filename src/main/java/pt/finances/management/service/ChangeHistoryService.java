package pt.finances.management.service;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.finances.management.dto.ChangeLogEntryDTO;
import pt.finances.management.dto.FieldChangeDTO;
import pt.finances.management.entity.ChangeLogEntry;
import pt.finances.management.entity.User;
import pt.finances.management.enums.ChangeAction;
import pt.finances.management.enums.ChangeEntityType;
import pt.finances.management.repository.ChangeLogEntryRepository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The account's change history (#94): who created, changed or deleted what, when, and the values before and after.
 * Application services call it in the same transaction as the change (INV-HIS-1). Entries are never changed or
 * deleted (INV-HIS-3).
 *
 * <p>A snapshot is a map from field name to its display text (null = empty), in the order the fields should be
 * shown. An update records only the fields whose text changed, and nothing at all when none did (INV-HIS-2).
 */
@Service
public class ChangeHistoryService {

    static final int DEFAULT_LIMIT = 200;
    static final int MAX_LIMIT = 1000;
    private static final int MAX_LABEL_LENGTH = 255;
    private static final TypeReference<List<FieldChangeDTO>> CHANGES_TYPE = new TypeReference<>() {
    };

    private final CurrentUserService currentUserService;
    private final ChangeLogEntryRepository repository;
    private final ObjectMapper objectMapper;

    public ChangeHistoryService(CurrentUserService currentUserService,
                                ChangeLogEntryRepository repository,
                                ObjectMapper objectMapper) {
        this.currentUserService = currentUserService;
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    /** Records that the signed-in member created a record whose fields are {@code after}. */
    public void recordCreated(ChangeEntityType type, Long entityId, String label, Map<String, String> after) {
        record(ChangeAction.CREATED, type, entityId, label, diff(Map.of(), after));
    }

    /** Records what the signed-in member changed; writes nothing when no field changed (INV-HIS-2). */
    public void recordUpdated(ChangeEntityType type,
                              Long entityId,
                              String label,
                              Map<String, String> before,
                              Map<String, String> after) {
        List<FieldChangeDTO> changes = diff(before, after);
        if (!changes.isEmpty()) {
            record(ChangeAction.UPDATED, type, entityId, label, changes);
        }
    }

    /** Records that the signed-in member deleted a record whose fields were {@code before}. */
    public void recordDeleted(ChangeEntityType type, Long entityId, String label, Map<String, String> before) {
        record(ChangeAction.DELETED, type, entityId, label, diff(before, Map.of()));
    }

    /** Records a change made by a given member of a given account, e.g. someone joining while not signed in yet. */
    public void record(User accountOwner,
                       User actor,
                       ChangeAction action,
                       ChangeEntityType type,
                       Long entityId,
                       String label,
                       List<FieldChangeDTO> changes) {
        repository.save(ChangeLogEntry.builder()
                .accountOwner(accountOwner)
                .actor(actor)
                .occurredAt(Instant.now().truncatedTo(ChronoUnit.MILLIS))
                .action(action)
                .entityType(type)
                .entityId(entityId)
                .entityLabel(truncate(label))
                .changes(objectMapper.writeValueAsString(changes))
                .build());
    }

    /**
     * The signed-in user's account history, newest first. {@code personId} keeps the changes made by that member,
     * {@code entityType} one kind of record; {@code limit} defaults to 200 and is capped at 1000.
     */
    @Transactional(readOnly = true)
    public List<ChangeLogEntryDTO> getHistory(Long personId, ChangeEntityType entityType, Integer limit) {
        Long ownerId = currentUserService.getAccountOwner().getId();
        Pageable page = PageRequest.of(0, normalizeLimit(limit), Sort.by(Sort.Order.desc("occurredAt"), Sort.Order.desc("id")));
        List<ChangeLogEntry> entries;
        if (personId != null && entityType != null) {
            entries = repository.findAllByAccountOwnerIdAndActorIdAndEntityType(ownerId, personId, entityType, page);
        } else if (personId != null) {
            entries = repository.findAllByAccountOwnerIdAndActorId(ownerId, personId, page);
        } else if (entityType != null) {
            entries = repository.findAllByAccountOwnerIdAndEntityType(ownerId, entityType, page);
        } else {
            entries = repository.findAllByAccountOwnerId(ownerId, page);
        }
        return entries.stream().map(this::toDTO).toList();
    }

    /**
     * The fields whose text differs between two snapshots: first those of {@code after} in its order, then those
     * only in {@code before}.
     */
    static List<FieldChangeDTO> diff(Map<String, String> before, Map<String, String> after) {
        Set<String> fields = new LinkedHashSet<>(after.keySet());
        fields.addAll(before.keySet());
        List<FieldChangeDTO> changes = new ArrayList<>();
        for (String field : fields) {
            String previous = before.get(field);
            String next = after.get(field);
            if (!Objects.equals(previous, next)) {
                changes.add(new FieldChangeDTO(field, previous, next));
            }
        }
        return changes;
    }

    static int normalizeLimit(Integer limit) {
        if (limit == null || limit < 1) {
            return DEFAULT_LIMIT;
        }
        return Math.min(limit, MAX_LIMIT);
    }

    private ChangeLogEntryDTO toDTO(ChangeLogEntry entry) {
        return new ChangeLogEntryDTO(
                entry.getId(),
                entry.getOccurredAt(),
                entry.getAction(),
                entry.getEntityType(),
                entry.getEntityId(),
                entry.getEntityLabel(),
                entry.getActor().getId(),
                entry.getActor().getName(),
                objectMapper.readValue(entry.getChanges(), CHANGES_TYPE)
        );
    }

    private void record(ChangeAction action,
                        ChangeEntityType type,
                        Long entityId,
                        String label,
                        List<FieldChangeDTO> changes) {
        record(currentUserService.getAccountOwner(), currentUserService.getCurrentUser(), action, type, entityId, label, changes);
    }

    private static String truncate(String label) {
        if (label == null || label.length() <= MAX_LABEL_LENGTH) {
            return label;
        }
        return label.substring(0, MAX_LABEL_LENGTH - 1) + "…";
    }
}

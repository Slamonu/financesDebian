package pt.finances.management.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.data.domain.Pageable;
import pt.finances.management.dto.ChangeLogEntryDTO;
import pt.finances.management.dto.FieldChangeDTO;
import pt.finances.management.entity.ChangeLogEntry;
import pt.finances.management.entity.User;
import pt.finances.management.enums.ChangeAction;
import pt.finances.management.enums.ChangeEntityType;
import pt.finances.management.repository.ChangeLogEntryRepository;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Issue #94: the account's change history. */
class ChangeHistoryServiceTest {

    private final CurrentUserService currentUserService = mock(CurrentUserService.class);
    private final ChangeLogEntryRepository repository = mock(ChangeLogEntryRepository.class);
    private final ChangeHistoryService service = new ChangeHistoryService(currentUserService, repository, new ObjectMapper());

    private User owner;
    private User member;

    @BeforeEach
    void setUp() {
        owner = User.builder().id(1L).name("José").build();
        member = User.builder().id(2L).name("Ana").accountOwner(owner).build();
        when(currentUserService.getAccountOwner()).thenReturn(owner);
        when(currentUserService.getCurrentUser()).thenReturn(member);
    }

    @Test
    void aDiffListsOnlyTheFieldsThatChanged() {
        assertThat(ChangeHistoryService.diff(fields("12.50", "Mercadona"), fields("13.00", "Mercadona")))
                .containsExactly(new FieldChangeDTO("amount", "12.50", "13.00"));
    }

    @Test
    void aDiffOfTheSameValuesIsEmpty() {
        assertThat(ChangeHistoryService.diff(fields("12.50", "Mercadona"), fields("12.50", "Mercadona"))).isEmpty();
    }

    @Test
    void aDiffFromNothingListsEveryFieldThatHasAValue() {
        assertThat(ChangeHistoryService.diff(Map.of(), fields("12.50", null)))
                .containsExactly(new FieldChangeDTO("amount", null, "12.50"));
    }

    @Test
    void aDiffToNothingListsEveryFieldThatHadAValue() {
        assertThat(ChangeHistoryService.diff(fields("12.50", "Mercadona"), Map.of()))
                .containsExactly(new FieldChangeDTO("amount", "12.50", null), new FieldChangeDTO("description", "Mercadona", null));
    }

    @Test
    void aCreationIsRecordedForTheAccountBySignedInMember() {
        service.recordCreated(ChangeEntityType.EXPENSE, 7L, "2026-12-01 · Mercadona", fields("12.50", "Mercadona"));

        verify(repository).save(argThat(entry -> entry.getAccountOwner() == owner
                && entry.getActor() == member
                && entry.getAction() == ChangeAction.CREATED
                && entry.getEntityType() == ChangeEntityType.EXPENSE
                && entry.getEntityId() == 7L
                && entry.getOccurredAt() != null));
    }

    @Test
    void aCreationStoresTheNewValuesAsJson() {
        service.recordCreated(ChangeEntityType.EXPENSE, 7L, "label", fields("12.50", null));

        verify(repository).save(argThat(entry ->
                entry.getChanges().equals("[{\"field\":\"amount\",\"before\":null,\"after\":\"12.50\"}]")));
    }

    @Test
    void anUpdateThatChangesNothingIsNotRecorded() {
        service.recordUpdated(ChangeEntityType.EXPENSE, 7L, "label", fields("12.50", "x"), fields("12.50", "x"));

        verify(repository, never()).save(any());
    }

    @Test
    void anUpdateIsRecordedAsUpdated() {
        service.recordUpdated(ChangeEntityType.EXPENSE, 7L, "label", fields("12.50", "x"), fields("13.00", "x"));

        verify(repository).save(argThat(entry -> entry.getAction() == ChangeAction.UPDATED));
    }

    @Test
    void aDeletionIsRecordedAsDeleted() {
        service.recordDeleted(ChangeEntityType.CATEGORY, 3L, "Supermercado", Map.of("name", "Supermercado"));

        verify(repository).save(argThat(entry -> entry.getAction() == ChangeAction.DELETED));
    }

    @Test
    void aLongLabelIsShortenedTo255Characters() {
        service.recordCreated(ChangeEntityType.EXPENSE, 7L, "x".repeat(300), fields("1.00", null));

        verify(repository).save(argThat(entry -> entry.getEntityLabel().length() == 255));
    }

    @Test
    void theHistoryOfOneMemberAndOneKindOfRecordUsesBothFilters() {
        service.getHistory(2L, ChangeEntityType.EXPENSE, null);

        verify(repository).findAllByAccountOwnerIdAndActorIdAndEntityType(eq(1L), eq(2L), eq(ChangeEntityType.EXPENSE), any());
    }

    @Test
    void theHistoryOfOneMemberIsScopedToTheAccount() {
        service.getHistory(2L, null, null);

        verify(repository).findAllByAccountOwnerIdAndActorId(eq(1L), eq(2L), any());
    }

    @Test
    void theHistoryOfOneKindOfRecordIsScopedToTheAccount() {
        service.getHistory(null, ChangeEntityType.UNIT, null);

        verify(repository).findAllByAccountOwnerIdAndEntityType(eq(1L), eq(ChangeEntityType.UNIT), any());
    }

    @Test
    void theHistoryIsNewestFirst() {
        service.getHistory(null, null, null);

        verify(repository).findAllByAccountOwnerId(eq(1L), argThat((Pageable page) ->
                page.getSort().toString().equals("occurredAt: DESC,id: DESC")));
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {"null,200", "0,200", "50,50", "5000,1000"})
    void theLimitDefaultsTo200AndIsCappedAt1000(Integer limit, int expected) {
        assertThat(ChangeHistoryService.normalizeLimit(limit)).isEqualTo(expected);
    }

    @Test
    void anEntryReadsBackWithItsActorAndChanges() {
        when(repository.findAllByAccountOwnerId(eq(1L), any())).thenReturn(List.of(ChangeLogEntry.builder()
                .id(5L)
                .accountOwner(owner)
                .actor(member)
                .occurredAt(Instant.parse("2026-12-05T10:00:00Z"))
                .action(ChangeAction.UPDATED)
                .entityType(ChangeEntityType.EXPENSE)
                .entityId(7L)
                .entityLabel("label")
                .changes("[{\"field\":\"amount\",\"before\":\"12.50\",\"after\":\"13.00\"}]")
                .build()));

        assertThat(service.getHistory(null, null, null)).containsExactly(new ChangeLogEntryDTO(
                5L, Instant.parse("2026-12-05T10:00:00Z"), ChangeAction.UPDATED, ChangeEntityType.EXPENSE, 7L, "label",
                2L, "Ana", List.of(new FieldChangeDTO("amount", "12.50", "13.00"))));
    }

    private static Map<String, String> fields(String amount, String description) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("amount", amount);
        fields.put("description", description);
        return fields;
    }
}

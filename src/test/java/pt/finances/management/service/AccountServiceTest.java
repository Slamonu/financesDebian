package pt.finances.management.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import pt.finances.management.dto.AccountMemberDTO;
import pt.finances.management.entity.AccountInvite;
import pt.finances.management.entity.User;
import pt.finances.management.enums.ChangeAction;
import pt.finances.management.enums.ChangeEntityType;
import pt.finances.management.exception.ForbiddenException;
import pt.finances.management.exception.ResourceNotFoundException;
import pt.finances.management.repository.AccountInviteRepository;
import pt.finances.management.repository.UserRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Issue #94: members of a shared account and the one-time invites its owner creates. */
class AccountServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-05T15:00:00Z");
    private static final String TOKEN = "secret-token";
    private static final String TOKEN_HASH = AccountService.hash(TOKEN);

    private final CurrentUserService currentUserService = mock(CurrentUserService.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final AccountInviteRepository inviteRepository = mock(AccountInviteRepository.class);
    private final ChangeHistoryService changeHistoryService = mock(ChangeHistoryService.class);
    private final AccountService service = new AccountService(currentUserService, userRepository, inviteRepository,
            changeHistoryService, Clock.fixed(NOW, ZoneOffset.UTC), () -> TOKEN);

    private User owner;
    private User member;

    @BeforeEach
    void setUp() {
        owner = User.builder().id(1L).name("José").email("jose@example.com").build();
        member = User.builder().id(2L).name("Ana").email("ana@example.com").accountOwner(owner).build();
        when(userRepository.findAllByAccountOwnerIdOrderByNameAscIdAsc(1L)).thenReturn(List.of(member));
        when(inviteRepository.save(any(AccountInvite.class))).thenAnswer(invocation -> {
            AccountInvite invite = invocation.getArgument(0);
            if (invite.getId() == null) {
                invite.setId(50L);
            }
            return invite;
        });
    }

    @Test
    void membersAreTheOwnerFirstAndThenWhoJoined() {
        when(currentUserService.getCurrentUser()).thenReturn(owner);

        assertThat(service.getMembers()).extracting(AccountMemberDTO::name).containsExactly("José", "Ana");
    }

    @Test
    void membersSayWhichOneOwnsTheAccount() {
        when(currentUserService.getCurrentUser()).thenReturn(owner);

        assertThat(service.getMembers()).extracting(AccountMemberDTO::accountOwner).containsExactly(true, false);
    }

    @Test
    void aMemberSeesTheSameMembersWithThemselvesMarked() {
        when(currentUserService.getCurrentUser()).thenReturn(member);

        assertThat(service.getMembers()).extracting(AccountMemberDTO::you).containsExactly(false, true);
    }

    @Test
    void theOwnerIsAMemberOfTheirAccount() {
        assertThat(service.requireMember(owner, 1L)).isSameAs(owner);
    }

    @Test
    void someoneWhoJoinedIsAMember() {
        when(userRepository.findByIdAndAccountOwnerId(2L, 1L)).thenReturn(Optional.of(member));

        assertThat(service.requireMember(owner, 2L)).isSameAs(member);
    }

    @Test
    void someoneOutsideTheAccountIsNotAMember() {
        when(userRepository.findByIdAndAccountOwnerId(9L, 1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.requireMember(owner, 9L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Choose a person from this account");
    }

    @Test
    void aNewInviteReturnsItsToken() {
        when(currentUserService.getCurrentUser()).thenReturn(owner);

        assertThat(service.createInvite().token()).isEqualTo(TOKEN);
    }

    @Test
    void aNewInviteStoresOnlyTheHashOfItsToken() {
        when(currentUserService.getCurrentUser()).thenReturn(owner);

        service.createInvite();

        verify(inviteRepository).save(argThat(invite -> invite.getTokenHash().equals(TOKEN_HASH)));
    }

    @Test
    void aNewInviteExpiresAfterSevenDays() {
        when(currentUserService.getCurrentUser()).thenReturn(owner);

        assertThat(service.createInvite().expiresAt()).isEqualTo(NOW.plus(Duration.ofDays(7)));
    }

    @Test
    void aNewInviteIsForTheOwnersAccount() {
        when(currentUserService.getCurrentUser()).thenReturn(owner);

        service.createInvite();

        verify(inviteRepository).save(argThat(invite -> invite.getAccountOwner() == owner));
    }

    @Test
    void aNewInviteIsInTheHistory() {
        when(currentUserService.getCurrentUser()).thenReturn(owner);

        service.createInvite();

        verify(changeHistoryService).recordCreated(eq(ChangeEntityType.INVITE), eq(50L), eq("Invite"), anyMap());
    }

    @Test
    void aMemberCannotCreateInvites() {
        when(currentUserService.getCurrentUser()).thenReturn(member);

        assertThatThrownBy(service::createInvite)
                .isInstanceOf(ForbiddenException.class)
                .hasMessage("Only the account owner can manage invites");
    }

    @Test
    void aMemberCannotListInvites() {
        when(currentUserService.getCurrentUser()).thenReturn(member);

        assertThatThrownBy(service::getPendingInvites).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void pendingInvitesAreThoseNotUsedRevokedOrExpiredNow() {
        when(currentUserService.getCurrentUser()).thenReturn(owner);

        service.getPendingInvites();

        verify(inviteRepository)
                .findAllByAccountOwnerIdAndUsedAtIsNullAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDescIdDesc(1L, NOW);
    }

    @Test
    void revokingAnInviteStampsWhen() {
        when(currentUserService.getCurrentUser()).thenReturn(owner);
        AccountInvite invite = pendingInvite();
        when(inviteRepository.findByIdAndAccountOwnerId(50L, 1L)).thenReturn(Optional.of(invite));

        service.revokeInvite(50L);

        assertThat(invite.getRevokedAt()).isEqualTo(NOW);
    }

    @Test
    void aRevokedInviteIsInTheHistory() {
        when(currentUserService.getCurrentUser()).thenReturn(owner);
        when(inviteRepository.findByIdAndAccountOwnerId(50L, 1L)).thenReturn(Optional.of(pendingInvite()));

        service.revokeInvite(50L);

        verify(changeHistoryService).recordDeleted(eq(ChangeEntityType.INVITE), eq(50L), eq("Invite"), anyMap());
    }

    @Test
    void anInviteThatIsNoLongerPendingCannotBeRevoked() {
        when(currentUserService.getCurrentUser()).thenReturn(owner);
        AccountInvite used = pendingInvite();
        used.setUsedAt(NOW.minusSeconds(60));
        when(inviteRepository.findByIdAndAccountOwnerId(50L, 1L)).thenReturn(Optional.of(used));

        assertThatThrownBy(() -> service.revokeInvite(50L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Invite not found");
    }

    @Test
    void aPendingInviteCanBeUsedToRegister() {
        AccountInvite invite = pendingInvite();
        when(inviteRepository.findByTokenHash(TOKEN_HASH)).thenReturn(Optional.of(invite));

        assertThat(service.requireUsableInvite(TOKEN)).isSameAs(invite);
    }

    @ParameterizedTest
    @ValueSource(strings = {"unknown", "used", "revoked", "expired"})
    void anyUnusableInviteGetsTheSameAnswer(String state) {
        AccountInvite invite = pendingInvite();
        switch (state) {
            case "used" -> invite.setUsedAt(NOW.minusSeconds(60));
            case "revoked" -> invite.setRevokedAt(NOW.minusSeconds(60));
            case "expired" -> invite.setExpiresAt(NOW);
            default -> invite = null;
        }
        when(inviteRepository.findByTokenHash(TOKEN_HASH)).thenReturn(Optional.ofNullable(invite));

        assertThatThrownBy(() -> service.requireUsableInvite(TOKEN))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("This invite link is invalid, already used or expired");
    }

    @Test
    void acceptingAnInviteMarksItUsedByTheNewMember() {
        AccountInvite invite = pendingInvite();

        service.acceptInvite(invite, member);

        assertThat(invite).extracting(AccountInvite::getUsedAt, AccountInvite::getUsedBy).containsExactly(NOW, member);
    }

    @Test
    void theNewMemberIsInTheOwnersHistory() {
        service.acceptInvite(pendingInvite(), member);

        verify(changeHistoryService).record(eq(owner), eq(member), eq(ChangeAction.CREATED),
                eq(ChangeEntityType.MEMBER), eq(2L), eq("Ana"), anyList());
    }

    @Test
    void theTokenHashIsSha256InHex() {
        assertThat(AccountService.hash("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    private AccountInvite pendingInvite() {
        return AccountInvite.builder()
                .id(50L)
                .accountOwner(owner)
                .tokenHash(TOKEN_HASH)
                .createdAt(NOW.minus(Duration.ofDays(1)))
                .expiresAt(NOW.plus(Duration.ofDays(6)))
                .build();
    }
}

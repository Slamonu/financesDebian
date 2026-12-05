package pt.finances.management.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.finances.management.dto.AccountInviteCreatedDTO;
import pt.finances.management.dto.AccountInviteDTO;
import pt.finances.management.dto.AccountMemberDTO;
import pt.finances.management.dto.FieldChangeDTO;
import pt.finances.management.entity.AccountInvite;
import pt.finances.management.entity.User;
import pt.finances.management.enums.ChangeAction;
import pt.finances.management.enums.ChangeEntityType;
import pt.finances.management.exception.ForbiddenException;
import pt.finances.management.exception.ResourceNotFoundException;
import pt.finances.management.repository.AccountInviteRepository;
import pt.finances.management.repository.UserRepository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The shared account (#94): its members, and the one-time invites its owner creates so that someone can register
 * into it. An account is identified by its owner (DEV-19); members joined with an invite (INV-ACC-1).
 */
@Service
public class AccountService {

    static final Duration INVITE_LIFETIME = Duration.ofDays(7);
    static final String INVALID_INVITE_MESSAGE = "This invite link is invalid, already used or expired";
    static final String OWNER_ONLY_MESSAGE = "Only the account owner can manage invites";
    static final String NOT_A_MEMBER_MESSAGE = "Choose a person from this account";
    private static final int TOKEN_BYTES = 32;

    private final CurrentUserService currentUserService;
    private final UserRepository userRepository;
    private final AccountInviteRepository inviteRepository;
    private final ChangeHistoryService changeHistoryService;
    private final Clock clock;
    private final Supplier<String> tokenGenerator;

    @Autowired
    public AccountService(CurrentUserService currentUserService,
                         UserRepository userRepository,
                         AccountInviteRepository inviteRepository,
                         ChangeHistoryService changeHistoryService) {
        this(currentUserService, userRepository, inviteRepository, changeHistoryService,
                Clock.systemUTC(), AccountService::randomToken);
    }

    AccountService(CurrentUserService currentUserService,
                   UserRepository userRepository,
                   AccountInviteRepository inviteRepository,
                   ChangeHistoryService changeHistoryService,
                   Clock clock,
                   Supplier<String> tokenGenerator) {
        this.currentUserService = currentUserService;
        this.userRepository = userRepository;
        this.inviteRepository = inviteRepository;
        this.changeHistoryService = changeHistoryService;
        this.clock = clock;
        this.tokenGenerator = tokenGenerator;
    }

    /** The signed-in user's account members: the owner first, then the others by name. */
    @Transactional(readOnly = true)
    public List<AccountMemberDTO> getMembers() {
        User signedIn = currentUserService.getCurrentUser();
        User owner = signedIn.accountOwnerOrSelf();
        List<User> members = new ArrayList<>();
        members.add(owner);
        members.addAll(userRepository.findAllByAccountOwnerIdOrderByNameAscIdAsc(owner.getId()));
        return members.stream()
                .map(member -> new AccountMemberDTO(
                        member.getId(),
                        member.getName(),
                        member.getEmail(),
                        member.getId().equals(owner.getId()),
                        member.getId().equals(signedIn.getId())
                ))
                .toList();
    }

    /** The member of the given account with this id: the Person a Transaction can be for (INV-LED-20). */
    public User requireMember(User accountOwner, Long userId) {
        if (accountOwner.getId().equals(userId)) {
            return accountOwner;
        }
        return userRepository.findByIdAndAccountOwnerId(userId, accountOwner.getId())
                .orElseThrow(() -> new IllegalArgumentException(NOT_A_MEMBER_MESSAGE));
    }

    /** A new one-time invite (INV-ACC-2, INV-ACC-4). The token is returned here only; just its hash is stored. */
    @Transactional
    public AccountInviteCreatedDTO createInvite() {
        User owner = requireSignedInOwner();
        String token = tokenGenerator.get();
        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        AccountInvite invite = inviteRepository.save(AccountInvite.builder()
                .accountOwner(owner)
                .tokenHash(hash(token))
                .createdAt(now)
                .expiresAt(now.plus(INVITE_LIFETIME))
                .build());
        changeHistoryService.recordCreated(ChangeEntityType.INVITE, invite.getId(), "Invite",
                Map.of("expiresAt", invite.getExpiresAt().toString()));
        return new AccountInviteCreatedDTO(invite.getId(), token, invite.getCreatedAt(), invite.getExpiresAt());
    }

    /** The owner's invites that can still be used, newest first. */
    @Transactional(readOnly = true)
    public List<AccountInviteDTO> getPendingInvites() {
        User owner = requireSignedInOwner();
        return inviteRepository
                .findAllByAccountOwnerIdAndUsedAtIsNullAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDescIdDesc(
                        owner.getId(), clock.instant())
                .stream()
                .map(invite -> new AccountInviteDTO(invite.getId(), invite.getCreatedAt(), invite.getExpiresAt()))
                .toList();
    }

    /** Revokes one of the owner's pending invites; an unknown, used, revoked or expired one is not found. */
    @Transactional
    public void revokeInvite(Long inviteId) {
        User owner = requireSignedInOwner();
        Instant now = clock.instant();
        AccountInvite invite = inviteRepository.findByIdAndAccountOwnerId(inviteId, owner.getId())
                .filter(candidate -> candidate.isPendingAt(now))
                .orElseThrow(() -> new ResourceNotFoundException("Invite not found"));
        invite.setRevokedAt(now);
        changeHistoryService.recordDeleted(ChangeEntityType.INVITE, invite.getId(), "Invite",
                Map.of("expiresAt", invite.getExpiresAt().toString()));
    }

    /**
     * The pending invite with this token, for registration (INV-ACC-3). Every unusable token gets the same answer,
     * so it doesn't reveal whether the token ever existed.
     */
    @Transactional(readOnly = true)
    public AccountInvite requireUsableInvite(String token) {
        Instant now = clock.instant();
        return inviteRepository.findByTokenHash(hash(token))
                .filter(invite -> invite.isPendingAt(now))
                .orElseThrow(() -> new IllegalArgumentException(INVALID_INVITE_MESSAGE));
    }

    /** Marks the invite used by the member who just registered with it, and logs that they joined. */
    @Transactional
    public void acceptInvite(AccountInvite invite, User member) {
        invite.setUsedAt(clock.instant());
        invite.setUsedBy(member);
        inviteRepository.save(invite);
        changeHistoryService.record(invite.getAccountOwner(), member, ChangeAction.CREATED, ChangeEntityType.MEMBER,
                member.getId(), member.getName(), List.of(
                        new FieldChangeDTO("name", null, member.getName()),
                        new FieldChangeDTO("email", null, member.getEmail())
                ));
    }

    static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }

    private User requireSignedInOwner() {
        User signedIn = currentUserService.getCurrentUser();
        if (signedIn.getAccountOwner() != null) {
            throw new ForbiddenException(OWNER_ONLY_MESSAGE);
        }
        return signedIn;
    }

    private static String randomToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}

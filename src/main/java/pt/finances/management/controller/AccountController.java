package pt.finances.management.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import pt.finances.management.dto.AccountInviteCreatedDTO;
import pt.finances.management.dto.AccountInviteDTO;
import pt.finances.management.dto.AccountMemberDTO;
import pt.finances.management.service.AccountService;

import java.util.List;

/** The signed-in user's shared account: its members and, for the owner, its invites (#94). */
@RestController
@RequestMapping("/api/account")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @GetMapping("/members")
    public List<AccountMemberDTO> getMembers() {
        return accountService.getMembers();
    }

    @GetMapping("/invites")
    public List<AccountInviteDTO> getInvites() {
        return accountService.getPendingInvites();
    }

    @PostMapping("/invites")
    @ResponseStatus(HttpStatus.CREATED)
    public AccountInviteCreatedDTO createInvite() {
        return accountService.createInvite();
    }

    @DeleteMapping("/invites/{inviteId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeInvite(@PathVariable Long inviteId) {
        accountService.revokeInvite(inviteId);
    }
}

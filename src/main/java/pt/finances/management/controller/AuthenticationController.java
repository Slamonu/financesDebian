package pt.finances.management.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import pt.finances.management.dto.AuthRegisterRequestDTO;
import pt.finances.management.dto.AuthenticationResponseDTO;
import pt.finances.management.dto.LoginRequestDTO;
import pt.finances.management.dto.UserResponseDTO;
import pt.finances.management.exception.InvalidCredentialsException;
import pt.finances.management.mapper.UserMapper;
import pt.finances.management.security.AuthenticationRateLimiter;
import pt.finances.management.service.AuthenticationService;
import pt.finances.management.service.CurrentUserService;

@RestController
@RequestMapping("/api/auth")
public class AuthenticationController {

    private static final Logger log = LoggerFactory.getLogger(AuthenticationController.class);

    private final AuthenticationService authenticationService;
    private final CurrentUserService currentUserService;
    private final UserMapper userMapper;
    private final AuthenticationRateLimiter rateLimiter;

    public AuthenticationController(AuthenticationService authenticationService,
                                    CurrentUserService currentUserService,
                                    UserMapper userMapper,
                                    AuthenticationRateLimiter rateLimiter) {
        this.authenticationService = authenticationService;
        this.currentUserService = currentUserService;
        this.userMapper = userMapper;
        this.rateLimiter = rateLimiter;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthenticationResponseDTO register(@Valid @RequestBody AuthRegisterRequestDTO request,
                                              HttpServletRequest httpRequest) {
        rateLimiter.acquireRegistration(httpRequest.getRemoteAddr());
        return authenticationService.register(request);
    }

    /**
     * Refused with 429 before the password is checked while the account or the client address has too many recent
     * failures (#13). Failures are counted and logged, without the password; a success clears the account's count.
     */
    @PostMapping("/login")
    public AuthenticationResponseDTO login(@Valid @RequestBody LoginRequestDTO request,
                                           HttpServletRequest httpRequest) {
        String address = httpRequest.getRemoteAddr();
        rateLimiter.checkLogin(address, request.email());
        try {
            AuthenticationResponseDTO response = authenticationService.login(request);
            rateLimiter.recordLoginSuccess(request.email());
            return response;
        } catch (InvalidCredentialsException ex) {
            rateLimiter.recordLoginFailure(address, request.email());
            log.warn("Failed login for {} from {}", forLog(request.email()), address);
            throw ex;
        }
    }

    /** The email as typed, kept to one line so it can't forge extra log lines. */
    private static String forLog(String email) {
        return email == null ? "" : email.trim().replaceAll("[\\r\\n\\t]", "_");
    }

    @GetMapping("/me")
    public UserResponseDTO me() {
        return userMapper.toResponseDTO(currentUserService.getCurrentUser());
    }
}

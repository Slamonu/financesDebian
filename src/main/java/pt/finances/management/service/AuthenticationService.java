package pt.finances.management.service;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.finances.management.dto.AuthRegisterRequestDTO;
import pt.finances.management.dto.AuthenticationResponseDTO;
import pt.finances.management.dto.LoginRequestDTO;
import pt.finances.management.entity.AccountInvite;
import pt.finances.management.entity.User;
import pt.finances.management.exception.EmailAlreadyRegisteredException;
import pt.finances.management.exception.InvalidCredentialsException;
import pt.finances.management.mapper.UserMapper;
import pt.finances.management.repository.UserRepository;
import pt.finances.management.security.JwtService;

import java.util.Locale;

@Service
public class AuthenticationService {

    private static final String DEFAULT_ROLE = "ROLE_USER";
    private static final String TOKEN_TYPE = "Bearer";
    private static final String INVALID_CREDENTIALS_MESSAGE = "Invalid email or password";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final UserMapper userMapper;
    private final UnitService unitService;
    private final AccountService accountService;

    public AuthenticationService(UserRepository userRepository,
                                 PasswordEncoder passwordEncoder,
                                 AuthenticationManager authenticationManager,
                                 JwtService jwtService,
                                 UserMapper userMapper,
                                 UnitService unitService,
                                 AccountService accountService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
        this.userMapper = userMapper;
        this.unitService = unitService;
        this.accountService = accountService;
    }

    @Transactional
    public AuthenticationResponseDTO register(AuthRegisterRequestDTO request) {
        String email = normalizeEmail(request.email());
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw duplicateEmail();
        }

        // With an invite the new user joins the inviter's shared account (#94); without one they get their own.
        AccountInvite invite = hasText(request.inviteToken())
                ? accountService.requireUsableInvite(request.inviteToken().trim())
                : null;

        User user = User.builder()
                .name(request.name().trim())
                .email(email)
                .password(passwordEncoder.encode(request.password()))
                .role(DEFAULT_ROLE)
                .accountOwner(invite == null ? null : invite.getAccountOwner())
                .build();

        try {
            User savedUser = userRepository.save(user);
            if (invite == null) {
                unitService.createDefaultUnits(savedUser);
            } else {
                accountService.acceptInvite(invite, savedUser);
            }
            return toAuthenticationResponse(savedUser);
        } catch (DataIntegrityViolationException ex) {
            throw duplicateEmail();
        }
    }

    @Transactional(readOnly = true)
    public AuthenticationResponseDTO login(LoginRequestDTO request) {
        String email = normalizeEmail(request.email());
        try {
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(email, request.password())
            );
        } catch (AuthenticationException ex) {
            throw new InvalidCredentialsException(INVALID_CREDENTIALS_MESSAGE);
        }

        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new InvalidCredentialsException(INVALID_CREDENTIALS_MESSAGE));
        return toAuthenticationResponse(user);
    }

    /** A session for a user who was let in some other way than by password, i.e. the demo account (#96). */
    public AuthenticationResponseDTO signInAs(User user) {
        return toAuthenticationResponse(user);
    }

    private AuthenticationResponseDTO toAuthenticationResponse(User user) {
        return new AuthenticationResponseDTO(
                jwtService.generateToken(user.getEmail()),
                TOKEN_TYPE,
                userMapper.toResponseDTO(user)
        );
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private EmailAlreadyRegisteredException duplicateEmail() {
        return new EmailAlreadyRegisteredException("An account with this email already exists");
    }
}

package pt.finances.management.controller;

import jakarta.validation.Valid;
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
import pt.finances.management.mapper.UserMapper;
import pt.finances.management.service.AuthenticationService;
import pt.finances.management.service.CurrentUserService;

@RestController
@RequestMapping("/api/auth")
public class AuthenticationController {

    private final AuthenticationService authenticationService;
    private final CurrentUserService currentUserService;
    private final UserMapper userMapper;

    public AuthenticationController(AuthenticationService authenticationService,
                                    CurrentUserService currentUserService,
                                    UserMapper userMapper) {
        this.authenticationService = authenticationService;
        this.currentUserService = currentUserService;
        this.userMapper = userMapper;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthenticationResponseDTO register(@Valid @RequestBody AuthRegisterRequestDTO request) {
        return authenticationService.register(request);
    }

    @PostMapping("/login")
    public AuthenticationResponseDTO login(@Valid @RequestBody LoginRequestDTO request) {
        return authenticationService.login(request);
    }

    @GetMapping("/me")
    public UserResponseDTO me() {
        return userMapper.toResponseDTO(currentUserService.getCurrentUser());
    }
}

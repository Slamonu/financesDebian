package pt.finances.management.controller;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.finances.management.demo.DemoAccountService;
import pt.finances.management.dto.AuthenticationResponseDTO;
import pt.finances.management.service.AuthenticationService;

/**
 * Try the demo (#96): signs in to the demo account without a password; 404 while the demo is off.
 */
@RestController
@RequestMapping("/api/auth")
public class DemoController {

    private final DemoAccountService demoAccountService;
    private final AuthenticationService authenticationService;

    public DemoController(DemoAccountService demoAccountService, AuthenticationService authenticationService) {
        this.demoAccountService = demoAccountService;
        this.authenticationService = authenticationService;
    }

    @PostMapping("/demo")
    public AuthenticationResponseDTO signInToTheDemo() {
        return authenticationService.signInAs(demoAccountService.signInUser());
    }
}

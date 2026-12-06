package pt.finances.management;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import pt.finances.management.repository.UserRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #96: with the demo off (the default), there is no demo login, no button and no demo account.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:demo-account-off")
@AutoConfigureMockMvc
class DemoAccountDisabledApiIntegrationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Test
    void demoLoginIsNotFoundWhileTheDemoIsOff() throws Exception {
        mockMvc.perform(post("/api/auth/demo"))
                .andExpect(status().isNotFound());
    }

    @Test
    void theLoginPageHasNoDemoButtonWhileTheDemoIsOff() throws Exception {
        mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("id=\"tryDemo\""))));
    }

    @Test
    void noDemoAccountIsCreatedWhileTheDemoIsOff() throws Exception {
        mockMvc.perform(post("/api/auth/demo"));

        assertThat(userRepository.findByEmailIgnoreCase("demo@my-wallet.invalid")).isEmpty();
    }
}

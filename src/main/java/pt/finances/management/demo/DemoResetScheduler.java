package pt.finances.management.demo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * With the demo on (#96): creates the demo account when the app starts, if it doesn't exist yet, and resets it every
 * night ({@code demo.reset-cron}, Lisbon time). A failure is logged and never stops the app.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "demo.enabled", havingValue = "true")
public class DemoResetScheduler {

    private static final Logger log = LoggerFactory.getLogger(DemoResetScheduler.class);

    private final DemoAccountService demoAccountService;

    public DemoResetScheduler(DemoAccountService demoAccountService) {
        this.demoAccountService = demoAccountService;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void createTheDemoAccountIfMissing() {
        try {
            demoAccountService.ensureSeeded();
        } catch (RuntimeException exception) {
            log.error("Could not create the demo account", exception);
        }
    }

    @Scheduled(cron = "${demo.reset-cron:0 30 4 * * *}", zone = "${demo.zone:Europe/Lisbon}")
    public void resetEveryNight() {
        try {
            demoAccountService.reset();
        } catch (RuntimeException exception) {
            log.error("Could not reset the demo account", exception);
        }
    }
}

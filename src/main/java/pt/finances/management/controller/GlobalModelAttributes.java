package pt.finances.management.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;
import pt.finances.management.service.AppVersionProvider;

@ControllerAdvice
public class GlobalModelAttributes {

    private final AppVersionProvider appVersionProvider;
    private final boolean demoEnabled;

    public GlobalModelAttributes(AppVersionProvider appVersionProvider,
                                 @Value("${demo.enabled:false}") boolean demoEnabled) {
        this.appVersionProvider = appVersionProvider;
        this.demoEnabled = demoEnabled;
    }

    /** Whether the login page offers Try the demo (#96). */
    @ModelAttribute("demoEnabled")
    public boolean demoEnabled() {
        return demoEnabled;
    }

    @ModelAttribute("appVersion")
    public String appVersion() {
        return appVersionProvider.version();
    }
}

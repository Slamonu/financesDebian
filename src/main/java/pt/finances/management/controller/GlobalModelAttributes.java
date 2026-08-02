package pt.finances.management.controller;

import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;
import pt.finances.management.service.AppVersionProvider;

@ControllerAdvice
public class GlobalModelAttributes {

    private final AppVersionProvider appVersionProvider;

    public GlobalModelAttributes(AppVersionProvider appVersionProvider) {
        this.appVersionProvider = appVersionProvider;
    }

    @ModelAttribute("appVersion")
    public String appVersion() {
        return appVersionProvider.version();
    }
}

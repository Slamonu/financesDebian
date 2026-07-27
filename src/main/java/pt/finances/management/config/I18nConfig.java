package pt.finances.management.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.i18n.LocaleContext;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.i18n.SimpleLocaleContext;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.i18n.CookieLocaleResolver;

import java.time.Duration;
import java.util.List;
import java.util.Locale;

@Configuration
public class I18nConfig {

    private static final List<String> SUPPORTED_LANGUAGES = List.of("en", "pt");

    @Bean
    public LocaleResolver localeResolver() {
        CookieLocaleResolver resolver = new RequestParameterAwareCookieLocaleResolver("finance-language");
        resolver.setDefaultLocaleFunction(request -> Locale.ENGLISH);
        resolver.setCookieMaxAge(Duration.ofDays(365));
        resolver.setCookiePath("/");
        resolver.setLanguageTagCompliant(true);
        return resolver;
    }

    @Bean
    public HandlerInterceptor languageChangeInterceptor(LocaleResolver localeResolver) {
        return new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request,
                                     HttpServletResponse response,
                                     Object handler) {
                String language = request.getParameter("lang");
                if (language != null && SUPPORTED_LANGUAGES.contains(language)) {
                    Locale locale = Locale.forLanguageTag(language);
                    LocaleContextHolder.setLocale(locale);
                    localeResolver.setLocale(request, response, locale);
                }
                return true;
            }
        };
    }

    @Bean
    public WebMvcConfigurer webMvcConfigurer(HandlerInterceptor languageChangeInterceptor) {
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addInterceptor(languageChangeInterceptor);
            }
        };
    }

    private static final class RequestParameterAwareCookieLocaleResolver extends CookieLocaleResolver {

        private RequestParameterAwareCookieLocaleResolver(String cookieName) {
            super(cookieName);
        }

        @Override
        public Locale resolveLocale(HttpServletRequest request) {
            Locale locale = resolveRequestParameterLocale(request);
            return locale != null ? locale : super.resolveLocale(request);
        }

        @Override
        public LocaleContext resolveLocaleContext(HttpServletRequest request) {
            Locale locale = resolveRequestParameterLocale(request);
            return locale != null ? new SimpleLocaleContext(locale) : super.resolveLocaleContext(request);
        }

        private Locale resolveRequestParameterLocale(HttpServletRequest request) {
            String language = request.getParameter("lang");
            return language != null && SUPPORTED_LANGUAGES.contains(language)
                    ? Locale.forLanguageTag(language)
                    : null;
        }
    }
}

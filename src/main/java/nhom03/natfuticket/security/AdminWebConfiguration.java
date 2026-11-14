package nhom03.natfuticket.security;

import nhom03.natfuticket.service.SystemSettingsService;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import tools.jackson.databind.ObjectMapper;

@Configuration
public class AdminWebConfiguration {
    @Bean
    public FilterRegistrationBean<PlatformMaintenanceFilter> platformMaintenanceFilter(
            SystemSettingsService settings, ObjectMapper mapper) {
        var registration =
                new FilterRegistrationBean<>(new PlatformMaintenanceFilter(settings, mapper));
        // Servlet security runs at -100; this filter sees the authenticated principal.
        registration.setOrder(0);
        registration.addUrlPatterns("/api/*");
        return registration;
    }
}

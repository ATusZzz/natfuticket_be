package nhom03.natfuticket.security;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import nhom03.natfuticket.logging.RequestLoggingFilter;
import nhom03.natfuticket.dto.response.ErrorResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.authentication.session.NullAuthenticatedSessionStrategy;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

@Slf4j
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {
    private static final String SESSION_REQUIRED_HEADER = "X-Auth-Session-Required";

    @Value("${app.cors.allowed-origins}")
    private List<String> allowedOrigins;

    @Value("${app.jwt.cookie.secure:false}")
    private boolean cookieSecure;

    @Value("${app.jwt.cookie.same-site:Lax}")
    private String cookieSameSite;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public DaoAuthenticationProvider authenticationProvider(
            CustomerUserDetailsService userDetailsService,
            PasswordEncoder passwordEncoder
    ) {
        DaoAuthenticationProvider provider =
                new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return provider;
    }

    @Bean
    public AuthenticationManager authenticationManager(
            AuthenticationConfiguration configuration
    ) {
        return configuration.getAuthenticationManager();
    }

    @Bean
    public CookieCsrfTokenRepository csrfTokenRepository() {
        if ("None".equals(cookieSameSite) && !cookieSecure) {
            throw new IllegalStateException("SameSite=None yêu cầu Secure=true");
        }

        CookieCsrfTokenRepository repository =
                CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookiePath("/");
        repository.setCookieCustomizer(cookie ->
                cookie.secure(cookieSecure).sameSite(cookieSameSite)
        );
        return repository;
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(allowedOrigins);
        configuration.addExposedHeader(SESSION_REQUIRED_HEADER);
        configuration.setAllowedMethods(
                List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
        );
        configuration.setAllowedHeaders(
                List.of("Content-Type", "Accept", "X-XSRF-TOKEN", "Idempotency-Key", "X-Booking-Captcha")
        );
        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source =
                new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            JwtService jwtService,
            CustomerUserDetailsService userDetailsService,
            ObjectMapper objectMapper
    ) throws Exception {

        JwtAuthenticationFilter jwtFilter =
                new JwtAuthenticationFilter(jwtService, userDetailsService);

        http
                .cors(cors ->
                        cors.configurationSource(corsConfigurationSource())
                )
                .csrf(csrf ->
                        csrf.spa()
                                .csrfTokenRepository(csrfTokenRepository())
                                // JWT xác thực lại mỗi request. AuthController đổi cookie tại ranh giới phiên.
                                .sessionAuthenticationStrategy(new NullAuthenticatedSessionStrategy())
                                .ignoringRequestMatchers("/api/payments/sepay/webhook"))
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                )
                .requestCache(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/auth/csrf").permitAll()
                                        .requestMatchers(
                                                HttpMethod.POST, "/api/payments/sepay/webhook")
                                        .permitAll()
                                        .requestMatchers(
                                                "/api/users/transactions",
                                                "/api/users/transactions/**",
                                                "/api/users/tickets",
                                                "/api/users/tickets/**")
                                        .hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.GET, "/api/banners", "/api/platform-config").permitAll()
                        .requestMatchers("/api/admin", "/api/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/bookings", "/api/bookings/**", "/api/users/bookings").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.GET, "/api/events", "/api/events/{slug}").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/categories").permitAll()
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/auth/login",
                                "/api/auth/logout",
                                "/api/auth/register",
                                "/api/auth/refresh",
                                "/api/auth/verify-otp",
                                "/api/auth/resend-otp",
                                "/api/auth/forgot-password",
                                "/api/auth/reset-password"
                        ).permitAll()
                        .anyRequest().authenticated()
                )
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, exception) -> {
                            response.setHeader(SESSION_REQUIRED_HEADER, "true");
                            writeError(request, response, objectMapper, HttpStatus.UNAUTHORIZED,
                                    "SESSION_REQUIRED",
                                    "Bạn cần đăng nhập hoặc phiên đăng nhập đã hết hiệu lực");
                        })
                        .accessDeniedHandler((request, response, exception) -> {
                            boolean csrf = exception instanceof CsrfException;
                            writeError(request, response, objectMapper, HttpStatus.FORBIDDEN,
                                    csrf ? "CSRF_REJECTED" : "ACCESS_DENIED",
                                    csrf ? "CSRF token thiếu hoặc không hợp lệ"
                                            : "Bạn không có quyền thực hiện thao tác này");
                        })
                )
                .authenticationProvider(
                        authenticationProvider(userDetailsService, passwordEncoder())
                )
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    private void writeError(
            HttpServletRequest request,
            HttpServletResponse response,
            ObjectMapper objectMapper,
            HttpStatus status,
            String reason,
            String message
    ) throws IOException {
        if (status == HttpStatus.UNAUTHORIZED
                && (request.getContextPath() + "/api/auth/me").equals(request.getRequestURI())) {
            log.debug("Kiểm tra phiên không thành công status=401 route=/api/auth/me");
        } else {
            log.warn("Kiểm tra bảo mật từ chối yêu cầu method={} status={} reason={}",
                    RequestLoggingFilter.method(request), status.value(), reason);
        }

        ErrorResponse errorResponse = new ErrorResponse(
                Instant.now(),
                status.value(),
                status.getReasonPhrase(),
                message,
                request.getRequestURI(),
                null
        );

        response.setStatus(status.value());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getWriter(), errorResponse);
    }
}

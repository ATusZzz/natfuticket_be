package nhom03.natfuticket.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import nhom03.natfuticket.dto.response.ErrorResponse;
import nhom03.natfuticket.service.SystemSettingsService;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.Instant;

public class PlatformMaintenanceFilter extends OncePerRequestFilter {
    private final SystemSettingsService settings;
    private final ObjectMapper mapper;

    public PlatformMaintenanceFilter(SystemSettingsService settings, ObjectMapper mapper) {
        this.settings = settings;
        this.mapper = mapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !path.startsWith("/api/")
                || path.startsWith("/api/auth/")
                || path.startsWith("/api/admin/")
                || path.equals("/api/admin")
                || path.equals("/api/platform-config")
                // SePay still signs notifications for orders placed before maintenance.
                || ("POST".equals(request.getMethod()) && path.equals("/api/payments/sepay/webhook"))
                || "OPTIONS".equals(request.getMethod());
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        boolean admin =
                authentication != null
                        && authentication.getAuthorities().stream()
                                .anyMatch(
                                        authority -> authority.getAuthority().equals("ROLE_ADMIN"));
        boolean maintenance = false;
        if (!admin) {
            try {
                maintenance = settings.publicConfig().maintenanceMode();
            } catch (RuntimeException ex) {
                unavailable(
                        request,
                        response,
                        "Không thể tải cấu hình vận hành. Vui lòng thử lại sau.");
                return;
            }
        }
        if (maintenance) {
            unavailable(request, response, "Hệ thống đang bảo trì. Vui lòng quay lại sau.");
            return;
        }
        chain.doFilter(request, response);
    }

    private void unavailable(
            HttpServletRequest request, HttpServletResponse response, String message)
            throws IOException {
        response.setStatus(503);
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json");
        response.setHeader("Retry-After", "300");
        mapper.writeValue(
                response.getWriter(),
                new ErrorResponse(
                        Instant.now(),
                        503,
                        "Service Unavailable",
                        message,
                        request.getRequestURI(),
                        null));
    }
}

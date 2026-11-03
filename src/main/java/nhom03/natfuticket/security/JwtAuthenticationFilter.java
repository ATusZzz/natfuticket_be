package nhom03.natfuticket.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import nhom03.natfuticket.entity.Account;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final CustomerUserDetailsService userDetailsService;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {

        String accessToken = jwtService.getTokenFromCookie(request, "access_token");

        if (accessToken == null || accessToken.isBlank()
                || SecurityContextHolder.getContext().getAuthentication() != null) {
            filterChain.doFilter(request, response);
            return;
        }

        try {
            Claims claims = jwtService.extractClaims(accessToken, true);
            Long accountId = claims.get("uid", Long.class);
            Long tokenVersion = claims.get("sessionVersion", Long.class);
            String email = claims.getSubject();

            if (accountId == null || accountId <= 0
                    || tokenVersion == null || tokenVersion < 0
                    || email == null || email.isBlank()) {
                throw new IllegalArgumentException("Thông tin JWT không hợp lệ");
            }

            CustomerUserDetails userDetails =
                    userDetailsService.loadUserByAccountId(accountId);
            Account account = userDetails.getAccount();

            if (!userDetails.isEnabled()
                    || !userDetails.isAccountNonLocked()
                    || !email.equals(account.getEmail())
                    || !tokenVersion.equals(account.getSessionVersion())) {
                SecurityContextHolder.clearContext();
            } else {
                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(
                                userDetails, null, userDetails.getAuthorities()
                        );
                SecurityContextHolder.getContext().setAuthentication(authentication);
            }
        } catch (JwtException | IllegalArgumentException | UsernameNotFoundException exception) {
            SecurityContextHolder.clearContext();
        }

        filterChain.doFilter(request, response);
    }
}

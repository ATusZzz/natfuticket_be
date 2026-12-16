package nhom03.natfuticket.service;

import jakarta.servlet.http.HttpServletResponse;

public interface CookieService {

    void addTokenCookies(HttpServletResponse response, String accessToken, String refreshToken);

    void addAccessTokenCookie(HttpServletResponse response, String accessToken);
    void deleteTokenCookies(HttpServletResponse response);
}

package nhom03.natfuticket;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import nhom03.natfuticket.enums.RoleEnum;
import nhom03.natfuticket.security.JwtService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

@SpringBootTest
class NatfuticketApplicationTests {

    @Autowired
    private JwtService jwtService;

    @Test
    void contextLoads() {
        String accessToken = jwtService.generateAccessToken(
                4L, "customer4@natfu.test", RoleEnum.CUSTOMER, 1L);
        String refreshToken = jwtService.generateRefreshToken(
                4L, "customer4@natfu.test", RoleEnum.CUSTOMER, 1L);

        assertEquals(4L, jwtService.extractClaims(accessToken, true).get("uid", Long.class));
        assertEquals("REFRESH", jwtService.extractClaims(refreshToken, false)
                .get("tokenType", String.class));
        assertNotEquals(accessToken, refreshToken);
    }

}

package nhom03.natfuticket.service;

import jakarta.persistence.EntityManager;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import nhom03.natfuticket.dto.request.ChangePasswordRequest;
import nhom03.natfuticket.entity.Account;
import nhom03.natfuticket.repository.AccountRepository;
import nhom03.natfuticket.repository.RefreshTokenRepository;
import nhom03.natfuticket.repository.UserRepository;
import nhom03.natfuticket.security.JwtService;
import nhom03.natfuticket.service.impl.AuthServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ChangePasswordTests {
    private static final String CURRENT = "CurrentPassword123";
    private static final String NEXT = "NewPassword123";
    private final AccountRepository accounts = mock(AccountRepository.class);
    private final RefreshTokenRepository tokens = mock(RefreshTokenRepository.class);
    private final EntityManager entityManager = mock(EntityManager.class);
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private ValidatorFactory factory;
    private Validator validator;
    private AuthService auth;
    private Account account;

    @BeforeEach
    void setup() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = spy(factory.getValidator());
        auth = new AuthServiceImpl(accounts, mock(UserRepository.class), encoder,
                mock(OtpService.class), mock(EmailService.class), tokens, mock(JwtService.class),
                entityManager, validator);
        account = new Account();
        account.setAccountId(4L);
        account.setPasswordHash(encoder.encode(CURRENT));
        account.setSessionVersion(7L);
        when(accounts.findByIdForUpdate(4L)).thenReturn(Optional.of(account));
    }

    @AfterEach
    void close() {
        factory.close();
    }

    @Test
    void blankCurrentStopsBeforeReadingAccountOrValidatingOtherFields() {
        // Kiểm tra: dừng khi mật khẩu hiện tại để trống.
        var request = new ChangePasswordRequest(" ", "", "");
        assertEquals(Set.of("currentPassword"), invalidFields(request));
        verifyNoInteractions(accounts, tokens, entityManager);
        verify(validator, never()).validateProperty(request, "newPassword");
    }

    @Test
    void wrongCurrentWinsOverInvalidNewAndConfirmation() {
        // Kiểm tra: ưu tiên báo mật khẩu hiện tại không đúng.
        var request = new ChangePasswordRequest("WrongPassword123", "1", "");
        var error = assertThrows(IllegalArgumentException.class, () -> auth.changePassword(4L, request));
        assertEquals("Mật khẩu hiện tại không chính xác.", error.getMessage());
        verify(validator, never()).validateProperty(request, "newPassword");
        verify(accounts, never()).saveAndFlush(any());
        verifyNoInteractions(tokens);
    }

    @Test
    void currentHasNoSizeConstraintAndIsCheckedByEncoder() {
        // Kiểm tra: kiểm tra mật khẩu hiện tại bằng encoder.
        var request = new ChangePasswordRequest("x".repeat(100), NEXT, NEXT);
        var error = assertThrows(IllegalArgumentException.class, () -> auth.changePassword(4L, request));
        assertEquals("Mật khẩu hiện tại không chính xác.", error.getMessage());
    }

    @Test
    void invalidNewStopsBeforeCheckingConfirmation() {
        // Kiểm tra: dừng khi mật khẩu mới không hợp lệ.
        var request = new ChangePasswordRequest(CURRENT, "123", "");
        assertEquals(Set.of("newPassword"), invalidFields(request));
        verify(validator, never()).validateProperty(request, "confirmPassword");
        verifyNoInteractions(tokens);
    }

    @Test
    void newMatchingOldWinsOverInvalidConfirmation() {
        // Kiểm tra: ưu tiên báo mật khẩu mới trùng cũ.
        var request = new ChangePasswordRequest(CURRENT, CURRENT, "");
        var error = assertThrows(IllegalArgumentException.class, () -> auth.changePassword(4L, request));
        assertEquals("Mật khẩu mới phải khác mật khẩu hiện tại.", error.getMessage());
        verify(validator, never()).validateProperty(request, "confirmPassword");
    }

    @Test
    void utf8LimitUsesFriendlyMessageAndStopsBeforeConfirmation() {
        // Kiểm tra: từ chối mật khẩu vượt giới hạn byte UTF-8.
        var request = new ChangePasswordRequest(CURRENT, "Aa1" + "á".repeat(35), "");
        var error = assertThrows(IllegalArgumentException.class, () -> auth.changePassword(4L, request));
        assertEquals("Mật khẩu mới quá dài. Vui lòng chọn mật khẩu ngắn hơn.", error.getMessage());
        verify(validator, never()).validateProperty(request, "confirmPassword");
    }

    @Test
    void blankAndMismatchedConfirmationAreHandledAfterNewPasswordPasses() {
        // Kiểm tra: kiểm tra xác nhận sau khi mật khẩu mới hợp lệ.
        assertEquals(Set.of("confirmPassword"), invalidFields(new ChangePasswordRequest(CURRENT, NEXT, "")));
        var error = assertThrows(IllegalArgumentException.class,
                () -> auth.changePassword(4L, new ChangePasswordRequest(CURRENT, NEXT, "OtherPassword123")));
        assertEquals("Mật khẩu xác nhận không khớp.", error.getMessage());
        verifyNoInteractions(tokens);
    }

    @Test
    void successPreservesWhitespaceHashesPasswordAndRevokesSession() {
        // Kiểm tra: giữ khoảng trắng hợp lệ, băm mật khẩu mới và thu hồi phiên.
        String next = " " + NEXT + " ";
        var result = auth.changePassword(4L, new ChangePasswordRequest(CURRENT, next, next));
        assertEquals("Đổi mật khẩu thành công. Vui lòng đăng nhập lại.", result.message());
        assertTrue(encoder.matches(next, account.getPasswordHash()));
        assertFalse(encoder.matches(NEXT, account.getPasswordHash()));
        assertEquals(8L, account.getSessionVersion());
        var order = inOrder(entityManager, accounts, tokens);
        order.verify(entityManager).refresh(account);
        order.verify(accounts).saveAndFlush(account);
        order.verify(tokens).deleteAllByAccountId(4L);
    }

    @Test
    void missingAccountReturns401() {
        // Kiểm tra: trả 401 khi không tìm thấy tài khoản.
        when(accounts.findByIdForUpdate(4L)).thenReturn(Optional.empty());
        var error = assertThrows(ResponseStatusException.class,
                () -> auth.changePassword(4L, new ChangePasswordRequest(CURRENT, NEXT, NEXT)));
        assertEquals(401, error.getStatusCode().value());
        verifyNoInteractions(tokens, entityManager);
    }

    private Set<String> invalidFields(ChangePasswordRequest request) {
        var error = assertThrows(ConstraintViolationException.class, () -> auth.changePassword(4L, request));
        return error.getConstraintViolations().stream()
                .map(violation -> violation.getPropertyPath().toString()).collect(Collectors.toSet());
    }
}

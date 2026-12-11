package nhom03.natfuticket.controller;

import com.cloudinary.Cloudinary;
import com.cloudinary.Uploader;
import nhom03.natfuticket.dto.request.UpdateProfileRequest;
import nhom03.natfuticket.entity.Account;
import nhom03.natfuticket.entity.Image;
import nhom03.natfuticket.entity.User;
import nhom03.natfuticket.enums.GenderEnum;
import nhom03.natfuticket.enums.ImageTypeEnum;
import nhom03.natfuticket.enums.RoleEnum;
import nhom03.natfuticket.repository.AccountRepository;
import nhom03.natfuticket.repository.ImageRepository;
import nhom03.natfuticket.repository.UserRepository;
import nhom03.natfuticket.security.CustomerUserDetails;
import nhom03.natfuticket.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@EnabledIfSystemProperty(named = "natfu.test.database", matches = "true")
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:postgresql://127.0.0.1:55439/natfu_ticket_dev_nwte",
        "spring.datasource.username=natfu_verify", "spring.datasource.password=",
        "spring.mail.username=test@example.invalid", "spring.mail.password=test-only",
        "spring.data.redis.url=redis://127.0.0.1:1",
        "app.jwt.secret.access=profile-test-only-access-key-at-least-32-bytes",
        "app.jwt.secret.refresh=profile-test-only-refresh-key-at-least-32-bytes",
        "cloudinary.cloud-name=test-only", "cloudinary.api-key=test-only",
        "cloudinary.api-secret=test-only", "spring.jpa.show-sql=false"
})
@AutoConfigureMockMvc
class UserProfileApiTests {
    @Autowired private MockMvc mvc;
    @Autowired private AccountRepository accounts;
    @Autowired private UserRepository users;
    @Autowired private ImageRepository images;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private UserService service;
    @MockitoBean private Cloudinary cloudinary;
    private Uploader uploader;
    private Account account;
    private User profile;
    private String publicId;

    @BeforeEach
    void setup() throws Exception {
        uploader = mock(Uploader.class);
        when(cloudinary.uploader()).thenReturn(uploader);
        publicId = "profile-test-" + UUID.randomUUID();
        when(uploader.upload(any(), anyMap())).thenReturn(Map.of(
                "secure_url", "https://example.invalid/new.png", "public_id", publicId));
        when(uploader.destroy(anyString(), anyMap())).thenReturn(Map.of("result", "not found"));
        account = new Account();
        account.setEmail(UUID.randomUUID() + "@example.invalid");
        account.setPasswordHash("test-only-not-used-for-login");
        account.setIsEmailVerified(true);
        accounts.saveAndFlush(account);
        profile = new User();
        profile.setAccount(account);
        profile.setFullName("Tên ban đầu");
        users.saveAndFlush(profile);
    }

    @AfterEach
    void cleanup() {
        if (account != null && account.getAccountId() != null) {
            jdbc.update("DELETE FROM users WHERE account_id = ?", account.getAccountId());
            jdbc.update("DELETE FROM accounts WHERE account_id = ?", account.getAccountId());
        }
        jdbc.update("DELETE FROM images WHERE image_public_id LIKE 'profile-test-%'");
    }

    @Test
    void authenticatedUserGetsOwnProfileWithoutPrivateAccountFields() throws Exception {
        // Kiểm tra: chỉ trả hồ sơ cá nhân và không lộ dữ liệu tài khoản nhạy cảm.
        mvc.perform(get("/api/users/me").with(user(new CustomerUserDetails(account))))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.userId").value(profile.getUserId()))
                .andExpect(jsonPath("$.fullName").value("Tên ban đầu"))
                .andExpect(jsonPath("$.avatarUrl").isEmpty())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.account").doesNotExist());
    }

    @Test
    void guestAndMissingCsrfAreRejected() throws Exception {
        // Kiểm tra: từ chối khách chưa đăng nhập và yêu cầu thiếu CSRF.
        mvc.perform(get("/api/users/me")).andExpect(status().isUnauthorized());
        mvc.perform(request(validJson()).with(csrf())).andExpect(status().isUnauthorized());
        mvc.perform(request(validJson()).with(user(new CustomerUserDetails(account))))
                .andExpect(status().isForbidden());
    }

    @Test
    void allRolesCanUpdateAndMeReflectsTheSavedName() throws Exception {
        // Kiểm tra: lưu hồ sơ và cập nhật tên ở API phiên đăng nhập.
        for (RoleEnum role : RoleEnum.values()) {
            account.setRole(role);
            mvc.perform(request(validJson()).with(user(new CustomerUserDetails(account))).with(csrf()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.fullName").value("Tên mới"))
                    .andExpect(jsonPath("$.phone").value("0912345678"));
        }
        assertEquals("Tên mới", users.findProfileByAccountId(account.getAccountId()).orElseThrow().getFullName());
        mvc.perform(get("/api/auth/me").with(user(new CustomerUserDetails(account))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.fullName").value("Tên mới"));
        verifyNoInteractions(uploader);
    }

    @Test
    void invalidPhoneTodayBirthdayAndMissingNameReturnValidationErrors() throws Exception {
        // Kiểm tra: từ chối điện thoại, ngày sinh và họ tên không hợp lệ.
        String invalid = "{\"fullName\":\" \",\"phone\":\"091234567890123\",\"dateOfBirth\":\""
                + LocalDate.now() + "\",\"gender\":\"OTHER\",\"removeAvatar\":false}";
        mvc.perform(request(invalid).with(user(new CustomerUserDetails(account))).with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.fullName").exists())
                .andExpect(jsonPath("$.validationErrors.phone").exists())
                .andExpect(jsonPath("$.validationErrors.dateOfBirth").exists());
        assertEquals("Tên ban đầu", service.getProfile(account.getAccountId()).fullName());
        verifyNoInteractions(uploader);
    }

    @Test
    void missingJsonAndWrongPartContentTypeUseErrorResponse() throws Exception {
        // Kiểm tra: trả lỗi thống nhất khi thiếu JSON hoặc sai kiểu multipart.
        mvc.perform(multipart("/api/users/me").with(r -> { r.setMethod("PATCH"); return r; })
                        .with(user(new CustomerUserDetails(account))).with(csrf()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.path").value("/api/users/me"));
        mvc.perform(multipart("/api/users/me")
                        .file(new MockMultipartFile("profile", "", "text/plain", validJson().getBytes(StandardCharsets.UTF_8)))
                        .with(r -> { r.setMethod("PATCH"); return r; })
                        .with(user(new CustomerUserDetails(account))).with(csrf()))
                .andExpect(status().isUnsupportedMediaType()).andExpect(jsonPath("$.status").value(415));
    }

    @Test
    void replacementAndRemovalPersistAndCleanOldFilesAfterCommit() throws Exception {
        // Kiểm tra: thay và xóa avatar rồi dọn ảnh cũ sau commit.
        Image old = seedAvatar();
        mvc.perform(request(validJson()).file(file()).with(user(new CustomerUserDetails(account))).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.avatarUrl").value("https://example.invalid/new.png"));
        verify(uploader).destroy(eq(old.getImagePublicId()), anyMap());
        verify(uploader, never()).destroy(eq(publicId), anyMap());
        assertFalse(images.existsById(old.getImageId()));
        var saved = users.findProfileByAccountId(account.getAccountId()).orElseThrow();
        assertEquals(ImageTypeEnum.AVATAR, saved.getAvatar().getType());
        mvc.perform(request(validJson().replace("false", "true"))
                        .with(user(new CustomerUserDetails(account))).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.avatarUrl").isEmpty());
        verify(uploader).destroy(eq(publicId), anyMap());
        assertNull(users.findProfileByAccountId(account.getAccountId()).orElseThrow().getAvatar());
    }

    @Test
    void failedCloudUploadRollsBackInformationAndKeepsOldAvatar() throws Exception {
        // Kiểm tra: giữ hồ sơ và avatar cũ khi upload lỗi.
        Image old = seedAvatar();
        when(uploader.upload(any(), anyMap())).thenThrow(new java.io.IOException("test upload failure"));
        mvc.perform(request(validJson()).file(file()).with(user(new CustomerUserDetails(account))).with(csrf()))
                .andExpect(status().isBadGateway()).andExpect(jsonPath("$.status").value(502));
        var unchanged = service.getProfile(account.getAccountId());
        assertEquals("Tên ban đầu", unchanged.fullName());
        assertEquals(old.getImageUrl(), unchanged.avatarUrl());
        verify(uploader, never()).destroy(anyString(), anyMap());
    }

    @Test
    void failedDatabaseWriteRollsBackAndCleansTheNewUploadOnly() throws Exception {
        // Kiểm tra: rollback DB và chỉ xóa ảnh vừa upload khi ghi dữ liệu lỗi.
        Image old = seedAvatar();
        when(uploader.upload(any(), anyMap())).thenReturn(Map.of(
                "secure_url", "https://example.invalid/" + "x".repeat(1100), "public_id", publicId));
        assertThrows(RuntimeException.class, () -> service.updateProfile(account.getAccountId(),
                new UpdateProfileRequest("Tên mới", null, null, GenderEnum.OTHER, false), file()));
        verify(uploader).destroy(eq(publicId), anyMap());
        verify(uploader, never()).destroy(eq(old.getImagePublicId()), anyMap());
        var unchanged = service.getProfile(account.getAccountId());
        assertEquals("Tên ban đầu", unchanged.fullName());
        assertEquals(old.getImageUrl(), unchanged.avatarUrl());
    }

    private Image seedAvatar() {
        Image image = new Image();
        image.setType(ImageTypeEnum.AVATAR);
        image.setImageUrl("https://example.invalid/old.png");
        image.setImagePublicId("profile-test-" + UUID.randomUUID());
        images.saveAndFlush(image);
        profile.setAvatar(image);
        users.saveAndFlush(profile);
        return image;
    }

    private MockMultipartFile file() {
        return new MockMultipartFile("avatar", "avatar.png", "image/png", new byte[]{1, 2});
    }

    private MockMultipartHttpServletRequestBuilder request(String json) {
        return multipart("/api/users/me")
                .file(new MockMultipartFile("profile", "profile.json", "application/json", json.getBytes(StandardCharsets.UTF_8)))
                .with(r -> { r.setMethod("PATCH"); return r; });
    }

    private String validJson() {
        return "{\"fullName\":\" Tên mới \",\"phone\":\"+84912345678\",\"dateOfBirth\":null,\"gender\":\"FEMALE\",\"removeAvatar\":false}";
    }
}

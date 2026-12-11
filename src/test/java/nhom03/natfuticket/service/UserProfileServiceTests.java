package nhom03.natfuticket.service;

import com.cloudinary.Cloudinary;
import com.cloudinary.Uploader;
import jakarta.validation.Validation;
import nhom03.natfuticket.dto.CloudinaryUploadResult;
import nhom03.natfuticket.dto.request.UpdateProfileRequest;
import nhom03.natfuticket.entity.Account;
import nhom03.natfuticket.entity.Image;
import nhom03.natfuticket.entity.User;
import nhom03.natfuticket.enums.GenderEnum;
import nhom03.natfuticket.repository.ImageRepository;
import nhom03.natfuticket.repository.UserRepository;
import nhom03.natfuticket.service.impl.CloudinaryServiceImpl;
import nhom03.natfuticket.service.impl.UserAvatarServiceImpl;
import nhom03.natfuticket.service.impl.UserServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class UserProfileServiceTests {
    private final UserRepository users = mock(UserRepository.class);
    private final ImageRepository images = mock(ImageRepository.class);
    private final CloudinaryService cloud = mock(CloudinaryService.class);
    private final UserAvatarService avatars = new UserAvatarServiceImpl(images, cloud);
    private final UserService service = new UserServiceImpl(users, avatars);
    private final MockMultipartFile file = new MockMultipartFile("avatar", "avatar.png", "image/png", new byte[]{1});
    private User user;
    private Image oldImage;

    @BeforeEach
    void setup() {
        TransactionSynchronizationManager.initSynchronization();
        Account account = new Account();
        account.setAccountId(10L);
        account.setEmail("profile@example.invalid");
        user = new User();
        user.setUserId(20L);
        user.setAccount(account);
        user.setFullName("Tên cũ");
        oldImage = new Image();
        oldImage.setImagePublicId("old-avatar");
        oldImage.setImageUrl("https://example.invalid/old.png");
        user.setAvatar(oldImage);
        when(users.findProfileByAccountId(10L)).thenReturn(Optional.of(user));
        when(images.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(cloud.upload(file)).thenReturn(new CloudinaryUploadResult("https://example.invalid/new.png", "new-avatar"));
    }

    @AfterEach
    void cleanup() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    @Test
    void updatesInformationAndNormalizesVietnamesePhoneWithoutTouchingAvatar() {
        // Kiểm tra: cập nhật hồ sơ và chuẩn hóa điện thoại mà không đổi avatar.
        var response = service.updateProfile(10L, request(" +84 912-345-678 ", LocalDate.of(2000, 1, 1), false), null);
        assertEquals("Tên mới", response.fullName());
        assertEquals("0912345678", response.phone());
        assertEquals(GenderEnum.FEMALE, response.gender());
        assertSame(oldImage, user.getAvatar());
        verifyNoInteractions(cloud, images);
    }

    @Test
    void clearsOptionalFieldsAndReturnsDefaultAvatarAsNull() {
        // Kiểm tra: xóa trường tùy chọn và trả avatar mặc định rỗng.
        user.setAvatar(null);
        var response = service.updateProfile(10L, request(" ", null, false), null);
        assertNull(response.phone());
        assertNull(response.dateOfBirth());
        assertNull(response.avatarUrl());
    }

    @Test
    void replacementWinsOverRemoveAndDeletesOldFileOnlyAfterCommit() {
        // Kiểm tra: ưu tiên ảnh thay thế và xóa ảnh cũ sau commit.
        service.updateProfile(10L, request(null, null, true), file);
        assertEquals("new-avatar", user.getAvatar().getImagePublicId());
        verify(cloud).registerRollbackCleanup("new-avatar");
        var order = inOrder(images);
        order.verify(images).save(any());
        order.verify(images).flush();
        order.verify(images).delete(oldImage);
        verify(cloud, never()).delete(any());
        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        verify(cloud).delete("old-avatar");
    }

    @Test
    void removalDoesNotUploadAndDoesNotDeleteOldCloudFileOnRollback() {
        // Kiểm tra: không upload hoặc xóa ảnh cũ khi rollback thao tác gỡ avatar.
        service.updateProfile(10L, request(null, null, true), null);
        assertNull(user.getAvatar());
        verify(cloud, never()).upload(any());
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
        verify(cloud, never()).delete(any());
    }

    @Test
    void rejectsEmptyFileBeforeUploading() {
        // Kiểm tra: từ chối file rỗng trước khi upload.
        var empty = new MockMultipartFile("avatar", "empty.png", "image/png", new byte[0]);
        assertThrows(IllegalArgumentException.class,
                () -> service.updateProfile(10L, request(null, null, false), empty));
        assertSame(oldImage, user.getAvatar());
        verifyNoInteractions(cloud, images);
    }

    @Test
    void cloudFailureKeepsOldAvatarAndReturnsSharedHttpError() {
        // Kiểm tra: giữ avatar cũ khi Cloudinary lỗi.
        when(cloud.upload(file)).thenThrow(new RuntimeException("test upload failure"));
        var error = assertThrows(ResponseStatusException.class,
                () -> service.updateProfile(10L, request(null, null, false), file));
        assertEquals(502, error.getStatusCode().value());
        assertSame(oldImage, user.getAvatar());
        verifyNoInteractions(images);
    }

    @Test
    void databaseFailureOccursAfterRegisteringNewFileForRollback() {
        // Kiểm tra: đăng ký dọn ảnh mới trước khi ghi DB.
        when(images.save(any())).thenThrow(new IllegalStateException("test database failure"));
        assertThrows(IllegalStateException.class,
                () -> service.updateProfile(10L, request(null, null, false), file));
        verify(cloud).registerRollbackCleanup("new-avatar");
        verify(cloud, never()).delete("old-avatar");
    }

    @Test
    void missingProfileReturns404WithoutCallingAvatarService() {
        // Kiểm tra: trả 404 khi hồ sơ không tồn tại.
        var error = assertThrows(ResponseStatusException.class, () -> service.getProfile(999L));
        assertEquals(404, error.getStatusCode().value());
        verifyNoInteractions(cloud, images);
    }

    @Test
    void validationRejectsTodayFutureInvalidPhoneAndMissingRequiredInformation() {
        // Kiểm tra: từ chối ngày sinh, điện thoại và thông tin bắt buộc không hợp lệ.
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            assertFalse(validator.validate(request("091234567890123", LocalDate.now(), false)).isEmpty());
            assertFalse(validator.validate(request(null, LocalDate.now().plusDays(1), false)).isEmpty());
            assertFalse(validator.validate(new UpdateProfileRequest("  ", null, null, null, false)).isEmpty());
            assertTrue(validator.validate(request("+84912345678", LocalDate.now().minusDays(1), false)).isEmpty());
        }
    }

    @Test
    void cloudCleanupDeletesNewImageOnlyForRollback() throws Exception {
        // Kiểm tra: chỉ xóa ảnh mới khi transaction rollback.
        Cloudinary client = mock(Cloudinary.class);
        Uploader uploader = mock(Uploader.class);
        when(client.uploader()).thenReturn(uploader);
        when(uploader.destroy(anyString(), anyMap())).thenReturn(Map.of("result", "not found"));
        CloudinaryService cleanup = new CloudinaryServiceImpl(client);
        cleanup.registerRollbackCleanup("new-avatar");
        var sync = TransactionSynchronizationManager.getSynchronizations().getFirst();
        sync.afterCompletion(TransactionSynchronization.STATUS_COMMITTED);
        sync.afterCompletion(TransactionSynchronization.STATUS_UNKNOWN);
        verifyNoInteractions(uploader);
        sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
        verify(uploader).destroy(eq("new-avatar"), anyMap());
    }

    private UpdateProfileRequest request(String phone, LocalDate birthday, boolean remove) {
        return new UpdateProfileRequest(" Tên mới ", phone, birthday, GenderEnum.FEMALE, remove);
    }
}

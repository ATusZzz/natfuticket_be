package nhom03.natfuticket.service.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import nhom03.natfuticket.dto.CloudinaryUploadResult;
import nhom03.natfuticket.entity.Image;
import nhom03.natfuticket.entity.User;
import nhom03.natfuticket.enums.ImageTypeEnum;
import nhom03.natfuticket.repository.ImageRepository;
import nhom03.natfuticket.service.CloudinaryService;
import nhom03.natfuticket.service.UserAvatarService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserAvatarServiceImpl implements UserAvatarService {
    private final ImageRepository imageRepository;
    private final CloudinaryService cloudinaryService;

    @Override
    @Transactional
    public void updateAvatar(User user, MultipartFile avatar, boolean removeAvatar) {
        if (avatar == null && !removeAvatar) {
            return;
        }

        Image oldAvatar = user.getAvatar();
        user.setAvatar(avatar != null ? createAvatar(avatar) : null);

        // Flush persistence context để cập nhật User.avatar trước khi xóa Image cũ.
        imageRepository.flush();
        if (oldAvatar != null) {
            deleteOldAvatar(oldAvatar);
        }
    }

    private Image createAvatar(MultipartFile avatar) {
        if (avatar.isEmpty()) {
            throw new IllegalArgumentException("Ảnh đại diện không được để trống.");
        }

        CloudinaryUploadResult uploaded = uploadAvatar(avatar);
        cloudinaryService.registerRollbackCleanup(uploaded.publicId());

        Image image = new Image();
        image.setImageUrl(uploaded.imageUrl());
        image.setImagePublicId(uploaded.publicId());
        image.setType(ImageTypeEnum.AVATAR);
        return imageRepository.save(image);
    }

    private CloudinaryUploadResult uploadAvatar(MultipartFile avatar) {
        try {
            return cloudinaryService.upload(avatar);
        } catch (RuntimeException ex) {
            log.error("Không thể tải ảnh đại diện dependency=CLOUDINARY errorType={}",
                    ex.getClass().getSimpleName());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Không thể tải ảnh lên. Vui lòng kiểm tra ảnh và thử lại.");
        }
    }

    private void deleteOldAvatar(Image oldAvatar) {
        String publicId = oldAvatar.getImagePublicId();
        imageRepository.delete(oldAvatar);
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        cloudinaryService.delete(publicId);
                    }
                }
        );
    }
}

package nhom03.natfuticket.service;

import nhom03.natfuticket.entity.User;
import org.springframework.web.multipart.MultipartFile;

public interface UserAvatarService {
    void updateAvatar(User user, MultipartFile avatar, boolean removeAvatar);
}

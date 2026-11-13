package nhom03.natfuticket.service;

import nhom03.natfuticket.dto.request.UpdateProfileRequest;
import nhom03.natfuticket.dto.response.UserProfileResponse;
import org.springframework.web.multipart.MultipartFile;

public interface UserService {
    UserProfileResponse getProfile(Long accountId);
    UserProfileResponse updateProfile(Long accountId, UpdateProfileRequest request, MultipartFile avatar);
}

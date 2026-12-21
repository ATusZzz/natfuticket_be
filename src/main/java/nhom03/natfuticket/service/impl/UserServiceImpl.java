package nhom03.natfuticket.service.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import nhom03.natfuticket.dto.request.UpdateProfileRequest;
import nhom03.natfuticket.dto.response.UserProfileResponse;
import nhom03.natfuticket.entity.User;
import nhom03.natfuticket.logging.TransactionLog;
import nhom03.natfuticket.repository.UserRepository;
import nhom03.natfuticket.service.UserAvatarService;
import nhom03.natfuticket.service.UserService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
@Slf4j
public class UserServiceImpl implements UserService {
    private final UserRepository userRepository;
    private final UserAvatarService userAvatarService;

    @Override
    @Transactional(readOnly = true)
    public UserProfileResponse getProfile(Long accountId) {
        return toResponse(findUser(accountId));
    }

    @Override
    @Transactional
    public UserProfileResponse updateProfile(Long accountId, UpdateProfileRequest request,
                                             MultipartFile avatar) {
        User user = findUser(accountId);
        user.setFullName(request.fullName());
        user.setPhone(request.phone());
        user.setDateOfBirth(request.dateOfBirth());
        user.setGender(request.gender());
        userAvatarService.updateAvatar(user, avatar, request.removeAvatar());
        String avatarAction = avatar != null ? "UPDATE" : request.removeAvatar() ? "REMOVE" : "NONE";
        TransactionLog.afterCommit(() -> log.info("Đã cập nhật hồ sơ accountId={} avatarAction={}",
                accountId, avatarAction));
        return toResponse(user);
    }

    private User findUser(Long accountId) {
        return userRepository.findProfileByAccountId(accountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Không tìm thấy thông tin cá nhân."));
    }

    private UserProfileResponse toResponse(User user) {
        return new UserProfileResponse(user.getUserId(), user.getAccount().getEmail(),
                user.getFullName(), user.getPhone(), user.getDateOfBirth(), user.getGender(),
                user.getAvatar() == null ? null : user.getAvatar().getImageUrl());
    }
}

package nhom03.natfuticket.service;

import nhom03.natfuticket.dto.request.AdminUserRoleRequest;
import nhom03.natfuticket.dto.request.AdminUserSearchRequest;
import nhom03.natfuticket.dto.request.AdminUserStatusRequest;
import nhom03.natfuticket.dto.response.AdminPageResponse;
import nhom03.natfuticket.dto.response.AdminUserResponse;

public interface AdminUserService {
    AdminPageResponse<AdminUserResponse> search(AdminUserSearchRequest request);

    AdminUserResponse get(Long id);

    AdminUserResponse changeStatus(Long id, AdminUserStatusRequest request, Long actorId);

    AdminUserResponse changeRole(Long id, AdminUserRoleRequest request, Long actorId);
}

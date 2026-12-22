package nhom03.natfuticket.service.impl;

import lombok.RequiredArgsConstructor;

import nhom03.natfuticket.dto.request.AdminUserRoleRequest;
import nhom03.natfuticket.dto.request.AdminUserSearchRequest;
import nhom03.natfuticket.dto.request.AdminUserStatusRequest;
import nhom03.natfuticket.dto.response.AdminPageResponse;
import nhom03.natfuticket.dto.response.AdminUserResponse;
import nhom03.natfuticket.entity.Account;
import nhom03.natfuticket.enums.RoleEnum;
import nhom03.natfuticket.repository.AdminUserRepository;
import nhom03.natfuticket.repository.RefreshTokenRepository;
import nhom03.natfuticket.service.AdminAuditService;
import nhom03.natfuticket.service.AdminUserService;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;

@Service
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@Transactional(readOnly = true)
public class AdminUserServiceImpl implements AdminUserService {
    private final AdminUserRepository repository;
    private final RefreshTokenRepository refreshTokens;
    private final AdminAuditService audit;

    @Override
    public AdminPageResponse<AdminUserResponse> search(AdminUserSearchRequest request) {
        Specification<Account> filter = (root, query, cb) -> cb.conjunction();
        if (request.q() != null && !request.q().isBlank()) {
            String q =
                    "%"
                            + request.q()
                                    .strip()
                                    .toLowerCase(Locale.ROOT)
                                    .replace("\\", "\\\\")
                                    .replace("%", "\\%")
                                    .replace("_", "\\_")
                            + "%";
            filter =
                    filter.and(
                            (root, query, cb) -> {
                                var user =
                                        root.join(
                                                "user", jakarta.persistence.criteria.JoinType.LEFT);
                                return cb.or(
                                        cb.like(cb.lower(root.get("email")), q, '\\'),
                                        cb.like(cb.lower(user.get("fullName")), q, '\\'));
                            });
        }
        if (request.role() != null)
            filter =
                    filter.and(
                            (root, query, cb) ->
                                    cb.equal(root.get("role"), RoleEnum.valueOf(request.role())));
        if (request.active() != null)
            filter =
                    filter.and(
                            (root, query, cb) -> cb.equal(root.get("isActive"), request.active()));
        var result =
                repository.findAll(
                        filter,
                        PageRequest.of(
                                request.page() == null ? 0 : request.page(),
                                request.size() == null ? 10 : request.size(),
                                Sort.by(Sort.Direction.DESC, "accountId")));
        return AdminPageResponse.from(result.map(this::response));
    }

    @Override
    public AdminUserResponse get(Long id) {
        return response(
                repository
                        .findById(id)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "Không tìm thấy tài khoản.")));
    }

    @Override
    @Transactional
    public AdminUserResponse changeStatus(Long id, AdminUserStatusRequest request, Long actorId) {
        Account target = lockTarget(id, actorId);
        if (target.getIsActive().equals(request.active())) return response(target);
        if (!request.active()) ensureAdministratorRemains(target);
        String before = target.getIsActive().toString();
        target.setIsActive(request.active());
        invalidateSessions(target);
        audit.record(
                actorId,
                "ACCOUNT",
                id,
                "CHANGE_STATUS",
                request.reason(),
                before,
                request.active().toString());
        return response(target);
    }

    @Override
    @Transactional
    public AdminUserResponse changeRole(Long id, AdminUserRoleRequest request, Long actorId) {
        Account target = lockTarget(id, actorId);
        if (target.getRole() == request.role()) return response(target);
        if (request.role() == RoleEnum.STAFF || target.getRole() == RoleEnum.STAFF) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Tài khoản nhân viên gắn với một sự kiện. Nhà tổ chức quản lý tài khoản này tại sự kiện.");
        }
        if (request.role() != RoleEnum.ADMIN) ensureAdministratorRemains(target);
        if (request.role() == RoleEnum.ADMIN && !Boolean.TRUE.equals(target.getIsEmailVerified())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Tài khoản phải xác thực email trước khi được cấp quyền Admin.");
        }
        String before = target.getRole().name();
        target.setRole(request.role());
        invalidateSessions(target);
        audit.record(
                actorId,
                "ACCOUNT",
                id,
                "CHANGE_ROLE",
                request.reason(),
                before,
                request.role().name());
        return response(target);
    }

    private Account lockTarget(Long id, Long actorId) {
        // A stable lock order serializes concurrent administrator changes.
        repository.lockAdministrators();
        if (repository.findActiveAdministratorId(actorId).isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Quyền quản trị của bạn không còn hiệu lực.");
        }
        if (id.equals(actorId))
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Bạn không được tự khóa hoặc tự thay đổi vai trò của mình.");
        return repository
                .findForUpdate(id)
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản."));
    }

    private void ensureAdministratorRemains(Account target) {
        if (target.getRole() == RoleEnum.ADMIN
                && Boolean.TRUE.equals(target.getIsActive())
                && Boolean.TRUE.equals(target.getIsEmailVerified())
                && repository.countByRoleAndIsActiveTrueAndIsEmailVerifiedTrue(RoleEnum.ADMIN)
                        <= 1) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Hệ thống phải còn ít nhất một Admin hoạt động và đã xác thực.");
        }
    }

    private void invalidateSessions(Account account) {
        account.setSessionVersion(account.getSessionVersion() + 1);
        repository.saveAndFlush(account);
        refreshTokens.deleteAllByAccountId(account.getAccountId());
    }

    private AdminUserResponse response(Account account) {
        var user = account.getUser();
        return new AdminUserResponse(
                account.getAccountId(),
                account.getEmail(),
                user == null ? null : user.getFullName(),
                user == null ? null : user.getPhone(),
                account.getRole(),
                Boolean.TRUE.equals(account.getIsActive()),
                Boolean.TRUE.equals(account.getIsEmailVerified()),
                account.getCreatedAt());
    }
}

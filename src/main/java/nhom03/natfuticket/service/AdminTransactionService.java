package nhom03.natfuticket.service;

import nhom03.natfuticket.dto.request.AdminTransactionSearchRequest;
import nhom03.natfuticket.dto.response.*;

public interface AdminTransactionService {
    AdminPageResponse<AdminTransactionResponse> search(AdminTransactionSearchRequest request);

    AdminTransactionDetailResponse get(Long id);
}

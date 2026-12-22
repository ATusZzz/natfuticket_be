package nhom03.natfuticket.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import nhom03.natfuticket.dto.request.AdminTransactionSearchRequest;
import nhom03.natfuticket.repository.AdminPaymentRepository;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class AdminTransactionServiceImplTest {
    private final AdminPaymentRepository payments = mock(AdminPaymentRepository.class);
    private final AdminTransactionServiceImpl service =
            new AdminTransactionServiceImpl(payments, "Asia/Ho_Chi_Minh");

    @Test
    void missingPayment() {
        assertEquals(
                HttpStatus.NOT_FOUND,
                assertThrows(ResponseStatusException.class, () -> service.get(12L))
                        .getStatusCode());
    }

    @Test
    void rejectsReversedPeriodBeforeSearching() {
        var request =
                new AdminTransactionSearchRequest(
                        null, null, null, "2025-03-01", "2025-02-28", 0, 10);
        assertEquals(
                HttpStatus.BAD_REQUEST,
                assertThrows(ResponseStatusException.class, () -> service.search(request))
                        .getStatusCode());
        verifyNoInteractions(payments);
    }
}

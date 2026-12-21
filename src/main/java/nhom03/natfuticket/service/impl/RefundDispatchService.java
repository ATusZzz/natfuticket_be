package nhom03.natfuticket.service.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import nhom03.natfuticket.service.RefundService;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/** Executes external SePay calls outside the organizer's cancellation request. */
@Service
@RequiredArgsConstructor
@Slf4j
public class RefundDispatchService {
    private final RefundService refunds;

    @Async("refundExecutor")
    public void dispatch(long refundId) {
        try {
            refunds.executeRefund(refundId);
        } catch (Exception ex) {
            log.error("Không thể khởi chạy hoàn tiền refundId={} errorType={}",
                    refundId, ex.getClass().getSimpleName());
        }
    }
}

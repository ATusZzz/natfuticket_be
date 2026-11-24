package nhom03.natfuticket.service.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import nhom03.natfuticket.repository.RefundRepository;
import nhom03.natfuticket.service.RefundService;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Polls only pending refunds; ambiguous failures remain for manual review. */
@Component
@RequiredArgsConstructor
@Slf4j
public class RefundReconciliationJob {
    private final RefundRepository refunds;
    private final RefundService refundService;

    @Scheduled(fixedDelayString = "${refund.reconcile-delay-ms:30000}")
    public void reconcilePendingRefunds() {
        refunds.findWaitingIds().forEach(
                refundId -> {
                    try {
                        refundService.retryRefund(refundId);
                    } catch (Exception ex) {
                        log.warn("Không thể thử lại hoàn tiền {}", refundId);
                    }
                });
        refunds.findPendingIds().forEach(
                refundId -> {
                    try {
                        refundService.checkRefund(refundId);
                    } catch (Exception ex) {
                        log.warn("Không thể đối soát hoàn tiền {}", refundId);
                    }
                });
    }
}

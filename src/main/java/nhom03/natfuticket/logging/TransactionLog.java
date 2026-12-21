package nhom03.natfuticket.logging;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

public final class TransactionLog {
    private TransactionLog() {}

    public static void afterCommit(Runnable writeLog) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            writeLog.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                writeLog.run();
            }
        });
    }
}

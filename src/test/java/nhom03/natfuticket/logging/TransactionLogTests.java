package nhom03.natfuticket.logging;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.TransactionDefinition;

import static org.junit.jupiter.api.Assertions.*;

class TransactionLogTests {
    @Test
    void logsOnlySuccessfulCommits() {
        var transactions = new TransactionTemplate(new AbstractPlatformTransactionManager() {
            @Override
            protected Object doGetTransaction() { return new Object(); }

            @Override
            protected void doBegin(Object transaction, TransactionDefinition definition) {}

            @Override
            protected void doCommit(DefaultTransactionStatus status) {}

            @Override
            protected void doRollback(DefaultTransactionStatus status) {}
        });
        var logged = new java.util.ArrayList<String>();

        transactions.executeWithoutResult(status -> {
            TransactionLog.afterCommit(() -> logged.add("rolledBack"));
            status.setRollbackOnly();
        });
        transactions.executeWithoutResult(status -> {
            assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
            TransactionLog.afterCommit(() -> logged.add("committed"));
            assertTrue(logged.isEmpty());
        });

        assertEquals(java.util.List.of("committed"), logged);
    }
}

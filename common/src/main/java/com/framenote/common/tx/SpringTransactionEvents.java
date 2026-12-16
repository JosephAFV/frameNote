package com.framenote.common.tx;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Adaptador de {@link TransactionEvents} sobre la sincronización de transacciones de Spring. */
@Component
public class SpringTransactionEvents implements TransactionEvents {
    private static final Logger log = LoggerFactory.getLogger(SpringTransactionEvents.class);

    @Override
    public void afterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            safely(action);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                safely(action);
            }
        });
    }

    @Override
    public void afterRollback(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) return;
        TransactionSynchronization synchronization = new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) safely(action);
            }
        };
        TransactionSynchronizationManager.registerSynchronization(synchronization);
    }

    private static void safely(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException error) {
            log.warn("Acción posterior a la transacción falló: {}", error.getMessage());
        }
    }
}

package com.example.authservice.service;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Helper to defer external side effects (Redis, email, notifications) until after DB commit.
 */
public final class AfterCommitSupport {

    private AfterCommitSupport() {
    }

    public static void runAfterCommit(Runnable action) {
        if (action == null) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
            return;
        }
        action.run();
    }

    public static void runAsyncAfterCommit(Executor executor, Runnable action) {
        if (action == null) {
            return;
        }
        Runnable wrapped = AsyncContextSupport.wrap(action);
        runAfterCommit(() -> {
            if (executor != null) {
                CompletableFuture.runAsync(wrapped, executor);
            } else {
                CompletableFuture.runAsync(wrapped);
            }
        });
    }
}

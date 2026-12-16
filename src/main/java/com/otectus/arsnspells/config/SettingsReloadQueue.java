package com.otectus.arsnspells.config;

/**
 * A server-identity-scoped two-phase mailbox drained by the server's tick.
 * Only marks a reload generation applied after refresh/broadcast succeed, bounds consecutive
 * retries on failure, and recovers immediately on subsequent config edits.
 */
final class SettingsReloadQueue<S> {
    static final int MAX_RETRIES = 3;

    private S active;
    private long requested;
    private long applied;
    private long inFlight;
    private long failedGeneration;
    private int consecutiveFailures;

    synchronized void start(S server) {
        active = server;
        requested = 0L;
        applied = 0L;
        inFlight = 0L;
        failedGeneration = 0L;
        consecutiveFailures = 0;
    }

    synchronized void stop(S server) {
        if (active == server) {
            start(null);
        }
    }

    synchronized void request(S server) {
        if (server != null && server == active) {
            requested++;
            if (requested != failedGeneration) {
                consecutiveFailures = 0;
            }
        }
    }

    synchronized long claim(S server) {
        if (server == null || server != active || inFlight != 0L || requested == applied) {
            return 0L;
        }
        if (requested == failedGeneration && consecutiveFailures >= MAX_RETRIES) {
            return 0L;
        }
        inFlight = requested;
        return inFlight;
    }

    synchronized void complete(S server, long token) {
        if (server == null || server != active || token <= 0L || inFlight != token) {
            return;
        }
        applied = Math.max(applied, token);
        inFlight = 0L;
        failedGeneration = 0L;
        consecutiveFailures = 0;
    }

    synchronized void fail(S server, long token) {
        if (server == null || server != active || token <= 0L || inFlight != token) {
            return;
        }
        inFlight = 0L;
        if (failedGeneration == token) {
            consecutiveFailures++;
        } else {
            failedGeneration = token;
            consecutiveFailures = 1;
        }
    }

    synchronized boolean poll(S server) {
        long token = claim(server);
        if (token == 0L) {
            return false;
        }
        complete(server, token);
        return true;
    }
}

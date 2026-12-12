package com.otectus.arsnspells.config;

/** A server-identity-scoped mailbox drained by the server's tick. */
final class SettingsReloadQueue<S> {
    private S active;
    private long requested;
    private long applied;

    synchronized void start(S server) {
        active = server;
        requested = applied = 0;
    }

    synchronized void stop(S server) {
        if (active == server) start(null);
    }

    synchronized void request(S server) {
        if (server != null && server == active) requested++;
    }

    synchronized boolean poll(S server) {
        if (server == null || server != active || requested == applied) return false;
        applied = requested;
        return true;
    }
}

package com.otectus.arsnspells.client;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Side-safe monotonic connection epoch for client-bound packets (ANS-27).
 *
 * <p>Holds zero {@code net.minecraft.client.*} references so common packet handlers can capture
 * the active epoch on the network thread before {@code enqueueWork} without loading client classes
 * on a dedicated server. Disconnecting or joining a new world advances the epoch so stale queued
 * callbacks from a previous remote connection are ignored.
 */
public final class ClientConnectionEpoch {
    private static final AtomicLong EPOCH = new AtomicLong(0L);

    private ClientConnectionEpoch() {}

    public static long current() {
        return EPOCH.get();
    }

    public static long advance() {
        return EPOCH.incrementAndGet();
    }

    public static boolean isCurrent(long capturedEpoch) {
        return EPOCH.get() == capturedEpoch;
    }
}

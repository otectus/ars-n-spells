package com.otectus.arsnspells.config;

import org.junit.jupiter.api.Test;
import java.util.concurrent.CountDownLatch;

import static org.junit.jupiter.api.Assertions.*;

class SettingsReloadQueueTest {
    @Test
    void queuedAndLateWatcherEventsCannotFollowAStoppingWorld() throws InterruptedException {
        SettingsReloadQueue<Object> queue = new SettingsReloadQueue<>();
        Object first = new Object();
        Object next = new Object();
        queue.start(first);
        CountDownLatch queued = new CountDownLatch(1);
        CountDownLatch stopped = new CountDownLatch(1);
        Thread watcher = new Thread(() -> {
            queue.request(first);
            queue.request(first);
            queued.countDown();
            try {
                stopped.await();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return;
            }
            queue.request(first);
        });
        watcher.start();
        queued.await();
        assertTrue(queue.poll(first));
        assertFalse(queue.poll(first), "same-tick reloads coalesce");
        queue.request(first);
        queue.stop(first);
        queue.start(next);
        stopped.countDown();
        watcher.join();
        assertFalse(queue.poll(first));
        assertFalse(queue.poll(next));
        queue.request(next);
        queue.stop(first);
        assertTrue(queue.poll(next));
    }

    @Test
    void failedRefreshRetriesBoundlyAndRecoversOnSubsequentEditOrConcurrentEdit() {
        SettingsReloadQueue<Object> queue = new SettingsReloadQueue<>();
        Object server = new Object();
        queue.start(server);

        queue.request(server);
        for (int i = 0; i < SettingsReloadQueue.MAX_RETRIES; i++) {
            long token = queue.claim(server);
            assertTrue(token > 0L, "failed generation remains claimable up to retry limit");
            queue.fail(server, token);
        }
        assertEquals(0L, queue.claim(server), "retries stop once MAX_RETRIES exhausted on failing generation");

        // A valid subsequent edit advances generation and clears the failure lockout.
        queue.request(server);
        long recovered = queue.claim(server);
        assertTrue(recovered > 0L, "new edit must recover cleanly");
        // Another edit arriving while refresh is in flight must not be lost on completion.
        queue.request(server);
        queue.complete(server, recovered);
        long concurrentToken = queue.claim(server);
        assertTrue(concurrentToken > recovered, "concurrent edit during refresh stays pending");
        queue.complete(server, concurrentToken);
        assertEquals(0L, queue.claim(server));

        // Stopping mid-flight ignores late fail/complete calls.
        queue.request(server);
        long inFlight = queue.claim(server);
        assertTrue(inFlight > 0L);
        queue.stop(server);
        queue.complete(server, inFlight);
        queue.fail(server, inFlight);
        assertEquals(0L, queue.claim(server));
    }
}

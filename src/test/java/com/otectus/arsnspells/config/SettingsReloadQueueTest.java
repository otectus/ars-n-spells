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
}

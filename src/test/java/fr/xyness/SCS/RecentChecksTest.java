package fr.xyness.SCS;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

import fr.xyness.SCS.Utils.RecentChecks;

class RecentChecksTest {

    @Test
    void oneCheckPerPlayerPerDelay() {
        AtomicLong now = new AtomicLong(1_000_000);
        RecentChecks checks = new RecentChecks(3_600_000, now::get);
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        assertTrue(checks.tryStart(alice));
        assertFalse(checks.tryStart(alice));
        assertTrue(checks.tryStart(bob));
        now.addAndGet(3_599_999);
        assertFalse(checks.tryStart(alice));
        now.addAndGet(1);
        assertTrue(checks.tryStart(alice));
        assertFalse(checks.tryStart(alice));
    }

    @Test
    void clearMakesEveryCheckDue() {
        RecentChecks checks = new RecentChecks(3_600_000, () -> 5L);
        UUID alice = UUID.randomUUID();
        assertTrue(checks.tryStart(alice));
        checks.clear();
        assertTrue(checks.tryStart(alice));
    }

    @Test
    void twoJoinsAtOnceMakeOneRequest() throws Exception {
        RecentChecks checks = new RecentChecks(3_600_000, () -> 42L);
        UUID alice = UUID.randomUUID();
        AtomicInteger due = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            for (int i = 0; i < 16; i++) {
                pool.execute(() -> {
                    try {
                        start.await();
                    } catch (InterruptedException e) {
                        return;
                    }
                    if (checks.tryStart(alice)) due.incrementAndGet();
                });
            }
            start.countDown();
            pool.shutdown();
            assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }
        assertEquals(1, due.get());
    }
}

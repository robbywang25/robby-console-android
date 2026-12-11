package wang.robby.console.android;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.After;
import org.junit.Test;
import static org.junit.Assert.*;

public final class ExecutorLifecycleTest {
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    @After public void releaseExecutor() throws InterruptedException {
        executor.shutdownNow();
        assertTrue("Test executor must terminate", executor.awaitTermination(5, TimeUnit.SECONDS));
    }

    @Test public void destructionShutsDownExecutor() {
        assertFalse(executor.isShutdown());
        ExecutorLifecycle.destroy(executor);
        assertTrue(executor.isShutdown());
    }

    @Test public void tasksSubmittedAfterDestructionCannotRun() {
        AtomicBoolean ran = new AtomicBoolean();
        ExecutorLifecycle.destroy(executor);
        assertThrows(RejectedExecutionException.class, () -> executor.submit(() -> ran.set(true)));
        assertFalse(ran.get());
    }

    @Test public void repeatedDestructionIsSafe() {
        ExecutorLifecycle.destroy(executor);
        ExecutorLifecycle.destroy(executor);
        assertTrue(executor.isShutdown());
        assertThrows(RejectedExecutionException.class, () -> executor.execute(() -> fail("Must not run")));
    }

    @Test public void destructionInterruptsActiveReadAndDiscardsQueuedRead() throws InterruptedException {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch waiting = new CountDownLatch(1);
        AtomicBoolean interrupted = new AtomicBoolean();
        AtomicBoolean queuedRan = new AtomicBoolean();
        executor.execute(() -> {
            started.countDown();
            try { waiting.await(); }
            catch (InterruptedException stopped) { interrupted.set(true); }
        });
        assertTrue(started.await(5, TimeUnit.SECONDS));
        executor.execute(() -> queuedRan.set(true));
        ExecutorLifecycle.destroy(executor);
        assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));
        assertTrue(interrupted.get());
        assertFalse(queuedRan.get());
    }
}

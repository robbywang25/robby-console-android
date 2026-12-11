package wang.robby.console.android;

import java.util.concurrent.ExecutorService;

/** Releases an Activity-owned executor, including work that has not started. */
final class ExecutorLifecycle {
    private ExecutorLifecycle() {}

    static void destroy(ExecutorService executor) {
        executor.shutdownNow();
    }
}

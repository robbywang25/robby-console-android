package wang.robby.console.android.auth;

import java.util.ArrayDeque;
import java.util.concurrent.Executor;

/** Deterministic production-coordinator lifecycle with synthetic storage and no network. */
public final class LoginLifecycleHarness implements AuthCoordinator.Backend {
    private static final class Queue implements Executor, AuthCoordinator.Dispatcher, AuthCoordinator.Scheduler {
        final ArrayDeque<Runnable> tasks = new ArrayDeque<>();
        public void execute(Runnable task) { tasks.add(task); }
        public void post(Runnable task) { tasks.add(task); }
        public void after(Runnable task, long delay) { tasks.add(task); }
        void drain() { while (!tasks.isEmpty()) tasks.remove().run(); }
    }
    private final Queue worker = new Queue(), main = new Queue(), scheduler = new Queue();
    public final AuthCoordinator coordinator = new AuthCoordinator(null, this, worker, main, scheduler);
    public String failure;
    public boolean loggedIn;
    private long generation;
    public void drain() { worker.drain(); main.drain(); }
    public void poll() { scheduler.drain(); main.drain(); }
    public void callback() { coordinator.callbackValue("https://example.test/callback?code=synthetic"); }
    public long beginAuthorization() { return ++generation; }
    public String authorizationUrl(long reservation) { return "https://example.test/authorize"; }
    public String federatedUrl(long reservation, String provider) { return "https://example.test/federated/" + provider; }
    public void callback(String uri) throws Exception { complete(); }
    public Runnable clearLocal() { loggedIn = false; return () -> { }; }
    public AuthSession.DeviceGrant startDevice(long reservation) throws Exception {
        DeviceAuthorization info = new DeviceAuthorization("https://example.test/device", "TEST-CODE",
                System.currentTimeMillis() + 60000, 5);
        return new AuthSession.DeviceGrant(info, "synthetic-device-code", reservation, null,
                new DevicePollPolicy(60, 5, 0), () -> 0L);
    }
    public boolean pollDevice(AuthSession.DeviceGrant grant) throws Exception { complete(); return true; }
    private void complete() throws Exception {
        if (failure != null) throw new Exception(failure);
        loggedIn = true;
    }
}

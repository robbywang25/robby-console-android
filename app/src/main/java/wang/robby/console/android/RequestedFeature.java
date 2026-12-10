package wang.robby.console.android;

import wang.robby.console.android.auth.AuthCoordinator.LoginAttempt;

/** One allowlisted destination, bound to the login that may open it. */
final class RequestedFeature {
    private String pending, attemptId;

    String request(String id, boolean loggedIn, LoginAttempt attempt) {
        if (!allowed(id)) return null;
        clear();
        if (loggedIn) return id;
        pending = id;
        // A shortcut received during an ongoing login belongs to that login.
        if (attempt != null && !attempt.finished) attemptId = attempt.id;
        return null;
    }

    String take(boolean loggedIn, LoginAttempt attempt) {
        reconcile(attempt);
        if (!loggedIn || attemptId == null || !attempt.succeeded) return null;
        String id = pending;
        clear();
        return id;
    }

    /** Reconcile persistent state on attach, even if no onAuthError is delivered. */
    void reconcile(LoginAttempt attempt) {
        if (attemptId != null && (attempt == null || !attemptId.equals(attempt.id)
                || (attempt.finished && !attempt.succeeded))) clear();
    }

    String pending() { return pending; }
    String attemptId() { return attemptId; }
    void restore(String id, String loginAttemptId) {
        pending = allowed(id) ? id : null;
        attemptId = pending == null ? null : loginAttemptId;
    }
    void beginLogin(LoginAttempt attempt) {
        if (attempt == null) return; // A busy coordinator did not start another attempt.
        if (attemptId != null) clear();
        if (pending != null) attemptId = attempt.id;
    }
    void clear() { pending = null; attemptId = null; }

    private static boolean allowed(String id) {
        return id != null && !"overview".equals(id) && FeatureCatalog.find(id) != null;
    }
}

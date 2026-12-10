package wang.robby.console.android;

/** One allowlisted launcher destination, independent of Android intents and authentication UI. */
final class RequestedFeature {
    private String pending;
    private boolean browserReturned;

    String request(String id, boolean loggedIn) {
        if (!allowed(id)) return null;
        pending = id;
        browserReturned = false;
        return take(loggedIn);
    }

    String take(boolean loggedIn) {
        if (!loggedIn) return null;
        String id = pending;
        clear();
        return id;
    }

    String pending() { return pending; }
    void restore(String id, boolean returned) {
        pending = allowed(id) ? id : null;
        browserReturned = pending != null && returned;
    }
    boolean browserReturned() { return browserReturned; }
    // RESULT_CANCELED also comes from browsers that hand the callback back through an App Link.
    // Keep that callback eligible, but discard the destination before a later, separately started login.
    void onBrowserReturned() { browserReturned = pending != null; }
    void beginLogin() { if (browserReturned) clear(); }
    void clear() { pending = null; browserReturned = false; }

    private static boolean allowed(String id) {
        return id != null && !"overview".equals(id) && FeatureCatalog.find(id) != null;
    }
}

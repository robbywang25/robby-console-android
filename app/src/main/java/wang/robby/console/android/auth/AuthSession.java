package wang.robby.console.android.auth;

import android.content.Context;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.ArrayList;
import java.util.function.LongSupplier;
import javax.net.ssl.HttpsURLConnection;

/**
 * Public-client Authorization Code + PKCE session. All network methods must run on
 * a worker thread. Safe across Activity recreation and multiple helper instances
 * in the app's single Android process. Does not parse or trust ID-token claims.
 */
public final class AuthSession {
    public static final String ISSUER = AuthIssuerPolicy.PRIMARY;
    public static final String LEGACY_ISSUER = AuthIssuerPolicy.LEGACY;
    public static final String CLIENT_ID = "robby-console-android";
    public static final String AUDIENCE = "https://god.robby.wang/api/mobile/v1";
    public static final String REDIRECT_URI = "https://god.robby.wang/mobile/android/callback";
    /** The set 0.10.1–0.16.0 signed in with; such a session stays valid without the avatar write scope. */
    static final String PREVIOUS_SCOPES = "openid offline_access god.mobile.read god.mobile.clipboard.read "
            + "god.mobile.travel.read god.mobile.travel.current.read god.mobile.analytics.read "
            + "god.mobile.sites.health.read god.mobile.domains.read god.mobile.okx.read "
            + "god.mobile.wechat.read god.mobile.prompts.read "
            + "god.mobile.travel.entries.write god.mobile.travel.people.write god.mobile.tokens.read";
    public static final String PROFILE_WRITE = "god.mobile.profile.write";
    /** The set 0.17.0–0.24.x signed in with: the previous one plus saving the avatar. */
    static final String PROFILE_SCOPES = PREVIOUS_SCOPES + " " + PROFILE_WRITE;
    /** 个人中心 writes: binding the contact email, removing a sign-in binding, signing out the other devices. */
    public static final String ACCOUNT_WRITE = "god.mobile.account.write";
    /** Every new sign-in asks for exactly this set. */
    public static final String SCOPES = PROFILE_SCOPES + " " + ACCOUNT_WRITE;
    /**
     * A stored or refreshed session may hold the current set or one of the earlier, strictly smaller ones, so adding a
     * write scope never signs anyone out; only the action that needs it asks for a new sign-in. Anything else is invalid.
     */
    static boolean acceptedScope(String scope) { return SCOPES.equals(scope) || PROFILE_SCOPES.equals(scope) || PREVIOUS_SCOPES.equals(scope); }
    /**
     * Sign-in with a Google or Apple account bound in the user center: the God login service (not Authelia) issues the
     * tokens, read-only. Such a session is stored with kind "federated" and refreshed and revoked at that service; any
     * write asks for a Passkey sign-in.
     */
    public static final String FEDERATED_ISSUER = "https://god.robby.wang/session";
    static final String FEDERATED_BASE = "https://god.robby.wang/session/app/";
    public static final String FEDERATED_START = FEDERATED_BASE + "start", FEDERATED_TOKEN = FEDERATED_BASE + "token", FEDERATED_REVOKE = FEDERATED_BASE + "revoke";
    public static final String FEDERATED_SCOPES = "god.mobile.read god.mobile.clipboard.read god.mobile.travel.read god.mobile.travel.current.read "
            + "god.mobile.analytics.read god.mobile.sites.health.read god.mobile.domains.read god.mobile.okx.read god.mobile.wechat.read "
            + "god.mobile.prompts.read god.mobile.tokens.read";
    static boolean federated(JSONObject session) { return session != null && "federated".equals(session.optString("kind", null)); }
    private static final Object STATE_LOCK = new Object();
    private static final Object REFRESH_LOCK = new Object();
    private static long generation;
    interface Store {
        JSONObject read() throws Exception;
        void write(JSONObject value) throws Exception;
        void clear();
    }
    interface Transport { JSONObject request(URI endpoint, Map<String, String> form, boolean empty, boolean deviceErrors) throws Exception; }
    private final Store store;
    private final Transport transport;
    private volatile Discovery cachedDiscovery;

    public AuthSession(Context context) {
        EncryptedStore encrypted = new EncryptedStore(context.getApplicationContext());
        store = new Store() {
            public JSONObject read() throws Exception { return encrypted.read(); }
            public void write(JSONObject value) throws Exception { encrypted.write(value); }
            public void clear() { encrypted.clear(); }
        };
        transport = AuthSession::httpsRequest;
    }
    // Synthetic tests exercise routing and preservation without Android storage or live credentials.
    AuthSession(Store store, Transport transport) { this.store = store; this.transport = transport; }

    public String authorizationUrl() throws Exception {
        return authorizationUrl(beginAuthorization());
    }

    // Reserve synchronously before queueing network work, so logout also cancels
    // authorization tasks which have not started executing yet.
    long beginAuthorization() {
        synchronized (STATE_LOCK) { return ++generation; }
    }

    void cancelAuthorization() {
        synchronized (STATE_LOCK) {
            generation++;
            try {
                JSONObject saved = readPreserving();
                if (saved.has("pending")) { saved.remove("pending"); store.write(saved); }
            } catch (Exception ignored) { /* Corrupt storage is already invalidated; transient failures keep the session. */ }
        }
    }

    Runnable cancelDeviceAuthorization(DeviceGrant grant) {
        synchronized (STATE_LOCK) {
            // Cancellation can race between the token's durable commit and the
            // coordinator's success notification. Remove only this flow's session.
            if (grant != null && grant.committed && generation == grant.reservation + 1) return clearLocal();
            cancelAuthorization();
            return () -> { };
        }
    }

    DeviceGrant startDeviceAuthorization(long expected) throws Exception {
        try {
            synchronized (STATE_LOCK) {
                OAuthGuards.require(generation == expected);
                JSONObject saved = readOrReset();
                if (saved.has("pending")) { saved.remove("pending"); store.write(saved); }
            }
            Discovery discovery = discovery();
            OAuthGuards.require(discovery.deviceAuthorization != null);
            JSONObject response = request(discovery.deviceAuthorization, OAuthRequests.deviceAuthorization(), false);
            String code = string(response, "device_code"), user = string(response, "user_code");
            OAuthGuards.require(OAuthGuards.safeToken(code, 4096) && user.matches("[A-Za-z0-9][A-Za-z0-9-]{3,63}"));
            String verification = DevicePollPolicy.verificationUri(string(response, "verification_uri"), discovery.issuer);
            int seconds = DevicePollPolicy.lifetime(response.opt("expires_in"));
            int interval = DevicePollPolicy.interval(response.has("interval") ? response.get("interval") : null);
            synchronized (STATE_LOCK) { OAuthGuards.require(generation == expected); }
            DeviceAuthorization info = new DeviceAuthorization(verification, user, System.currentTimeMillis() + seconds * 1000L, interval);
            return new DeviceGrant(info, code, expected, discovery, new DevicePollPolicy(seconds, interval, monotonicNow()));
        } catch (Exception ignored) { throw failure("无法准备设备登录，请检查网络或稍后重试。"); }
    }

    boolean pollDeviceAuthorization(DeviceGrant grant) throws Exception {
        Token result = null;
        try {
            synchronized (STATE_LOCK) { OAuthGuards.require(generation == grant.reservation && grant.code != null); }
            OAuthGuards.require(grant.policy.delay(monotonicNow()) == 0);
            JSONObject response;
            try {
                response = request(grant.discovery.token, OAuthRequests.deviceToken(grant.code), false, true);
            } catch (DeviceOAuthFailure pending) {
                grant.policy.response(pending.code, monotonicNow());
                return false;
            } catch (java.io.IOException transientNetwork) {
                // Timeouts, DNS failures and dropped connections (e.g. Wi-Fi to cellular while the
                // owner approves on another device) back off per RFC 8628 §3.5 instead of
                // abandoning a code the owner may already be typing.
                grant.policy.timeout(monotonicNow());
                return false;
            }
            result = token(response, null, false, grant.discovery.issuer);
            grant.policy.delay(monotonicNow()); // Reject success arriving after the device-code deadline.
            synchronized (STATE_LOCK) {
                OAuthGuards.require(generation == grant.reservation && grant.code != null);
                store.write(new JSONObject().put("session", result.json));
                generation++;
                grant.committed = true;
            }
            result = null;
            return true;
        } finally {
            if (result != null) revoke(grant.discovery, result.refresh, result.access);
        }
    }

    static long monotonicNow() { return SystemClock.elapsedRealtime(); }

    static final class DeviceGrant {
        final DeviceAuthorization info;
        final long reservation;
        final Discovery discovery;
        final DevicePollPolicy policy;
        private final LongSupplier clock;
        private volatile String code;
        private boolean committed;
        DeviceGrant(DeviceAuthorization info, String code, long reservation, Discovery discovery, DevicePollPolicy policy) {
            this(info, code, reservation, discovery, policy, AuthSession::monotonicNow);
        }
        DeviceGrant(DeviceAuthorization info, String code, long reservation, Discovery discovery, DevicePollPolicy policy, LongSupplier clock) {
            this.info = info; this.code = code; this.reservation = reservation; this.discovery = discovery; this.policy = policy;
            this.clock = clock;
        }
        long delay() throws Exception { return policy.delay(clock.getAsLong()); }
        void clear() { code = null; }
        @Override public String toString() { return "DeviceGrant{redacted}"; }
    }

    String authorizationUrl(long expected) throws Exception {
        try {
            synchronized (STATE_LOCK) { OAuthGuards.require(expected == generation); }
            Discovery discovery = discovery();
            String verifier = OAuthGuards.randomSecret(), state = OAuthGuards.randomSecret();
            JSONObject pending = new JSONObject().put("verifier", verifier).put("state", state).put("issuer", discovery.issuer)
                    .put("created_at", System.currentTimeMillis());
            synchronized (STATE_LOCK) {
                OAuthGuards.require(expected == generation);
                JSONObject saved = readOrReset();
                saved.put("pending", pending);
                store.write(saved);
            }
            return discovery.authorization + "?" + form(OAuthRequests.authorization(verifier, state));
        } catch (Exception ignored) { throw failure("无法开始登录，请检查网络后重试。"); }
    }

    /** The start of a read-only sign-in with a bound {@code provider} account ("google" or "apple"). */
    String federatedUrl(long expected, String provider) throws Exception {
        try {
            OAuthGuards.require("google".equals(provider) || "apple".equals(provider));
            synchronized (STATE_LOCK) { OAuthGuards.require(expected == generation); }
            String verifier = OAuthGuards.randomSecret(), state = OAuthGuards.randomSecret();
            JSONObject pending = new JSONObject().put("verifier", verifier).put("state", state).put("kind", "federated")
                    .put("created_at", System.currentTimeMillis());
            synchronized (STATE_LOCK) {
                OAuthGuards.require(expected == generation);
                JSONObject saved = readOrReset();
                saved.put("pending", pending);
                store.write(saved);
            }
            return FEDERATED_START + "?" + form(parameters("provider", provider, "state", state, "code_challenge", OAuthGuards.challenge(verifier),
                    "code_challenge_method", "S256", "client_id", CLIENT_ID));
        } catch (Exception ignored) { throw failure("无法开始登录，请检查网络后重试。"); }
    }

    public void handleCallback(Uri uri) throws Exception {
        handleCallbackValue(uri == null ? null : uri.toString());
    }
    void handleCallbackValue(String callback) throws Exception {
        Token result = null;
        Discovery discovery = null;
        boolean federated = false;
        try {
            final long expected;
            final String code, verifier, expectedIssuer;
            synchronized (STATE_LOCK) {
                JSONObject saved = readOrReset(), pending = saved.optJSONObject("pending");
                OAuthGuards.require(pending != null);
                federated = federated(pending);
                expectedIssuer = federated ? FEDERATED_ISSUER : AuthIssuerPolicy.pendingIssuer(pending);
                code = OAuthGuards.callback(callback, REDIRECT_URI, expectedIssuer,
                        string(pending, "state"), pending.getLong("created_at"), System.currentTimeMillis());
                verifier = string(pending, "verifier");
                OAuthGuards.require(verifier.matches("[A-Za-z0-9_-]{43}"));
                // Durably consume before sending the code, including across process death.
                saved.remove("pending");
                store.write(saved);
                expected = ++generation;
            }
            if (federated) result = token(request(URI.create(FEDERATED_TOKEN), parameters("grant_type", "authorization_code", "code", code,
                    "code_verifier", verifier, "client_id", CLIENT_ID, "redirect_uri", REDIRECT_URI), false), null, true);
            else { discovery = discovery(expectedIssuer); result = token(request(discovery.token, OAuthRequests.code(code, verifier), false), null, false, expectedIssuer); }
            synchronized (STATE_LOCK) {
                OAuthGuards.require(generation == expected);
                store.write(new JSONObject().put("session", result.json));
                // A refresh of the previous account may already be in flight.
                // It must not replace the newly exchanged session.
                generation++;
            }
            result = null; // Persisted: ownership transfers to the session.
        } catch (Exception ignored) {
            throw failure("登录未完成或已过期，请重新登录。");
        } finally {
            if (result != null) { if (federated) revokeFederated(result.refresh); else revoke(discovery, result.refresh, result.access); }
        }
    }

    public String accessToken() throws Exception {
        return accessToken(false);
    }

    /** Internal native caller may explicitly test refresh without waiting for access-token expiry. */
    public String accessToken(boolean forceRefresh) throws Exception {
        // One refresh at a time, shared by all Activity/helper instances.
        synchronized (REFRESH_LOCK) {
            Token updated = null;
            Discovery discovery = null;
            long expected = -1;
            try {
                final JSONObject current;
                synchronized (STATE_LOCK) {
                    current = readPreserving().optJSONObject("session");
                    OAuthGuards.require(current != null);
                    validateStored(current);
                    if (!forceRefresh && current.getLong("expires_at") > System.currentTimeMillis() + 60_000L)
                        return string(current, "access_token");
                    expected = generation;
                }
                if (federated(current)) updated = token(request(URI.create(FEDERATED_TOKEN), parameters("grant_type", "refresh_token",
                        "refresh_token", string(current, "refresh_token"), "client_id", CLIENT_ID), false), current, true);
                else { discovery = discovery(AuthIssuerPolicy.sessionIssuer(current)); updated = token(request(discovery.token, OAuthRequests.refresh(string(current, "refresh_token")), false), current, false, discovery.issuer); }
                String access = updated.access;
                synchronized (STATE_LOCK) {
                    OAuthGuards.require(expected == generation);
                    JSONObject saved;
                    try { saved = readPreserving(); } catch (Exception unreadable) { saved = new JSONObject(); }
                    saved.put("session", updated.json);
                    store.write(saved);
                }
                updated = null;
                return access;
            } catch (HttpFailure failure) {
                if (failure.invalidSession) {
                    synchronized (STATE_LOCK) {
                        if (generation == expected) { generation++; store.clear(); }
                    }
                    throw failure("登录已失效，请重新登录。");
                }
                throw failure("暂时无法刷新登录，会话已保留，请稍后重试。");
            } catch (Exception error) {
                // Only fixed categories; never log exception messages, URLs or credentials.
                String kind = error instanceof java.net.SocketTimeoutException ? "timeout"
                    : error instanceof java.net.UnknownHostException ? "dns"
                    : error instanceof javax.net.ssl.SSLException ? "tls"
                    : error instanceof android.os.NetworkOnMainThreadException ? "main_thread"
                    : error instanceof java.io.IOException ? "io" : "validation_or_storage";
                Log.w("GodAuth", "refresh_failure=" + kind);
                throw failure("无法读取有效登录，请重新登录或稍后重试。");
            } finally {
                if (updated != null) { if (discovery == null) revokeFederated(updated.refresh); else revoke(discovery, updated.refresh, updated.access); }
            }
        }
    }

    /** Whether the stored session was granted {@code scope}; false when there is none. */
    public boolean hasScope(String scope) {
        synchronized (STATE_LOCK) {
            try {
                JSONObject session = readPreserving().optJSONObject("session");
                if (session == null) return false; validateStored(session);
                return java.util.Arrays.asList(string(session, "scope").split(" ")).contains(scope);
            } catch (Exception ignored) { return false; }
        }
    }

    /** Signed in read-only with a bound Google or Apple account. */
    public boolean isFederated() {
        synchronized (STATE_LOCK) {
            try { return federated(readPreserving().optJSONObject("session")); } catch (Exception ignored) { return false; }
        }
    }

    /** In-memory fence for responses that must not cross a sign-in or sign-out. */
    public long sessionGeneration() { synchronized (STATE_LOCK) { return generation; } }

    /** Locally stored session presence only; does not claim server validity. */
    public boolean hasSession() {
        synchronized (STATE_LOCK) {
            try {
                JSONObject session = readPreserving().optJSONObject("session");
                if (session == null) return false;
                validateStored(session);
                return true;
            } catch (Exception ignored) { return false; }
        }
    }

    /** Clears local state immediately; server revocation is best effort on the calling worker. */
    public void logout() {
        clearLocal().run();
    }

    /** Synchronous local invalidation; returned job only performs best-effort remote revocation. */
    Runnable clearLocal() {
        String refresh = null, access = null, issuer = null; boolean federated = false;
        synchronized (STATE_LOCK) {
            generation++;
            try {
                JSONObject session = store.read().optJSONObject("session");
                if (session != null) {
                    federated = federated(session);
                    if (!federated) validateStored(session);
                    issuer = federated ? null : AuthIssuerPolicy.sessionIssuer(session);
                    refresh = string(session, "refresh_token"); access = string(session, "access_token");
                }
            } catch (Exception ignored) { /* Removal still proceeds if keystore is unavailable. */ }
            store.clear();
        }
        final String refreshToRevoke = refresh, accessToRevoke = access, issuerToRevoke = issuer;
        if (federated) return () -> revokeFederated(refreshToRevoke);
        return () -> {
            if (refreshToRevoke != null || accessToRevoke != null) {
                try { revoke(discovery(issuerToRevoke), refreshToRevoke, accessToRevoke); } catch (Exception ignored) { }
            }
        };
    }

    /** Starting a new login may discard whatever is stored, readable or not. */
    private JSONObject readOrReset() throws Exception {
        try { return store.read(); }
        catch (Exception ignored) { store.clear(); throw failure("本机登录存储不可用，请重新登录。"); }
    }
    /**
     * Session reads only discard storage that is provably corrupt (bad tag, format or JSON). A transient
     * Keystore/IO failure (seen right after boot or an OTA on some devices) used to erase a valid
     * session on a mere hasSession() check, forcing a full Passkey/device re-authorization.
     */
    private JSONObject readPreserving() throws Exception {
        try { return store.read(); }
        catch (EncryptedStore.Corrupt corrupt) { store.clear(); throw failure("本机登录存储不可用，请重新登录。"); }
        catch (Exception transientFailure) { throw failure("暂时无法读取本机登录，请稍后重试。"); }
    }
    private static void validateStored(JSONObject token) throws Exception {
        OAuthGuards.require(OAuthGuards.safeToken(string(token, "access_token"), 32768)
                && OAuthGuards.safeToken(string(token, "refresh_token"), 32768)
                && (federated(token) ? FEDERATED_SCOPES.equals(string(token, "scope")) : acceptedScope(string(token, "scope"))) && token.getLong("expires_at") > 0);
        if (!federated(token)) validateTokenClaims(string(token, "access_token"), AuthIssuerPolicy.sessionIssuer(token));
    }
    private static Token token(JSONObject body, JSONObject previous, boolean federated) throws Exception {
        return token(body, previous, federated, federated ? FEDERATED_ISSUER : previous == null ? ISSUER : AuthIssuerPolicy.sessionIssuer(previous));
    }
    private static Token token(JSONObject body, JSONObject previous, boolean federated, String expectedIssuer) throws Exception {
        try {
            if (!federated) AuthIssuerPolicy.issuer(expectedIssuer);
            String access = TokenResponsePolicy.field(body.has("access_token"), body.opt("access_token"), null, "access_token");
            TokenResponsePolicy.require(OAuthGuards.safeToken(access, 32768), "access_token");
            String refresh = TokenResponsePolicy.field(body.has("refresh_token"), body.opt("refresh_token"),
                    previous == null ? null : string(previous, "refresh_token"), "refresh_token");
            TokenResponsePolicy.require(OAuthGuards.safeToken(refresh, 32768), "refresh_token");
            TokenResponsePolicy.require(body.opt("token_type") instanceof String && "Bearer".equalsIgnoreCase((String) body.opt("token_type")), "token_type");
            String scope = TokenResponsePolicy.field(body.has("scope"), body.opt("scope"),
                    previous == null ? null : string(previous, "scope"), "scope");
            // A new sign-in must hold the full current set; a refresh must keep exactly what the session already had.
            String expected = federated ? FEDERATED_SCOPES : previous == null ? SCOPES : string(previous, "scope");
            TokenResponsePolicy.require((federated || acceptedScope(expected)) && OAuthGuards.exactScopes(scope, expected), "scope");
            Object expiry = body.opt("expires_in");
            TokenResponsePolicy.require(expiry instanceof Integer || expiry instanceof Long, "expires_in");
            long seconds = ((Number) expiry).longValue();
            TokenResponsePolicy.require(seconds >= 60 && seconds <= 86400, "expires_in");
            validateTokenClaims(access, expectedIssuer);
            JSONObject saved = new JSONObject().put("access_token", access).put("refresh_token", refresh)
                    .put("scope", expected).put("expires_at", System.currentTimeMillis() + seconds * 1000L);
            if (federated) saved.put("kind", "federated");
            else saved.put("issuer", expectedIssuer);
            return new Token(saved, access, refresh);
        } catch (TokenResponsePolicy.Invalid failure) {
            Log.w("GodAuth", TokenResponsePolicy.diagnostic(failure.reason));
            throw failure("登录响应校验失败，请重新登录或稍后重试。");
        } catch (Exception ignored) {
            Log.w("GodAuth", TokenResponsePolicy.diagnostic(null));
            throw failure("登录响应校验失败，请重新登录或稍后重试。");
        }
    }
    private static void validateTokenClaims(String access, String issuer) throws TokenResponsePolicy.Invalid {
        final JSONObject claims = AuthIssuerPolicy.claims(access);
        Object audience = claims.opt("aud");
        if (audience instanceof JSONArray) {
            JSONArray array = (JSONArray) audience;
            ArrayList<Object> values = new ArrayList<>();
            for (int i = 0; i < array.length(); i++) values.add(array.opt(i));
            audience = values;
        }
        TokenResponsePolicy.claims(issuer, claims.opt("iss"), claims.opt("client_id"), audience);
    }
    private Discovery discovery() throws Exception { return discovery(ISSUER); }
    private Discovery discovery(String issuer) throws Exception {
        AuthIssuerPolicy.issuer(issuer);
        Discovery cached = cachedDiscovery;
        if (cached != null && issuer.equals(cached.issuer) && System.currentTimeMillis() >= cached.created
                && System.currentTimeMillis() - cached.created < 600_000L) return cached;
        JSONObject body = request(URI.create(issuer + "/.well-known/openid-configuration"), null, false);
        OAuthGuards.require(issuer.equals(string(body, "issuer"))
                && Boolean.TRUE.equals(body.opt("authorization_response_iss_parameter_supported"))
                && contains(body, "code_challenge_methods_supported", "S256")
                && contains(body, "response_types_supported", "code")
                && contains(body, "grant_types_supported", "authorization_code")
                && contains(body, "grant_types_supported", "refresh_token")
                && contains(body, "token_endpoint_auth_methods_supported", "none"));
        URI authorization = OAuthGuards.endpoint(string(body, "authorization_endpoint"), issuer);
        URI token = OAuthGuards.endpoint(string(body, "token_endpoint"), issuer);
        URI revocation = body.has("revocation_endpoint")
                ? OAuthGuards.endpoint(string(body, "revocation_endpoint"), issuer) : null;
        URI device = null;
        if (body.has("device_authorization_endpoint") && contains(body, "grant_types_supported", DevicePollPolicy.GRANT)) {
            device = OAuthGuards.endpoint(string(body, "device_authorization_endpoint"), issuer);
            OAuthGuards.require(device.toString().equals(issuer + "/api/oidc/device-authorization"));
        }
        cachedDiscovery = new Discovery(issuer, authorization, token, revocation, device);
        return cachedDiscovery;
    }
    private static boolean contains(JSONObject body, String key, String value) throws Exception {
        JSONArray array = body.getJSONArray(key);
        for (int i = 0; i < array.length(); i++) if (value.equals(array.opt(i))) return true;
        return false;
    }
    private static String string(JSONObject body, String key) throws Exception {
        Object value = body.opt(key);
        OAuthGuards.require(value instanceof String);
        return (String) value;
    }
    private void revoke(Discovery discovery, String refresh, String access) {
        if (discovery == null || discovery.revocation == null) return;
        for (String hint : new String[] {"refresh_token", "access_token"}) {
            String token = "refresh_token".equals(hint) ? refresh : access;
            if (token == null) continue;
            try { request(discovery.revocation, parameters("client_id", CLIENT_ID, "token", token,
                    "token_type_hint", hint), true); } catch (Exception ignored) { }
        }
    }
    private JSONObject request(URI endpoint, Map<String, String> form, boolean emptyResponse) throws Exception {
        return request(endpoint, form, emptyResponse, false);
    }
    /** Best effort, like Authelia's revocation: the login service drops the refresh token's row. */
    private void revokeFederated(String refresh) {
        if (refresh == null) return;
        try { request(URI.create(FEDERATED_REVOKE), parameters("token", refresh, "client_id", CLIENT_ID), true); } catch (Exception ignored) { }
    }
    private JSONObject request(URI endpoint, Map<String, String> form, boolean emptyResponse, boolean deviceErrors) throws Exception {
        String target = endpoint.toString();
        // Authelia's endpoints, or exactly the login service's token and revocation endpoints.
        if (target.equals(FEDERATED_TOKEN) || target.equals(FEDERATED_REVOKE)) OAuthGuards.endpoint(target, "https://god.robby.wang");
        else OAuthGuards.endpoint(target, AuthIssuerPolicy.origin(endpoint));
        return transport.request(endpoint, form, emptyResponse, deviceErrors);
    }
    private static JSONObject httpsRequest(URI endpoint, Map<String, String> form, boolean emptyResponse, boolean deviceErrors) throws Exception {
        HttpsURLConnection connection = (HttpsURLConnection) endpoint.toURL().openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(15000); connection.setReadTimeout(20000);
        connection.setUseCaches(false);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("Cache-Control", "no-store");
        // A fully read reply leaves the connection pooled, so discovery and the token request share one TLS handshake.
        boolean reusable = false;
        try {
            if (form != null) {
                byte[] bytes = form(form).getBytes(StandardCharsets.UTF_8);
                connection.setRequestMethod("POST"); connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
                connection.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream output = connection.getOutputStream()) { output.write(bytes); }
            }
            int status = connection.getResponseCode();
            boolean deviceError = deviceErrors && status == 400;
            if ((status < 200 || status >= 300) && !deviceError) {
                String phase = RefreshFailurePolicy.phase(endpoint.toString());
                String protocolError = protocolError(connection);
                // Fixed phase enum, numeric status and allowlisted code only.
                // Never pass an exception, URL, body, token or user identifier.
                Log.w("GodAuth", RefreshFailurePolicy.diagnostic(phase, status, protocolError));
                boolean refresh = form != null && "refresh_token".equals(form.get("grant_type"));
                // Discovery and every non-refresh request can never erase a session.
                throw new HttpFailure(refresh && RefreshFailurePolicy.invalidatesSession(phase, status, protocolError));
            }
            if (emptyResponse) return new JSONObject();
            String contentType = connection.getContentType();
            OAuthGuards.require(contentType != null && contentType.split(";", 2)[0].trim().equalsIgnoreCase("application/json"));
            OAuthGuards.require(connection.getContentLengthLong() <= 131072L);
            try (InputStream stream = deviceError ? connection.getErrorStream() : connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                OAuthGuards.require(stream != null);
                byte[] buffer = new byte[4096]; int count;
                while ((count = stream.read(buffer)) != -1) {
                    OAuthGuards.require(output.size() + count <= 131072);
                    output.write(buffer, 0, count);
                }
                JSONObject body = new JSONObject(output.toString("UTF-8"));
                if (deviceError) {
                    OAuthGuards.require(!body.has("access_token") && !body.has("refresh_token"));
                    String code = string(body, "error");
                    if (!"authorization_pending".equals(code) && !"slow_down".equals(code))
                        Log.w("GodAuth", RefreshFailurePolicy.diagnostic(RefreshFailurePolicy.phase(endpoint.toString()), status, code));
                    throw new DeviceOAuthFailure(code);
                }
                if (deviceErrors) OAuthGuards.require(status == 200 && !body.has("error"));
                reusable = true; return body;
            }
        } finally { if (!reusable) connection.disconnect(); }
    }
    private static String protocolError(HttpsURLConnection connection) {
        try {
            String type = connection.getContentType();
            if (type == null || !"application/json".equalsIgnoreCase(type.split(";", 2)[0].trim())
                    || connection.getContentLengthLong() > 16384) return "unrecognized_error";
            try (InputStream stream = connection.getErrorStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                if (stream == null) return "unrecognized_error";
                byte[] buffer = new byte[2048]; int count;
                while ((count = stream.read(buffer)) != -1) {
                    if (output.size() + count > 16384) return "unrecognized_error";
                    output.write(buffer, 0, count);
                }
                org.json.JSONTokener parser = new org.json.JSONTokener(output.toString("UTF-8"));
                Object value = parser.nextValue();
                if (!(value instanceof JSONObject) || parser.nextClean() != 0) return "unrecognized_error";
                JSONObject body = (JSONObject) value;
                if (body.has("access_token") || body.has("refresh_token")) return "unrecognized_error";
                return RefreshFailurePolicy.safeCode(body.opt("error"));
            }
        } catch (Exception ignored) { return "unrecognized_error"; }
    }
    private static Map<String, String> parameters(String... pairs) {
        Map<String, String> result = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) result.put(pairs[i], pairs[i + 1]);
        return result;
    }
    private static String form(Map<String, String> parameters) throws Exception {
        StringBuilder result = new StringBuilder();
        for (Map.Entry<String, String> entry : parameters.entrySet()) {
            if (result.length() > 0) result.append('&');
            result.append(URLEncoder.encode(entry.getKey(), "UTF-8")).append('=')
                    .append(URLEncoder.encode(entry.getValue(), "UTF-8"));
        }
        return result.toString();
    }
    private static Exception failure(String message) { return new Exception(message); }
    private static final class HttpFailure extends Exception {
        final boolean invalidSession;
        HttpFailure(boolean invalidSession) { super("身份服务请求失败。"); this.invalidSession = invalidSession; }
    }
    private static final class DeviceOAuthFailure extends Exception {
        final String code;
        DeviceOAuthFailure(String code) {
            super("设备授权尚未完成。");
            this.code = ("authorization_pending".equals(code) || "slow_down".equals(code)
                    || "access_denied".equals(code) || "expired_token".equals(code)) ? code : "unsupported_error";
        }
    }
    private static final class Discovery {
        final String issuer;
        final URI authorization, token, revocation, deviceAuthorization;
        final long created = System.currentTimeMillis();
        Discovery(String issuer, URI authorization, URI token, URI revocation, URI deviceAuthorization) {
            this.issuer = issuer; this.authorization = authorization; this.token = token; this.revocation = revocation; this.deviceAuthorization = deviceAuthorization;
        }
    }
    private static final class Token {
        final JSONObject json;
        final String access, refresh;
        Token(JSONObject json, String access, String refresh) { this.json = json; this.access = access; this.refresh = refresh; }
    }
}

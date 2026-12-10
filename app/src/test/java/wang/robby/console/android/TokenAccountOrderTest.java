package wang.robby.console.android;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public final class TokenAccountOrderTest {
    private static JSONObject account(String id, String product) throws Exception {
        return new JSONObject().put("id", id).put("product", product).put("status", "connected");
    }
    private static JSONObject order(String provider, Object providerWeight, Object accountWeight) throws Exception {
        return new JSONObject().put("version", 1).put("providerKey", provider).put("providerWeight", providerWeight).put("accountWeight", accountWeight);
    }
    private static List<String> ids(List<JSONObject> values) {
        List<String> ids = new ArrayList<>(); for (JSONObject value : values) ids.add(value.optString("id")); return ids;
    }
    private static List<JSONObject> sample() throws Exception {
        return new ArrayList<>(List.of(account("gemini-web-2", "gemini-web"), account("today-global", "today-global"),
            account("codex-2", "codex"), account("grok-bot", "grok-bot"), account("claude-2", "claude"), account("cursor", "cursor"),
            account("gemini-web", "gemini-web"), account("claude-1", "claude"), account("grok", "grok"), account("today-cn", "today-cn"), account("codex-1", "codex")));
    }
    @Test public void sharedDefaultsGroupAllSuppliersRegardlessOfWireOrder() throws Exception {
        List<JSONObject> values = sample(); List<String> before = ids(values);
        List<String> expected = List.of("codex-1", "codex-2", "claude-1", "claude-2", "grok", "grok-bot", "cursor", "today-cn", "today-global", "gemini-web", "gemini-web-2");
        for (int i = 0; i < values.size(); i++) { Collections.rotate(values, 1); assertEquals(expected, ids(TokenAccountOrder.ordered(values))); }
        assertEquals(before, ids(values)); assertEquals(expected, ids(Dashboard.tokenBoardAccounts(values, Set.of())));
        assertEquals("Gemini", TokensModel.section(values.get(0)));
    }
    @Test public void remoteWeightsMoveWholeGroupsAndAccountsWithoutTouchingData() throws Exception {
        JSONObject one = account("gemini-web", "gemini-web").put("displayOrder", order("google", 50, 20));
        JSONObject two = account("gemini-web-2", "gemini-web").put("displayOrder", order("google", 50, 10));
        JSONObject codex = account("codex-1", "codex"); String before = one.toString();
        assertEquals(List.of("gemini-web-2", "gemini-web", "codex-1"), ids(TokenAccountOrder.ordered(List.of(codex, one, two))));
        assertEquals(before, one.toString());
        two.getJSONObject("displayOrder").put("providerWeight", 999);
        assertEquals(List.of("codex-1", "gemini-web-2", "gemini-web"), ids(TokenAccountOrder.ordered(List.of(one, codex, two))));
    }
    @Test public void invalidOrUnknownContractUsesOneSharedFallback() throws Exception {
        JSONObject value = account("gemini-web-2", "gemini-web");
        for (Object invalid : new Object[]{-1, 1.5, 1_000_001, "10", true, JSONObject.NULL}) {
            value.put("displayOrder", order("google", invalid, 0)); assertEquals(200, TokenAccountOrder.accountWeight(value));
        }
        value.put("displayOrder", order("openai", 1, 0)); assertEquals(200, TokenAccountOrder.accountWeight(value));
        value.put("displayOrder", order("google", 1, 0).put("version", 2)); assertEquals(200, TokenAccountOrder.accountWeight(value));
        value.put("displayOrder", order("google", 0, 0)); assertEquals(0, TokenAccountOrder.accountWeight(value));
    }
    @Test public void extensionListIsOptionalAndCannotOverrideAnExistingSourceID() throws Exception {
        JSONObject codex = account("codex-1", "codex"), google = account("gemini-web", "gemini-web");
        JSONObject payload = new JSONObject().put("accounts", new JSONArray().put(codex))
            .put("additionalAccounts", new JSONArray().put(account("today-cn", "today-cn")))
            .put("extendedAccounts", new JSONArray().put(google).put(account("codex-1", "claude")).put(JSONObject.NULL));
        List<JSONObject> values = TokenAccountOrder.accounts(payload);
        assertEquals(List.of("codex-1", "today-cn", "gemini-web"), ids(values)); assertSame(codex, values.get(0));
        payload.remove("extendedAccounts"); assertEquals(List.of("codex-1", "today-cn"), ids(TokenAccountOrder.accounts(payload)));
    }
    @Test public void unknownAccountTiesUseOrdinalSourceIDsAcrossLocales() throws Exception {
        List<JSONObject> values = List.of(account("future-b", "future"), account("future-A", "future"), account("future-a", "future"));
        assertEquals(List.of("future-A", "future-a", "future-b"), ids(TokenAccountOrder.ordered(values)));
    }
    @Test public void sortingReadsEachAccountsKeysOnce() throws Exception {
        List<JSONObject> values = new ArrayList<>();
        for (int i = 0; i < 1000; i++) {
            CountingAccount value = new CountingAccount();
            value.put("id", "future-" + i).put("product", "gemini-web")
                .put("displayOrder", order("google", 50, i % 17));
            values.add(value);
        }
        Collections.shuffle(values, new Random(38));
        List<JSONObject> result = TokenAccountOrder.ordered(values);
        assertEquals(1000, result.size());
        for (JSONObject account : values) {
            CountingAccount value = (CountingAccount) account;
            assertEquals("read displayOrder once per account", 1, value.orderReads);
            assertEquals("compute the provider once per account", 1, value.productReads);
            assertEquals("compute the provider once per account", 1, value.providerReads);
            assertEquals("capture the original ID once per account", 1, value.idReads);
        }
    }
    private static final class CountingAccount extends JSONObject {
        int orderReads, productReads, providerReads, idReads;
        @Override public JSONObject optJSONObject(String key) {
            if (key.equals("displayOrder")) orderReads++;
            return super.optJSONObject(key);
        }
        @Override public String optString(String key) {
            if (key.equals("product")) productReads++;
            if (key.equals("provider")) providerReads++;
            if (key.equals("id")) idReads++;
            return super.optString(key);
        }
    }
    @Test public void thousandAccountsKeepLegacyOrderAndOriginalObjects() throws Exception {
        String[] products = {"codex", "claude", "grok", "cursor", "today-cn", "gemini-web", "antigravity", "future"};
        List<JSONObject> values = sample();
        for (int i = values.size(); i < 1000; i++) {
            JSONObject value = account((i % 2 == 0 ? "Future-" : "future-") + i, products[i % products.length]);
            String provider = TokenAccountOrder.providerKey(value);
            if (i % 5 == 0) value.put("displayOrder", order(provider, 50, i % 7));
            else if (i % 5 == 1) value.put("displayOrder", order(provider, 50, "10"));
            else if (i % 5 == 2) value.put("displayOrder", order("mismatched-provider", 0, 0));
            values.add(value);
        }
        Collections.shuffle(values, new Random(38));
        List<JSONObject> original = new ArrayList<>(values);
        List<String> snapshots = new ArrayList<>();
        for (JSONObject value : values) snapshots.add(value.toString());
        List<JSONObject> expected = legacyOrdered(values);
        List<JSONObject> actual = TokenAccountOrder.ordered(values);
        assertEquals(ids(expected), ids(actual));
        for (int i = 0; i < values.size(); i++) {
            assertSame("return the original account objects", expected.get(i), actual.get(i));
            assertSame("preserve input list order", original.get(i), values.get(i));
            assertEquals("preserve JSON fields", snapshots.get(i), values.get(i).toString());
        }
    }
    /** The original group/conflict/comparator rules, retained as a compatibility oracle. */
    private static List<JSONObject> legacyOrdered(List<JSONObject> values) {
        Map<String, Integer> defaults = Map.of("openai", 100, "anthropic", 200, "xai", 300, "cursor", 400,
            "today", 500, "google", 600, "antigravity", 650, "other", 900);
        Map<String, List<JSONObject>> groups = new LinkedHashMap<>();
        for (JSONObject value : values) groups.computeIfAbsent(TokenAccountOrder.providerKey(value), key -> new ArrayList<>()).add(value);
        Map<String, Integer> weights = new LinkedHashMap<>();
        for (Map.Entry<String, List<JSONObject>> group : groups.entrySet()) {
            int fallback = defaults.get(group.getKey()); Integer chosen = null; boolean conflict = false;
            for (JSONObject value : group.getValue()) {
                JSONObject supplied = value.optJSONObject("displayOrder");
                boolean valid = supplied != null && legacyWeight(supplied.opt("version"))
                    && ((Number) supplied.opt("version")).intValue() == 1
                    && group.getKey().equals(supplied.opt("providerKey"))
                    && legacyWeight(supplied.opt("providerWeight")) && legacyWeight(supplied.opt("accountWeight"));
                int current = valid ? ((Number) supplied.opt("providerWeight")).intValue() : fallback;
                if (chosen == null) chosen = current; else if (chosen != current) conflict = true;
            }
            weights.put(group.getKey(), conflict || chosen == null ? fallback : chosen);
            group.getValue().sort(TokenAccountOrder.ACCOUNT_ORDER);
        }
        List<String> providers = new ArrayList<>(groups.keySet());
        providers.sort(Comparator.comparingInt((String key) -> weights.get(key)).thenComparing(key -> key));
        List<JSONObject> result = new ArrayList<>();
        for (String provider : providers) result.addAll(groups.get(provider));
        return result;
    }
    private static boolean legacyWeight(Object value) {
        if (!(value instanceof Number)) return false;
        double n = ((Number) value).doubleValue();
        return Double.isFinite(n) && n >= 0 && n <= 1_000_000 && n == Math.rint(n);
    }
    @Test public void widgetUsesTheSameExtensionAndSharedWeightsAsThePage() throws Exception {
        JSONObject one = account("gemini-web", "gemini-web").put("displayOrder", order("google", 50, 20));
        JSONObject two = account("gemini-web-2", "gemini-web").put("displayOrder", order("google", 50, 10));
        JSONObject payload = new JSONObject().put("accounts", new JSONArray().put(account("codex-1", "codex")))
            .put("extendedAccounts", new JSONArray().put(one).put(two));
        JSONArray rows = WidgetSnapshot.tokens(payload, Set.of()).getJSONArray("rows");
        assertEquals("Gemini", rows.getJSONObject(0).getString("kind"));
        assertEquals("Gemini", rows.getJSONObject(1).getString("kind"));
        assertEquals("OpenAI", rows.getJSONObject(2).getString("kind"));
    }
}

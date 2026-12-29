package wang.robby.console.android;

import static org.junit.Assert.*;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/** The home screen widgets get figures and email prefixes only: no whole email, account id, site or conversation name, and stale readings say so. */
public final class WidgetSnapshotTest {
    private static final long NOW = Instant.parse("2026-10-22T04:00:00Z").toEpochMilli(), H = 3600_000L;
    private static final ZoneId BEIJING = ZoneId.of("Asia/Shanghai");

    private static JSONObject account(String id, String product, double left, long resetAt) throws Exception {
        JSONObject w = new JSONObject().put("id", "w-" + id).put("label", "每周").put("remainingPercent", left).put("resetsAt", Instant.ofEpochMilli(resetAt).toString());
        return new JSONObject().put("id", id).put("product", product).put("status", "connected").put("lastSuccessAt", Instant.ofEpochMilli(NOW - 60_000L).toString())
            .put("sourceCollectedAt", Instant.ofEpochMilli(NOW - 60_000L).toString())
            .put("profile", new JSONObject().put("email", id + "@example.com")).put("windows", new JSONArray().put(w));
    }
    private static JSONObject quotas() throws Exception {
        JSONArray accounts = new JSONArray();
        double[] left = {90, 15, 60, 40, 75, 5, 50};
        for (int i = 0; i < left.length; i++) accounts.put(account("codex-" + i, "codex", left[i], NOW + (i + 1) * H));
        accounts.put(account("chatgpt-chat", "chatgpt-chat", 1, NOW + H));
        return new JSONObject().put("accounts", accounts).put("additionalAccounts", new JSONArray().put(account("today-global", "today-global", 30, NOW + 30 * H)));
    }

    @Test public void tokensListEveryBoardAccountKindByKindWithEmailPrefixesButNoHiddenCards() throws Exception {
        JSONObject snap = WidgetSnapshot.tokens(quotas(), Set.of("codex-5"));
        JSONArray rows = snap.getJSONArray("rows");
        assertEquals("six Codex (one hidden, ChatGPT 聊天 never shown) and TodayAI", 7, rows.length()); assertEquals(7, snap.getInt("total"));
        assertEquals("shared account weights, not least left first", "Codex · codex-1", WidgetSnapshot.label(rows.getJSONObject(0), false)); assertEquals(15, rows.getJSONObject(0).getLong("percent"));
        assertEquals("named by email prefix, so not numbered", "Codex", rows.getJSONObject(5).getString("name")); assertEquals("codex-6", rows.getJSONObject(5).getString("account"));
        assertEquals("TodayAI 全球 · today-global", WidgetSnapshot.label(rows.getJSONObject(6), true));
        assertEquals("OpenAI", rows.getJSONObject(0).getString("kind")); assertEquals("TodayAI", rows.getJSONObject(6).getString("kind"));
        assertFalse("no whole email or domain", snap.toString().contains("@") || snap.toString().contains("example"));
        assertTrue(WidgetSnapshot.low(rows.getJSONObject(0))); assertFalse(WidgetSnapshot.low(rows.getJSONObject(1)));
        String line = WidgetSnapshot.tokenLine(rows.getJSONObject(0), BEIJING, NOW);
        assertTrue(line, line.startsWith("Codex · codex-1  15%") && line.endsWith(" 重置"));
    }
    @Test public void pausedTokensKeepHistoricalPercentWithoutCurrentColorOrReset() throws Exception {
        JSONObject a = account("paused", "codex", 10, NOW + H)
            .put("collection", new JSONObject().put("enabled", false));
        JSONObject row = WidgetSnapshot.tokens(new JSONObject().put("accounts", new JSONArray().put(a)), Set.of())
            .getJSONArray("rows").getJSONObject(0);
        assertEquals("10%", WidgetSnapshot.value(row));
        assertFalse("GodWidgets uses fresh to mute both percentage and progress bar", WidgetSnapshot.fresh(row));
        assertEquals("已关闭采集", row.getString("state"));
        assertEquals(0, row.getLong("resetAt"));
        assertEquals("", WidgetSnapshot.resetNote(row, BEIJING, NOW));
        assertEquals("Codex · paused  上次 10%", WidgetSnapshot.tokenLine(row, BEIJING, NOW));
    }
    @Test public void pausedTokensWithoutWindowsShowPausedRegardlessOfOriginalStatus() throws Exception {
        for (String status : List.of("connected", "stale", "needs_auth")) {
            JSONObject a = account("paused", "codex", 10, NOW + H).put("status", status)
                .put("collection", new JSONObject().put("enabled", false)).put("windows", new JSONArray());
            JSONObject row = WidgetSnapshot.tokens(new JSONObject().put("accounts", new JSONArray().put(a)), Set.of())
                .getJSONArray("rows").getJSONObject(0);
            assertEquals(status, "已关闭采集", WidgetSnapshot.value(row));
            assertFalse(status, WidgetSnapshot.fresh(row));
            assertEquals("Codex · paused  已关闭采集", WidgetSnapshot.tokenLine(row, BEIJING, NOW));
        }
    }
    @Test public void onlyLiteralFalsePausesWidgetCollection() throws Exception {
        for (Object enabled : new Object[]{true, "false", 0, JSONObject.NULL}) {
            JSONObject a = account("active", "codex", 10, NOW + H)
                .put("collection", new JSONObject().put("enabled", enabled));
            JSONObject row = WidgetSnapshot.tokens(new JSONObject().put("accounts", new JSONArray().put(a)), Set.of())
                .getJSONArray("rows").getJSONObject(0);
            assertTrue(WidgetSnapshot.fresh(row));
            assertEquals("13:00 重置", WidgetSnapshot.resetNote(row, BEIJING, NOW));
        }
    }
    @Test public void twoColumnWidgetKeepsSupplierPairsAdjacentAfterASingleAccount() throws Exception {
        JSONArray rows = new JSONArray();
        for (String kind : List.of("OpenAI", "OpenAI", "Claude", "Claude", "Grok", "Grok", "Cursor", "TodayAI", "TodayAI", "Gemini", "Gemini"))
            rows.put(new JSONObject().put("kind", kind));
        WidgetSnapshot.TokenSlots layout = WidgetSnapshot.tokenSlots(rows, 12, true);
        assertArrayEquals(new int[]{0, 1, 2, 3, 4, 5, 6, -1, 7, 8, 9, 10}, layout.rowAt);
        assertEquals(11, layout.shown); assertEquals(12, layout.used);
        WidgetSnapshot.TokenSlots compact = WidgetSnapshot.tokenSlots(rows, 10, true);
        assertEquals(9, compact.shown); assertEquals(10, compact.used);
    }
    @Test public void supplierLayoutCountsVisibleAccountsRatherThanReservedCells() throws Exception {
        JSONArray rows = new JSONArray().put(new JSONObject().put("kind", "Cursor"))
            .put(new JSONObject().put("kind", "Gemini")).put(new JSONObject().put("kind", "Gemini"));
        WidgetSnapshot.TokenSlots grid = WidgetSnapshot.tokenSlots(rows, 2, true);
        assertArrayEquals(new int[]{0, -1}, grid.rowAt); assertEquals(1, grid.shown); assertEquals(1, grid.used);
        WidgetSnapshot.TokenSlots list = WidgetSnapshot.tokenSlots(rows, 2, false);
        assertArrayEquals(new int[]{0, 1}, list.rowAt); assertEquals(2, list.shown); assertEquals(2, list.used);
        assertEquals(0, WidgetSnapshot.tokenSlots(null, 12, true).shown);
    }
    @Test public void tokensKeepOneKindTogetherWhateverTheServerOrder() throws Exception {
        JSONArray accounts = new JSONArray().put(account("codex-1", "codex", 40, NOW + H)).put(account("claude-1", "claude", 70, NOW + H)).put(account("codex-2", "codex", 10, NOW + H))
            .put(account("grok", "grok", 55, NOW + H).put("status", "needs_auth").put("windows", new JSONArray()));
        for (int i : new int[]{0, 2}) accounts.getJSONObject(i).remove("profile");
        JSONArray rows = WidgetSnapshot.tokens(new JSONObject().put("accounts", accounts), Set.of()).getJSONArray("rows");
        String[] names = new String[rows.length()]; for (int i = 0; i < names.length; i++) names[i] = rows.getJSONObject(i).getString("name");
        assertArrayEquals("accounts without an email are numbered", new String[]{"Codex 1", "Codex 2", "Claude", "Grok Build"}, names);
        assertFalse(rows.getJSONObject(0).has("account")); assertEquals("Claude · claude-1", WidgetSnapshot.label(rows.getJSONObject(2), false));
        JSONObject grok = rows.getJSONObject(3);
        assertFalse(WidgetSnapshot.fresh(grok)); assertEquals("待授权", WidgetSnapshot.value(grok)); assertEquals("待授权", grok.getString("state"));
        assertEquals("openai", WidgetSnapshot.family("OpenAI")); assertEquals("claude", WidgetSnapshot.family("claude")); assertEquals("green", WidgetSnapshot.family("today-cn"));
        assertTrue("0.35 snapshots have no flag and count as current", WidgetSnapshot.fresh(new JSONObject().put("percent", 5)));
    }
    @Test public void accountsSharingProductAndPrefixAreNumberedWithoutTheirDomains() throws Exception {
        JSONArray accounts = new JSONArray().put(account("a", "codex", 40, NOW + H)).put(account("b", "codex", 10, NOW + H)).put(account("c", "claude", 70, NOW + H));
        accounts.getJSONObject(0).put("profile", new JSONObject().put("email", "robby@gmail.com")); accounts.getJSONObject(1).put("profile", new JSONObject().put("email", "robby@work.example"));
        JSONArray rows = WidgetSnapshot.tokens(new JSONObject().put("accounts", accounts), Set.of()).getJSONArray("rows");
        assertEquals("Codex 1 · robby", WidgetSnapshot.label(rows.getJSONObject(0), false)); assertEquals("Codex 2 · robby", WidgetSnapshot.label(rows.getJSONObject(1), false));
        assertEquals("Claude · c", WidgetSnapshot.label(rows.getJSONObject(2), false));
        assertFalse(rows.toString().contains("gmail") || rows.toString().contains("work"));
    }
    @Test public void calendarTakesThePrefixFromTheEmailNotTheDisplayName() throws Exception {
        JSONObject a = account("x", "codex", 50, NOW + H); a.put("profile", new JSONObject().put("name", "alice@work"));
        JSONArray rows = WidgetSnapshot.calendar(new JSONObject().put("accounts", new JSONArray().put(a)), BEIJING, NOW).getJSONArray("rows");
        assertEquals(1, rows.length()); assertFalse(rows.getJSONObject(0).has("account")); assertEquals("Codex 每周", rows.getJSONObject(0).getString("text"));
    }
    @Test public void calendarListsTheNextFiveWithEmailPrefixes() throws Exception {
        JSONArray rows = WidgetSnapshot.calendar(quotas(), BEIJING, NOW).getJSONArray("rows");
        assertEquals(5, rows.length());
        for (int i = 1; i < rows.length(); i++) assertTrue(rows.getJSONObject(i - 1).getLong("at") <= rows.getJSONObject(i).getLong("at"));
        assertFalse(rows.toString().contains("@") || rows.toString().contains("example"));
        assertEquals("13:00 · Codex · codex-0 每周", WidgetSnapshot.calendarLine(rows.getJSONObject(0), BEIJING, NOW)); assertEquals("codex-0", rows.getJSONObject(0).getString("account"));
        assertEquals("", WidgetSnapshot.emailPrefix("手机尾号 5320")); assertEquals("", WidgetSnapshot.emailPrefix(null)); assertEquals("robby", WidgetSnapshot.emailPrefix("robby@example.com"));
    }
    @Test public void statusCountsSitesAndIssuesOnly() throws Exception {
        JSONObject sum = new JSONObject().put("publicOnline", 6).put("publicKnown", 7).put("publicTotal", 7).put("privateOnline", 9).put("privateKnown", 10).put("privateTotal", 10)
            .put("upstreamOperational", 1).put("upstreamTotal", 2);
        JSONObject s = WidgetSnapshot.status(new JSONObject().put("status", new JSONObject().put("summary", sum).put("sites", new JSONArray().put(new JSONObject().put("label", "博客")))));
        assertEquals(15, s.getInt("online")); assertEquals(17, s.getInt("total")); assertEquals(3, s.getInt("issues"));
        assertFalse("no site names", s.toString().contains("博客"));
        assertNull(WidgetSnapshot.status(new JSONObject()));
    }
    private static JSONObject statusSummary() throws Exception {
        return new JSONObject().put("publicOnline", 2).put("publicKnown", 3).put("publicTotal", 4)
            .put("privateOnline", 5).put("privateKnown", 6).put("privateTotal", 7)
            .put("upstreamOperational", 1).put("upstreamTotal", 2);
    }
    private static JSONObject statusSnapshot(JSONObject summary) throws Exception {
        return WidgetSnapshot.status(new JSONObject().put("status", new JSONObject().put("summary", summary)));
    }
    @Test public void statusRejectsMissingKnownCounts() throws Exception {
        for (String key : new String[]{"publicKnown", "privateKnown"}) {
            JSONObject sum = statusSummary(); sum.remove(key);
            assertNull(key, statusSnapshot(sum));
        }
    }
    @Test public void statusRejectsNullKnownCounts() throws Exception {
        for (String key : new String[]{"publicKnown", "privateKnown"})
            assertNull(key, statusSnapshot(statusSummary().put(key, JSONObject.NULL)));
    }
    @Test public void statusRejectsNonNumericKnownCounts() throws Exception {
        for (String key : new String[]{"publicKnown", "privateKnown"})
            assertNull(key, statusSnapshot(statusSummary().put(key, "unknown")));
    }
    @Test public void statusRejectsMissingNullAndNonNumericCounts() throws Exception {
        for (String key : new String[]{"publicOnline", "publicKnown", "publicTotal", "privateOnline", "privateKnown", "privateTotal", "upstreamOperational", "upstreamTotal"}) {
            JSONObject missing = statusSummary(); missing.remove(key);
            assertNull("missing " + key, statusSnapshot(missing));
            for (Object invalid : new Object[]{JSONObject.NULL, "unknown", "3", true, new JSONObject(), 1.5, 4294967296L})
                assertNull(key + " = " + invalid, statusSnapshot(statusSummary().put(key, invalid)));
        }
    }
    @Test public void statusRejectsContradictoryOrNegativeCounts() throws Exception {
        for (String prefix : new String[]{"public", "private"}) {
            for (int[] counts : new int[][]{{-1, 0, 1}, {0, -1, 1}, {0, 0, -1}, {2, 1, 3}, {1, 3, 2}, {3, 2, 1}}) {
                JSONObject sum = statusSummary().put(prefix + "Online", counts[0]).put(prefix + "Known", counts[1]).put(prefix + "Total", counts[2]);
                assertNull(prefix + " " + java.util.Arrays.toString(counts), statusSnapshot(sum));
            }
        }
        for (int[] counts : new int[][]{{-1, 1}, {0, -1}, {3, 2}})
            assertNull("upstream " + java.util.Arrays.toString(counts), statusSnapshot(statusSummary().put("upstreamOperational", counts[0]).put("upstreamTotal", counts[1])));
    }
    @Test public void completeStatusKeepsUnknownSitesSeparateFromIssuesAndAcceptsZero() throws Exception {
        JSONObject snap = statusSnapshot(statusSummary());
        assertEquals(7, snap.getInt("online")); assertEquals(11, snap.getInt("total")); assertEquals(3, snap.getInt("issues"));
        JSONObject empty = statusSummary();
        java.util.Iterator<String> keys = empty.keys();
        while (keys.hasNext()) empty.put(keys.next(), 0);
        snap = statusSnapshot(empty);
        assertEquals(0, snap.getInt("online")); assertEquals(0, snap.getInt("total")); assertEquals(0, snap.getInt("issues"));
    }
    @Test public void statusRejectsTotalsThatWouldOverflowTheWidgetCounters() throws Exception {
        JSONObject sum = statusSummary();
        for (String prefix : new String[]{"public", "private"})
            sum.put(prefix + "Online", Integer.MAX_VALUE).put(prefix + "Known", Integer.MAX_VALUE).put(prefix + "Total", Integer.MAX_VALUE);
        assertNull(statusSnapshot(sum));
    }
    @Test public void wechatKeepsTodayAndTheWeeklyAverageOnly() throws Exception {
        JSONObject envelope = WechatDigest.exampleResponse(Instant.ofEpochMilli(NOW));
        JSONObject s = WidgetSnapshot.wechat(envelope);
        WechatDigest.Doc d = WechatDigest.parseResponse(envelope);
        assertEquals(d.today.messages, s.getLong("today"));
        assertEquals(Math.round(d.last7d.messages / 7.0), s.getLong("average7d"));
        for (WechatDigest.Conversation c : d.conversations) assertFalse("no conversation name", s.toString().contains(c.name));
        assertNull(WidgetSnapshot.wechat(new JSONObject().put("schemaVersion", 1)));
    }
    @Test public void readingsOlderThanTwoHoursAskToOpenGod() {
        assertFalse(WidgetSnapshot.stale(NOW - H, NOW));
        assertTrue(WidgetSnapshot.stale(NOW - 2 * H - 1, NOW));
        assertTrue("never read", WidgetSnapshot.stale(0, NOW));
        assertTrue("a clock moved back", WidgetSnapshot.stale(NOW + 2 * H, NOW));
        assertEquals("打开 God 更新", WidgetSnapshot.footer(NOW - 3 * H, NOW, BEIJING));
        assertEquals("11:30 更新", WidgetSnapshot.footer(NOW - 30 * 60_000L, NOW, BEIJING));
        assertEquals("待更新", WidgetSnapshot.meta(NOW - 3 * H, NOW, BEIJING)); assertEquals("11:30", WidgetSnapshot.meta(NOW - 30 * 60_000L, NOW, BEIJING));
        assertEquals("明天 09:00", WidgetSnapshot.when(Instant.parse("2026-10-23T01:00:00Z").toEpochMilli(), BEIJING, NOW));
        assertEquals("10/25 09:00", WidgetSnapshot.when(Instant.parse("2026-10-25T01:00:00Z").toEpochMilli(), BEIJING, NOW));
    }
    @Test public void clocksAreTheFirstThreeWithPstByDefault() {
        List<Dashboard.Clock> d = WidgetSnapshot.clocks(null);
        assertEquals(3, d.size()); assertEquals("Etc/GMT+8", d.get(2).zone);
        String four = "东京|Asia/Tokyo\n伦敦|Europe/London\n纽约|America/New_York\n悉尼|Australia/Sydney";
        assertEquals(3, WidgetSnapshot.clocks(four).size()); assertEquals("东京", WidgetSnapshot.clocks(four).get(0).name);
        assertTrue(WidgetSnapshot.clocks("").isEmpty());
        assertEquals(Collections.emptyList(), WidgetSnapshot.clocks(""));
    }
    /** The manifest's widgets with account figures stay off the lock screen; only the clock and God 小组件 may go there. Android 12+ reads xml-v31. */
    @Test public void privateWidgetsAreHomeScreenOnly() throws Exception {
        for (String folder : new String[]{"src/main/res/xml", "src/main/res/xml-v31"}) {
            java.io.File dir = new java.io.File(folder);
            for (String name : new String[]{"token_widget_info", "calendar_widget_info", "status_widget_info", "wechat_widget_info"}) {
                String xml = new String(java.nio.file.Files.readAllBytes(new java.io.File(dir, name + ".xml").toPath()), "UTF-8");
                assertTrue(folder + "/" + name, xml.contains("android:widgetCategory=\"home_screen\"")); assertTrue(name, xml.contains("android:updatePeriodMillis=\"0\""));
            }
            String clock = new String(java.nio.file.Files.readAllBytes(new java.io.File(dir, "clock_widget_info.xml").toPath()), "UTF-8");
            assertTrue(clock.contains("home_screen|keyguard"));
        }
    }
    @Test public void rowsGetABandADayAndAComparison() throws Exception {
        assertEquals(2, WidgetSnapshot.level(new JSONObject().put("percent", 19))); assertEquals(1, WidgetSnapshot.level(new JSONObject().put("percent", 20)));
        assertEquals(1, WidgetSnapshot.level(new JSONObject().put("percent", 49))); assertEquals(0, WidgetSnapshot.level(new JSONObject().put("percent", 50)));
        assertEquals(-1, WidgetSnapshot.level(new JSONObject().put("percent", JSONObject.NULL)));
        assertEquals("14:30 重置", WidgetSnapshot.resetNote(new JSONObject().put("resetAt", Instant.parse("2026-10-22T06:30:00Z").toEpochMilli()), BEIJING, NOW));
        assertEquals("", WidgetSnapshot.resetNote(new JSONObject().put("resetAt", NOW - H), BEIJING, NOW));
        assertEquals("今天", WidgetSnapshot.day(NOW + H, BEIJING, NOW)); assertEquals("明天", WidgetSnapshot.day(NOW + 20 * H, BEIJING, NOW));
        assertEquals("周日", WidgetSnapshot.day(Instant.parse("2026-10-25T01:00:00Z").toEpochMilli(), BEIJING, NOW));
        assertEquals("10/29", WidgetSnapshot.day(Instant.parse("2026-10-29T01:00:00Z").toEpochMilli(), BEIJING, NOW));
        assertEquals("09:00", WidgetSnapshot.clockTime(Instant.parse("2026-10-23T01:00:00Z").toEpochMilli(), BEIJING));
        assertEquals("比日均多 33%", WidgetSnapshot.versusAverage(128, 96)); assertEquals("比日均少 50%", WidgetSnapshot.versusAverage(48, 96));
        assertEquals("与日均持平", WidgetSnapshot.versusAverage(96, 96)); assertEquals("", WidgetSnapshot.versusAverage(5, 0));
    }

    @Test public void placedWidgetsAskForTheReadsTheyShowOnce() {
        assertEquals(Set.of(), WidgetSnapshot.routes(Set.of()));
        assertEquals(List.of("tokens/quotas"), new java.util.ArrayList<>(WidgetSnapshot.routes(Set.of(WidgetSnapshot.TOKENS, WidgetSnapshot.CALENDAR, WidgetSnapshot.GOD))));
        assertEquals(Set.of("tokens/quotas", "overview", "wechat/digest"), WidgetSnapshot.routes(Set.of(WidgetSnapshot.CALENDAR, WidgetSnapshot.STATUS, WidgetSnapshot.WECHAT)));
        assertEquals(WidgetSnapshot.TOKENS, WidgetSnapshot.kind("tokens/quotas")); assertEquals(WidgetSnapshot.STATUS, WidgetSnapshot.kind("overview"));
        assertEquals(WidgetSnapshot.WECHAT, WidgetSnapshot.kind("wechat/digest")); assertNull(WidgetSnapshot.kind("market"));
    }
    @Test public void aRouteNoticesJustReadIsNotReadAgain() {
        assertTrue(WidgetSnapshot.justRead(NOW - 5_000L, NOW));
        assertFalse(WidgetSnapshot.justRead(NOW - WidgetSnapshot.JUST_READ_MS, NOW));
        assertFalse("never read", WidgetSnapshot.justRead(0, NOW));
        assertFalse("a clock set back does not hide a due read", WidgetSnapshot.justRead(NOW + 5_000L, NOW));
    }
}

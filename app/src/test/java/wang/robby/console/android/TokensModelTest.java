package wang.robby.console.android;

import static org.junit.Assert.*;
import org.junit.Test;

/** Token 额度 must never call an unknown or stale quota healthy, and must only warn about real waste. */
public final class TokensModelTest {
    private static final long H = 3600_000L, NOW = 1_800_000_000_000L;
    @Test public void stoppedCollectionOverridesFreshProviderReadingsAndWarnings() throws Exception {
        org.json.JSONObject a = codexTile().put("collection", new org.json.JSONObject().put("enabled", false));
        a.getJSONArray("windows").getJSONObject(0).put("remainingPercent", 60)
                .put("startsAt", iso(T - 6 * 24 * H - 12 * H)).put("resetsAt", iso(T + 12 * H));
        assertTrue(TokensModel.isCollectionPaused(a));
        assertEquals("collection_paused", TokensModel.boardStatus(a, T));
        assertEquals("collection_paused", TokensModel.effectiveStatus(a, T));
        assertEquals("已关闭采集", TokensModel.status(TokensModel.boardStatus(a, T)));
        assertEquals("已关闭采集", TokensModel.headline(a, T));
        assertEquals("上次读数：2026/10/17 09:59", TokensModel.boardExtras(a, true, T, SHANGHAI));
        assertEquals("上次 Points", TokensModel.balances(a, T).get(0)[0]);
        assertEquals("上次重置卡", TokensModel.balances(a, T).get(1)[0]);
        assertNull("no waste reminder from a stopped reading", TokensModel.pace(a, T));
        assertNull("no depletion prediction from a stopped reading", TokenForecast.summaryLine(a, SHANGHAI, T));
        assertTrue(TokensModel.resetLines(a, SHANGHAI, T).isEmpty());
        assertFalse("explicit calendar eligibility cannot revive stopped reset reminders",
                TokensModel.calendarEligible(a.put("calendarEligible", true), null));
        assertTrue(QuotaCalendar.build(java.util.List.of(a), SHANGHAI, T).events.isEmpty());
        a.put("product", "claude").put("status", "needs_auth");
        a.getJSONArray("windows").getJSONObject(0).put("id", "five_hour");
        assertEquals("collection_paused", TokensModel.boardStatus(a, T));
        assertEquals("已关闭采集", TokensModel.headline(a, T));
        assertTrue(TokensModel.balances(a, T).get(0)[1].startsWith("上次 "));
    }
    @Test public void onlyLiteralFalseStopsCollectionAndMissingFieldKeepsLegacyDisplay() throws Exception {
        org.json.JSONObject a = codexTile();
        for (Object collection : new Object[]{org.json.JSONObject.NULL, new org.json.JSONObject(),
                new org.json.JSONObject().put("enabled", true), new org.json.JSONObject().put("enabled", "false"),
                new org.json.JSONObject().put("enabled", 0)}) {
            a.put("collection", collection);
            assertFalse(TokensModel.isCollectionPaused(a));
            assertEquals("connected", TokensModel.boardStatus(a, T));
            assertEquals("13%", TokensModel.headline(a, T));
        }
        a.remove("collection");
        assertFalse(TokensModel.isCollectionPaused(a));
        assertEquals("13%", TokensModel.headline(a, T));
        a.put("collection", new org.json.JSONObject().put("enabled", false));
        a.getJSONArray("windows").getJSONObject(0).put("remainingPercent", 0);
        org.json.JSONObject b = codexTile().put("id", "codex-2");
        assertEquals("fixed account order ignores a stopped zero balance", java.util.List.of(a, b),
                TokenAccountOrder.ordered(java.util.List.of(b, a)));
        a.getJSONObject("collection").put("enabled", true);
        assertEquals("connected", TokensModel.effectiveStatus(a, T));
        assertEquals("0%", TokensModel.headline(a, T));
    }
    @Test public void stoppedReadingTimeUsesSourceThenSuccessAndNeverStopOrCheckTime() throws Exception {
        org.json.JSONObject a = codexTile().put("sourceCollectedAt", "2026-10-16T23:30:00Z")
                .put("checkedAt", iso(T)).put("collection", new org.json.JSONObject().put("enabled", false).put("changedAt", iso(T)));
        assertEquals("上次读数：2026/10/17 07:30", TokensModel.lastReadingLine(a, SHANGHAI));
        assertEquals("上次读数：2026/10/16 23:30", TokensModel.lastReadingLine(a, java.time.ZoneId.of("UTC")));
        a.put("sourceCollectedAt", "invalid");
        assertEquals("上次读数：2026/10/17 09:59", TokensModel.lastReadingLine(a, SHANGHAI));
        a.remove("lastSuccessAt");
        assertEquals("上次读数：未提供", TokensModel.lastReadingLine(a, SHANGHAI));
        a.remove("windows");
        assertEquals("已关闭采集", TokensModel.headline(a, T));
    }
    @Test public void stoppedCollectionDoesNotSendLowQuotaOrExpiringCardNotices() throws Exception {
        org.json.JSONObject a = codexTile().put("collection", new org.json.JSONObject().put("enabled", false));
        a.getJSONArray("windows").getJSONObject(0).put("remainingPercent", 1);
        a.getJSONObject("resetCredits").getJSONArray("cards").getJSONObject(0).put("id", "card-1").put("expiresAt", iso(T + H));
        org.json.JSONObject payload = new org.json.JSONObject().put("accounts", new org.json.JSONArray().put(a));
        Notices.Settings settings = new Notices.Settings(new java.util.HashSet<>(Notices.KINDS), 30, 10);
        Notices.State state = new Notices.State(null);
        assertTrue(Notices.quotas(payload, state, settings, T, SHANGHAI).isEmpty());
        a.getJSONObject("collection").put("enabled", true);
        java.util.List<Notices.Notice> resumed = Notices.quotas(payload, state, settings, T, SHANGHAI);
        assertTrue(resumed.stream().anyMatch(n -> Notices.LOW.equals(n.kind)));
        assertTrue(resumed.stream().anyMatch(n -> Notices.CARD.equals(n.kind)));
    }
    @Test public void statusAndReasonsMatchTheWebAndIos() {
        assertEquals("已更新", TokensModel.status("connected"));
        assertEquals("待更新", TokensModel.status("stale"));
        assertEquals("待接入", TokensModel.status("not_configured"));
        assertEquals("待授权", TokensModel.status("needs_auth"));
        assertEquals("状态未知", TokensModel.status("something_new"));
    }
    @Test public void levelsNeverInventAValue() {
        assertEquals(0, TokensModel.level(null));
        assertEquals(1, TokensModel.level(80.0));
        assertEquals(2, TokensModel.level(35.0));
        assertEquals(3, TokensModel.level(5.0));
    }
    @Test public void meterCellsNeverHideWhatIsLeft() {
        assertEquals(0, TokensModel.segments(null));
        assertEquals(0, TokensModel.segments(0.0));
        assertEquals(1, TokensModel.segments(2.0));
        assertEquals(3, TokensModel.segments(34.0));
        assertEquals(9, TokensModel.segments(99.6));
        assertEquals(10, TokensModel.segments(100.0));
    }
    @Test public void countdownIsHumanAndNeverNegative() {
        assertEquals("30 分钟后重置", TokensModel.countdown(NOW + 30 * 60_000L, NOW));
        assertEquals("3 小时 20 分后重置", TokensModel.countdown(NOW + 200 * 60_000L, NOW));
        assertEquals("3 天后重置", TokensModel.countdown(NOW + 72 * H, NOW));
        assertNull(TokensModel.countdown(NOW - 1, NOW));
    }
    static org.json.JSONObject window(String id, String label, double remaining, String group) throws Exception {
        return new org.json.JSONObject().put("id", id).put("label", label).put("remainingPercent", remaining).put("quotaGroup", group == null ? org.json.JSONObject.NULL : group);
    }
    static java.util.List<String> shown(org.json.JSONObject account) {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (TokensModel.Period p : TokensModel.boardWindows(account)) out.add(p.label + "=" + p.window.optString("id"));
        return out;
    }
    @Test public void claudeShowsItsFiveHourAndWeeklyBalancesOthersTheTightest() throws Exception {
        org.json.JSONObject claude = new org.json.JSONObject().put("product", "claude").put("windows", new org.json.JSONArray()
                .put(window("five_hour", "5 小时", 72, "default")).put(window("seven_day", "每周", 30, null)).put(window("seven_day_opus", "Opus 每周", 3, null)));
        assertEquals(java.util.List.of("5 小时=five_hour", "每周=seven_day"), shown(claude));
        org.json.JSONObject labelled = new org.json.JSONObject().put("product", "claude").put("windows", new org.json.JSONArray()
                .put(window("five", "5 小时", 72, null)).put(window("week", "每周", 30, null)));
        assertEquals("matched by the collector's labels when ids differ", java.util.List.of("5 小时=five", "每周=week"), shown(labelled));
        org.json.JSONObject codex = new org.json.JSONObject().put("product", "codex").put("windows", new org.json.JSONArray()
                .put(window("primary", "5 小时", 64, "default")).put(window("secondary", "每周", 18, null)).put(window("spare", "备用", 1, "reserve")));
        assertEquals("tightest, never a reserve window", java.util.List.of("null=secondary"), shown(codex));
        assertEquals(java.util.List.of(), shown(new org.json.JSONObject().put("product", "grok")));
    }
    @Test public void codexBoardLineShowsPointsAndResetCardsLikeIos() throws Exception {
        java.time.ZoneId zone = java.time.ZoneId.of("Asia/Shanghai");
        long now = java.time.Instant.parse("2026-10-17T02:00:00Z").toEpochMilli();
        org.json.JSONObject codex = new org.json.JSONObject().put("product", "codex")
                .put("windows", new org.json.JSONArray().put(window("primary", "5 小时", 64, "default")))
                .put("credits", new org.json.JSONObject().put("remaining", 1250).put("unlimited", false))
                .put("resetCredits", new org.json.JSONObject().put("available", 2).put("applicable", 1).put("cards", new org.json.JSONArray()
                        .put(new org.json.JSONObject().put("status", "available").put("expiresAt", "2026-10-20T04:00:00Z"))
                        .put(new org.json.JSONObject().put("status", "redeemed").put("expiresAt", "2026-10-18T04:00:00Z"))));
        assertEquals("使用路径待确认 · Points 1,250 · 重置卡 2 张 · 最近 10月20日到期", TokensModel.boardExtras(codex, true, now, zone));
        assertEquals("上次 Points 1,250 · 重置卡 2 张 · 最近 10月20日到期", TokensModel.boardExtras(codex, false, now, zone));
        org.json.JSONObject plain = new org.json.JSONObject().put("product", "codex").put("resetCredits", new org.json.JSONObject().put("available", 0).put("cards", new org.json.JSONArray()));
        assertEquals("使用路径待确认 · 重置卡 0 张", TokensModel.boardExtras(plain, true, now, zone));
        assertEquals("使用路径待确认", TokensModel.boardExtras(new org.json.JSONObject().put("product", "codex"), true, now, zone));
        assertNull("only Codex gets the line", TokensModel.boardExtras(new org.json.JSONObject().put("product", "claude").put("credits", new org.json.JSONObject().put("remaining", 5).put("unlimited", false)), true, now, zone));
    }
    private static String codexBoard(org.json.JSONObject a, long now) {
        boolean fresh = "connected".equals(TokensModel.boardStatus(a, now));
        return TokensModel.boardExtras(a, fresh, now, SHANGHAI);
    }
    @Test public void codexBoardReadsExplicitPermissionsSeparatelyFromBalances() throws Exception {
        org.json.JSONObject a = codexTile().put("sourceCollectedAt", iso(T));
        a.remove("resetCredits");
        a.getJSONObject("credits").put("remaining", 0);
        a.getJSONArray("windows").getJSONObject(0).put("remainingPercent", 0);
        for (String[] row : new String[][] {
            {"{}", "使用路径待确认"},
            {"{pointsAllowed:true,reserveAllowed:true}", "使用路径待确认"},
            {"{defaultAllowed:true,pointsAllowed:true}", "套餐可用"},
            {"{defaultAllowed:false}", "使用路径待确认"},
            {"{defaultAllowed:false,pointsAllowed:'true'}", "使用路径待确认"},
            {"{defaultAllowed:false,pointsAllowed:true,reserveAllowed:true}", "预计使用 Points"},
            {"{defaultAllowed:false,pointsAllowed:false,reserveAllowed:true}", "套餐和 Points 均不可用"},
            {"{defaultAllowed:false,pointsAllowed:false,reserveAllowed:false}", "无可用路径"},
            {"{defaultAllowed:false,pointsAllowed:false,reserveAllowed:null}", "使用路径待确认"}
        }) {
            a.put("usageRoute", new org.json.JSONObject(row[0]));
            assertEquals(row[0], row[1] + " · Points 0", codexBoard(a, T));
        }
        a.put("usageRoute", new org.json.JSONObject("{defaultAllowed:false,pointsAllowed:true}"));
        a.getJSONArray("windows").getJSONObject(0).put("remainingPercent", 40);
        a.put("credits", org.json.JSONObject.NULL);
        assertEquals("预计使用 Points", codexBoard(a, T));
        a.put("credits", new org.json.JSONObject("{remaining:null,unlimited:true}"));
        assertEquals("预计使用 Points · Points 不限量", codexBoard(a, T));
    }
    @Test public void expiredCodexSourceKeepsTheLastBalanceAndHidesItsRoute() throws Exception {
        org.json.JSONObject a = codexTile().put("usageRoute", new org.json.JSONObject("{defaultAllowed:false,pointsAllowed:true}"));
        a.remove("resetCredits");
        a.getJSONObject("credits").put("remaining", 15);
        for (Object source : new Object[]{org.json.JSONObject.NULL, iso(T - 120_001), iso(T + 60_001)}) {
            a.put("sourceCollectedAt", source);
            assertEquals("上次 Points 15", codexBoard(a, T));
            assertEquals(source, a.get("sourceCollectedAt"));
        }
        a.put("sourceCollectedAt", iso(T)).put("lastSuccessAt", iso(T - 120_001));
        assertEquals("上次 Points 15", codexBoard(a, T));
        a.put("lastSuccessAt", iso(T)).put("status", "stale");
        assertEquals("上次 Points 15", codexBoard(a, T));
        a.put("status", "connected");
        a.getJSONArray("windows").put(window("reserve", "Reserve", 0, "reserve").put("resetsAt", iso(T)));
        assertEquals("预计使用 Points · Points 15", codexBoard(a, T));
        a.getJSONArray("windows").getJSONObject(0).put("resetsAt", iso(T));
        assertEquals("上次 Points 15", codexBoard(a, T));
    }
    @Test public void codexBoardCoversAllowedDeniedUnknownExpiredAndZeroReadings() throws Exception {
        org.json.JSONObject a = codexTile().put("sourceCollectedAt", iso(T));
        a.remove("resetCredits");
        a.getJSONObject("credits").put("remaining", 1250);
        a.put("usageRoute", new org.json.JSONObject("{defaultAllowed:true,pointsAllowed:false}"));
        assertEquals("connected", TokensModel.boardStatus(a, T));
        assertEquals("套餐可用 · Points 1,250", codexBoard(a, T));
        a.put("usageRoute", new org.json.JSONObject("{defaultAllowed:false,pointsAllowed:false,reserveAllowed:false}"));
        assertEquals("a positive balance never permits Points", "无可用路径 · Points 1,250", codexBoard(a, T));
        a.put("usageRoute", new org.json.JSONObject("{defaultAllowed:null,pointsAllowed:null,reserveAllowed:null}"));
        for (Object unknown : new Object[]{org.json.JSONObject.NULL, "0", "unknown"}) {
            a.getJSONObject("credits").put("remaining", unknown);
            assertEquals("unknown balances are never coerced to zero", "使用路径待确认", codexBoard(a, T));
        }
        a.remove("credits");
        assertEquals("missing balances are also unknown", "使用路径待确认", codexBoard(a, T));
        a.put("usageRoute", new org.json.JSONObject("{defaultAllowed:false,pointsAllowed:true}"))
                .put("credits", new org.json.JSONObject("{remaining:1250,unlimited:false}"));
        assertEquals("expected route is separate from actual billing", "预计使用 Points · Points 1,250", codexBoard(a, T));
        String before = a.toString();
        assertEquals("stale", TokensModel.boardStatus(a, T + 120_001));
        assertEquals("上次 Points 1,250", codexBoard(a, T + 120_001));
        assertEquals("rendering must retain the original reading", before, a.toString());
        a.getJSONObject("credits").put("remaining", 0);
        assertEquals("a real zero remains visible without deciding permission", "预计使用 Points · Points 0", codexBoard(a, T));
        a.getJSONObject("credits").put("remaining", org.json.JSONObject.NULL);
        assertNull("an expired unknown balance never becomes zero or available", codexBoard(a, T + 120_001));
    }
    @Test public void codexBoardFreshnessBoundaryAgesSourceAndNeverTrustsMalformedDates() throws Exception {
        org.json.JSONObject a = codexTile().put("lastSuccessAt", iso(T))
                .put("usageRoute", new org.json.JSONObject("{defaultAllowed:true}"));
        a.remove("credits"); a.remove("resetCredits");
        a.put("sourceCollectedAt", iso(T - 120_000));
        assertEquals("connected", TokensModel.boardStatus(a, T));
        assertEquals("套餐可用", codexBoard(a, T));
        assertEquals("stale", TokensModel.boardStatus(a, T + 1));
        assertNull(codexBoard(a, T + 1));
        for (Object date : new Object[]{org.json.JSONObject.NULL, "", "not-a-date", T, iso(T + 60_001)}) {
            a.put("sourceCollectedAt", date);
            assertEquals("unverified source date " + date, "stale", TokensModel.boardStatus(a, T));
            assertNull("expired permissions are never advertised", codexBoard(a, T));
        }
        a.put("sourceCollectedAt", iso(T));
        a.getJSONArray("windows").getJSONObject(0).put("resetsAt", iso(T));
        assertEquals("a passed ordinary reset invalidates the permission reading", "stale", TokensModel.boardStatus(a, T));
        assertNull(codexBoard(a, T));
    }
    @Test public void codexDetailUsesTheSameSourceFreshnessAsTheBoard() throws Exception {
        org.json.JSONObject a = codexTile().put("lastSuccessAt", iso(T));
        a.getJSONArray("windows").getJSONObject(0).put("startsAt", iso(T - 6 * 24 * H - 12 * H))
                .put("resetsAt", iso(T + 12 * H)).put("remainingPercent", 60);
        for (Object source : new Object[]{org.json.JSONObject.NULL, "", "not-a-date", T, iso(T - 120_001), iso(T + 60_001)}) {
            a.put("sourceCollectedAt", source);
            assertHistoricalCodexDetail(a);
        }
        a.remove("sourceCollectedAt");
        assertHistoricalCodexDetail(a);
        for (long source : new long[]{T - 120_000, T, T + 60_000}) {
            a.put("sourceCollectedAt", iso(source));
            assertEquals("connected", TokensModel.boardStatus(a, T));
            assertEquals(TokensModel.boardStatus(a, T), TokensModel.effectiveStatus(a, T));
            assertEquals("60%", TokensModel.headline(a, T));
            assertEquals("Points 点数", TokensModel.balances(a, T).get(0)[0]);
            assertEquals("重置卡明细", TokensModel.cards(a, SHANGHAI, T).heading);
            assertEquals("即将重置", TokensModel.pace(a, T));
        }
        a.put("sourceCollectedAt", iso(T - 120_000));
        assertEquals("stale", TokensModel.effectiveStatus(a, T + 1));
        a.put("sourceCollectedAt", iso(T));
        a.getJSONArray("windows").put(window("reserve", "备用", 0, "reserve").put("resetsAt", iso(T)));
        assertEquals("a reserve reset does not expire the reading", "connected", TokensModel.effectiveStatus(a, T));
        a.remove("sourceCollectedAt");
        a.put("status", "needs_auth");
        assertEquals("source freshness must retain authentication failures", "needs_auth", TokensModel.effectiveStatus(a, T));
        a.put("product", "grok").put("status", "connected");
        a.getJSONArray("windows").remove(1);
        assertEquals("other products need no Codex source date", "connected", TokensModel.effectiveStatus(a, T));
    }
    private static void assertHistoricalCodexDetail(org.json.JSONObject a) throws Exception {
        String before = a.toString();
        assertEquals("stale", TokensModel.boardStatus(a, T));
        assertEquals(TokensModel.boardStatus(a, T), TokensModel.effectiveStatus(a, T));
        assertEquals("待更新", TokensModel.headline(a, T));
        assertEquals("上次 Points", TokensModel.balances(a, T).get(0)[0]);
        assertEquals("22,832.98", TokensModel.balances(a, T).get(0)[1]);
        assertEquals("重置卡明细（上次记录）", TokensModel.cards(a, SHANGHAI, T).heading);
        assertNull("historical readings never show pace", TokensModel.pace(a, T));
        assertEquals("rendering preserves the last reading", before, a.toString());
    }
    static final java.time.ZoneId SHANGHAI = java.time.ZoneId.of("Asia/Shanghai");
    static final long T = java.time.Instant.parse("2026-10-17T02:00:00Z").toEpochMilli();
    static String iso(long ms) { return java.time.Instant.ofEpochMilli(ms).toString(); }
    static org.json.JSONObject codexTile() throws Exception {
        return new org.json.JSONObject().put("id", "codex-1").put("provider", "OpenAI").put("product", "codex").put("label", "ChatGPT Codex").put("status", "connected")
                .put("lastSuccessAt", iso(T - 30_000)).put("sourceCollectedAt", iso(T - 30_000))
                .put("profile", new org.json.JSONObject().put("email", "me@example.com"))
                .put("subscription", new org.json.JSONObject().put("planName", "ChatGPT Pro 500").put("planMultiplier", 25))
                .put("monthlyCost", new org.json.JSONObject().put("basis", "official-price").put("amountMinor", 50000).put("currency", "USD"))
                .put("windows", new org.json.JSONArray().put(window("primary", "5 小时", 13, "default").put("resetsAt", iso(T + 5 * H))))
                .put("credits", new org.json.JSONObject().put("remaining", 22832.98).put("unlimited", false))
                .put("resetCredits", new org.json.JSONObject().put("available", 1).put("applicable", 0).put("cards", new org.json.JSONArray()
                        .put(new org.json.JSONObject().put("status", "available").put("expiresAt", "2026-11-06T23:26:00Z").put("grantedAt", "2026-10-07T23:26:00Z"))));
    }
    @Test public void tileReadsLikeTheTokensWebGrid() throws Exception {
        org.json.JSONObject codex = codexTile();
        assertEquals("me@example.com", TokensModel.displayName(codex));
        assertEquals("Codex", TokensModel.productName(codex));
        assertEquals("13%", TokensModel.headline(codex, T));
        assertEquals("参考 US$500", TokensModel.monthly(codex));
        assertEquals("Pro 25x", TokensModel.plan(codex));
        assertEquals("Points 点数", TokensModel.balances(codex, T).get(0)[0]);
        assertEquals("22,832.98", TokensModel.balances(codex, T).get(0)[1]);
        assertEquals("1 张", TokensModel.balances(codex, T).get(1)[1]);
        assertEquals(java.util.List.of("额度重置： 10/17 15:00"), TokensModel.resetLines(codex, SHANGHAI, T));
        TokensModel.Cards cards = TokensModel.cards(codex, SHANGHAI, T);
        assertEquals("重置卡明细", cards.heading);
        assertEquals(java.util.List.of("当前可使用 0 张"), cards.notes);
        assertArrayEquals(new String[] {"重置卡 1", "未使用", "2026/11/07 07:26 到期", "2026/10/08 07:26 领取"}, cards.items.get(0));
        assertNull(cards.pending);
    }
    @Test public void staleIsTwoMinutesWithoutAReadingOrAPassedReset() throws Exception {
        org.json.JSONObject codex = codexTile();
        assertEquals("connected", TokensModel.effectiveStatus(codex, T));
        assertEquals("stale", TokensModel.effectiveStatus(codex, T + 121_000));
        assertEquals("待更新", TokensModel.headline(codex, T + 121_000));
        assertEquals("上次 Points", TokensModel.balances(codex, T + 121_000).get(0)[0]);
        assertEquals("重置卡明细（上次记录）", TokensModel.cards(codex, SHANGHAI, T + 121_000).heading);
        assertEquals("stale", TokensModel.effectiveStatus(codex, T + 5 * H + 1));
        assertEquals("待授权", TokensModel.headline(codex.put("status", "needs_auth"), T));
        assertEquals("暂无额度接口", TokensModel.headline(codex.put("status", "unavailable").put("reason", "unsupported"), T));
    }
    @Test public void claudeShowsUpdatedWithBalancesAndBothResets() throws Exception {
        org.json.JSONObject claude = new org.json.JSONObject().put("id", "claude-1").put("provider", "Anthropic").put("product", "claude").put("status", "connected").put("lastSuccessAt", iso(T))
                .put("profile", new org.json.JSONObject().put("email", "me@example.com"))
                .put("monthlyCost", new org.json.JSONObject().put("basis", "receipt").put("amountMinor", 2165).put("currency", "USD"))
                .put("subscription", new org.json.JSONObject().put("planName", "Claude Pro"))
                .put("windows", new org.json.JSONArray().put(window("five_hour", "5 小时", 68, "default").put("resetsAt", "2026-10-17T19:49:00Z")).put(window("seven_day", "每周", 47, null).put("resetsAt", "2026-10-21T21:59:00Z")));
        assertEquals("已更新", TokensModel.headline(claude, T));
        assertEquals("月付 US$21.65", TokensModel.monthly(claude));
        assertEquals("Pro", TokensModel.plan(claude));
        assertEquals("5 小时余额", TokensModel.balances(claude, T).get(0)[0]);
        assertEquals("68%", TokensModel.balances(claude, T).get(0)[1]);
        assertEquals("47%", TokensModel.balances(claude, T).get(1)[1]);
        assertEquals(java.util.List.of("5 小时重置：10/18 03:49", "每周重置：10/22 05:59"), TokensModel.resetLines(claude, SHANGHAI, T));
        assertEquals("重置卡明细暂未读取", TokensModel.cards(claude, SHANGHAI, T).notes.get(0));
    }
    @Test public void cardsWithoutCountOrDetailsStayUnknown() throws Exception {
        for (boolean emptyList : new boolean[] {false, true}) {
            org.json.JSONObject data = new org.json.JSONObject();
            if (emptyList) data.put("cards", new org.json.JSONArray());
            org.json.JSONObject account = codexTile().put("resetCredits", data);
            assertEquals(java.util.List.of("重置卡数量未提供"), TokensModel.cards(account, SHANGHAI, T).notes);
            assertTrue(TokensModel.cards(account, SHANGHAI, T).items.isEmpty());
            assertNull(TokensModel.cards(account, SHANGHAI, T).pending);
        }
    }

    @Test public void cardsWithInvalidCountsStayUnknown() throws Exception {
        for (Object count : new Object[] {JSONObjectNull(), "0", "invalid", true, -1, 0.5, 2147483648L,
                new java.math.BigDecimal("1.0000000000000000001"), new java.math.BigDecimal("-1e-400")}) {
            org.json.JSONObject account = codexTile().put("resetCredits", new org.json.JSONObject().put("available", count));
            assertEquals("count=" + count, java.util.List.of("重置卡数量未提供"), TokensModel.cards(account, SHANGHAI, T).notes);
        }
    }

    @Test public void cardsWithKnownCountsKeepZeroAndPositiveWording() throws Exception {
        org.json.JSONObject data = new org.json.JSONObject().put("available", 0);
        org.json.JSONObject account = codexTile().put("resetCredits", data);
        assertEquals(java.util.List.of("暂无可用卡片"), TokensModel.cards(account, SHANGHAI, T).notes);
        data.put("available", 2);
        assertEquals(java.util.List.of("共有 2 张，逐张明细暂未读取"), TokensModel.cards(account, SHANGHAI, T).notes);
    }

    @Test public void missingCardCountPreservesDetailsAndOwnerObservation() throws Exception {
        org.json.JSONObject account = codexTile();
        account.getJSONObject("resetCredits").remove("available");
        TokensModel.Cards cards = TokensModel.cards(account, SHANGHAI, T);
        assertEquals(1, cards.items.size());
        assertEquals("未使用", cards.items.get(0)[1]);
        assertNull(cards.pending);
        for (boolean keepDetails : new boolean[] {false, true}) {
            org.json.JSONObject owner = observedClaude("owner-confirmed");
            org.json.JSONObject data = owner.getJSONObject("reportedResetCredits");
            data.remove("available");
            if (!keepDetails) data.remove("cards");
            TokensModel.Cards observed = TokensModel.cards(owner, SHANGHAI, T);
            // An owner report without a count still reads as awaiting verification, never as web-verified.
            assertEquals(keepDetails ? java.util.List.of("你确认的重置卡待自动核验（10/15）") : java.util.List.of("你确认的重置卡待自动核验（10/15）", "重置卡数量未提供"), observed.notes);
            assertEquals(keepDetails ? 1 : 0, observed.items.size());
            assertNull(observed.pending);
        }
    }

    @Test public void identityPaceSectionsAndOrder() throws Exception {
        org.json.JSONObject today = new org.json.JSONObject().put("id", "today-cn").put("provider", "TodayAI").put("product", "today-cn").put("label", "TodayAI 中国版").put("status", "connected")
                .put("profile", new org.json.JSONObject().put("name", "手机尾号 5320")).put("monthlyCost", JSONObjectNull())
                .put("resetCredits", new org.json.JSONObject().put("available", 0).put("cards", new org.json.JSONArray()));
        assertEquals("手机尾号 5320", TokensModel.displayName(today));
        assertEquals("TodayAI", TokensModel.section(today));
        assertEquals("月付 —", TokensModel.monthly(today));
        assertEquals(java.util.List.of("暂无可用卡片"), TokensModel.cards(today, SHANGHAI, T).notes);
        assertEquals("Claude 身份待核实", TokensModel.displayName(new org.json.JSONObject().put("product", "claude").put("label", "Claude").put("status", "stale")));
        assertFalse("ChatGPT Dots stays off the grid", TokensModel.shownOnPage(new org.json.JSONObject().put("product", "chatgpt-dots").put("status", "connected")));
        assertFalse(TokensModel.shownOnPage(new org.json.JSONObject().put("product", "claude").put("status", "not_configured")));
        java.util.List<org.json.JSONObject> slots = new java.util.ArrayList<>(java.util.List.of(new org.json.JSONObject().put("id", "codex-10"), new org.json.JSONObject().put("id", "codex-2")));
        slots.sort(TokensModel.SLOT_ORDER); assertEquals("codex-2", slots.get(0).optString("id"));
        // A weekly window 6 days in with 60% left: behind schedule; with under a day to go and 20% or more left, 即将重置.
        org.json.JSONObject grok = new org.json.JSONObject().put("product", "grok").put("status", "connected").put("lastSuccessAt", iso(T))
                .put("windows", new org.json.JSONArray().put(window("weekly", "每周", 99, "default").put("startsAt", iso(T - 3 * 24 * H)).put("resetsAt", iso(T + 4 * 24 * H))));
        assertEquals("使用偏慢", TokensModel.pace(grok, T));
        grok.getJSONArray("windows").getJSONObject(0).put("startsAt", iso(T - 6 * 24 * H - 12 * H)).put("resetsAt", iso(T + 12 * H)).put("remainingPercent", 60);
        assertEquals("即将重置", TokensModel.pace(grok, T));
        assertNull("stale readings never get a pace", TokensModel.pace(grok.put("status", "stale"), T));
    }
    static Object JSONObjectNull() { return org.json.JSONObject.NULL; }
    @Test public void claudeBoardLineCountsDownTheWeeklyReset() throws Exception {
        long now = NOW; java.time.ZoneId zone = java.time.ZoneId.of("Asia/Shanghai");
        org.json.JSONObject claude = new org.json.JSONObject().put("product", "claude").put("windows", new org.json.JSONArray()
            .put(window("five_hour", "5 小时", 72, null).put("resetsAt", java.time.Instant.ofEpochMilli(now + 2 * H).toString()))
            .put(window("seven_day", "每周", 30, null).put("resetsAt", java.time.Instant.ofEpochMilli(now + 72 * H).toString())));
        assertEquals("5 小时额度 2 小时后重置 · 每周额度 3 天后重置", TokensModel.boardExtras(claude, true, now, zone));
        assertEquals("a stale reading still counts down", "5 小时额度 2 小时后重置 · 每周额度 3 天后重置", TokensModel.boardExtras(claude, false, now, zone));
        claude.getJSONArray("windows").getJSONObject(1).put("resetsAt", java.time.Instant.ofEpochMilli(now + 47 * H + 59 * 60_000L).toString());
        assertEquals("5 小时额度 2 小时后重置 · 每周额度 1 天 23 小时后重置", TokensModel.boardExtras(claude, true, now, zone));
        claude.getJSONArray("windows").getJSONObject(1).put("resetsAt", java.time.Instant.ofEpochMilli(now + 5 * H).toString());
        assertEquals("under a day, the usual countdown", "5 小时额度 2 小时后重置 · 每周额度 " + TokensModel.countdown(now + 5 * H, now), TokensModel.boardExtras(claude, true, now, zone));
        claude.getJSONArray("windows").getJSONObject(1).put("resetsAt", java.time.Instant.ofEpochMilli(now - 1).toString());
        assertEquals("a passed weekly reset says nothing", "5 小时额度 2 小时后重置", TokensModel.boardExtras(claude, true, now, zone));
        claude.getJSONArray("windows").getJSONObject(0).put("resetsAt", java.time.Instant.ofEpochMilli(now - 1).toString());
        assertEquals("a passed 5-hour window says it started over", "5 小时额度已重置", TokensModel.boardExtras(claude, false, now, zone));
        claude.getJSONArray("windows").getJSONObject(0).remove("resetsAt");
        assertNull("no reset times, no line", TokensModel.boardExtras(claude, true, now, zone));
    }
    /** Claude's reset cards seen on the official site or confirmed by the owner, as tokens.robby.wang shows them. */
    static org.json.JSONObject observedClaude(String provenance) throws Exception { return observedClaude(provenance, java.time.Instant.parse("2026-10-22T14:30:00Z").toEpochMilli()); }
    static org.json.JSONObject observedClaude(String provenance, long now) throws Exception {
        org.json.JSONObject card = "official-web".equals(provenance)
            ? new org.json.JSONObject().put("status", "available").put("expiresAt", "2026-10-22T16:00:00.000Z").put("grantedAt", JSONObjectNull()).put("resetType", "full").put("startsAt", "2026-09-22T16:00:00.000Z")
            : new org.json.JSONObject().put("status", "unknown").put("expiresAt", JSONObjectNull()).put("grantedAt", JSONObjectNull()).put("resetType", JSONObjectNull()).put("startsAt", JSONObjectNull());
        return new org.json.JSONObject().put("product", "claude").put("status", "connected").put("lastSuccessAt", java.time.Instant.ofEpochMilli(now).toString()).put("resetCredits", JSONObjectNull())
            .put("windows", new org.json.JSONArray()
                .put(window("five_hour", "5 小时", 72, null).put("resetsAt", java.time.Instant.ofEpochMilli(now + 2 * H).toString()))
                .put(window("seven_day", "每周", 30, null).put("resetsAt", java.time.Instant.ofEpochMilli(now + 72 * H).toString())))
            .put("reportedResetCredits", new org.json.JSONObject().put("available", 1).put("applicable", "official-web".equals(provenance) ? (Object) 1 : JSONObjectNull())
                .put("detailsAt", "official-web".equals(provenance) ? "2026-10-18T16:16:29.710Z" : "2026-10-15T08:10:35.238Z").put("provenance", provenance)
                .put("cards", new org.json.JSONArray().put(card)));
    }
    @Test public void claudeBoardLineAddsObservedResetCards() throws Exception {
        long now = java.time.Instant.parse("2026-10-22T14:30:00Z").toEpochMilli();
        org.json.JSONObject web = observedClaude("official-web"), owner = observedClaude("owner-confirmed");
        assertEquals("5 小时额度 2 小时后重置 · 每周额度 3 天后重置 · 重置卡 1 张（官网 10月19日核验） · 最近 10月23日到期", TokensModel.boardExtras(web, true, now, SHANGHAI));
        assertEquals("5 小时额度 2 小时后重置 · 每周额度 3 天后重置 · 重置卡 1 张（你 10月15日确认）", TokensModel.boardExtras(owner, true, now, SHANGHAI));
        assertEquals("an expired card says so", "5 小时额度已重置 · 每周额度 2 天 22 小时后重置 · 重置卡 1 张（官网 10月19日核验） · 最近一张已到期", TokensModel.boardExtras(web, true, now + 2 * H, SHANGHAI));
        web.getJSONArray("windows").getJSONObject(0).remove("resetsAt"); web.getJSONArray("windows").getJSONObject(1).remove("resetsAt");
        assertEquals("cards alone still make a line", "重置卡 1 张（官网 10月19日核验） · 最近 10月23日到期", TokensModel.boardExtras(web, true, now, SHANGHAI));
        // The provider's own cards always win and carry no note; other products never read an observation.
        owner.put("resetCredits", new org.json.JSONObject().put("available", 2).put("cards", new org.json.JSONArray()));
        assertEquals("5 小时额度 2 小时后重置 · 每周额度 3 天后重置 · 重置卡 2 张", TokensModel.boardExtras(owner, true, now, SHANGHAI));
        assertNull(TokensModel.cardData(observedClaude("official-web").put("product", "grok")));
        assertNull(TokensModel.observation(observedClaude("official-web").put("reportedResetCredits", new org.json.JSONObject().put("available", 1).put("provenance", "guess"))));
    }
    @Test public void claudeCardDetailsFollowTheWeb() throws Exception {
        long now = java.time.Instant.parse("2026-10-22T14:30:00Z").toEpochMilli();
        TokensModel.Cards web = TokensModel.cards(observedClaude("official-web"), SHANGHAI, now);
        assertEquals("an official-site reading days old is the last record", "重置卡明细（上次记录）", web.heading);
        assertEquals(java.util.List.of("官网核验：2026/10/19 00:16", "核验时可使用 1 张"), web.notes);
        assertArrayEquals(new String[] {"完整重置卡 1", "未使用", "2026/10/23 00:00 到期", "2026/09/23 00:00 起可用"}, web.items.get(0));
        assertNull(web.pending);
        long fresh = java.time.Instant.parse("2026-10-18T16:20:00Z").toEpochMilli();
        assertEquals("within five minutes of the reading it is current", "重置卡明细", TokensModel.cards(observedClaude("official-web", fresh), SHANGHAI, fresh).heading);
        TokensModel.Cards owner = TokensModel.cards(observedClaude("owner-confirmed"), SHANGHAI, now);
        assertEquals("重置卡明细", owner.heading);
        assertEquals(java.util.List.of("你确认有 1 张，待自动核验（10/15）"), owner.notes);
        assertArrayEquals(new String[] {"重置卡 1", "待确认", "到期时间未提供", "领取时间未提供"}, owner.items.get(0));
        assertNull("an owner's count is not a missing detail", owner.pending);
    }
    @org.junit.Test public void boardRefreshFollowsTheServerWithinBounds() throws Exception {
        org.junit.Assert.assertEquals(30_000L, TokensModel.refreshMs(new org.json.JSONObject().put("refreshAfterSeconds", 30)));
        org.junit.Assert.assertEquals(20_000L, TokensModel.refreshMs(new org.json.JSONObject().put("refreshAfterSeconds", 20)));
        org.junit.Assert.assertEquals(15_000L, TokensModel.refreshMs(new org.json.JSONObject().put("refreshAfterSeconds", 5)));
        org.junit.Assert.assertEquals(300_000L, TokensModel.refreshMs(new org.json.JSONObject().put("refreshAfterSeconds", 3600)));
        org.junit.Assert.assertEquals(30_000L, TokensModel.refreshMs(new org.json.JSONObject()));
        org.junit.Assert.assertEquals(30_000L, TokensModel.refreshMs(null));
        org.junit.Assert.assertEquals(30_000L, TokensModel.refreshMs(new org.json.JSONObject().put("refreshAfterSeconds", 0)));
    }

    @Test public void boardSmallLineStartsWithTheAccountEmail() throws Exception {
        org.json.JSONObject a = new org.json.JSONObject("{\"profile\":{\"email\":\" a@example.com \"}}");
        assertEquals("a@example.com", TokensModel.boardEmail(a));
        assertNull("no profile, no email", TokensModel.boardEmail(new org.json.JSONObject("{}")));
        assertNull(TokensModel.boardEmail(new org.json.JSONObject("{\"profile\":{\"email\":\"\"}}")));
        assertEquals("a@example.com · Points 120", TokensModel.boardSubline("a@example.com", "Points 120"));
        assertEquals("a@example.com", TokensModel.boardSubline("a@example.com", null));
        assertEquals("Points 120", TokensModel.boardSubline(null, "Points 120"));
        assertNull(TokensModel.boardSubline(null, null));
    }
}

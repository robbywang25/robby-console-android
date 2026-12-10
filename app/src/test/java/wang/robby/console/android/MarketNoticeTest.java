package wang.robby.console.android;

import static org.junit.Assert.*;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.time.ZoneId;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/** 行情波动提醒: the quote against the last N days' closes, once per move and direction. */
public final class MarketNoticeTest {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final long DAY = 86_400_000L, MIN = 60_000L;
    private static final long T0 = Instant.parse("2026-10-20T02:00:00Z").toEpochMilli(); // 10:00 on 10-20 in Shanghai
    /** Daily closes at 14:00Z (22:00 in Shanghai) for 10-13 … 10-19; the last price is the newest. */
    private static JSONObject market(double quote, double... closes) throws Exception {
        JSONArray points = new JSONArray();
        for (int i = 0; i < closes.length; i++) points.put(new JSONObject().put("timestamp", Instant.parse("2026-10-19T14:00:00Z").minusMillis((closes.length - 1 - i) * DAY).toString()).put("price", closes[i]));
        JSONObject series = new JSONObject().put("symbol", "COIN-A").put("label", "合成币 A").put("currency", "USD").put("points", points);
        JSONArray watch = new JSONArray(); if (quote > 0) watch.put(new JSONObject().put("symbol", "COIN-A").put("label", "合成币 A").put("price", quote).put("currency", "USD"));
        return new JSONObject().put("watchlist", watch).put("history", new JSONObject().put("periodDays", 7).put("staleSymbols", new JSONArray()).put("unavailableSymbols", new JSONArray()).put("series", new JSONArray().put(series)));
    }
    private static Notices.Settings on(int days, int line) { return new Notices.Settings(Set.of(Notices.MARKET), 30, 10, 50, days, line); }

    @Test public void aRiseFromTheWindowLowNotifiesOnce() throws Exception {
        Notices.State st = new Notices.State(null); Notices.Settings s = on(3, 5);
        List<Notices.Notice> n = Notices.market(market(106, 90, 95, 99, 103, 100, 101, 104), st, s, T0, ZONE);
        assertEquals(1, n.size());
        assertEquals(Notices.MARKET, n.get(0).kind);
        assertEquals("market", n.get(0).open);
        assertEquals("合成币 A 3 天内上涨 6.0%", n.get(0).title);
        assertEquals("从 3 天内低点 100 涨到 106 USD，超过你设的 5% 提醒线。", n.get(0).text);
        assertTrue("the same move is not repeated", Notices.market(market(106.5, 90, 95, 99, 103, 100, 101, 104), st, s, T0 + 10 * MIN, ZONE).isEmpty());
        // Another full line on top notifies again; easing below half the line re-arms the direction.
        assertEquals("合成币 A 3 天内上涨 11.0%", Notices.market(market(111, 90, 95, 99, 103, 100, 101, 104), st, s, T0 + 20 * MIN, ZONE).get(0).title);
        assertTrue(Notices.market(market(102, 90, 95, 99, 103, 100, 101, 104), st, s, T0 + 30 * MIN, ZONE).isEmpty());
        assertEquals(1, Notices.market(market(105, 90, 95, 99, 103, 100, 101, 104), st, s, T0 + 40 * MIN, ZONE).size());
    }

    @Test public void aFallFromTheWindowHighNotifies() throws Exception {
        List<Notices.Notice> n = Notices.market(market(100, 100, 100, 100, 100, 110, 104, 102), new Notices.State(null), on(3, 5), T0, ZONE);
        assertEquals(1, n.size());
        assertEquals("合成币 A 3 天内下跌 9.1%", n.get(0).title);
        assertEquals("从 3 天内高点 110 跌到 100 USD，超过你设的 5% 提醒线。", n.get(0).text);
    }

    @Test public void theRangeDecidesWhichClosesCount() throws Exception {
        // The 90 close is on 10-16: outside 3 days, inside 7.
        JSONObject m = market(97, 100, 100, 100, 90, 96, 96, 96);
        assertTrue(Notices.market(m, new Notices.State(null), on(3, 5), T0, ZONE).isEmpty());
        assertEquals("合成币 A 7 天内上涨 7.8%", Notices.market(m, new Notices.State(null), on(7, 5), T0, ZONE).get(0).title);
        // One day back is yesterday's close against the quote now.
        assertEquals("合成币 A 1 天内下跌 3.1%", Notices.market(m.put("watchlist", new JSONArray().put(new JSONObject().put("symbol", "COIN-A").put("label", "合成币 A").put("price", 93))), new Notices.State(null), on(1, 3), T0, ZONE).get(0).title);
    }

    @Test public void bothWaysSayTheLargerOnceAndMarkBoth() throws Exception {
        Notices.State st = new Notices.State(null);
        List<Notices.Notice> n = Notices.market(market(110, 100, 100, 100, 100, 100, 120, 115), st, on(3, 5), T0, ZONE);
        assertEquals(1, n.size());
        assertEquals("合成币 A 3 天内上涨 10.0%", n.get(0).title);
        assertTrue("the fall is not said a read later", Notices.market(market(110, 100, 100, 100, 100, 100, 120, 115), st, on(3, 5), T0 + 10 * MIN, ZONE).isEmpty());
    }

    @Test public void offAndUnavailableStayQuiet() throws Exception {
        assertTrue(Notices.market(market(120, 100, 100, 100), new Notices.State(null), new Notices.Settings(Set.of(Notices.SITES), 30, 10), T0, ZONE).isEmpty());
        assertTrue(Notices.market(new JSONObject(), new Notices.State(null), new Notices.Settings(Set.of(Notices.SITES), 30, 10), T0, ZONE).isEmpty());
        JSONObject gone = market(120, 100, 100, 100); gone.getJSONObject("history").put("unavailableSymbols", new JSONArray().put("COIN-A"));
        assertTrue(Notices.market(gone, new Notices.State(null), on(3, 5), T0, ZONE).isEmpty());
        // Without a quote the newest close stands for now.
        assertEquals("合成币 A 3 天内上涨 8.0%", Notices.market(market(0, 100, 100, 100, 100, 100, 100, 108), new Notices.State(null), on(3, 5), T0, ZONE).get(0).title);
    }

    @Test public void invalidResponseShapesFailWithoutChangingRememberedMoves() throws Exception {
        for (JSONObject invalid : invalidMarkets()) {
            Notices.State state = new Notices.State(new JSONObject("{\"market\":{\"COIN-A\":{\"up\":6,\"seenAt\":1}}}"));
            String before = state.json.toString();
            assertThrows("missing or non-array history.series must fail: " + invalid, IllegalArgumentException.class,
                () -> Notices.market(invalid, state, on(3, 5), T0, ZONE));
            assertEquals(before, state.json.toString());
        }
    }

    @Test public void invalidReadsStayFailedAndRetryDespiteOtherSuccessfulReads() throws Exception {
        for (JSONObject invalid : invalidMarkets()) {
            for (boolean primed : new boolean[]{false, true}) {
                MemoryPreferences p = new MemoryPreferences();
                p.values.put("on", Set.of(Notices.MARKET, Notices.SITES));
                p.values.put("primed", primed);
                long previous = T0 - NoticeCenter.MARKET_EVERY;
                p.values.put("marketReadAt", previous);
                List<String> reads = new ArrayList<>();
                NoticeCenter.Reader reader = route -> {
                    reads.add(route);
                    return route.equals("market") ? invalid : new JSONObject().put("status", new JSONObject().put("sites", new JSONArray()));
                };
                NoticeCenter.check(p.context(), reader, T0);
                assertEquals("invalid market must remain a visible failure even after overview succeeds", "行情数据读取失败", p.values.get("lastError"));
                assertEquals("failed reads cannot postpone retries", previous, p.values.get("marketReadAt"));
                assertEquals("a failed first read cannot prime notifications", primed, p.values.get("primed"));
                assertEquals(T0, p.values.get("lastCheckAt"));
                NoticeCenter.check(p.context(), reader, T0 + MIN);
                assertEquals(List.of("overview", "market", "overview", "market"), reads);
                assertEquals(previous, p.values.get("marketReadAt"));
                assertEquals("行情数据读取失败", p.values.get("lastError"));
            }
        }
    }

    @Test public void validEmptySeriesSucceedsAndStartsTheNormalThrottle() throws Exception {
        MemoryPreferences p = new MemoryPreferences(); p.values.put("on", Set.of(Notices.MARKET));
        p.values.put("lastError", "行情数据读取失败");
        List<String> reads = new ArrayList<>();
        NoticeCenter.Reader reader = route -> {
            reads.add(route);
            return new JSONObject().put("history", new JSONObject().put("series", new JSONArray()));
        };
        NoticeCenter.check(p.context(), reader, T0);
        assertEquals(T0, p.values.get("marketReadAt"));
        assertEquals(true, p.values.get("primed"));
        assertFalse(p.values.containsKey("lastError"));
        NoticeCenter.check(p.context(), reader, T0 + NoticeCenter.MARKET_EVERY - 1);
        assertEquals(List.of("market"), reads);
        NoticeCenter.check(p.context(), reader, T0 + NoticeCenter.MARKET_EVERY);
        assertEquals(List.of("market", "market"), reads);
    }

    private static List<JSONObject> invalidMarkets() throws Exception {
        List<JSONObject> out = new ArrayList<>();
        // An empty watchlist alone is not evidence that an omitted history means a successful empty read.
        out.add(new JSONObject().put("watchlist", new JSONArray()));
        out.add(null);
        for (Object history : new Object[]{JSONObject.NULL, "bad", new JSONArray(), new JSONObject()})
            out.add(new JSONObject().put("history", history));
        for (Object series : new Object[]{JSONObject.NULL, "bad", new JSONObject(), 0})
            out.add(new JSONObject().put("history", new JSONObject().put("series", series)));
        return out;
    }

    /** Exercise the production check loop using memory only, with separate widget preferences. */
    private static final class MemoryPreferences {
        final Map<String, Object> values = new HashMap<>();
        private SharedPreferences preferences(Map<String, Object> store) {
            return (SharedPreferences) Proxy.newProxyInstance(SharedPreferences.class.getClassLoader(), new Class<?>[]{SharedPreferences.class}, (proxy, method, args) -> {
                if (method.getName().equals("edit")) {
                    Map<String, Object> pending = new HashMap<>(); Set<String> removed = new HashSet<>();
                    return Proxy.newProxyInstance(SharedPreferences.Editor.class.getClassLoader(), new Class<?>[]{SharedPreferences.Editor.class}, (editor, edit, data) -> {
                        switch (edit.getName()) {
                            case "putString", "putLong", "putBoolean" -> pending.put((String) data[0], data[1]);
                            case "remove" -> removed.add((String) data[0]);
                            case "apply", "commit" -> { for (String key : removed) store.remove(key); store.putAll(pending); return edit.getName().equals("commit") ? true : null; }
                            default -> throw new AssertionError(edit.getName());
                        }
                        return editor;
                    });
                }
                return switch (method.getName()) {
                    case "getString", "getStringSet", "getInt", "getLong", "getBoolean" -> store.getOrDefault(args[0], args[1]);
                    default -> throw new AssertionError(method.getName());
                };
            });
        }
        Context context() {
            SharedPreferences notices = preferences(values), widgets = preferences(new HashMap<>());
            return new ContextWrapper(null) {
                @Override public Context getApplicationContext() { return this; }
                @Override public SharedPreferences getSharedPreferences(String name, int mode) { return name.equals("god-notices") ? notices : widgets; }
            };
        }
    }

    @Test public void stateKeepsOnlySymbolsAndNumbers() throws Exception {
        Notices.State st = new Notices.State(null);
        Notices.market(market(106, 100, 100, 100, 100, 100, 100, 100), st, on(3, 5), T0, ZONE);
        JSONObject e = st.json.getJSONObject("market").getJSONObject("COIN-A");
        assertEquals(Set.of("seenAt", "up"), keys(e));
        assertFalse(st.json.toString().contains("合成币"));
        // Two weeks unseen and the entry goes.
        Notices.market(new JSONObject().put("history", new JSONObject().put("series", new JSONArray())), st, on(3, 5), T0 + 15 * DAY, ZONE);
        assertFalse(st.json.getJSONObject("market").has("COIN-A"));
    }

    @Test public void choicesAndWording() {
        assertEquals(3, Notices.choice(9, Notices.MARKET_DAY_CHOICES, Notices.MARKET_DAYS_DEFAULT));
        assertEquals(7, Notices.choice(7, Notices.MARKET_DAY_CHOICES, Notices.MARKET_DAYS_DEFAULT));
        assertEquals(5, Notices.choice(4, Notices.MARKET_LINE_CHOICES, Notices.MARKET_LINE_DEFAULT));
        assertEquals("84,830.46", Notices.money(84830.456));
        assertEquals("0.0123", Notices.money(0.012345));
        assertEquals("行情波动提醒", Notices.label(Notices.MARKET));
        assertEquals("任一关注资产 3 天内涨跌超过 5% 时提醒", Notices.detail(Notices.MARKET, on(3, 5)));
        assertTrue(Notices.KINDS.contains(Notices.MARKET));
        assertFalse(Notices.QUOTA_KINDS.contains(Notices.MARKET));
        assertFalse(Notices.QUOTA_KINDS.contains(Notices.SITES));
    }
    private static Set<String> keys(JSONObject o) { Set<String> out = new HashSet<>(); for (Iterator<String> it = o.keys(); it.hasNext(); ) out.add(it.next()); return out; }
}

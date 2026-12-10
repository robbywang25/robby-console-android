package wang.robby.console.android;

import static org.junit.Assert.*;
import org.junit.Test;
import java.util.*;

/** 常用 weighs how often and how lately each page was opened, and fills gaps with the old defaults. */
public final class FeatureUsageTest {
    private static final long NOW = 1_800_000_000_000L, DAY = 86_400_000L;
    private static Map<String, FeatureUsage.Entry> open(Map<String, FeatureUsage.Entry> m, String id, long at, int times) { for (int i = 0; i < times; i++) m = FeatureUsage.record(m, id, at); return m; }
    @Test public void frequentAndRecentBothCount() {
        Map<String, FeatureUsage.Entry> m = new LinkedHashMap<>();
        m = open(m, "okx", NOW - 30 * DAY, 20);       // a habit a month ago: 20 / 2^(30/7) ≈ 1.04
        m = open(m, "tokens", NOW - DAY, 3);          // three opens yesterday ≈ 2.71
        m = open(m, "tibo", NOW, 1);                  // once just now = 1
        m = open(m, "market", NOW - 2 * DAY, 6);      // six opens two days ago ≈ 4.9
        assertEquals(List.of("market", "tokens", "okx", "tibo"), FeatureUsage.top(m, NOW, 4, id -> true));
    }
    @Test public void emptyOrUnknownFallsBackToTheDefaults() {
        assertEquals(FeatureUsage.DEFAULT, FeatureUsage.top(new LinkedHashMap<>(), NOW, 4, id -> true));
        Map<String, FeatureUsage.Entry> m = open(new LinkedHashMap<>(), "removed-feature", NOW, 5);
        m = open(m, "clipboard", NOW, 2);
        assertEquals("unknown ids are skipped and defaults fill without repeats", List.of("clipboard", "travel-ledger", "openai", "domains"), FeatureUsage.top(m, NOW, 4, id -> !id.equals("removed-feature")));
    }
    @Test public void storageRoundTripsAndStaysBounded() {
        Map<String, FeatureUsage.Entry> m = new LinkedHashMap<>();
        for (int i = 0; i < 60; i++) m = FeatureUsage.record(m, "f" + i, NOW + i);
        assertEquals(FeatureUsage.KEEP, m.size()); assertFalse("the weakest are dropped first", m.containsKey("f0"));
        Map<String, FeatureUsage.Entry> back = FeatureUsage.parse(FeatureUsage.serialize(m));
        assertEquals(m.keySet(), back.keySet()); assertEquals(m.get("f59").last, back.get("f59").last);
        assertTrue(FeatureUsage.parse("bad|x|y\nUPPER|1|2\nok|1.5|" + NOW).containsKey("ok"));
        assertEquals(1, FeatureUsage.parse("bad|x|y\nUPPER|1|2\nok|1.5|" + NOW).size());
    }
    @Test public void parseKeepsOnlyTheFirstFortyValidUniqueRecords() {
        StringBuilder saved = new StringBuilder("bad|x|y\nUPPER|1|2\n");
        saved.append("f0|1|").append(NOW).append('\n');
        saved.append("f0|2|").append(NOW + 1).append('\n');
        for (int i = 1; i < FeatureUsage.KEEP + 20; i++) saved.append('f').append(i).append("|1|").append(NOW + i).append('\n');

        Map<String, FeatureUsage.Entry> parsed = FeatureUsage.parse(saved.toString());
        assertEquals(FeatureUsage.KEEP, parsed.size());
        for (int i = 0; i < FeatureUsage.KEEP; i++) assertTrue(parsed.containsKey("f" + i));
        assertEquals(2, parsed.get("f0").score, 0);
        assertEquals(NOW + 1, parsed.get("f0").last);
        assertFalse(parsed.containsKey("f40"));
    }
    @Test public void parseRejectsOversizedRepeatedRecordsBeforeSplitting() {
        String row = "tokens|1|" + NOW + "\n";
        assertTrue(FeatureUsage.parse(row.repeat(10_000)).isEmpty());
    }
    @Test public void parseRejectsAnOversizedSingleLineEvenWithValidHistory() {
        assertTrue(FeatureUsage.parse("tokens|1|" + NOW + "\n" + "x".repeat(100_000)).isEmpty());
    }
    @Test public void parseAcceptsTheInputLimitAndRejectsOneCharacterMore() {
        String row = "tokens|1|" + NOW + "\n";
        String atLimit = row + "\n".repeat(8 * 1024 - row.length());
        assertTrue(FeatureUsage.parse(atLimit).containsKey("tokens"));
        assertTrue(FeatureUsage.parse(atLimit + "\n").isEmpty());
    }
    @Test public void fortyFullWidthRecordsRoundTripWithoutLosingValuesOrOrder() {
        Map<String, FeatureUsage.Entry> usage = new LinkedHashMap<>();
        for (int i = 0; i < FeatureUsage.KEEP; i++) {
            String id = "f".repeat(38) + String.format(Locale.ROOT, "%02d", i);
            usage.put(id, new FeatureUsage.Entry(999_999.9999 - i, Long.MAX_VALUE - i));
        }
        Map<String, FeatureUsage.Entry> parsed = FeatureUsage.parse(FeatureUsage.serialize(usage));
        assertEquals(new ArrayList<>(usage.keySet()), new ArrayList<>(parsed.keySet()));
        for (String id : usage.keySet()) {
            assertEquals(usage.get(id).score, parsed.get(id).score, 0.00001);
            assertEquals(usage.get(id).last, parsed.get(id).last);
        }
    }
    @Test public void recentPutsTheLastOpenedFirstAndKeepsTheRestInOrder() {
        Map<String, FeatureUsage.Entry> m = new LinkedHashMap<>();
        m = open(m, "okx", NOW - 30 * DAY, 20);   // often, but long ago
        m = open(m, "tibo", NOW, 1);              // once, just now
        m = open(m, "market", NOW - DAY, 1);
        assertEquals(List.of("tibo", "market", "okx", "observer", "openai"),
            FeatureUsage.recent(m, List.of("observer", "market", "okx", "openai", "tibo")));
        assertEquals("nothing opened: catalog order", List.of("a", "b"), FeatureUsage.recent(new LinkedHashMap<>(), List.of("a", "b")));
    }
    @Test public void sectionsFollowTheirLatestOpen() {
        Map<String, List<String>> sections = new LinkedHashMap<>();
        sections.put("洞察", List.of("market", "okx")); sections.put("资产", List.of("domains")); sections.put("工具", List.of("mindball", "clipboard"));
        Map<String, FeatureUsage.Entry> m = new LinkedHashMap<>();
        m = open(m, "okx", NOW - 30 * DAY, 20);   // a habit, but long ago
        m = open(m, "mindball", NOW, 1);          // once, just now
        assertEquals(List.of("工具", "洞察", "资产"), FeatureUsage.recentSections(m, sections));
        assertEquals("nothing opened: catalog order", List.of("洞察", "资产", "工具"), FeatureUsage.recentSections(new LinkedHashMap<>(), sections));
        m = open(m, "domains", NOW + 1, 1);
        assertEquals(List.of("资产", "工具", "洞察"), FeatureUsage.recentSections(m, sections));
    }
}

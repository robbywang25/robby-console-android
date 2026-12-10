package wang.robby.console.android;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

/** Real disk and processing loop, synthetic request results only; no keys, account sync or provider calls. */
public final class MindBallPipelineTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    private final Map<String, String> preferences = new HashMap<>();
    private final SharedPreferences.Editor editor = (SharedPreferences.Editor) Proxy.newProxyInstance(
        SharedPreferences.Editor.class.getClassLoader(), new Class<?>[] {SharedPreferences.Editor.class}, (proxy, method, args) -> {
            if (method.getName().equals("putString")) preferences.put((String) args[0], (String) args[1]);
            return method.getReturnType() == SharedPreferences.Editor.class ? proxy : null;
        });
    private final SharedPreferences prefs = (SharedPreferences) Proxy.newProxyInstance(
        SharedPreferences.class.getClassLoader(), new Class<?>[] {SharedPreferences.class}, (proxy, method, args) -> {
            if (method.getName().equals("edit")) return editor;
            if (method.getName().equals("getString")) return preferences.getOrDefault(args[0], (String) args[1]);
            throw new AssertionError("Unexpected preference operation: " + method.getName());
        });
    private Context context() {
        return new ContextWrapper(null) {
            @Override public File getNoBackupFilesDir() { return temp.getRoot(); }
            @Override public Context getApplicationContext() { return this; }
            @Override public SharedPreferences getSharedPreferences(String name, int mode) { return prefs; }
        };
    }
    private static int round() throws Exception { Field f = MindBall.class.getDeclaredField("epoch"); f.setAccessible(true); return f.getInt(null); }
    private static long at(String day, int hour) { return LocalDate.parse(day).atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(); }
    private static String ago(int days) { return LocalDate.parse(MindBall.today()).minusDays(days).toString(); }
    private static void append(Context c, String day, int hour, String text) throws Exception {
        MindBall.append(c, round(), day, at(day, hour), at(day, hour) + 600_000, text);
    }
    private static File dayFile(Context c, String day) { return new File(MindBall.dir(c), day + ".json"); }
    private static File audio(Context c, String day, int hour) throws Exception {
        File f = MindBall.segmentFile(c, at(day, hour), at(day, hour) + 600_000);
        Files.write(f.toPath(), new byte[] {1, 2, 3}); return f;
    }
    private static class Requests implements MindBall.Requests {
        final List<String> days = new ArrayList<>(), inputs = new ArrayList<>();
        final List<File> transcriptions = new ArrayList<>();
        @Override public String key(String name) { return "synthetic-key"; }
        @Override public String transcribe(File file, String key) throws IOException, JSONException { transcriptions.add(file); return "synthetic retry"; }
        @Override public JSONObject summarize(String day, JSONArray segments, String key) throws IOException, JSONException {
            days.add(day); String input = MindBall.transcript(day, segments, ZoneId.systemDefault()); inputs.add(input);
            return new JSONObject().put("items", new JSONArray()).put("summary", input);
        }
    }
    @Test public void lateEarlierAndEqualEndSegmentsReachSummaryAndRetryDoesNotDuplicate() throws Exception {
        Context c = context(); String day = MindBall.today(); Requests requests = new Requests();
        append(c, day, 12, "synthetic first");
        MindBall.processLocal(c, true, round(), requests);
        append(c, day, 9, "synthetic late earlier");
        // Same end time, distinct recorded interval: this is new content, not a retry.
        MindBall.append(c, round(), day, at(day, 12) + 1000, at(day, 12) + 600_000, "synthetic equal end");
        File retry = audio(c, day, 12);
        MindBall.processLocal(c, true, round(), requests);
        assertFalse(retry.exists());
        JSONObject saved = MindBall.day(c, day);
        assertEquals(3, saved.getJSONArray("segments").length());
        assertTrue(requests.inputs.get(1).contains("synthetic late earlier"));
        assertTrue(requests.inputs.get(1).contains("synthetic equal end"));
        assertFalse(requests.inputs.get(1).contains("synthetic retry"));
        assertEquals(0, MindBall.pendingSummarySegments(saved));
        MindBall.processLocal(c, true, round(), requests);
        assertEquals("no new input is idempotent even on force", 2, requests.days.size());
    }
    @Test public void failedOldDayRemainsInRetryScopeBeyondTheNewestThreeDays() throws Exception {
        Context c = context(); String oldest = ago(7);
        for (int i : new int[] {0, 1, 2, 3, 7}) append(c, ago(i), 12, "synthetic day " + i);
        Requests unavailable = new Requests() {
            @Override public JSONObject summarize(String day, JSONArray segments, String key) throws IOException, JSONException {
                if (day.equals(oldest)) throw new MindBall.HttpError(503);
                return super.summarize(day, segments, key);
            }
        };
        MindBall.processLocal(c, true, round(), unavailable);
        assertEquals(1, MindBall.pendingSummarySegments(MindBall.day(c, oldest)));
        assertTrue(MindBall.lastError(c).contains("HTTP 503"));
        Requests recovered = new Requests();
        MindBall.processLocal(c, false, round(), recovered);
        assertEquals(List.of(oldest), recovered.days);
        assertEquals(0, MindBall.pendingSummarySegments(MindBall.day(c, oldest)));
    }
    @Test public void corruptDayKeepsBytesAndAudioAndShowsReadFailure() throws Exception {
        Context c = context(); String day = MindBall.today(); String broken = "{\"segments\":[";
        Files.write(dayFile(c, day).toPath(), broken.getBytes(StandardCharsets.UTF_8));
        File pending = audio(c, day, 12); Requests requests = new Requests();
        MindBall.processLocal(c, true, round(), requests);
        assertTrue("failed persistence must keep the recording", pending.exists());
        assertTrue("do not upload audio for an unreadable day", requests.transcriptions.isEmpty());
        assertTrue(requests.days.isEmpty());
        assertEquals(broken, new String(Files.readAllBytes(dayFile(c, day).toPath()), StandardCharsets.UTF_8));
        assertTrue(MindBall.lastError(c).contains("已保留原文件"));
        assertEquals("本机记录无法读写，已保留原文件", MindBall.readError(MindBall.day(c, day)));
        assertEquals("本机记录无法读写，已保留原文件", MindBall.status(c));
    }
    @Test public void corruptOldDayCannotBlockHealthyAudioOrRepeatPaidRequests() throws Exception {
        Context c = context(); String brokenDay = ago(1), today = MindBall.today();
        byte[] original = "{\"segments\":[".getBytes(StandardCharsets.UTF_8);
        Files.write(dayFile(c, brokenDay).toPath(), original);
        File oldFirst = audio(c, brokenDay, 12), oldSecond = audio(c, brokenDay, 13), healthy = audio(c, today, 1);
        Requests requests = new Requests();
        for (int i = 0; i < 2; i++) MindBall.processLocal(c, true, round(), requests);
        assertEquals(List.of(healthy), requests.transcriptions);
        assertEquals(List.of(today), requests.days);
        assertTrue(oldFirst.exists()); assertTrue(oldSecond.exists()); assertFalse(healthy.exists());
        assertEquals(1, MindBall.day(c, today).getJSONArray("segments").length());
        assertEquals(0, MindBall.pendingSummarySegments(MindBall.day(c, today)));
        assertArrayEquals(original, Files.readAllBytes(dayFile(c, brokenDay).toPath()));
        assertTrue("later success must not erase the failing date", MindBall.lastError(c).contains(brokenDay));
    }
    @Test public void unwritableNewDaySkipsUploadAndRecoversAfterStorageIsFixed() throws Exception {
        Context c = context(); String brokenDay = ago(1), today = MindBall.today();
        File blocker = new File(MindBall.dir(c), brokenDay + ".json.tmp"); assertTrue(blocker.mkdir());
        File old = audio(c, brokenDay, 12), healthy = audio(c, today, 1);
        Requests requests = new Requests();
        for (int i = 0; i < 2; i++) MindBall.processLocal(c, true, round(), requests);
        assertEquals(List.of(healthy), requests.transcriptions); assertEquals(List.of(today), requests.days);
        assertTrue(old.exists()); assertFalse(dayFile(c, brokenDay).exists());
        assertTrue("preflight must not remove a staging-path obstruction", blocker.isDirectory());
        assertTrue(blocker.delete()); MindBall.processLocal(c, true, round(), requests);
        assertEquals(List.of(healthy, old), requests.transcriptions);
        assertEquals(List.of(today, brokenDay), requests.days);
        assertFalse(old.exists()); assertEquals("", MindBall.lastError(c));
    }
    @Test public void dayCorruptedWhileTranscribingIsIsolatedAndNotUploadedAgain() throws Exception {
        Context c = context(); String brokenDay = ago(1), today = MindBall.today();
        File old = audio(c, brokenDay, 12), laterSameDay = audio(c, brokenDay, 13), healthy = audio(c, today, 1);
        byte[] broken = "{\"segments\":7}".getBytes(StandardCharsets.UTF_8);
        Requests requests = new Requests() {
            @Override public String transcribe(File file, String key) throws IOException, JSONException {
                if (file.equals(old)) Files.write(dayFile(c, brokenDay).toPath(), broken);
                return super.transcribe(file, key);
            }
        };
        for (int i = 0; i < 2; i++) MindBall.processLocal(c, true, round(), requests);
        assertEquals(List.of(old, healthy), requests.transcriptions);
        assertEquals(List.of(today), requests.days);
        assertTrue(old.exists()); assertTrue(laterSameDay.exists()); assertFalse(healthy.exists());
        assertArrayEquals(broken, Files.readAllBytes(dayFile(c, brokenDay).toPath()));
    }
    @Test public void unwritableSummaryDaySkipsModelAndAllowsHistoryToFinish() throws Exception {
        Context c = context(); String today = MindBall.today(), historical = ago(7);
        append(c, today, 12, "synthetic blocked"); append(c, historical, 12, "synthetic history");
        byte[] original = Files.readAllBytes(dayFile(c, today).toPath());
        File blocker = new File(MindBall.dir(c), today + ".json.tmp"); assertTrue(blocker.mkdir());
        Requests requests = new Requests();
        for (int i = 0; i < 2; i++) MindBall.processLocal(c, true, round(), requests);
        assertEquals(List.of(historical), requests.days);
        assertArrayEquals(original, Files.readAllBytes(dayFile(c, today).toPath()));
        assertEquals(1, MindBall.pendingSummarySegments(MindBall.day(c, today)));
        assertEquals(0, MindBall.pendingSummarySegments(MindBall.day(c, historical)));
        assertTrue(MindBall.lastError(c).contains(today));
        assertTrue(blocker.delete()); MindBall.processLocal(c, true, round(), requests);
        assertEquals(List.of(historical, today), requests.days);
        assertEquals("", MindBall.lastError(c));
    }
    @Test public void summaryCommitStorageFailureIsIsolatedAndPreflightStopsTheNextRequest() throws Exception {
        for (boolean corruptDuringRequest : new boolean[] {false, true}) {
            Context c = context(); MindBall.clearAll(c); String today = MindBall.today(), historical = ago(7);
            append(c, today, 12, "synthetic blocked"); append(c, historical, 12, "synthetic history");
            byte[] original = Files.readAllBytes(dayFile(c, today).toPath());
            byte[] broken = "{\"timeline\":7}".getBytes(StandardCharsets.UTF_8);
            Requests requests = new Requests() {
                @Override public JSONObject summarize(String d, JSONArray segments, String key) throws IOException, JSONException {
                    if (d.equals(today)) {
                        assertArrayEquals("preflight never rewrites the source day", original, Files.readAllBytes(dayFile(c, today).toPath()));
                        if (corruptDuringRequest) Files.write(dayFile(c, today).toPath(), broken);
                        else {
                            File blocker = new File(MindBall.dir(c), today + ".json.tmp");
                            if (!blocker.exists()) assertTrue(blocker.mkdir());
                        }
                    }
                    return super.summarize(d, segments, key);
                }
            };
            for (int i = 0; i < 2; i++) MindBall.processLocal(c, true, round(), requests);
            assertEquals(List.of(today, historical), requests.days);
            assertArrayEquals(corruptDuringRequest ? broken : original, Files.readAllBytes(dayFile(c, today).toPath()));
            assertEquals(0, MindBall.pendingSummarySegments(MindBall.day(c, historical)));
            assertTrue(MindBall.lastError(c).contains(today));
            // Clear the synthetic staging blocker so the next case starts with clean storage.
            File blocker = new File(MindBall.dir(c), today + ".json.tmp"); if (blocker.exists()) assertTrue(blocker.delete());
            assertEquals(0, MindBall.dir(c).listFiles((dir, name) -> name.endsWith(".probe")).length);
        }
    }
    @Test public void oldCorruptRetainedDayHasDatedErrorAndRemainsSelectable() throws Exception {
        Context c = context(); String today = MindBall.today(), brokenDay = ago(20);
        for (int i = 1; i < MindBall.KEEP_DAYS; i++) append(c, ago(i), 12, "synthetic day " + i);
        Files.write(dayFile(c, brokenDay).toPath(), "{".getBytes(StandardCharsets.UTF_8));
        Requests requests = new Requests(); MindBall.processLocal(c, true, round(), requests);
        assertEquals(brokenDay + "：本机记录无法读写，已保留原文件", MindBall.lastError(c));
        assertFalse(requests.days.contains(brokenDay)); assertEquals(MindBall.KEEP_DAYS - 2, requests.days.size());
        List<String> selectable = MindBallPage.recordDays(MindBall.days(c), today);
        assertEquals(MindBall.KEEP_DAYS, selectable.size()); assertEquals(today, selectable.get(0));
        assertEquals(ago(29), selectable.get(selectable.size() - 1)); assertTrue(selectable.indexOf(brokenDay) >= 14);
        assertFalse(MindBall.readError(MindBall.day(c, brokenDay)).isEmpty());
    }
    @Test public void interruptedPreflightCopiesAreRemovedWithoutTouchingDayRecords() throws Exception {
        Context c = context(); String today = MindBall.today(); append(c, today, 12, "synthetic retained record");
        byte[] original = Files.readAllBytes(dayFile(c, today).toPath());
        File currentProbe = new File(MindBall.dir(c), today + "-12345.probe"), expiredProbe = new File(MindBall.dir(c), ago(31) + "-67890.probe");
        Files.write(currentProbe.toPath(), original); Files.write(expiredProbe.toPath(), original);
        MindBall.purge(c);
        assertFalse(currentProbe.exists()); assertFalse(expiredProbe.exists());
        assertArrayEquals(original, Files.readAllBytes(dayFile(c, today).toPath()));
    }
    @Test public void sharedProviderFailuresStillStopRequestsToOtherDates() throws Exception {
        Context c = context(); File old = audio(c, ago(1), 12), healthy = audio(c, MindBall.today(), 1);
        Requests unavailable = new Requests() {
            @Override public String transcribe(File file, String key) throws IOException, JSONException {
                super.transcribe(file, key); throw new MindBall.HttpError(401);
            }
        };
        MindBall.processLocal(c, true, round(), unavailable);
        assertEquals(List.of(old), unavailable.transcriptions); assertTrue(old.exists()); assertTrue(healthy.exists());
        append(c, MindBall.today(), 12, "synthetic today"); append(c, ago(7), 12, "synthetic history");
        Requests noSummaryCredit = new Requests() {
            @Override public String key(String name) { return name.equals(MindBall.KEY_ASR) ? null : super.key(name); }
            @Override public JSONObject summarize(String d, JSONArray segments, String key) throws IOException, JSONException {
                super.summarize(d, segments, key); throw new MindBall.HttpError(402);
            }
        };
        MindBall.processLocal(c, true, round(), noSummaryCredit);
        assertEquals(List.of(MindBall.today()), noSummaryCredit.days);
        assertEquals(1, MindBall.pendingSummarySegments(MindBall.day(c, ago(7))));
    }
    @Test public void clearingDuringTranscriptionOrSummaryRejectsLateResponse() throws Exception {
        Context c = context(); String day = MindBall.today();
        for (boolean duringTranscription : new boolean[] {true, false}) {
            MindBall.clearAll(c); preferences.clear(); preferences.put("lastError", "synthetic current status");
            if (duringTranscription) audio(c, day, 12); else append(c, day, 12, "synthetic before clear");
            Requests late = new Requests() {
                @Override public String transcribe(File f, String key) throws IOException, JSONException {
                    MindBall.clearAll(c); return super.transcribe(f, key);
                }
                @Override public JSONObject summarize(String d, JSONArray s, String key) throws IOException, JSONException {
                    MindBall.clearAll(c); return super.summarize(d, s, key);
                }
            };
            MindBall.processLocal(c, true, round(), late);
            assertFalse(dayFile(c, day).exists()); assertTrue(MindBall.pending(c).isEmpty());
            assertEquals("an obsolete round must not change current status", "synthetic current status", MindBall.lastError(c));
            append(c, day, 14, "synthetic after clear"); Requests next = new Requests();
            MindBall.processLocal(c, true, round(), next);
            assertEquals(List.of(day), next.days);
            assertEquals(1, MindBall.day(c, day).getJSONArray("segments").length());
        }
    }
    @Test public void clearingDuringFailedSummaryDoesNotPublishAnObsoleteError() throws Exception {
        Context c = context(); String day = MindBall.today(); append(c, day, 12, "synthetic before clear");
        preferences.put("lastError", "synthetic current status");
        Requests failed = new Requests() {
            @Override public JSONObject summarize(String d, JSONArray segments, String key) throws IOException {
                MindBall.clearAll(c); throw new MindBall.HttpError(503);
            }
        };
        MindBall.processLocal(c, true, round(), failed);
        assertFalse(dayFile(c, day).exists());
        assertEquals("synthetic current status", MindBall.lastError(c));
    }
    @Test public void legacyAlreadyMissedTextIsNotPromisedAutomaticRecovery() throws Exception {
        Context c = context(); String day = MindBall.today();
        JSONObject legacy = new JSONObject().put("segments", new JSONArray()
            .put(new JSONObject().put("start", at(day, 12)).put("end", at(day, 13)).put("text", "synthetic summarized"))
            .put(new JSONObject().put("start", at(day, 9)).put("end", at(day, 10)).put("text", "synthetic historical omission")))
            .put("summarizedThrough", at(day, 13));
        byte[] original = legacy.toString().getBytes(StandardCharsets.UTF_8); Files.write(dayFile(c, day).toPath(), original);
        Requests requests = new Requests(); MindBall.processLocal(c, true, round(), requests);
        assertTrue(requests.days.isEmpty()); assertArrayEquals(original, Files.readAllBytes(dayFile(c, day).toPath()));
        append(c, day, 8, "synthetic newly appended"); MindBall.processLocal(c, true, round(), requests);
        assertTrue(requests.inputs.get(0).contains("synthetic newly appended"));
    }
}

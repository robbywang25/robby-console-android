package wang.robby.console.android;

import static org.junit.Assert.*;
import org.json.JSONObject;
import org.junit.Test;

public final class StatusWidgetStateTest {
    private static JSONObject counts(int online, int total, int issues) throws Exception {
        return new JSONObject().put("online", online).put("total", total).put("issues", issues);
    }

    @Test public void realZerosRemainKnownAndHealthy() throws Exception {
        StatusWidgetState state = new StatusWidgetState(counts(0, 0, 0));
        assertEquals("0", state.value); assertEquals("/ 0 在线", state.unit);
        assertEquals("全部正常", state.line); assertTrue(state.complete); assertFalse(state.showBar);
        state = new StatusWidgetState(counts(0, 3, 0));
        assertEquals("0", state.value); assertTrue(state.showBar);
    }

    @Test public void missingCountsNeverBecomeZerosOrHealthyStatus() throws Exception {
        for (String key : new String[]{"online", "total", "issues"}) {
            JSONObject data = counts(0, 3, 0); data.remove(key);
            StatusWidgetState state = new StatusWidgetState(data);
            assertFalse(key, state.complete); assertNotEquals(key, "全部正常", state.line);
            assertEquals(key, key.equals("online") ? "未知" : "0", state.value);
            assertEquals(key, key.equals("total") ? "/ 未知 在线" : "/ 3 在线", state.unit);
            assertEquals(key, key.equals("issues") ? "异常数未知" : "状态未知", state.line);
            assertEquals(key, key.equals("issues"), state.showBar);
        }
        StatusWidgetState empty = new StatusWidgetState(new JSONObject());
        assertEquals("未知", empty.value); assertEquals("/ 未知 在线", empty.unit);
        assertEquals("异常数未知", empty.line); assertFalse(empty.showBar);
    }

    @Test public void invalidCountsAreUnknownWithoutHidingOtherValidZeros() throws Exception {
        for (String key : new String[]{"online", "total", "issues"}) {
            for (Object invalid : new Object[]{JSONObject.NULL, "0", "unknown", true, new JSONObject(), -1, 1.5, 4294967296L}) {
                StatusWidgetState state = new StatusWidgetState(counts(0, 0, 0).put(key, invalid));
                assertFalse(key + " = " + invalid, state.complete);
                assertEquals(key, key.equals("online") ? "未知" : "0", state.value);
                assertEquals(key, key.equals("total") ? "/ 未知 在线" : "/ 0 在线", state.unit);
                assertNotEquals("全部正常", state.line); assertFalse(state.showBar);
            }
        }
    }

    @Test public void contradictoryRatioIsUnknownButKnownIssuesAreRetained() throws Exception {
        StatusWidgetState state = new StatusWidgetState(counts(4, 3, 0));
        assertEquals("未知", state.value); assertEquals("/ 未知 在线", state.unit);
        assertEquals("状态未知", state.line); assertFalse(state.complete); assertFalse(state.showBar);
        state = new StatusWidgetState(counts(4, 3, 2));
        assertEquals("2 项异常", state.line); assertFalse(state.showBar);
    }

    @Test public void upstreamIssuesMayExceedSiteTotals() throws Exception {
        StatusWidgetState state = new StatusWidgetState(counts(2, 2, 5));
        assertTrue(state.complete); assertTrue(state.showBar); assertEquals("5 项异常", state.line);
        state = new StatusWidgetState(counts(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE));
        assertTrue(state.complete); assertEquals(String.valueOf(Integer.MAX_VALUE), state.value);
    }

    @Test public void noSavedReadingKeepsTheOpenGodPrompt() {
        StatusWidgetState state = new StatusWidgetState(null);
        assertEquals("—", state.value); assertEquals("", state.unit);
        assertEquals("打开 God 后显示", state.line); assertFalse(state.complete); assertFalse(state.showBar);
    }
}

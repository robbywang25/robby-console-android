package wang.robby.console.android;

import static org.junit.Assert.*;
import android.content.ActivityNotFoundException;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public final class TiboAlarmActivityTest {
    private static final String POST = "https://x.com/thsottiaux/status/2111600000000000001";

    @Test public void acknowledgesAndClosesOnlyAfterTheSystemAcceptsThePost() {
        List<String> calls = new ArrayList<>();
        TiboAlarmActivity.openPost(POST, url -> {
            assertEquals(POST, url);
            assertTrue("the reminder must remain pending during launch", calls.isEmpty());
            calls.add("launch");
        }, () -> calls.add("ack"), () -> calls.add("close"), () -> calls.add("unavailable"));
        assertEquals(List.of("launch", "ack", "close"), calls);
    }

    @Test public void missingHandlerKeepsTheReminderAndReportsTheFailure() {
        List<String> calls = new ArrayList<>();
        TiboAlarmActivity.openPost(POST, url -> {
            calls.add("launch"); throw new ActivityNotFoundException("no browser");
        }, () -> calls.add("ack"), () -> calls.add("close"), () -> calls.add("unavailable"));
        assertEquals(List.of("launch", "unavailable"), calls);
    }

    @Test public void refusedLaunchKeepsTheReminderAndReportsTheFailure() {
        List<String> calls = new ArrayList<>();
        TiboAlarmActivity.openPost(POST, url -> {
            calls.add("launch"); throw new SecurityException("launch refused");
        }, () -> calls.add("ack"), () -> calls.add("close"), () -> calls.add("unavailable"));
        assertEquals(List.of("launch", "unavailable"), calls);
    }

    @Test public void missingInvalidAndPreviewLinksNeverLaunchOrAcknowledge() {
        for (String url : new String[]{null, "", "not a URL", "https://example.com/post", "javascript:alert(1)",
                "https://x.com/someone/status/2111600000000000001", "https://x.com/thsottiaux/status/0000000000000000000"}) {
            List<String> calls = new ArrayList<>();
            TiboAlarmActivity.openPost(url, link -> calls.add("launch"), () -> calls.add("ack"),
                () -> calls.add("close"), () -> calls.add("unavailable"));
            assertEquals(String.valueOf(url), List.of("unavailable"), calls);
        }
    }

    @Test public void aFailedAttemptCanBeRetriedWithoutPrematureAcknowledgement() {
        List<String> calls = new ArrayList<>();
        Runnable acknowledge = () -> calls.add("ack"), close = () -> calls.add("close"), unavailable = () -> calls.add("unavailable");
        TiboAlarmActivity.openPost(POST, url -> { throw new ActivityNotFoundException(); }, acknowledge, close, unavailable);
        TiboAlarmActivity.openPost(POST, url -> calls.add("launch"), acknowledge, close, unavailable);
        assertEquals(List.of("unavailable", "launch", "ack", "close"), calls);
    }
}

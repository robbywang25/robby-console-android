package wang.robby.console.android;

import android.content.ActivityNotFoundException;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Synthetic launchers only; never opens a browser or contacts Tibo. */
public final class TokensPagesTest {
    private static final String OFFICIAL = "https://x.com/thsottiaux/status/2111600000000000013";

    @Test public void successfulLaunchOpensOfficialUrlOnceWithoutFeedback() {
        List<String> opened = new ArrayList<>(), messages = new ArrayList<>();
        assertTrue(TokensPages.open(OFFICIAL, opened::add, messages::add));
        assertEquals(List.of(OFFICIAL), opened);
        assertTrue(messages.isEmpty());
    }

    @Test public void unavailableHandlerReturnsFailureAndShowsOneMessage() {
        assertFailedLaunch(new ActivityNotFoundException("synthetic missing handler"));
    }

    @Test public void systemDenialReturnsFailureAndShowsOneMessage() {
        assertFailedLaunch(new SecurityException("synthetic denial"));
    }

    @Test public void otherRuntimeFailureReturnsFailureAndShowsOneMessage() {
        assertFailedLaunch(new IllegalStateException("synthetic launcher failure"));
    }

    private static void assertFailedLaunch(RuntimeException failure) {
        List<String> opened = new ArrayList<>(), messages = new ArrayList<>();
        assertFalse(TokensPages.open(OFFICIAL, url -> { opened.add(url); throw failure; }, messages::add));
        assertEquals(List.of(OFFICIAL), opened);
        assertEquals(List.of("无法打开链接，请稍后重试"), messages);
    }

    @Test public void invalidLinksNeitherLaunchNorShowFeedback() {
        List<String> opened = new ArrayList<>(), messages = new ArrayList<>();
        for (String url : new String[] {null, "", "https://example.com/", OFFICIAL + "?redirect=1",
                "http://x.com/thsottiaux/status/2111600000000000013"}) {
            assertFalse(TokensPages.open(url, opened::add, messages::add));
        }
        assertTrue(opened.isEmpty());
        assertTrue(messages.isEmpty());
    }

    @Test public void laterTapCanRetryAfterLaunchFailure() {
        List<String> messages = new ArrayList<>();
        int[] attempts = {0};
        TokensPages.LinkLauncher launcher = url -> {
            if (++attempts[0] == 1) throw new SecurityException("synthetic temporary denial");
        };
        assertFalse(TokensPages.open(OFFICIAL, launcher, messages::add));
        assertTrue(TokensPages.open(OFFICIAL, launcher, messages::add));
        assertEquals(2, attempts[0]);
        assertEquals(List.of("无法打开链接，请稍后重试"), messages);
    }
}

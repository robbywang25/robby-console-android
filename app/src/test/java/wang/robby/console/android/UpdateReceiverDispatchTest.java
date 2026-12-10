package wang.robby.console.android;

import android.content.ActivityNotFoundException;
import android.content.pm.PackageInstaller;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class UpdateReceiverDispatchTest {
    @Test public void missingConfirmationReportsFailure() {
        List<Integer> statuses = new ArrayList<>();
        UpdateReceiver.dispatch(PackageInstaller.STATUS_PENDING_USER_ACTION, null, statuses::add);
        assertEquals(List.of(PackageInstaller.STATUS_FAILURE), statuses);
        assertEquals("安装未完成", UpdateReceiver.message(statuses.get(0)));
    }

    @Test public void unavailableConfirmationReportsFailure() {
        assertLaunchFailure(new ActivityNotFoundException("No installer activity"));
    }

    @Test public void deniedConfirmationReportsFailure() {
        assertLaunchFailure(new SecurityException("Installer activity denied"));
    }

    private static void assertLaunchFailure(RuntimeException failure) {
        List<Integer> statuses = new ArrayList<>();
        UpdateReceiver.dispatch(PackageInstaller.STATUS_PENDING_USER_ACTION, () -> {
            throw failure;
        }, statuses::add);
        assertEquals(List.of(PackageInstaller.STATUS_FAILURE), statuses);
    }

    @Test public void successfulConfirmationReportsPendingAfterLaunch() {
        List<String> events = new ArrayList<>();
        UpdateReceiver.dispatch(PackageInstaller.STATUS_PENDING_USER_ACTION,
                () -> events.add("launch"), status -> events.add("status:" + status));
        assertEquals(List.of("launch", "status:" + PackageInstaller.STATUS_PENDING_USER_ACTION), events);
    }

    @Test public void finalStatusesDoNotLaunchConfirmation() {
        for (int status : new int[]{PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE,
                PackageInstaller.STATUS_FAILURE_ABORTED}) {
            List<Integer> statuses = new ArrayList<>();
            UpdateReceiver.dispatch(status, () -> fail("Final status must not launch confirmation"), statuses::add);
            assertEquals(List.of(status), statuses);
        }
    }

    @Test public void missingListenerStillLaunchesConfirmation() {
        List<String> events = new ArrayList<>();
        UpdateReceiver.dispatch(PackageInstaller.STATUS_PENDING_USER_ACTION, () -> events.add("launch"), null);
        assertEquals(List.of("launch"), events);
    }

    @Test public void unrelatedLaunchExceptionRemainsVisible() {
        IllegalStateException failure = new IllegalStateException("Unrelated bug");
        IllegalStateException actual = assertThrows(IllegalStateException.class, () ->
                UpdateReceiver.dispatch(PackageInstaller.STATUS_PENDING_USER_ACTION, () -> {
                    throw failure;
                }, status -> fail("Unrelated exception must not become installer failure")));
        assertSame(failure, actual);
    }

    @Test public void listenerExceptionRemainsVisible() {
        SecurityException failure = new SecurityException("Listener bug");
        SecurityException actual = assertThrows(SecurityException.class, () ->
                UpdateReceiver.dispatch(PackageInstaller.STATUS_PENDING_USER_ACTION, () -> {}, status -> {
                    throw failure;
                }));
        assertSame(failure, actual);
    }
}

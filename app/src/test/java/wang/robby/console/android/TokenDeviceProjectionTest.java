package wang.robby.console.android;

import static org.junit.Assert.*;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public final class TokenDeviceProjectionTest {
    private static JSONObject response(int accounts, int devices, int agents) throws Exception {
        JSONObject byAccount = new JSONObject();
        for (int a = 0; a < accounts; a++) {
            JSONArray ds = new JSONArray();
            for (int d = 0; d < devices; d++) {
                JSONArray as = new JSONArray();
                for (int g = 0; g < agents; g++) as.put(new JSONObject()
                    .put("id", "agent-" + g).put("name", "Agent " + g).put("status", "working").put("sessions", 2));
                ds.put(new JSONObject().put("id", "device-" + d).put("name", "Device " + d).put("agents", as));
            }
            byAccount.put("account-" + a, new JSONObject().put("status", "ready").put("devices", ds)
                .put("summary", new JSONObject().put("onlineDevices", devices)
                    .put("workingAgents", devices * agents).put("workingSessions", devices * agents * 2)));
        }
        return new JSONObject().put("schemaVersion", 1).put("byAccount", byAccount)
            .put("summary", new JSONObject().put("accounts", accounts).put("readyAccounts", accounts)
                .put("onlineDevices", accounts * devices).put("workingAgents", accounts * devices * agents)
                .put("workingSessions", accounts * devices * agents * 2));
    }

    @Test public void largeResponseKeepsAtMost300AgentDetailsAcrossAccounts() throws Exception {
        TokenDeviceProjection.Model model = TokenDeviceProjection.parse(response(2, 100, 50));
        int shown = 0;
        for (TokenDeviceProjection.AccountDevices account : model.byAccount.values())
            for (TokenDeviceProjection.DeviceInfo device : account.devices) shown += device.agents.size();
        assertEquals(300, shown);
        assertEquals(10_000, model.workingAgents);
        assertEquals(20_000, model.workingSessions);
        assertEquals(200, model.onlineDevices);
    }

    @Test public void omittedCountsIncludeAgentsInsideOmittedDevices() throws Exception {
        TokenDeviceProjection.Model model = TokenDeviceProjection.parse(response(2, 100, 50));
        int shownDevices = 0, omittedDevices = 0, omittedAgents = 0;
        for (TokenDeviceProjection.AccountDevices account : model.byAccount.values()) {
            shownDevices += account.devices.size();
            omittedDevices += account.omittedDevices;
            omittedAgents += account.omittedAgents;
            assertEquals(100, account.onlineDevices);
            assertEquals(5_000, account.workingAgents);
            assertEquals(10_000, account.workingSessions);
            assertFalse(TokenDeviceProjection.omissionText(account).isEmpty());
        }
        assertEquals(100, shownDevices);
        assertEquals(100, omittedDevices);
        assertEquals(9_700, omittedAgents);
    }

    @Test public void exactLimitKeepsEveryDetailAndNoOmissionMessage() throws Exception {
        TokenDeviceProjection.AccountDevices account = TokenDeviceProjection.parse(response(1, 6, 50))
            .byAccount.get("account-0");
        assertEquals(6, account.devices.size());
        assertEquals(50, account.devices.get(5).agents.size());
        assertEquals(0, account.omittedAgents);
        assertEquals(0, account.omittedDevices);
        assertEquals("", TokenDeviceProjection.omissionText(account));
    }

    @Test public void agentLimitAlsoAppliesWithinOneDevice() throws Exception {
        TokenDeviceProjection.AccountDevices account = TokenDeviceProjection.parse(response(1, 1, 350))
            .byAccount.get("account-0");
        assertEquals(300, account.devices.get(0).agents.size());
        assertEquals(50, account.omittedAgents);
        assertEquals("本页省略 50 条 Agent 明细，概览计数仍包含全部数据。", TokenDeviceProjection.omissionText(account));
        assertEquals(350, account.workingAgents);
    }

    @Test public void deviceRowsAreBoundedEvenWhenTheyHaveNoAgents() throws Exception {
        TokenDeviceProjection.AccountDevices account = TokenDeviceProjection.parse(response(1, 105, 0))
            .byAccount.get("account-0");
        assertEquals(100, account.devices.size());
        assertEquals(5, account.omittedDevices);
        assertEquals(0, account.omittedAgents);
        assertEquals("本页省略 5 台设备，概览计数仍包含全部数据。", TokenDeviceProjection.omissionText(account));
        assertEquals(105, account.onlineDevices);
    }

    @Test public void selectedAccountGetsItsOwnBudgetAndKeepsOtherFilterChoices() throws Exception {
        TokenDeviceProjection.Model model = TokenDeviceProjection.parse(response(2, 100, 50), "account-1");
        assertEquals(2, model.byAccount.size());
        TokenDeviceProjection.AccountDevices selected = model.byAccount.get("account-1");
        int agents = 0;
        for (TokenDeviceProjection.DeviceInfo device : selected.devices) agents += device.agents.size();
        assertEquals(300, agents);
        assertEquals(4_700, selected.omittedAgents);
        assertEquals(0, selected.omittedDevices);
        TokenDeviceProjection.AccountDevices other = model.byAccount.get("account-0");
        assertTrue(other.devices.isEmpty());
        assertEquals(0, other.omittedDevices);
        assertEquals(0, other.omittedAgents);
        assertEquals(10_000, model.workingAgents);
    }

    @Test public void invalidArrayItemsDoNotUseBudgetOrInflateOmissions() throws Exception {
        JSONObject raw = response(1, 1, 301);
        JSONObject account = raw.getJSONObject("byAccount").getJSONObject("account-0");
        JSONArray devices = account.getJSONArray("devices");
        devices.put(JSONObject.NULL).put("invalid device");
        devices.getJSONObject(0).getJSONArray("agents").put(JSONObject.NULL).put("invalid agent");
        account.put("truncated", true);
        TokenDeviceProjection.AccountDevices projected = TokenDeviceProjection.parse(raw).byAccount.get("account-0");
        assertEquals(1, projected.devices.size());
        assertEquals(300, projected.devices.get(0).agents.size());
        assertEquals(1, projected.omittedAgents);
        assertEquals(0, projected.omittedDevices);
        assertTrue(projected.truncated);
    }

    @Test public void emptyAndUnsupportedResponsesKeepTheirExistingMeaning() throws Exception {
        assertNull(TokenDeviceProjection.parse(null));
        assertNull(TokenDeviceProjection.parse(new JSONObject().put("schemaVersion", 2)));
        TokenDeviceProjection.Model empty = TokenDeviceProjection.parse(response(1, 0, 0));
        assertTrue(empty.byAccount.get("account-0").devices.isEmpty());
        assertEquals("", TokenDeviceProjection.omissionText(empty.byAccount.get("account-0")));
    }

    @Test public void overviewRequiresASummaryObject() throws Exception {
        for (Object invalid : new Object[] {null, JSONObject.NULL, "summary", 0, new JSONArray()}) {
            JSONObject raw = response(1, 0, 0).put("summary", invalid);
            assertNull("invalid overview summary: " + invalid, TokenDeviceProjection.parse(raw));
        }
    }

    @Test public void overviewRejectsMissingOrMalformedCounts() throws Exception {
        for (String field : new String[] {"accounts", "readyAccounts", "onlineDevices", "workingAgents", "workingSessions"}) {
            for (Object invalid : invalidCounts()) {
                JSONObject raw = response(1, 0, 0);
                raw.getJSONObject("summary").put(field, invalid);
                assertNull("invalid overview " + field + ": " + invalid, TokenDeviceProjection.parse(raw));
            }
        }
    }

    @Test public void everyAccountRequiresASummaryEvenWhenNotSelectedOrReady() throws Exception {
        for (Object invalid : new Object[] {null, JSONObject.NULL, "summary", 0, new JSONArray()}) {
            JSONObject raw = response(2, 0, 0);
            raw.getJSONObject("byAccount").getJSONObject("account-1")
                .put("status", "unavailable").put("summary", invalid);
            assertNull("invalid account summary: " + invalid, TokenDeviceProjection.parse(raw, "account-0"));
        }
    }

    @Test public void accountsRejectMissingOrMalformedCounts() throws Exception {
        for (String field : new String[] {"onlineDevices", "workingAgents", "workingSessions"}) {
            for (Object invalid : invalidCounts()) {
                JSONObject raw = response(1, 0, 0);
                raw.getJSONObject("byAccount").getJSONObject("account-0").getJSONObject("summary").put(field, invalid);
                assertNull("invalid account " + field + ": " + invalid, TokenDeviceProjection.parse(raw));
            }
        }
    }

    private static Object[] invalidCounts() {
        return new Object[] {null, JSONObject.NULL, "0", "2", -1, 0.5, 1.5, true,
            new JSONObject(), new JSONArray(), (long) Integer.MAX_VALUE + 1};
    }

    @Test public void explicitNumericZeroAndLargestSupportedCountsRemainKnown() throws Exception {
        TokenDeviceProjection.Model empty = TokenDeviceProjection.parse(response(0, 0, 0));
        assertNotNull(empty);
        assertEquals(0, empty.accounts);
        assertEquals(0, empty.readyAccounts);
        assertEquals(0, empty.onlineDevices);
        assertEquals(0, empty.workingAgents);
        assertEquals(0, empty.workingSessions);
        TokenDeviceProjection.AccountDevices account = TokenDeviceProjection.parse(response(1, 0, 0)).byAccount.get("account-0");
        assertEquals(0, account.onlineDevices);
        assertEquals(0, account.workingAgents);
        assertEquals(0, account.workingSessions);
        JSONObject raw = response(1, 0, 0);
        raw.getJSONObject("summary").put("workingSessions", (long) Integer.MAX_VALUE);
        raw.getJSONObject("byAccount").getJSONObject("account-0").getJSONObject("summary")
            .put("workingSessions", (long) Integer.MAX_VALUE);
        TokenDeviceProjection.Model largest = TokenDeviceProjection.parse(raw);
        assertEquals(Integer.MAX_VALUE, largest.workingSessions);
        assertEquals(Integer.MAX_VALUE, largest.byAccount.get("account-0").workingSessions);
    }

}

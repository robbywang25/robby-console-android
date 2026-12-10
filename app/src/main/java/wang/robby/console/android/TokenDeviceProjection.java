package wang.robby.console.android;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** Bounded detail rows for the device page; summary counts always come from the full response. */
final class TokenDeviceProjection {
    private TokenDeviceProjection() {}
    static final int MAX_DEVICES = 100, MAX_AGENTS = 300;

    static final class AgentInfo {
        final String id, name, product, status, observedAt, statusBasis;
        final int sessions;
        AgentInfo(String id, String name, String product, String status, String observedAt, String statusBasis, int sessions) {
            this.id = id;
            this.name = name;
            this.product = product;
            this.status = status;
            this.observedAt = observedAt;
            this.statusBasis = statusBasis;
            this.sessions = sessions;
        }
    }

    static final class DeviceInfo {
        final String id, name, platform, loginStatus, status, observedAt;
        final List<AgentInfo> agents;
        DeviceInfo(String id, String name, String platform, String loginStatus, String status, String observedAt, List<AgentInfo> agents) {
            this.id = id;
            this.name = name;
            this.platform = platform;
            this.loginStatus = loginStatus;
            this.status = status;
            this.observedAt = observedAt;
            this.agents = agents;
        }
    }

    static final class AccountDevices {
        final String accountId, status, updatedAt;
        final int onlineDevices, workingAgents, workingSessions, omittedDevices, omittedAgents;
        final boolean truncated;
        final List<DeviceInfo> devices;
        AccountDevices(String accountId, String status, String updatedAt, int onlineDevices,
                       int workingAgents, int workingSessions, boolean truncated, List<DeviceInfo> devices, int omittedDevices, int omittedAgents) {
            this.accountId = accountId;
            this.status = status;
            this.updatedAt = updatedAt;
            this.onlineDevices = onlineDevices;
            this.workingAgents = workingAgents;
            this.workingSessions = workingSessions;
            this.truncated = truncated;
            this.omittedDevices = omittedDevices;
            this.omittedAgents = omittedAgents;
            this.devices = devices;
        }
    }

    static final class Model {
        final String generatedAt;
        final int accounts, readyAccounts, onlineDevices, workingAgents, workingSessions;
        final Map<String, AccountDevices> byAccount;
        Model(String generatedAt, int accounts, int readyAccounts, int onlineDevices,
              int workingAgents, int workingSessions, Map<String, AccountDevices> byAccount) {
            this.generatedAt = generatedAt;
            this.accounts = accounts;
            this.readyAccounts = readyAccounts;
            this.onlineDevices = onlineDevices;
            this.workingAgents = workingAgents;
            this.workingSessions = workingSessions;
            this.byAccount = byAccount;
        }
    }

    static Model parse(JSONObject root) { return parse(root, null); }

    /** Select before spending the page-wide budgets, so a filtered account gets its own detail rows. */
    static Model parse(JSONObject root, String selectedAccount) {
        if (root == null || root.optInt("schemaVersion", -1) != 1) return null;
        JSONObject summary = root.optJSONObject("summary");
        int accounts = count(summary, "accounts"), ready = count(summary, "readyAccounts");
        int online = count(summary, "onlineDevices"), working = count(summary, "workingAgents");
        int sessions = count(summary, "workingSessions");
        if (accounts < 0 || ready < 0 || online < 0 || working < 0 || sessions < 0) return null;
        int devicesLeft = MAX_DEVICES, agentsLeft = MAX_AGENTS;
        Map<String, AccountDevices> map = new LinkedHashMap<>();
        JSONObject rawBy = root.optJSONObject("byAccount");
        if (rawBy != null) {
            for (Iterator<String> it = rawBy.keys(); it.hasNext(); ) {
                String id = it.next();
                JSONObject acc = rawBy.optJSONObject(id);
                if (acc == null) continue;
                JSONObject s = acc.optJSONObject("summary");
                int accountOnline = count(s, "onlineDevices"), accountWorking = count(s, "workingAgents");
                int accountSessions = count(s, "workingSessions");
                if (accountOnline < 0 || accountWorking < 0 || accountSessions < 0) return null;
                List<DeviceInfo> devices = new ArrayList<>();
                int omittedDevices = 0, omittedAgents = 0;
                JSONArray devArr = acc.optJSONArray("devices");
                if (devArr != null && (selectedAccount == null || selectedAccount.equals(id))) {
                    for (int i = 0; i < devArr.length(); i++) {
                        JSONObject d = devArr.optJSONObject(i);
                        if (d == null) continue;
                        boolean showDevice = devicesLeft > 0;
                        if (showDevice) devicesLeft--; else omittedDevices++;
                        List<AgentInfo> agents = new ArrayList<>();
                        JSONArray agArr = d.optJSONArray("agents");
                        if (agArr != null) {
                            for (int j = 0; j < agArr.length(); j++) {
                                JSONObject ag = agArr.optJSONObject(j);
                                if (ag == null) continue;
                                if (!showDevice || agentsLeft == 0) { omittedAgents++; continue; }
                                agentsLeft--;
                                agents.add(new AgentInfo(
                                    clean(ag.optString("id", "")), clean(ag.optString("name", "Agent")),
                                    clean(ag.optString("product", "")), clean(ag.optString("status", "unknown")),
                                    clean(ag.optString("observedAt", "")), clean(ag.optString("statusBasis", "")),
                                    Math.max(0, ag.optInt("sessions", 0))));
                            }
                        }
                        if (showDevice) devices.add(new DeviceInfo(
                            clean(d.optString("id", "")), clean(d.optString("name", "未命名设备")),
                            clean(d.optString("platform", "")), clean(d.optString("loginStatus", "")),
                            clean(d.optString("status", "unknown")), clean(d.optString("observedAt", "")), agents));
                    }
                }
                map.put(id, new AccountDevices(id, clean(acc.optString("status", "unavailable")),
                    clean(acc.optString("updatedAt", "")), accountOnline, accountWorking,
                    accountSessions, Boolean.TRUE.equals(acc.opt("truncated")), devices,
                    omittedDevices, omittedAgents));
            }
        }
        return new Model(clean(root.optString("generatedAt", "")), accounts, ready, online, working, sessions, map);
    }

    static String omissionText(AccountDevices account) {
        if (account.omittedDevices == 0 && account.omittedAgents == 0) return "";
        String details = account.omittedDevices > 0 ? account.omittedDevices + " 台设备" : "";
        if (account.omittedAgents > 0)
            details += (details.isEmpty() ? "" : "、") + account.omittedAgents + " 条 Agent 明细";
        return "本页省略 " + details + "，概览计数仍包含全部数据。";
    }

    /** Required counts are nonnegative numeric integers that fit the model; -1 means incompatible. */
    private static int count(JSONObject summary, String key) {
        Object value = summary == null ? null : summary.opt(key);
        if (!(value instanceof Number)) return -1;
        try {
            int count = new BigDecimal(value.toString()).intValueExact();
            return count >= 0 ? count : -1;
        } catch (NumberFormatException | ArithmeticException e) { return -1; }
    }
    private static String clean(String v) {
        return v == null ? "" : v.replaceAll("[\\u0000-\\u001f\\u007f-\\u009f]", " ").trim();
    }
}

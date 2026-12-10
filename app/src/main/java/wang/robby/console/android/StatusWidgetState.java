package wang.robby.console.android;

import org.json.JSONObject;

/** Pure projection of the saved status snapshot into the widget's text and progress. */
final class StatusWidgetState {
    final int online, total, issues;
    final String value, unit, line;
    final boolean complete, showBar;

    StatusWidgetState(JSONObject data) {
        int on = count(data, "online"), all = count(data, "total");
        // Neither half of a contradictory ratio can be trusted. Issues also include upstreams,
        // so their count is independent of the number of sites.
        if (on >= 0 && all >= 0 && on > all) { on = -1; all = -1; }
        online = on; total = all; issues = count(data, "issues");
        complete = online >= 0 && total >= 0 && issues >= 0;
        value = data == null ? "—" : online < 0 ? "未知" : String.valueOf(online);
        unit = data == null ? "" : "/ " + (total < 0 ? "未知" : String.valueOf(total)) + " 在线";
        line = data == null ? "打开 God 后显示" : issues < 0 ? "异常数未知"
            : issues > 0 ? issues + " 项异常" : complete ? "全部正常" : "状态未知";
        showBar = online >= 0 && total > 0;
    }

    private static int count(JSONObject data, String key) {
        Object raw = data == null ? null : data.opt(key);
        if (!(raw instanceof Number)) return -1;
        double value = ((Number) raw).doubleValue();
        return Double.isFinite(value) && value >= 0 && value <= Integer.MAX_VALUE && value == Math.rint(value) ? (int) value : -1;
    }
}

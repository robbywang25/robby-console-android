package wang.robby.console.android;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** Project-only presentation allowlist. Never retains raw identifiers, API keys or request records. */
final class OpenAIUsageProjection {
    static final String NONE = "暂无";
    final List<Project> projects;

    private OpenAIUsageProjection(List<Project> projects) { this.projects = List.copyOf(projects); }

    static OpenAIUsageProjection from(JSONObject payload) {
        List<Project> projects = new ArrayList<>();
        if (payload == null) return new OpenAIUsageProjection(projects);
        JSONObject sources = payload.optJSONObject("sourceStatus");
        Object source = sources == null ? null : sources.opt("projects");
        if (Boolean.FALSE.equals(source) || source instanceof JSONObject
                && (Boolean.FALSE.equals(((JSONObject) source).opt("available"))
                || "unavailable".equals(((JSONObject) source).opt("state")))) return new OpenAIUsageProjection(projects);
        JSONArray groups = payload.optJSONArray("projects");
        Set<String> aliases = new HashSet<>();
        for (int i = 0; groups != null && i < groups.length(); i++) {
            JSONObject group = groups.optJSONObject(i);
            if (group == null) continue;
            Object label = group.opt("label");
            // Preserve the server alias across sorting. Do not manufacture an alias for an untrusted label.
            if (!(label instanceof String) || !((String) label).matches("项目 [1-9][0-9]{0,2}") || !aliases.add((String) label)) continue;
            projects.add(new Project((String) label, metric(group, "inputTokens"), metric(group, "outputTokens"), metric(group, "requests")));
        }
        // List.sort is stable: ties and missing totals retain the server order.
        projects.sort(Comparator.comparing((Project p) -> p.totalTokens, Comparator.nullsLast(Comparator.reverseOrder())));
        return new OpenAIUsageProjection(projects.subList(0, Math.min(projects.size(), 12)));
    }

    static final class Project {
        final String label;
        final Double inputTokens, outputTokens, requests, totalTokens;
        private Project(String label, Double inputTokens, Double outputTokens, Double requests) {
            this.label = label; this.inputTokens = inputTokens; this.outputTokens = outputTokens; this.requests = requests;
            totalTokens = inputTokens == null || outputTokens == null ? null : inputTokens + outputTokens;
        }
        String usage() { return totalTokens == null ? NONE : format(totalTokens) + " Token"; }
        String summary() { return "输入 " + format(inputTokens) + " / 输出 " + format(outputTokens) + " · 请求 " + format(requests); }
    }

    static String format(Double value) {
        if (value == null) return NONE;
        NumberFormat format = NumberFormat.getNumberInstance(Locale.SIMPLIFIED_CHINESE);
        format.setMaximumFractionDigits(0);
        return format.format(value);
    }

    private static Double metric(JSONObject group, String key) {
        Object value = group.opt(key);
        if (!(value instanceof Number)) return null;
        double number = ((Number) value).doubleValue();
        return Double.isFinite(number) && number >= 0 && number <= 9_007_199_254_740_991d ? number : null;
    }
}

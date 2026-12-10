package wang.robby.console.android;

import org.json.JSONArray;
import org.json.JSONObject;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Presentation-only history: each asset has its own baseline; absent quotes remain gaps. */
final class MarketHistoryProjection {
    private static final int MAX_SERIES = 100, MAX_POINTS = 400, MAX_TEXT_LENGTH = 1200;
    final List<Series> series;
    final String status;

    private MarketHistoryProjection(List<Series> series, String status) {
        this.series = Collections.unmodifiableList(series);
        this.status = status;
    }

    static final class Series {
        final String symbol, label, status, description, startLabel, endLabel;
        final double[] values;
        final boolean drawable, stale, warning;

        private Series(String symbol, String label, String status, String description,
                       String startLabel, String endLabel, double[] values, boolean drawable, boolean stale, boolean warning) {
            this.symbol = symbol;
            this.label = label;
            this.status = status;
            this.description = description;
            this.startLabel = startLabel;
            this.endLabel = endLabel;
            this.values = values;
            this.drawable = drawable;
            this.stale = stale;
            this.warning = warning;
        }
    }

    static MarketHistoryProjection from(JSONObject payload) {
        JSONObject history = object(payload, "history");
        JSONObject source = object(object(payload, "sourceStatus"), "history");
        boolean sourceStale = Boolean.TRUE.equals(source.opt("stale"));
        boolean sourceUnavailable = Boolean.FALSE.equals(source.opt("available"));
        String sourceState = sourceStale ? "已过期" : "";
        if (sourceUnavailable) sourceState = append(sourceState, "来源暂不可用");
        if (!(source.opt("available") instanceof Boolean)) sourceState = append(sourceState, "来源状态暂无");
        JSONArray rawStale = history.optJSONArray("staleSymbols"), rawUnavailable = history.optJSONArray("unavailableSymbols");
        // Never lose an unavailable/stale marker by truncating its membership list.
        if (exceeds(rawStale, MAX_SERIES) || exceeds(rawUnavailable, MAX_SERIES)) {
            return new MarketHistoryProjection(new ArrayList<>(), append(sourceState, "标的状态过多，暂不绘图"));
        }
        Map<String, JSONObject> items = new LinkedHashMap<>();
        JSONArray rawSeries = history.optJSONArray("series");
        if (rawSeries != null) for (int i = 0; i < Math.min(rawSeries.length(), MAX_SERIES); i++) {
            JSONObject item = rawSeries.optJSONObject(i);
            String symbol = text(item, "symbol");
            if (!symbol.isEmpty() && !items.containsKey(symbol)) items.put(symbol, item);
        }
        // Include tracked assets even when the history response omits their series entirely.
        JSONArray watchlist = payload == null ? null : payload.optJSONArray("watchlist");
        if (watchlist != null) for (int i = 0; i < Math.min(watchlist.length(), MAX_SERIES); i++) {
            JSONObject item = watchlist.optJSONObject(i);
            String symbol = text(item, "symbol");
            if (!symbol.isEmpty() && items.size() <= MAX_SERIES && !items.containsKey(symbol)) items.put(symbol, item);
        }
        Set<String> staleSymbols = symbols(rawStale), unavailableSymbols = symbols(rawUnavailable);
        addMissingSymbols(items, staleSymbols);
        addMissingSymbols(items, unavailableSymbols);
        if (items.size() > MAX_SERIES || exceeds(rawSeries, MAX_SERIES) || exceeds(watchlist, MAX_SERIES)) {
            sourceState = append(sourceState, "标的过多，部分未显示");
        }
        List<Series> result = new ArrayList<>();
        for (Map.Entry<String, JSONObject> entry : items.entrySet()) {
            if (result.size() == MAX_SERIES) break;
            String symbol = entry.getKey();
            boolean stale = sourceStale || staleSymbols.contains(symbol);
            boolean unavailable = unavailableSymbols.contains(symbol);
            String state = stale ? "已过期" : "";
            if (sourceUnavailable && !unavailable) state = append(state, "暂不可用");
            if (!(source.opt("available") instanceof Boolean)) state = append(state, "来源状态暂无");
            result.add(project(symbol, entry.getValue(), state, stale, unavailable, stale || unavailable || sourceUnavailable));
        }
        return new MarketHistoryProjection(result, result.isEmpty() ? append("暂无", sourceState) : sourceState);
    }

    private static Series project(String symbol, JSONObject item, String state, boolean stale, boolean unavailable, boolean warning) {
        String label = text(item, "label");
        if (label.isEmpty()) label = symbol;
        // Sort by actual instants; a bad price at a known time is a gap, never a zero quote.
        TreeMap<Instant, Double> points = new TreeMap<>();
        JSONArray raw = item == null ? null : item.optJSONArray("points");
        boolean missingQuote = false;
        if (raw != null) for (int i = 0; i < Math.min(raw.length(), MAX_POINTS); i++) {
            JSONObject point = raw.optJSONObject(i);
            try {
                Instant timestamp = Instant.parse(text(point, "timestamp"));
                Object price = point == null ? null : point.opt("price");
                double value = price instanceof Number ? ((Number) price).doubleValue() : Double.NaN;
                points.put(timestamp, Double.isFinite(value) && value > 0 ? value : Double.NaN);
            } catch (RuntimeException ignored) { missingQuote = true; /* No usable time coordinate. */ }
        }
        double[] values = new double[points.size()];
        double base = Double.NaN, last = Double.NaN;
        int index = 0, usable = 0;
        for (double price : points.values()) {
            if (!Double.isFinite(base) && Double.isFinite(price)) base = price;
            double change = Double.isFinite(price) && Double.isFinite(base) ? (price / base - 1) * 100 : Double.NaN;
            values[index++] = Double.isFinite(change) ? change : Double.NaN;
            if (Double.isFinite(change)) { usable++; last = change; }
        }
        boolean drawable = usable >= 2 && !unavailable;
        if (exceeds(raw, MAX_POINTS)) state = append(state, "仅显示前 400 个点位");
        if (drawable && (missingQuote || usable < points.size())) state = append(state, "部分数据缺失");
        String description;
        if (unavailable) description = "近 7 日暂不可用";
        else if (usable == 0) description = "近 7 日暂无数据";
        else if (!drawable) description = "近 7 日数据不足";
        else if (Math.abs(last) < 0.05) description = "近 7 日持平";
        else description = String.format(Locale.CHINA, "近 7 日%s %.1f%%", last > 0 ? "上涨" : "下跌", Math.abs(last));
        if (!drawable && !unavailable) state = append("暂无", state);
        description = append(description, state);
        if (unavailable) state = append(state, "暂不可用");
        DateTimeFormatter day = DateTimeFormatter.ofPattern("MM-dd", Locale.ROOT).withZone(ZoneOffset.UTC);
        return new Series(symbol, label, state, description,
                points.isEmpty() ? "" : day.format(points.firstKey()),
                points.isEmpty() ? "" : day.format(points.lastKey()), values, drawable, stale, warning);
    }

    private static void addMissingSymbols(Map<String, JSONObject> items, Set<String> symbols) {
        for (String symbol : symbols) {
            if (items.size() > MAX_SERIES) break;
            items.putIfAbsent(symbol, null);
        }
    }
    private static Set<String> symbols(JSONArray items) {
        Set<String> result = new LinkedHashSet<>();
        if (items != null) for (int i = 0; i < Math.min(items.length(), MAX_SERIES); i++) {
            String symbol = cleanText(items.opt(i));
            if (!symbol.isEmpty()) result.add(symbol);
        }
        return result;
    }
    private static boolean exceeds(JSONArray items, int limit) {
        return items != null && items.length() > limit;
    }
    private static JSONObject object(JSONObject parent, String key) {
        JSONObject value = parent == null ? null : parent.optJSONObject(key);
        return value == null ? new JSONObject() : value;
    }
    private static String text(JSONObject parent, String key) {
        Object value = parent == null ? null : parent.opt(key);
        return cleanText(value);
    }
    private static String cleanText(Object value) {
        if (!(value instanceof String)) return "";
        String text = (String) value;
        if (text.length() > MAX_TEXT_LENGTH || text.matches("(?s).*[\\p{Cntrl}&&[^\\n\\t]].*")) return "";
        return text.trim();
    }
    private static String append(String first, String second) {
        return first.isEmpty() ? second : second.isEmpty() ? first : first + " · " + second;
    }
}

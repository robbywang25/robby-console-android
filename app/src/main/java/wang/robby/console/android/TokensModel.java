package wang.robby.console.android;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Map;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Wording and judgements for the Token 额度 page (tokens.robby.wang via the mobile API). Mirrors the web dashboard
 * and the iOS app so the same quota reads the same everywhere; pure Java for JVM tests.
 */
final class TokensModel {
    private TokensModel() {}
    /** A quota window shown on a 看板 row, with the short period name it is shown under (null for a single value). */
    static final class Period {
        final String label; final JSONObject window;
        Period(String label, JSONObject window) { this.label = label; this.window = window; }
    }
    /**
     * The windows one 看板 row shows. Claude shows its 5-hour and weekly balances side by side, as tokens.robby.wang
     * does (the collector's ids, then its labels); every other account shows the window with the least remaining.
     * Reserve windows are never shown here, as on iOS.
     */
    static List<Period> boardWindows(JSONObject account) {
        List<JSONObject> windows = new ArrayList<>(); JSONArray all = account.optJSONArray("windows");
        if (all != null) for (int i = 0; i < all.length(); i++) { JSONObject w = all.optJSONObject(i); if (w != null && !"reserve".equals(w.opt("quotaGroup"))) windows.add(w); }
        if ("claude".equals(account.opt("product"))) {
            List<Period> out = new ArrayList<>();
            JSONObject five = find(windows, Set.of("five_hour", "five-hour", "five", "5h"), Set.of("5小时", "5小时额度"));
            JSONObject week = find(windows, Set.of("seven_day", "seven-day", "weekly", "week", "7d"), Set.of("每周", "每周额度", "7天"));
            if (five != null) out.add(new Period("5 小时", five));
            if (week != null) out.add(new Period("每周", week));
            if (!out.isEmpty()) return out;
        }
        JSONObject tightest = null; Double low = null;
        for (JSONObject w : windows) { Double p = remaining(w); if (p != null && (low == null || p < low)) { low = p; tightest = w; } }
        return tightest == null ? List.of() : List.of(new Period(null, tightest));
    }
    /**
     * A Codex row shows the fresh permission reading, Points balance and earliest reset card expiry.
     * Claude's line shows its resets and reset cards. Null when there is nothing to say.
     */
    static String boardExtras(JSONObject account, boolean fresh, long now, java.time.ZoneId zone) {
        if (isCollectionPaused(account)) return lastReadingLine(account, zone);
        // Claude: both resets on the small line, the 5-hour one first. They come from resetsAt, so a stale reading still
        // shows when its window starts over; a 5-hour window already past says so instead of vanishing.
        if ("claude".equals(account.opt("product"))) {
            List<String> parts = new ArrayList<>();
            for (Period p : boardWindows(account)) { long resets = at(p.window.opt("resetsAt"));
                if ("5 小时".equals(p.label) && resets > 0) parts.add(resets <= now ? "5 小时额度已重置" : "5 小时额度 " + countdown(resets, now));
                else if ("每周".equals(p.label)) { String left = days(resets, now); if (left != null) parts.add("每周额度 " + left); } }
            String cards = cardsPart(account, now, zone); if (cards != null) parts.add(cards);
            return parts.isEmpty() ? null : String.join(" · ", parts);
        }
        if (!"codex".equals(account.opt("product"))) return null;
        List<String> parts = new ArrayList<>();
        if (fresh) parts.add(codexRouteLabel(account.optJSONObject("usageRoute")));
        JSONObject credits = account.optJSONObject("credits");
        if (credits != null) {
            Object left = credits.opt("remaining");
            if (Boolean.TRUE.equals(credits.opt("unlimited"))) parts.add("Points 不限量");
            else if (left instanceof Number) parts.add("Points " + number(((Number) left).doubleValue()));
        }
        String cards = cardsPart(account, now, zone); if (cards != null) parts.add(cards);
        if (parts.isEmpty()) return null;
        return (fresh ? "" : "上次 ") + String.join(" · ", parts);
    }
    /**
     * The board's reset card part: the count, then the earliest expiry among the available cards. A Claude count from a
     * dated observation says so and when, as tokens.robby.wang does, since it is not live provider data.
     */
    static String cardsPart(JSONObject account, long now, ZoneId zone) {
        JSONObject cards = cardData(account);
        if (cards == null || !(cards.opt("available") instanceof Number)) return null;
        int available = ((Number) cards.opt("available")).intValue(); String part = "重置卡 " + available + " 张";
        String source = observation(account); long seen = at(cards.opt("detailsAt"));
        if (source != null) part += "（" + ("official-web".equals(source) ? "官网" : "你") + (seen >= 0 ? " " + monthDay(seen, zone) : "") + ("official-web".equals(source) ? "核验" : "确认") + "）";
        long next = Long.MAX_VALUE; JSONArray list = cards.optJSONArray("cards");
        if (available > 0 && list != null) for (int i = 0; i < list.length(); i++) {
            JSONObject c = list.optJSONObject(i); if (c == null || !"available".equals(c.opt("status"))) continue;
            long expires = at(c.opt("expiresAt")); if (expires >= 0) next = Math.min(next, expires);
        }
        if (next != Long.MAX_VALUE) part += next <= now ? " · 最近一张已到期" : " · 最近 " + monthDay(next, zone) + "到期";
        return part;
    }
    /**
     * The account's reset cards: the provider's own, else for Claude the dated observation tokens.robby.wang shows
     * (confirmed by the owner, or read on the official site). Null when there is neither.
     */
    static JSONObject cardData(JSONObject a) {
        JSONObject live = a.optJSONObject("resetCredits"); if (live != null) return live;
        return "claude".equals(a.opt("product")) ? a.optJSONObject("reportedResetCredits") : null;
    }
    /** Where Claude's cards come from when not from the provider: "official-web" or "owner-confirmed"; null otherwise. */
    static String observation(JSONObject a) {
        if (a.optJSONObject("resetCredits") != null) return null; JSONObject r = cardData(a);
        Object p = r == null ? null : r.opt("provenance"); return "official-web".equals(p) || "owner-confirmed".equals(p) ? (String) p : null;
    }
    private static String monthDay(long ms, ZoneId zone) { java.time.LocalDate d = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate(); return d.getMonthValue() + "月" + d.getDayOfMonth() + "日"; }
    /** Provider permissions describe eligibility at sampling time. Balances do not identify a billing route. */
    private static String codexRouteLabel(JSONObject route) {
        if (route == null) return "使用路径待确认";
        Object ordinary = route.opt("defaultAllowed"), points = route.opt("pointsAllowed");
        if (Boolean.TRUE.equals(ordinary)) return "套餐可用";
        if (!Boolean.FALSE.equals(ordinary)) return "使用路径待确认";
        if (Boolean.TRUE.equals(points)) return "预计使用 Points";
        if (!Boolean.FALSE.equals(points)) return "使用路径待确认";
        Object reserve = route.opt("reserveAllowed");
        if (Boolean.TRUE.equals(reserve)) return "套餐和 Points 均不可用";
        return Boolean.FALSE.equals(reserve) ? "无可用路径" : "使用路径待确认";
    }
    /** How long the Token cards and page wait before reading again: the server's refreshAfterSeconds within 15 s – 5 min, else 30 s. */
    static long refreshMs(JSONObject data) { int s = data == null ? 30 : data.optInt("refreshAfterSeconds", 30); return Math.max(15, Math.min(300, s <= 0 ? 30 : s)) * 1000L; }
    static Double remaining(JSONObject window) {
        Object v = window.opt("remainingPercent");
        if (!(v instanceof Number) || window.optBoolean("unlimited", false)) return null;
        double amount = ((Number) v).doubleValue();
        return Double.isFinite(amount) && amount >= 0 && amount <= 100 ? amount : null;
    }
    private static JSONObject find(List<JSONObject> windows, Set<String> ids, Set<String> labels) {
        for (JSONObject w : windows) if (ids.contains(String.valueOf(w.opt("id")))) return w;
        for (JSONObject w : windows) if (labels.contains(String.valueOf(w.opt("label")).replaceAll("\\s", ""))) return w;
        return null;
    }
    static String status(String s) {
        switch (s == null ? "" : s) {
            case "collection_paused": return "已关闭采集";
            case "connected": return "已更新";
            case "stale": return "待更新";
            case "needs_auth": return "待授权";
            case "unavailable": return "暂不可用";
            case "not_configured": return "待接入";
            default: return "状态未知";
        }
    }
    /** Severity of a remaining share: 1 healthy, 2 low, 3 nearly exhausted; 0 when unknown. */
    static int level(Double remainingPercent) {
        if (remainingPercent == null || remainingPercent.isNaN()) return 0;
        return remainingPercent >= 50 ? 1 : remainingPercent >= 20 ? 2 : 3;
    }
    /** Lit cells of the 看板's ten-cell meter, one per 10%: any balance left lights at least one, only a full one lights all ten. */
    static int segments(Double remainingPercent) {
        if (remainingPercent == null || remainingPercent.isNaN() || remainingPercent <= 0) return 0;
        if (remainingPercent >= 100) return 10;
        return Math.max(1, Math.min(9, (int) Math.round(remainingPercent / 10)));
    }
    /**
     * "即将重置": a fresh reading, the window resets within 24 h, at least 20% is left, and more is left than the
     * remaining share of the period, so quota is about to go unused. Stale readings never raise it.
     */
    /** "3 小时 20 分后重置" style countdown; null when past or unknown. */
    /** A weekly reset in days: "3 天后重置", "1 天 5 小时后重置"; under a day, the usual countdown. */
    static String days(long resetsAtMs, long nowMs) {
        if (resetsAtMs <= nowMs) return null; long hours = (resetsAtMs - nowMs) / 3_600_000L;
        if (hours < 24) return countdown(resetsAtMs, nowMs);
        return hours / 24 + " 天" + (hours % 24 == 0 ? "" : " " + hours % 24 + " 小时") + "后重置";
    }
    static String countdown(long resetsAtMs, long nowMs) {
        if (resetsAtMs <= 0 || resetsAtMs <= nowMs) return null; long minutes = (resetsAtMs - nowMs) / 60_000L;
        if (minutes < 60) return Math.max(1, minutes) + " 分钟后重置";
        long hours = minutes / 60; if (hours < 48) return hours + " 小时" + (minutes % 60 == 0 ? "" : " " + minutes % 60 + " 分") + "后重置";
        return (hours / 24) + " 天后重置";
    }

    // ---- The tokens.robby.wang 账号额度 tile (renderOverview), field by field ----

    /** The page's sections in the web's order; accounts never move between them when their readings change. */
    static final List<String> SECTIONS = List.of("OpenAI", "Claude", "Grok", "Cursor", "TodayAI", "Gemini", "Antigravity", "其他");
    private static final Map<String, String> PRODUCT_NAMES = Map.of("codex", "Codex", "claude", "Claude", "grok", "Grok Build", "grok-bot", "Grok Bot",
            "cursor", "Cursor", "today-cn", "TodayAI 中国版", "today-global", "TodayAI 全球版", "antigravity", "Antigravity", "chatgpt-dots", "ChatGPT Dots", "chatgpt-chat", "ChatGPT 聊天");
    private static final Map<String, String> IDENTITY_PRODUCTS = Map.of("codex", "ChatGPT", "claude", "Claude", "grok", "Grok Build", "grok-bot", "Grok Bot",
            "cursor", "Cursor", "today-cn", "TodayAI 中国版", "today-global", "TodayAI 全球版", "antigravity", "Antigravity");
    private static final Map<String, String> CLAUDE_CARDS = Map.of("full", "完整重置卡", "five_hour", "5 小时重置卡", "weekly", "每周重置卡");
    private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("MM/dd HH:mm"), LONG = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm");

    /** Only connected-or-once-connected accounts, never the two ChatGPT entries or empty secondary slots. */
    static boolean shownOnPage(JSONObject a) {
        return shownOnPage(a, null);
    }
    static boolean shownOnPage(JSONObject a, JSONObject catalogEntry) {
        if (a == null) return false;
        Object defVis = a.has("defaultVisible") ? a.opt("defaultVisible") : catalogEntry == null ? null : catalogEntry.opt("defaultVisible");
        if (defVis instanceof Boolean) return (Boolean) defVis;
        String product = String.valueOf(a.opt("product"));
        return !"not_configured".equals(a.opt("status")) && !"chatgpt-dots".equals(product) && !"chatgpt-chat".equals(product);
    }
    static boolean calendarEligible(JSONObject a, JSONObject catalogEntry) {
        if (a == null || isCollectionPaused(a)) return false;
        Object cal = a.has("calendarEligible") ? a.opt("calendarEligible") : catalogEntry == null ? null : catalogEntry.opt("calendarEligible");
        if (cal instanceof Boolean) return (Boolean) cal;
        return shownOnPage(a, catalogEntry) && !"api".equals(category(a, catalogEntry));
    }
    static boolean renewalEligible(JSONObject a, JSONObject catalogEntry) {
        if (a == null) return false;
        Object ren = a.has("renewalEligible") ? a.opt("renewalEligible") : catalogEntry == null ? null : catalogEntry.opt("renewalEligible");
        if (ren instanceof Boolean) return (Boolean) ren;
        String product = String.valueOf(a.opt("product")), id = a.optString("id", "");
        return !"chatgpt-dots".equals(product) && !"chatgpt-chat".equals(product)
            && !"chatgpt-dots".equals(id) && !"chatgpt-chat".equals(id)
            && !"api".equals(category(a, catalogEntry));
    }
    static String section(JSONObject a) {
        switch (TokenAccountOrder.providerKey(a)) {
            case "openai": return "OpenAI";
            case "anthropic": return "Claude";
            case "xai": return "Grok";
            case "cursor": return "Cursor";
            case "today": return "TodayAI";
            case "google": return "Gemini";
            case "antigravity": return "Antigravity";
            default: return "其他";
        }
    }
    /** Shared account weight, then the original source ID with ordinal comparison. */
    static final Comparator<JSONObject> SLOT_ORDER = TokenAccountOrder.ACCOUNT_ORDER;
    static String productName(JSONObject a) {
        return productName(a, null);
    }
    static String productName(JSONObject a, JSONObject catalogEntry) {
        if (a == null) return "Agent";
        String product = String.valueOf(a.opt("product"));
        String label = clean(a.opt("label"));
        String svc = catalogEntry == null ? clean(a.opt("serviceLabel")) : clean(catalogEntry.opt("serviceLabel"));
        if ("gemini-cli".equals(product) && ("Antigravity CLI".equals(label) || "Antigravity CLI".equals(svc))) {
            return "Antigravity CLI";
        }
        Integer num = accountNumber(a, catalogEntry);
        if ("antigravity".equals(product)) {
            return num != null && num > 0 ? "Antigravity " + num : "Antigravity";
        }
        if ("gemini-web".equals(product)) {
            return num != null && num > 0 ? "Gemini " + num : "Gemini";
        }
        if ("gemini-cli".equals(product)) return "Gemini CLI";
        if ("gemini-api".equals(product)) return "Gemini API";
        String name = PRODUCT_NAMES.get(product);
        return name != null ? name : !label.isEmpty() ? label : "Agent";
    }
    static Integer accountNumber(JSONObject a, JSONObject catalogEntry) {
        Object raw = a != null && a.opt("accountNumber") instanceof Number ? a.opt("accountNumber")
            : catalogEntry != null && catalogEntry.opt("accountNumber") instanceof Number ? catalogEntry.opt("accountNumber")
            : null;
        if (raw instanceof Number n && n.intValue() > 0) return n.intValue();
        String id = a == null ? "" : a.optString("id", "");
        if ("gemini-web".equals(id)) return 1;
        if ("gemini-web-3".equals(id)) return 2;
        if ("gemini-web-2".equals(id)) return 3;
        return null;
    }
    static String category(JSONObject a) {
        return category(a, null);
    }
    static String category(JSONObject a, JSONObject catalogEntry) {
        String supplied = a != null ? a.optString("category", "") : "";
        if (supplied.isEmpty() && catalogEntry != null) supplied = catalogEntry.optString("category", "");
        if ("coding".equals(supplied) || "chat".equals(supplied) || "api".equals(supplied)) return supplied;
        String product = a == null ? "" : String.valueOf(a.opt("product"));
        if ("gemini-api".equals(product)) return "api";
        if (List.of("chatgpt-dots", "chatgpt-chat", "today-cn", "today-global", "gemini-web").contains(product)) return "chat";
        return "coding";
    }
    static boolean isUnsubscribed(JSONObject a) {
        return isUnsubscribed(a, null);
    }
    static boolean isUnsubscribed(JSONObject a, JSONObject catalogEntry) {
        if (a != null && a.has("unsubscribed") && a.opt("unsubscribed") instanceof Boolean b) return b;
        return catalogEntry != null && Boolean.TRUE.equals(catalogEntry.opt("unsubscribed"));
    }
    static String widgetPriority(JSONObject a) {
        if (a == null) return null;
        String p = a.optString("widgetPriority", "");
        return List.of("pinned", "normal", "low", "hidden").contains(p) ? p : null;
    }
    static String subscriptionBadge(JSONObject a, JSONObject catalogEntry) {
        String state = a != null ? a.optString("subscriptionState", "") : "";
        if (state.isEmpty() && catalogEntry != null) state = catalogEntry.optString("subscriptionState", "");
        switch (state) {
            case "trial": return "试用中";
            case "canceled_active": return "已取消(未到期)";
            case "expired": return "已过期";
            case "free": return "免费版";
            case "included": return "已含订阅";
            case "internal": return "内部账号";
            default: return isUnsubscribed(a, catalogEntry) ? "未订阅" : null;
        }
    }
    static final long STALE_BANNER_MS = 2 * 3600_000L;
    /** True when the Tokens snapshot's generatedAt is missing or older than 2 hours. */
    static boolean isPayloadStale(JSONObject payload, long nowMs) {
        if (payload == null) return false;
        long gen = at(payload.opt("generatedAt"));
        return gen > 0 && (nowMs - gen > STALE_BANNER_MS || gen > nowMs + 60_000L);
    }
    static String staleBannerText(JSONObject payload, long nowMs, ZoneId zone) {
        if (!isPayloadStale(payload, nowMs)) return null;
        long gen = at(payload.opt("generatedAt"));
        long mins = Math.max(120, (nowMs - gen) / 60_000L);
        String age = mins >= 1440 ? (mins / 1440) + " 天前" : (mins / 60) + " 小时前";
        return "额度数据已超过 2 小时未更新（采集于 " + shortTime(gen, zone) + " · " + age + "），以下仅为最近缓存";
    }
    /** Renewal ledger helpers (`续费台账`). */
    static String renewalStatusText(JSONObject renewal, String fallbackState) {
        String status = renewal == null ? "" : renewal.optString("status", "");
        if (status.isEmpty()) status = fallbackState == null ? "" : fallbackState;
        switch (status) {
            case "active": return "订阅中";
            case "trial": return "试用中";
            case "included": return "已含订阅";
            case "internal": return "内部账号";
            case "canceled":
            case "canceled_active": return "已取消";
            case "expired": return "已到期";
            case "free": return "免费版";
            default: return "未登记";
        }
    }
    static String formatUsdMinor(long minor) {
        return "US$" + new java.text.DecimalFormat(minor % 100 == 0 ? "#,##0" : "#,##0.00").format(minor / 100.0);
    }
    static String renewalAmountText(JSONObject a, JSONObject renewal) {
        if (renewal != null) {
            Object minor = renewal.opt("amountMinor");
            String currency = renewal.optString("currency", "USD");
            String interval = renewal.optString("interval", "month");
            String suffix = "year".equals(interval) ? "/年" : "one_time".equals(interval) ? " 买断" : "/月";
            if (minor instanceof Number && ((Number) minor).longValue() > 0 && "USD".equals(currency)) {
                String base = formatUsdMinor(((Number) minor).longValue()) + suffix;
                Object post = renewal.opt("postTrialAmountMinor");
                if ("trial".equals(renewal.opt("status")) && post instanceof Number && ((Number) post).longValue() > 0) {
                    base += "（试用到期后 " + formatUsdMinor(((Number) post).longValue()) + suffix + "）";
                }
                return base;
            }
            if ("included".equals(renewal.opt("status"))) return "已含订阅";
            if ("free".equals(renewal.opt("status"))) return "免费";
        }
        return monthly(a);
    }
    private static String clean(Object v) { return v instanceof String ? ((String) v).replaceAll("[\\u0000-\\u001f\\u007f-\\u009f]", " ").trim() : ""; }
    private static String meaningful(Object v) { String s = clean(v); return !s.isEmpty() && !s.matches("(?iu).*((账号|账户)\\s*[一二三四五六七八九十百零〇\\d]+|\\baccount\\s*[-#]?\\s*\\d+\\b).*") ? s : ""; }
    /** The account's email for the 总览 board's small line, or null when the collector reports none. */
    static String boardEmail(JSONObject a) {
        JSONObject profile = a.optJSONObject("profile");
        String email = profile == null ? "" : clean(profile.opt("email"));
        return email.isEmpty() ? null : email;
    }
    /** The board's small second line: the email first, then Points or the weekly reset; null when both are missing. */
    static String boardSubline(String email, String extras) {
        if (email == null) return extras;
        return extras == null ? email : email + " · " + extras;
    }
    /** The tile's title: the email, else a meaningful name such as 手机尾号 5320, else the product with 身份待核实. */
    static String displayName(JSONObject a) {
        JSONObject profile = a.optJSONObject("profile");
        String email = profile == null ? "" : clean(profile.opt("email"));
        if (!email.isEmpty()) return email;
        String name = profile == null ? "" : meaningful(profile.opt("name"));
        if (!name.isEmpty()) return name;
        String label = meaningful(a.opt("label"));
        if (!label.isEmpty() && !IDENTITY_PRODUCTS.containsValue(label) && !label.equals("ChatGPT Codex") && !label.equals("Codex")) return label;
        String product = IDENTITY_PRODUCTS.get(String.valueOf(a.opt("product")));
        return (product != null ? product : clean(a.opt("provider")).isEmpty() ? "账号" : clean(a.opt("provider"))) + ("not_configured".equals(a.opt("status")) ? " 待连接" : " 身份待核实");
    }
    private static long at(Object v) { if (!(v instanceof String)) return -1; try { return Instant.parse((String) v).toEpochMilli(); } catch (RuntimeException e) { return -1; } }
    /** Only a literal false stops collection; absent fields keep the legacy presentation. */
    static boolean isCollectionPaused(JSONObject a) {
        JSONObject collection = a == null ? null : a.optJSONObject("collection");
        return collection != null && Boolean.FALSE.equals(collection.opt("enabled"));
    }
    /** Source time describes the saved reading; checkedAt and collection.changedAt are not reading times. */
    static String lastReadingLine(JSONObject a, ZoneId zone) {
        long seen = at(a.opt("sourceCollectedAt"));
        if (seen < 0) seen = at(a.opt("lastSuccessAt"));
        return "上次读数：" + (seen < 0 ? "未提供" : longTime(seen, zone));
    }
    private static List<JSONObject> windows(JSONObject a) {
        List<JSONObject> out = new ArrayList<>(); JSONArray all = a.optJSONArray("windows");
        if (all != null) for (int i = 0; i < all.length(); i++) { JSONObject w = all.optJSONObject(i); if (w != null) out.add(w); }
        return out;
    }
    /** A cached Codex board still has to age its source and window readings between requests. */
    static String boardStatus(JSONObject account, long now) {
        if (isCollectionPaused(account)) return "collection_paused";
        if (!"codex".equals(account.opt("product"))) return account.optString("status");
        return effectiveStatus(account, now);
    }
    // Persist only these time boundaries in a widget row, without account identifiers.
    static long readingValidFrom(JSONObject a) {
        long latest = at(a.opt("lastSuccessAt"));
        if ("codex".equals(a.opt("product"))) latest = Math.max(latest, at(a.opt("sourceCollectedAt")));
        return latest < 0 ? Long.MAX_VALUE : latest - 60_000L;
    }
    static long readingValidUntil(JSONObject a) {
        long oldest = at(a.opt("lastSuccessAt"));
        boolean codex = "codex".equals(a.opt("product"));
        if (codex) oldest = Math.min(oldest, at(a.opt("sourceCollectedAt")));
        if (oldest < 0 || oldest > Long.MAX_VALUE - 120_000L) return -1;
        long end = oldest + 120_000L;
        for (JSONObject w : windows(a)) {
            if (codex && "reserve".equals(w.opt("quotaGroup"))) continue;
            long reset = at(w.opt("resetsAt"));
            if (reset >= 0) end = Math.min(end, reset - 1);
        }
        return end;
    }
    /** Shared board/detail freshness: Codex also needs a recent source reading, independently of collection success. */
    static String effectiveStatus(JSONObject a, long now) {
        if (isCollectionPaused(a)) return "collection_paused";
        String s = String.valueOf(a.opt("status"));
        if (!List.of("connected", "stale", "needs_auth", "unavailable", "not_configured").contains(s)) return "unavailable";
        if (!s.equals("connected")) return s;
        if (now < readingValidFrom(a) || now > readingValidUntil(a)) return "stale";
        return s;
    }
    // Only balances use downward rounding. Keep costs and burn rates independent.
    static String number(double v) {
        if (!Double.isFinite(v) || v < 0) return "—";
        if (v == 0) return "0";
        if (v < 0.01) return "<0.01";
        java.text.DecimalFormat f = new java.text.DecimalFormat("#,##0.##");
        return f.format(java.math.BigDecimal.valueOf(v).setScale(2, java.math.RoundingMode.DOWN));
    }
    static String compactPercent(double v) {
        if (!Double.isFinite(v) || v < 0 || v > 100) return "—";
        return (v > 0 && v < 1 ? "<1" : Integer.toString((int) v)) + "%";
    }
    private static JSONObject mainWindow(JSONObject a) {
        for (JSONObject w : windows(a)) if ("default".equals(w.opt("quotaGroup"))) return w;
        List<JSONObject> all = windows(a); return all.isEmpty() ? null : all.get(0);
    }
    /** The big value in the tile's corner. Claude says 已更新 there, its balances follow below. */
    static String headline(JSONObject a, long now) {
        if (isCollectionPaused(a)) return "已关闭采集";
        String status = effectiveStatus(a, now);
        if (!status.equals("connected")) return "unsupported".equals(a.opt("reason")) ? "暂无额度接口" : "duplicate".equals(a.opt("reason")) ? "重复账号" : status(status);
        if ("claude".equals(a.opt("product"))) return "已更新";
        JSONObject w = mainWindow(a);
        if (w == null) return "未知";
        if (Boolean.TRUE.equals(w.opt("unlimited"))) return "不限量";
        Double pc = remaining(w); if (pc != null && pc >= 0 && pc <= 100) return number(pc) + "%";
        Object left = w.opt("remaining"); if (left instanceof Number) return number(((Number) left).doubleValue()) + (w.opt("unit") instanceof String && !"percent".equals(w.opt("unit")) ? " " + w.opt("unit") : "");
        return "未知";
    }
    /** 参考 / 续费 / 月付 US$… from the monthly cost, 已含订阅 when included, 月付 — when unknown. */
    static String monthly(JSONObject a) {
        JSONObject cost = a.optJSONObject("monthlyCost");
        if (cost != null && "included".equals(cost.opt("basis"))) return "已含订阅";
        Object minor = cost == null ? null : cost.opt("amountMinor");
        if (cost == null || !"USD".equals(cost.opt("currency")) || !(minor instanceof Number) || ((Number) minor).longValue() < 0) return "月付 —";
        long m = ((Number) minor).longValue();
        String amount = "US$" + new java.text.DecimalFormat(m % 100 == 0 ? "#,##0" : "#,##0.00").format(m / 100.0);
        Object basis = cost.opt("basis");
        return ("official-price".equals(basis) ? "参考 " : "confirmation".equals(basis) ? "续费 " : "月付 ") + amount;
    }
    /** The plan, without its brand prefix; a ChatGPT Pro tier shows its usage multiplier (Pro 500 is 25x). */
    static String plan(JSONObject a) {
        JSONObject sub = a.optJSONObject("subscription");
        String plan = sub == null ? "" : clean(sub.opt("planName"));
        if (plan.isEmpty()) return "—";
        if ("codex".equals(a.opt("product"))) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("^ChatGPT Pro (100|200|500)$").matcher(plan);
            if (m.matches()) {
                String tier = m.group(1); Object observed = sub.opt("planMultiplier");
                List<Integer> supported = tier.equals("200") ? List.of(10, 20) : tier.equals("500") ? List.of(25) : List.of(5, 10);
                Integer multiplier = observed instanceof Number && supported.contains(((Number) observed).intValue()) ? ((Number) observed).intValue() : tier.equals("500") ? 25 : null;
                if (multiplier != null) plan = "ChatGPT Pro " + multiplier + "x";
            }
        }
        return plan.replaceFirst("^(ChatGPT |SuperGrok |Claude |TodayAI )", "");
    }
    /** The tile's two small balances: Codex Points and reset cards, Claude its 5-hour and weekly balances. */
    static List<String[]> balances(JSONObject a, long now) {
        boolean historical = !effectiveStatus(a, now).equals("connected");
        if ("codex".equals(a.opt("product"))) {
            JSONObject credits = a.optJSONObject("credits"), cards = a.optJSONObject("resetCredits");
            String points = credits == null ? "未提供" : Boolean.TRUE.equals(credits.opt("unlimited")) ? "不限量" : credits.opt("remaining") instanceof Number ? number(((Number) credits.opt("remaining")).doubleValue()) : "未提供";
            return List.of(new String[] {historical && credits != null ? "上次 Points" : "Points 点数", points},
                    new String[] {isCollectionPaused(a) ? "上次重置卡" : "重置卡", cards != null && cards.opt("available") instanceof Number ? ((Number) cards.opt("available")).intValue() + " 张" : "未提供"});
        }
        if ("claude".equals(a.opt("product"))) {
            List<String[]> out = new ArrayList<>(); JSONObject five = null, week = null;
            for (Period p : boardWindows(a)) { if ("5 小时".equals(p.label)) five = p.window; if ("每周".equals(p.label)) week = p.window; }
            for (Object[] row : new Object[][] {{"5 小时余额", five}, {"每周总量余额", week}}) {
                JSONObject w = (JSONObject) row[1]; Double pc = w == null ? null : remaining(w);
                out.add(new String[] {(String) row[0], pc == null ? "未提供" : (historical ? "上次 " : "") + number(pc) + "%"});
            }
            return out;
        }
        return List.of();
    }
    /** The web's usagePace: on a day-or-longer window, used at least 10 points less than time elapsed. */
    static String pace(JSONObject a, long now) {
        if (!effectiveStatus(a, now).equals("connected")) return null;
        for (JSONObject w : windows(a)) {
            long start = at(w.opt("startsAt")), end = at(w.opt("resetsAt")); Double pc = remaining(w);
            if (start < 0 || end < 0 || pc == null || pc < 0 || pc > 100 || end <= now || start > now || end <= start) continue;
            long duration = end - start, elapsed = now - start;
            if (duration < 86_400_000L || elapsed < Math.min(86_400_000L, duration / 4)) continue;
            double expected = elapsed * 100.0 / duration, used = 100 - pc;
            if (expected - used >= 10) return end - now <= 86_400_000L && pc >= 20 ? "即将重置" : "使用偏慢";
        }
        return null;
    }
    /** Reset deadlines: Claude's 5-hour and weekly resets, otherwise the next reset of any window. */
    static List<String> resetLines(JSONObject a, ZoneId zone) { return resetLines(a, zone, System.currentTimeMillis()); }
    static List<String> resetLines(JSONObject a, ZoneId zone, long now) {
        if (isCollectionPaused(a)) return List.of();
        if ("claude".equals(a.opt("product"))) {
            JSONObject five = null, week = null;
            for (Period p : boardWindows(a)) { if ("5 小时".equals(p.label)) five = p.window; if ("每周".equals(p.label)) week = p.window; }
            return List.of("5 小时重置：" + shortTime(five == null ? -1 : at(five.opt("resetsAt")), zone), "每周重置：" + shortTime(week == null ? -1 : at(week.opt("resetsAt")), zone));
        }
        List<Long> resets = new ArrayList<>(); for (JSONObject w : windows(a)) { long r = at(w.opt("resetsAt")); if (r >= 0) resets.add(r); }
        if (resets.isEmpty()) return List.of("额度重置：未提供");
        java.util.Collections.sort(resets); long next = resets.get(resets.size() - 1);
        for (long r : resets) if (r > now) { next = r; break; }
        return List.of("额度重置： " + shortTime(next, zone));
    }
    private static String shortTime(long ms, ZoneId zone) { return ms < 0 ? "未提供" : SHORT.format(Instant.ofEpochMilli(ms).atZone(zone)); }
    private static String longTime(long ms, ZoneId zone) { return LONG.format(Instant.ofEpochMilli(ms).atZone(zone)); }

    /** 重置卡明细 for Codex, Claude and TodayAI: heading, notes, and one entry per card. */
    static final class Cards {
        /** {@code items}: name, state, expiry, granted. {@code pending} follows the list, as on the web; null when none. */
        final String heading, pending; final List<String> notes; final List<String[]> items;
        Cards(String heading, List<String> notes, List<String[]> items, String pending) { this.heading = heading; this.notes = notes; this.items = items; this.pending = pending; }
    }
    static Cards cards(JSONObject a, ZoneId zone, long now) {
        String product = String.valueOf(a.opt("product"));
        if (!List.of("codex", "claude", "today-cn", "today-global").contains(product)) return null;
        JSONObject data = cardData(a); String source = observation(a); boolean web = "official-web".equals(source), reported = "owner-confirmed".equals(source);
        // An official-site reading is a snapshot: older than five minutes it reads as the last record, as on the web.
        boolean historical = !effectiveStatus(a, now).equals("connected") || web && now - at(data.opt("detailsAt")) > 5 * 60_000L;
        List<String[]> items = new ArrayList<>(); int unused = 0;
        JSONArray list = data == null ? null : data.optJSONArray("cards");
        if (list != null) for (int i = 0; i < list.length(); i++) {
            JSONObject c = list.optJSONObject(i); if (c == null) continue;
            long expires = at(c.opt("expiresAt")), granted = at(c.opt("grantedAt")); String status = String.valueOf(c.opt("status"));
            String state = status.equals("available") && expires >= 0 && expires <= now ? "已过期"
                    : Map.of("available", "未使用", "redeemed", "已使用", "expired", "已过期", "redeeming", "使用中").getOrDefault(status, "待确认");
            if (state.equals("未使用")) unused++;
            long starts = at(c.opt("startsAt")); String kind = "claude".equals(product) ? CLAUDE_CARDS.get(String.valueOf(c.opt("resetType"))) : null;
            items.add(new String[] {(kind != null ? kind : "重置卡") + " " + (items.size() + 1), state, expires >= 0 ? longTime(expires, zone) + " 到期" : "到期时间未提供",
                    granted >= 0 ? longTime(granted, zone) + " 领取" : starts >= 0 ? longTime(starts, zone) + " 起可用" : "领取时间未提供"});
        }
        List<String> notes = new ArrayList<>();
        Integer available = null;
        Object count = data == null ? null : data.opt("available");
        if (count instanceof Number) {
            try {
                int value = new java.math.BigDecimal(count.toString()).intValueExact();
                if (value >= 0) available = value;
            } catch (NumberFormatException | ArithmeticException ignored) { /* Unknown count. */ }
        }
        long seen = data == null ? -1 : at(data.opt("detailsAt"));
        // A user-reported count stays its own branch even when the number is missing, so it never reads as web-verified.
        if (reported) notes.add((available != null ? "你确认有 " + available + " 张，待自动核验" : "你确认的重置卡待自动核验") + (seen >= 0 ? "（" + DateTimeFormatter.ofPattern("MM/dd").format(Instant.ofEpochMilli(seen).atZone(zone)) + "）" : ""));
        else if (web && seen >= 0) notes.add("官网核验：" + longTime(seen, zone));
        if (data != null && data.opt("applicable") instanceof Number) notes.add((web ? "核验时" : "当前") + "可使用 " + ((Number) data.opt("applicable")).intValue() + " 张");
        if (data == null) notes.add("重置卡明细暂未读取");
        else if (items.isEmpty()) notes.add(available == null ? "重置卡数量未提供" : available > 0 ? "共有 " + available + " 张，逐张明细暂未读取" : "暂无可用卡片");
        String pending = !reported && available != null && !items.isEmpty() && available > unused ? "部分可用卡明细待更新" : null;
        return new Cards("重置卡明细" + (historical && data != null && !reported ? "（上次记录）" : ""), notes, items, pending);
    }
}

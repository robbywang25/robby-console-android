package wang.robby.console.android;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Paint;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.lang.ref.WeakReference;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/**
 * The 心力球 page, in two views. 看板: the recording switch and its state, today at a glance, the 待办 still open this
 * week and a week of recording. 记录: one day's timeline of 关键事项 and 待办 as DeepSeek arranged it and the
 * transcript it came from. The keys and services are on their own page behind the header's gear. Everything shown
 * is read from this phone.
 */
final class MindBallPage {
    private MindBallPage() {}
    interface Host {
        void mindBallSwitch(boolean on);
        void tiboFix(String what);
        void mindBallSendToFlobo(String roundId, String content, Runnable onSent, java.util.function.Consumer<String> onError);
    }
    /** The sub-route of 心力球设置, kept where the ledger keeps its project. */
    static final String SETTINGS = "settings";
    /** The day being read and the view shown; process memory only, back to today's 看板 on a new launch. */
    private static String selected;
    private static boolean board = true;
    private static final Set<String> OPEN = new HashSet<>();
    private static WeakReference<LinearLayout> shown = new WeakReference<>(null);

    /** Redraws whichever page is in view when a recording, a transcript or a sync lands. */
    private static void listen(LinearLayout container, boolean settings) {
        shown = new WeakReference<>(container);
        MindBall.listener = () -> { LinearLayout c = shown.get(); if (c == null || !c.isAttachedToWindow()) return; if (settings) renderSettings(c.getContext(), c); else render(c.getContext(), c); };
    }

    static void render(Context ctx, LinearLayout container) {
        listen(container, false);
        container.removeAllViews();
        ConsoleTheme t = new ConsoleTheme(ctx); boolean preview = PreviewMode.isBuild();
        views(ctx, t, container);
        if (board) { board(ctx, t, container, preview); return; }
        List<String> days = recordDays(preview ? List.of(MindBall.today()) : MindBall.days(ctx), MindBall.today());
        if (selected == null || !days.contains(selected)) selected = MindBall.today();
        JSONObject day = preview ? PreviewMode.mindBall() : MindBall.day(ctx, selected);
        if (days.size() > 1) dayChips(ctx, t, container, days);
        String readError = MindBall.readError(day);
        if (!readError.isEmpty()) { container.addView(t.info(List.of(selected + "：" + readError))); return; }
        timeline(ctx, t, container, day);
        transcript(ctx, t, container, day);
    }
    /** 心力球设置: the keys, services, notice and sync, then how recording works and the clear-all. */
    static void renderSettings(Context ctx, LinearLayout container) {
        listen(container, true);
        container.removeAllViews();
        ConsoleTheme t = new ConsoleTheme(ctx); boolean preview = PreviewMode.isBuild();
        settings(ctx, t, container, preview);
        container.addView(t.info(List.of(
            "录音只在「心力球」开启时进行：系统状态栏会显示麦克风标志，通知栏有一条「心力球正在录音」，点「停止录音」即可关掉。不想看到这条通知，可以在上方「录音通知」里隐藏，或直接在通知栏划掉。",
            "每 10 分钟一段；几乎没有说话声的片段直接删除，不上传。有说话的片段发给你设置的转写服务转成文字，转写成功后删除音频。",
            "文字最多每小时交给 DeepSeek 整理一次，生成当天的关键事项和待办；停止录音或下拉页面时立即整理。",
            "录音、文字和时间线只存在这台手机上 God 的私有目录里，保留 " + MindBall.KEEP_DAYS + " 天，不经过 God 服务器，也不随系统备份。两个 API Key 用 Android Keystore 加密保存。",
            "录音会录到身边其他人的声音。请事先告知对方，并遵守当地关于录音的法律。",
            "OPPO / ColorOS 需在 设置 → 应用 → God → 耗电管理 中允许后台行为；手机重启或 God 更新后，需要打开一次 God 才能继续录音。")));
        if (!preview) clearAll(ctx, t, container);
    }
    static void refresh() { Runnable r = MindBall.listener; if (r != null) r.run(); }

    /** 看板 | 记录, a two-part switch at the top of the page. */
    private static void views(Context ctx, ConsoleTheme t, LinearLayout parent) {
        LinearLayout bar = new LinearLayout(ctx); bar.setBackground(t.shape(t.soft, 99)); bar.setPadding(t.dp(3), t.dp(3), t.dp(3), t.dp(3));
        for (String label : List.of("看板", "记录")) {
            boolean on = label.equals("看板") == board; TextView seg = t.text(label, 14, on);
            seg.setTextColor(on ? t.ink : t.muted); seg.setGravity(Gravity.CENTER); seg.setMinHeight(t.dp(36));
            seg.setBackground(t.ripple(t.shape(on ? t.surface : android.graphics.Color.TRANSPARENT, 99), 99)); seg.setFocusable(true); seg.setClickable(true);
            seg.setSelected(on); seg.setContentDescription(label + (on ? "，已选中" : ""));
            seg.setOnClickListener(v -> { if (board == label.equals("看板")) return; board = !board; refresh(); });
            bar.addView(seg, new LinearLayout.LayoutParams(0, -2, 1));
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.bottomMargin = t.dp(10); parent.addView(bar, lp);
    }

    private static void board(Context ctx, ConsoleTheme t, LinearLayout parent, boolean preview) {
        Map<String, JSONObject> byDay = new HashMap<>(); String today = MindBall.today();
        if (preview) byDay.putAll(PreviewMode.mindBallWeek());
        else { String oldest = LocalDate.now(ZoneId.systemDefault()).minusDays(MindBallBoard.DAYS - 1).toString();
            for (String d : MindBall.days(ctx)) if (d.compareTo(oldest) >= 0) byDay.put(d, MindBall.day(ctx, d)); }
        JSONObject day = byDay.containsKey(today) ? byDay.get(today) : new JSONObject();
        control(ctx, t, parent, preview, day);
        todayCard(ctx, t, parent, day);
        for (Map.Entry<String, JSONObject> entry : byDay.entrySet()) {
            if (!entry.getKey().equals(today) && !MindBall.readError(entry.getValue()).isEmpty())
                parent.addView(t.info(List.of(entry.getKey() + "：" + MindBall.readError(entry.getValue()))));
        }
        MindBallBoard.Week week = MindBallBoard.week(byDay, LocalDate.now(ZoneId.systemDefault()));
        openTodos(ctx, t, parent, week);
        weekCard(ctx, t, parent, week);
    }
    private static void todayCard(Context ctx, ConsoleTheme t, LinearLayout parent, JSONObject day) {
        JSONObject tl = day.optJSONObject("timeline"); JSONArray segs = day.optJSONArray("segments"); JSONArray items = tl == null ? null : tl.optJSONArray("items");
        JSONObject marks = day.optJSONObject("done"); if (marks == null) marks = new JSONObject();
        LinearLayout c = t.card(parent); TextView h = t.text("今天", 15, true); h.setAccessibilityHeading(true); c.addView(h);
        String readError = MindBall.readError(day);
        if (!readError.isEmpty()) { c.addView(t.text(readError, 14, false)); return; }
        int events = 0, open = 0;
        if (items != null) for (int i = 0; i < items.length(); i++) { JSONObject it = items.optJSONObject(i); if (!"todo".equals(it.optString("kind"))) events++; else if (!marks.has(MindBall.todoKey(it))) open++; }
        LinearLayout figures = new LinearLayout(ctx); figures.setPadding(0, t.dp(10), 0, t.dp(4));
        figure(t, figures, "录音", MindBall.minutes(segs) + " 分钟"); figure(t, figures, "关键事项", tl == null ? "—" : String.valueOf(events)); figure(t, figures, "待办未完成", tl == null ? "—" : String.valueOf(open));
        c.addView(figures);
        String summary = tl == null ? "" : tl.optString("summary");
        if (!summary.isEmpty()) { TextView s = t.text(summary, 14, false); s.setTextColor(t.ink); s.setPadding(0, t.dp(6), 0, t.dp(2)); c.addView(s); }
        else { TextView e = t.text(segs == null || segs.length() == 0 ? "今天还没有转写好的录音。" : "已有 " + segs.length() + " 段录音，等待整理。", 14, false); e.setPadding(0, t.dp(6), 0, t.dp(2)); c.addView(e); }
        List<JSONObject> latest = MindBallBoard.latestEvents(day, 3);
        if (!latest.isEmpty()) { TextView sub = t.text("最近的关键事项", 12, false); sub.setTextColor(t.faint); sub.setPadding(0, t.dp(10), 0, 0); c.addView(sub); }
        for (JSONObject it : latest) {
            LinearLayout r = new LinearLayout(ctx); r.setGravity(Gravity.TOP); r.setPadding(0, t.dp(6), 0, 0);
            TextView time = t.text(it.optString("time").isEmpty() ? "—" : it.optString("time"), 13, false); time.setTextColor(t.muted); time.setSingleLine(true); time.setMinWidth(t.dp(48)); time.setPadding(0, 0, t.dp(6), 0); r.addView(time, new LinearLayout.LayoutParams(-2, -2));
            TextView title = t.text(it.optString("title"), 14, false); title.setTextColor(t.ink); r.addView(title, new LinearLayout.LayoutParams(0, -2, 1)); c.addView(r);
        }
        if (segs != null && segs.length() > 0) {
            TextView more = t.text("查看今天的完整时间线", 14, false); more.setTextColor(t.accent); more.setGravity(Gravity.CENTER_VERTICAL); more.setMinHeight(t.dp(44)); more.setPadding(0, t.dp(6), 0, 0);
            more.setBackground(t.ripple(t.shape(android.graphics.Color.TRANSPARENT, 12), 12)); more.setFocusable(true); more.setClickable(true);
            more.setOnClickListener(v -> { selected = MindBall.today(); board = false; refresh(); }); c.addView(more);
        }
        String dayId = MindBall.today();
        String memoContent = formatDayMemoContent(dayId, day);
        if (memoContent != null) addFloboButton(ctx, t, c, dayId, memoContent);
    }
    private static void openTodos(Context ctx, ConsoleTheme t, LinearLayout parent, MindBallBoard.Week week) {
        LinearLayout c = t.card(parent); TextView h = t.text("未完成的待办" + (week.open.isEmpty() ? "" : " · " + week.open.size()), 15, true); h.setAccessibilityHeading(true); c.addView(h);
        TextView sub = t.text("近 " + MindBallBoard.DAYS + " 天 DeepSeek 整理出的待办，勾选后在当天的时间线里同样划掉", 12, false); sub.setTextColor(t.faint); sub.setPadding(0, t.dp(2), 0, t.dp(2)); c.addView(sub);
        if (week.open.isEmpty()) { TextView e = t.text(week.todos == 0 ? "还没有整理出待办。" : "都完成了。", 14, false); e.setPadding(0, t.dp(10), 0, t.dp(4)); c.addView(e); return; }
        int shown = Math.min(week.open.size(), 8);
        for (MindBallBoard.Todo todo : week.open.subList(0, shown)) {
            LinearLayout r = new LinearLayout(ctx); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(0, t.dp(8), 0, 0); r.setMinimumHeight(t.dp(48));
            LinearLayout body = new LinearLayout(ctx); body.setOrientation(LinearLayout.VERTICAL);
            TextView title = t.text(todo.title, 15, false); title.setTextColor(t.ink); body.addView(title);
            List<String> meta = new ArrayList<>(); meta.add(dayLabel(todo.day) + (todo.time.isEmpty() ? "" : " " + todo.time)); if (!todo.due.isEmpty()) meta.add("截止 " + todo.due);
            TextView m = t.text(String.join(" · ", meta), 12, false); m.setTextColor(todo.due.isEmpty() ? t.faint : t.accent); m.setPadding(0, t.dp(2), 0, 0); body.addView(m);
            r.addView(body, new LinearLayout.LayoutParams(0, -2, 1));
            CheckBox box = todoBox(ctx, todo.day, todo.key, todo.title, false);
            r.addView(box); c.addView(r);
        }
        if (week.open.size() > shown) { TextView more = t.text("还有 " + (week.open.size() - shown) + " 项，在「记录」里按天查看", 12, false); more.setTextColor(t.faint); more.setPadding(0, t.dp(8), 0, 0); c.addView(more); }
    }
    private static void weekCard(Context ctx, ConsoleTheme t, LinearLayout parent, MindBallBoard.Week week) {
        LinearLayout c = t.card(parent); TextView h = t.text("近 " + MindBallBoard.DAYS + " 天", 15, true); h.setAccessibilityHeading(true); c.addView(h);
        LinearLayout figures = new LinearLayout(ctx); figures.setPadding(0, t.dp(10), 0, t.dp(4));
        figure(t, figures, "录音", MindBallBoard.duration(week.totalMinutes())); figure(t, figures, "录音天数", week.recordedDays() + " / " + MindBallBoard.DAYS);
        figure(t, figures, "待办完成", week.done + " / " + week.todos); c.addView(figures);
        int peak = WechatDigestText.peakIndex(week.minutes); long most = peak < 0 ? 0 : week.minutes[peak];
        String description = "近 " + MindBallBoard.DAYS + " 天每日录音，最多 " + most + " 分钟，今天 " + week.minutes[MindBallBoard.DAYS - 1] + " 分钟";
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, t.dp(72)); cp.topMargin = t.dp(8);
        c.addView(new WechatBars(ctx, WechatDigestText.normalize(week.minutes), t.accent, t.line, MindBallBoard.DAYS - 1, description), cp);
        LinearLayout axis = new LinearLayout(ctx); axis.setPadding(0, t.dp(4), 0, 0);
        String[] labels = { dayLabel(week.days.get(0)), most > 0 ? "最多 " + most + " 分钟" : "", "今天" };
        for (int i = 0; i < 3; i++) { TextView a = t.text(labels[i], 11, false); a.setTextColor(t.faint); a.setSingleLine(true); a.setGravity(i == 0 ? Gravity.START : i == 1 ? Gravity.CENTER : Gravity.END); axis.addView(a, new LinearLayout.LayoutParams(-2, -2, 1)); }
        axis.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS); c.addView(axis);
        TextView foot = t.text("关键事项 " + week.events + " 条 · 共 " + week.segments + " 段录音 · 录音和记录保留 " + MindBall.KEEP_DAYS + " 天", 12, false); foot.setTextColor(t.faint); foot.setPadding(0, t.dp(8), 0, 0); c.addView(foot);
    }

    private static void control(Context ctx, ConsoleTheme t, LinearLayout parent, boolean preview, JSONObject today) {
        boolean on = !preview && MindBall.enabled(ctx), live = on && MindBall.recording; Host host = ctx instanceof Host ? (Host) ctx : null;
        LinearLayout c = t.card(parent);
        LinearLayout top = new LinearLayout(ctx); top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(t.tile("mic", 36), new LinearLayout.LayoutParams(t.dp(36), t.dp(36)));
        LinearLayout texts = new LinearLayout(ctx); texts.setOrientation(LinearLayout.VERTICAL); texts.setPadding(t.dp(12), 0, t.dp(8), 0);
        texts.addView(t.text("全天录音", 16, true));
        TextView state = t.text(preview ? "预览版不录音" : live ? "正在录音" : on ? "已开启 · 等待麦克风" : "未开启", 12, false);
        state.setTextColor(live ? t.success : on ? t.warning : t.muted); texts.addView(state);
        top.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        Switch toggle = new Switch(ctx); toggle.setChecked(on); toggle.setEnabled(!preview && host != null); toggle.setContentDescription("心力球全天录音");
        toggle.setOnCheckedChangeListener((v, checked) -> { if (host != null) host.mindBallSwitch(checked); v.post(MindBallPage::refresh); });
        top.addView(toggle); c.addView(top);
        if (preview) return;
        TextView status = t.text(MindBall.status(ctx, today != null ? today : MindBall.day(ctx, MindBall.today())), 12, false); status.setTextColor(t.faint); status.setPadding(0, t.dp(8), 0, 0); c.addView(status);
        if (live) {
            // The segment being recorded is not in the day yet: show how far it is, ticking while the page is in view.
            TextView now = t.text(MindBall.live(), 13, false); now.setTextColor(t.ink); now.setPadding(0, t.dp(6), 0, 0); c.addView(now);
            Runnable tick = new Runnable() { @Override public void run() { if (!now.isAttachedToWindow()) return; now.setText(MindBall.live()); now.postDelayed(this, 15_000L); } };
            now.postDelayed(tick, 15_000L);
        }
        List<String> problems = new ArrayList<>();
        if (!on) problems.add("全天录音还没开启：打开上方开关并允许麦克风后才会开始录音");
        else if (!MindBall.micAllowed(ctx)) problems.add("没有麦克风权限：在系统设置里为 God 允许麦克风");
        else if (!live) problems.add("已开启但还没在录音：重新打开一次 God 即可继续");
        if (!MindBall.hasSecret(ctx, MindBall.KEY_ASR)) problems.add("还没有填写转写服务的 API Key");
        if (!MindBall.hasSecret(ctx, MindBall.KEY_DEEPSEEK)) problems.add("还没有填写 DeepSeek API Key");
        // A missing key is already said above; its error only adds that the audio waits on the phone.
        String error = MindBall.lastError(ctx); if (!error.isEmpty() && !error.startsWith("未填写")) problems.add(error);
        for (String p : problems) {
            LinearLayout r = new LinearLayout(ctx); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(0, t.dp(8), 0, 0);
            View dot = t.dot(t.warning, 7); ((LinearLayout.LayoutParams) dot.getLayoutParams()).rightMargin = t.dp(8); r.addView(dot);
            TextView w = t.text(p, 13, false); w.setTextColor(t.ink); r.addView(w, new LinearLayout.LayoutParams(0, -2, 1)); c.addView(r);
        }
        Button now = t.button(MindBall.busy ? "正在转写和整理…" : "立即整理", () -> MindBall.processNow(ctx, null));
        now.setEnabled(!MindBall.busy); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = t.dp(12); c.addView(now, lp);
    }

    /** Every retained date is selectable, including a broken day outside the board's seven-day window. */
    static List<String> recordDays(List<String> saved, String today) {
        return MindBall.summaryDays(List.of(), saved, today);
    }
    private static void dayChips(Context ctx, ConsoleTheme t, LinearLayout parent, List<String> days) {
        HorizontalScrollView scroll = new HorizontalScrollView(ctx); scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(ctx); row.setPadding(t.dp(2), 0, t.dp(2), t.dp(10)); scroll.addView(row);
        for (String d : days) {
            boolean on = d.equals(selected); TextView chip = t.text(dayLabel(d), 13, on);
            chip.setTextColor(on ? 0xffffffff : t.ink); chip.setGravity(Gravity.CENTER); chip.setMinHeight(t.dp(36)); chip.setPadding(t.dp(14), 0, t.dp(14), 0);
            chip.setBackground(t.ripple(t.shape(on ? t.accent : t.soft, 99), 99)); chip.setFocusable(true); chip.setClickable(true); chip.setSelected(on);
            chip.setOnClickListener(v -> { selected = d; refresh(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.rightMargin = t.dp(8); row.addView(chip, lp);
        }
        parent.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
    }
    static String dayLabel(String day) {
        LocalDate d = LocalDate.parse(day), today = LocalDate.now(ZoneId.systemDefault());
        if (d.equals(today)) return "今天"; if (d.equals(today.minusDays(1))) return "昨天";
        return d.getMonthValue() + "月" + d.getDayOfMonth() + "日";
    }

    private static void timeline(Context ctx, ConsoleTheme t, LinearLayout parent, JSONObject day) {
        JSONObject tl = day.optJSONObject("timeline"); JSONArray segs = day.optJSONArray("segments");
        JSONArray items = tl == null ? null : tl.optJSONArray("items"); JSONObject marks = day.optJSONObject("done"); if (marks == null) marks = new JSONObject();
        LinearLayout c = t.card(parent);
        TextView h = t.text(dayLabel(selected) + "的时间线", 15, true); h.setAccessibilityHeading(true); c.addView(h);
        int events = 0, todos = 0, open = 0;
        if (items != null) for (int i = 0; i < items.length(); i++) { JSONObject it = items.optJSONObject(i); if ("todo".equals(it.optString("kind"))) { todos++; if (!marks.has(MindBall.todoKey(it))) open++; } else events++; }
        LinearLayout figures = new LinearLayout(ctx); figures.setPadding(0, t.dp(10), 0, t.dp(4));
        figure(t, figures, "关键事项", tl == null ? "—" : String.valueOf(events)); figure(t, figures, "待办未完成", tl == null ? "—" : open + " / " + todos);
        figure(t, figures, "录音", MindBall.minutes(segs) + " 分钟"); c.addView(figures);
        String summary = tl == null ? "" : tl.optString("summary"); if (!summary.isEmpty()) { TextView s = t.text(summary, 14, false); s.setTextColor(t.ink); s.setPadding(0, t.dp(6), 0, t.dp(2)); c.addView(s); }
        List<String> meta = new ArrayList<>();
        if (day.optLong("summarizedAt") > 0) meta.add("整理于 " + MindBall.clock(day.optLong("summarizedAt")) + (tl.optString("model").isEmpty() ? "" : " · " + tl.optString("model")));
        int fresh = MindBall.pendingSummarySegments(day);
        if (fresh > 0 && tl != null) meta.add(fresh + " 段新录音尚未整理");
        if (tl != null && tl.optBoolean("truncated")) meta.add("回复过长，时间线可能不完整");
        if (!meta.isEmpty()) { TextView m = t.text(String.join(" · ", meta), 12, false); m.setTextColor(t.faint); m.setPadding(0, t.dp(4), 0, 0); c.addView(m); }
        if (items == null || items.length() == 0) {
            TextView e = t.text(segs == null || segs.length() == 0 ? "这一天还没有转写好的录音。" : tl == null ? "已有 " + segs.length() + " 段录音，等待整理。" : "这一天没有需要记下的事项。", 14, false);
            e.setPadding(0, t.dp(12), 0, t.dp(4)); c.addView(e);
            String memo = formatDayMemoContent(selected, day);
            if (memo != null) addFloboButton(ctx, t, c, selected, memo);
            return;
        }
        for (int i = 0; i < items.length(); i++) item(ctx, t, c, items.optJSONObject(i), marks);
        String memo = formatDayMemoContent(selected, day);
        if (memo != null) addFloboButton(ctx, t, c, selected, memo);
    }
    private static void figure(ConsoleTheme t, LinearLayout band, String label, String value) {
        LinearLayout f = new LinearLayout(band.getContext()); f.setOrientation(LinearLayout.VERTICAL); f.setPadding(0, 0, t.dp(8), 0);
        TextView v = t.text(value, 20, true); v.setSingleLine(true); f.addView(v); TextView l = t.text(label, 12, false); l.setTextColor(t.faint); f.addView(l);
        // Columns start from their content's width, so a large font widens "5.3 小时" instead of breaking it.
        f.setContentDescription(label + " " + value); band.addView(f, new LinearLayout.LayoutParams(-2, -2, 1));
    }
    private static void item(Context ctx, ConsoleTheme t, LinearLayout parent, JSONObject it, JSONObject marks) {
        boolean todo = "todo".equals(it.optString("kind")); String key = MindBall.todoKey(it); boolean done = todo && marks.has(key);
        LinearLayout r = new LinearLayout(ctx); r.setGravity(Gravity.TOP); r.setPadding(0, t.dp(12), 0, 0); r.setMinimumHeight(t.dp(todo ? 48 : 38));
        TextView time = t.text(it.optString("time").isEmpty() ? "—" : it.optString("time"), 13, false); time.setTextColor(t.muted); time.setPadding(0, t.dp(1), 0, 0);
        // One line at any font size: the column grows instead of breaking "09:00" in two.
        time.setSingleLine(true); time.setMinWidth(t.dp(48)); time.setPadding(0, t.dp(1), t.dp(6), 0); r.addView(time, new LinearLayout.LayoutParams(-2, -2));
        View dot = t.dot(todo ? t.accent : t.faint, 8); LinearLayout.LayoutParams dl = (LinearLayout.LayoutParams) dot.getLayoutParams(); dl.topMargin = t.dp(7); dl.rightMargin = t.dp(10); r.addView(dot);
        LinearLayout body = new LinearLayout(ctx); body.setOrientation(LinearLayout.VERTICAL);
        TextView title = t.text(it.optString("title"), 15, false); title.setTextColor(done ? t.faint : t.ink);
        if (done) title.setPaintFlags(title.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG); body.addView(title);
        List<String> sub = new ArrayList<>(); sub.add(todo ? "待办" : "事项"); if (!it.optString("due").isEmpty()) sub.add("截止 " + it.optString("due"));
        TextView kind = t.text(String.join(" · ", sub), 12, false); kind.setTextColor(todo ? t.accent : t.faint); kind.setPadding(0, t.dp(2), 0, 0); body.addView(kind);
        if (!it.optString("detail").isEmpty()) { TextView d = t.text(it.optString("detail"), 13, false); d.setPadding(0, t.dp(2), 0, 0); body.addView(d); }
        r.addView(body, new LinearLayout.LayoutParams(0, -2, 1));
        if (todo) {
            CheckBox box = todoBox(ctx, selected, key, it.optString("title"), done);
            r.addView(box);
        }
        parent.addView(r);
    }

    private static CheckBox todoBox(Context ctx, String day, String key, String title, boolean done) {
        CheckBox box = new CheckBox(ctx); box.setChecked(done); box.setContentDescription("完成：" + title); box.setEnabled(!PreviewMode.isBuild());
        boolean[] saved = {done};
        box.setOnCheckedChangeListener((v, checked) -> {
            if (checked == saved[0]) return;
            if (MindBall.setDone(ctx, day, key, checked)) saved[0] = checked;
            else {
                v.setChecked(saved[0]);
                Toast.makeText(ctx, "待办状态没保存，请稍后再试", Toast.LENGTH_SHORT).show();
            }
            v.post(MindBallPage::refresh);
        });
        return box;
    }

    private static void transcript(Context ctx, ConsoleTheme t, LinearLayout parent, JSONObject day) {
        JSONArray segs = day.optJSONArray("segments"); if (segs == null || segs.length() == 0) return;
        LinearLayout c = t.card(parent); TextView h = t.text("录音原文 · " + segs.length() + " 段", 15, true); h.setAccessibilityHeading(true); c.addView(h);
        for (int i = segs.length() - 1; i >= 0; i--) {
            JSONObject s = segs.optJSONObject(i); String key = selected + "|" + s.optLong("start"); boolean open = OPEN.contains(key);
            LinearLayout r = new LinearLayout(ctx); r.setOrientation(LinearLayout.VERTICAL); r.setPadding(0, t.dp(10), 0, t.dp(4)); r.setMinimumHeight(t.dp(48));
            r.setBackground(t.ripple(t.shape(android.graphics.Color.TRANSPARENT, 12), 12)); r.setFocusable(true); r.setClickable(true);
            TextView when = t.text(MindBall.clock(s.optLong("start")) + "–" + MindBall.clock(s.optLong("end")), 12, false); when.setTextColor(t.faint); r.addView(when);
            TextView text = t.text(s.optString("text"), 14, false); text.setTextColor(t.ink); text.setTextIsSelectable(open);
            if (!open) { text.setMaxLines(2); text.setEllipsize(android.text.TextUtils.TruncateAt.END); }
            r.addView(text); r.setStateDescription(open ? "已展开" : "已收起");
            r.setOnClickListener(v -> { if (!OPEN.remove(key)) OPEN.add(key); refresh(); });
            c.addView(r);
            if (open) {
                String segRoundId = selected + "_" + s.optLong("start");
                String segMemo = formatSegmentMemoContent(selected, s);
                if (segMemo != null) addFloboButton(ctx, t, c, segRoundId, segMemo);
            }
        }
    }

    static String roundPrefKey(String roundId) {
        return "floboSent_" + (roundId == null ? "" : roundId.trim());
    }

    static boolean isSentToFlobo(Context ctx, String roundId) {
        if (ctx == null || roundId == null || roundId.trim().isEmpty()) return false;
        return MindBall.prefs(ctx).getBoolean(roundPrefKey(roundId), false);
    }

    static JSONObject quickMemoBody(String content) {
        if (content == null || content.trim().isEmpty()) throw new IllegalArgumentException("内容为空");
        String trimmed = content.trim();
        if (trimmed.length() > 5000) trimmed = trimmed.substring(0, 4997) + "…";
        try {
            return new JSONObject()
                .put("schemaVersion", 1)
                .put("content", trimmed)
                .put("tags", new JSONArray().put("心力球"));
        } catch (org.json.JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    static String formatDayMemoContent(String dayId, JSONObject day) {
        if (day == null) return null;
        JSONObject tl = day.optJSONObject("timeline");
        JSONArray segs = day.optJSONArray("segments");
        StringBuilder sb = new StringBuilder();
        sb.append("【心力球 · ").append(dayId == null ? "" : dayId).append("】\n");
        String summary = tl == null ? "" : tl.optString("summary", "").trim();
        if (!summary.isEmpty()) sb.append("\n").append(summary).append("\n");
        JSONArray items = tl == null ? null : tl.optJSONArray("items");
        if (items != null && items.length() > 0) {
            sb.append("\n要点与待办：\n");
            for (int i = 0; i < items.length() && i < 40; i++) {
                JSONObject it = items.optJSONObject(i);
                if (it == null) continue;
                String kind = "todo".equals(it.optString("kind")) ? "[待办] " : "- ";
                String time = it.optString("time", "");
                sb.append(kind).append(time.isEmpty() ? "" : time + " ").append(it.optString("title", "")).append("\n");
            }
        } else if (segs != null && segs.length() > 0) {
            sb.append("\n录音原文摘录：\n");
            for (int i = 0; i < segs.length() && i < 15; i++) {
                JSONObject s = segs.optJSONObject(i);
                if (s == null) continue;
                String txt = s.optString("text", "").trim();
                if (!txt.isEmpty()) sb.append("- ").append(MindBall.clock(s.optLong("start"))).append(" ").append(txt).append("\n");
            }
        } else {
            return null;
        }
        String res = sb.toString().trim();
        return res.length() <= 5000 ? res : res.substring(0, 4997) + "…";
    }

    static String formatSegmentMemoContent(String dayId, JSONObject seg) {
        if (seg == null) return null;
        String text = seg.optString("text", "").trim();
        if (text.isEmpty()) return null;
        String range = MindBall.clock(seg.optLong("start")) + "–" + MindBall.clock(seg.optLong("end"));
        String out = "【心力球 · " + (dayId == null ? "" : dayId) + " " + range + "】\n\n" + text;
        return out.length() <= 5000 ? out : out.substring(0, 4997) + "…";
    }

    private static void addFloboButton(Context ctx, ConsoleTheme t, LinearLayout card, String roundId, String content) {
        boolean sent = !PreviewMode.isBuild() && isSentToFlobo(ctx, roundId);
        Host host = ctx instanceof Host ? (Host) ctx : null;
        Button btn = t.button(sent ? "已入 Flobo ✓" : "投递 Flobo", null);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = t.dp(10);
        if (sent) {
            btn.setEnabled(false);
            btn.setTextColor(t.success);
        } else {
            btn.setOnClickListener(v -> {
                if (host == null) return;
                btn.setEnabled(false);
                btn.setText("正在投递 Flobo…");
                host.mindBallSendToFlobo(roundId, content,
                    () -> {
                        btn.setText("已入 Flobo ✓");
                        btn.setTextColor(t.success);
                    },
                    err -> {
                        btn.setEnabled(true);
                        btn.setText("投递 Flobo");
                        show(t, new AlertDialog.Builder(ctx).setTitle("投递 Flobo 未完成").setMessage(err).setPositiveButton("知道了", null));
                    });
            });
        }
        card.addView(btn, lp);
    }

    private static void settings(Context ctx, ConsoleTheme t, LinearLayout parent, boolean preview) {
        LinearLayout c = t.card(parent); TextView h = t.text("整理与转写", 15, true); h.setAccessibilityHeading(true); c.addView(h);
        setting(ctx, t, c, "DeepSeek API Key", preview ? "预览" : MindBall.hasSecret(ctx, MindBall.KEY_DEEPSEEK) ? "已填写" : "未填写", preview ? null : () -> keyDialog(ctx, t, "DeepSeek API Key", MindBall.KEY_DEEPSEEK, "在 platform.deepseek.com 创建，以 sk- 开头"));
        setting(ctx, t, c, "整理模型", preview ? MindBall.DEFAULT_MODEL : MindBall.model(ctx), preview ? null : () -> serviceDialog(ctx, t));
        setting(ctx, t, c, "转写服务", preview ? "api.siliconflow.cn" : host(MindBall.asrUrl(ctx)) + " · " + shortModel(MindBall.asrModel(ctx)), preview ? null : () -> serviceDialog(ctx, t));
        setting(ctx, t, c, "转写服务 API Key", preview ? "预览" : MindBall.hasSecret(ctx, MindBall.KEY_ASR) ? "已填写" : "未填写", preview ? null : () -> keyDialog(ctx, t, "转写服务 API Key", MindBall.KEY_ASR, "默认是硅基流动（cloud.siliconflow.cn）的 Key；可改用任何兼容 OpenAI /audio/transcriptions 的服务"));
        // Android requires the recording notification; only the person can switch its channel off, in system settings.
        Host host = ctx instanceof Host ? (Host) ctx : null;
        c = t.card(parent); h = t.text("通知与同步", 15, true); h.setAccessibilityHeading(true); c.addView(h);
        setting(ctx, t, c, "录音通知", preview ? "显示" : MindBall.noticeHidden(ctx) ? "已隐藏" : "显示", preview || host == null ? null : () -> { MindBall.channel(ctx); host.tiboFix("mindball"); });
        TextView hide = t.text("在系统设置里关掉「心力球录音中」即可隐藏，录音照常进行，状态栏仍有麦克风标志。也可以在通知栏划掉，本次录音不再弹出。", 12, false);
        hide.setTextColor(t.faint); hide.setPadding(0, t.dp(2), 0, t.dp(6)); c.addView(hide);
        if (preview) return;
        // The row says where things stand in a word or two; the line under it says why.
        String sync = AppSecretsSync.state(ctx); int cut = sync.indexOf('：');
        setting(ctx, t, c, "多台手机同步", sync.isEmpty() ? "检查中…" : cut < 0 ? sync : sync.substring(0, cut), () -> MindBall.syncAsync(ctx));
        TextView note = t.text(cut >= 0 ? sync.substring(cut + 1) : "两个 Key 和上面的服务设置会加密保存到你的 God 账号，登录同一账号的其他安卓手机会自动用上。", 12, false);
        note.setTextColor(t.faint); note.setPadding(0, t.dp(2), 0, t.dp(6)); c.addView(note);
    }
    private static void clearAll(Context ctx, ConsoleTheme t, LinearLayout parent) {
        LinearLayout c = t.card(parent);
        TextView clear = t.text("清除全部录音与记录", 15, false); clear.setTextColor(t.danger); clear.setGravity(Gravity.CENTER_VERTICAL); clear.setMinHeight(t.dp(48));
        clear.setBackground(t.ripple(t.shape(android.graphics.Color.TRANSPARENT, 12), 12)); clear.setFocusable(true); clear.setClickable(true);
        clear.setOnClickListener(v -> show(t, new AlertDialog.Builder(ctx).setTitle("清除全部录音与记录？").setMessage("会删除这台手机上心力球的全部音频、原文和时间线，无法恢复。开关和 API Key 保留。")
            .setNegativeButton("取消", null).setPositiveButton("清除", (d, w) -> MindBall.clearAll(ctx))));
        c.addView(clear);
    }
    private static void setting(Context ctx, ConsoleTheme t, LinearLayout parent, String label, String value, Runnable action) {
        LinearLayout r = new LinearLayout(ctx); r.setGravity(Gravity.CENTER_VERTICAL); r.setMinimumHeight(t.dp(48)); r.setContentDescription(label + "，" + value);
        TextView l = t.text(label, 15, false); l.setTextColor(t.ink); r.addView(l, new LinearLayout.LayoutParams(0, -2, 1));
        TextView v = t.text(value, 13, false); v.setSingleLine(true); v.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE); v.setMaxWidth(t.dp(180)); r.addView(v);
        if (action != null) {
            r.addView(t.icon("chevron", t.muted, 14)); r.setBackground(t.ripple(t.shape(android.graphics.Color.TRANSPARENT, 12), 12)); r.setFocusable(true); r.setClickable(true);
            r.setOnClickListener(x -> action.run());
        }
        parent.addView(r);
    }
    static String host(String url) { String s = url.replaceFirst("^https?://", ""); int slash = s.indexOf('/'); return slash < 0 ? s : s.substring(0, slash); }
    static String shortModel(String model) { int slash = model.lastIndexOf('/'); return slash < 0 ? model : model.substring(slash + 1); }

    private static EditText field(Context ctx, ConsoleTheme t, LinearLayout box, String label, String value, boolean secret) {
        TextView l = t.text(label, 12, false); l.setPadding(t.dp(2), t.dp(10), 0, t.dp(4)); box.addView(l);
        EditText e = new EditText(ctx); t.input(e); e.setText(value); e.setSingleLine(true);
        e.setInputType(secret ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        if (secret) e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        box.addView(e, new LinearLayout.LayoutParams(-1, -2)); return e;
    }
    private static LinearLayout box(Context ctx, ConsoleTheme t) { LinearLayout b = new LinearLayout(ctx); b.setOrientation(LinearLayout.VERTICAL); b.setPadding(t.dp(20), t.dp(4), t.dp(20), 0); return b; }
    /** The key is never shown again once saved: the field starts empty, and saving it empty removes the key. */
    private static void keyDialog(Context ctx, ConsoleTheme t, String title, String name, String hint) {
        LinearLayout b = box(ctx, t); TextView note = t.text(hint, 12, false); note.setPadding(t.dp(2), t.dp(4), 0, 0); b.addView(note);
        EditText key = field(ctx, t, b, MindBall.hasSecret(ctx, name) ? "新的 Key（留空并保存会删除已填写的 Key）" : "API Key", "", true);
        show(t, new AlertDialog.Builder(ctx).setTitle(title).setView(b).setNegativeButton("取消", (d, w) -> key.setText(""))
            .setPositiveButton("保存", (d, w) -> { MindBall.setSecret(ctx, name, key.getText().toString()); key.setText(""); AppSecretsSync.changed(ctx); MindBall.processAsync(ctx, false); refresh(); }));
    }
    private static void serviceDialog(Context ctx, ConsoleTheme t) {
        LinearLayout b = box(ctx, t);
        EditText model = field(ctx, t, b, "DeepSeek 整理模型（deepseek-flash 或 deepseek-v4-pro）", MindBall.model(ctx), false);
        EditText url = field(ctx, t, b, "转写服务地址（OpenAI 兼容，到 /v1 为止）", MindBall.asrUrl(ctx), false);
        EditText asr = field(ctx, t, b, "转写模型", MindBall.asrModel(ctx), false);
        show(t, new AlertDialog.Builder(ctx).setTitle("整理与转写").setView(b).setNegativeButton("取消", null).setNeutralButton("恢复默认", (d, w) -> { MindBall.configure(ctx, null, null, null); AppSecretsSync.changed(ctx); MindBall.syncAsync(ctx); refresh(); })
            .setPositiveButton("保存", (d, w) -> {
                String u = url.getText().toString().trim();
                if (!u.isEmpty() && !u.startsWith("https://")) { show(t, new AlertDialog.Builder(ctx).setTitle("地址需要以 https:// 开头").setMessage("录音只通过加密连接发送。").setPositiveButton("知道了", null)); return; }
                MindBall.configure(ctx, u, asr.getText().toString(), model.getText().toString()); AppSecretsSync.changed(ctx); MindBall.syncAsync(ctx); refresh(); }));
    }
    private static void show(ConsoleTheme t, AlertDialog.Builder builder) { AlertDialog d = builder.create(); d.show(); t.dialog(d); }
}

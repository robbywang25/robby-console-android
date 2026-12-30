package wang.robby.console.android;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.os.PersistableBundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONObject;
import java.util.function.Consumer;

/**
 * One cloud clipboard item's body, as on iOS: masked until 显示内容, read one item at a time from the reveal route,
 * hidden after at most a minute or when the source expires. The text lives only in these views; nothing is cached or written to disk.
 */
final class ClipboardReveal {
    private ClipboardReveal() {}
    /** Implemented by the host, which owns the API and the worker thread; both callbacks run on the main thread. */
    interface Host extends ClipboardActions.Host {
        ClipboardWindow clipboardWindow();
        void revealClipboard(ClipboardWindow.Read read, Consumer<String> shown, Consumer<String> failed);
        void checkClipboardVersion(ClipboardWindow.Read read, Consumer<ClipboardWindow.Version> ready, Consumer<String> failed);
        void submitClipboard(ClipboardWindow.Write write, Runnable done, Consumer<String> failed);
    }

    static final long LIFETIME_MS = 60_000L;
    static final int MAX_CHARACTERS = 200_000;

    static boolean validText(String text) {
        return text != null && text.length() <= 2 * MAX_CHARACTERS &&
                text.codePointCount(0, text.length()) <= MAX_CHARACTERS &&
                java.nio.charset.StandardCharsets.UTF_8.newEncoder().canEncode(text) &&
                text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 256 * 1024;
    }

    static boolean validId(String id) { return id != null && id.matches("[a-f0-9]{32}"); }
    static String route(String id) { if (!validId(id)) throw new IllegalArgumentException("条目无效"); return "clipboard/" + id + "/reveal"; }
    /** The reveal response's text, only when it is for exactly the item asked for. */
    static String content(JSONObject response, String id) {
        JSONObject item = response == null ? null : response.optJSONObject("item");
        Object text = item == null ? null : item.opt("content");
        if (!validId(id) || item == null || !id.equals(item.opt("id")) || !(text instanceof String) || !validText((String) text))
            throw new IllegalArgumentException("接口返回格式不匹配");
        return (String) text;
    }

    static void fill(Context context, ConsoleTheme theme, LinearLayout body, JSONObject item) {
        ClipboardWindow window = context instanceof Host host ? host.clipboardWindow() : null;
        ClipboardWindow.Row row = window == null ? null : window.row(item);
        if (row == null) {
            body.addView(note(context, theme, "记录有变化，请下拉刷新"));
            return;
        }
        body.addView(new Details(context, theme, window, row), new LinearLayout.LayoutParams(-1, -2));
    }

    /** Only the disclosure area is replaced when the text is hidden. */
    private static final class Details extends LinearLayout {
        private final Host host;
        private final ConsoleTheme theme;
        private final ClipboardWindow window;
        private final ClipboardWindow.Row row;
        private final LinearLayout disclosure, controls;
        private final TextView feedback;
        private final Button visibility;
        private ClipboardWindow.Read read;
        private TextView text;
        private Lifetime hide;
        private boolean reviewing;
        private String displayedHash;
        private final Runnable checkExpiry = this::updateExpiry;
        private android.app.AlertDialog trashDialog;

        Details(Context context, ConsoleTheme theme, ClipboardWindow window, ClipboardWindow.Row row) {
            super(context);
            this.host = (Host) context;
            this.theme = theme;
            this.window = window;
            this.row = row;
            setOrientation(VERTICAL);
            disclosure = new LinearLayout(context);
            disclosure.setOrientation(VERTICAL);
            addView(disclosure, new LayoutParams(-1, -2));
            controls = new LinearLayout(context);
            controls.setPadding(0, theme.dp(8), 0, 0);
            visibility = theme.button(row.isPublic() ? "设为私密" : "公开前预览", this::changeVisibility);
            controls.addView(visibility, new LayoutParams(0, -2, 1));
            Button trash = theme.button("移入回收站", this::askToTrash);
            trash.setTextColor(theme.actionInk(true));
            controls.addView(trash, spaced());
            addView(controls, new LayoutParams(-1, -2));
            feedback = note(context, theme, "");
            feedback.setVisibility(GONE);
            addView(feedback);
            masked();
        }

        private LayoutParams spaced() {
            LayoutParams params = new LayoutParams(0, -2, 1);
            params.leftMargin = theme.dp(8);
            return params;
        }

        private void message(String value) {
            feedback.setText(value);
            feedback.setTextColor(theme.actionInk(true));
            feedback.setVisibility(value.isEmpty() ? GONE : VISIBLE);
        }

        private void masked() {
            read = null;
            reviewing = false;
            displayedHash = null;
            if (hide != null) hide.detach();
            hide = null;
            text = null;
            disclosure.removeAllViews();
            visibility.setVisibility(VISIBLE);
            visibility.setEnabled(true);
            visibility.setText(row.isPublic() ? "设为私密" : "公开前预览");
            if (window.remaining(row) == 0) {
                controls.setVisibility(GONE);
                dismissDialog();
                message("");
                disclosure.addView(note(getContext(), theme, "已到期，请下拉刷新"));
                return;
            }
            controls.setVisibility(VISIBLE);
            LinearLayout bar = new LinearLayout(getContext());
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.addView(note(getContext(), theme, "正文已遮罩"), new LayoutParams(0, -2, 1));
            bar.addView(theme.button("显示内容", () -> show(false)));
            disclosure.addView(bar);
        }

        private void updateExpiry() {
            removeCallbacks(checkExpiry);
            if (!isShown()) return;
            long left = window.remaining(row);
            if (left <= 0) {
                if (read != null) read.dismiss();
                else masked();
            } else {
                postDelayed(checkExpiry, Math.min(left, 86_400_000L));
            }
        }

        private void dismissDialog() {
            if (trashDialog != null) trashDialog.dismiss();
            trashDialog = null;
        }

        private void leave() {
            removeCallbacks(checkExpiry);
            dismissDialog();
            if (read != null) read.dismiss();
        }

        @Override public void onWindowFocusChanged(boolean focused) {
            super.onWindowFocusChanged(focused);
            if (focused) updateExpiry();
            else if (read != null) read.dismiss();
        }

        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); updateExpiry(); }
        @Override protected void onDetachedFromWindow() { leave(); super.onDetachedFromWindow(); }
        @Override protected void onVisibilityChanged(View changed, int visibility) {
            super.onVisibilityChanged(changed, visibility);
            if (window == null || !isAttachedToWindow()) return;
            if (isShown()) updateExpiry();
            else leave(); // Expanding a row again must never redisplay the previous body.
        }

        private boolean usable() {
            if (!isShown() || !isAttachedToWindow() || host.clipboardWindow() != window) return false;
            if (window.available(row)) return true;
            if (window.remaining(row) == 0) updateExpiry();
            else message("请等待当前操作完成。");
            return false;
        }

        private boolean current(ClipboardWindow.Read request) {
            if (request != read || !request.current()) return false;
            if (isShown() && isAttachedToWindow() && host.clipboardWindow() == window && request.allow()) return true;
            request.dismiss();
            return false;
        }

        private void show(boolean thenReview) {
            if (!usable() || read != null) return;
            message("");
            ClipboardWindow.Read request = window.begin(row, this::masked);
            if (request == null) { updateExpiry(); return; }
            read = request;
            visibility.setEnabled(false);
            disclosure.removeAllViews();
            disclosure.addView(note(getContext(), theme, "正在读取这一条正文…"));
            host.revealClipboard(request, value -> {
                if (!current(request)) return;
                if (!request.open()) { request.dismiss(); return; }
                shown(request, value);
                if (thenReview) review(request);
            }, why -> {
                if (!current(request)) return;
                request.dismiss();
                message(why);
            });
        }

        private void shown(ClipboardWindow.Read request, String value) {
            disclosure.removeAllViews();
            boolean empty = value.isEmpty();
            displayedHash = ClipboardActions.sha256Hex(value);
            TextView status = note(getContext(), theme, "仅此页显示，最多 60 秒。原条目到期时提前隐藏。");
            TextView content = new BodyText(getContext(), request, status);
            content.setText(empty ? "（空白内容）" : value);
            content.setTextSize(15);
            content.setTextColor(theme.ink);
            content.setTypeface(Typeface.MONOSPACE);
            content.setTextIsSelectable(!empty);
            content.setPadding(theme.dp(12), theme.dp(10), theme.dp(12), theme.dp(10));
            content.setBackground(theme.shape(theme.soft, 12));
            text = content;
            disclosure.addView(content, new LayoutParams(-1, -2));
            LinearLayout actions = new LinearLayout(getContext());
            actions.setPadding(0, theme.dp(8), 0, 0);
            actions.addView(theme.button("复制", () -> {
                if (!current(request) || !request.showing() || text != content) return;
                status.setText(copyStatus(copy(getContext(), empty ? "" : content.getText().toString())));
            }), new LayoutParams(0, -2, 1));
            actions.addView(theme.button("立即隐藏", request::dismiss), spaced());
            disclosure.addView(actions);
            disclosure.addView(status);
            visibility.setEnabled(true);
            if (!row.isPublic()) visibility.setText("审核公开");
            hide = new Lifetime(request::dismiss, () -> content.setText(""), this::removeCallbacks);
            postDelayed(hide, request.left());
        }

        private void changeVisibility() {
            if (!usable()) return;
            if (row.isPublic()) submit(ClipboardWindow.Intent.RETRACT, null);
            else if (read == null) show(true);
            else if (read.showing()) review(read);
        }

        private void review(ClipboardWindow.Read request) {
            if (!current(request) || !request.showing() || reviewing) return;
            reviewing = true;
            visibility.setEnabled(false);
            visibility.setText("正在核对…");
            host.checkClipboardVersion(request, version -> {
                if (!current(request)) return;
                if (!request.review(version, displayedHash)) {
                    request.dismiss();
                    message("内容已变化，请刷新后重新核对。");
                    return;
                }
                // Keep unrelated destructive actions out of the confirmation area.
                controls.setVisibility(GONE);
                TextView warning = note(getContext(), theme, "确认后，任何人都能查看和复制上方正文。设回私密也无法收回已复制的内容。");
                warning.setTextColor(theme.actionInk(true));
                disclosure.addView(warning);
                LinearLayout confirm = new LinearLayout(getContext());
                confirm.setPadding(0, theme.dp(8), 0, 0);
                confirm.addView(theme.button("取消", request::dismiss), new LayoutParams(0, -2, 1));
                Button publish = theme.button("确认公开", () -> {
                    if (current(request) && request.showing()) submit(ClipboardWindow.Intent.PUBLISH, request);
                });
                publish.setTextColor(theme.actionInk(true));
                confirm.addView(publish, spaced());
                disclosure.addView(confirm);
                warning.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            }, why -> {
                if (!current(request)) return;
                request.dismiss();
                message(why);
            });
        }

        private void askToTrash() {
            if (!usable()) return;
            window.hide();
            dismissDialog();
            trashDialog = ClipboardActions.showTrashConfirm(getContext(), theme, () -> submit(ClipboardWindow.Intent.TRASH, null));
        }

        private void submit(ClipboardWindow.Intent intent, ClipboardWindow.Read proof) {
            if (!usable()) return;
            ClipboardWindow.Write write = window.startWrite(row, intent, proof);
            if (write == null) { message("请刷新后重新核对。"); return; }
            feedback.setText("正在提交…");
            feedback.setTextColor(theme.muted);
            feedback.setVisibility(VISIBLE);
            host.submitClipboard(write, () -> message(""), this::message);
        }
    }

    /** Keep long-press selection, but route its copy through the same expiry and sensitive-clip checks. */
    private static final class BodyText extends TextView {
        private final ClipboardWindow.Read request;
        private final TextView status;

        BodyText(Context context, ClipboardWindow.Read request, TextView status) {
            super(context);
            this.request = request;
            this.status = status;
            setSaveEnabled(false);
            setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_NO);
            setImportantForContentCapture(IMPORTANT_FOR_CONTENT_CAPTURE_NO);
            setTextClassifier(android.view.textclassifier.TextClassifier.NO_OP);
            setCustomSelectionActionModeCallback(new android.view.ActionMode.Callback() {
                public boolean onCreateActionMode(android.view.ActionMode mode, android.view.Menu menu) {
                    filter(menu);
                    return request.showing();
                }
                public boolean onPrepareActionMode(android.view.ActionMode mode, android.view.Menu menu) {
                    return filter(menu);
                }
                private boolean filter(android.view.Menu menu) {
                    boolean changed = false;
                    for (int index = menu.size() - 1; index >= 0; index--) {
                        int id = menu.getItem(index).getItemId();
                        if (id != android.R.id.selectAll && id != android.R.id.copy) {
                            menu.removeItem(id);
                            changed = true;
                        }
                    }
                    return changed;
                }
                public boolean onActionItemClicked(android.view.ActionMode mode, android.view.MenuItem item) {
                    if (item.getItemId() != android.R.id.copy) return false;
                    onTextContextMenuItem(android.R.id.copy);
                    mode.finish();
                    return true;
                }
                public void onDestroyActionMode(android.view.ActionMode mode) {}
            });
        }

        @Override public boolean onTextContextMenuItem(int id) {
            if (!isAttachedToWindow() || !isShown() || !request.showing()) return false;
            if (id == android.R.id.selectAll) return super.onTextContextMenuItem(id);
            if (id != android.R.id.copy) return false;
            int start = Math.min(getSelectionStart(), getSelectionEnd());
            int end = Math.max(getSelectionStart(), getSelectionEnd());
            if (start < 0 || start == end || end > length()) return false;
            String part = getText().subSequence(start, end).toString();
            status.setText(copyStatus(copy(getContext(), part)));
            return true;
        }
    }

    /** Owns reveal cleanup without retaining another copy of the sensitive text. */
    static final class Lifetime implements Runnable {
        private final Runnable hide;
        private final Runnable clear;
        private final Consumer<Runnable> cancel;
        private boolean detached;

        Lifetime(Runnable hide, Runnable clear, Consumer<Runnable> cancel) {
            this.hide = hide;
            this.clear = clear;
            this.cancel = cancel;
        }

        @Override public void run() { if (!detached) hide.run(); }

        void detach() {
            if (detached) return;
            detached = true;
            clear.run();
            cancel.accept(this);
        }
    }

    /** Returns false when the clipboard service is unavailable or rejects the write. */
    interface ClipboardWriter { boolean write(String text); }

    static boolean copy(ClipboardWriter writer, String text) {
        try { return writer != null && writer.write(text); }
        catch (RuntimeException unavailable) { return false; }
    }

    static String copyStatus(boolean copied) {
        return copied ? "已复制到系统剪贴板。隐藏正文不会清除系统副本。"
            : "复制失败，请重试或长按正文选择文字复制。";
    }

    /** Ask the system to mask sensitive previews. Android controls the lifetime of the system copy. */
    static ClipData sensitiveClip(String value) {
        ClipData clip = ClipData.newPlainText("God 云剪贴板", value);
        PersistableBundle extras = new PersistableBundle();
        extras.putBoolean("android.content.extra.IS_SENSITIVE", true);
        clip.getDescription().setExtras(extras);
        return clip;
    }

    static boolean copy(Context context, String text) {
        return copy(value -> {
            ClipboardManager manager = context.getSystemService(ClipboardManager.class); if (manager == null) return false;
            manager.setPrimaryClip(sensitiveClip(value));
            return true;
        }, text);
    }

    private static TextView note(Context context, ConsoleTheme theme, String value) {
        TextView t = theme.text(value, 13, false); t.setPadding(0, dp(context, 6), 0, dp(context, 2)); return t;
    }
    private static int dp(Context context, float n) { return Math.round(n * context.getResources().getDisplayMetrics().density); }
}

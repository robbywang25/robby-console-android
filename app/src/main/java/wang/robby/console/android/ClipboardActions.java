package wang.robby.console.android;

import android.app.AlertDialog;
import android.content.Context;
import android.text.InputType;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.function.Consumer;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Cloud clipboard write actions: create private text item (7d / 30d), toggle visibility
 * (`publish` / `unpublish`), and move to trash (`POST clipboard/<id>/actions/trash`).
 * All requests carry lowercase UUID v4 `Idempotency-Key` and exact SHA-256 confirmations.
 * Handles federated sessions and `403 insufficient_scope` without altering `AuthSession.SCOPES`.
 */
final class ClipboardActions {
    private ClipboardActions() {}

    interface CreateSender {
        void clipboardCreate(String content, int ttlDays, String idempotencyKey, Runnable onDone, Consumer<String> onError);
    }

    interface Host extends CreateSender {
        ClipboardWindow clipboardWindow();
    }

    /** One dialog's in-memory create attempt and completion callbacks. */
    static final class CreateDraft {
        private final CreateSender sender;
        private final Runnable created;
        private final Consumer<String> failed;
        private final Consumer<Boolean> busy;
        private boolean pending;
        private String contentHash;
        private int ttlDays;
        private String idempotencyKey;

        CreateDraft(CreateSender sender, Runnable created, Consumer<String> failed, Consumer<Boolean> busy) {
            this.sender = sender;
            this.created = created;
            this.failed = failed;
            this.busy = busy;
        }

        void submit(String content, int ttlDays) {
            if (pending) return;
            try {
                createBody(content, ttlDays);
            } catch (IllegalArgumentException e) {
                failed.accept(e.getMessage());
                return;
            }
            String hash = sha256Hex(content);
            if (!hash.equals(contentHash) || ttlDays != this.ttlDays) {
                contentHash = hash;
                this.ttlDays = ttlDays;
                idempotencyKey = MobileApi.newIdempotencyKey();
            }
            pending = true;
            busy.accept(true);
            sender.clipboardCreate(content, ttlDays, idempotencyKey, () -> {
                pending = false;
                busy.accept(false);
                created.run();
            }, message -> {
                pending = false;
                busy.accept(false);
                failed.accept(message);
            });
        }
    }

    static String sha256Hex(String content) {
        if (content == null) throw new IllegalArgumentException("内容为空");
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >> 4) & 0xf, 16));
                hex.append(Character.forDigit(b & 0xf, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    /** Match the server's whitespace check without trimming any submitted text. */
    static boolean blank(String value) {
        if (value == null) return true;
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (!Character.isSpaceChar(ch) && ch != 0xfeff && (ch < 9 || ch > 13)) return false;
        }
        return true;
    }

    static JSONObject createBody(String content, int ttlDays) {
        if (blank(content)) throw new IllegalArgumentException("请输入剪贴内容");
        if (ttlDays != 7 && ttlDays != 30) throw new IllegalArgumentException("有效期仅支持 7 天或 30 天");
        if (!ClipboardReveal.validText(content)) throw new IllegalArgumentException("内容过长或包含无效字符，最多 20 万个字符且不超过 256 KB。");
        String hash = sha256Hex(content);
        try {
            return new JSONObject()
                .put("schemaVersion", 1)
                .put("content", content)
                .put("ttlDays", ttlDays)
                .put("confirmation", "create-private:" + ttlDays + ":" + hash);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    static JSONObject visibilityBody(String id, int expectedRevision, String expectedContentHash, boolean makePublic) {
        if (!ClipboardReveal.validId(id) || expectedRevision < 1 || !validHash(expectedContentHash)) {
            throw new IllegalArgumentException("条目元数据无效，请先刷新");
        }
        String verb = makePublic ? "publish" : "unpublish";
        try {
            return new JSONObject()
                .put("schemaVersion", 1)
                .put("expectedRevision", expectedRevision)
                .put("expectedContentHash", expectedContentHash)
                .put("isPublic", makePublic)
                .put("confirmation", verb + ":" + id + ":" + expectedRevision + ":" + expectedContentHash);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    static JSONObject trashBody(String id, int expectedRevision, String expectedContentHash, boolean expectedIsPublic) {
        if (!ClipboardReveal.validId(id) || expectedRevision < 1 || !validHash(expectedContentHash)) {
            throw new IllegalArgumentException("条目元数据无效，请先刷新");
        }
        try {
            return new JSONObject()
                .put("schemaVersion", 1)
                .put("expectedRevision", expectedRevision)
                .put("expectedContentHash", expectedContentHash)
                .put("expectedIsPublic", expectedIsPublic)
                .put("confirmation", "trash:" + id + ":" + expectedRevision + ":" + expectedContentHash + ":" + (expectedIsPublic ? "1" : "0"));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    static String visibilityRoute(String id) {
        if (!ClipboardReveal.validId(id)) throw new IllegalArgumentException("条目无效");
        return "clipboard/" + id + "/actions/set-visibility";
    }

    static String trashRoute(String id) {
        if (!ClipboardReveal.validId(id)) throw new IllegalArgumentException("条目无效");
        return "clipboard/" + id + "/actions/trash";
    }

    static boolean validHash(String hash) {
        return hash != null && hash.matches("[a-f0-9]{64}");
    }

    /** Human-readable error message tailored for federated/scope/CAS denials. */
    static String explainError(Exception e) {
        if (e instanceof MobileApi.ApiError api) {
            if (api.status == 403 || "insufficient_scope".equals(api.code)) {
                return "当前账号没有这项权限。请确认登录方式，或在网页端操作。";
            }
            if (api.status == 409) {
                if ("full".equals(api.code)) return "回收站已满（最多保留 64 条），请先在网页端清理。";
                return "该条目在云端已变化或已被移动，请下拉刷新后再试。";
            }
            if (api.status == 404) return "找不到这条记录，可能已到期或被移除。";
        }
        String msg = e == null ? null : e.getMessage();
        return msg != null && msg.matches("[\\p{IsHan}，。、；：！？ ·…A-Za-z0-9()-]{1,120}")
            ? msg
            : "云剪贴板操作未完成，请稍后重试。";
    }

    static String federatedNotice() {
        return "使用 Google 联合登录时当前页面仅限只读；需要创建、切换公开状态或删除，请使用 Passkey 登录或前往网页端操作。";
    }

    static void addCreateHeaderCard(Context ctx, ConsoleTheme theme, LinearLayout root) {
        if (!(ctx instanceof Host host)) return;
        LinearLayout bar = new LinearLayout(ctx);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = theme.dp(10);
        Button createBtn = theme.button("新建私密剪贴", () -> {
            ClipboardWindow window = host.clipboardWindow();
            if (window == null) return;
            window.hide();
            showCreateDialog(ctx, theme, host, window);
        });
        theme.button(createBtn, true);
        bar.addView(createBtn, new LinearLayout.LayoutParams(-1, -2));
        root.addView(bar, lp);
    }

    private static void showCreateDialog(Context ctx, ConsoleTheme theme, Host host, ClipboardWindow window) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = theme.dp(20);
        box.setPadding(p, theme.dp(8), p, 0);

        EditText input = new EditText(ctx);
        theme.input(input);
        input.setSaveEnabled(false);
        input.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        input.setImportantForContentCapture(android.view.View.IMPORTANT_FOR_CONTENT_CAPTURE_NO);
        input.setImeOptions(input.getImeOptions() | android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        input.setHint("输入要保存的私密文本…");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(3);
        input.setMaxLines(6);
        box.addView(input);
        box.addView(theme.text("未保存的草稿会在离开页面或切换账号时清除。", 12, false));

        TextView ttlLabel = theme.text("保留时长", 13, true);
        ttlLabel.setPadding(0, theme.dp(12), 0, theme.dp(4));
        box.addView(ttlLabel);

        RadioGroup ttlGroup = new RadioGroup(ctx);
        ttlGroup.setOrientation(RadioGroup.HORIZONTAL);
        RadioButton d7 = new RadioButton(ctx);
        d7.setText(R.string.clipboard_seven_days);
        d7.setId(android.view.View.generateViewId());
        RadioButton d30 = new RadioButton(ctx);
        d30.setText(R.string.clipboard_thirty_days);
        d30.setId(android.view.View.generateViewId());
        ttlGroup.addView(d7);
        LinearLayout.LayoutParams lp30 = new LinearLayout.LayoutParams(-2, -2);
        lp30.leftMargin = theme.dp(16);
        ttlGroup.addView(d30, lp30);
        d7.setChecked(true);
        box.addView(ttlGroup);

        AlertDialog dlg = new AlertDialog.Builder(ctx)
            .setTitle("新建私密剪贴")
            .setView(box)
            .setNegativeButton("取消", null)
            .setPositiveButton("创建", null)
            .create();
        if (!PreviewMode.isBuild() && dlg.getWindow() != null) {
            dlg.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        }
        Runnable clear = () -> { input.setText(""); dlg.dismiss(); };
        dlg.setOnDismissListener(ignored -> {
            input.setText("");
            window.releaseDraft(clear);
        });
        dlg.show();
        window.trackDraft(clear);
        theme.dialog(dlg);
        CreateDraft draft = new CreateDraft(host, dlg::dismiss,
            msg -> showAlert(ctx, theme, "创建未完成", msg), pending -> {
                input.setEnabled(!pending);
                d7.setEnabled(!pending);
                d30.setEnabled(!pending);
                dlg.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(!pending);
                dlg.getButton(AlertDialog.BUTTON_POSITIVE).setText(pending ? "创建中…" : "创建");
                dlg.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(!pending);
                dlg.setCancelable(!pending);
            });
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (window != host.clipboardWindow()) { clear.run(); return; }
            String text = input.getText().toString();
            if (blank(text)) {
                input.setError("请输入内容");
                return;
            }
            int ttlDays = d30.isChecked() ? 30 : 7;
            draft.submit(text, ttlDays);
        });
    }

    static AlertDialog showTrashConfirm(Context ctx, ConsoleTheme theme, Runnable confirm) {
        AlertDialog dlg = new AlertDialog.Builder(ctx)
            .setTitle("移入回收站？")
            .setMessage("移入后将从列表移除，已公开的内容会撤回。有效期内可以从网页恢复，已复制的副本仍会保留。")
            .setNegativeButton("取消", null)
            .setPositiveButton("移入回收站", (d, w) -> confirm.run())
            .create();
        dlg.show();
        theme.dialog(dlg);
        return dlg;
    }

    private static void showAlert(Context ctx, ConsoleTheme theme, String title, String msg) {
        AlertDialog dlg = new AlertDialog.Builder(ctx)
            .setTitle(title)
            .setMessage(msg)
            .setPositiveButton("知道了", null)
            .create();
        dlg.show();
        theme.dialog(dlg);
    }
}

package wang.robby.console.android;

import android.content.Intent;
import java.net.URI;
import java.util.Map;

/** Mirrors the LIVE iOS WeChatLinkPolicy registry; server-provided URLs are never action targets. */
final class WechatCardLinks {
    private WechatCardLinks() {}

    private static final Map<String, String> CARDS = Map.ofEntries(
        Map.entry("south-island-home", "https://nz.robby.wang/itinerary/"),
        Map.entry("south-island", artifact("fdf3582e07df4ce6c28016d9b142fdb1")),
        Map.entry("about-robby", artifact("974a2bfca9ca42a1843ed1168f113d9d")),
        Map.entry("robby-hackathon", artifact("a877188f0c6c3018ca5ba3bf6f658514")),
        Map.entry("south-island-price-desk", artifact("b1e4c37c3ad8520e6a8eb850e980c235")),
        Map.entry("infj-road", artifact("bd67d8460a37593219a075ae1fcc57c2")),
        Map.entry("sleep-meditation", artifact("ea335d4eee3b6637506da6955d7a1291")),
        Map.entry("qunxiang-relationship-engine", artifact("9a55000cd30ca72fa276b975b77ea277")),
        Map.entry("codex-reset-radar", "https://codex-reset.robby.wang/")
    );

    private static String artifact(String id) { return "https://ai.robby.wang/artifact/" + id + "/"; }

    static String forCard(String id) {
        if (id == null || !id.matches("[a-z0-9]+(?:-[a-z0-9]+)*")) return null;
        String expected = CARDS.get(id);
        return verified(id, expected);
    }

    /** Exact ID/URL pairs, including the path, must match. No decoding, trimming or URL repair. */
    static String verified(String id, String raw) {
        if (id == null || raw == null || raw.indexOf('@') >= 0 || raw.indexOf('\\') >= 0) return null;
        try {
            URI uri = new URI(raw);
            if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getRawUserInfo() != null
                    || uri.getPort() != -1 || uri.getRawQuery() != null || uri.getRawFragment() != null) return null;
            return raw.equals(CARDS.get(id)) ? raw : null;
        } catch (java.net.URISyntaxException e) { return null; }
    }

    static QrCode qr(String id) {
        String url = forCard(id);
        return url == null ? null : QrCode.encode(url);
    }

    static Intent shareIntent(String id) { return fillShareIntent(id, new Intent()); }

    /** Separate filling from construction so JVM tests can record the Android Intent writes. */
    static Intent fillShareIntent(String id, Intent intent) {
        String url = forCard(id);
        if (url == null) return null;
        intent.setAction(Intent.ACTION_SEND);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TEXT, url);
        return intent;
    }
}

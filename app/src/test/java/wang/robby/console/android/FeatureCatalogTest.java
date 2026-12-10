package wang.robby.console.android;

import static org.junit.Assert.*;
import java.util.HashSet;
import java.util.Set;
import org.junit.Test;

/** Guards the catalog's routing and authority boundary as more features are added. */
public final class FeatureCatalogTest {
    @Test public void routesStayWithinMobileReadSurface() {
        Set<String> ids = new HashSet<>();
        for (FeatureCatalog.Feature f : FeatureCatalog.all()) {
            assertTrue("Duplicate navigation identity: " + f.id, ids.add(f.id));
            assertSame(f, FeatureCatalog.find(f.id));
            if (f.local()) { assertTrue("Unlisted local feature " + f.id, FeatureCatalog.LOCAL.contains(f.id)); assertEquals("", f.scope); continue; }
            assertFalse(FeatureCatalog.LOCAL.contains(f.id));
            assertTrue(f.path.matches("[a-z0-9]+(?:[-/][a-z0-9]+)*"));
            assertFalse(f.path.contains("/actions/"));
            assertFalse(f.path.contains("/reveal"));
            assertFalse(f.path.contains("/uploads"));
            assertTrue("Read-only scope required for " + f.id, f.scope.matches("god\\.mobile(?:\\.[a-z-]+)*\\.read"));
            assertFalse(f.scope.contains("write"));
            assertFalse(f.scope.contains("export"));
        }
    }
    @Test public void unknownIdentityDoesNotResolveToAnotherFeature() {
        assertNull(FeatureCatalog.find("not-a-feature"));
        assertNull(FeatureCatalog.find(null));
    }
    @Test(expected = UnsupportedOperationException.class)
    public void callersCannotChangeGlobalNavigation() { FeatureCatalog.all().clear(); }
    private static java.util.List<String> ids(String query) {
        java.util.List<String> out = new java.util.ArrayList<>(); for (FeatureCatalog.Feature f : FeatureCatalog.search(query)) out.add(f.id); return out;
    }
    @Test public void searchFindsFeaturesByNameDescriptionAndAliasesLikeIos() {
        assertTrue(ids("服务器").contains("infrastructure"));
        assertTrue(ids("账本").contains("travel-ledger"));
        assertTrue(ids("额度").contains("tokens"));
        assertTrue(ids("codex").contains("tokens"));
        assertTrue(ids("提示词").contains("prompts"));
        assertTrue("full-width and upper case", ids("ＣＯＤＥＸ").contains("tokens"));
        assertEquals("every term must match", java.util.List.of("wechat-login-audit"), ids("微信 审计"));
        assertTrue(ids("微信").contains("wechat-messages"));
        assertEquals(java.util.List.of("wechat-messages"), ids("日报"));
        assertTrue(ids("看板").contains("wechat-messages"));
        assertTrue(ids("wechat").contains("wechat-messages"));
        assertTrue("settings entries are searchable too", ids("凭证").contains("secrets"));
        assertTrue(ids("没有这个功能xyz").isEmpty());
        assertTrue(ids("录音").contains("mindball"));
        assertTrue(ids("待办").contains("mindball"));
    }
    @Test public void wechatMessagesSitsInInsights() {
        FeatureCatalog.Feature f = FeatureCatalog.find("wechat-messages");
        assertNotNull(f);
        assertEquals("微信消息", f.title);
        assertEquals("汇总、日报与看板", f.subtitle);
        assertEquals("洞察", f.group);
        assertEquals("wechat/digest", f.path);
        assertEquals("god.mobile.wechat.read", f.scope);
        java.util.List<FeatureCatalog.Feature> all = FeatureCatalog.all();
        int tibo = -1, wechat = -1;
        for (int i = 0; i < all.size(); i++) { if (all.get(i).id.equals("tibo")) tibo = i; if (all.get(i).id.equals("wechat-messages")) wechat = i; }
        assertEquals(tibo + 1, wechat);
    }
    @Test public void blankSearchListsEveryFeatureButTheInternalWorkbench() {
        assertEquals(FeatureCatalog.all().size() - 1, FeatureCatalog.search("  ").size());
        assertFalse(ids("").contains("overview"));
        for (String section : FeatureCatalog.SECTIONS) assertTrue(FeatureCatalog.all().stream().anyMatch(f -> f.group.equals(section)));
    }
    @SuppressWarnings("unchecked")
    private static java.util.Map<String, String> aliases() throws Exception {
        java.lang.reflect.Field field = FeatureCatalog.class.getDeclaredField("ALIASES");
        field.setAccessible(true);
        return (java.util.Map<String, String>) field.get(null);
    }
    private static String legacyText(FeatureCatalog.Feature f, java.util.Map<String, String> aliases) {
        return FeatureCatalog.normalize(String.join(" ", f.id, f.title, f.subtitle, f.group, aliases.getOrDefault(f.id, "")));
    }
    @Test public void searchPrecomputesAnImmutableIndexForTheWholeCatalog() throws Exception {
        // Search results alone cannot detect a return to normalizing every feature on every keystroke.
        java.lang.reflect.Field field = FeatureCatalog.class.getDeclaredField("SEARCH_INDEX");
        assertTrue(java.lang.reflect.Modifier.isStatic(field.getModifiers()));
        assertTrue(java.lang.reflect.Modifier.isFinal(field.getModifiers()));
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        java.util.Map<FeatureCatalog.Feature, String> index = (java.util.Map<FeatureCatalog.Feature, String>) field.get(null);
        assertEquals(FeatureCatalog.all().size(), index.size());
        java.util.Map<String, String> aliases = aliases();
        for (FeatureCatalog.Feature f : FeatureCatalog.all()) assertEquals(f.id, legacyText(f, aliases), index.get(f));
        ids("ＣＯＤＥＸ"); ids("微信 审计"); ids(null);
        assertSame("Queries reuse the initialized index", index, field.get(null));
        try { index.clear(); fail("Search metadata must be immutable"); }
        catch (UnsupportedOperationException expected) { /* The catalog owns the index. */ }
    }
    @Test public void indexedSearchPreservesLegacyResultsAndCatalogOrder() throws Exception {
        java.util.Map<String, String> aliases = aliases();
        Set<String> queries = new HashSet<>(java.util.Arrays.asList(null, "", "  ", "ＣＯＤＥＸ", "códex", "微信 审计", "smart home", "不存在xyz"));
        for (FeatureCatalog.Feature f : FeatureCatalog.all()) {
            queries.add(f.id); queries.add(f.title); queries.add(f.subtitle); queries.add(f.group);
            queries.addAll(java.util.Arrays.asList(aliases.getOrDefault(f.id, "").split("\\s+")));
        }
        for (String query : queries) {
            String[] terms = FeatureCatalog.normalize(query == null ? "" : query).trim().split("\\s+");
            java.util.List<String> expected = new java.util.ArrayList<>();
            for (FeatureCatalog.Feature f : FeatureCatalog.all()) {
                if (f.id.equals("overview")) continue;
                String text = legacyText(f, aliases);
                boolean matches = true;
                for (String term : terms) if (!term.isEmpty() && !text.contains(term)) { matches = false; break; }
                if (matches) expected.add(f.id);
            }
            assertEquals("Query: " + query, expected, ids(query));
        }
    }
}

package wang.robby.console.android;

import static org.junit.Assert.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.Test;

/** Source layout contract: the JVM Android stubs cannot measure or scroll real views. */
public final class WechatPagesLayoutTest {
    @Test public void qrDialogScrollsBothTheCodeAndSelectableAddress() throws Exception {
        String source = new String(Files.readAllBytes(Paths.get("src/main/java/wang/robby/console/android/WechatPages.java")),
                StandardCharsets.UTF_8);
        String action = source.substring(source.indexOf("cardButton(ctx, t, actions, \"二维码\""),
                source.indexOf("row.addView(actions)"));
        Matcher customView = Pattern.compile("\\.setView\\((\\w+)\\)").matcher(action);
        assertTrue("QR dialog must have a custom view", customView.find());
        String container = Pattern.quote(customView.group(1));
        assertTrue("QR dialog custom view must be a ScrollView so short windows can reach all content",
                Pattern.compile("ScrollView\\s+" + container + "\\s*=\\s*new ScrollView\\(").matcher(action).find());
        Matcher child = Pattern.compile(container + "\\.addView\\((\\w+)\\s*[,)]").matcher(action);
        assertTrue("Scroll the whole QR body, including its address", child.find());
        String body = Pattern.quote(child.group(1));
        assertTrue(Pattern.compile("LinearLayout\\s+" + body + "\\s*=").matcher(action).find());
        Matcher image = Pattern.compile("ImageView\\s+(\\w+)\\s*=").matcher(action);
        Matcher address = Pattern.compile("TextView\\s+(\\w+)\\s*=").matcher(action);
        assertTrue(image.find()); assertTrue(address.find());
        for (String view : new String[]{image.group(1), address.group(1)})
            assertTrue("Both code and address must be inside the scrolling body",
                    Pattern.compile(body + "\\.addView\\(" + Pattern.quote(view) + "\\s*[,)]").matcher(action).find());
        assertTrue("Keep the public URL selectable",
                Pattern.compile(Pattern.quote(address.group(1)) + "\\.setTextIsSelectable\\(true\\)").matcher(action).find());
    }
}

package android.text;


import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.style.ForegroundColorSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.URLSpan;
import android.text.style.UnderlineSpan;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.select.NodeVisitor;
import org.xml.sax.XMLReader;
import xyz.nulldev.androidcompat.text.SimpleSpanned;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.Set;

/**
 * Desktop Html: parsed with Jsoup into a {@link Spanned} keeping bold/italic/underline/strike/colors/links and
 * Android's block separators (legacy: blank line, compact: line break).
 */
public class Html {

    public static final int FROM_HTML_MODE_LEGACY = 0x00000000;
    public static final int FROM_HTML_SEPARATOR_LINE_BREAK_PARAGRAPH = 0x00000001;
    public static final int FROM_HTML_SEPARATOR_LINE_BREAK_HEADING = 0x00000002;
    public static final int FROM_HTML_SEPARATOR_LINE_BREAK_LIST_ITEM = 0x00000004;
    public static final int FROM_HTML_SEPARATOR_LINE_BREAK_LIST = 0x00000008;
    public static final int FROM_HTML_SEPARATOR_LINE_BREAK_DIV = 0x00000010;
    public static final int FROM_HTML_SEPARATOR_LINE_BREAK_BLOCKQUOTE = 0x00000020;
    public static final int FROM_HTML_MODE_COMPACT = 0x0000003F;
    public static final int FROM_HTML_OPTION_USE_CSS_COLORS = 0x00000100;
    public static final int TO_HTML_PARAGRAPH_LINES_CONSECUTIVE = 0x00000000;
    public static final int TO_HTML_PARAGRAPH_LINES_INDIVIDUAL = 0x00000001;

    @Deprecated
    public static Spanned fromHtml(String source) {
        return fromHtml(source, FROM_HTML_MODE_LEGACY);
    }

    public static Spanned fromHtml(String source, int flags) {
        return fromHtml(source, flags, null, null);
    }

    @Deprecated
    public static Spanned fromHtml(String source, Html.ImageGetter imageGetter, Html.TagHandler tagHandler) {
        return fromHtml(source, FROM_HTML_MODE_LEGACY, imageGetter, tagHandler);
    }

    public static Spanned fromHtml(String source, int flags, Html.ImageGetter imageGetter, Html.TagHandler tagHandler) {
        SimpleSpanned.Builder out = new SimpleSpanned.Builder();
        if (source == null || source.isEmpty()) return out.build();
        Element body = Jsoup.parseBodyFragment(source).body();
        body.traverse(new Converter(out, flags));
        out.trimEnd();
        return out.build();
    }

    private static final Set<String> BOLD = Set.of("b", "strong");
    private static final Set<String> ITALIC = Set.of("i", "em", "cite", "dfn");
    private static final Set<String> UNDERLINE = Set.of("u", "ins");
    private static final Set<String> STRIKE = Set.of("s", "strike", "del");
    private static final Set<String> HEADINGS = Set.of("h1", "h2", "h3", "h4", "h5", "h6");

    private static final class Converter implements NodeVisitor {
        private final SimpleSpanned.Builder out;
        private final int flags;
        private final Deque<Integer> starts = new ArrayDeque<>();

        Converter(SimpleSpanned.Builder out, int flags) {
            this.out = out;
            this.flags = flags;
        }

        private int blockBreaks(String tag) {
            int bit;
            if (tag.equals("p")) bit = FROM_HTML_SEPARATOR_LINE_BREAK_PARAGRAPH;
            else if (HEADINGS.contains(tag)) bit = FROM_HTML_SEPARATOR_LINE_BREAK_HEADING;
            else if (tag.equals("li")) bit = FROM_HTML_SEPARATOR_LINE_BREAK_LIST_ITEM;
            else if (tag.equals("ul") || tag.equals("ol")) bit = FROM_HTML_SEPARATOR_LINE_BREAK_LIST;
            else if (tag.equals("div")) bit = FROM_HTML_SEPARATOR_LINE_BREAK_DIV;
            else if (tag.equals("blockquote")) bit = FROM_HTML_SEPARATOR_LINE_BREAK_BLOCKQUOTE;
            else return 0;
            return (flags & bit) != 0 ? 1 : 2;
        }

        private void ensureBreaks(int n) {
            if (n == 0 || out.length() == 0) return;
            int trailing = 0;
            for (int i = out.length() - 1; i >= 0 && out.charAt(i) == '\n'; i--) trailing++;
            for (int i = trailing; i < n; i++) out.append("\n");
        }

        @Override
        public void head(Node node, int depth) {
            if (node instanceof TextNode textNode) {
                String text = textNode.text();
                // collapse leading whitespace at the start of a line, like a browser
                if (out.length() == 0 || out.charAt(out.length() - 1) == '\n') text = text.stripLeading();
                out.append(text);
            } else if (node instanceof Element element) {
                String tag = element.normalName();
                if (tag.equals("br")) {
                    out.append("\n");
                    return;
                }
                ensureBreaks(blockBreaks(tag));
                if (tag.equals("li")) out.append("• ");
                starts.push(out.length());
            }
        }

        @Override
        public void tail(Node node, int depth) {
            if (!(node instanceof Element element)) return;
            String tag = element.normalName();
            if (tag.equals("br")) return;
            int start = starts.isEmpty() ? 0 : starts.pop();
            int end = out.length();
            int span = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE;
            if (BOLD.contains(tag) || HEADINGS.contains(tag)) out.setSpan(new StyleSpan(Typeface.BOLD), start, end, span);
            else if (ITALIC.contains(tag)) out.setSpan(new StyleSpan(Typeface.ITALIC), start, end, span);
            else if (UNDERLINE.contains(tag)) out.setSpan(new UnderlineSpan(), start, end, span);
            else if (STRIKE.contains(tag)) out.setSpan(new StrikethroughSpan(), start, end, span);
            else if (tag.equals("a") && element.hasAttr("href")) out.setSpan(new URLSpan(element.attr("href")), start, end, span);
            else if (tag.equals("font") && element.hasAttr("color")) {
                Integer color = parseColor(element.attr("color"));
                if (color != null) out.setSpan(new ForegroundColorSpan(color), start, end, span);
            }
            ensureBreaks(blockBreaks(tag));
        }
    }

    private static Integer parseColor(String value) {
        try {
            String v = value.trim().toLowerCase(Locale.ROOT);
            return Color.parseColor(v);
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static String toHtml(Spanned text) {
        return escapeHtml(text);
    }

    public static String toHtml(Spanned text, int option) {
        return escapeHtml(text);
    }

    /** From: http://stackoverflow.com/a/25228492/5054192 **/
    public static String escapeHtml(CharSequence s) {
        StringBuilder out = new StringBuilder(Math.max(16, s.length()));
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c > 127 || c == '"' || c == '<' || c == '>' || c == '&') {
                out.append("&#");
                out.append((int) c);
                out.append(';');
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    public interface TagHandler {
        void handleTag(boolean var1, String var2, Editable var3, XMLReader var4);
    }

    public interface ImageGetter {
        Drawable getDrawable(String var1);
    }

}

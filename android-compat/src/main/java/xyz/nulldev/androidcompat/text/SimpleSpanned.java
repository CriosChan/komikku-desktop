package xyz.nulldev.androidcompat.text;

import android.text.Spanned;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.List;

/** Immutable desktop {@link Spanned}: a string plus its spans (what Html.fromHtml returns). */
public final class SimpleSpanned implements Spanned {
    private final String text;
    private final List<Span> spans;

    private record Span(Object what, int start, int end, int flags) {}

    private SimpleSpanned(String text, List<Span> spans) {
        this.text = text;
        this.spans = spans;
    }

    /** Collects text and spans; spans may be opened before their end is known. */
    public static final class Builder {
        private final StringBuilder text = new StringBuilder();
        private final List<Span> spans = new ArrayList<>();

        public Builder append(CharSequence s) {
            text.append(s);
            return this;
        }

        public int length() {
            return text.length();
        }

        public char charAt(int index) {
            return text.charAt(index);
        }

        public void setSpan(Object what, int start, int end, int flags) {
            if (end > start) spans.add(new Span(what, start, end, flags));
        }

        /** Drops trailing whitespace/newlines (spans are clipped to the new length). */
        public void trimEnd() {
            int len = text.length();
            while (len > 0 && Character.isWhitespace(text.charAt(len - 1))) len--;
            text.setLength(len);
        }

        public SimpleSpanned build() {
            String s = text.toString();
            List<Span> clipped = new ArrayList<>();
            for (Span span : spans) {
                int end = Math.min(span.end, s.length());
                if (end > span.start) clipped.add(new Span(span.what, span.start, end, span.flags));
            }
            return new SimpleSpanned(s, clipped);
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T[] getSpans(int start, int end, Class<T> type) {
        Class<?> kind = type == null ? Object.class : type;
        List<Object> out = new ArrayList<>();
        for (Span span : spans) {
            boolean overlaps = span.start < end && span.end > start
                    || start == end && span.start <= start && span.end >= start;
            if (overlaps && kind.isInstance(span.what)) out.add(span.what);
        }
        T[] array = (T[]) Array.newInstance(kind, out.size());
        return out.toArray(array);
    }

    private Span find(Object what) {
        for (Span span : spans) if (span.what == what) return span;
        return null;
    }

    @Override
    public int getSpanStart(Object what) {
        Span span = find(what);
        return span == null ? -1 : span.start;
    }

    @Override
    public int getSpanEnd(Object what) {
        Span span = find(what);
        return span == null ? -1 : span.end;
    }

    @Override
    public int getSpanFlags(Object what) {
        Span span = find(what);
        return span == null ? 0 : span.flags;
    }

    @Override
    public int nextSpanTransition(int start, int limit, Class type) {
        Class<?> kind = type == null ? Object.class : type;
        int next = limit;
        for (Span span : spans) {
            if (!kind.isInstance(span.what)) continue;
            if (span.start > start && span.start < next) next = span.start;
            if (span.end > start && span.end < next) next = span.end;
        }
        return next;
    }

    @Override
    public int length() {
        return text.length();
    }

    @Override
    public char charAt(int index) {
        return text.charAt(index);
    }

    @Override
    public CharSequence subSequence(int start, int end) {
        Builder builder = new Builder();
        builder.append(text.substring(start, end));
        for (Span span : spans) {
            int s = Math.max(span.start, start);
            int e = Math.min(span.end, end);
            if (e > s) builder.setSpan(span.what, s - start, e - start, span.flags);
        }
        return builder.build();
    }

    @Override
    public String toString() {
        return text;
    }
}

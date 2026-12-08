package app.cash.quickjs;

/*
 * Komikku Desktop: QuickJS shim backed by Mozilla Rhino (pure Java, small footprint,
 * works on any JVM architecture). Mirrors the subset of the app.cash.quickjs API used
 * by Tachiyomi/Mihon extensions.
 */

import org.mozilla.javascript.Context;
import org.mozilla.javascript.NativeArray;
import org.mozilla.javascript.ScriptRuntime;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;
import org.mozilla.javascript.Undefined;
import org.mozilla.javascript.Wrapper;
import org.mozilla.javascript.ConsString;

import java.io.Closeable;
import java.nio.charset.StandardCharsets;

public final class QuickJs implements Closeable {
    private ScriptableObject scope;
    private boolean closed = false;

    public static QuickJs create() {
        return new QuickJs();
    }

    public QuickJs() {
        Context cx = enter();
        try {
            scope = cx.initStandardObjects();
        } finally {
            Context.exit();
        }
    }

    private static Context enter() {
        Context cx = Context.enter();
        cx.setLanguageVersion(Context.VERSION_ES6);
        cx.setInterpretedMode(true);
        return cx;
    }

    public Object evaluate(String script, String fileName) {
        return evaluate(script, fileName, 1);
    }

    private Object evaluate(String script, String fileName, int line) {
        if (closed) throw new IllegalStateException("QuickJs is closed");
        Context cx = enter();
        try {
            Object value = cx.evaluateString(scope, script, fileName == null ? "?" : fileName, line, null);
            return translate(value);
        } catch (Exception exception) {
            throw new QuickJsException(exception.getMessage(), exception);
        } finally {
            Context.exit();
        }
    }

    public Object evaluate(String script) {
        return evaluate(script, "?");
    }

    private Object translate(Object obj) {
        if (obj == null || obj instanceof Undefined) return null;
        if (obj instanceof Wrapper) return ((Wrapper) obj).unwrap();
        if (obj instanceof ConsString || obj instanceof CharSequence) return obj.toString();
        if (obj instanceof Boolean) return obj;
        if (obj instanceof Number) {
            double d = ((Number) obj).doubleValue();
            if (d == Math.rint(d) && !Double.isInfinite(d)) {
                if (d >= Integer.MIN_VALUE && d <= Integer.MAX_VALUE) return (int) d;
                if (d >= Long.MIN_VALUE && d <= Long.MAX_VALUE) return (long) d;
            }
            return d;
        }
        if (obj instanceof NativeArray) {
            NativeArray array = (NativeArray) obj;
            int size = (int) array.getLength();
            if (size == 0) return new int[0];
            Object first = translate(array.get(0, array));
            if (first instanceof Boolean) {
                boolean[] out = new boolean[size];
                for (int i = 0; i < size; i++) out[i] = ScriptRuntime.toBoolean(array.get(i, array));
                return out;
            } else if (first instanceof Integer) {
                int[] out = new int[size];
                for (int i = 0; i < size; i++) out[i] = (int) ScriptRuntime.toNumber(array.get(i, array));
                return out;
            } else if (first instanceof Long) {
                long[] out = new long[size];
                for (int i = 0; i < size; i++) out[i] = (long) ScriptRuntime.toNumber(array.get(i, array));
                return out;
            } else if (first instanceof Double) {
                double[] out = new double[size];
                for (int i = 0; i < size; i++) out[i] = ScriptRuntime.toNumber(array.get(i, array));
                return out;
            } else if (first instanceof String) {
                String[] out = new String[size];
                for (int i = 0; i < size; i++) out[i] = ScriptRuntime.toString(array.get(i, array));
                return out;
            } else {
                Object[] out = new Object[size];
                for (int i = 0; i < size; i++) out[i] = translate(array.get(i, array));
                return out;
            }
        }
        if (obj instanceof Scriptable) return ScriptRuntime.toString(obj);
        return obj;
    }

    public byte[] compile(String sourceCode, String ignoredFileName) {
        return sourceCode.getBytes(StandardCharsets.UTF_8);
    }

    public Object execute(byte[] bytecode) {
        return evaluate(new String(bytecode, StandardCharsets.UTF_8));
    }

    public <T> void set(String name, Class<T> ignoredType, T object) {
        Context.enter();
        try {
            ScriptableObject.putProperty(scope, name, Context.javaToJS(object, scope));
        } finally {
            Context.exit();
        }
    }

    @SuppressWarnings("unchecked")
    public <T> T get(String name, Class<T> type) {
        Context.enter();
        try {
            Object value = ScriptableObject.getProperty(scope, name);
            return (T) Context.jsToJava(value, type);
        } finally {
            Context.exit();
        }
    }

    @Override
    public void close() {
        closed = true;
        scope = null;
    }
}

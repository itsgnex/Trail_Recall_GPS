package nisargpatel.deadreckoning.trail;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Comparator;

/** Debug-only friendly reflection that never lets an SDK getter break callback handling. */
public final class SafeReflectionDumper {
    private static final int MAX_VALUE_LENGTH = 2_000;

    private SafeReflectionDumper() {
    }

    public static String dump(Object value) {
        if (value == null) {
            return "class=null\nallFields=null";
        }
        StringBuilder out = new StringBuilder("class=").append(value.getClass().getName());

        Method[] methods = value.getClass().getMethods();
        Arrays.sort(methods, Comparator.comparing(Method::getName));
        for (Method method : methods) {
            if (method.getParameterTypes().length != 0
                    || method.getReturnType() == Void.TYPE
                    || method.getName().equals("getClass")
                    || (!method.getName().startsWith("get") && !method.getName().startsWith("is"))) {
                continue;
            }
            out.append('\n').append(method.getName()).append('=');
            try {
                method.setAccessible(true);
                out.append(safeValue(method.invoke(value)));
            } catch (Throwable error) {
                out.append(errorValue(unwrap(error)));
            }
        }

        out.append("\nallFields=");
        boolean first = true;
        for (Class<?> type = value.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            Field[] fields = type.getDeclaredFields();
            Arrays.sort(fields, Comparator.comparing(Field::getName));
            for (Field field : fields) {
                if (Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                if (!first) {
                    out.append(", ");
                }
                first = false;
                out.append(field.getName()).append('=');
                try {
                    field.setAccessible(true);
                    out.append(safeValue(field.get(value)));
                } catch (Throwable error) {
                    out.append(errorValue(unwrap(error)));
                }
            }
        }
        if (first) {
            out.append("<none>");
        }
        if (value instanceof Throwable) {
            Throwable throwable = (Throwable) value;
            out.append("\nthrowable=").append(errorValue(throwable));
            out.append("\ncause=").append(errorValue(throwable.getCause()));
        }
        return out.toString();
    }

    private static Throwable unwrap(Throwable error) {
        if (error instanceof InvocationTargetException
                && ((InvocationTargetException) error).getTargetException() != null) {
            return ((InvocationTargetException) error).getTargetException();
        }
        return error;
    }

    private static String safeValue(Object value) {
        String text;
        try {
            text = String.valueOf(value);
        } catch (Throwable error) {
            return errorValue(error);
        }
        if (text.length() > MAX_VALUE_LENGTH) {
            return text.substring(0, MAX_VALUE_LENGTH) + "…<truncated>";
        }
        return text;
    }

    private static String errorValue(Throwable error) {
        if (error == null) {
            return "null";
        }
        String message = error.getMessage();
        return "<" + error.getClass().getSimpleName()
                + (message == null || message.isEmpty() ? "" : ": " + message) + ">";
    }
}

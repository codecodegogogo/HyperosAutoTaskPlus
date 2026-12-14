package io.github.codecodegogogo.HyperosAutoTaskPlus;

import java.lang.reflect.InvocationTargetException;
import java.util.List;

/** Semantic model access shared by hooks and injected code. No host types or Xposed dependencies:
 * each class loader can load its own copy; shape checks always inspect the object's native base. */
public final class ModelCompat {
    private ModelCompat() {}

    private static Class<?> base(Object value, String name) {
        for (Class<?> type = value.getClass(); type != null; type = type.getSuperclass()) {
            if (type.getName().equals(name)) return type;
        }
        throw new IllegalArgumentException("Not a native model: " + name);
    }

    private static boolean declares(Class<?> type, String name, Class<?> result, Class<?>... args) {
        try { return type.getDeclaredMethod(name, args).getReturnType() == result; }
        catch (NoSuchMethodException ignored) { return false; }
    }

    public static boolean modernItem(Object item) {
        return itemShape(base(item, "com.miui.autotask.taskitem.TaskItem"));
    }

    private static boolean itemShape(Class<?> type) {
        if (declares(type, "p", void.class) && declares(type, "q", void.class, boolean.class)
                && declares(type, "t", void.class, String.class)) return true;
        if (declares(type, "o", void.class) && declares(type, "p", void.class, boolean.class)
                && declares(type, "s", void.class, String.class)) return false;
        throw new IllegalStateException("Unsupported TaskItem shape");
    }

    private static boolean modernBean(Object bean) {
        Class<?> type;
        try { type = base(bean, "com.miui.autotask.bean.r"); }
        catch (IllegalArgumentException notNative) {
            // Proxies/test doubles use the same host's exact TaskItem ABI, never their own names.
            try { return itemShape(Class.forName("com.miui.autotask.taskitem.TaskItem", false,
                    bean.getClass().getClassLoader())); }
            catch (ClassNotFoundException e) { throw new IllegalStateException(e); }
        }
        if (!declares(type, "o", boolean.class) && declares(type, "p", boolean.class)
                && declares(type, "q", boolean.class) && declares(type, "r", boolean.class)) return true;
        if (declares(type, "o", boolean.class) && declares(type, "p", boolean.class)
                && declares(type, "q", boolean.class)) return false;
        throw new IllegalStateException("Unsupported task bean shape");
    }

    private static Object invoke(Object target, String name, Class<?>[] types, Object... args) {
        try { return target.getClass().getMethod(name, types).invoke(target, args); }
        catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException) throw (RuntimeException) cause;
            if (cause instanceof Error) throw (Error) cause;
            throw new IllegalStateException("Model call failed: " + name, cause);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Missing model method: " + name, e);
        }
    }

    private static Object get(Object target, String oldName, String newName) {
        return invoke(target, modernItem(target) ? newName : oldName, new Class<?>[0]);
    }

    private static void set(Object target, String oldName, String newName, Class<?> type, Object value) {
        invoke(target, modernItem(target) ? newName : oldName, new Class<?>[]{type}, value);
    }

    public static void checked(Object item, boolean value) { set(item, "p", "q", boolean.class, value); }
    public static void uuid(Object item, String value) { set(item, "s", "t", String.class, value); }
    public static void instanceId(Object item, String value) { set(item, "q", "r", String.class, value); }
    public static void channel(Object item, String value) { set(item, "r", "s", String.class, value); }
    public static String restoreMethod(Object item) { return modernItem(item) ? "p" : "o"; }
    public static void restore(Object item) { invoke(item, restoreMethod(item), new Class<?>[0]); }
    public static boolean overridesRestore(Object item) {
        try { return item.getClass().getMethod(restoreMethod(item)).getDeclaringClass()
                != base(item, "com.miui.autotask.taskitem.TaskItem"); }
        catch (NoSuchMethodException e) { throw new IllegalStateException(e); }
    }

    public static boolean enabled(Object bean) { return flag(bean, "o", "p"); }
    public static boolean explicitExit(Object bean) { return flag(bean, "p", "q"); }
    public static boolean executed(Object bean) { return flag(bean, "q", "r"); }
    private static boolean flag(Object bean, String oldName, String newName) {
        return (Boolean) invoke(bean, modernBean(bean) ? newName : oldName, new Class<?>[0]);
    }
    public static void state(Object bean, int value) { state(bean, "D", value); }
    public static void state(Object bean, String legacySetter, int value) {
        // 12.3.5's b2.j used E already; retain that explicit legacy mapping.
        invoke(bean, modernBean(bean) ? "E" : legacySetter, new Class<?>[]{int.class}, value);
    }
    public static void actions(Object bean, List<?> values) { beanList(bean, "s", "t", values); }
    public static void conditions(Object bean, List<?> values) { beanList(bean, "t", "u", values); }
    public static void exits(Object bean, List<?> values) { beanList(bean, "y", "z", values); }
    private static void beanList(Object bean, String oldName, String newName, List<?> values) {
        invoke(bean, modernBean(bean) ? newName : oldName, new Class<?>[]{List.class}, values);
    }

    public static int timeType(Object item) { return (Integer) get(item, "z", "A"); }
    public static int startTime(Object item) { return (Integer) get(item, "y", "z"); }
    public static int endTime(Object item) { return (Integer) get(item, "u", "v"); }
    public static int excludeTime(Object item) { return (Integer) get(item, "v", "w"); }
    public static Object repeat(Object item) { return get(item, "x", "y"); }
    public static void timeType(Object item, int value) { set(item, "E", "F", int.class, value); }
    public static void startTime(Object item, int value) { set(item, "D", "E", int.class, value); }
    public static void endTime(Object item, int value) { set(item, "A", "B", int.class, value); }
    public static void excludeTime(Object item, int value) { set(item, "B", "C", int.class, value); }
    public static void repeat(Object item, Object value) {
        try {
            Class<?> days = Class.forName("com.miui.powercenter.bootshutdown.DaysOfWeek", false,
                    item.getClass().getClassLoader());
            set(item, "C", "D", days, value);
        } catch (ClassNotFoundException e) { throw new IllegalStateException(e); }
    }

    public static String appName(Object item) { return (String) get(item, "u", "v"); }
    public static List<?> appNames(Object item) { return (List<?>) get(item, "v", "w"); }
    public static String packageName(Object item) { return (String) get(item, "y", "z"); }
    public static List<?> packages(Object item) { return (List<?>) get(item, "z", "A"); }
    public static boolean switchValue(Object item) { return (Boolean) get(item, "t", "u"); }
    public static int switchIndex(Object item) { return (Integer) get(item, "u", "v"); }
    public static void switchValue(Object item, boolean value) { set(item, "v", "w", boolean.class, value); }
    public static void defaultRow(Object item, boolean value) { set(item, "u", "v", boolean.class, value); }
    public static String address(Object item) { return (String) get(item, "t", "u"); }
}

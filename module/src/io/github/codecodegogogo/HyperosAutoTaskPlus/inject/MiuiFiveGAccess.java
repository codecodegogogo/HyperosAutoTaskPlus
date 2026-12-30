package io.github.codecodegogogo.HyperosAutoTaskPlus.inject;

import android.content.Context;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/** 使用小米设置中的原生用户 5G 开关，不用通用网络位图冒充这个开关。 */
final class MiuiFiveGAccess {
    private MiuiFiveGAccess() {}

    static Preference capture(Context context, int selection) throws ReflectiveOperationException {
        int subscription = MobileNetworkAccess.resolveSubscription(context, selection);
        if (subscription < 0) throw new IllegalStateException("所选 SIM 卡未插入或未启用");
        int slot = MobileNetworkAccess.slotIndex(subscription);
        if (slot < 0) throw new IllegalStateException("所选 SIM 卡槽不可用");
        Class<?> type = Class.forName("miui.telephony.TelephonyManager");
        Object manager = invoke(type.getMethod("getDefault"), null);
        Preference result = capture(manager, slot);
        result.subscription = subscription;
        return result;
    }

    /** 测试直接传入原生接口替身，不读取真实设备。 */
    static Preference capture(Object manager, int slot) throws ReflectiveOperationException {
        if (manager == null || slot < 0 || slot > 1) throw new IllegalArgumentException("SIM 卡槽无效");
        Class<?> type = manager.getClass();
        Class<?> api = type;
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            if ("miui.telephony.TelephonyManager".equals(current.getName())) { api = current; break; }
        }
        Method read = api.getMethod("isUserFiveGEnabled", int.class);
        Method write = api.getMethod("setUserFiveGEnabled", boolean.class, int.class);
        if (read.getReturnType() != boolean.class || write.getReturnType() != void.class) {
            throw new IllegalStateException("小米 5G 接口不兼容");
        }
        // framework 基类中的空实现不是有效的 5G 服务。
        if ("miui.telephony.TelephonyManager".equals(type.getMethod(write.getName(), boolean.class, int.class)
                .getDeclaringClass().getName())) throw new IllegalStateException("小米原生 5G 服务不可用");
        if (!Boolean.TRUE.equals(invoke(api.getMethod("isFiveGCapable"), manager))) {
            throw new IllegalStateException("设备不支持小米 5G 开关");
        }
        boolean original = (Boolean) invoke(read, manager, slot);
        return new Preference(manager, read, write, slot, original);
    }

    private static Object invoke(Method method, Object target, Object... arguments) throws ReflectiveOperationException {
        try { return method.invoke(target, arguments); }
        catch (InvocationTargetException error) {
            Throwable cause = error.getCause();
            if (cause instanceof RuntimeException) throw (RuntimeException) cause;
            throw error;
        }
    }

    static final class Preference {
        final Object manager;
        final Method read;
        final Method write;
        final int slot;
        final boolean original;
        int subscription = -1;
        Preference(Object manager, Method read, Method write, int slot, boolean original) {
            this.manager = manager; this.read = read; this.write = write;
            this.slot = slot; this.original = original;
        }
        void write(boolean enabled) throws ReflectiveOperationException {
            verifyIdentity();
            invoke(write, manager, enabled, slot);
        }
        boolean isApplied(boolean enabled) throws ReflectiveOperationException {
            verifyIdentity();
            return (Boolean) invoke(read, manager, slot) == enabled;
        }
        private void verifyIdentity() throws ReflectiveOperationException {
            if (subscription >= 0 && MobileNetworkAccess.slotIndex(subscription) != slot) {
                throw new IllegalStateException("原 SIM 卡已移除或卡槽已改变");
            }
        }
    }
}

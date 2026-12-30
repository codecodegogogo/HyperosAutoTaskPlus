package io.github.codecodegogogo.HyperosAutoTaskPlus.inject;

import android.content.Context;
import android.telephony.TelephonyManager;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/** 将默认数据卡/卡1/卡2映射到当前有效订阅；只读取编号，不读取号码或身份信息。 */
final class MobileNetworkAccess {
    private MobileNetworkAccess() {}

    static int defaultDataSubscription() throws ReflectiveOperationException {
        Class<?> type = Class.forName("android.telephony.SubscriptionManager");
        return ((Number) call(type.getMethod("getDefaultDataSubscriptionId"), null)).intValue();
    }

    static int slotIndex(int subscription) throws ReflectiveOperationException {
        Class<?> type = Class.forName("android.telephony.SubscriptionManager");
        return ((Number) call(type.getMethod("getSlotIndex", int.class), null, subscription)).intValue();
    }

    static int resolveSubscription(Context context, int selection) throws ReflectiveOperationException {
        if (!SimPicker.valid(selection)) throw new IllegalArgumentException("SIM 卡选择无效");
        if (selection == 0) return defaultDataSubscription();
        Object subscriptions = context.getSystemService("telephony_subscription_service");
        return resolveSelectedSubscription(subscriptions, selection);
    }

    static int resolveSelectedSubscription(Object subscriptions, int selection) throws ReflectiveOperationException {
        if (selection != 1 && selection != 2) throw new IllegalArgumentException("SIM 卡选择无效");
        if (subscriptions == null) throw new IllegalStateException("SIM 卡服务不可用");
        Object info = call(subscriptions.getClass().getMethod("getActiveSubscriptionInfoForSimSlotIndex", int.class),
                subscriptions, selection - 1);
        if (info == null) return -1;
        return ((Number) call(info.getClass().getMethod("getSubscriptionId"), info)).intValue();
    }

    static TelephonyManager forSubscription(Context context, int subscription) throws ReflectiveOperationException {
        if (subscription < 0) throw new IllegalStateException("所选 SIM 卡未插入或未启用");
        Object manager = context.getSystemService(Context.TELEPHONY_SERVICE);
        if (!(manager instanceof TelephonyManager)) throw new IllegalStateException("电话服务不可用");
        Object scoped = call(manager.getClass().getMethod("createForSubscriptionId", int.class), manager, subscription);
        if (!(scoped instanceof TelephonyManager)) throw new IllegalStateException("所选 SIM 卡不可用");
        return (TelephonyManager) scoped;
    }

    private static Object call(Method method, Object target, Object... args) throws ReflectiveOperationException {
        try { return method.invoke(target, args); }
        catch (InvocationTargetException error) {
            Throwable cause = error.getCause();
            if (cause instanceof RuntimeException) throw (RuntimeException) cause;
            throw error;
        }
    }
}

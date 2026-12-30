package io.github.codecodegogogo.HyperosAutoTaskPlus.inject;

/** 小米原生开关的按卡读写、恢复、拒绝与未生效测试；不接触真实手机。 */
public final class MobileNetworkAccessTest {
    public static void main(String[] args) throws Exception {
        Subscriptions subscriptions = new Subscriptions();
        check(MobileNetworkAccess.resolveSelectedSubscription(subscriptions, 1) == 10, "卡1映射到当前订阅");
        check(MobileNetworkAccess.resolveSelectedSubscription(subscriptions, 2) == 20, "卡2映射到当前订阅");
        subscriptions.second = null;
        check(MobileNetworkAccess.resolveSelectedSubscription(subscriptions, 2) == -1, "卡2缺失不退回卡1");
        subscriptions.first = new Subscription(30);
        check(MobileNetworkAccess.resolveSelectedSubscription(subscriptions, 1) == 30, "换卡重新解析订阅");
        NativePhone phone = new NativePhone();
        phone.enabled[0] = false;
        phone.enabled[1] = true;
        MiuiFiveGAccess.Preference first = MiuiFiveGAccess.capture(phone, 0);
        MiuiFiveGAccess.Preference second = MiuiFiveGAccess.capture(phone, 1);
        check(!first.original && second.original, "分别记录卡1和卡2原始开关");
        first.write(true);
        check(first.isApplied(true) && phone.lastSlot == 0, "卡1开启原生5G");
        check(second.isApplied(true), "卡1操作不改变卡2");
        second.write(false);
        check(second.isApplied(false) && first.isApplied(true) && phone.lastSlot == 1, "卡2关闭原生5G");
        first.write(first.original);
        second.write(second.original);
        check(!phone.enabled[0] && phone.enabled[1], "各卡准确恢复原始开关");
        check(phone.genericCalls == 0, "未调用通用网络偏好");
        phone.supported = false;
        rejects(() -> MiuiFiveGAccess.capture(phone, 0), IllegalStateException.class, "设备不支持时拒绝操作");
        phone.supported = true;
        rejects(() -> MiuiFiveGAccess.capture(phone, 2), IllegalArgumentException.class, "非法卡槽不能写入");
        phone.denied = true;
        rejects(() -> MiuiFiveGAccess.capture(phone, 0), SecurityException.class, "权限拒绝原样报告");
        phone.denied = false;
        phone.silent = true;
        first.write(true);
        check(!first.isApplied(true), "原生调用未生效通过读回识别");
        first.subscription = 10;
        android.telephony.SubscriptionManager.setTestSlot(10, 0);
        check(first.isApplied(false), "恢复前确认原订阅仍在原卡槽");
        android.telephony.SubscriptionManager.setTestSlot(10, -1);
        rejects(() -> first.write(first.original), IllegalStateException.class, "原卡移除后拒绝恢复到替换卡");
        android.telephony.SubscriptionManager.setTestSlot(10, 1);
        rejects(() -> first.write(first.original), IllegalStateException.class, "原卡换槽后拒绝恢复错误卡槽");
        rejects(() -> MiuiFiveGAccess.capture(new GenericPhone(), 0), NoSuchMethodException.class,
                "只有通用接口不能冒充小米5G开关");
        System.out.println("MobileNetworkAccessTest: OK (native Xiaomi switch, per-SIM isolation)");
    }
    public static class NativePhone {
        public final boolean[] enabled = new boolean[2];
        public boolean supported = true, denied, silent;
        public int lastSlot = -1, genericCalls;
        public boolean isFiveGCapable() { return supported; }
        public boolean isUserFiveGEnabled(int slot) {
            if (denied) throw new SecurityException("denied");
            return enabled[slot];
        }
        public void setUserFiveGEnabled(boolean value, int slot) {
            if (denied) throw new SecurityException("denied");
            lastSlot = slot;
            if (!silent) enabled[slot] = value;
        }
        public long getAllowedNetworkTypesForReason(int reason) { genericCalls++; return 0; }
        public void setAllowedNetworkTypesForReason(int reason, long mask) { genericCalls++; }
    }
    public static class GenericPhone {
        public long getAllowedNetworkTypesForReason(int reason) { return 0; }
        public void setAllowedNetworkTypesForReason(int reason, long mask) {}
    }
    public static class Subscription {
        private final int id;
        public Subscription(int id) { this.id = id; }
        public int getSubscriptionId() { return id; }
    }
    public static class Subscriptions {
        public Subscription first = new Subscription(10), second = new Subscription(20);
        public Subscription getActiveSubscriptionInfoForSimSlotIndex(int slot) {
            return slot == 0 ? first : slot == 1 ? second : null;
        }
    }
    private interface Action { void run() throws Exception; }
    private static void rejects(Action action, Class<? extends Exception> type, String message) throws Exception {
        try { action.run(); } catch (Exception error) { if (type.isInstance(error)) return; throw error; }
        throw new AssertionError(message);
    }
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}

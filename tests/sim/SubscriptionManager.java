package android.telephony;

/** 仅供离线验证卡被移除/替换时的恢复保护，不进入模块 APK。 */
public final class SubscriptionManager {
    private static final java.util.Map<Integer, Integer> SLOTS = new java.util.HashMap<>();
    public static int getSlotIndex(int subscription) { return SLOTS.getOrDefault(subscription, -1); }
    public static void setTestSlot(int subscription, int slot) { SLOTS.put(subscription, slot); }
}

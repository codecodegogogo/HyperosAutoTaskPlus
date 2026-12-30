package io.github.codecodegogogo.HyperosAutoTaskPlus.inject;

import com.miui.autotask.taskitem.TaskItem;
import io.github.codecodegogogo.HyperosAutoTaskPlus.FirstAppKeys;
import io.github.codecodegogogo.HyperosAutoTaskPlus.ModelCompat;

/** 类型、比较方向和 dBm 阈值均随宿主任务序列化。未知读数不满足任何方向。 */
public class SignalConditionItem extends TaskItem {
    private static final long serialVersionUID = 1L;
    public static final int BELOW = 0;
    public static final int AT_LEAST = 1;
    public static final int UNAVAILABLE = 2;
    public static final int AVAILABLE = 3;

    private boolean mobile;
    private int comparison = BELOW;
    private int thresholdDbm = -75;
    private int simSelection;

    public SignalConditionItem() {}

    public SignalConditionItem(boolean mobile) {
        this.mobile = mobile;
        this.thresholdDbm = mobile ? -110 : -75;
    }

    @Override public String e() {
        return mobile ? FirstAppKeys.KEY_MOBILE_SIGNAL_CONDITION : FirstAppKeys.KEY_WIFI_SIGNAL_CONDITION;
    }
    @Override public String h() { return SignalRuntime.title(mobile); }
    @Override public String g() { return SignalRuntime.summary(this); }
    @Override public int b() { return SignalRuntime.icon(mobile, 1); }
    @Override public int c() { return SignalRuntime.icon(mobile, 0); }
    @Override public int i() { return SignalRuntime.icon(mobile, 2); }
    @Override public boolean l() {
        return comparison >= BELOW && comparison <= AVAILABLE
                && validThreshold(mobile, thresholdDbm) && SimPicker.valid(simSelection);
    }
    @Override public boolean m() { return SignalRuntime.evaluate(this); }

    public boolean isMobile() { return mobile; }
    public int getComparison() { return comparison; }
    public int getThresholdDbm() { return thresholdDbm; }
    public int getSimSelection() { return simSelection; }
    public void setSimSelection(int value) {
        if (!SimPicker.valid(value)) throw new IllegalArgumentException("SIM 卡选择无效");
        simSelection = value;
    }
    public void set(int comparison, int thresholdDbm) {
        if (comparison < BELOW || comparison > AVAILABLE || !validThreshold(mobile, thresholdDbm)) {
            throw new IllegalArgumentException("信号条件参数无效");
        }
        this.comparison = comparison;
        this.thresholdDbm = thresholdDbm;
    }

    public static boolean validThreshold(boolean mobile, int dbm) {
        return dbm >= (mobile ? -160 : -126) && dbm <= -1;
    }

    /** available 仅表示确知连接/服务状态；null 是未采集到或权限不足。 */
    public boolean matches(Boolean available, Integer dbm) {
        if (!l() || available == null) return false;
        if (comparison == UNAVAILABLE) return !available;
        if (comparison == AVAILABLE) return available;
        if (!available || dbm == null || !validThreshold(mobile, dbm)) return false;
        return comparison == BELOW ? dbm < thresholdDbm : dbm >= thresholdDbm;
    }

    SignalConditionItem opposite() {
        SignalConditionItem result = new SignalConditionItem(mobile);
        result.set(oppositeComparison(comparison), thresholdDbm);
        result.setSimSelection(simSelection);
        ModelCompat.uuid(result, j());
        return result;
    }

    static int oppositeComparison(int value) {
        switch (value) {
            case BELOW: return AT_LEAST;
            case AT_LEAST: return BELOW;
            case UNAVAILABLE: return AVAILABLE;
            case AVAILABLE: return UNAVAILABLE;
            default: throw new IllegalArgumentException("信号比较方向无效");
        }
    }
}

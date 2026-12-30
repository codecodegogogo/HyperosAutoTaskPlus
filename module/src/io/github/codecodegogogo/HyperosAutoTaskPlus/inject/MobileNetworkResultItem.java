package io.github.codecodegogogo.HyperosAutoTaskPlus.inject;

import com.miui.autotask.taskitem.TaskItem;
import io.github.codecodegogogo.HyperosAutoTaskPlus.FirstAppKeys;
import java.util.Map;
import java.util.LinkedHashMap;

public class MobileNetworkResultItem extends TaskItem {
    private static final long serialVersionUID = 1L;
    private boolean fiveG = true;
    private int simSelection;
    // 运行中保存每张实际执行过的数据卡的原始偏好；不把设备状态持久化到任务配置。
    private transient Map<Integer, MiuiFiveGAccess.Preference> originals;
    private transient long generation;

    @Override public String e() { return FirstAppKeys.KEY_MOBILE_NETWORK_RESULT; }
    @Override public String h() { return MobileNetworkRuntime.title(); }
    @Override public String g() { return SimPicker.name(simSelection) + " · " + MobileNetworkRuntime.summary(fiveG); }
    @Override public int b() { return SignalRuntime.icon(true, 1); }
    @Override public int c() { return SignalRuntime.icon(true, 0); }
    @Override public int i() { return SignalRuntime.icon(true, 2); }
    @Override public boolean l() { return SimPicker.valid(simSelection); }
    @Override public void n() { MobileNetworkRuntime.apply(this); }
    @Override public void o() { MobileNetworkRuntime.restore(this); }
    public void p() { o(); } // 安全服务 13.8.1 的恢复入口
    public boolean isFiveG() { return fiveG; }
    public void setFiveG(boolean value) { fiveG = value; }
    public int getSimSelection() { return simSelection; }
    public void setSimSelection(int value) {
        if (!SimPicker.valid(value)) throw new IllegalArgumentException("SIM 卡选择无效");
        simSelection = value;
    }
    Map<Integer, MiuiFiveGAccess.Preference> originals() {
        if (originals == null) originals = new LinkedHashMap<>();
        return originals;
    }
    long advance() { return ++generation; }
    boolean isCurrent(long value) { return generation == value; }
}

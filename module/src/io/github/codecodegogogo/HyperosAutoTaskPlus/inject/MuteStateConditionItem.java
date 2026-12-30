package io.github.codecodegogogo.HyperosAutoTaskPlus.inject;

import com.miui.autotask.taskitem.MuteConditionItem;
import io.github.codecodegogogo.HyperosAutoTaskPlus.ModelCompat;

/** 原生 switchValue 表示静音/勿扰模式，closed 单独表示开启/关闭。 */
public class MuteStateConditionItem extends MuteConditionItem {
    private static final long serialVersionUID = 1L;
    private boolean closed;
    private boolean muteStateManaged;
    public boolean isClosed() { return closed; }
    public boolean isMuteStateManaged() { return muteStateManaged; }
    public void setClosed(boolean value) { closed = value; muteStateManaged = true; }
    @Override public String g() {
        if (!closed) return super.g();
        boolean silent = ModelCompat.switchValue(this);
        return InjectUi.zh() ? (silent ? "关闭静音" : "关闭勿扰")
                : (silent ? "Silent mode off" : "Do not disturb off");
    }
    @Override public boolean m() {
        return MuteStateRuntime.evaluate(this);
    }
}

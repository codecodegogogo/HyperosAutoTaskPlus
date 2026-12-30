package io.github.codecodegogogo.HyperosAutoTaskPlus;

import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/** 信号条件沿用宿主的添加、编辑、反序列化与引擎注册入口。 */
final class SignalConditionHook {
    private static final String RUNTIME = "SignalRuntime";

    private SignalConditionHook() {}

    static void install(XC_LoadPackage.LoadPackageParam lp) {
        ClassLoader cl = lp.classLoader;
        Class<?> item = XposedHelpers.findClass(ConditionHookSupport.CLASS_TASK_ITEM, cl);
        HookUtils.step("M0(signal)", () -> {
            ConditionHookSupport.hookFactory(cl, RUNTIME, FirstAppKeys::isSignalKey);
            ConditionHookSupport.hookCategory(cl, RUNTIME, FirstAppKeys.CATEGORY_COMMUNICATION,
                    null, false, FirstAppKeys.KEY_WIFI_SIGNAL_CONDITION, FirstAppKeys.KEY_MOBILE_SIGNAL_CONDITION);
            ConditionHookSupport.hookOppositeKey(cl, FirstAppKeys::isSignalKey);
            ConditionHookSupport.hookOpposite(cl, item, RUNTIME);
        });
        HookUtils.step("dialogs(signal)", () -> ConditionHookSupport.hookDialogs(cl, item, RUNTIME));
        HookUtils.step("engine(signal)", () -> ConditionHookSupport.hookEngine(cl, item, RUNTIME));
    }
}

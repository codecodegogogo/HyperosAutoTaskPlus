package io.github.codecodegogogo.HyperosAutoTaskPlus;

import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/** 保留静音/勿扰的模式，自动退出条件只反转开启/关闭，沿用原生广播和引擎注册。 */
final class MuteExitConditionHook {
    private MuteExitConditionHook() {}
    static void install(XC_LoadPackage.LoadPackageParam lp) {
        Class<?> item = XposedHelpers.findClass(ConditionHookSupport.CLASS_TASK_ITEM, lp.classLoader);
        HookUtils.step("mute state factory", () -> ConditionHookSupport.hookFactory(lp.classLoader,
                "MuteStateRuntime", key -> "key_mute_condition_item".equals(key)));
        HookUtils.step("mute state opposite", () -> ConditionHookSupport.hookOpposite(lp.classLoader, item, "MuteStateRuntime"));
        HookUtils.step("mute state editor", () -> ConditionHookSupport.hookDialogs(lp.classLoader, item, "MuteStateRuntime"));
        HookUtils.step("mute state engine", () -> ConditionHookSupport.hookEngine(lp.classLoader, item, "MuteStateRuntime"));
        HookUtils.step("mute legacy exit editor", () -> {
            Class<?> fragment = XposedHelpers.findClass("com.miui.autotask.fragment.NewTaskFragment", lp.classLoader);
            XposedHelpers.findAndHookMethod(fragment, "onCreatePreferences", android.os.Bundle.class, String.class,
                    new XC_MethodHook() {
                        @Override protected void afterHookedMethod(MethodHookParam param) {
                            Class<?> runtime = DexInjector.runtime("MuteStateRuntime");
                            if (runtime == null || param.hasThrowable()) return;
                            Object conditions = XposedHelpers.getObjectField(param.thisObject, "a");
                            Object exits = XposedHelpers.getObjectField(param.thisObject, "c");
                            if (conditions == null || exits == null) return;
                            int changed = (Integer) XposedHelpers.callStaticMethod(runtime, "reconcile",
                                    XposedHelpers.getObjectField(conditions, "b"), XposedHelpers.getObjectField(exits, "b"));
                            if (changed > 0) XposedHelpers.callMethod(XposedHelpers.getObjectField(exits, "c"), "notifyDataSetChanged");
                        }
                    });
        });
    }
}

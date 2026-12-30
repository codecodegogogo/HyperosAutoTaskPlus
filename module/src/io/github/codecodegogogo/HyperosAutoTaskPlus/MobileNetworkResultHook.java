package io.github.codecodegogogo.HyperosAutoTaskPlus;

import android.content.Context;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/** 4G/5G 结果进入原生设置项分类，并复用普通结果和再执行的编辑分发。 */
final class MobileNetworkResultHook {
    private static final String RUNTIME = "MobileNetworkRuntime";
    private MobileNetworkResultHook() {}

    static void install(XC_LoadPackage.LoadPackageParam lp) {
        ClassLoader cl = lp.classLoader;
        Class<?> item = XposedHelpers.findClass(ConditionHookSupport.CLASS_TASK_ITEM, cl);
        HookUtils.step("M0(mobile network)", () -> {
            ConditionHookSupport.hookFactory(cl, RUNTIME, FirstAppKeys::isMobileNetworkKey);
            XposedHelpers.findAndHookMethod(TargetResolver.factory(cl), "A", Context.class, new XC_MethodHook() {
                @Override @SuppressWarnings("unchecked")
                protected void afterHookedMethod(MethodHookParam param) {
                    if (DexInjector.runtime(RUNTIME) == null || !(param.getResult() instanceof Map)) return;
                    Map<Object, Object> categories = (Map<Object, Object>) param.getResult();
                    Object original = categories.get(FirstAppKeys.CATEGORY_RESULT_SETTING);
                    if (!(original instanceof List)) return;
                    List<String> keys = new ArrayList<>((List<String>) original);
                    if (!keys.contains(FirstAppKeys.KEY_MOBILE_NETWORK_RESULT)) {
                        keys.add(FirstAppKeys.KEY_MOBILE_NETWORK_RESULT);
                    }
                    categories.put(FirstAppKeys.CATEGORY_RESULT_SETTING, keys);
                }
            });
        });
        HookUtils.step("AddResult(mobile network)", () -> hookAdd(cl, item));
        HookUtils.step("G0(mobile network)", () -> hookEdit(cl, item));
    }
    private static void hookAdd(ClassLoader cl, Class<?> item) {
        Class<?> fragment = XposedHelpers.findClass("com.miui.autotask.fragment.AddResultFragment", cl);
        Method click = HookUtils.findMethod(fragment, new String[]{"u2", "r2"}, void.class, item);
        Method apply = HookUtils.findMethod(fragment, new String[]{"w0", "t0"}, void.class, item);
        if (click == null || apply == null) throw new IllegalStateException("结果添加入口不可用");
        XposedBridge.hookMethod(click, new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                Object value = param.args[0];
                if (!ConditionHookSupport.isItem(RUNTIME, value)) return;
                param.setResult(null);
                Object self = param.thisObject;
                Object activity = XposedHelpers.callMethod(self, "getActivity");
                if (activity == null) return;
                Runnable confirm = () -> HookUtils.invokeMethod(apply, self, value);
                XposedHelpers.callStaticMethod(DexInjector.runtime(RUNTIME), "pickAndApply", activity, value, confirm);
            }
        });
    }
    private static void hookEdit(ClassLoader cl, Class<?> item) {
        Method edit = InvisibleModeResultHook.findEditMethod(TargetResolver.editor(cl), item);
        if (edit == null) throw new IllegalStateException("结果编辑入口不可用");
        XposedBridge.hookMethod(edit, new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                Object value = param.args[1];
                if (!ConditionHookSupport.isItem(RUNTIME, value)) return;
                param.setResult(null);
                Object adapter = param.args[2];
                int position = (Integer) param.args[3];
                if (param.args[0] == null || adapter == null) return;
                Runnable confirm = () -> XposedHelpers.callMethod(adapter, "notifyItemChanged", position);
                XposedHelpers.callStaticMethod(DexInjector.runtime(RUNTIME), "pickAndApply", param.args[0], value, confirm);
            }
        });
    }
}

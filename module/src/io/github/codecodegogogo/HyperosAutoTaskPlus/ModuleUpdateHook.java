package io.github.codecodegogogo.HyperosAutoTaskPlus;

import android.app.Activity;
import android.view.Menu;
import java.lang.reflect.Method;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/** 自动任务首页自动检查，在设置齿轮左侧加入无弹窗更新提示。 */
final class ModuleUpdateHook {
    private static final String RUNTIME = "ModuleInfoRuntime";
    private ModuleUpdateHook() {}
    static void install(XC_LoadPackage.LoadPackageParam lp) {
        Class<?> activity = XposedHelpers.findClass("com.miui.autotask.activity.TaskManagerActivity", lp.classLoader);
        HookUtils.step("module update menu", () -> XposedHelpers.findAndHookMethod(activity, "onCreateOptionsMenu", Menu.class,
                new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam param) {
                        invoke("bindMenu", param.thisObject, param.args[0]);
                    }
                }));
        HookUtils.step("module update resume", () -> XposedHelpers.findAndHookMethod(activity, "onResume",
                new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam param) { invoke("autoCheck", param.thisObject); }
                }));
        Method destroy = HookUtils.findMethod(activity, "onDestroy", void.class);
        if (destroy != null) XposedBridge.hookMethod(destroy, new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                if (activity.isInstance(param.thisObject)) invoke("forget", param.thisObject);
            }
        });
    }
    private static void invoke(String method, Object... arguments) {
        Class<?> runtime = DexInjector.runtime(RUNTIME);
        if (runtime == null) return;
        try { XposedHelpers.callStaticMethod(runtime, method, arguments); }
        catch (Throwable error) { XposedBridge.log(MainHook.TAG + ": module update " + method + " failed"); XposedBridge.log(error); }
    }
}

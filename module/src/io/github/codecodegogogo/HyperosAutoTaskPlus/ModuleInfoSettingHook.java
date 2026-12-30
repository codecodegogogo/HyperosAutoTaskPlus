package io.github.codecodegogogo.HyperosAutoTaskPlus;

import android.content.Context;
import android.os.Bundle;
import android.view.View;
import java.lang.reflect.Method;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/** 在原生自动任务设置页加入独立模块信息卡，不新建设置页面。 */
final class ModuleInfoSettingHook {
    private static final String KEY = "hyper_auto_module_info";
    private static final String RUNTIME = "ModuleInfoRuntime";
    private ModuleInfoSettingHook() {}
    static void install(XC_LoadPackage.LoadPackageParam lp) {
        ClassLoader loader = lp.classLoader;
        Class<?> fragment = XposedHelpers.findClass("com.miui.autotask.fragment.NewTaskSettingFragment", loader);
        XposedHelpers.findAndHookMethod(fragment, "onCreatePreferences", Bundle.class, String.class, new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                if (param.hasThrowable()) return;
                try { add(param.thisObject, loader); }
                catch (Throwable error) { XposedBridge.log(MainHook.TAG + ": module info card failed"); XposedBridge.log(error); }
            }
        });
        Class<?> preference = XposedHelpers.findClass("androidx.preference.Preference", loader);
        for (Method method : preference.getDeclaredMethods()) {
            if (!"onBindViewHolder".equals(method.getName()) || method.getParameterTypes().length != 1) continue;
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        Class<?> runtime = DexInjector.runtime(RUNTIME);
                        if (runtime != null) XposedHelpers.callStaticMethod(runtime, "resetCard",
                                XposedHelpers.getObjectField(param.args[0], "itemView"));
                    } catch (Throwable error) { XposedBridge.log(MainHook.TAG + ": module info reset failed: " + error); }
                }
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    if (!KEY.equals(XposedHelpers.callMethod(param.thisObject, "getKey"))) return;
                    try {
                        Context context = (Context) XposedHelpers.getAdditionalInstanceField(param.thisObject, "moduleInfoActivity");
                        View itemView = (View) XposedHelpers.getObjectField(param.args[0], "itemView");
                        Class<?> runtime = DexInjector.runtime(RUNTIME);
                        if (context != null && runtime != null)
                            XposedHelpers.callStaticMethod(runtime, "bindCard", context, itemView);
                    } catch (Throwable error) { XposedBridge.log(MainHook.TAG + ": module info bind failed: " + error); }
                }
            });
            break;
        }
    }
    private static void add(Object fragment, ClassLoader loader) {
        Object screen = XposedHelpers.callMethod(fragment, "getPreferenceScreen");
        if (screen == null || XposedHelpers.callMethod(screen, "findPreference", KEY) != null) return;
        Context context = (Context) XposedHelpers.callMethod(fragment, "getActivity");
        if (context == null) return;
        Object category = XposedHelpers.newInstance(XposedHelpers.findClass("androidx.preference.PreferenceCategory", loader), context);
        XposedHelpers.callMethod(category, "setKey", "hyper_auto_module_info_category");
        XposedHelpers.callMethod(category, "setTitle", "");
        XposedHelpers.callMethod(category, "setOrder", 1000);
        Object row = XposedHelpers.newInstance(XposedHelpers.findClass("androidx.preference.Preference", loader), context);
        XposedHelpers.callMethod(row, "setKey", KEY);
        XposedHelpers.callMethod(row, "setTitle", ModuleUpdatePolicy.MODULE_NAME);
        XposedHelpers.callMethod(row, "setWidgetLayoutResource", android.R.layout.simple_list_item_1);
        XposedHelpers.callMethod(row, "setPersistent", false);
        XposedHelpers.callMethod(row, "setSelectable", false);
        XposedHelpers.setAdditionalInstanceField(row, "moduleInfoActivity", context);
        XposedHelpers.callMethod(screen, "addPreference", category);
        XposedHelpers.callMethod(category, "addPreference", row);
    }
}

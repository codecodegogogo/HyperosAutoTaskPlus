package io.github.codecodegogogo.HyperosAutoTaskPlus;

import android.app.Application;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XC_MethodReplacement;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/** 手机管家 13.6.0 / 13.8.1 的 Macro 专用适配，不改 Macro 配置或系统 APK。 */
final class MacroForegroundHook {
    private static final String BASE = "com.miui.gamebooster.service.";
    private static final String SUPPORTED_VERSION = "13.6.0-260914.0.1";
    private static final String VERSION_13_8_1 = "13.8.1-261023.0.1";
    private final Object lock = new Object();
    private final MacroSessionState state = new MacroSessionState();
    private final ThreadLocal<String> dockGame = new ThreadLocal<>();
    private final List<XC_MethodHook.Unhook> installed = new ArrayList<>();
    private Method platform, folded, foldBlocked, ready, foreground, startService, noUsingMacro;
    private Method dockPackage;
    private Field packageField, uidField, outer;

    static void install(XC_LoadPackage.LoadPackageParam lp) throws Throwable {
        String process = lp.processName;
        if (!("com.miui.securitycenter".equals(process)
                || "com.miui.securitycenter:ui".equals(process)
                || "com.miui.securitycenter.remote".equals(process))) return;
        // 在 attach 后校验实际版本；不以同签名的其他混淆方法冒充已适配方法。
        XposedBridge.hookMethod(Application.class.getDeclaredMethod("attach", Context.class), new XC_MethodHook() {
            private boolean attempted;
            @Override protected void afterHookedMethod(MethodHookParam param) {
                if (attempted || param.hasThrowable()) return;
                attempted = true;
                HookUtils.step("macro " + process, () -> {
                    Context context = (Context) param.args[0];
                    String version = context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName;
                    boolean version136 = SUPPORTED_VERSION.equals(version);
                    boolean version138 = VERSION_13_8_1.equals(version);
                    if (!version136 && !version138) {
                        log("跳过未适配手机管家版本 " + version);
                        return;
                    }
                    new MacroForegroundHook().installResolved(lp.classLoader, process, version138);
                });
            }
        });
    }

    private void installResolved(ClassLoader loader, String process, boolean version138) throws Throwable {
        String macroClass = version138 ? "da.b" : "ea.b";
        String callbackClass = BASE + (version138 ? "GameBoosterService$c" : "GameBoosterService$b");
        String receiverClass = BASE + (version138 ? "GameBoosterService$j" : "GameBoosterService$g");
        String macroGateClass = version138 ? "l8.b" : "m8.b";
        String platformName = version138 ? "f" : "e";
        String eligibilityName = version138 ? "h" : "g";
        String startName = version138 ? "k" : "j";
        String stopName = version138 ? "l" : "k";
        Class<?> macro = loader.loadClass(macroClass);
        Class<?> service = loader.loadClass(BASE + "GameBoosterService");
        Class<?> callback = loader.loadClass(callbackClass);
        Class<?> receiver = loader.loadClass(receiverClass);
        Class<?> dock = loader.loadClass(BASE + "DockWindowManagerService");
        Class<?> info = loader.loadClass("miui.process.ForegroundInfo");
        Class<?> c0 = loader.loadClass("com.miui.gamebooster.utils.c0");
        platform = exact(macro, platformName, boolean.class, boolean.class);
        folded = exact(c0, "d", boolean.class);
        foldBlocked = exact(c0, "c", boolean.class, Context.class);
        ready = exact(loader.loadClass(macroGateClass), "e", boolean.class, Context.class);
        noUsingMacro = exact(macro, "d", boolean.class, Context.class, String.class);
        foreground = exact(loader.loadClass(BASE + "a1"), "e", info);
        startService = Context.class.getMethod("startForegroundService", Intent.class);
        Method eligibility = exact(macro, eligibilityName, boolean.class, Context.class, String.class, boolean.class);
        Method start = exact(macro, startName, void.class, Context.class, String.class, int.class, boolean.class);
        Method stop = exact(macro, stopName, void.class, Context.class);
        Method changed = exact(callback, "onForegroundInfoChanged", boolean.class, info);
        // Both paths enqueue game-exit message 0x74; 13.8.1 s0() refreshes the game list.
        Method exit = exact(service, version138 ? "v0" : "s0", void.class);
        Method destroy = exact(service, "onDestroy", void.class);
        Method receive = exact(receiver, "onReceive", void.class, Context.class, Intent.class);
        Method dockCleanup = exact(dock, "d2", void.class);
        Method dockExit = exact(dock, "J0", void.class, int.class);
        dockPackage = exact(dock, "L0", String.class);
        outer = callback.getDeclaredField("a");
        if (outer.getType() != service) throw new NoSuchFieldException("callback.a");
        outer.setAccessible(true);
        packageField = info.getField("mForegroundPackageName");
        uidField = info.getField("mForegroundUid");
        if (packageField.getType() != String.class || uidField.getType() != int.class)
            throw new NoSuchFieldException("ForegroundInfo types");
        for (Method method : new Method[]{platform, folded, foldBlocked, ready, foreground, noUsingMacro, eligibility, start, stop}) {
            if (!Modifier.isStatic(method.getModifiers())) throw new IllegalStateException("Expected static " + method);
        }
        // 完整解析后才安装；安装异常时回滚本进程已安装的所有 Macro Hook。
        try {
            hook(eligibility, new XC_MethodReplacement() {
                @Override protected Object replaceHookedMethod(MethodHookParam p) throws Throwable {
                    try { return eligible((Context) p.args[0], (Boolean) p.args[2]); }
                    catch (Throwable t) {
                        logError(t);
                        return XposedBridge.invokeOriginalMethod(p.method, null, p.args);
                    }
                }
            });
            // 按已核实原 j 复刻必要检查与协议，仅移除 Macro 专属尺寸拒绝分支。
            hook(start, new XC_MethodReplacement() {
                @Override protected Object replaceHookedMethod(MethodHookParam p) {
                    try { launch((Context) p.args[0], (String) p.args[1], (Boolean) p.args[3]); }
                    catch (Throwable t) { logError(t); }
                    return null;
                }
            });
            if ("com.miui.securitycenter.remote".equals(process)) {
                hook(changed, new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam p) {
                        if (p.hasThrowable()) return;
                        safely(() -> {
                            Context context = (Context) outer.get(p.thisObject);
                            Object infoNow = p.args[0];
                            if (infoNow == null) return;
                            synchronized (lock) {
                                String current = foregroundPackage();
                                boolean usable = screenUsable(context);
                                stopIfLeft(context, current, usable);
                                String pkg = (String) packageField.get(infoNow);
                                if (Boolean.TRUE.equals(p.getResult()) && usable && pkg != null
                                        && pkg.equals(current) && state.needsStart(pkg)
                                        && launch(context, pkg, false)) state.started(pkg);
                            }
                        });
                    }
                });
                hook(exit, new XC_MethodHook() {
                    @Override protected void beforeHookedMethod(MethodHookParam p) {
                        safely(() -> { synchronized (lock) {
                            Context context = (Context) p.thisObject;
                            stopIfLeft(context, foregroundPackage(), screenUsable(context));
                        }});
                    }
                });
                hook(destroy, new XC_MethodHook() {
                    @Override protected void beforeHookedMethod(MethodHookParam p) {
                        safely(() -> { synchronized (lock) { stopSession((Context) p.thisObject); }});
                    }
                });
                hook(receive, new XC_MethodHook() {
                    @Override protected void beforeHookedMethod(MethodHookParam p) {
                        Intent intent = (Intent) p.args[1];
                        if (intent != null && Intent.ACTION_SCREEN_OFF.equals(intent.getAction()))
                            safely(() -> { synchronized (lock) { stopSession((Context) p.args[0]); }});
                    }
                });
            }
            if ("com.miui.securitycenter:ui".equals(process)) {
                hook(dockCleanup, dockScope());
                hook(dockExit, dockScope());
                hook(stop, new XC_MethodHook() {
                    @Override protected void beforeHookedMethod(MethodHookParam p) {
                        String pkg = dockGame.get();
                        if (pkg == null) return;
                        safely(() -> {
                            if (MacroSessionState.protectDock(pkg, foregroundPackage(), screenUsable((Context) p.args[0])))
                                p.setResult(null);
                        });
                    }
                });
            }
            log("已安装 " + (version138 ? VERSION_13_8_1 : SUPPORTED_VERSION) + " / " + process);
        } catch (Throwable t) {
            for (XC_MethodHook.Unhook unhook : installed) unhook.unhook();
            throw t;
        }
    }

    private XC_MethodHook dockScope() {
        return new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                p.setObjectExtra("macro.previousDock", dockGame.get());
                safely(() -> dockGame.set((String) dockPackage.invoke(p.thisObject)));
            }
            @Override protected void afterHookedMethod(MethodHookParam p) {
                String previous = (String) p.getObjectExtra("macro.previousDock");
                if (previous == null) dockGame.remove(); else dockGame.set(previous);
            }
        };
    }

    private boolean eligible(Context context, boolean checkInstalled) throws Throwable {
        return context != null && !((Boolean) folded.invoke(null) && (Boolean) foldBlocked.invoke(null, context))
                && (Boolean) platform.invoke(null, checkInstalled);
    }

    private boolean launch(Context context, String pkg, boolean clickIcon) throws Throwable {
        if (context == null || pkg == null || pkg.isEmpty()) return false;
        Context app = context.getApplicationContext();
        if (app == null) app = context;
        if (!(Boolean) ready.invoke(null, app) || !eligible(context, true)) return false;
        // Preserve the Macro app's per-game opt-in check on automatic (non-icon) starts.
        if (!clickIcon && (Boolean) noUsingMacro.invoke(null, context, pkg)) return false;
        Intent intent = macroIntent().putExtra("clickIcon", clickIcon).putExtra("gamePackage", pkg);
        boolean started = startService.invoke(context, intent) != null;
        log(started ? "启动请求已发送，clickIcon=" + clickIcon : "启动请求未建立服务");
        return started;
    }

    private String foregroundPackage() throws Throwable {
        Object info = foreground.invoke(null);
        return info == null ? null : (String) packageField.get(info);
    }

    private void stopIfLeft(Context context, String foreground, boolean usable) {
        if (state.shouldStop(foreground, usable)) stopSession(context);
    }

    private void stopSession(Context context) {
        if (!state.hasSession()) return;
        context.stopService(macroIntent());
        state.stopped();
        log("已结束前台游戏连招会话");
    }

    @SuppressWarnings("deprecation")
    private static boolean screenUsable(Context context) {
        PowerManager power = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        KeyguardManager keyguard = (KeyguardManager) context.getSystemService(Context.KEYGUARD_SERVICE);
        return power != null && power.isScreenOn() && keyguard != null && !keyguard.isKeyguardLocked();
    }

    private static Intent macroIntent() {
        return new Intent().setClassName("com.xiaomi.macro", "com.xiaomi.macro.MainService");
    }

    private void hook(Method method, XC_MethodHook callback) { installed.add(XposedBridge.hookMethod(method, callback)); }

    private static Method exact(Class<?> cls, String name, Class<?> result, Class<?>... args) throws Exception {
        cls.getDeclaredMethod(name, args); // 禁止 HookUtils 的跨名称兜底用于本版本适配。
        Method method = HookUtils.findMethod(cls, name, result, args);
        if (method == null) throw new NoSuchMethodException(cls.getName() + "." + name);
        return method;
    }

    private static void safely(HookUtils.Step action) {
        try { action.run(); } catch (Throwable t) { logError(t); }
    }
    private static void log(String message) { XposedBridge.log(MainHook.TAG + ": Macro " + message); }
    private static void logError(Throwable t) { log("操作失败，保留宿主流程"); XposedBridge.log(t); }
}

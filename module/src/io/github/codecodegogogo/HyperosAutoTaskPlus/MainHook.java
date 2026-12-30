package io.github.codecodegogogo.HyperosAutoTaskPlus;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Hyper自动任务增强：为 HyperOS 安全服务（com.miui.securitycenter）的「自动任务」补功能。
 *
 * 目前包含：
 *   1. {@link UnlockAppResultHook}      使用「启动/离开应用」条件时允许选「打开应用」结果；
 *   2. {@link FirstAppConditionHook}    新增「首次启动应用 / 首次离开应用」两个条件，
 *      按进程是否在内存中触发，而不是前台切换；
 *   3. {@link InvisibleModeResultHook}  新增「隐身模式」结果，可在任务中开启/关闭权限中心的隐身模式；
 *   4. {@link ScreenStateConditionHook} 新增「屏幕状态」条件（亮屏 / 息屏持续指定时长）；
 *   5. {@link ExitConditionHook}        退出条件列表放开增删改；
 *   6. {@link IntervalConditionHook}    新增「时间间隔」条件（每隔 N 秒/分钟/小时/天）；
 *   7. {@link SensorConditionHook}      新增「传感器」分类：设备动作（翻转 / 摇晃）、光线；
 *   8. {@link GeofenceConditionHook}    新增「到达 / 离开地理围栏」条件（可自定义半径）。
 *   9. {@link DeviceActionResultHook}   新增录音、录屏、截图、拍照、拨号、短信、邮件和播放音频结果。
 *  10. {@link UnlockFailureConditionHook} 连续解锁失败次数；SystemUI 负责提供认证事件。
 *  11. {@link ActionChainResultHook} 录制和回放触摸动作链。
 *  12. {@link ThenExecutionHook} 可添加多组按秒 / 分钟延迟的「再执行」。
 *  13. {@link AppUsageConditionHook} 应用在指定统计范围内的累计使用时长条件。
 *  14. {@link CtaBypassHook} 拒绝联网后不再弹出隐私声明页。
 *  15. {@link ToastSettingHook} 在自动任务设置页增加模块 Toast 开关。
 *  16. {@link MacroForegroundHook} 放宽 Macro 专属游戏限制，并跟随前台游戏恢复/停止。
 *
 * 目标版本：安全服务 12.3.5、12.3.2、12.8.6、13.5.9 与 13.6.0。混淆名（g2.M0、b2.j 等）随版本可能变化，
 * 各 hook 均按签名兜底并独立 try/catch，某一处失效不影响其余功能。
 */
public class MainHook implements IXposedHookLoadPackage {

    static final String TAG = "HyperAutoEnh";

    private static final String TARGET_PKG = "com.miui.securitycenter";

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (UnlockFailureSourceHook.SYSTEM_UI.equals(lpparam.packageName)) {
            HookUtils.step("SystemUI unlock source", () -> UnlockFailureSourceHook.install(lpparam));
            return;
        }
        if (!TARGET_PKG.equals(lpparam.packageName)) {
            return;
        }

        XposedBridge.log(TAG + ": load in " + lpparam.processName);

        HookUtils.step("macro foreground lifecycle", () -> MacroForegroundHook.install(lpparam));
        HookUtils.step("cta bypass", () -> CtaBypassHook.install(lpparam));
        HookUtils.step("toast setting", () -> ToastSettingHook.install(lpparam));
        HookUtils.step("module info setting", () -> ModuleInfoSettingHook.install(lpparam));
        HookUtils.step("module update notice", () -> ModuleUpdateHook.install(lpparam));

        try {
            UnlockAppResultHook.install(lpparam);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": 解锁「打开应用」结果 hook 失败");
            XposedBridge.log(t);
        }

        try {
            FirstAppConditionHook.install(lpparam);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": 「首次启动/离开应用」条件 hook 失败");
            XposedBridge.log(t);
        }

        try {
            AppUsageConditionHook.install(lpparam);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": 「应用使用时长」条件 hook 失败");
            XposedBridge.log(t);
        }

        try {
            InvisibleModeResultHook.install(lpparam);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": 「隐身模式」结果 hook 失败");
            XposedBridge.log(t);
        }

        try {
            ScreenStateConditionHook.install(lpparam);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": 「屏幕状态」条件 hook 失败");
            XposedBridge.log(t);
        }

        // Install first so editor reconciliation runs after the general exit-list hooks.
        HookUtils.step("time period exit", () -> TimeExitConditionHook.install(lpparam));
        try {
            ExitConditionHook.install(lpparam);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": 「自定义退出条件」hook 失败");
            XposedBridge.log(t);
        }

        try {
            IntervalConditionHook.install(lpparam);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": 「时间间隔」条件 hook 失败");
            XposedBridge.log(t);
        }

        try {
            SensorConditionHook.install(lpparam);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": 「传感器」条件 hook 失败");
            XposedBridge.log(t);
        }

        try {
            GeofenceConditionHook.install(lpparam);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": 「地理围栏」条件 hook 失败");
            XposedBridge.log(t);
        }

        try {
            DeviceActionResultHook.install(lpparam);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": 「设备操作」结果 hook 失败");
            XposedBridge.log(t);
        }

        try {
            ActionChainResultHook.install(lpparam);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": 「动作链」结果 hook 失败");
            XposedBridge.log(t);
        }

        HookUtils.step("unlock failure condition", () -> UnlockFailureConditionHook.install(lpparam));
        HookUtils.step("signal conditions", () -> SignalConditionHook.install(lpparam));
        HookUtils.step("mobile network result", () -> MobileNetworkResultHook.install(lpparam));
        HookUtils.step("mute exit condition", () -> MuteExitConditionHook.install(lpparam));

        HookUtils.step("then execution factory", () -> ConditionHookSupport.hookFactory(
                lpparam.classLoader, "ThenRuntime", FirstAppKeys::isThenExecutionKey));
        HookUtils.step("then execution editor", () -> ThenExecutionHook.install(lpparam));
        HookUtils.step("then execution engine", () -> ThenExecutionEngineHook.install(lpparam));
    }
}

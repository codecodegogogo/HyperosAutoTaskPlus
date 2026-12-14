package io.github.codecodegogogo.HyperosAutoTaskPlus;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * 跳过「拒绝联网后弹出的隐私声明页」。
 *
 * 安全服务把「允许安全服务联网」这个系统属性同时当作隐私政策是否已同意：
 * 拒绝联网后该属性为 false，打开手机管家主页或「添加条件」页时会拉起
 * SystemAppPermissionDialogActivity 隐私声明页。这里让检查方法 D() 固定返回 true，
 * 页面不再启动。只改变进程内判断，不写回系统属性，也不会真的恢复网络。
 *
 * 各版本的隐私设置工具类混淆名不同，按候选名查找，并用同类的 W(boolean) 写入方法校验。
 */
final class CtaBypassHook {
    private static final String TAG = MainHook.TAG;

    /** 12.3.2/12.3.5、12.6.5、12.7.5、12.8.6、13.2.5、13.5.9/13.6.0、13.8.1 */
    private static final String[] CLASSES = {
            "Z7.z", "U7.z", "o8.B", "k8.C", "pi.x", "aj.z", "zi.z"};

    private CtaBypassHook() {}

    static boolean isTaskManagerConsentCaller(StackTraceElement[] stack) {
        if (stack == null) return false;
        boolean autoTaskActivity = false;
        boolean baseCta = false;
        for (StackTraceElement frame : stack) {
            if (frame == null) continue;
            String owner = frame.getClassName();
            String method = frame.getMethodName();
            if ("com.miui.securityscan.MainFragment".equals(owner) && "N1".equals(method)) return true;
            if ("com.miui.autotask.activity.AddBaseActivity".equals(owner)
                    && ("onCreate".equals(method) || "acquireCTAPermissionsForResult".equals(method))) {
                autoTaskActivity = true;
            }
            if ("com.miui.common.base.BaseAcquireCtaActivity".equals(owner)
                    && "acquireCTAPermissionsForResult".equals(method)) baseCta = true;
        }
        return autoTaskActivity && baseCta;
    }

    static void install(XC_LoadPackage.LoadPackageParam lp) {
        String process = lp.processName;
        int classMissing = 0;
        int methodMismatch = 0;
        int hookFailed = 0;

        for (String name : CLASSES) {
            final Class<?> cls;
            try {
                cls = Class.forName(name, false, lp.classLoader);
            } catch (ClassNotFoundException e) {
                classMissing++;
                XposedBridge.log(TAG + ": CTA 候选类不存在：" + name + "（" + process + "）");
                continue;
            } catch (Throwable t) {
                classMissing++;
                XposedBridge.log(TAG + ": CTA 候选类加载异常：" + name + "（" + process + "）");
                XposedBridge.log(t);
                continue;
            }

            final Method check;
            try {
                check = cls.getDeclaredMethod("D");
                if (!Modifier.isStatic(check.getModifiers())
                        || check.getReturnType() != boolean.class
                        || check.getParameterTypes().length != 0) {
                    methodMismatch++;
                    XposedBridge.log(TAG + ": CTA D() 签名不匹配：" + name + "（" + process + "）");
                    continue;
                }
            } catch (NoSuchMethodException e) {
                methodMismatch++;
                XposedBridge.log(TAG + ": CTA 候选缺少 D()：" + name + "（" + process + "）");
                continue;
            } catch (Throwable t) {
                methodMismatch++;
                XposedBridge.log(TAG + ": CTA 检查 D() 异常：" + name + "（" + process + "）");
                XposedBridge.log(t);
                continue;
            }

            try {
                // 同一个隐私设置类里还需有 W(boolean) 写入方法，避免只凭 D() 命中无关类。
                Method write = cls.getDeclaredMethod("W", boolean.class);
                if (write.getReturnType() != void.class) {
                    methodMismatch++;
                    XposedBridge.log(TAG + ": CTA W(boolean) 签名不匹配：" + name + "（" + process + "）");
                    continue;
                }
            } catch (NoSuchMethodException e) {
                methodMismatch++;
                XposedBridge.log(TAG + ": CTA 候选缺少 W(boolean)：" + name + "（" + process + "）");
                continue;
            } catch (Throwable t) {
                methodMismatch++;
                XposedBridge.log(TAG + ": CTA 检查 W(boolean) 异常：" + name + "（" + process + "）");
                XposedBridge.log(t);
                continue;
            }

            try {
                XposedBridge.hookMethod(check, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (isTaskManagerConsentCaller(Thread.currentThread().getStackTrace())) {
                            param.setResult(true);
                        }
                    }
                });
                XposedBridge.log(TAG + ": 已限定自动任务联网声明页拦截（" + name + "，" + process + "）");
                return;
            } catch (Throwable t) {
                hookFailed++;
                XposedBridge.log(TAG + ": CTA Hook 安装失败：" + name + "（" + process + "）");
                XposedBridge.log(t);
            }
        }

        XposedBridge.log(TAG + ": CTA 未命中汇总（" + process + "）：候选=" + CLASSES.length
                + "，类加载失败=" + classMissing + "，方法不匹配=" + methodMismatch
                + "，Hook 安装失败=" + hookFailed);
        throw new IllegalStateException("未找到可用的隐私声明检查类，process=" + process);
    }
}

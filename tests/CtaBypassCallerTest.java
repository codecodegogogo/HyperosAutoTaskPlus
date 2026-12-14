package io.github.codecodegogogo.HyperosAutoTaskPlus;

public final class CtaBypassCallerTest {
    public static void main(String[] args) {
        check(CtaBypassHook.isTaskManagerConsentCaller(new StackTraceElement[]{
                frame("zi.z", "D"), frame("com.miui.securityscan.MainFragment", "N1")}),
                "security center home CTA caller is allowed");
        check(CtaBypassHook.isTaskManagerConsentCaller(new StackTraceElement[]{
                frame("zi.z", "D"), frame("com.miui.common.base.BaseAcquireCtaActivity", "acquireCTAPermissionsForResult"),
                frame("com.miui.autotask.activity.AddBaseActivity", "onCreate")}),
                "auto-task AddBaseActivity CTA is allowed irrespective of stack frame order");
        check(!CtaBypassHook.isTaskManagerConsentCaller(new StackTraceElement[]{
                frame("zi.z", "D"), frame("com.miui.common.base.BaseAcquireCtaActivity", "acquireCTAPermissionsForResult"),
                frame("com.miui.antispam.ui.activity.MainActivity", "onCreate")}),
                "unrelated CTA subclasses are not allowed");
        check(!CtaBypassHook.isTaskManagerConsentCaller(new StackTraceElement[]{
                frame("zi.z", "D"), frame("com.miui.luckymoney.service.CloudControlReceiver", "onReceive")}),
                "network consent checks remain unchanged");
        check(!CtaBypassHook.isTaskManagerConsentCaller(null), "null stack is conservative");
        System.out.println("CtaBypassCallerTest: 5 assertions passed");
    }

    private static StackTraceElement frame(String owner, String method) {
        return new StackTraceElement(owner, method, "fixture", 1);
    }
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}

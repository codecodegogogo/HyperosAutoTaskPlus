package io.github.codecodegogogo.HyperosAutoTaskPlus.inject;

import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.Resources;
import android.provider.Settings;
import android.util.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Locale;

import miuix.appcompat.app.AlertDialog;

/**
 * 「隐身模式」结果的运行时：真正去切换隐身模式，以及给编辑页弹「开启/关闭」单选框。
 *
 * 13.8.1 的 com.miui.permcenter.w$a.d(Context, boolean) 使用 w.l 作为支持门禁；
 * n 是无关的功能标志，不能用它推断隐身模式支持。旧版候选仅在其门禁经过验证时启用。
 * 未确认支持或宿主写入器不可用时保持保守，不写设置/属性，也不启动服务。
 *
 * 这个类被注入到安全中心的 ClassLoader 里，hook 侧只能通过反射调用这里的 public static 方法，
 * 参数类型统一用 Context / Object / Runnable，避免跨 ClassLoader 的类型不匹配。
 */
public final class InvisibleModeRuntime {

    private static final String TAG = "HyperAutoEnh";

    private static final String SETTING_STATE = "key_invisible_mode_state";
    /** 与具体写入器严格配对，禁止跨版本猜字段。 */
    private static final String[][] STATE_WRITER_FEATURE = {
            // 13.6 v$a 的门禁尚无可靠本地证据，不启用未经验证的字段配对。
            {"com.miui.permcenter.w$a", "com.miui.permcenter.w", "l"}
    };
    private static final String CLASS_SERVICE = "com.miui.permcenter.service.InvisibleModeService";
    private static final String ACTION_SWITCHED = "miui.security.invisible.switch";

    /** 单选框里的两项，顺序与 SwitchTypeItem.u() 一致：0 = 开启，1 = 关闭 */
    private static final int INDEX_ON = 0;

    private static Context sContext;
    private static volatile int sIcon;

    private InvisibleModeRuntime() {
    }

    // ------------------------------------------------------------------ 给 hook 侧用的入口

    /** 注入完成后由 hook 侧调用一次，传入 Application 的 Context */
    public static void init(Context context) {
        if (context != null && sContext == null) {
            Context app = context.getApplicationContext();
            sContext = app != null ? app : context;
        }
    }

    public static Class<?> itemClass() {
        return InvisibleModeResultItem.class;
    }

    public static Object newItem() {
        return new InvisibleModeResultItem();
    }

    public static boolean isItem(Object item) {
        return item instanceof InvisibleModeResultItem;
    }

    /**
     * 弹出「开启 / 关闭」单选框，默认选中 item 当前的值。
     * 点「确定」才把选择写回 item 并回调 onConfirm；取消则 item 原样不动。
     * 对话框样式沿用安全中心自己的 miuix AlertDialog，和原生 WLAN/定位的一致。
     */
    public static void pickAndApply(Context context, Object itemObj, final Runnable onConfirm) {
        if (context == null || !(itemObj instanceof InvisibleModeResultItem)) {
            return;
        }
        final InvisibleModeResultItem item = (InvisibleModeResultItem) itemObj;
        final int[] picked = {io.github.codecodegogogo.HyperosAutoTaskPlus.ModelCompat.switchIndex(item)};
        new AlertDialog.Builder(context)
                .setTitle(title())
                .setSingleChoiceItems(new CharSequence[]{onText(), offText()}, picked[0],
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                picked[0] = which;
                            }
                        })
                .setPositiveButton(android.R.string.ok, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        io.github.codecodegogogo.HyperosAutoTaskPlus.ModelCompat.switchValue(item, picked[0] == INDEX_ON);
                        if (onConfirm != null) {
                            onConfirm.run();
                        }
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    // ------------------------------------------------------------------ 切换隐身模式

    /** 当前隐身模式是否开启（读取宿主共用的 Secure 状态项） */
    public static boolean isOn() {
        Context ctx = context();
        return ctx != null
                && Settings.Secure.getInt(ctx.getContentResolver(), SETTING_STATE, 0) == 1;
    }

    static void apply(boolean on) {
        Context ctx = context();
        if (ctx == null) {
            Log.e(TAG, "invisible mode: no context, skip");
            return;
        }
        if (!writeState(ctx, on)) {
            Log.w(TAG, "invisible mode: no verified supported host writer, skip");
            return;
        }
        try {
            ctx.startService(new Intent().setClassName(ctx.getPackageName(), CLASS_SERVICE));
        } catch (Throwable t) {
            Log.e(TAG, "invisible mode: start InvisibleModeService failed", t);
        }
        try {
            ctx.sendBroadcast(new Intent(ACTION_SWITCHED).setPackage(ctx.getPackageName()));
        } catch (Throwable t) {
            Log.w(TAG, "invisible mode: notify switch failed", t);
        }
        Log.i(TAG, "invisible mode -> " + (on ? "on" : "off"));
    }

    /** 只有字段存在且为 true 时才调用原生写入器；反射失败绝不退化为直接写设置。 */
    private static boolean writeState(Context ctx, boolean on) {
        for (String[] pair : STATE_WRITER_FEATURE) {
            try {
                ClassLoader loader = InvisibleModeRuntime.class.getClassLoader();
                Class<?> writerClass = Class.forName(pair[0], true, loader);
                Class<?> featureClass = Class.forName(pair[1], true, loader);
                Field gate = featureClass.getField(pair[2]);
                if (gate.getType() != boolean.class || !gate.getBoolean(null)) {
                    Log.i(TAG, "invisible mode: host support gate disabled");
                    return false;
                }
                Method writer = writerClass.getMethod("d", Context.class, boolean.class);
                writer.invoke(null, ctx, on);
                return true;
            } catch (Throwable t) {
                Log.w(TAG, "invisible mode: verified host writer unavailable", t);
            }
        }
        return false;
    }

    private static Context context() {
        if (sContext != null) {
            return sContext;
        }
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object app = at.getMethod("currentApplication").invoke(null);
            if (app instanceof Context) {
                sContext = (Context) app;
            }
        } catch (Throwable ignored) {
            // 没有就返回 null，调用方自行处理
        }
        return sContext;
    }

    // ------------------------------------------------------------------ 文案 / 图标

    /**
     * 文案和图标都尽量借安全中心自己的资源（按名字找，避免写死随版本漂移的 id），
     * 找不到再退回按系统语言给的中/英两套。
     */
    public static String title() {
        String s = appString("cetus_invisible_mode");
        if (s != null) {
            return s;
        }
        return zh() ? "隐身模式" : "Incognito";
    }

    static String summary(boolean on) {
        if (zh()) {
            return (on ? onText() : offText()) + title();
        }
        return (on ? "Turn on " : "Turn off ") + title();
    }

    private static String onText() {
        String s = appString("auto_task_operation_open");
        return s != null ? s : (zh() ? "开启" : "On");
    }

    private static String offText() {
        String s = appString("auto_task_operation_close");
        return s != null ? s : (zh() ? "关闭" : "Off");
    }

    /**
     * 自动任务的结果图标都是 28dp 圆角方块 + 白色图形；安全中心里没有隐身模式的这种图标，
     * 借用同风格的「隐私保护」logo。都找不到时用系统自带的锁图标兜底，绝不能返回 0
     * （Preference.setIcon(0) 会抛 NotFoundException）。
     */
    static int icon() {
        int id = sIcon;
        if (id != 0) {
            return id;
        }
        id = appDrawable("privacy_settings_logo");
        if (id == 0) {
            id = appDrawable("perm_group_location_icon");
        }
        if (id == 0) {
            id = android.R.drawable.ic_secure;
        }
        sIcon = id;
        return id;
    }

    private static String appString(String name) {
        Context ctx = context();
        if (ctx == null) {
            return null;
        }
        try {
            Resources res = ctx.getResources();
            int id = res.getIdentifier(name, "string", ctx.getPackageName());
            return id == 0 ? null : res.getString(id);
        } catch (Throwable t) {
            return null;
        }
    }

    private static int appDrawable(String name) {
        Context ctx = context();
        if (ctx == null) {
            return 0;
        }
        try {
            return ctx.getResources().getIdentifier(name, "drawable", ctx.getPackageName());
        } catch (Throwable t) {
            return 0;
        }
    }

    private static boolean zh() {
        return "zh".equals(Locale.getDefault().getLanguage());
    }
}

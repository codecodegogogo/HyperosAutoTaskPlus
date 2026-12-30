package io.github.codecodegogogo.HyperosAutoTaskPlus.inject;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;
import java.lang.ref.WeakReference;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import io.github.codecodegogogo.HyperosAutoTaskPlus.ModuleUpdatePolicy;

/** 自动检查仅更新状态；设置页以单行卡片展示，所有更新目标固定为最新Release。 */
public final class ModuleInfoRuntime {
    public static final int UPDATE_MENU_ID = 0x68a01701;
    private static final String PACKAGE = "io.github.codecodegogogo.HyperosAutoTaskPlus";
    private static final String PREFERENCES = "hyper_auto_module_updates";
    private static final String CARD_TAG = "hyper_auto_module_info_card";
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean CHECKING = new AtomicBoolean();
    private static final Map<Activity, WeakReference<MenuItem>> HINTS = new WeakHashMap<>();
    private ModuleInfoRuntime() {}

    public static String version(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(PACKAGE, 0);
            if (info.versionName != null) return info.versionName;
        } catch (Exception ignored) {}
        return ModuleUpdatePolicy.VERSION;
    }
    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }
    public static boolean hasUpdate(Context context) {
        return ModuleUpdatePolicy.hasUpdate(preferences(context).getString("latest_version", ""), version(context));
    }
    public static void autoCheck(Activity activity) {
        refreshViews();
        SharedPreferences saved = preferences(activity);
        if (ModuleUpdatePolicy.shouldCheck(System.currentTimeMillis(), saved.getLong("checked_at", 0),
                saved.getBoolean("last_success", false))) request(activity);
    }
    public static void bindMenu(Activity activity, Menu menu) {
        MenuItem item = menu.findItem(UPDATE_MENU_ID);
        if (item == null) {
            int order = 0;
            int group = 0;
            if (menu.size() > 0) {
                int minimum = Integer.MAX_VALUE;
                for (int index = 0; index < menu.size(); index++) {
                    MenuItem existing = menu.getItem(index);
                    if (existing.getOrder() < minimum) { minimum = existing.getOrder(); group = existing.getGroupId(); }
                }
                // Android 菜单第5类别排在默认类别前，设置项order=0时也在齿轮左侧。
                order = minimum > 0 ? minimum - 1 : 0x50000;
            }
            // 与齿轮使用相同的MIUI右侧菜单组，避免提示被放到标题左边。
            item = menu.add(group, UPDATE_MENU_ID, order, "有新更新");
            item.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
            TextView hint = new TextView(activity);
            hint.setText("• 有新更新");
            hint.setTextColor(0xFFC66B0B);
            hint.setTextSize(12);
            hint.setGravity(Gravity.CENTER);
            hint.setPadding(InjectUi.dp(activity, 8), 0, InjectUi.dp(activity, 8), 0);
            hint.setMinHeight(InjectUi.dp(activity, 44));
            hint.setOnClickListener(view -> openSettings(activity));
            item.setActionView(hint);
            item.setOnMenuItemClickListener(value -> { openSettings(activity); return true; });
        }
        item.setVisible(hasUpdate(activity));
        HINTS.put(activity, new WeakReference<>(item));
    }
    public static void forget(Activity activity) { HINTS.remove(activity); }
    private static void openSettings(Activity activity) {
        try {
            activity.startActivity(new Intent().setClassName(activity.getPackageName(),
                    "com.miui.autotask.activity.AutoTaskSettingActivity"));
        } catch (RuntimeException error) { openLatest(activity); }
    }
    public static void bindCard(Context context, View view) {
        TextView title = (TextView) view.findViewById(android.R.id.title);
        if (title != null) {
            title.setText(ModuleUpdatePolicy.MODULE_NAME);
            title.setSingleLine();
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setVisibility(View.VISIBLE);
        }
        View frameView = view.findViewById(android.R.id.widget_frame);
        if (!(frameView instanceof ViewGroup)) return;
        ViewGroup frame = (ViewGroup) frameView;
        resetCard(view);
        TextView versionLabel = new TextView(context);
        versionLabel.setTag(CARD_TAG);
        versionLabel.setText("V" + version(context));
        if (title != null) {
            versionLabel.setTextSize(TypedValue.COMPLEX_UNIT_PX, title.getTextSize());
            versionLabel.setTypeface(title.getTypeface());
            versionLabel.setTextColor(title.getTextColors());
        }
        versionLabel.setSingleLine();
        versionLabel.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        versionLabel.setPadding(InjectUi.dp(context, 12), 0, 0, 0);
        // 标题与最右侧版本均为普通文字，没有按钮背景或点击操作。
        frame.removeAllViews();
        frame.addView(versionLabel, new ViewGroup.LayoutParams(-2, -2));
        frame.setVisibility(View.VISIBLE);
    }
    public static void resetCard(View view) {
        View frameView = view.findViewById(android.R.id.widget_frame);
        if (!(frameView instanceof ViewGroup)) return;
        ViewGroup frame = (ViewGroup) frameView;
        for (int index = frame.getChildCount() - 1; index >= 0; index--) {
            View child = frame.getChildAt(index);
            if (CARD_TAG.equals(child.getTag())) {
                frame.removeView(child);
            }
        }
    }
    private static void refreshViews() {
        for (Map.Entry<Activity, WeakReference<MenuItem>> entry : new ArrayList<>(HINTS.entrySet())) {
            MenuItem item = entry.getValue().get();
            if (item != null && !entry.getKey().isFinishing()) item.setVisible(hasUpdate(entry.getKey()));
        }
    }
    private static void request(Context context) {
        if (!CHECKING.compareAndSet(false, true)) return;
        Context app = context.getApplicationContext();
        Context requestContext = app == null ? context : app;
        refreshViews();
        WORKER.execute(() -> {
            String latest = null;
            boolean success = false;
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL(ModuleUpdatePolicy.LATEST_API).openConnection();
                connection.setConnectTimeout(8_000);
                connection.setReadTimeout(8_000);
                connection.setInstanceFollowRedirects(false);
                connection.setRequestProperty("Accept", "application/vnd.github+json");
                connection.setRequestProperty("User-Agent", "HyperosAutoTaskPlus/" + ModuleUpdatePolicy.VERSION);
                int status = connection.getResponseCode();
                if (status == 404) { latest = ""; success = true; }
                else if (status == 200) {
                    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    try (InputStream stream = connection.getInputStream()) {
                        byte[] buffer = new byte[4096];
                        int length;
                        while ((length = stream.read(buffer)) != -1) {
                            if (bytes.size() + length > 512 * 1024) throw new IllegalStateException("更新响应过大");
                            bytes.write(buffer, 0, length);
                        }
                    }
                    Class<?> json = Class.forName("org.json.JSONObject");
                    Object release = json.getConstructor(String.class).newInstance(bytes.toString("UTF-8"));
                    java.lang.reflect.Method flags = json.getMethod("optBoolean", String.class);
                    if ((Boolean) flags.invoke(release, "draft") || (Boolean) flags.invoke(release, "prerelease"))
                        throw new IllegalStateException("未取得正式版本");
                    latest = (String) json.getMethod("getString", String.class).invoke(release, "tag_name");
                    ModuleUpdatePolicy.newer(latest, version(requestContext));
                    success = true;
                }
            } catch (Exception ignored) {}
            finally { if (connection != null) connection.disconnect(); }
            SharedPreferences.Editor save = preferences(requestContext).edit()
                    .putLong("checked_at", System.currentTimeMillis()).putBoolean("last_success", success);
            if (success) save.putString("latest_version", latest);
            save.apply();
            new Handler(Looper.getMainLooper()).post(() -> {
                CHECKING.set(false);
                refreshViews();
            });
        });
    }
    public static void openLatest(Context context) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(ModuleUpdatePolicy.LATEST_RELEASE));
            if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (RuntimeException error) {
            android.widget.Toast.makeText(context, "无法打开更新页面", android.widget.Toast.LENGTH_SHORT).show();
        }
    }
}

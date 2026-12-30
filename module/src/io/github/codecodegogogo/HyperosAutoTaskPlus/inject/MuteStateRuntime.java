package io.github.codecodegogogo.HyperosAutoTaskPlus.inject;

import android.content.Context;
import android.content.BroadcastReceiver;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import com.miui.autotask.taskitem.MuteConditionItem;
import io.github.codecodegogogo.HyperosAutoTaskPlus.ModelCompat;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class MuteStateRuntime {
    public static final String KEY = "key_mute_condition_item";
    private static final Map<String, MuteStateConditionItem> ITEMS = new ConcurrentHashMap<>();
    private static final Map<String, Boolean> LAST = new HashMap<>();
    private static Context sContext;
    private static Handler sHandler;
    private static BroadcastReceiver sReceiver;
    private static ContentObserver sObserver;
    private static boolean sListening;
    private MuteStateRuntime() {}
    public static Class<?> itemClass(String key) { return KEY.equals(key) ? MuteStateConditionItem.class : null; }
    public static Object newItem(String key) {
        if (!KEY.equals(key)) return null;
        MuteStateConditionItem item = new MuteStateConditionItem();
        item.setClosed(false);
        return item;
    }
    public static boolean isItem(Object value) { return value instanceof MuteConditionItem; }
    public static boolean matches(boolean silent, boolean closed, int ringerMode, int zenMode) {
        if (ringerMode < 0 || ringerMode > 2 || zenMode < 0) return false;
        boolean enabled = silent ? (ringerMode == 1 || (ringerMode == 0 && zenMode == 0)) : zenMode != 0;
        return closed ? !enabled : enabled;
    }
    static boolean evaluate(MuteStateConditionItem item) {
        Context context = sContext != null ? sContext : InjectUi.context();
        if (context == null) return false;
        try {
            AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            if (audio == null) return false;
            Class<?> settings = Class.forName("android.provider.Settings$Global");
            int zen = ((Number) settings.getMethod("getInt", android.content.ContentResolver.class,
                    String.class, int.class).invoke(null, context.getContentResolver(), "zen_mode", 0)).intValue();
            return matches(ModelCompat.switchValue(item), item.isClosed(), audio.getRingerMode(), zen);
        } catch (Exception error) { Log.w("HyperAutoEnh", "mute state read failed", error); return false; }
    }
    public static synchronized void start(Context context, Object engine) {
        EngineBridge.attach(engine);
        if (sHandler == null) {
            Context app = context.getApplicationContext();
            sContext = app != null ? app : context;
            sHandler = new Handler(Looper.getMainLooper());
        }
        sHandler.post(MuteStateRuntime::sync);
    }
    public static void register(Object value) {
        if (!(value instanceof MuteStateConditionItem)) return;
        MuteStateConditionItem item = (MuteStateConditionItem) value;
        if (TextUtils.isEmpty(item.j())) return;
        ITEMS.put(item.j(), item);
        if (sHandler != null) sHandler.post(() -> { LAST.remove(item.j()); sync(); });
    }
    public static void unregister(String uuid) {
        if (uuid == null) return;
        ITEMS.remove(uuid);
        if (sHandler != null) sHandler.post(() -> { LAST.remove(uuid); sync(); });
    }
    private static void sync() {
        if (sContext == null) return;
        if (ITEMS.isEmpty()) {
            if (sListening) {
                sContext.unregisterReceiver(sReceiver);
                sContext.getContentResolver().unregisterContentObserver(sObserver);
                sListening = false;
            }
            LAST.clear();
            return;
        }
        if (!sListening) {
            if (sReceiver == null) sReceiver = new BroadcastReceiver() {
                @Override public void onReceive(Context context, Intent intent) { notifyChanges(); }
            };
            if (sObserver == null) sObserver = new ContentObserver(sHandler) {
                @Override public void onChange(boolean selfChange) { notifyChanges(); }
            };
            IntentFilter filter = new IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION);
            filter.addAction("android.media.INTERNAL_RINGER_MODE_CHANGED_ACTION");
            filter.addAction("android.app.action.INTERRUPTION_FILTER_CHANGED");
            try {
                Class<?> settings = Class.forName("android.provider.Settings$Global");
                Uri uri = (Uri) settings.getMethod("getUriFor", String.class).invoke(null, "zen_mode");
                sContext.getContentResolver().registerContentObserver(uri, false, sObserver);
                try { sContext.registerReceiver(sReceiver, filter); }
                catch (RuntimeException error) { sContext.getContentResolver().unregisterContentObserver(sObserver); throw error; }
                sListening = true;
            } catch (Exception error) { Log.e("HyperAutoEnh", "mute state listener failed", error); }
        }
        notifyChanges();
    }
    private static void notifyChanges() {
        Map<String, MuteStateConditionItem> changed = new HashMap<>();
        for (Map.Entry<String, MuteStateConditionItem> entry : ITEMS.entrySet()) {
            boolean now = evaluate(entry.getValue());
            Boolean before = LAST.put(entry.getKey(), now);
            if (before == null || before != now) changed.put(entry.getKey(), entry.getValue());
        }
        EngineBridge.notify(changed, "mute state changed");
    }
    public static Object opposite(Object value) {
        if (!isItem(value)) return null;
        MuteStateConditionItem result = new MuteStateConditionItem();
        ModelCompat.switchValue(result, ModelCompat.switchValue(value));
        result.setClosed(!closed(value));
        ModelCompat.uuid(result, ((MuteConditionItem) value).j());
        return result;
    }
    public static int syncOpposite(Object source, List list) {
        if (!isItem(source) || list == null) return -1;
        for (int index = 0; index < list.size(); index++) {
            Object value = list.get(index);
            if (!isItem(value)) continue;
            if (value instanceof MuteStateConditionItem) {
                ModelCompat.switchValue(value, ModelCompat.switchValue(source));
                ((MuteStateConditionItem) value).setClosed(!closed(source));
            } else {
                MuteStateConditionItem replacement = (MuteStateConditionItem) opposite(source);
                ModelCompat.uuid(replacement, ((MuteConditionItem) value).j());
                replacement.code = ((MuteConditionItem) value).code;
                list.set(index, replacement);
            }
            return index;
        }
        return -1;
    }
    private static boolean closed(Object value) {
        return value instanceof MuteStateConditionItem && ((MuteStateConditionItem) value).isClosed();
    }
    /** 仅修正旧版与触发项 UUID 相同、被换成另一模式的自动退出项，不补回被删除的项。 */
    public static int reconcile(List conditions, List exits) {
        if (conditions == null || exits == null) return 0;
        int changed = 0;
        for (Object source : conditions) {
            if (!isItem(source)) continue;
            if (source instanceof MuteStateConditionItem && ((MuteStateConditionItem) source).isMuteStateManaged()) continue;
            String uuid = ((MuteConditionItem) source).j();
            if (uuid != null && !uuid.isEmpty()) {
                for (int index = 0; index < exits.size(); index++) {
                    Object target = exits.get(index);
                    if (!isItem(target) || !uuid.equals(((MuteConditionItem) target).j())) continue;
                    if (target instanceof MuteStateConditionItem && ((MuteStateConditionItem) target).isMuteStateManaged()) continue;
                    if (ModelCompat.switchValue(target) == ModelCompat.switchValue(source)) continue;
                    MuteStateConditionItem replacement = (MuteStateConditionItem) opposite(source);
                    replacement.code = ((MuteConditionItem) target).code;
                    exits.set(index, replacement);
                    changed++;
                }
            }
            if (source instanceof MuteStateConditionItem) ((MuteStateConditionItem) source).setClosed(closed(source));
        }
        return changed;
    }
    public static void pickAndApply(Context context, Object value, Runnable confirm) {
        if (context == null || !isItem(value)) return;
        List<CardPicker.Spec> specs = new ArrayList<>();
        String[] labels = InjectUi.zh() ? new String[]{"开启静音","关闭静音","开启勿扰","关闭勿扰"}
                : new String[]{"Silent mode on","Silent mode off","Do not disturb on","Do not disturb off"};
        for (String label : labels) {
            CardPicker.Spec spec = new CardPicker.Spec(label);
            spec.checkAtEnd = true;
            specs.add(spec);
        }
        int selected = (ModelCompat.switchValue(value) ? 0 : 2) + (closed(value) ? 1 : 0);
        CardPicker.show(context, ((MuteConditionItem) value).h(), specs, selected, (index, amount, unit) -> {
            ModelCompat.switchValue(value, index < 2);
            if (value instanceof MuteStateConditionItem) ((MuteStateConditionItem) value).setClosed(index % 2 == 1);
            if (confirm != null) confirm.run();
        });
    }
}

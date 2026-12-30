package io.github.codecodegogogo.HyperosAutoTaskPlus.inject;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;
import android.telephony.PhoneStateListener;
import android.telephony.ServiceState;
import android.telephony.SignalStrength;
import android.telephony.TelephonyManager;
import android.text.TextUtils;
import android.util.Log;
import com.miui.autotask.taskitem.TaskItem;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import io.github.codecodegogogo.HyperosAutoTaskPlus.FirstAppKeys;

/** 广播与电话服务回调实时更新；低频补采覆盖遗漏事件。没有启用任务时注销监听。 */
public final class SignalRuntime {
    private static final String TAG = "HyperAutoEnh";
    private static final long REFRESH_MILLIS = 30_000L;
    private static final ConcurrentHashMap<String, SignalConditionItem> ITEMS = new ConcurrentHashMap<>();
    private static final Map<String, Boolean> LAST = new HashMap<>(); // 仅主线程使用
    private static final Sample UNKNOWN = new Sample(null, null);
    private static volatile Sample sWifi = UNKNOWN;
    private static final ConcurrentHashMap<Integer, Sample> MOBILE_SAMPLES = new ConcurrentHashMap<>();
    private static final Map<Integer, PhoneBinding> PHONE_BINDINGS = new HashMap<>();
    private static volatile Context sContext;
    private static volatile Handler sHandler;
    private static boolean sReceiverOn;
    private static String sLastFailure;
    private static volatile int[] sWifiIcons;
    private static volatile int[] sMobileIcons;

    private SignalRuntime() {}

    private static final class Sample {
        final Boolean available;
        final Integer dbm;
        Sample(Boolean available, Integer dbm) { this.available = available; this.dbm = dbm; }
    }

    public static Class<?> itemClass(String key) {
        return FirstAppKeys.isSignalKey(key) ? SignalConditionItem.class : null;
    }
    public static Object newItem(String key) {
        return FirstAppKeys.isSignalKey(key)
                ? new SignalConditionItem(FirstAppKeys.KEY_MOBILE_SIGNAL_CONDITION.equals(key)) : null;
    }
    public static boolean isItem(Object item) { return item instanceof SignalConditionItem; }
    public static Object opposite(Object item) {
        return isItem(item) ? ((SignalConditionItem) item).opposite() : null;
    }
    public static int syncOpposite(Object value, List list) {
        if (!isItem(value) || list == null) return -1;
        SignalConditionItem source = (SignalConditionItem) value;
        for (int i = 0; i < list.size(); i++) {
            Object candidate = list.get(i);
            if (candidate instanceof SignalConditionItem
                    && ((SignalConditionItem) candidate).isMobile() == source.isMobile()) {
                ((SignalConditionItem) candidate).set(
                        SignalConditionItem.oppositeComparison(source.getComparison()), source.getThresholdDbm());
                ((SignalConditionItem) candidate).setSimSelection(source.getSimSelection());
                return i;
            }
        }
        return -1;
    }
    public static void pickAndApply(Context context, Object value, Runnable confirm) {
        if (context != null && isItem(value)) SignalEditor.show(context, (SignalConditionItem) value, confirm);
    }

    public static synchronized void start(Context context, Object engine) {
        EngineBridge.attach(engine);
        if (sContext == null) {
            Context app = context.getApplicationContext();
            sContext = app != null ? app : context;
            sHandler = new Handler(Looper.getMainLooper());
        }
        sHandler.post(SignalRuntime::sync);
    }
    public static void register(Object value) {
        if (!isItem(value)) return;
        SignalConditionItem item = (SignalConditionItem) value;
        String uuid = item.j();
        if (TextUtils.isEmpty(uuid)) return;
        ITEMS.put(uuid, item);
        Handler handler = sHandler;
        if (handler != null) handler.post(() -> { LAST.remove(uuid); sync(); });
    }
    public static void unregister(String uuid) {
        if (uuid == null || ITEMS.remove(uuid) == null) return;
        Handler handler = sHandler;
        if (handler != null) handler.post(() -> { LAST.remove(uuid); sync(); });
    }
    static boolean evaluate(SignalConditionItem item) {
        Sample sample = item.isMobile() ? MOBILE_SAMPLES.get(item.getSimSelection()) : sWifi;
        if (sample == null) return false;
        return item.matches(sample.available, sample.dbm);
    }

    private static boolean wants(boolean mobile) {
        for (SignalConditionItem item : ITEMS.values()) if (item.isMobile() == mobile) return true;
        return false;
    }
    private static void sync() {
        if (sContext == null) return;
        sHandler.removeCallbacks(REFRESH);
        if (ITEMS.isEmpty()) {
            if (sReceiverOn) {
                try { sContext.unregisterReceiver(ReceiverHolder.RECEIVER); }
                catch (RuntimeException error) { failure("unregister signal receiver", error); }
                sReceiverOn = false;
            }
            for (PhoneBinding binding : PHONE_BINDINGS.values()) binding.stop();
            PHONE_BINDINGS.clear();
            MOBILE_SAMPLES.clear();
            sWifi = UNKNOWN;
            LAST.clear();
            return;
        }
        if (!sReceiverOn) {
            IntentFilter filter = new IntentFilter();
            filter.addAction(WifiManager.RSSI_CHANGED_ACTION);
            filter.addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION);
            filter.addAction(WifiManager.WIFI_STATE_CHANGED_ACTION);
            filter.addAction("android.intent.action.ACTION_DEFAULT_DATA_SUBSCRIPTION_CHANGED");
            filter.addAction("android.intent.action.SIM_STATE_CHANGED");
            filter.addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED);
            try {
                sContext.registerReceiver(ReceiverHolder.RECEIVER, filter);
                sReceiverOn = true;
            } catch (RuntimeException error) { failure("register signal receiver", error); }
        }
        refresh();
    }
    private static final Runnable REFRESH = SignalRuntime::refresh;
    // 仅启动设备监听时创建 Android 组件，模型/配置操作无需无线服务。
    private static final class ReceiverHolder {
        static final BroadcastReceiver RECEIVER = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                // 不信任广播附带的读数，重新读取系统服务。
                refresh();
            }
        };
    }
    private static void refresh() {
        if (ITEMS.isEmpty()) return;
        if (wants(false)) readWifi(); else sWifi = UNKNOWN;
        for (int selection = 0; selection <= 2; selection++) {
            boolean wanted = false;
            for (SignalConditionItem item : ITEMS.values()) {
                if (item.isMobile() && item.getSimSelection() == selection) { wanted = true; break; }
            }
            if (wanted) readMobile(selection);
            else {
                PhoneBinding removed = PHONE_BINDINGS.remove(selection);
                if (removed != null) removed.stop();
                MOBILE_SAMPLES.remove(selection);
            }
        }
        notifyChanges();
        sHandler.removeCallbacks(REFRESH);
        sHandler.postDelayed(REFRESH, REFRESH_MILLIS);
    }
    private static void readWifi() {
        try {
            WifiManager manager = (WifiManager) sContext.getSystemService(Context.WIFI_SERVICE);
            if (manager == null) { sWifi = UNKNOWN; return; }
            if (!manager.isWifiEnabled()) { sWifi = new Sample(false, null); return; }
            WifiInfo info = manager.getConnectionInfo();
            if (info == null) { sWifi = UNKNOWN; return; }
            android.net.wifi.SupplicantState state = info.getSupplicantState();
            if (state == null || state == android.net.wifi.SupplicantState.UNINITIALIZED
                    || state == android.net.wifi.SupplicantState.INVALID) { sWifi = UNKNOWN; return; }
            // networkId 可能因隐私权限被遮蔽为 -1，不用它把正常连接误判成断连。
            boolean connected = state == android.net.wifi.SupplicantState.COMPLETED;
            int dbm = info.getRssi();
            sWifi = new Sample(connected, connected && SignalConditionItem.validThreshold(false, dbm) ? dbm : null);
        } catch (RuntimeException error) {
            sWifi = UNKNOWN;
            failure("Wi-Fi signal unavailable", error);
        }
    }
    private static void readMobile(int selection) {
        try {
            int subscription = MobileNetworkAccess.resolveSubscription(sContext, selection);
            PhoneBinding binding = PHONE_BINDINGS.get(selection);
            if (binding == null || binding.subscription != subscription) {
                if (binding != null) binding.stop();
                PHONE_BINDINGS.remove(selection);
                MOBILE_SAMPLES.put(selection, UNKNOWN);
                if (subscription < 0) {
                    MOBILE_SAMPLES.put(selection, new Sample(false, null));
                    return;
                }
                binding = new PhoneBinding(selection, subscription);
                PHONE_BINDINGS.put(selection, binding);
                try {
                    binding.phone.listen(binding.listener, PhoneStateListener.LISTEN_SIGNAL_STRENGTHS
                            | PhoneStateListener.LISTEN_SERVICE_STATE);
                } catch (RuntimeException error) {
                    PHONE_BINDINGS.remove(selection);
                    binding.stop();
                    throw error;
                }
            }
            Sample before = MOBILE_SAMPLES.get(selection);
            if (before == null) before = UNKNOWN;
            Boolean available = before.available;
            Integer signalDbm = before.dbm;
            try {
                available = inService(binding.phone.getClass().getMethod("getServiceState").invoke(binding.phone));
            } catch (ReflectiveOperationException | SecurityException error) {
                failure("query mobile service unavailable", error);
            }
            try {
                signalDbm = dbm(binding.phone.getClass().getMethod("getSignalStrength").invoke(binding.phone));
            } catch (ReflectiveOperationException | SecurityException error) {
                failure("query mobile signal unavailable", error);
            }
            MOBILE_SAMPLES.put(selection, new Sample(available, Boolean.TRUE.equals(available) ? signalDbm : null));
        } catch (Exception error) {
            MOBILE_SAMPLES.put(selection, UNKNOWN);
            failure("mobile signal unavailable", error);
        }
    }

    private static final class PhoneBinding {
        final int selection;
        final int subscription;
        final TelephonyManager phone;
        final PhoneStateListener listener;
        boolean active = true;
        PhoneBinding(int selection, int subscription) throws ReflectiveOperationException {
            this.selection = selection;
            this.subscription = subscription;
            phone = MobileNetworkAccess.forSubscription(sContext, subscription);
            listener = new PhoneStateListener() {
                @Override public void onSignalStrengthsChanged(SignalStrength signal) {
                    if (!active || PHONE_BINDINGS.get(selection) != PhoneBinding.this) return;
                    Sample before = MOBILE_SAMPLES.get(selection);
                    MOBILE_SAMPLES.put(selection, new Sample(before == null ? null : before.available, dbm(signal)));
                    notifyChanges();
                }
                @Override public void onServiceStateChanged(ServiceState service) {
                    if (!active || PHONE_BINDINGS.get(selection) != PhoneBinding.this) return;
                    Sample before = MOBILE_SAMPLES.get(selection);
                    Boolean available = inService(service);
                    MOBILE_SAMPLES.put(selection, new Sample(available, Boolean.TRUE.equals(available)
                            && before != null && !Boolean.FALSE.equals(before.available) ? before.dbm : null));
                    notifyChanges();
                }
            };
        }
        void stop() {
            active = false;
            try { phone.listen(listener, PhoneStateListener.LISTEN_NONE); }
            catch (RuntimeException error) { failure("unregister phone listener", error); }
        }
    }
    private static Boolean inService(Object value) {
        if (!(value instanceof ServiceState)) return null;
        ServiceState service = (ServiceState) value;
        if (service.getState() == ServiceState.STATE_IN_SERVICE) return true;
        try {
            int dataState = ((Number) service.getClass().getMethod("getDataRegistrationState").invoke(service)).intValue();
            return dataState == ServiceState.STATE_IN_SERVICE;
        } catch (ReflectiveOperationException error) {
            // 旧接口仅能确认语音服务；不把可能仍有数据服务的情况判为无服务。
            return service.getState() == ServiceState.STATE_POWER_OFF ? false : null;
        }
    }
    private static Integer dbm(Object value) {
        if (!(value instanceof SignalStrength)) return null;
        try {
            int dbm = ((Number) value.getClass().getMethod("getDbm").invoke(value)).intValue();
            return SignalConditionItem.validThreshold(true, dbm) ? dbm : null;
        } catch (ReflectiveOperationException error) { return null; }
    }
    private static void notifyChanges() {
        Map<String, TaskItem> changed = new HashMap<>();
        for (Map.Entry<String, SignalConditionItem> entry : ITEMS.entrySet()) {
            boolean now = evaluate(entry.getValue());
            Boolean before = LAST.put(entry.getKey(), now);
            if (before == null || before != now) changed.put(entry.getKey(), entry.getValue());
        }
        EngineBridge.notify(changed, "signal changed");
    }
    private static void failure(String reason, Exception error) {
        String message = reason + ": " + error.getClass().getSimpleName();
        if (!message.equals(sLastFailure)) Log.w(TAG, message, error);
        sLastFailure = message;
    }
    public static String title(boolean mobile) {
        return InjectUi.zh() ? (mobile ? "手机信号" : "Wi-Fi 信号") : (mobile ? "Mobile signal" : "Wi-Fi signal");
    }
    static String summary(SignalConditionItem item) {
        String prefix = item.isMobile() ? SimPicker.name(item.getSimSelection()) + " · " : "";
        switch (item.getComparison()) {
            case SignalConditionItem.UNAVAILABLE: return prefix + (InjectUi.zh()
                    ? (item.isMobile() ? "无服务" : "Wi-Fi 未连接") : (item.isMobile() ? "No service" : "Wi-Fi disconnected"));
            case SignalConditionItem.AVAILABLE: return prefix + (InjectUi.zh()
                    ? (item.isMobile() ? "有服务" : "Wi-Fi 已连接") : (item.isMobile() ? "In service" : "Wi-Fi connected"));
            default: return prefix + title(item.isMobile()) + (item.getComparison() == SignalConditionItem.BELOW
                    ? (InjectUi.zh() ? "低于 " : " below ") : (InjectUi.zh() ? "不低于 " : " at least "))
                    + item.getThresholdDbm() + " dBm";
        }
    }
    static int icon(boolean mobile, int which) {
        int[] icons = mobile ? sMobileIcons : sWifiIcons;
        if (icons == null) {
            icons = InjectUi.icons(mobile ? "auto_task_icon_network" : "auto_task_icon_connect_wlan",
                    android.R.drawable.ic_menu_info_details);
            if (InjectUi.context() != null) {
                if (mobile) sMobileIcons = icons; else sWifiIcons = icons;
            }
        }
        return icons[which];
    }
}

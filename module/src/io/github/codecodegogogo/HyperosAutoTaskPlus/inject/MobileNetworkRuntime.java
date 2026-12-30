package io.github.codecodegogogo.HyperosAutoTaskPlus.inject;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import io.github.codecodegogogo.HyperosAutoTaskPlus.FirstAppKeys;

public final class MobileNetworkRuntime {
    private static final ScheduledExecutorService WORKER = Executors.newSingleThreadScheduledExecutor();
    private MobileNetworkRuntime() {}

    public static Class<?> itemClass(String key) {
        return FirstAppKeys.isMobileNetworkKey(key) ? MobileNetworkResultItem.class : null;
    }
    public static Object newItem(String key) {
        return FirstAppKeys.isMobileNetworkKey(key) ? new MobileNetworkResultItem() : null;
    }
    public static boolean isItem(Object value) { return value instanceof MobileNetworkResultItem; }
    public static String title() { return InjectUi.zh() ? "4G/5G 切换" : "4G/5G network"; }
    static String summary(boolean fiveG) {
        return InjectUi.zh() ? (fiveG ? "开启 5G" : "关闭 5G（使用 4G）")
                : (fiveG ? "Enable 5G" : "Disable 5G (use 4G)");
    }
    public static void pickAndApply(Context context, Object value, Runnable confirm) {
        if (context == null || !isItem(value)) return;
        MobileNetworkResultItem item = (MobileNetworkResultItem) value;
        List<CardPicker.Spec> specs = new ArrayList<>();
        specs.add(new CardPicker.Spec(summary(false)));
        specs.add(new CardPicker.Spec(summary(true)));
        for (CardPicker.Spec spec : specs) spec.checkAtEnd = true;
        SimPicker sim = new SimPicker(context, item.getSimSelection());
        CardPicker.show(context, title(), specs, item.isFiveG() ? 1 : 0, sim.row, (index, amount, unit) -> {
            item.setFiveG(index == 1);
            item.setSimSelection(sim.selected());
            if (confirm != null) confirm.run();
        });
    }
    static void apply(MobileNetworkResultItem item) {
        final boolean fiveG = item.isFiveG();
        final int selection = item.getSimSelection();
        WORKER.execute(() -> {
            long generation = item.advance();
            try {
                Context context = InjectUi.context();
                if (context == null) throw new IllegalStateException("电话服务不可用");
                MiuiFiveGAccess.Preference current = MiuiFiveGAccess.capture(context, selection);
                int subscription = current.subscription;
                boolean target = fiveG;
                // 开关已经处于目标状态时仍登记退出操作，保持原生开关结果的反向恢复语义。
                item.originals().putIfAbsent(subscription, current);
                if (current.isApplied(target)) return;
                current.write(target);
                verify(item, generation, current, target, 0);
            } catch (Exception error) { failure("切换", error); }
        });
    }
    static void restore(MobileNetworkResultItem item) {
        final boolean target = !item.isFiveG();
        WORKER.execute(() -> {
            long generation = item.advance();
            if (item.originals().isEmpty()) {
                try {
                    Context context = InjectUi.context();
                    if (context == null) throw new IllegalStateException("电话服务不可用");
                    MiuiFiveGAccess.Preference current = MiuiFiveGAccess.capture(context, item.getSimSelection());
                    item.originals().put(current.subscription, current);
                } catch (Exception error) { failure("恢复", error); return; }
            }
            for (Map.Entry<Integer, MiuiFiveGAccess.Preference> entry
                    : new ArrayList<>(item.originals().entrySet())) {
                MiuiFiveGAccess.Preference original = entry.getValue();
                try {
                    original.write(target);
                    verifyRestore(item, generation, entry.getKey(), original, target, 0);
                } catch (Exception error) { failure("恢复", error); }
            }
        });
    }
    private static void verify(MobileNetworkResultItem item, long generation, MiuiFiveGAccess.Preference preference,
                               boolean target, int attempt) {
        WORKER.schedule(() -> {
            if (!item.isCurrent(generation)) return;
            try {
                if (preference.isApplied(target)) return;
                if (attempt < 4) verify(item, generation, preference, target, attempt + 1);
                else failure("切换", new IllegalStateException("小米系统未应用所选卡的 5G 开关"));
            } catch (Exception error) { failure("切换", error); }
        }, 1, TimeUnit.SECONDS);
    }
    private static void verifyRestore(MobileNetworkResultItem item, long generation, int subscription,
                                      MiuiFiveGAccess.Preference preference, boolean target, int attempt) {
        WORKER.schedule(() -> {
            if (!item.isCurrent(generation)) return;
            try {
                if (preference.isApplied(target)) {
                    item.originals().remove(subscription);
                    return;
                }
                if (attempt < 4) verifyRestore(item, generation, subscription, preference, target, attempt + 1);
                else failure("恢复", new IllegalStateException("小米系统未恢复原卡的 5G 开关"));
            } catch (Exception error) { failure("恢复", error); }
        }, 1, TimeUnit.SECONDS);
    }
    private static void failure(String operation, Exception error) {
        Log.e("HyperAutoEnh", "mobile network " + operation + " failed", error);
        Context context = InjectUi.context();
        if (context == null) return;
        String reason = error instanceof SecurityException ? "系统未授予修改电话状态权限"
                : error instanceof ReflectiveOperationException ? "系统网络接口不可用" : error.getMessage();
        String message = InjectUi.zh() ? "4G/5G " + operation + "失败：" + reason : "4G/5G operation failed";
        new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(context, message, Toast.LENGTH_LONG).show());
    }
}

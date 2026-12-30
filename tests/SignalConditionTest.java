package io.github.codecodegogogo.HyperosAutoTaskPlus.inject;

import com.google.gson.Gson;
import io.github.codecodegogogo.HyperosAutoTaskPlus.FirstAppKeys;
import io.github.codecodegogogo.HyperosAutoTaskPlus.ModelCompat;
import java.util.Arrays;

/** 测试信号边界、未知/断连状态、持久化和反向退出条件；不访问真实无线服务。 */
public final class SignalConditionTest {
    public static void main(String[] args) {
        Gson gson = new Gson();
        for (boolean mobile : new boolean[]{false, true}) {
            SignalConditionItem item = new SignalConditionItem(mobile);
            check(item.l(), "默认配置完整");
            check(item.e().equals(mobile ? FirstAppKeys.KEY_MOBILE_SIGNAL_CONDITION
                    : FirstAppKeys.KEY_WIFI_SIGNAL_CONDITION), "条件类型");
            item.set(SignalConditionItem.BELOW, -100);
            if (mobile) item.setSimSelection(2);
            check(item.matches(true, -101), "更弱的信号触发");
            check(!item.matches(true, -100), "阈值相等不触发低于");
            check(!item.matches(true, -99), "更强的信号不触发低于");
            check(!item.matches(null, -101), "状态未知不触发");
            check(!item.matches(false, -101), "断连不触发弱信号");
            check(!item.matches(true, null), "读数未知不触发");
            check(!item.matches(true, Integer.MAX_VALUE), "无效哨兵值不触发");
            check(!item.matches(true, -127) || mobile, "Wi-Fi 无效 RSSI 不触发");
            ModelCompat.uuid(item, "test-" + mobile);
            SignalConditionItem opposite = (SignalConditionItem) SignalRuntime.opposite(item);
            check(opposite.isMobile() == mobile && opposite.j().equals(item.j()), "反向条件保留类型和 UUID");
            check(opposite.getSimSelection() == item.getSimSelection(), "反向条件保留卡槽");
            check(opposite.matches(true, -100), "反向方向包含阈值边界");
            check(!opposite.matches(true, -101), "反向方向排除弱信号");
            SignalConditionItem copy = gson.fromJson(gson.toJson(opposite), SignalConditionItem.class);
            check(copy.e().equals(item.e()) && copy.getComparison() == SignalConditionItem.AT_LEAST
                    && copy.getThresholdDbm() == -100 && copy.matches(true, -99), "完整配置持久化");
            check(copy.getSimSelection() == item.getSimSelection(), "卡槽选择持久化");
            item.set(SignalConditionItem.UNAVAILABLE, -100);
            check(item.matches(false, null), "确知无服务/断连可触发");
            check(!item.matches(null, null), "权限不足不等于无服务");
            opposite = (SignalConditionItem) SignalRuntime.opposite(item);
            check(opposite.matches(true, null) && !opposite.matches(false, -100), "可用状态反向退出");
            SignalConditionItem otherType = new SignalConditionItem(!mobile);
            int changed = SignalRuntime.syncOpposite(item, Arrays.asList(otherType, copy));
            check(changed == 1 && copy.getComparison() == SignalConditionItem.AVAILABLE, "只同步同类退出条件");
            check(copy.getSimSelection() == item.getSimSelection(), "同步退出卡槽");
            check(otherType.getComparison() == SignalConditionItem.BELOW, "不同信号类型保持不变");
            SignalConditionItem malformed = gson.fromJson("{\"mobile\":" + mobile
                    + ",\"comparison\":99,\"thresholdDbm\":-100}", SignalConditionItem.class);
            check(!malformed.l() && !malformed.matches(false, null), "损坏配置不触发");
        }
        MobileNetworkResultItem result = new MobileNetworkResultItem();
        result.setFiveG(false);
        result.setSimSelection(1);
        result.originals().put(1, null);
        String json = gson.toJson(result);
        MobileNetworkResultItem restored = gson.fromJson(json, MobileNetworkResultItem.class);
        check(!restored.isFiveG() && restored.l(), "4G 选择持久化");
        check(restored.getSimSelection() == 1, "4G/5G 卡槽选择持久化");
        check(gson.fromJson("{\"fiveG\":true}", MobileNetworkResultItem.class).getSimSelection() == 0,
                "旧网络结果默认数据卡");
        check(gson.fromJson("{\"mobile\":true}", SignalConditionItem.class).getSimSelection() == 0,
                "旧手机信号条件默认数据卡");
        check(!json.contains("originals") && restored.originals().isEmpty(), "运行状态不进入持久化");
        check(FirstAppKeys.isSignalKey(FirstAppKeys.KEY_WIFI_SIGNAL_CONDITION)
                && FirstAppKeys.isSignalKey(FirstAppKeys.KEY_MOBILE_SIGNAL_CONDITION), "工厂识别条件");
        check(SignalRuntime.newItem(FirstAppKeys.KEY_MOBILE_SIGNAL_CONDITION) instanceof SignalConditionItem
                && ((SignalConditionItem) SignalRuntime.newItem(FirstAppKeys.KEY_MOBILE_SIGNAL_CONDITION)).isMobile(),
                "手机信号工厂初始化类型");
        checkSeparateSimSamples();
        System.out.println("SignalConditionTest: OK");
    }
    @SuppressWarnings("unchecked")
    private static void checkSeparateSimSamples() {
        try {
            java.lang.reflect.Field field = SignalRuntime.class.getDeclaredField("MOBILE_SAMPLES");
            field.setAccessible(true);
            java.util.Map<Integer, Object> samples = (java.util.Map<Integer, Object>) field.get(null);
            Class<?> sample = Class.forName(SignalRuntime.class.getName() + "$Sample");
            java.lang.reflect.Constructor<?> constructor = sample.getDeclaredConstructor(Boolean.class, Integer.class);
            constructor.setAccessible(true);
            samples.put(1, constructor.newInstance(true, -120));
            samples.put(2, constructor.newInstance(true, -70));
            SignalConditionItem first = new SignalConditionItem(true);
            first.set(SignalConditionItem.BELOW, -100);
            first.setSimSelection(1);
            SignalConditionItem second = new SignalConditionItem(true);
            second.set(SignalConditionItem.BELOW, -100);
            second.setSimSelection(2);
            check(first.m() && !second.m(), "按卡隔离信号读数，不取另一张卡的强度");
            samples.put(1, constructor.newInstance(false, null));
            first.set(SignalConditionItem.UNAVAILABLE, -100);
            second.set(SignalConditionItem.UNAVAILABLE, -100);
            check(first.m() && !second.m(), "按卡隔离无服务状态");
            samples.clear();
            check(!first.m() && !second.m(), "未采集所选卡时不触发");
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}

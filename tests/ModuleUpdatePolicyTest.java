package io.github.codecodegogogo.HyperosAutoTaskPlus.inject;

import io.github.codecodegogogo.HyperosAutoTaskPlus.ModuleUpdatePolicy;

/** 版本比较和固定更新目标，不连接网络。 */
public final class ModuleUpdatePolicyTest {
    public static void main(String[] args) {
        check(ModuleUpdatePolicy.newer("1.17.1", "1.17.0"), "补丁更新");
        check(ModuleUpdatePolicy.newer("v1.18.0", "1.17.0"), "v前缀版本");
        check(ModuleUpdatePolicy.newer("2.0.0", "1.99.99"), "主版本比较");
        check(ModuleUpdatePolicy.newer("1.17.10", "1.17.9"), "数字比较而非字符排序");
        check(!ModuleUpdatePolicy.newer("1.17.0", "1.17.0"), "相同版本");
        check(!ModuleUpdatePolicy.newer("1.16.0", "1.17.0"), "较旧版本不推荐降级");
        check(ModuleUpdatePolicy.shouldCheck(1000, 0, true), "初次进入自动检查");
        check(!ModuleUpdatePolicy.shouldCheck(10000, 9000, true), "成功后节制检查");
        check(ModuleUpdatePolicy.shouldCheck(9000 + ModuleUpdatePolicy.AUTO_INTERVAL_MILLIS, 9000, true), "成功12小时后重查");
        check(!ModuleUpdatePolicy.shouldCheck(10000, 9000, false), "失败后不连续请求");
        check(ModuleUpdatePolicy.shouldCheck(9000 + ModuleUpdatePolicy.FAILURE_INTERVAL_MILLIS, 9000, false), "失败30分钟后重试");
        check(ModuleUpdatePolicy.shouldCheck(8000, 9000, true), "时钟回退重新检查");
        check(ModuleUpdatePolicy.hasUpdate("V1.17.1", "1.17.0"), "缓存新版本显示提醒");
        check(!ModuleUpdatePolicy.hasUpdate("V1.16.0", "1.17.0"), "旧版不显示提醒");
        check(!ModuleUpdatePolicy.hasUpdate("bad-tag", "1.17.0"), "损坏缓存不显示虚假提醒");
        check(ModuleUpdatePolicy.LATEST_RELEASE.equals("https://github.com/codecodegogogo/HyperosAutoTaskPlus/releases/latest"),
                "始终最新Release链接");
        check(ModuleUpdatePolicy.LATEST_API.equals("https://api.github.com/repos/codecodegogogo/HyperosAutoTaskPlus/releases/latest"),
                "只检查指定仓库");
        for (String malformed : new String[]{"", "1.17", "1.17.1-beta", "99999999999.0.0", "abc"}) {
            try { ModuleUpdatePolicy.newer(malformed, "1.17.0"); throw new AssertionError("格式无效应报告"); }
            catch (IllegalArgumentException expected) {}
        }
        System.out.println("ModuleUpdatePolicyTest: OK");
    }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}

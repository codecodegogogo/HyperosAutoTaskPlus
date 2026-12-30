package io.github.codecodegogogo.HyperosAutoTaskPlus;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 更新仅使用固定仓库的最新 Release，不把某个版本的链接保存为更新地址。 */
public final class ModuleUpdatePolicy {
    public static final String MODULE_NAME = "Hyper自动任务增强";
    public static final String VERSION = "1.17.0";
    public static final String REPOSITORY = "https://github.com/codecodegogogo/HyperosAutoTaskPlus";
    public static final String LATEST_RELEASE = REPOSITORY + "/releases/latest";
    public static final String LATEST_API = "https://api.github.com/repos/codecodegogogo/HyperosAutoTaskPlus/releases/latest";
    private static final Pattern VERSION_PATTERN = Pattern.compile("^[vV]?([0-9]{1,9})\\.([0-9]{1,9})\\.([0-9]{1,9})$");
    private ModuleUpdatePolicy() {}
    public static final long AUTO_INTERVAL_MILLIS = 12L * 60 * 60 * 1000;
    public static final long FAILURE_INTERVAL_MILLIS = 30L * 60 * 1000;
    public static boolean shouldCheck(long now, long checkedAt, boolean success) {
        return checkedAt <= 0 || now < checkedAt
                || now - checkedAt >= (success ? AUTO_INTERVAL_MILLIS : FAILURE_INTERVAL_MILLIS);
    }
    public static boolean hasUpdate(String remote, String current) {
        try { return newer(remote, current); } catch (IllegalArgumentException ignored) { return false; }
    }
    public static boolean newer(String remote, String current) {
        int[] other = version(remote);
        int[] local = version(current);
        for (int index = 0; index < 3; index++) {
            if (other[index] != local[index]) return other[index] > local[index];
        }
        return false;
    }
    private static int[] version(String value) {
        Matcher match = VERSION_PATTERN.matcher(value == null ? "" : value.trim());
        if (!match.matches()) throw new IllegalArgumentException("版本号格式无效");
        return new int[]{Integer.parseInt(match.group(1)), Integer.parseInt(match.group(2)), Integer.parseInt(match.group(3))};
    }
}

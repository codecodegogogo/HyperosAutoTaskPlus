package io.github.codecodegogogo.HyperosAutoTaskPlus;

/** 仅由 remote 进程的串行生命周期回调使用；不表示 Macro 内部的启用开关。 */
final class MacroSessionState {
    private String game;

    boolean needsStart(String pkg) {
        return valid(pkg) && !pkg.equals(game);
    }

    boolean shouldStop(String foreground, boolean screenUsable) {
        return game != null && (!screenUsable || (valid(foreground) && !game.equals(foreground)));
    }

    void started(String pkg) { game = pkg; }
    void stopped() { game = null; }
    boolean hasSession() { return game != null; }

    static boolean protectDock(String game, String foreground, boolean screenUsable) {
        return screenUsable && valid(game) && game.equals(foreground);
    }

    private static boolean valid(String pkg) { return pkg != null && !pkg.isEmpty(); }
}

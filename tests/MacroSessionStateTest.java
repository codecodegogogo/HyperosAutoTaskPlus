package io.github.codecodegogogo.HyperosAutoTaskPlus;

/** Pure Java session tests; does not launch Macro or touch device settings. */
public final class MacroSessionStateTest {
    private static int assertions;

    public static void main(String[] args) {
        MacroSessionState state = new MacroSessionState();
        check(!state.hasSession(), "initially idle");
        check(!state.needsStart(null), "null package is not a game");
        check(!state.needsStart(""), "empty package is not a game");
        check(!state.shouldStop("launcher", true), "idle has nothing to stop");
        check(!state.shouldStop(null, false), "screen off while idle has nothing to stop");
        check(state.needsStart("game.one"), "first foreground game needs a start");
        state.started("game.one");
        check(state.hasSession(), "start records a session");
        for (int i = 0; i < 100; i++) {
            check(!state.needsStart("game.one"), "duplicate or lobby callback does not restart");
            check(!state.shouldStop("game.one", true), "same foreground game is preserved");
        }
        check(!state.shouldStop(null, true), "unknown foreground is conservative");
        check(!state.shouldStop("", true), "empty foreground is conservative");
        check(state.shouldStop("launcher", true), "leaving the game stops");
        check(state.shouldStop("game.two", true), "switching games stops the old session");
        check(state.shouldStop("game.one", false), "screen off or locked stops");
        check(state.shouldStop(null, false), "screen off stops despite unknown foreground");
        state.stopped();
        state.stopped();
        check(!state.hasSession(), "stop is idempotent");
        check(state.needsStart("game.one"), "returning game needs a fresh start");
        state.started("game.two");
        check(!state.needsStart("game.two"), "switched game is remembered");
        check(state.shouldStop("game.one", true), "rapid switch back stops the second game");
        for (String game : new String[]{null, "", "game.one", "game.two"}) {
            for (String foreground : new String[]{null, "", "game.one", "game.two", "launcher"}) {
                for (boolean usable : new boolean[]{false, true}) {
                    boolean expected = usable && "game.one".equals(game) && "game.one".equals(foreground)
                            || usable && "game.two".equals(game) && "game.two".equals(foreground);
                    check(MacroSessionState.protectDock(game, foreground, usable) == expected,
                            "dock cleanup protects only the same unlocked foreground game");
                }
            }
        }
        System.out.println("MacroSessionStateTest: " + assertions + " assertions passed");
    }

    private static void check(boolean value, String message) {
        assertions++;
        if (!value) throw new AssertionError(message);
    }
}

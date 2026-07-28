package dev.sanukey.woodycut.fell;

/**
 * Re-entrancy guard.
 *
 * <p>WoodyCut fires a synthetic {@code BlockBreakEvent} for every block it removes so
 * that land-claim and logging plugins can see (and veto) each one. Those synthetic events
 * reach our own listener too, so this flag lets the listener recognise and ignore them.
 * Without it, one chop would recurse into itself.</p>
 */
final class InternalBreak {

    private static final ThreadLocal<Boolean> ACTIVE = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private InternalBreak() {
    }

    static void enter() {
        ACTIVE.set(Boolean.TRUE);
    }

    static void exit() {
        ACTIVE.set(Boolean.FALSE);
    }

    static boolean isActive() {
        return ACTIVE.get();
    }
}

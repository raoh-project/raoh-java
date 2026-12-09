package net.unit8.raoh;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Runs a check on a thread with a small call stack, so that a claim that a walk takes none of the
 * call stack is asked of a structure {@link #DEPTH} deep: a walk taking a frame a level runs out
 * before that here, where the default stack holds such a walk to a depth past any a test can
 * afford.
 */
public final class SmallStack {

    /**
     * How deep a structure a check on a small stack builds. On this stack the leanest recursion,
     * one compiled method calling itself with an object and nothing more, reaches about 4,000
     * levels.
     */
    public static final int DEPTH = 10_000;

    /** Small, with room left for the assertions and the JDK's own calls a check makes. */
    private static final long SIZE = 128 * 1024;

    /** A check that may throw. */
    @FunctionalInterface
    public interface Check {
        /**
         * Runs the check.
         *
         * @throws Exception if the check fails with one
         */
        void run() throws Exception;
    }

    private SmallStack() {
    }

    /**
     * Runs {@code check} on a small stack and fails as it failed.
     *
     * @param check the check
     * @throws InterruptedException if the waiting thread is interrupted
     */
    public static void run(Check check) throws InterruptedException {
        var failure = new AtomicReference<Throwable>();
        var thread = new Thread(null, () -> {
            try {
                check.run();
            } catch (Throwable t) {
                failure.set(t);
            }
        }, "small stack", SIZE);
        thread.start();
        thread.join();
        switch (failure.get()) {
            case null -> { }
            case Error e -> throw e;
            case RuntimeException e -> throw e;
            case Throwable t -> throw new AssertionError(t);
        }
    }
}

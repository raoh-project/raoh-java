package net.unit8.raoh;

import com.sun.management.ThreadMXBean;

import java.lang.management.ManagementFactory;
import java.util.function.IntFunction;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * How what a step allocates grows with its size: a measure of its complexity that no other thread
 * and no machine's speed changes, so a small size tells a linear step from a quadratic one.
 *
 * <p>The step is run at a size and at four times it, and the ratio of the bytes it allocates
 * gives the power of the size they grow as: about 0 when they do not grow, 1 when linear, 2 when
 * the step copies what it has built at every part.
 *
 * <p>Only for steps whose cost would grow by allocating. A step whose cost is arithmetic on
 * values it does not copy is measured by its time instead.
 */
final class Growth {

    private static final ThreadMXBean THREADS = (ThreadMXBean) ManagementFactory.getThreadMXBean();

    /** Runs of a step, of which the fewest bytes count: the first ones run before the JIT. */
    private static final int RUNS = 5;

    /** Keeps each run's answer, so that no run can be left out as unused. */
    @SuppressWarnings("unused")
    private static volatile Object kept;

    private Growth() {
    }

    /**
     * Asserts that what the step allocates grows no faster than its size.
     *
     * @param step the step of a size, made outside what is measured
     * @param n    the smaller size
     */
    static void assertLinear(IntFunction<Supplier<?>> step, int n) {
        assertAtMost(1.5, step, n);
    }

    /**
     * Asserts that what the step allocates does not grow with its size.
     *
     * @param step the step of a size, made outside what is measured
     * @param n    the smaller size
     */
    static void assertConstant(IntFunction<Supplier<?>> step, int n) {
        assertAtMost(0.5, step, n);
    }

    private static void assertAtMost(double bound, IntFunction<Supplier<?>> step, int n) {
        double exponent = Math.log((double) allocated(step.apply(4 * n)) / allocated(step.apply(n))) / Math.log(4);
        assertTrue(exponent < bound, () -> "allocation grows as the size to the power " + exponent);
    }

    private static long allocated(Supplier<?> step) {
        long thread = Thread.currentThread().threadId();
        long fewest = Long.MAX_VALUE;
        for (int i = 0; i < RUNS; i++) {
            long before = THREADS.getThreadAllocatedBytes(thread);
            kept = step.get();
            fewest = Math.min(fewest, THREADS.getThreadAllocatedBytes(thread) - before);
        }
        return fewest;
    }
}

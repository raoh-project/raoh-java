package net.unit8.raoh;

import com.sun.management.ThreadMXBean;

import java.lang.management.ManagementFactory;
import java.util.function.IntFunction;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * How what a step allocates grows with its size: a measure of its complexity that no other thread
 * and no machine's speed changes, so a small size tells a linear step from a quadratic one.
 *
 * <p>The step is run at a size and at four times it, and the ratio of the bytes it allocates
 * gives the power of the size they grow as: about 0 when they do not grow, 1 when linear, 2 when
 * the step copies what it has built at every part. The answer of the larger run is returned, so
 * that the test asks of it what the step should give.
 *
 * <p>It measures allocation, not time: a step that slows by reading what it has over and over,
 * allocating nothing, is not told apart. It is for steps whose cost would grow by copying. A step
 * whose cost is arithmetic on values it does not copy is measured by its time instead.
 */
final class Growth {

    /** The platform's thread bean; a JVM that cannot count a thread's bytes fails every check. */
    private static final java.lang.management.ThreadMXBean THREADS = ManagementFactory.getThreadMXBean();

    /** Runs of a step, of which the fewest bytes count: the first ones run before the JIT. */
    private static final int RUNS = 5;

    private Growth() {
    }

    /**
     * Asserts that what the step allocates grows no faster than its size.
     *
     * @param step the step of a size, made outside what is measured
     * @param n    the smaller size
     * @param <T>  what the step gives
     * @return what the step gives at size {@code 4n}
     */
    static <T> T assertLinear(IntFunction<Supplier<T>> step, int n) {
        return assertAtMost(1.5, step, n);
    }

    /**
     * Asserts that what the step allocates does not grow with its size.
     *
     * @param step the step of a size, made outside what is measured
     * @param n    the smaller size
     * @param <T>  what the step gives
     * @return what the step gives at size {@code 4n}
     */
    static <T> T assertConstant(IntFunction<Supplier<T>> step, int n) {
        return assertAtMost(0.5, step, n);
    }

    private static <T> T assertAtMost(double bound, IntFunction<Supplier<T>> step, int n) {
        Run<T> small = run(step.apply(n));
        Run<T> large = run(step.apply(4 * n));
        double exponent = Math.log((double) large.bytes() / small.bytes()) / Math.log(4);
        assertTrue(exponent < bound, () -> "allocation grows as the size to the power " + exponent);
        return large.value();
    }

    private record Run<T>(long bytes, T value) {
    }

    private static <T> Run<T> run(Supplier<T> step) {
        long fewest = Long.MAX_VALUE;
        T value = null;
        for (int i = 0; i < RUNS; i++) {
            long before = allocated();
            value = step.get();
            fewest = Math.min(fewest, allocated() - before);
        }
        return new Run<>(fewest, value);
    }

    /** The bytes this thread has allocated, refusing a JVM that does not count them. */
    private static long allocated() {
        if (!(THREADS instanceof ThreadMXBean counting) || !counting.isThreadAllocatedMemorySupported()) {
            return fail("this JVM cannot count the bytes a thread allocates, which Growth measures");
        }
        long bytes = counting.getThreadAllocatedBytes(Thread.currentThread().threadId());
        if (bytes < 0) {
            return fail("this JVM does not count the bytes a thread allocates; it is turned off");
        }
        return bytes;
    }
}

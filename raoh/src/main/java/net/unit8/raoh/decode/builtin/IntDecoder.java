package net.unit8.raoh.decode.builtin;

import net.unit8.raoh.decode.Decoder;
import net.unit8.raoh.internal.MessageForm;
import net.unit8.raoh.internal.MetaValues;
import net.unit8.raoh.ErrorCodes;
import net.unit8.raoh.MessageKeys;
import net.unit8.raoh.Path;
import net.unit8.raoh.Result;

import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * A decoder for integer values with a fluent API for numeric constraints.
 *
 * @param <I> the input type
 */
public final class IntDecoder<I extends @Nullable Object> implements Decoder<I, Integer> {

    private final Decoder<I, Integer> inner;

    /**
     * Creates a new integer decoder wrapping the given inner decoder.
     *
     * @param inner the inner decoder that performs the actual decoding
     */
    public IntDecoder(Decoder<I, Integer> inner) {
        this.inner = inner;
    }

    @Override
    public Result<Integer> decode(I in, Path path) {
        return inner.decode(in, path);
    }

    /**
     * Restricts the decoded value to be at least {@code n}.
     *
     * @param n the minimum allowed value (inclusive)
     * @return a new decoder that fails with {@link ErrorCodes#OUT_OF_RANGE} if below
     */
    public IntDecoder<I> min(int n) {
        return min(n, null);
    }

    /**
     * Restricts the decoded value to be at least {@code n}.
     *
     * @param n       the minimum allowed value (inclusive)
     * @param message custom error message, or {@code null} for the default
     * @return a new decoder that fails with {@link ErrorCodes#OUT_OF_RANGE} if below
     */
    public IntDecoder<I> min(int n, @Nullable String message) {
        return chain((value, path) -> {
            if (value < n) {
                var meta = Map.<String, Object>of("min", n, "actual", value);
                return Result.failWith(path, ErrorCodes.OUT_OF_RANGE, MessageKeys.OUT_OF_RANGE_MINIMUM, message,
                        String.format(Locale.ROOT, "must be at least %d", n), meta);
            }
            return Result.ok(value);
        });
    }

    /**
     * Restricts the decoded value to be at most {@code n}.
     *
     * @param n the maximum allowed value (inclusive)
     * @return a new decoder that fails with {@link ErrorCodes#OUT_OF_RANGE} if above
     */
    public IntDecoder<I> max(int n) {
        return max(n, null);
    }

    /**
     * Restricts the decoded value to be at most {@code n}.
     *
     * @param n       the maximum allowed value (inclusive)
     * @param message custom error message, or {@code null} for the default
     * @return a new decoder that fails with {@link ErrorCodes#OUT_OF_RANGE} if above
     */
    public IntDecoder<I> max(int n, @Nullable String message) {
        return chain((value, path) -> {
            if (value > n) {
                var meta = Map.<String, Object>of("max", n, "actual", value);
                return Result.failWith(path, ErrorCodes.OUT_OF_RANGE, MessageKeys.OUT_OF_RANGE_MAXIMUM, message,
                        String.format(Locale.ROOT, "must be at most %d", n), meta);
            }
            return Result.ok(value);
        });
    }

    /**
     * Restricts the decoded value to be within the given range (inclusive).
     *
     * @param min the minimum allowed value (inclusive)
     * @param max the maximum allowed value (inclusive)
     * @return a new decoder that fails with {@link ErrorCodes#OUT_OF_RANGE} if outside
     * @throws IllegalArgumentException if {@code min} is greater than {@code max}
     */
    public IntDecoder<I> range(int min, int max) {
        return range(min, max, null);
    }

    /**
     * Restricts the decoded value to be within the given range (inclusive).
     *
     * @param min     the minimum allowed value (inclusive)
     * @param max     the maximum allowed value (inclusive)
     * @param message custom error message, or {@code null} for the default
     * @return a new decoder that fails with {@link ErrorCodes#OUT_OF_RANGE} if outside
     * @throws IllegalArgumentException if {@code min} is greater than {@code max}
     */
    public IntDecoder<I> range(int min, int max, @Nullable String message) {
        if (min > max) {
            throw new IllegalArgumentException(String.format(Locale.ROOT, "min (%d) must not be greater than max (%d)", min, max));
        }
        return chain((value, path) -> {
            if (value < min || value > max) {
                var meta = Map.<String, Object>of("min", min, "max", max, "actual", value);
                return Result.failWith(path, ErrorCodes.OUT_OF_RANGE, MessageKeys.OUT_OF_RANGE_RANGE, message,
                        String.format(Locale.ROOT, "must be between %d and %d", min, max), meta);
            }
            return Result.ok(value);
        });
    }

    /**
     * Restricts the decoded value to be strictly positive.
     *
     * @return a new decoder that fails with {@link ErrorCodes#OUT_OF_RANGE} if not positive
     */
    public IntDecoder<I> positive() {
        return positive(null);
    }

    /**
     * Restricts the decoded value to be strictly positive.
     *
     * @param message custom error message, or {@code null} for the default
     * @return a new decoder that fails with {@link ErrorCodes#OUT_OF_RANGE} if not positive
     */
    public IntDecoder<I> positive(@Nullable String message) {
        return chain((value, path) -> {
            if (value <= 0) {
                var meta = Map.<String, Object>of("min", 1, "actual", value);
                return Result.failWith(path, ErrorCodes.OUT_OF_RANGE, MessageKeys.OUT_OF_RANGE_POSITIVE, message, "must be positive", meta);
            }
            return Result.ok(value);
        });
    }

    /**
     * Restricts the decoded value to be strictly negative.
     *
     * @return a new decoder that fails with {@link ErrorCodes#OUT_OF_RANGE} if not negative
     */
    public IntDecoder<I> negative() {
        return negative(null);
    }

    /**
     * Restricts the decoded value to be strictly negative.
     *
     * @param message custom error message, or {@code null} for the default
     * @return a new decoder that fails with {@link ErrorCodes#OUT_OF_RANGE} if not negative
     */
    public IntDecoder<I> negative(@Nullable String message) {
        return chain((value, path) -> {
            if (value >= 0) {
                var meta = Map.<String, Object>of("max", -1, "actual", value);
                return Result.failWith(path, ErrorCodes.OUT_OF_RANGE, MessageKeys.OUT_OF_RANGE_NEGATIVE, message, "must be negative", meta);
            }
            return Result.ok(value);
        });
    }

    /**
     * Restricts the decoded value to be zero or positive.
     *
     * @return a new decoder that fails with {@link ErrorCodes#OUT_OF_RANGE} if negative
     */
    public IntDecoder<I> nonNegative() {
        return nonNegative(null);
    }

    /**
     * Restricts the decoded value to be zero or positive.
     *
     * @param message custom error message, or {@code null} for the default
     * @return a new decoder that fails with {@link ErrorCodes#OUT_OF_RANGE} if negative
     */
    public IntDecoder<I> nonNegative(@Nullable String message) {
        return chain((value, path) -> {
            if (value < 0) {
                var meta = Map.<String, Object>of("min", 0, "actual", value);
                return Result.failWith(path, ErrorCodes.OUT_OF_RANGE, MessageKeys.OUT_OF_RANGE_NON_NEGATIVE, message, "must be non-negative", meta);
            }
            return Result.ok(value);
        });
    }

    /**
     * Restricts the decoded value to be zero or negative.
     *
     * @return a new decoder that fails with {@link ErrorCodes#OUT_OF_RANGE} if positive
     */
    public IntDecoder<I> nonPositive() {
        return nonPositive(null);
    }

    /**
     * Restricts the decoded value to be zero or negative.
     *
     * @param message custom error message, or {@code null} for the default
     * @return a new decoder that fails with {@link ErrorCodes#OUT_OF_RANGE} if positive
     */
    public IntDecoder<I> nonPositive(@Nullable String message) {
        return chain((value, path) -> {
            if (value > 0) {
                var meta = Map.<String, Object>of("max", 0, "actual", value);
                return Result.failWith(path, ErrorCodes.OUT_OF_RANGE, MessageKeys.OUT_OF_RANGE_NON_POSITIVE, message, "must be non-positive", meta);
            }
            return Result.ok(value);
        });
    }

    /**
     * Restricts the decoded value to one of the specified allowed values.
     *
     * <p>The issue lists the allowed values in ascending order.
     *
     * @param allowed the allowed integer values, distinct
     * @return a new decoder that fails with {@link ErrorCodes#NOT_ALLOWED} if the value is not in the set
     * @throws IllegalArgumentException if a value occurs twice
     * @throws NullPointerException     if one of the values is {@code null}
     */
    public IntDecoder<I> oneOf(Integer... allowed) {
        return oneOf(List.of(allowed), null);
    }

    /**
     * Restricts the decoded value to one of the specified allowed values.
     *
     * <p>The issue lists the allowed values in ascending order. The collection is copied, so changing it afterwards does not
     * change the decoder.
     *
     * @param allowed the allowed integer values, distinct
     * @param message custom error message, or {@code null} for the default
     * @return a new decoder that fails with {@link ErrorCodes#NOT_ALLOWED} if the value is not in the set
     * @throws IllegalArgumentException if a value occurs twice
     * @throws NullPointerException     if {@code allowed} or one of its values is {@code null}
     */
    public IntDecoder<I> oneOf(Collection<? extends Integer> allowed, @Nullable String message) {
        var values = List.<Integer>copyOf(allowed);
        var allowedSet = Set.copyOf(values);
        if (allowedSet.size() != values.size()) {
            throw new IllegalArgumentException("the allowed values must be distinct: " + values);
        }
        var shown = MetaValues.configured(List.copyOf(new TreeSet<>(allowedSet)));
        var defaultMessage = "must be one of " + MessageForm.of(shown);
        return chain((value, path) -> {
            if (!allowedSet.contains(value)) {
                var meta = Map.<String, Object>of("allowed", shown, "actual", value);
                return Result.failWith(path, ErrorCodes.NOT_ALLOWED, message, defaultMessage, meta);
            }
            return Result.ok(value);
        });
    }

    /**
     * Restricts the decoded value to be a multiple of {@code n}.
     *
     * @param n the divisor
     * @return a new decoder that fails with {@link ErrorCodes#NOT_MULTIPLE_OF} if not divisible
     * @throws IllegalArgumentException if {@code n} is zero
     */
    public IntDecoder<I> multipleOf(int n) {
        return multipleOf(n, null);
    }

    /**
     * Restricts the decoded value to be a multiple of {@code n}.
     *
     * @param n       the divisor
     * @param message custom error message, or {@code null} for the default
     * @return a new decoder that fails with {@link ErrorCodes#NOT_MULTIPLE_OF} if not divisible
     * @throws IllegalArgumentException if {@code n} is zero
     */
    public IntDecoder<I> multipleOf(int n, @Nullable String message) {
        if (n == 0) {
            throw new IllegalArgumentException("divisor must not be zero");
        }
        return chain((value, path) -> {
            if (value % n != 0) {
                var meta = Map.<String, Object>of("divisor", n, "actual", value);
                return Result.failWith(path, ErrorCodes.NOT_MULTIPLE_OF, message,
                        String.format(Locale.ROOT, "must be a multiple of %d", n), meta);
            }
            return Result.ok(value);
        });
    }


    /**
     * {@inheritDoc}
     *
     * <p>The return type is narrowed to {@link IntDecoder} so that int constraints can still be chained
     * after the refinement.
     */
    @Override
    public IntDecoder<I> refine(Predicate<? super Integer> ok, String code, String message) {
        return refine(ok, code, message, v -> Map.of());
    }

    /**
     * {@inheritDoc}
     *
     * <p>The return type is narrowed to {@link IntDecoder} so that int constraints can still be chained
     * after the refinement.
     */
    @Override
    public IntDecoder<I> refine(Predicate<? super Integer> ok, String code, String message,
                                Function<? super Integer, ? extends Map<String, Object>> metaFn) {
        return refine(ok, (v, path) -> Result.failCustom(path, code, message, metaFn.apply(v)));
    }

    /**
     * {@inheritDoc}
     *
     * <p>The return type is narrowed to {@link IntDecoder} so that int constraints can still be chained
     * after the refinement.
     */
    @Override
    public IntDecoder<I> refine(Predicate<? super Integer> ok,
                                BiFunction<? super Integer, ? super Path, ? extends Result<Integer>> onFail) {
        return chain((value, path) -> ok.test(value) ? Result.ok(value) : onFail.apply(value, path));
    }

    private IntDecoder<I> chain(Decoder<Integer, Integer> constraint) {
        return new IntDecoder<>((in, path) ->
                this.decode(in, path).flatMap(value -> constraint.decode(value, path))
        );
    }
}

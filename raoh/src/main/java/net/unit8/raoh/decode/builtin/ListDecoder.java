package net.unit8.raoh.decode.builtin;

import net.unit8.raoh.decode.Decoder;
import net.unit8.raoh.ErrorCodes;
import net.unit8.raoh.MessageKeys;
import net.unit8.raoh.Path;
import net.unit8.raoh.Result;
import net.unit8.raoh.internal.MessageForm;
import net.unit8.raoh.internal.MetaValues;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * A decoder for list (array) values with a fluent API for size constraints.
 *
 * @param <I> the input type
 * @param <T> the element type
 */
public final class ListDecoder<I extends @Nullable Object, T extends @Nullable Object> implements Decoder<I, List<T>> {

    private final Decoder<I, List<T>> inner;

    /**
     * Creates a new list decoder wrapping the given inner decoder.
     *
     * @param inner the inner decoder that performs the actual decoding
     */
    public ListDecoder(Decoder<I, List<T>> inner) {
        this.inner = inner;
    }

    @Override
    public Result<List<T>> decode(I in, Path path) {
        return inner.decode(in, path);
    }

    /**
     * Requires the list to be non-empty.
     *
     * @return a new decoder that fails with {@link ErrorCodes#TOO_SMALL} if the list is empty
     */
    public ListDecoder<I, T> nonempty() {
        return nonempty(null);
    }

    /**
     * Requires the list to be non-empty.
     *
     * @param message custom error message, or {@code null} for the default
     * @return a new decoder that fails with {@link ErrorCodes#TOO_SMALL} if the list is empty
     */
    public ListDecoder<I, T> nonempty(@Nullable String message) {
        return chain((value, path) -> {
            if (value.isEmpty()) {
                return Result.failWith(path, ErrorCodes.TOO_SMALL, MessageKeys.TOO_SMALL_NONEMPTY, message, "must not be empty",
                        Map.of("min", 1, "actual", 0));
            }
            return Result.ok(value);
        });
    }

    /**
     * Restricts the list to have at least {@code n} elements.
     *
     * @param n the minimum number of elements (inclusive)
     * @return a new decoder that fails with {@link ErrorCodes#TOO_SMALL} if below
     */
    public ListDecoder<I, T> minSize(int n) {
        return minSize(n, null);
    }

    /**
     * Restricts the list to have at least {@code n} elements.
     *
     * @param n       the minimum number of elements (inclusive)
     * @param message custom error message, or {@code null} for the default
     * @return a new decoder that fails with {@link ErrorCodes#TOO_SMALL} if below
     */
    public ListDecoder<I, T> minSize(int n, @Nullable String message) {
        return chain((value, path) -> {
            if (value.size() < n) {
                return Result.failWith(path, ErrorCodes.TOO_SMALL, message,
                        String.format(Locale.ROOT, "must have at least %d elements", n),
                        Map.of("min", n, "actual", value.size()));
            }
            return Result.ok(value);
        });
    }

    /**
     * Restricts the list to have at most {@code n} elements.
     *
     * @param n the maximum number of elements (inclusive)
     * @return a new decoder that fails with {@link ErrorCodes#TOO_BIG} if above
     */
    public ListDecoder<I, T> maxSize(int n) {
        return maxSize(n, null);
    }

    /**
     * Restricts the list to have at most {@code n} elements.
     *
     * @param n       the maximum number of elements (inclusive)
     * @param message custom error message, or {@code null} for the default
     * @return a new decoder that fails with {@link ErrorCodes#TOO_BIG} if above
     */
    public ListDecoder<I, T> maxSize(int n, @Nullable String message) {
        return chain((value, path) -> {
            if (value.size() > n) {
                return Result.failWith(path, ErrorCodes.TOO_BIG, message,
                        String.format(Locale.ROOT, "must have at most %d elements", n),
                        Map.of("max", n, "actual", value.size()));
            }
            return Result.ok(value);
        });
    }

    /**
     * Restricts the list to have exactly {@code n} elements.
     *
     * @param n the required number of elements
     * @return a new decoder that fails with {@link ErrorCodes#INVALID_SIZE} if the size differs
     */
    public ListDecoder<I, T> fixedSize(int n) {
        return fixedSize(n, null);
    }

    /**
     * Restricts the list to have exactly {@code n} elements.
     *
     * @param n       the required number of elements
     * @param message custom error message, or {@code null} for the default
     * @return a new decoder that fails with {@link ErrorCodes#INVALID_SIZE} if the size differs
     */
    public ListDecoder<I, T> fixedSize(int n, @Nullable String message) {
        return chain((value, path) -> {
            if (value.size() != n) {
                return Result.failWith(path, ErrorCodes.INVALID_SIZE, message,
                        String.format(Locale.ROOT, "must have exactly %d elements", n),
                        Map.of("expected", n, "actual", value.size()));
            }
            return Result.ok(value);
        });
    }

    /**
     * Requires the list to contain the specified element.
     *
     * @param element the element that must be present
     * @return a new decoder that fails with {@link ErrorCodes#MISSING_ELEMENT} if the element is absent
     */
    public ListDecoder<I, T> contains(@NonNull T element) {
        return contains(element, null);
    }

    /**
     * Requires the list to contain the specified element.
     *
     * @param element the element that must be present
     * @param message custom error message, or {@code null} for the default
     * @return a new decoder that fails with {@link ErrorCodes#MISSING_ELEMENT} if the element is absent
     */
    public ListDecoder<I, T> contains(@NonNull T element, @Nullable String message) {
        Objects.requireNonNull(element, "element must not be null");
        // The element is compared as its class says (equals), and described as Raoh says: a
        // value outside the value model is named by its class, not by its toString. It is
        // described when the list is found without it, so the issue says the element that was
        // compared, as it was then.
        return chain((value, path) -> {
            if (!value.contains(element)) {
                var expected = Objects.requireNonNull(MetaValues.describe(element));
                var meta = Map.<String, Object>of("expected", expected);
                return Result.failWith(path, ErrorCodes.MISSING_ELEMENT, message,
                        "must contain " + MessageForm.of(expected), meta);
            }
            return Result.ok(value);
        });
    }

    /**
     * Requires the list to contain all specified elements.
     *
     * <p>See {@link #containsAllOf(List, String)}, which takes the elements as a list and a
     * message.
     *
     * @param elements the elements that must all be present
     * @return a new decoder that fails with {@link ErrorCodes#MISSING_ELEMENTS} if any element is absent
     * @throws IllegalArgumentException if {@code elements} is empty
     * @throws NullPointerException     if an element is {@code null}
     */
    @SafeVarargs
    public final ListDecoder<I, T> containsAll(@NonNull T... elements) {
        return containsAllOf(List.of(elements), null);
    }

    /**
     * Requires the list to contain every value in {@code elements}.
     *
     * <p>This is the list form of {@link #containsAll(Object[])}, and also takes the message of
     * its issue. It has a name of its own: an overload of {@code containsAll} that takes a list and
     * a string would capture a call such as {@code containsAll(someList, "tag")} that is meant to
     * require two elements, whenever the elements are of a type both are.
     *
     * <p>The list is copied, so changing it afterwards does not change what is required. Its order
     * is the order of {@code expected} and {@code missing} in the issue and of its default
     * message. A value given twice is kept twice in {@code expected}, and in {@code missing} when
     * it is absent; one occurrence in the decoded list is enough for both.
     *
     * @param elements the elements that must all be present
     * @param message  custom error message, or {@code null} for the default
     * @return a new decoder that fails with {@link ErrorCodes#MISSING_ELEMENTS} if any element is absent
     * @throws IllegalArgumentException if {@code elements} is empty
     * @throws NullPointerException     if {@code elements} or one of its elements is {@code null}
     */
    public ListDecoder<I, T> containsAllOf(List<? extends @NonNull T> elements, @Nullable String message) {
        List<T> required = List.copyOf(elements);
        if (required.isEmpty()) throw new IllegalArgumentException("elements must not be empty");
        return chain((value, path) -> {
            var valueSet = new HashSet<>(value);
            var missingAt = new ArrayList<Integer>();
            for (int i = 0; i < required.size(); i++) {
                if (!valueSet.contains(required.get(i))) {
                    missingAt.add(i);
                }
            }
            if (!missingAt.isEmpty()) {
                // Described when they are found missing, as they were compared, and once: each
                // missing element is the very description expected holds for it. Only a list too
                // long to hold whole, whose end expected counts in words, has its missing
                // elements described again.
                var expected = MetaValues.describeEach(required);
                var missing = new ArrayList<@Nullable Object>(missingAt.size());
                for (int i : missingAt) {
                    missing.add(expected.size() == required.size() ? expected.get(i) : required.get(i));
                }
                var missingList = MetaValues.describeEach(missing);
                var meta = Map.<String, Object>of("expected", expected, "missing", missingList);
                return Result.failWith(path, ErrorCodes.MISSING_ELEMENTS, message,
                        "must contain all of " + MessageForm.of(expected) + " (missing: " + MessageForm.of(missingList) + ")",
                        meta);
            }
            return Result.ok(value);
        });
    }

    /**
     * Requires all elements in the list to be unique (no duplicates).
     *
     * @return a new decoder that fails with {@link ErrorCodes#DUPLICATE_ELEMENT} if duplicates are found
     */
    public ListDecoder<I, T> unique() {
        return unique(null);
    }

    /**
     * Requires all elements in the list to be unique (no duplicates).
     *
     * @param message custom error message, or {@code null} for the default
     * @return a new decoder that fails with {@link ErrorCodes#DUPLICATE_ELEMENT} if duplicates are found
     */
    public ListDecoder<I, T> unique(@Nullable String message) {
        return chain((value, path) -> {
            var seen = new HashSet<T>();
            LinkedHashSet<T> duplicates = null;
            for (var e : value) {
                if (!seen.add(e)) {
                    if (duplicates == null) {
                        duplicates = new LinkedHashSet<>();
                    }
                    duplicates.add(e);
                }
            }
            if (duplicates != null) {
                // The duplicates are what the element decoder made, which may be any value: they
                // are described, not written by their toString.
                var duplicatesList = MetaValues.describeEach(duplicates);
                var meta = Map.<String, Object>of("duplicates", duplicatesList);
                return Result.failWith(path, ErrorCodes.DUPLICATE_ELEMENT, message,
                        "must not contain duplicates: " + MessageForm.of(duplicatesList), meta);
            }
            return Result.ok(value);
        });
    }

    /**
     * Converts the decoded list to a {@link Set}, preserving insertion order.
     *
     * @return a decoder that produces an unmodifiable {@link Set} from the list elements
     */
    public Decoder<I, Set<T>> toSet() {
        return (in, path) -> this.decode(in, path)
                .map(list -> Collections.unmodifiableSet(new LinkedHashSet<>(list)));
    }


    /**
     * {@inheritDoc}
     *
     * <p>The return type is narrowed to {@link ListDecoder} so that list constraints can still be chained
     * after the refinement.
     */
    @Override
    public ListDecoder<I, T> refine(Predicate<? super List<T>> ok, String code, String message) {
        return refine(ok, code, message, v -> Map.of());
    }

    /**
     * {@inheritDoc}
     *
     * <p>The return type is narrowed to {@link ListDecoder} so that list constraints can still be chained
     * after the refinement.
     */
    @Override
    public ListDecoder<I, T> refine(Predicate<? super List<T>> ok, String code, String message,
                                    Function<? super List<T>, ? extends Map<String, Object>> metaFn) {
        return refine(ok, (v, path) -> Result.failCustom(path, code, message, metaFn.apply(v)));
    }

    /**
     * {@inheritDoc}
     *
     * <p>The return type is narrowed to {@link ListDecoder} so that list constraints can still be chained
     * after the refinement.
     */
    @Override
    public ListDecoder<I, T> refine(Predicate<? super List<T>> ok,
                                    BiFunction<? super List<T>, ? super Path, ? extends Result<List<T>>> onFail) {
        return chain((value, path) -> ok.test(value) ? Result.ok(value) : onFail.apply(value, path));
    }

    private ListDecoder<I, T> chain(Decoder<List<T>, List<T>> constraint) {
        return new ListDecoder<>((in, path) ->
                this.decode(in, path).flatMap(value -> constraint.decode(value, path))
        );
    }
}

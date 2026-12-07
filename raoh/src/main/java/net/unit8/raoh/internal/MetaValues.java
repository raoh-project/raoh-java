package net.unit8.raoh.internal;

import net.unit8.raoh.Presence;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.Period;
import java.time.Year;
import java.time.YearMonth;
import java.time.ZonedDateTime;
import java.util.AbstractList;
import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.RandomAccess;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.UUID;

/**
 * The values an issue's metadata holds, defined once.
 *
 * <p>They are the values of the Raoh Specification's value model as Raoh for Java holds them:
 * {@code null}; a {@link String} that is text ({@link Text}); a {@link Boolean}; an
 * {@link Integer}, {@link Long}, {@link Short}, {@link Byte}, {@link Double} or {@link Float}; a
 * {@link BigInteger} or {@link BigDecimal} of exactly that class; the values of {@code java.time}
 * a decoder gives or a bound names, a {@link UUID} and a {@link URI}; an enum constant, written by
 * its name; a {@link Presence} and an {@link Optional} of such a value; lists, sets and maps of
 * these, a map's keys being text; and the issues a {@code one_of_failed} lists. Nothing else is,
 * and in particular no object whose meaning or text is its class's own code: what Raoh writes of
 * a value, in a message or as JSON, is Raoh's to say.
 *
 * <p>Two operations put values in, and they differ by who the value comes from:
 *
 * <ul>
 *   <li>{@link #owned(Map)} takes the metadata an issue is made with, which is what its maker
 *       says the issue holds, and refuses with an {@link IllegalArgumentException} what is not such
 *       a value, or a list, set or map that holds itself. It keeps a copy of its own, which no one
 *       can change afterwards.</li>
 *   <li>{@link #describe(Object)} takes a value a decoder puts in an issue to say what it found,
 *       such as the duplicates {@code unique()} lists, which may be any value a caller's
 *       {@code map()} made. It never refuses: a value that is not such a value is named by its
 *       class, a string that is not text by {@link Text#NOT_TEXT}, and a list that holds itself
 *       by its class.</li>
 * </ul>
 *
 * <p>Reading a list, set or map runs the code its class has for being read: that is how Java
 * reads a collection, and Raoh reads one so when it decodes an input too. Nothing else of the
 * value's class runs: no {@code toString}, {@code equals} or {@code hashCode} of an element.
 *
 * <p>Not part of Raoh's API. It is public only so that Raoh's other packages can use it, and it
 * may change or go in any release.
 */
public final class MetaValues {

    /** How deep metadata may nest. */
    static final int DEPTH = 1000;

    /** The classes whose values are values of the model as they are, matched exactly. */
    private static final Set<Class<?>> SCALARS = Set.of(
            Boolean.class, Integer.class, Long.class, Short.class, Byte.class, Double.class, Float.class,
            BigInteger.class, BigDecimal.class,
            LocalDate.class, LocalTime.class, LocalDateTime.class, OffsetDateTime.class, OffsetTime.class,
            ZonedDateTime.class, Instant.class, Year.class, YearMonth.class, Duration.class, Period.class,
            UUID.class, URI.class);

    private MetaValues() {}

    /**
     * Whether {@code value} is a value of the model that holds no other: one that is written as
     * it is.
     *
     * @param value the value
     * @return whether it is such a value
     */
    public static boolean isScalar(Object value) {
        return SCALARS.contains(value.getClass()) || value instanceof Enum<?>;
    }

    /**
     * The metadata an issue is made with, as the issue holds it: a copy of its own, ordered by
     * key, of values of the model alone.
     *
     * <p>Metadata this method already gave is given back as it is, so an issue made from another
     * issue's metadata copies nothing.
     *
     * @param meta the metadata
     * @return the metadata the issue holds
     * @throws IllegalArgumentException if a key is not text, a value is no value of the model, or
     *                                  a list, set or map holds itself or nests deeper than 1000
     * @throws NullPointerException     if {@code meta} or one of its keys is {@code null}
     */
    public static Map<String, Object> owned(Map<String, Object> meta) {
        if (meta instanceof OwnedMap owned && owned.sorted) {
            return meta;
        }
        var holders = new ArrayList<Object>();
        var copy = new TreeMap<String, @Nullable Object>();
        for (Map.Entry<String, Object> entry : meta.entrySet()) {
            String key = Text.require(Objects.requireNonNull(entry.getKey(), "a metadata key"), "a metadata key");
            copy.put(key, check(entry.getValue(), "the metadata " + key, holders));
        }
        return new OwnedMap(copy, true);
    }

    private static @Nullable Object check(@Nullable Object value, String what, List<Object> holders) {
        if (value == null) {
            return null;
        }
        if (value instanceof String s) {
            return Text.require(s, what);
        }
        if (isScalar(value) || isOwned(value)) {
            return value;
        }
        if (value instanceof CandidateFailures) {
            // Rebasing and resolving reach the issues an issue holds as one of its metadata
            // values, and no deeper.
            if (!holders.isEmpty()) {
                throw new IllegalArgumentException(what + " holds issues, which an issue holds only as a metadata value of their own");
            }
            return value;
        }
        if (value instanceof Presence<?> presence) {
            return presence instanceof Presence.Present<?> present
                    ? new Presence.Present<>(check(present.value(), what, holders))
                    : presence;
        }
        if (value instanceof Optional<?> optional) {
            return optional.isEmpty() ? optional
                    : Optional.ofNullable(check(optional.get(), what, holders));
        }
        if (value instanceof Collection<?> || value instanceof Map<?, ?>) {
            for (Object holder : holders) {
                if (holder == value) {
                    throw new IllegalArgumentException(what + " holds itself, and no copy of it is finite");
                }
            }
            if (holders.size() >= DEPTH) {
                throw new IllegalArgumentException(what + " nests deeper than " + DEPTH);
            }
            holders.add(value);
            try {
                if (value instanceof Map<?, ?> map) {
                    var copy = new LinkedHashMap<String, @Nullable Object>();
                    for (Map.Entry<?, ?> entry : map.entrySet()) {
                        if (!(entry.getKey() instanceof String key)) {
                            throw new IllegalArgumentException(what + " has a key that is no String");
                        }
                        Text.require(key, "a key of " + what);
                        copy.put(key, check(entry.getValue(), what + " " + key, holders));
                    }
                    return new OwnedMap(copy, false);
                }
                var copy = new ArrayList<@Nullable Object>();
                for (Object element : (Collection<?>) value) {
                    copy.add(check(element, "an element of " + what, holders));
                }
                return value instanceof Set<?> ? new OwnedSet(copy) : new OwnedList(copy.toArray());
            } finally {
                holders.remove(holders.size() - 1);
            }
        }
        throw new IllegalArgumentException(what + " is a " + Text.classNameOf(value)
                + ", which is no value an issue's metadata holds");
    }

    /**
     * A value a decoder found, as an issue's metadata holds it: itself, where it is a value of the
     * model, each part described in turn where it holds others, and otherwise words that name it.
     *
     * @param value the value
     * @return the value, or what names it
     */
    public static @Nullable Object describe(@Nullable Object value) {
        return describe(value, new ArrayList<>());
    }

    private static @Nullable Object describe(@Nullable Object value, List<Object> holders) {
        if (value == null) {
            return null;
        }
        if (value instanceof String s) {
            return Text.is(s) ? s : Text.NOT_TEXT;
        }
        if (isScalar(value) || isOwned(value)) {
            return value;
        }
        if (value instanceof Presence<?> presence) {
            return presence instanceof Presence.Present<?> present
                    ? new Presence.Present<>(describe(present.value(), holders))
                    : presence;
        }
        if (value instanceof Optional<?> optional) {
            return optional.isEmpty() ? optional : Optional.ofNullable(describe(optional.get(), holders));
        }
        if (value instanceof Collection<?> || value instanceof Map<?, ?>) {
            for (Object holder : holders) {
                if (holder == value) {
                    return Text.classNameOf(value);
                }
            }
            if (holders.size() >= DEPTH) {
                return Text.classNameOf(value);
            }
            holders.add(value);
            try {
                if (value instanceof Map<?, ?> map) {
                    var copy = new LinkedHashMap<String, @Nullable Object>();
                    for (Map.Entry<?, ?> entry : map.entrySet()) {
                        if (!(entry.getKey() instanceof String key) || !Text.is(key)) {
                            // A key that is no name names nothing a message or JSON can say.
                            return Text.classNameOf(value);
                        }
                        copy.put(key, describe(entry.getValue(), holders));
                    }
                    return new OwnedMap(copy, false);
                }
                var copy = new ArrayList<@Nullable Object>();
                for (Object element : (Collection<?>) value) {
                    copy.add(describe(element, holders));
                }
                return value instanceof Set<?> ? new OwnedSet(copy) : new OwnedList(copy.toArray());
            } finally {
                holders.remove(holders.size() - 1);
            }
        }
        return Text.classNameOf(value);
    }

    /**
     * Each of {@code values}, as {@link #describe(Object)} gives it.
     *
     * @param values the values
     * @return the list of what each is described as
     */
    public static List<@Nullable Object> describeEach(Collection<?> values) {
        var out = new ArrayList<@Nullable Object>(values.size());
        var holders = new ArrayList<Object>();
        for (Object value : values) {
            out.add(describe(value, holders));
        }
        return new OwnedList(out.toArray());
    }

    /**
     * {@code value} with each list, set and map this class made replaced by a JDK one that holds
     * the same, so that what serializes it needs to know no class of Raoh's. The issues of a
     * {@code one_of_failed} are left as they are, for the caller to write in their own form.
     *
     * @param value a metadata value, or an issue's metadata
     * @return the value in JDK containers
     */
    public static @Nullable Object plain(@Nullable Object value) {
        if (value instanceof OwnedMap map) {
            var copy = LinkedHashMap.<String, @Nullable Object>newLinkedHashMap(map.size());
            for (Map.Entry<String, @Nullable Object> entry : map.entries.entrySet()) {
                copy.put(entry.getKey(), plain(entry.getValue()));
            }
            return Collections.unmodifiableMap(copy);
        }
        if (value instanceof OwnedList list) {
            var copy = new ArrayList<@Nullable Object>(list.elements.length);
            for (Object element : list.elements) {
                copy.add(plain(element));
            }
            return Collections.unmodifiableList(copy);
        }
        if (value instanceof OwnedSet set) {
            var copy = LinkedHashSet.<@Nullable Object>newLinkedHashSet(set.size());
            for (Object element : set.elements) {
                copy.add(plain(element));
            }
            return Collections.unmodifiableSet(copy);
        }
        if (value instanceof Presence.Present<?> present) {
            return new Presence.Present<>(plain(present.value()));
        }
        if (value instanceof Optional<?> optional && !optional.isEmpty()) {
            return Optional.ofNullable(plain(optional.get()));
        }
        return value;
    }

    /**
     * Whether {@code value} is a list, set or map this class made, which holds only values of the
     * model already. The three classes are final, so an instance of one is of exactly that class.
     */
    private static boolean isOwned(Object value) {
        return value instanceof OwnedList || value instanceof OwnedSet || value instanceof OwnedMap;
    }

    /** A list of metadata, which no one can change. */
    static final class OwnedList extends AbstractList<@Nullable Object> implements RandomAccess {
        private final @Nullable Object[] elements;

        OwnedList(@Nullable Object[] elements) {
            this.elements = elements;
        }

        @Override
        public @Nullable Object get(int index) {
            return elements[index];
        }

        @Override
        public int size() {
            return elements.length;
        }

        @Override
        public String toString() {
            return MessageForm.of(this);
        }
    }

    /** A set of metadata, in the order it was given, which no one can change. */
    static final class OwnedSet extends AbstractSet<@Nullable Object> {
        private final Set<@Nullable Object> elements;

        OwnedSet(List<@Nullable Object> elements) {
            this.elements = Collections.unmodifiableSet(new LinkedHashSet<>(elements));
        }

        @Override
        public Iterator<@Nullable Object> iterator() {
            return elements.iterator();
        }

        @Override
        public int size() {
            return elements.size();
        }

        @Override
        public String toString() {
            return MessageForm.of(this);
        }
    }

    /** A map of metadata, which no one can change; an issue's own metadata is ordered by key. */
    static final class OwnedMap extends AbstractMap<String, @Nullable Object> {
        private final Map<String, @Nullable Object> entries;
        final boolean sorted;

        OwnedMap(Map<String, @Nullable Object> entries, boolean sorted) {
            this.entries = Collections.unmodifiableMap(entries);
            this.sorted = sorted && entries instanceof SortedMap<?, ?>;
        }

        @Override
        public Set<Entry<String, @Nullable Object>> entrySet() {
            return entries.entrySet();
        }

        // A sorted map throws for a key it cannot compare; a map of metadata has only String keys,
        // and holds no other.
        @Override
        public @Nullable Object get(@Nullable Object key) {
            return key instanceof String ? entries.get(key) : null;
        }

        @Override
        public boolean containsKey(@Nullable Object key) {
            return key instanceof String && entries.containsKey(key);
        }

        @Override
        public int size() {
            return entries.size();
        }

        @Override
        public String toString() {
            return MessageForm.of(this);
        }
    }
}

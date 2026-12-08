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
import java.util.ArrayDeque;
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
 * <p>A value under one key of the metadata nests at most {@value #DEPTH} deep and holds at most
 * {@value #SIZE} values, counted as its copy holds them: a list held in two places counts in
 * both, so that a value of a few dozen lists that share each other cannot stand for a billion.
 * Each list, set, map, present {@link Presence} and present {@link Optional} is a level, and each
 * value, the containers included, counts one. The issues a {@code one_of_failed} lists are held
 * only as a metadata value of their own, directly under its key: that is where rebasing and
 * resolving an issue reach them.
 *
 * <p>Two operations put values in, and they differ by who the value comes from:
 *
 * <ul>
 *   <li>{@link #owned(Map)} takes the metadata an issue is made with, which is what its maker
 *       says the issue holds, and refuses with an {@link IllegalArgumentException} what breaks
 *       one of these rules, or a set or map whose copy would hold fewer elements than it does. It
 *       keeps a copy of its own, which no one can change afterwards.</li>
 *   <li>{@link #describe(Object)} takes a value a decoder puts in an issue to say what it found,
 *       such as the duplicates {@code unique()} lists, which may be any value a caller's
 *       {@code map()} made. It never refuses: a value that is not such a value is named by its
 *       class, a string that is not text by {@link Text#NOT_TEXT}, a list that holds itself by
 *       its class, one nested too deep or holding too much by words that say so, and a set is
 *       described as the list of its elements in its order, since two elements may be described
 *       alike.</li>
 * </ul>
 *
 * <p>A list, set or map either operation made carries how deep it nests and how many values it
 * holds, so putting it in other metadata checks the rules where it is put without reading it
 * again. The metadata of an issue carries whether it holds issues too, and is put elsewhere only
 * if it does not.
 *
 * <p>Both operations, and {@link #plain(Object)}, walk a value with a stack of their own, so a
 * value nested as deep as the rules allow takes none of the caller's call stack.
 *
 * <p>Reading a list, set or map runs the code its class has for being read: that is how Java
 * reads a collection, and Raoh reads one so when it decodes an input too. Nothing else of the
 * value's class runs: no {@code toString}, {@code equals} or {@code hashCode} of an element.
 *
 * <p>Not part of Raoh's API. It is public only so that Raoh's other packages can use it, and it
 * may change or go in any release.
 */
public final class MetaValues {

    /** How deep a metadata value may nest. */
    static final int DEPTH = 1000;

    /** How many values a metadata value may hold, itself included. */
    static final int SIZE = 100_000;

    /** What {@link #describe(Object)} names a value nested deeper than {@link #DEPTH}. */
    static final String TOO_DEEP = "value nested deeper than " + DEPTH;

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
     * issue's metadata copies nothing. A {@code null} value the map holds is kept.
     *
     * @param meta the metadata
     * @return the metadata the issue holds
     * @throws IllegalArgumentException if a key is not text, or a value breaks a rule of the
     *                                  model
     * @throws NullPointerException     if {@code meta} or one of its keys is {@code null}
     */
    public static Map<String, Object> owned(Map<String, Object> meta) {
        if (meta instanceof IssueMeta issueMeta) {
            return issueMeta;
        }
        var copy = new TreeMap<String, Object>();
        boolean holdsIssues = false;
        int height = 0;
        long size = 1;
        for (Map.Entry<String, Object> entry : meta.entrySet()) {
            String key = Text.require(Objects.requireNonNull(entry.getKey(), "a metadata key"), "a metadata key");
            Object value = entry.getValue();
            if (value instanceof IssueBearingMeta) {
                holdsIssues = true;
                copy.put(key, value);
                size = saturated(size + 1);
                continue;
            }
            var walk = new Walk(false, SIZE);
            // The map's type says no value is null, but a map of a caller's can hold one, and
            // null is a value of the model: it is kept, and the map holds it as it was given.
            copy.put(key, value == null ? entry.getValue() : walk.run(value, new Where(null, "the metadata " + key, false)));
            height = Math.max(height, walk.deepest);
            size = saturated(size + SIZE - walk.left);
        }
        return new IssueMeta(copy, holdsIssues, height + 1, size);
    }

    /**
     * A value a decoder found, as an issue's metadata holds it: itself, where it is a value of the
     * model, each part described in turn where it holds others, and otherwise words that name it.
     *
     * <p>What it gives holds at most {@value #SIZE} values; a value that would hold more is named
     * by words that say so.
     *
     * @param value the value
     * @return the value, or what names it
     */
    public static @Nullable Object describe(@Nullable Object value) {
        return value == null ? null : new Walk(true, SIZE).describe(value, 0);
    }

    /**
     * Each of {@code values}, as {@link #describe(Object)} gives it, in a list that holds at most
     * {@value #SIZE} values.
     *
     * <p>The list is described whole where it can be. Otherwise each value is described by itself
     * with an equal share of what the list may hold, so whether a value is described in full
     * depends on it alone; and past as many values as fit, the list ends with words that say how
     * many more there are.
     *
     * @param values the values
     * @return the list of what each is described as
     */
    public static List<@Nullable Object> describeEach(Collection<?> values) {
        var walk = new Walk(true, SIZE);
        try {
            walk.spend(1, Where.NOWHERE);
            walk.depth = 1;
            walk.deepest = 1;
            var whole = new ArrayList<@Nullable Object>(values.size());
            for (Object value : values) {
                whole.add(walk.value(value, Where.NOWHERE));
            }
            return new OwnedList(whole.toArray(), walk.deepest, SIZE - walk.left);
        } catch (TooLarge e) {
            // Below: each value by itself.
        }
        int count = values.size();
        long room = SIZE - 1;
        int kept = count <= room ? count : (int) (room - 1);
        int slots = kept < count ? kept + 1 : kept;
        long share = room / Math.max(slots, 1);
        var each = new ArrayList<@Nullable Object>(slots);
        int levels = 1;
        long held = 1;
        for (Object value : values) {
            if (each.size() == kept) {
                break;
            }
            var alone = new Walk(true, share);
            each.add(value == null ? null : alone.describe(value, 1));
            levels = Math.max(levels, alone.deepest);
            held += value == null ? 1 : alone.budget - alone.left;
        }
        if (kept < count) {
            each.add("and " + (count - kept) + " more");
            held += 1;
        }
        return new OwnedList(each.toArray(), levels, held);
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
        // A stack of its own: a value nests up to DEPTH levels, which the call stack of the
        // caller's thread need not hold.
        var stack = new ArrayDeque<Copy>();
        @Nullable Object made = plainStep(value, stack);
        while (true) {
            if (made != PENDING) {
                Copy top = stack.peek();
                if (top == null) {
                    return made;
                }
                top.made(made);
            }
            Copy top = stack.element();
            if (top.parts.hasNext()) {
                made = plainStep(top.next(), stack);
            } else {
                stack.pop();
                made = top.plain();
            }
        }
    }

    /** {@code value} itself where it holds nothing to replace, and otherwise {@link #PENDING}. */
    private static @Nullable Object plainStep(@Nullable Object value, ArrayDeque<Copy> stack) {
        if (value instanceof Measured || value instanceof Presence.Present<?>
                || value instanceof Optional<?> optional && !optional.isEmpty()) {
            stack.push(new Copy(value));
            return PENDING;
        }
        return value;
    }

    /** What a walk gives for a value whose copy it has begun and not finished. */
    private static final Object PENDING = new Object();

    /** A list, set, map, Presence or Optional being copied, and what was made of its parts. */
    private static final class Copy {
        final Object source;
        final Iterator<?> parts;
        final ArrayList<@Nullable Object> values = new ArrayList<>();
        final ArrayList<Object> keys = new ArrayList<>();

        Copy(Object source) {
            this.source = source;
            this.parts = switch (source) {
                case Map<?, ?> map -> map.entrySet().iterator();
                case Collection<?> collection -> collection.iterator();
                case Presence.Present<?> present -> List.of(present.value()).iterator();
                case Optional<?> optional -> List.of(optional.get()).iterator();
                default -> throw new IllegalStateException("nothing to copy in " + Text.classNameOf(source));
            };
        }

        @Nullable Object next() {
            Object part = parts.next();
            if (part instanceof Map.Entry<?, ?> entry && source instanceof Map<?, ?>) {
                keys.add(Objects.requireNonNull(entry.getKey(), "a metadata key"));
                return entry.getValue();
            }
            return part;
        }

        void made(@Nullable Object value) {
            values.add(value);
        }

        Object plain() {
            switch (source) {
                case Map<?, ?> _ -> {
                    var copy = LinkedHashMap.<Object, @Nullable Object>newLinkedHashMap(keys.size());
                    for (int i = 0; i < keys.size(); i++) {
                        copy.put(keys.get(i), values.get(i));
                    }
                    return Collections.unmodifiableMap(copy);
                }
                case Set<?> _ -> {
                    return Collections.unmodifiableSet(new LinkedHashSet<>(values));
                }
                case Collection<?> _ -> {
                    return Collections.unmodifiableList(values);
                }
                case Presence.Present<?> _ -> {
                    return new Presence.Present<>(Objects.requireNonNull(values.get(0), "a present value"));
                }
                default -> {
                    return Optional.of(Objects.requireNonNull(values.get(0), "a present value"));
                }
            }
        }
    }

    private static long saturated(long n) {
        return n < 0 ? Long.MAX_VALUE : n;
    }

    /** Where a value is in the metadata, put in words only when a refusal says it. */
    private record Where(@Nullable Where outer, String step, boolean anElement) {
        static final Where NOWHERE = new Where(null, "a value", false);

        Where key(String key) {
            return new Where(this, key, false);
        }

        Where element() {
            return new Where(this, "", true);
        }

        @Override
        public String toString() {
            // Each element step puts "an element of" before all the rest, and each key step its
            // key after it: the words are the element steps, the first step, then the keys.
            var keys = new ArrayList<String>();
            String first = step;
            int elements = 0;
            for (Where at = this; at != null; at = at.outer) {
                if (at.outer == null) {
                    first = at.step;
                } else if (at.anElement) {
                    elements++;
                } else {
                    keys.add(at.step);
                }
            }
            var out = new StringBuilder();
            for (int i = 0; i < elements; i++) {
                out.append("an element of ");
            }
            out.append(first);
            for (int i = keys.size() - 1; i >= 0; i--) {
                out.append(' ').append(keys.get(i));
            }
            return out.toString();
        }
    }

    /** A value too large to describe, thrown out of the walk to the value it was asked of. */
    private static final class TooLarge extends RuntimeException {
        private static final long serialVersionUID = 1L;

        TooLarge() {
            super(null, null, false, false);
        }
    }

    /**
     * A walk over one value, copying it into values of the model: refusing what breaks a rule, for
     * {@link #owned}, or naming it in words, for {@link #describe}.
     */
    private static final class Walk {
        final boolean describing;
        final long budget;
        /** The values the value may still hold. */
        long left;
        /** The levels around the value under way. */
        int depth;
        /** The deepest level the value reaches so far. */
        int deepest;
        /** The lists, sets and maps around the value under way, by identity. */
        final List<Object> holders = new ArrayList<>();

        Walk(boolean describing, long budget) {
            this.describing = describing;
            this.budget = budget;
            this.left = budget;
        }

        void spend(long n, Where where) {
            left -= n;
            if (left < 0) {
                if (describing) {
                    throw new TooLarge();
                }
                throw new IllegalArgumentException(where.toString() + " holds more than " + budget + " values");
            }
        }

        /** What a value that breaks a rule becomes: a refusal for a caller's, words for a decoder's. */
        Object broken(Where where, String refusal, String words) {
            if (!describing) {
                throw new IllegalArgumentException(where.toString() + " " + refusal);
            }
            spend(1, where);
            return words;
        }

        @Nullable Object value(@Nullable Object value, Where where) {
            if (value == null) {
                spend(1, where);
                return null;
            }
            return run(value, where);
        }

        /** {@code value} described, at {@code depth} levels, or words where it holds too much. */
        Object describe(Object value, int depth) {
            this.depth = depth;
            this.deepest = depth;
            try {
                return run(value, Where.NOWHERE);
            } catch (TooLarge e) {
                left = budget - 1;
                deepest = depth;
                return "value holding more than " + budget + " values";
            }
        }

        /**
         * {@code value} copied. The walk keeps a stack of its own: a value nests up to
         * {@link #DEPTH} levels, which the call stack of the caller's thread need not hold.
         */
        Object run(Object value, Where where) {
            var stack = new ArrayDeque<Reading>();
            @Nullable Object made = step(value, where, stack);
            while (true) {
                if (made != PENDING) {
                    Reading top = stack.peek();
                    if (top == null) {
                        return Objects.requireNonNull(made, "a value");
                    }
                    top.copy.made(made);
                }
                Reading top = stack.element();
                if (!top.copy.parts.hasNext()) {
                    stack.pop();
                    made = finish(top);
                } else if (top.copy.source instanceof Map<?, ?> map) {
                    var entry = (Map.Entry<?, ?>) top.copy.parts.next();
                    top.read++;
                    if (!(entry.getKey() instanceof String key)) {
                        if (!describing) {
                            throw new IllegalArgumentException(top.where.toString() + " has a key that is no String");
                        }
                        stack.pop();
                        made = abandon(top, Text.classNameOf(map));
                    } else if (!Text.is(key)) {
                        if (!describing) {
                            Text.require(key, "a key of " + top.where.toString());
                        }
                        // A key that is no name names nothing a message or JSON can say.
                        stack.pop();
                        made = abandon(top, Text.classNameOf(map));
                    } else {
                        top.copy.keys.add(key);
                        made = step(entry.getValue(), top.where.key(key), stack);
                    }
                } else {
                    made = step(top.copy.parts.next(), top.partWhere, stack);
                }
            }
        }

        /** {@code value} as the walk holds it, or {@link #PENDING} where it began to copy it. */
        private @Nullable Object step(@Nullable Object value, Where where, ArrayDeque<Reading> stack) {
            if (value == null) {
                spend(1, where);
                return null;
            }
            if (value instanceof String s) {
                if (!describing) {
                    Text.require(s, where.toString());
                }
                spend(1, where);
                return Text.is(s) ? s : Text.NOT_TEXT;
            }
            if (isScalar(value)) {
                spend(1, where);
                return value;
            }
            if (value instanceof Measured measured && !measured.holdsIssues()) {
                if (depth + measured.levels() > DEPTH) {
                    return broken(where, "nests deeper than " + DEPTH, TOO_DEEP);
                }
                spend(measured.count(), where);
                deepest = Math.max(deepest, depth + measured.levels());
                return value;
            }
            if ((value instanceof IssueBearingMeta || value instanceof Measured) && !describing) {
                throw new IllegalArgumentException(
                        where.toString() + " holds issues, which an issue holds only as a metadata value of its own");
            }
            if (value instanceof Presence<?> presence && !(presence instanceof Presence.Present<?>)) {
                spend(1, where);
                return presence;
            }
            if (value instanceof Optional<?> optional && optional.isEmpty()) {
                spend(1, where);
                return optional;
            }
            if (value instanceof Presence<?> || value instanceof Optional<?>
                    || value instanceof Collection<?> || value instanceof Map<?, ?>) {
                return enter(value, where, stack);
            }
            return broken(where, "is a " + Text.classNameOf(value) + ", which is no value an issue's metadata holds",
                    Text.classNameOf(value));
        }

        /** Begins to copy a value that holds others, one level below it. */
        private Object enter(Object value, Where where, ArrayDeque<Reading> stack) {
            if (depth >= DEPTH) {
                return broken(where, "nests deeper than " + DEPTH, TOO_DEEP);
            }
            boolean holds = value instanceof Collection<?> || value instanceof Map<?, ?>;
            if (holds) {
                for (Object holder : holders) {
                    if (holder == value) {
                        return broken(where, "holds itself, and no copy of it is finite", Text.classNameOf(value));
                    }
                }
            }
            var reading = new Reading(new Copy(value), where, left, deepest, holds);
            spend(1, where);
            depth++;
            // The levels below are counted afresh: a part read before this one is no part of it.
            deepest = depth;
            if (holds) {
                holders.add(value);
            }
            stack.push(reading);
            return PENDING;
        }

        /** The copy of a value whose parts are all read. */
        private Object finish(Reading reading) {
            int levels = deepest - depth + 1;
            long count = reading.leftBefore - left;
            Copy copy = reading.copy;
            Object made;
            switch (copy.source) {
                case Map<?, ?> map -> {
                    var entries = new LinkedHashMap<String, @Nullable Object>();
                    for (int i = 0; i < copy.keys.size(); i++) {
                        entries.put((String) copy.keys.get(i), copy.values.get(i));
                    }
                    if (entries.size() != reading.read) {
                        // An IdentityHashMap can hold two keys equal as text.
                        if (!describing) {
                            throw new IllegalArgumentException(
                                    reading.where.toString() + " has two keys that are equal as text");
                        }
                        return abandon(reading, Text.classNameOf(map));
                    }
                    made = new OwnedMap(entries, levels, count);
                }
                case Set<?> _ when !describing -> {
                    var set = new OwnedSet(copy.values, levels, count);
                    if (set.size() != copy.values.size()) {
                        // A set whose own equality is not the model's can hold two elements the
                        // model holds as one.
                        throw new IllegalArgumentException(
                                reading.where.toString() + " holds two elements that are equal as values of the model");
                    }
                    made = set;
                }
                case Collection<?> _ -> made = new OwnedList(copy.values.toArray(), levels, count);
                default -> made = copy.plain();
            }
            leave(reading);
            deepest = Math.max(reading.deepestAround, deepest);
            return made;
        }

        /** Words for the whole of a value being read: what was read of it counts no more. */
        private Object abandon(Reading reading, String words) {
            leave(reading);
            left = reading.leftBefore;
            deepest = reading.deepestAround;
            spend(1, reading.where);
            return words;
        }

        private void leave(Reading reading) {
            depth--;
            if (reading.holds) {
                holders.remove(holders.size() - 1);
            }
        }
    }

    /** A value the walk is copying, and where it was when the walk began it. */
    private static final class Reading {
        final Copy copy;
        final Where where;
        final Where partWhere;
        final long leftBefore;
        final int deepestAround;
        final boolean holds;
        /** The entries of a map read so far, the ones whose copy holds fewer counted too. */
        int read;

        Reading(Copy copy, Where where, long leftBefore, int deepestAround, boolean holds) {
            this.copy = copy;
            this.where = where;
            this.partWhere = copy.source instanceof Collection<?> ? where.element() : where;
            this.leftBefore = leftBefore;
            this.deepestAround = deepestAround;
            this.holds = holds;
        }
    }

    /** A list, set or map of metadata, which knows how deep it nests and how much it holds. */
    private sealed interface Measured permits OwnedList, OwnedSet, OwnedMap, IssueMeta {
        /** The levels it takes, itself included. */
        int levels();

        /** The values it holds, itself included. */
        long count();

        /** Whether it holds issues, which only an issue's own metadata does. */
        default boolean holdsIssues() {
            return false;
        }
    }

    /** A list of metadata, which no one can change. */
    static final class OwnedList extends AbstractList<@Nullable Object> implements RandomAccess, Measured {
        private final @Nullable Object[] elements;
        private final int levels;
        private final long count;

        OwnedList(@Nullable Object[] elements, int levels, long count) {
            this.elements = elements;
            this.levels = levels;
            this.count = count;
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
        public int levels() {
            return levels;
        }

        @Override
        public long count() {
            return count;
        }

        @Override
        public String toString() {
            return MessageForm.of(this);
        }
    }

    /** A set of metadata, in the order it was given, which no one can change. */
    static final class OwnedSet extends AbstractSet<@Nullable Object> implements Measured {
        private final Set<@Nullable Object> elements;
        private final int levels;
        private final long count;

        OwnedSet(List<@Nullable Object> elements, int levels, long count) {
            this.elements = Collections.unmodifiableSet(new LinkedHashSet<>(elements));
            this.levels = levels;
            this.count = count;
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
        public int levels() {
            return levels;
        }

        @Override
        public long count() {
            return count;
        }

        @Override
        public String toString() {
            return MessageForm.of(this);
        }
    }

    /** A map of metadata, which no one can change. */
    static final class OwnedMap extends AbstractMap<String, @Nullable Object> implements Measured {
        private final Map<String, @Nullable Object> entries;
        private final int levels;
        private final long count;

        OwnedMap(Map<String, @Nullable Object> entries, int levels, long count) {
            this.entries = Collections.unmodifiableMap(entries);
            this.levels = levels;
            this.count = count;
        }

        @Override
        public Set<Entry<String, @Nullable Object>> entrySet() {
            return entries.entrySet();
        }

        @Override
        public int size() {
            return entries.size();
        }

        @Override
        public int levels() {
            return levels;
        }

        @Override
        public long count() {
            return count;
        }

        @Override
        public String toString() {
            return MessageForm.of(this);
        }
    }

    /**
     * The metadata of an issue, ordered by key, which no one can change: the only map that may
     * hold issues, each directly under a key of its own.
     */
    static final class IssueMeta extends AbstractMap<String, Object> implements Measured {
        private final Map<String, Object> entries;
        private final boolean holdsIssues;
        private final int levels;
        private final long count;

        IssueMeta(TreeMap<String, Object> entries, boolean holdsIssues, int levels, long count) {
            this.entries = Collections.unmodifiableMap(entries);
            this.holdsIssues = holdsIssues;
            this.levels = levels;
            this.count = count;
        }

        @Override
        public Set<Entry<String, Object>> entrySet() {
            return entries.entrySet();
        }

        // A sorted map throws for a key it cannot compare; metadata has only String keys, and
        // holds no other.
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
        public int levels() {
            return levels;
        }

        @Override
        public long count() {
            return count;
        }

        @Override
        public boolean holdsIssues() {
            return holdsIssues;
        }

        @Override
        public String toString() {
            return MessageForm.of(this);
        }
    }
}

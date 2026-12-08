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
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.RandomAccess;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The values an issue's metadata holds, defined once.
 *
 * <p>They are the values of the Raoh Specification's value model as Raoh for Java holds them:
 * {@code null}; a {@link String} that is text ({@link Text}); a {@link Boolean}; an
 * {@link Integer}, {@link Long}, {@link Short}, {@link Byte}, {@link Double} or {@link Float}; a
 * {@link BigInteger} or {@link BigDecimal} of exactly that class; the values of {@code java.time}
 * a decoder gives or a bound names, a {@link UUID} and a {@link URI} whose text is text; an enum
 * constant whose name is text, written by its name; a {@link Presence} and an {@link Optional} of such a value; lists, sets and maps of
 * these, a map's keys being text; and the issues a {@code one_of_failed} lists. Nothing else is,
 * and in particular no object whose meaning or text is its class's own code: what Raoh writes of
 * a value, in a message or as JSON, is Raoh's to say.
 *
 * <p>A value under one key of the metadata nests at most {@value #DEPTH} deep and holds at most
 * {@value #SIZE} values, counted as its copy holds them: a list held in two places counts in
 * both, so that a value of a few dozen lists that share each other cannot stand for a billion.
 * The one value held past that bound is the list of values a decoder is made with
 * ({@link #configured(List)}), directly under a key: no input makes it larger, and anywhere else
 * it counts as any list does.
 * Each list, set, map, present {@link Presence} and present {@link Optional} is a level, and each
 * value, the containers and {@code null} included, counts one. The issues a {@code one_of_failed}
 * lists are held only as a metadata value of their own, directly under its key: that is where
 * rebasing and resolving an issue reach them.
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
 *       alike. Issues are never what a decoder found, so a value that holds them is named by its
 *       class too.</li>
 * </ul>
 *
 * <p>A list, set or map either operation made carries how deep it nests and how many values it
 * holds, so putting it in other metadata checks the rules where it is put without reading it
 * again. The metadata of an issue carries whether it holds issues too, and is put elsewhere only
 * if it does not.
 *
 * <p>Both operations, {@link #plain(Object)}, and the equality and hash code of what they make,
 * walk a value with a stack of their own, so a value nested as deep as the rules allow takes
 * none of the caller's call stack. A walk that describes reads at most {@value #SIZE} values,
 * whatever it puts in their place.
 *
 * <p>Reading a list, set or map runs the code its class has for being read: that is how Java
 * reads a collection, and Raoh reads one so when it decodes an input too. Nothing else of the
 * value's class runs: no {@code toString}, {@code equals} or {@code hashCode} of an element. Two
 * values a set holds are told apart by an order of the model's own, under which two values are
 * the same exactly when Java's {@code equals} says they are equal.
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
     * The text a value of the model that holds no other says, where its class does not keep that
     * text to Unicode scalar values: a String itself, a {@link URI} and an enum constant's name,
     * none of which the JDK refuses half a surrogate pair in. {@code null} for any other value: the
     * text of every other class {@link #isScalar} matches is ASCII.
     */
    private static @Nullable String textItSays(Object value) {
        return switch (value) {
            case String s -> s;
            case URI uri -> uri.toString();
            case Enum<?> e -> e.name();
            default -> null;
        };
    }

    /**
     * What a message writes for a String or a value {@link #isScalar} matches: a String itself,
     * an enum constant its name, any other value its class's {@code toString}; and, where that
     * would hold half a surrogate pair, words that name the value instead, as
     * {@link #describe(Object)} does.
     *
     * @param value the value
     * @return what a message writes for it
     */
    public static String textOf(Object value) {
        @Nullable String text = textItSays(value);
        if (text == null) {
            return value.toString();
        }
        return Text.is(text) ? text : notText(value);
    }

    /** What names a String, URI or enum constant whose text holds half a surrogate pair. */
    private static String notText(Object value) {
        if (value instanceof String) {
            return Text.NOT_TEXT;
        }
        Class<?> type = value instanceof Enum<?> e ? e.getDeclaringClass() : value.getClass();
        return Text.nameOf(type) + " with an unpaired surrogate";
    }

    /**
     * The metadata an issue is made with, as the issue holds it: a copy of its own, ordered by
     * key, of values of the model alone.
     *
     * <p>Metadata this method already gave is given back as it is, so an issue made from another
     * issue's metadata copies nothing. A {@code null} value the map holds is kept. The map is read
     * by the rules of every map below it, its keys included; only its values may be issues, and
     * each has a budget of its own.
     *
     * @param meta the metadata
     * @return the metadata the issue holds
     * @throws IllegalArgumentException if a key is not text, two keys are equal as text, or a
     *                                  value breaks a rule of the model
     * @throws NullPointerException     if {@code meta} or a key of a map at any depth is
     *                                  {@code null}
     */
    public static Map<String, Object> owned(Map<String, Object> meta) {
        if (meta instanceof IssueMeta issueMeta) {
            return issueMeta;
        }
        var copy = new TreeMap<String, Object>();
        boolean holdsIssues = false;
        int height = 0;
        long size = 1;
        int read = 0;
        for (Map.Entry<?, ?> entry : meta.entrySet()) {
            read++;
            String key = Objects.requireNonNull(keyOf(entry.getKey(), Where.METADATA, false));
            Object value = entry.getValue();
            if (value instanceof IssueBearingMeta) {
                holdsIssues = true;
                copy.put(key, value);
                size = saturated(size + 1);
                continue;
            }
            if (value instanceof OwnedList list && list.configured) {
                // What a decoder is made with, held whole; its count goes into the metadata's, so
                // the metadata put elsewhere is bound by all of it.
                copy.put(key, value);
                height = Math.max(height, list.levels());
                size = saturated(size + list.count());
                continue;
            }
            var walk = new Walk(false, SIZE);
            @Nullable Object made = walk.value(value, Where.METADATA.key(key));
            // The map's type says no value is null, but a map of a caller's can hold one, and
            // null is a value of the model: it is kept, and the map holds it as it was given.
            copy.put(key, made == null ? value : made);
            height = Math.max(height, walk.deepest);
            size = saturated(size + walk.spent());
        }
        if (copy.size() != read) {
            throw twoKeysEqualAsText(Where.METADATA);
        }
        return new IssueMeta(copy, holdsIssues, height + 1, size);
    }

    /**
     * A value a decoder found, as an issue's metadata holds it: itself, where it is a value of the
     * model, each part described in turn where it holds others, and otherwise words that name it.
     *
     * <p>What it gives holds at most {@value #SIZE} values; a value that would hold more, or whose
     * description takes reading more, is named by words that say so.
     *
     * @param value the value
     * @return the value, or what names it
     */
    public static @Nullable Object describe(@Nullable Object value) {
        return value == null ? null : new Walk(true, SIZE).describe(value, 0);
    }

    /**
     * Values a decoder is configured with, such as the values {@code oneOf} allows, as the issues
     * it makes hold them: every one of them, in order. Made once, when the decoder is made: each
     * issue then holds this very list, and neither copies nor reads it again.
     *
     * <p>The list says what the decoder is, not what an input was, so no input makes it larger,
     * and it is held whole however many values it has: an issue holds it directly under a key
     * without the bound of {@value #SIZE} values. It counts what it holds as any list does, so
     * put anywhere else, inside another value or in the metadata put in another issue, it is
     * bound as any value is.
     *
     * @param values the values, each a String or a value {@link #isScalar} matches, whose text is
     *               text
     * @return the list an issue holds
     * @throws IllegalArgumentException if a value is of no such class, or says what is no text
     * @throws NullPointerException     if a value is {@code null}
     */
    public static List<@Nullable Object> configured(List<?> values) {
        @Nullable Object[] elements = values.toArray();
        for (Object value : elements) {
            Objects.requireNonNull(value, "a configured value");
            if (!(value instanceof String) && !isScalar(value)) {
                throw new IllegalArgumentException(
                        "a configured value is a " + Text.classNameOf(value) + ", which no issue holds as it is");
            }
            @Nullable String text = textItSays(value);
            if (text != null) {
                Text.require(text, "a configured value");
            }
        }
        return new OwnedList(elements, 1, saturated(elements.length + 1L), true);
    }

    /**
     * Each of {@code values}, described as {@link #describe(Object)} describes a value, for an
     * issue that lists them, or some of them, in lists of at most {@value #SIZE} values.
     *
     * <p>The values are described whole where the list of all of them can hold them. Otherwise
     * each value is described by itself with an equal share of what the list may hold, so whether
     * a value is described in full depends on it alone. Either way a value is described once:
     * every list {@link Each} gives says it the same way.
     *
     * @param values the values
     * @return their descriptions
     */
    public static Each describeEach(List<?> values) {
        return Each.of(values);
    }

    /**
     * The values of a list, each described once, and lists of them as an issue holds them: past
     * as many values as fit, a list ends with words that say how many more there are.
     */
    public static final class Each {
        /** The values a list may hold besides itself. */
        private static final int ROOM = SIZE - 1;

        private final List<?> values;
        private final int size;
        /** The description of each value from the first, as far as the list of all says them. */
        private final Described[] described;
        /** What a value past those is described within; 0 where all of them are described. */
        private final long share;

        private Each(List<?> values, int size, Described[] described, long share) {
            this.values = values;
            this.size = size;
            this.described = described;
            this.share = share;
        }

        /** What a value is described as, how many values that holds, and how deep it nests. */
        private static final class Described {
            final @Nullable Object value;
            final long count;
            final int levels;

            Described(@Nullable Object value, long count, int levels) {
                this.value = value;
                this.count = count;
                this.levels = levels;
            }
        }

        static Each of(List<?> values) {
            int size = values.size();
            // A list that holds more than ROOM values is not described whole, so it is not read
            // whole: what is read and kept is no larger than what the issue can hold.
            if (size <= ROOM) {
                var walk = new Walk(true, SIZE);
                var described = new Described[size];
                try {
                    walk.spend(1, Where.NOWHERE);
                    walk.depth = 1;
                    int i = 0;
                    for (Object value : values) {
                        if (i == size) {
                            break;
                        }
                        long before = walk.left;
                        walk.deepest = 1;
                        @Nullable Object made = walk.value(value, Where.NOWHERE);
                        described[i++] = new Described(made, before - walk.left, walk.deepest);
                    }
                    return new Each(values, size, described, 0);
                } catch (TooLarge e) {
                    // Below: each value by itself.
                }
            }
            int kept = kept(size);
            int slots = kept < size ? kept + 1 : kept;
            long share = ROOM / Math.max(slots, 1);
            var described = new Described[kept];
            int i = 0;
            for (Object value : values) {
                if (i == kept) {
                    break;
                }
                described[i++] = alone(value, share);
            }
            return new Each(values, size, described, share);
        }

        /** How many of {@code size} values a list says before the words for the rest. */
        private static int kept(int size) {
            return size <= ROOM ? size : ROOM - 1;
        }

        private static Described alone(@Nullable Object value, long share) {
            if (value == null) {
                return new Described(null, 1, 1);
            }
            var walk = new Walk(true, share);
            Object made = walk.describe(value, 1);
            return new Described(made, walk.spent(), walk.deepest);
        }

        private Described at(int index) {
            return index < described.length ? described[index] : alone(values.get(index), share);
        }

        /**
         * The list of all the values.
         *
         * @return the list
         */
        public List<@Nullable Object> all() {
            return list(size, null);
        }

        /**
         * The list of the values at {@code indices}, each described as {@link #all()} describes
         * it.
         *
         * @param indices indices of the values, in the order the list takes them
         * @return the list
         * @throws IndexOutOfBoundsException if an index is not an index of the values
         */
        public List<@Nullable Object> at(List<Integer> indices) {
            int count = indices.size();
            for (int j = 0; j < count; j++) {
                Objects.checkIndex(indices.get(j), size);
            }
            return list(count, indices);
        }

        private OwnedList list(int count, @Nullable List<Integer> indices) {
            int keep = kept(count);
            @Nullable Object[] out = new @Nullable Object[keep < count ? keep + 1 : keep];
            int levels = 1;
            long held = 1;
            for (int j = 0; j < keep; j++) {
                Described one = at(indices == null ? j : indices.get(j));
                out[j] = one.value;
                levels = Math.max(levels, one.levels);
                held += one.count;
            }
            if (keep < count) {
                out[keep] = "and " + (count - keep) + " more";
                held += 1;
            }
            return new OwnedList(out, levels, held);
        }
    }

    /**
     * {@code value} with each list, set and map this class made replaced by a JDK one that holds
     * the same, so that what serializes it needs to know no class of Raoh's: a list and a set
     * each as a list of its elements in its order, a map as a map, and a Presence and an Optional
     * as the Raoh Specification observes them ({@code "absent"}, {@code "null"},
     * {@code {present=v}}; {@code null} or the value), so it is lists, maps and scalars only. No
     * list or map it makes can be changed. The issues of a {@code one_of_failed} are left as they
     * are, for the caller to write in their own form.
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
                made = top.observed();
            }
        }
    }

    /**
     * What {@code value} is written as where it holds nothing to copy, and otherwise
     * {@link #PENDING}. A Presence and an Optional are written as the Raoh Specification observes
     * them: absent as {@code "absent"}, present null as {@code "null"}, present as a map of
     * {@code present} to its value; an empty Optional as {@code null}, and a present one as its
     * value.
     */
    private static @Nullable Object plainStep(@Nullable Object value, ArrayDeque<Copy> stack) {
        if (value instanceof Measured || value instanceof Presence.Present<?>
                || value instanceof Optional<?> optional && !optional.isEmpty()) {
            stack.push(new Copy(value));
            return PENDING;
        }
        return switch (value) {
            case Presence.Absent<?> _ -> "absent";
            case Presence.PresentNull<?> _ -> "null";
            case Optional<?> _ -> null;
            case null, default -> value;
        };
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

        /**
         * What was made of the source, written as JSON would read it: a list or map as
         * {@link #plain()} makes it, and a Presence or Optional as the Raoh Specification
         * observes it.
         */
        @Nullable Object observed() {
            return switch (source) {
                // The value written may be null, as an empty Optional is: Map.of takes none.
                case Presence.Present<?> _ -> Collections.singletonMap("present", values.get(0));
                case Optional<?> _ -> values.get(0);
                default -> plain();
            };
        }

        /** The source made again of what was made of its parts, in JDK lists and maps. */
        Object plain() {
            switch (source) {
                case Map<?, ?> _ -> {
                    var copy = LinkedHashMap.<Object, @Nullable Object>newLinkedHashMap(keys.size());
                    for (int i = 0; i < keys.size(); i++) {
                        copy.put(keys.get(i), values.get(i));
                    }
                    return Collections.unmodifiableMap(copy);
                }
                case Collection<?> _ -> {
                    // A set too: JSON has no sets, and a JDK set would ask each element's
                    // hashCode, which walks the element on the call stack.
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

    /**
     * A key of a map, as a copy holds it: the key, where it is a name; otherwise a refusal, or,
     * for a walk that describes, {@code null}, since a key that is no name names nothing a message
     * or JSON can say.
     */
    private static @Nullable String keyOf(@Nullable Object key, Where map, boolean describing) {
        if (!(key instanceof String s)) {
            if (describing) {
                return null;
            }
            if (key == null) {
                throw new NullPointerException(map.toString() + " has a null key");
            }
            throw new IllegalArgumentException(map.toString() + " has a key that is no String");
        }
        if (describing && !Text.is(s)) {
            return null;
        }
        return Text.require(s, "a key of " + map.toString());
    }

    /** The refusal of a map whose copy would hold fewer entries than it has. */
    private static IllegalArgumentException twoKeysEqualAsText(Where map) {
        // An IdentityHashMap can hold two keys equal as text.
        return new IllegalArgumentException(map.toString() + " has two keys that are equal as text");
    }

    /** Where a value is in the metadata, put in words only when a refusal says it. */
    private record Where(@Nullable Where outer, String step, boolean anElement) {
        static final Where NOWHERE = new Where(null, "a value", false);
        static final Where METADATA = new Where(null, "the metadata", false);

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
     *
     * <p>It keeps two counts. {@link #left} is what the copy may still hold, and words put in
     * place of a part read give back what the part took. {@link #reads} is what the walk may
     * still read, and nothing gives it back: reading a part costs the same whatever is put in
     * its place.
     */
    private static final class Walk {
        final boolean describing;
        final long budget;
        /** The values the copy may still hold. */
        long left;
        /** The values the walk may still read. */
        long reads;
        /** The levels around the value under way. */
        int depth;
        /** The deepest level the value reaches so far. */
        int deepest;
        /** The lists, sets and maps around the value under way, by identity, once there is one. */
        @Nullable Set<Object> holders;

        Walk(boolean describing, long budget) {
            this.describing = describing;
            this.budget = budget;
            this.left = budget;
            this.reads = budget;
        }

        /** How many values the copy holds. */
        long spent() {
            return budget - left;
        }

        void spend(long n, Where where) {
            left -= n;
            if (left < 0) {
                throw tooMuch(where);
            }
        }

        /** Counts one value read. */
        void read(Where where) {
            reads--;
            if (reads < 0) {
                throw tooMuch(where);
            }
        }

        private RuntimeException tooMuch(Where where) {
            if (describing) {
                return new TooLarge();
            }
            return new IllegalArgumentException(where.toString() + " holds more than " + budget + " values");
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
                read(where);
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
                    @Nullable String key = keyOf(entry.getKey(), top.where, describing);
                    if (key == null) {
                        read(top.where);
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
            read(where);
            if (value == null) {
                spend(1, where);
                return null;
            }
            @Nullable String text = textItSays(value);
            if (text != null && !Text.is(text)) {
                if (!describing) {
                    Text.require(text, where.toString());
                }
                spend(1, where);
                return notText(value);
            }
            if (text != null || isScalar(value)) {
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
            if (value instanceof IssueBearingMeta || value instanceof Measured) {
                // Read as a list or map, issues would be serialized whole to say even one of them.
                return broken(where, "holds issues, which an issue holds only as a metadata value of its own",
                        Text.classNameOf(value));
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
            Set<Object> around = holders;
            if (holds && around != null && around.contains(value)) {
                return broken(where, "holds itself, and no copy of it is finite", Text.classNameOf(value));
            }
            var reading = new Reading(new Copy(value), where, left, deepest, holds);
            spend(1, where);
            depth++;
            // The levels below are counted afresh: a part read before this one is no part of it.
            deepest = depth;
            if (holds) {
                if (around == null) {
                    around = Collections.newSetFromMap(new IdentityHashMap<>());
                    holders = around;
                }
                around.add(value);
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
                        if (!describing) {
                            throw twoKeysEqualAsText(reading.where);
                        }
                        return abandon(reading, Text.classNameOf(map));
                    }
                    made = new OwnedMap(entries, levels, count);
                }
                case Set<?> _ when !describing -> {
                    @Nullable Object[] elements = copy.values.toArray();
                    @Nullable Object[] sorted = elements.clone();
                    Arrays.sort(sorted, Order::compare);
                    for (int i = 1; i < sorted.length; i++) {
                        if (Order.compare(sorted[i - 1], sorted[i]) == 0) {
                            // A set whose own equality is not the model's can hold two elements
                            // the model holds as one.
                            throw new IllegalArgumentException(reading.where.toString()
                                    + " holds two elements that are equal as values of the model");
                        }
                    }
                    made = new OwnedSet(elements, sorted, levels, count);
                }
                case Collection<?> _ -> made = new OwnedList(copy.values.toArray(), levels, count);
                default -> made = copy.plain();
            }
            leave(reading);
            deepest = Math.max(reading.deepestAround, deepest);
            return made;
        }

        /**
         * Words for the whole of a value being read: what was read of it is held no more, and
         * was read all the same.
         */
        private Object abandon(Reading reading, String words) {
            leave(reading);
            left = reading.leftBefore;
            deepest = reading.deepestAround;
            spend(1, reading.where);
            return words;
        }

        private void leave(Reading reading) {
            depth--;
            Set<Object> around = holders;
            if (reading.holds && around != null) {
                around.remove(reading.copy.source);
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

    /**
     * The order of the values a copy holds, under which two values are the same exactly when
     * Java's {@code equals} says they are equal: values of different kinds by their kind, values
     * of one class by that class's own order (a {@link BigDecimal} by its value and then its
     * scale, a {@link Period} by its years, months and days), and a list, set, map, Presence or
     * Optional by its parts in turn, a set's in the order of this order and a map's by key.
     *
     * <p>A kind is what Java's equality says it is, not a class: every {@link List} is of one kind,
     * every {@link Map} of another. So the issues a {@code one_of_failed} lists, which read as a
     * list, are a list here, whose parts are the maps it reads as, and are the same as a list of
     * those maps, held or not.
     *
     * <p>It walks with a stack of its own, and calls no {@code equals}, {@code hashCode} or
     * {@code compareTo} of a list, set, map, Presence or Optional; a set's parts are in order from
     * when the set was made, so comparing two sets sorts nothing. The lists and maps it meets that
     * no copy made are the JDK's, which the issues of a {@code one_of_failed} read as; none is a
     * set.
     */
    static final class Order {
        private Order() {}

        /** The kind of each class whose values are compared by that class's own order. */
        private static final Map<Class<?>, Integer> SCALAR_KINDS = scalarKinds();

        private static final int NULL = 0;
        private static final int ENUM = SCALAR_KINDS.size() + 1;
        private static final int ABSENT = ENUM + 1;
        private static final int PRESENT_NULL = ENUM + 2;
        private static final int PRESENT = ENUM + 3;
        private static final int EMPTY = ENUM + 4;
        private static final int OPTIONAL = ENUM + 5;
        private static final int LIST = ENUM + 6;
        private static final int SET = ENUM + 7;
        private static final int MAP = ENUM + 8;

        /** What {@link #alone} gives where the two values are compared by their parts. */
        private static final int BY_PARTS = 2;

        /** The order of enum classes of one name, which only different class loaders make. */
        private static final AtomicLong NEXT_CLASS = new AtomicLong();
        private static final ClassValue<Long> CLASS_ORDER = new ClassValue<>() {
            @Override
            protected Long computeValue(Class<?> type) {
                return NEXT_CLASS.getAndIncrement();
            }
        };

        private static Map<Class<?>, Integer> scalarKinds() {
            List<Class<?>> classes = List.of(String.class, Boolean.class, Integer.class, Long.class, Short.class,
                    Byte.class, Double.class, Float.class, BigInteger.class, BigDecimal.class, LocalDate.class,
                    LocalTime.class, LocalDateTime.class, OffsetDateTime.class, OffsetTime.class,
                    ZonedDateTime.class, Instant.class, Year.class, YearMonth.class, Duration.class, Period.class,
                    UUID.class, URI.class);
            var kinds = new IdentityHashMap<Class<?>, Integer>();
            for (int i = 0; i < classes.size(); i++) {
                kinds.put(classes.get(i), i + 1);
            }
            return Collections.unmodifiableMap(kinds);
        }

        /**
         * Whether {@code value} is a list, set or map whose equality and hash code are this
         * order's: one a copy made, or the issues of a {@code one_of_failed}.
         *
         * @param value a value
         * @return whether it is
         */
        static boolean held(@Nullable Object value) {
            return value instanceof Measured || value instanceof CandidateFailures;
        }

        /**
         * Whether two values {@link #held} says are held are equal. Each keeps its hash code, so
         * two that differ there are told apart without a walk.
         *
         * @param a a held list, set or map
         * @param b another
         * @return whether they are equal
         */
        static boolean same(Object a, Object b) {
            return a == b || a.hashCode() == b.hashCode() && compare(a, b) == 0;
        }

        /**
         * The order of two values a copy holds.
         *
         * @param a a value
         * @param b another
         * @return negative, zero or positive as {@code a} comes before, with or after {@code b}
         */
        static int compare(@Nullable Object a, @Nullable Object b) {
            int c = alone(a, b);
            if (c != BY_PARTS) {
                return c;
            }
            // The parts under way are held apart from the stack of those around them, which is
            // made only when a part has parts of its own: most sets hold scalars or flat lists.
            Parts top = new Parts(partsOf(a), partsOf(b));
            @Nullable ArrayDeque<Parts> around = null;
            while (true) {
                if (top.next == top.a.length || top.next == top.b.length) {
                    c = Integer.compare(top.a.length, top.b.length);
                    if (c != 0) {
                        return c;
                    }
                    Parts outer = around == null ? null : around.poll();
                    if (outer == null) {
                        return 0;
                    }
                    top = outer;
                    continue;
                }
                @Nullable Object x = top.a[top.next];
                @Nullable Object y = top.b[top.next];
                top.next++;
                c = alone(x, y);
                if (c == BY_PARTS) {
                    if (around == null) {
                        around = new ArrayDeque<>();
                    }
                    around.push(top);
                    top = new Parts(partsOf(x), partsOf(y));
                } else if (c != 0) {
                    return c;
                }
            }
        }

        /** Two lists of parts, compared in turn, and how far. */
        private static final class Parts {
            final @Nullable Object[] a;
            final @Nullable Object[] b;
            int next;

            Parts(@Nullable Object[] a, @Nullable Object[] b) {
                this.a = a;
                this.b = b;
            }
        }

        /** The order of two values as far as it shows without their parts, or {@link #BY_PARTS}. */
        private static int alone(@Nullable Object a, @Nullable Object b) {
            if (a == b) {
                return 0;
            }
            int kind = kindOf(a);
            // Two values of one class whose values are compared by its own order are of one kind;
            // an Optional, by contrast, is of one kind empty and another present.
            int other = kind < ENUM && a != null && b != null && a.getClass() == b.getClass() ? kind : kindOf(b);
            if (kind != other) {
                return Integer.compare(kind, other);
            }
            Object x = Objects.requireNonNull(a);
            Object y = Objects.requireNonNull(b);
            if (kind == ENUM) {
                return enums((Enum<?>) x, (Enum<?>) y);
            }
            if (kind < ENUM) {
                return Integer.signum(scalars(x, y));
            }
            if (kind == ABSENT || kind == PRESENT_NULL || kind == EMPTY) {
                return 0;
            }
            return BY_PARTS;
        }

        private static int kindOf(@Nullable Object value) {
            if (value == null) {
                return NULL;
            }
            Integer scalar = SCALAR_KINDS.get(value.getClass());
            if (scalar != null) {
                return scalar;
            }
            return switch (value) {
                case Enum<?> _ -> ENUM;
                case Presence.Absent<?> _ -> ABSENT;
                case Presence.PresentNull<?> _ -> PRESENT_NULL;
                case Presence.Present<?> _ -> PRESENT;
                case Optional<?> optional -> optional.isEmpty() ? EMPTY : OPTIONAL;
                case OwnedSet _ -> SET;
                case List<?> _ -> LIST;
                case Map<?, ?> _ -> MAP;
                default -> throw new IllegalStateException(
                        "no value a copy holds: " + Text.classNameOf(value));
            };
        }

        @SuppressWarnings({"unchecked", "rawtypes"})
        private static int scalars(Object a, Object b) {
            if (a instanceof BigDecimal x) {
                var y = (BigDecimal) b;
                int c = x.compareTo(y);
                return c != 0 ? c : Integer.compare(x.scale(), y.scale());
            }
            if (a instanceof Period x) {
                var y = (Period) b;
                int c = Integer.compare(x.getYears(), y.getYears());
                if (c == 0) {
                    c = Integer.compare(x.getMonths(), y.getMonths());
                }
                return c != 0 ? c : Integer.compare(x.getDays(), y.getDays());
            }
            // Each other class is a final class of the JDK whose order is consistent with equals.
            return ((Comparable) a).compareTo(b);
        }

        private static int enums(Enum<?> a, Enum<?> b) {
            Class<?> x = a.getDeclaringClass();
            Class<?> y = b.getDeclaringClass();
            if (x != y) {
                int c = x.getName().compareTo(y.getName());
                return c != 0 ? c : Long.compare(CLASS_ORDER.get(x), CLASS_ORDER.get(y));
            }
            return Integer.compare(a.ordinal(), b.ordinal());
        }

        private static @Nullable Object[] partsOf(@Nullable Object value) {
            return switch (value) {
                case Presence.Present<?> present -> new @Nullable Object[] {present.value()};
                case Optional<?> optional -> new @Nullable Object[] {optional.get()};
                case Measured measured -> measured.ordered();
                case List<?> list -> list.toArray();
                case Map<?, ?> map -> byKey(map);
                case null, default -> throw new IllegalStateException("no parts");
            };
        }

        /** A Presence's or Optional's value, and its value's, as far as they go. */
        private static @Nullable Object unwrapped(@Nullable Object value) {
            @Nullable Object at = value;
            while (true) {
                if (at instanceof Presence.Present<?> present) {
                    at = present.value();
                } else if (at instanceof Optional<?> optional && !optional.isEmpty()) {
                    at = optional.get();
                } else {
                    return at;
                }
            }
        }

        /** Whether the hash code of a value is worked out here, not kept by the value. */
        private static boolean walked(@Nullable Object value) {
            return (value instanceof List<?> || value instanceof Map<?, ?>) && !held(value);
        }

        /**
         * The hash code of a value a copy holds, as its own {@code hashCode} gives it, worked out
         * without a call that walks it: a Presence or Optional takes its value's, a held list,
         * set or map gives the one it keeps, and a JDK list or map the issues of a
         * {@code one_of_failed} read as is walked with a stack of its own.
         *
         * @param value the value
         * @return its hash code
         */
        static int hashOf(@Nullable Object value) {
            @Nullable Object at = unwrapped(value);
            if (walked(at)) {
                return hashOfParts(Objects.requireNonNull(at));
            }
            return at == null ? 0 : at.hashCode();
        }

        /**
         * The hash code a list or map has by its parts, as {@link List#hashCode()} and
         * {@link Map#hashCode()} define it, worked out with a stack of its own.
         *
         * @param container a list or map
         * @return its hash code
         */
        static int hashOfParts(Object container) {
            var top = new Hashing(container);
            @Nullable ArrayDeque<Hashing> around = null;
            while (true) {
                if (top.next == top.parts.length) {
                    int made = top.hash;
                    Hashing outer = around == null ? null : around.poll();
                    if (outer == null) {
                        return made;
                    }
                    top = outer;
                    top.fold(made);
                    continue;
                }
                @Nullable Object part = top.take();
                @Nullable Object at = unwrapped(part);
                if (walked(at)) {
                    if (around == null) {
                        around = new ArrayDeque<>();
                    }
                    around.push(top);
                    top = new Hashing(Objects.requireNonNull(at));
                } else {
                    top.fold(at == null ? 0 : at.hashCode());
                }
            }
        }

        /** A list or map whose hash code is being worked out, and how far. */
        private static final class Hashing {
            final boolean map;
            final @Nullable Object[] parts;
            int next;
            int hash;
            /** The hash code of the key whose value is under way, in a map. */
            int key;

            Hashing(Object container) {
                this.map = container instanceof Map<?, ?>;
                this.parts = map ? byKey((Map<?, ?>) container) : ((List<?>) container).toArray();
                this.hash = map ? 0 : 1;
            }

            /** The next part whose hash code to fold in: an element, or a map's next value. */
            @Nullable Object take() {
                if (map) {
                    key = Objects.hashCode(parts[next]);
                    next += 2;
                    return parts[next - 1];
                }
                return parts[next++];
            }

            void fold(int part) {
                hash = map ? hash + (key ^ part) : 31 * hash + part;
            }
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

        /**
         * Its parts in the order {@link Order} compares them: a list's elements, a set's in that
         * order, a map's keys and values in turn by key.
         */
        @Nullable Object[] ordered();
    }

    /** A map's keys and values in turn, by key: a map of metadata, whose keys are Strings. */
    private static @Nullable Object[] byKey(Map<?, ? extends @Nullable Object> entries) {
        var keys = entries.keySet().toArray(new String[0]);
        Arrays.sort(keys);
        @Nullable Object[] out = new @Nullable Object[keys.length * 2];
        for (int i = 0; i < keys.length; i++) {
            out[2 * i] = keys[i];
            out[2 * i + 1] = entries.get(keys[i]);
        }
        return out;
    }

    /** A list of metadata, which no one can change. */
    static final class OwnedList extends AbstractList<@Nullable Object> implements RandomAccess, Measured {
        private final @Nullable Object[] elements;
        private final int levels;
        private final long count;
        private final int hash;
        /** Whether {@link #configured(List)} made it, from values a decoder is made with. */
        private final boolean configured;

        OwnedList(@Nullable Object[] elements, int levels, long count) {
            this(elements, levels, count, false);
        }

        OwnedList(@Nullable Object[] elements, int levels, long count, boolean configured) {
            this.elements = elements;
            this.levels = levels;
            this.count = count;
            this.configured = configured;
            int h = 1;
            for (Object element : elements) {
                h = 31 * h + Order.hashOf(element);
            }
            this.hash = h;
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
        public @Nullable Object[] ordered() {
            return elements;
        }

        @Override
        public boolean equals(@Nullable Object o) {
            return o != null && Order.held(o) ? Order.same(this, o) : super.equals(o);
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public String toString() {
            return MessageForm.of(this);
        }
    }

    /**
     * A set of metadata, in the order it was given, which no one can change. Asking whether it
     * holds a value reads its elements in turn.
     */
    static final class OwnedSet extends AbstractSet<@Nullable Object> implements Measured {
        private final @Nullable Object[] elements;
        private final @Nullable Object[] sorted;
        private final int levels;
        private final long count;
        private final int hash;

        OwnedSet(@Nullable Object[] elements, @Nullable Object[] sorted, int levels, long count) {
            this.elements = elements;
            this.sorted = sorted;
            this.levels = levels;
            this.count = count;
            int h = 0;
            for (Object element : elements) {
                h += Order.hashOf(element);
            }
            this.hash = h;
        }

        @Override
        public Iterator<@Nullable Object> iterator() {
            List<@Nullable Object> view = Collections.unmodifiableList(Arrays.<@Nullable Object>asList(elements));
            return view.iterator();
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
        public @Nullable Object[] ordered() {
            return sorted;
        }

        @Override
        public boolean equals(@Nullable Object o) {
            return o != null && Order.held(o) ? Order.same(this, o) : super.equals(o);
        }

        @Override
        public int hashCode() {
            return hash;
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
        private final int hash;
        private @Nullable Object @Nullable [] ordered;

        OwnedMap(Map<String, @Nullable Object> entries, int levels, long count) {
            this.entries = Collections.unmodifiableMap(entries);
            this.levels = levels;
            this.count = count;
            int h = 0;
            for (Map.Entry<String, @Nullable Object> entry : entries.entrySet()) {
                h += entry.getKey().hashCode() ^ Order.hashOf(entry.getValue());
            }
            this.hash = h;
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
        public @Nullable Object[] ordered() {
            @Nullable Object[] parts = ordered;
            if (parts == null) {
                parts = byKey(entries);
                ordered = parts;
            }
            return parts;
        }

        @Override
        public boolean equals(@Nullable Object o) {
            return o != null && Order.held(o) ? Order.same(this, o) : super.equals(o);
        }

        @Override
        public int hashCode() {
            return hash;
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
        /** The hash code, worked out the first time it is asked for where the map holds issues. */
        private @Nullable Integer hash;
        private @Nullable Object @Nullable [] ordered;

        IssueMeta(TreeMap<String, Object> entries, boolean holdsIssues, int levels, long count) {
            this.entries = Collections.unmodifiableMap(entries);
            this.holdsIssues = holdsIssues;
            this.levels = levels;
            this.count = count;
            if (!holdsIssues) {
                this.hash = hashOfEntries();
            }
        }

        private int hashOfEntries() {
            int h = 0;
            for (Map.Entry<String, Object> entry : entries.entrySet()) {
                h += entry.getKey().hashCode() ^ Order.hashOf(entry.getValue());
            }
            return h;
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
        public @Nullable Object[] ordered() {
            @Nullable Object[] parts = ordered;
            if (parts == null) {
                // The entries are in key order already.
                parts = new @Nullable Object[entries.size() * 2];
                int i = 0;
                for (Map.Entry<String, Object> entry : entries.entrySet()) {
                    parts[i++] = entry.getKey();
                    parts[i++] = entry.getValue();
                }
                ordered = parts;
            }
            return parts;
        }

        @Override
        public boolean equals(@Nullable Object o) {
            return o != null && Order.held(o) ? Order.same(this, o) : super.equals(o);
        }

        @Override
        public int hashCode() {
            Integer h = hash;
            if (h == null) {
                h = hashOfEntries();
                hash = h;
            }
            return h;
        }

        @Override
        public String toString() {
            return MessageForm.of(this);
        }
    }
}

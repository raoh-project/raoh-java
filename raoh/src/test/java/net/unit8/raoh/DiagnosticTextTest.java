package net.unit8.raoh;

import net.unit8.raoh.decode.Decoder;
import net.unit8.raoh.decode.Decoders;
import net.unit8.raoh.decode.builtin.DecimalDecoder;
import net.unit8.raoh.decode.builtin.TemporalDecoder;
import net.unit8.raoh.decode.map.MapDecoders;
import net.unit8.raoh.internal.CandidateFailures;
import net.unit8.raoh.internal.MetaValues;
import net.unit8.raoh.internal.Text;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.time.Period;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;

import static net.unit8.raoh.decode.ObjectDecoders.date;
import static net.unit8.raoh.decode.ObjectDecoders.decimal;
import static net.unit8.raoh.decode.ObjectDecoders.list;
import static net.unit8.raoh.decode.ObjectDecoders.string;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What Raoh guarantees of an issue: its text is text, its metadata holds values of the model, and
 * writing it runs no toString of a class of the program's.
 */
class DiagnosticTextTest {

    /** A value whose own text Raoh must never ask for. */
    record Token(String value) {
        @Override
        public String toString() {
            throw new AssertionError("toString of a decoded value was called");
        }
    }

    /** A Comparable a caller decodes into, compared by its own order, never written by toString. */
    record Day(int n) implements Comparable<Day> {
        @Override
        public int compareTo(Day other) {
            return Integer.compare(n, other.n);
        }

        @Override
        public String toString() {
            throw new AssertionError("toString of a bound was called");
        }
    }

    private static Issue only(Result<?> result) {
        var issues = assertInstanceOf(Err.class, result).issues().asList();
        assertEquals(1, issues.size());
        return issues.getFirst();
    }

    // --- Check: what an issue is made with ---

    @Test
    void anIssueRefusesTextThatIsNoText() {
        assertThrows(IllegalArgumentException.class, () -> Issue.of(Path.ROOT, "c\uD800", "m"));
        assertThrows(IllegalArgumentException.class, () -> Issue.of(Path.ROOT, "c", "m\uDC00"));
        assertThrows(IllegalArgumentException.class, () -> Issue.of(Path.ROOT, "c", "k\uD800", "m", Map.of()));
        assertThrows(IllegalArgumentException.class, () -> Issue.of(Path.ROOT, "c", "m", Map.of("k\uD800", 1)));
        assertThrows(IllegalArgumentException.class,
                () -> Issue.of(Path.ROOT, "c", "m", Map.of("k", List.of("a", "\uD800"))));
        assertThrows(IllegalArgumentException.class,
                () -> Issue.of(Path.ROOT, "c", "m", Map.of("k", Map.of("\uDC00", 1))));
        assertThrows(IllegalArgumentException.class,
                () -> Issue.of(Path.ROOT, "c", "m", Map.of("k", List.of(Map.of("x", List.of("\uD800"))))));
    }

    @Test
    void aUriIsHeldOnlyWhereItsTextIsText() {
        // The JDK takes half a surrogate pair in a URI, and a whole pair.
        URI half = URI.create("http://a/\uD800");
        URI whole = URI.create("http://a/😀");
        assertThrows(IllegalArgumentException.class, () -> Issue.of(Path.ROOT, "c", "m", Map.of("k", half)));
        assertEquals(whole, Issue.of(Path.ROOT, "c", "m", Map.of("k", whole)).meta().get("k"));
        assertEquals("URI with an unpaired surrogate", MetaValues.describe(half));
        assertEquals("URI with an unpaired surrogate", MessageResolver.interpolate("{k}", Map.of("k", half)));
        assertEquals(Text.NOT_TEXT, MessageResolver.interpolate("{k}", Map.of("k", "\uD800")));
    }

    @Test
    void anIssueRefusesAValueOutsideTheModel() {
        var e = assertThrows(IllegalArgumentException.class,
                () -> Issue.of(Path.ROOT, "c", "m", Map.of("k", new Token("x"))));
        assertTrue(e.getMessage().contains("Token"), e.getMessage());
        assertThrows(IllegalArgumentException.class,
                () -> Issue.of(Path.ROOT, "c", "m", Map.of("k", List.of(new Token("x")))));
        // A BigDecimal of a subclass is no BigDecimal of the model: its methods are the subclass's.
        assertThrows(IllegalArgumentException.class,
                () -> Issue.of(Path.ROOT, "c", "m", Map.of("k", new BigDecimal("1") { })));
    }

    @Test
    void anIssueRefusesMetadataThatHoldsItselfAndKeepsASharedOne() {
        var cyclic = new ArrayList<Object>();
        cyclic.add(cyclic);
        assertThrows(IllegalArgumentException.class, () -> Issue.of(Path.ROOT, "c", "m", Map.of("k", cyclic)));

        var shared = List.of(1, 2);
        var issue = Issue.of(Path.ROOT, "c", "m", Map.of("k", List.of(shared, shared)));
        assertEquals(List.of(List.of(1, 2), List.of(1, 2)), issue.meta().get("k"));
    }

    @Test
    void anIssueKeepsItsOwnCopyAtEveryDepthAndCopiesItOnce() {
        var inner = new ArrayList<Object>(List.of(1));
        var deeper = new ArrayList<Object>(List.of(1));
        var meta = new HashMap<String, Object>();
        meta.put("k", inner);
        meta.put("d", List.of(List.of(deeper)));
        var issue = Issue.of(Path.ROOT, "c", "m", meta);
        inner.add(2);
        deeper.add(2);
        assertEquals(List.of(1), issue.meta().get("k"));
        assertEquals(List.of(List.of(List.of(1))), issue.meta().get("d"));

        var again = Issue.of(Path.ROOT, "c", "m", issue.meta());
        assertSame(issue.meta(), again.meta());
        assertSame(issue.meta(), issue.withCustomMessage("n").meta());
    }

    @Test
    void anIssueRefusesIssuesBelowTheTopOfItsMetadata() {
        var failed = only(Decoders.oneOf(string(), decimal()).decode(true, Path.ROOT));
        Object candidates = failed.meta().get("candidates");
        // As a metadata value of its own it is kept; inside a list, rebasing would not reach it.
        Issue.of(Path.ROOT, "c", "m", Map.of("candidates", candidates));
        assertThrows(IllegalArgumentException.class,
                () -> Issue.of(Path.ROOT, "c", "m", Map.of("k", List.of(candidates))));
        assertThrows(IllegalArgumentException.class,
                () -> Issue.of(Path.ROOT, "c", "m", Map.of("k", Optional.of(candidates))));
        assertThrows(IllegalArgumentException.class,
                () -> Issue.of(Path.ROOT, "c", "m", Map.of("k", new Presence.Present<>(candidates))));
        assertThrows(IllegalArgumentException.class,
                () -> Issue.of(Path.ROOT, "c", "m", Map.of("k", failed.meta())));
    }

    @Test
    void metadataAlreadyHeldIsPutElsewhereWithoutACopyAndWithinTheDepth() throws InterruptedException {
        // On a thread with a small stack: nesting as deep as metadata may takes none of the
        // caller's call stack, whatever thread the caller runs on.
        var failure = new Throwable[1];
        var thread = new Thread(null, () -> {
            try {
                Object deep = 1;
                for (int i = 0; i < 999; i++) {
                    deep = List.of(deep);
                }
                // A list whose first element nests 999 deep and whose second holds one value.
                Object pair = Issue.of(Path.ROOT, "c", "m", Map.of("v", List.of(deep, List.of(1)))).meta().get("v");
                Object held = ((List<?>) pair).getFirst();
                assertSame(held, Issue.of(Path.ROOT, "c", "m", Map.of("w", held)).meta().get("w"));
                assertThrows(IllegalArgumentException.class,
                        () -> Issue.of(Path.ROOT, "c", "m", Map.of("w", List.of(List.of(held)))));
                assertThrows(IllegalArgumentException.class,
                        () -> Issue.of(Path.ROOT, "c", "m", Map.of("w", Optional.of(Optional.of(held)))));
                assertEquals(2, assertInstanceOf(List.class, MetaValues.plain(pair)).size());

                // The second element takes one level of its own, whatever its sibling takes.
                Object shallow = ((List<?>) pair).get(1);
                for (int i = 0; i < 999; i++) {
                    shallow = List.of(shallow);
                }
                Object placed = shallow;
                Issue.of(Path.ROOT, "c", "m", Map.of("w", placed));

                Object optionals = 1;
                for (int i = 0; i < 1001; i++) {
                    optionals = Optional.of(optionals);
                }
                Object tooDeep = optionals;
                assertThrows(IllegalArgumentException.class, () -> Issue.of(Path.ROOT, "c", "m", Map.of("w", tooDeep)));

                // A set of it is made, compared, hashed and serialized without its elements' own
                // equals or hashCode, which would walk them on the call stack.
                Set<Object> holdsDeep = Collections.newSetFromMap(new IdentityHashMap<>());
                holdsDeep.add(deep);
                var inSet = Issue.of(Path.ROOT, "c", "m", Map.of("s", holdsDeep));
                var again = Issue.of(Path.ROOT, "c", "m", Map.of("s", holdsDeep));
                assertEquals(inSet, again);
                assertEquals(inSet.hashCode(), again.hashCode());
                new Issues(List.of(inSet)).toJsonList();
                Object twin = 1;
                for (int i = 0; i < 999; i++) {
                    twin = List.of(twin);
                }
                holdsDeep.add(twin);
                assertThrows(IllegalArgumentException.class,
                        () -> Issue.of(Path.ROOT, "c", "m", Map.of("s", holdsDeep)));
            } catch (Throwable t) {
                failure[0] = t;
            }
        }, "small stack", 128 * 1024);
        thread.start();
        thread.join();
        if (failure[0] != null) {
            throw new AssertionError(failure[0]);
        }
    }

    @Test
    void aValueCountsEachPlaceItHoldsAShareOfItself() {
        Object shared = 1;
        for (int i = 0; i < 30; i++) {
            shared = List.of(shared, shared);
        }
        Object doubled = shared;
        assertThrows(IllegalArgumentException.class, () -> Issue.of(Path.ROOT, "c", "m", Map.of("k", doubled)));
        assertEquals("value holding more than 100000 values", MetaValues.describe(doubled));
        var message = MessageResolver.interpolate("{k}", Map.of("k", doubled));
        assertTrue(message.length() < 10_000 && message.contains("…"), message.length() + " characters");
    }

    @Test
    void metadataCountsEachNullItHoldsAsAValue() {
        var meta = new HashMap<String, Object>();
        meta.put("list", Collections.nCopies(99_998, 1));
        // The metadata, the list and its elements: 100,000 values, as many as a value may hold.
        var full = Issue.of(Path.ROOT, "c", "m", meta).meta();
        Issue.of(Path.ROOT, "c", "m", Map.of("k", full));
        meta.put("null", null);
        var over = Issue.of(Path.ROOT, "c", "m", meta).meta();
        assertThrows(IllegalArgumentException.class, () -> Issue.of(Path.ROOT, "c", "m", Map.of("k", over)));
    }

    enum Shade { DARK, LIGHT }

    @Test
    void heldValuesAreTheSameExactlyWhenEqualsSaysSo() {
        List<Object> values = List.of(1, 1L, 1.0, 0.0, -0.0, Double.NaN, new BigDecimal("1.0"), new BigDecimal("1.00"),
                "a", true, Period.ofYears(1), Period.ofMonths(12), URI.create("http://a/%7e"),
                URI.create("http://a/%7E"), Shade.DARK, Shade.LIGHT, Optional.empty(), Optional.of(1),
                new Presence.Present<>(1), new Presence.Absent<>(), new Presence.PresentNull<>(),
                List.of(), List.of(1), Set.of(1), Map.of(), Map.of("a", 1));
        for (Object a : values) {
            Object x = Issue.of(Path.ROOT, "c", "m", Map.of("v", List.of(a))).meta().get("v");
            assertEquals(List.of(a).hashCode(), x.hashCode(), () -> "the hash code of " + a);
            for (Object b : values) {
                // Made apart, so no answer comes from their being one object.
                Object y = Issue.of(Path.ROOT, "c", "m", Map.of("v", List.of(b))).meta().get("v");
                assertEquals(a.equals(b), x.equals(y), () -> a + " and " + b);
                Set<Object> both = Collections.newSetFromMap(new IdentityHashMap<>());
                both.add(x);
                both.add(y);
                boolean refused;
                try {
                    Issue.of(Path.ROOT, "c", "m", Map.of("s", both));
                    refused = false;
                } catch (IllegalArgumentException e) {
                    refused = true;
                }
                assertEquals(a.equals(b), refused, () -> "a set of " + a + " and " + b);
            }
        }
    }

    @Test
    void theIssuesOfCandidatesEqualTheListTheyReadAsWhoeverHoldsIt() {
        var failed = only(Decoders.oneOf(string(), decimal()).decode(true, Path.ROOT));
        var candidates = (List<?>) failed.meta().get("candidates");
        // The issues themselves, a JDK list of what they read as, and Raoh's copy of that list.
        Map<String, Object> issues = Issue.of(Path.ROOT, "c", "m", Map.of("candidates", candidates)).meta();
        Map<String, Object> jdk = Map.of("candidates", new ArrayList<>(candidates));
        Map<String, Object> copied = Issue.of(Path.ROOT, "c", "m", jdk).meta();
        for (var x : List.of(issues, jdk, copied)) {
            for (var y : List.of(issues, jdk, copied)) {
                assertEquals(x, y);
                assertEquals(x.hashCode(), y.hashCode());
            }
        }
    }

    @Test
    void whatTheIssuesOfCandidatesReadAsCannotBeChangedAtAnyDepth() {
        // The first candidate fails with candidates of its own.
        var failed = only(Decoders.oneOf(Decoders.oneOf(string(), decimal()), decimal()).decode(true, Path.ROOT));
        var candidates = (List<?>) failed.meta().get("candidates");
        int before = candidates.hashCode();
        var issue = issueOf(candidates);
        var nested = issueOf((List<?>) ((Map<?, ?>) issue.get("meta")).get("candidates"));
        for (Map<String, Object> each : List.of(issue, nested)) {
            assertThrows(UnsupportedOperationException.class, () -> each.put("message", "changed"));
        }
        assertEquals(before, new ArrayList<>(candidates).hashCode());

        // What toJsonList gives is the caller's at the top, to take meta out, and no deeper.
        var serialized = new Issues(List.of(failed)).toJsonList().getFirst();
        var meta = serialized.remove("meta");
        assertThrows(UnsupportedOperationException.class,
                () -> issueOf((List<?>) ((Map<?, ?>) meta).get("candidates")).put("message", "changed"));
    }

    /** The first issue of the first candidate, as the candidates read. */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> issueOf(List<?> candidates) {
        var issues = (List<?>) ((Map<?, ?>) candidates.getFirst()).get("issues");
        return (Map<String, Object>) issues.getFirst();
    }

    @Test
    void issuesOfCandidatesNestedDeepAreComparedAndHashedOffTheCallStack() throws InterruptedException {
        var failure = new Throwable[1];
        var thread = new Thread(null, () -> {
            try {
                Issue a = Issue.of(Path.ROOT, "c", "m");
                Issue b = Issue.of(Path.ROOT, "c", "m");
                for (int i = 0; i < 1000; i++) {
                    a = Issue.of(Path.ROOT, "one_of_failed", "m",
                            Map.of("candidates", new CandidateFailures(List.of(new Issues(List.of(a))))));
                    b = Issue.of(Path.ROOT, "one_of_failed", "m",
                            Map.of("candidates", new CandidateFailures(List.of(new Issues(List.of(b))))));
                }
                assertEquals(a.hashCode(), b.hashCode());
                assertEquals(a, b);
            } catch (Throwable t) {
                failure[0] = t;
            }
        }, "small stack", 128 * 1024);
        thread.start();
        thread.join();
        if (failure[0] != null) {
            throw new AssertionError(failure[0]);
        }
    }

    @Test
    void theValuesADecoderAllowsAreHeldWholeUnderTheirKeyAndBoundAnywhereElse() {
        // More than a value may hold: what the decoder is made with, not what an input was.
        var allowed = IntStream.range(0, 100_000).mapToObj(Integer::toString).sorted().toList();
        var notAllowed = only(string().oneOf(allowed, null).decode("x", Path.ROOT));
        var variants = new HashMap<String, Decoder<Object, ? extends String>>();
        for (String tag : allowed) {
            variants.put(tag, string());
        }
        Decoder<Object, String> byTag = Decoders.discriminate("type", string(), variants);
        var unknownTag = only(byTag.decode("x", Path.ROOT));
        for (Issue issue : List.of(notAllowed, unknownTag)) {
            Object said = issue.meta().get("allowed");
            assertEquals(allowed, said);
            // Made with the issue or resolved later, the message is the same.
            assertEquals(issue.message(), issue.resolve(MessageResolver.DEFAULT).message());
            // Inside another value, or in metadata put elsewhere, it counts as any list does.
            assertThrows(IllegalArgumentException.class, () -> Issue.of(Path.ROOT, "c", "m", Map.of("k", List.of(said))));
            assertThrows(IllegalArgumentException.class, () -> Issue.of(Path.ROOT, "c", "m", Map.of("k", issue.meta())));
        }
    }

    @Test
    void aPresenceOrOptionalIsSerializedAsTheSpecificationObservesIt() {
        Object values = List.of(new Presence.Present<>(1), new Presence.Absent<>(), new Presence.PresentNull<>(),
                Optional.of(1), Optional.empty(), new Presence.Present<>(Optional.empty()));
        var meta = new Issues(List.of(Issue.of(Path.ROOT, "c", "m", Map.of("v", values)))).toJsonList()
                .getFirst().get("meta");
        assertEquals(Map.of("v", Arrays.asList(Map.of("present", 1), "absent", "null", 1, null,
                Collections.singletonMap("present", null))), meta);

        // The candidates read as the same: absent and present null stay apart.
        var absent = candidatesHolding(new Presence.Absent<>());
        assertFalse(absent.equals(candidatesHolding(new Presence.PresentNull<>())));
        assertEquals(new ArrayList<>(absent), absent);
        assertEquals(new ArrayList<>(absent).hashCode(), absent.hashCode());
    }

    private static CandidateFailures candidatesHolding(Object value) {
        return new CandidateFailures(List.of(new Issues(List.of(Issue.of(Path.ROOT, "c", "m", Map.of("v", value))))));
    }

    @Test
    void aSetOrMapIsHeldWithEveryElementItHas() {
        Set<Object> twoLists = Collections.newSetFromMap(new IdentityHashMap<>());
        twoLists.add(new ArrayList<>(List.of(1)));
        twoLists.add(new ArrayList<>(List.of(1)));
        assertThrows(IllegalArgumentException.class, () -> Issue.of(Path.ROOT, "c", "m", Map.of("k", twoLists)));

        var twoKeys = new IdentityHashMap<String, Object>();
        twoKeys.put(new String("a"), 1);
        twoKeys.put(new String("a"), 2);
        assertThrows(IllegalArgumentException.class, () -> Issue.of(Path.ROOT, "c", "m", Map.of("k", twoKeys)));
        assertThrows(IllegalArgumentException.class, () -> Issue.of(Path.ROOT, "c", "m", twoKeys));
        assertEquals("IdentityHashMap", MetaValues.describe(twoKeys));

        // Two values outside the model are described alike, and a set of them as the list of both.
        assertEquals(List.of("Token", "Token"), MetaValues.describe(Set.of(new Token("a"), new Token("b"))));
    }

    @Test
    void aPathRefusesASegmentThatIsNoText() {
        assertThrows(IllegalArgumentException.class, () -> Path.ROOT.append("a\uD800"));
        assertThrows(IllegalArgumentException.class, () -> Path.of("a", "\uDC00"));
    }

    // --- Describe: what a decoder found ---

    @Test
    void describingNamesWhatIsOutsideTheModel() {
        assertEquals("Token", MetaValues.describe(new Token("x")));
        assertEquals("String with an unpaired surrogate", MetaValues.describe("\uD800"));
        assertEquals(List.of(1, "Token"), MetaValues.describe(List.of(1, new Token("x"))));

        var cyclic = new ArrayList<Object>();
        cyclic.add(1);
        cyclic.add(cyclic);
        assertEquals(List.of(1, "ArrayList"), MetaValues.describe(cyclic));

        var badKey = new LinkedHashMap<String, Object>();
        badKey.put("\uD800", 1);
        assertEquals("LinkedHashMap", MetaValues.describe(badKey));
    }

    @Test
    void aDescriptionReadsNoMoreValuesThanItMayHoldWhateverItPutsInTheirPlace() {
        var unsayable = new LinkedHashMap<String, Object>();
        for (int i = 0; i < 1000; i++) {
            unsayable.put("k" + i, i);
        }
        unsayable.put("\uD800", 0);
        assertEquals(List.of("LinkedHashMap"), MetaValues.describe(List.of(unsayable)));
        // A thousand of it are a thousand words, and a million values to read.
        assertEquals("value holding more than 100000 values", MetaValues.describe(Collections.nCopies(1000, unsayable)));
    }

    @Test
    void aListTooLongToHoldIsReadOnlyAsFarAsItsIssueHoldsAndSaysEachValueOnce() {
        // As long as a list can be: making room for all of it, or reading it all, would not end.
        List<Object> longest = new AbstractList<>() {
            @Override
            public Object get(int index) {
                return index == 0 ? List.of("a", "b") : 1;
            }

            @Override
            public int size() {
                return Integer.MAX_VALUE;
            }
        };
        var each = MetaValues.describeEach(longest);
        List<?> all = each.all();
        assertEquals(99_999, all.size());
        assertEquals("and " + (Integer.MAX_VALUE - 99_998) + " more", all.getLast());
        // Each value has a share of one value: the first is said in words, the same in every list.
        assertEquals("value holding more than 1 values", all.getFirst());
        assertEquals(List.of("value holding more than 1 values", 1), each.at(List.of(0, Integer.MAX_VALUE - 1)));
    }

    @Test
    void theIssuesOfCandidatesAreWrittenByHowManyThereAreAndNeverRead() {
        var failed = only(Decoders.oneOf(string(), decimal()).decode(true, Path.ROOT));
        assertEquals("<issues of 2 candidates>", MessageResolver.interpolate("{candidates}", failed.meta()));
        assertEquals("CandidateFailures", MetaValues.describe(failed.meta().get("candidates")));
        assertEquals("IssueMeta", MetaValues.describe(failed.meta()));
    }

    @Test
    void uniqueNamesDuplicatesByTheirClass() {
        Decoder<@Nullable Object, List<Token>> tokens = list(string().map(Token::new)).unique();
        var issue = only(tokens.decode(List.of("a", "a"), Path.ROOT));
        assertEquals(List.of("Token"), issue.meta().get("duplicates"));
        assertEquals("must not contain duplicates: [Token]", issue.message());
        assertEquals("must not contain duplicates: [Token]", issue.resolve(MessageResolver.DEFAULT).message());
    }

    @Test
    void containsNamesTheExpectedElementByItsClass() {
        var issue = only(list(string().map(Token::new)).contains(new Token("z")).decode(List.of("a"), Path.ROOT));
        assertEquals("Token", issue.meta().get("expected"));
        assertEquals("must contain Token", issue.message());
    }

    @Test
    void containsSaysTheElementsAsTheyWereWhenTheListLackedThem() {
        var element = new ArrayList<String>(List.of("a"));
        var contains = list(list(string())).contains(element);
        var containsAll = list(list(string())).containsAllOf(List.of(element, List.of("c")), null);
        element.add("b");

        var issue = only(contains.decode(List.of(List.of("a")), Path.ROOT));
        assertEquals(List.of("a", "b"), issue.meta().get("expected"));
        assertEquals("must contain [a, b]", issue.message());

        var all = only(containsAll.decode(List.of(List.of("a"), List.of("c")), Path.ROOT));
        assertEquals(List.of(List.of("a", "b"), List.of("c")), all.meta().get("expected"));
        assertEquals(List.of(List.of("a", "b")), all.meta().get("missing"));
    }

    @Test
    void aTemporalBoundOfTheCallersClassIsComparedButNotWritten() {
        var days = new TemporalDecoder<@Nullable Object, Day>((in, path) -> Result.ok(new Day((Integer) in)));
        var issue = only(days.before(new Day(3)).decode(5, Path.ROOT));
        assertEquals("Day", issue.meta().get("before"));
        assertEquals("Day", issue.meta().get("actual"));
        assertEquals("must be before Day", issue.message());

        var date = only(date().before(LocalDate.of(2024, 1, 1))
                .decode("2025-01-01", Path.ROOT));
        assertEquals("must be before 2024-01-01", date.message());
        assertEquals(LocalDate.of(2024, 1, 1), date.meta().get("before"));
    }

    @Test
    void aDecimalOfASubclassIsNamedByItsClass() {
        var odd = new BigDecimal("10") {
            @Override
            public String toString() {
                throw new AssertionError("toString of a bound was called");
            }
        };
        // decimal() reads no BigDecimal of a subclass; a caller's decoder can still make one.
        var anyDecimal = new DecimalDecoder<@Nullable Object>((in, path) -> Result.ok((BigDecimal) in));
        var issue = only(anyDecimal.max(BigDecimal.ONE).decode(odd, Path.ROOT));
        assertEquals(BigDecimal.ONE, issue.meta().get("max"));
        assertInstanceOf(String.class, issue.meta().get("actual"));
    }

    // --- Messages ---

    @Test
    void aMessageWritesValuesOfTheModelAsBeforeAndNothingElseByItsToString() {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("list", List.of(1, "a"));
        meta.put("map", Map.of("k", 1));
        meta.put("token", new Token("x"));
        meta.put("set", Set.of(LocalDate.of(2024, 1, 1)));
        assertEquals("[1, a] {k=1} <Token> [2024-01-01]",
                MessageResolver.interpolate("{list} {map} {token} {set}", meta));

        var cyclic = new ArrayList<Object>();
        cyclic.add(cyclic);
        assertEquals("[<cycle>]", MessageResolver.interpolate("{c}", Map.of("c", cyclic)));
    }

    @Test
    void aSerializedIssueHoldsJdkContainers() {
        var issue = Issue.of(Path.ROOT, "c", "m", Map.of("k", List.of(Map.of("a", Set.of(1)))));
        var meta = assertInstanceOf(Map.class, new Issues(List.of(issue)).toJsonList().getFirst().get("meta"));
        Object k = meta.get("k");
        assertTrue(k.getClass().getName().startsWith("java."), k.getClass().getName());
        Object a = ((Map<?, ?>) ((List<?>) k).getFirst()).get("a");
        assertTrue(a.getClass().getName().startsWith("java."), a.getClass().getName());
    }

    // --- Inputs ---

    @Test
    void aMapWithAKeyThatIsNoTextIsNoObject() {
        Map<String, Object> input = new LinkedHashMap<>();
        input.put("a", "x");
        input.put("b\uD800", "y");
        var issue = only(passThroughStrict().decode(input, Path.ROOT));
        assertEquals(ErrorCodes.TYPE_MISMATCH, issue.code());
        assertEquals(Path.ROOT, issue.path());
        assertEquals("String with an unpaired surrogate", issue.meta().get("actual"));
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void aMapWhoseErasedTypeHoldsAnotherKeyIsNoObjectToStrict() {
        Map input = new LinkedHashMap();
        input.put("a", "x");
        input.put(7, "y");
        var issue = only(passThroughStrict().decode((Map<String, Object>) input, Path.ROOT));
        assertEquals(ErrorCodes.TYPE_MISMATCH, issue.code());
        assertEquals("Integer", issue.meta().get("actual"));
    }

    @Test
    void strictRunsNoDecoderOnAMapWithAKeyThatIsNoName() {
        var ran = new boolean[1];
        Decoder<Map<String, Object>, Map<String, Object>> strict = MapDecoders.strict((in, path) -> {
            ran[0] = true;
            return Result.ok(in);
        }, Set.of("a"));
        Map<String, Object> input = new LinkedHashMap<>();
        input.put("b\uD800", "y");
        assertEquals(ErrorCodes.TYPE_MISMATCH, only(strict.decode(input, Path.ROOT)).code());
        assertFalse(ran[0]);
    }

    private static Decoder<Map<String, Object>, Map<String, Object>> passThroughStrict() {
        return MapDecoders.strict((in, path) -> Result.ok(in), Set.of("a"));
    }

    @Test
    void configurationThatIsNoTextIsRefusedWhenTheDecoderIsMade() {
        assertThrows(IllegalArgumentException.class, () -> MapDecoders.field("a\uD800", string()));
        assertThrows(IllegalArgumentException.class,
                () -> MapDecoders.strict((in, path) -> Result.ok(in), Set.of("a", "\uDC00")));
        assertThrows(IllegalArgumentException.class, () -> Decoders.literal("\uD800", string()));
        assertThrows(IllegalArgumentException.class,
                () -> Decoders.<@Nullable Object, String>discriminate("t\uD800", string(), Decoders.variant("a", string())));
        assertThrows(IllegalArgumentException.class,
                () -> Decoders.<@Nullable Object, String>discriminate("t", string(), Decoders.variant("\uD800", string())));
        assertFalse(MetaValues.isScalar(new Object()));
    }
}

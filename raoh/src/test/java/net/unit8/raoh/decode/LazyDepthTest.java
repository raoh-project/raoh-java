package net.unit8.raoh.decode;

import net.unit8.raoh.EvaluationLimitExceededException;
import net.unit8.raoh.Ok;
import net.unit8.raoh.Path;
import net.unit8.raoh.Result;
import net.unit8.raoh.decode.map.MapDecoders;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static net.unit8.raoh.decode.Decoders.lazy;
import static net.unit8.raoh.decode.Decoders.oneOf;
import static net.unit8.raoh.decode.Decoders.recover;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The tests spec/evaluation.md asks of an implementation that provides {@code lazy}. */
class LazyDepthTest {

    private static final int LIMIT = 128;

    /**
     * A decoder of a tree, recursing as one written for real input does: through an object, its
     * {@code children} field and a list, to a {@code lazy}. It gives how many levels deep the tree
     * goes, and counts how many times its {@code lazy} supplies a decoder.
     */
    private static Decoder<Map<String, Object>, Integer> tree(AtomicInteger supplied) {
        return MapDecoders.field("children", ObjectDecoders.list(MapDecoders.nested(lazy(() -> {
                    supplied.incrementAndGet();
                    return tree(supplied);
                })))).asDecoder()
                .map(children -> 1 + children.stream().mapToInt(Integer::intValue).max().orElse(0));
    }

    /** A tree whose root has the given subtrees as children. */
    private static Map<String, Object> node(List<Object> children) {
        return Map.of("children", children);
    }

    /** A chain of {@code levels} nodes below the root, built as a value: no JSON reader is in the way. */
    private static Map<String, Object> chain(int levels) {
        Map<String, Object> tree = node(List.of());
        for (int i = 0; i < levels; i++) {
            tree = node(List.of(tree));
        }
        return tree;
    }

    /** The path of the {@code lazy} at {@code levels} below the root of a chain. */
    private static Path lazyAt(int levels) {
        Path path = Path.ROOT;
        for (int i = 0; i < levels; i++) {
            path = path.append("children").append("0");
        }
        return path;
    }

    @Test
    void aTreeAsDeepAsTheLimitIsDecodedAndOneLevelDeeperStopsWithoutResolvingTheLazyItDidNotEnter() {
        var supplied = new AtomicInteger();
        var decoder = tree(supplied);

        assertEquals(LIMIT + 1, ((Ok<Integer>) decoder.decode(chain(LIMIT))).value());

        supplied.set(0);
        var stop = assertThrows(EvaluationLimitExceededException.class,
                () -> decoder.decode(chain(LIMIT + 1)));
        assertEquals(LIMIT, stop.limit());
        assertEquals(lazyAt(LIMIT + 1), stop.path());
        // Path equality ignores the run, so whether the reported path is part of none is asked
        // by entering lazy decoders from it: as many as a fresh run enters.
        Path where = stop.path();
        for (int i = 0; i < LIMIT; i++) {
            where = where.enterLazy();
        }
        assertThrows(EvaluationLimitExceededException.class, where::enterLazy);
        // This lazy supplies a decoder each time it is entered: once for each level it entered.
        assertEquals(LIMIT, supplied.get());
    }

    @Test
    void aLazyThatIsItsOwnDecoderStops() {
        List<Decoder<@Nullable Object, String>> self = new ArrayList<>();
        self.add(lazy(() -> self.get(0)));

        var stop = assertThrows(EvaluationLimitExceededException.class, () -> self.get(0).decode("x"));
        assertEquals(Path.ROOT, stop.path());
    }

    @Test
    void aRunStoppedInsideRecoverStaysStopped() {
        var decoder = recover(tree(new AtomicInteger()), -1);

        assertThrows(EvaluationLimitExceededException.class, () -> decoder.decode(chain(LIMIT + 1)));
    }

    @Test
    void aRunStoppedInTheFirstCandidateDoesNotRunTheSecond() {
        var second = new AtomicInteger();
        Decoder<Map<String, Object>, Integer> decoder = oneOf(tree(new AtomicInteger()), (in, path) -> {
            second.incrementAndGet();
            return Result.ok(0);
        });

        assertThrows(EvaluationLimitExceededException.class, () -> decoder.decode(chain(LIMIT + 1)));
        assertEquals(0, second.get());
    }

    @Test
    void theDepthOneChildOrCandidateReachesIsNotCarriedToTheNext() {
        var decoder = tree(new AtomicInteger());
        // Each child is the top of a chain as deep as the limit allows below the root.
        var sideBySide = node(List.of(chain(LIMIT - 1), chain(LIMIT - 1)));
        assertEquals(LIMIT + 1, ((Ok<Integer>) decoder.decode(sideBySide)).value());

        Decoder<Map<String, Object>, Integer> failsAsDeep = tree(new AtomicInteger())
                .flatMap(depth -> Result.fail("deep", "went " + depth + " deep and failed"));
        var candidates = oneOf(failsAsDeep, tree(new AtomicInteger()));
        assertInstanceOf(Ok.class, candidates.decode(chain(LIMIT)));
    }
}

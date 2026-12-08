package net.unit8.raoh;

/**
 * A run of a decoder stopped before it had an answer, because it would have gone deeper into
 * {@link net.unit8.raoh.decode.Decoders#lazy lazy} decoders than a run goes.
 *
 * <p>A stopped run says nothing about whether the input conforms, so it is not an {@link Issue}:
 * no decoder turns it into one, {@code recover} does not replace it with its fallback,
 * {@code oneOf} does not go on to the next candidate, and decoders that gather issues do not go
 * on. It ends the whole run.
 */
public final class EvaluationLimitExceededException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** The deepest a run goes into {@code lazy} decoders. */
    private final int limit;

    /** Where the {@code lazy} the run did not enter is. */
    private final transient Path path;

    EvaluationLimitExceededException(int limit, Path path) {
        super("a run would go deeper than " + limit + " lazy decoders at " + pointerOf(path));
        this.limit = limit;
        this.path = path;
    }

    private static String pointerOf(Path path) {
        return path.isRoot() ? "the root" : path.toJsonPointer();
    }

    /**
     * The deepest a run goes into {@code lazy} decoders.
     *
     * @return the limit
     */
    public int limit() {
        return limit;
    }

    /**
     * Where the {@code lazy} the run did not enter is.
     *
     * @return the path of that {@code lazy}
     */
    public Path path() {
        return path;
    }
}

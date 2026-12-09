package net.unit8.raoh;

import java.io.IOException;
import java.io.InvalidObjectException;
import java.io.ObjectInputStream;
import java.io.Serial;

/**
 * A run of a decoder stopped before it had an answer, because it would have gone deeper into
 * {@link net.unit8.raoh.decode.Decoders#lazy lazy} decoders than a run goes.
 *
 * <p>A stopped run says nothing about whether the input conforms, so it is not an {@link Issue}:
 * no decoder turns it into one, {@code recover} does not replace it with its fallback,
 * {@code oneOf} does not go on to the next candidate, and decoders that gather issues do not go
 * on. It ends the whole run.
 *
 * <p>The exception keeps where the run stopped as a location alone, without the state of the run,
 * and a serialized copy keeps it the same way.
 */
public final class EvaluationLimitExceededException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 2L;

    /** The deepest a run goes into {@code lazy} decoders. */
    private final int limit;

    /**
     * The segments of where the {@code lazy} the run did not enter is. A {@link Path} is not
     * serializable and carries the state of a run, so the exception holds the location as its
     * segments and makes the path from them when asked.
     */
    private final String[] segments;

    EvaluationLimitExceededException(int limit, Path path) {
        super("a run would go deeper than " + limit + " lazy decoders at " + pointerOf(path));
        this.limit = limit;
        this.segments = path.segmentArray();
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
     * <p>The path is part of no run: a decode given it starts counting {@code lazy} decoders from
     * none.
     *
     * @return the path of that {@code lazy}
     */
    public Path path() {
        return at(segments);
    }

    private static Path at(String[] segments) {
        Path path = Path.ROOT;
        for (String segment : segments) {
            path = path.append(segment);
        }
        return path;
    }

    /**
     * Refuses a stream whose location is not a path, so that {@link #path()} answers for a copy
     * read back as it does for the exception thrown.
     */
    @Serial
    private void readObject(ObjectInputStream in) throws IOException, ClassNotFoundException {
        in.defaultReadObject();
        if (segments == null) {
            throw new InvalidObjectException("a stopped run's location is missing");
        }
        for (String segment : segments) {
            if (segment == null) {
                throw new InvalidObjectException("a stopped run's location has a missing segment");
            }
        }
        try {
            at(segments);
        } catch (IllegalArgumentException e) {
            throw new InvalidObjectException("a stopped run's location is no path", e);
        }
    }
}

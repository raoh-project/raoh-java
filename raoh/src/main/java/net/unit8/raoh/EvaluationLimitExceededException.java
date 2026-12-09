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
 * and its message is made from the limit and that location whenever it is asked for. A serialized
 * copy keeps both the same way, and a stream whose values could not have been thrown is refused.
 */
public final class EvaluationLimitExceededException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 2L;

    /** The deepest a run goes into {@code lazy} decoders; always positive. */
    private final int limit;

    /**
     * The segments of where the {@code lazy} the run did not enter is. A {@link Path} is not
     * serializable and carries the state of a run, so the exception holds the location as its
     * segments and makes the path from them when asked. The array is the exception's own: made
     * by its constructor, or copied from the stream by {@link #readObject}, and never handed out.
     */
    private String[] segments;

    EvaluationLimitExceededException(int limit, Path path) {
        super((String) null);
        this.limit = limit;
        this.segments = path.segmentArray();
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

    /**
     * Says the limit and where the run stopped, as {@link #limit()} and {@link #path()} do. The
     * path is written as {@link Issue#toString()} writes one, with every character of a member
     * name that could split or reorder the line written as an escape.
     *
     * @return the message
     */
    @Override
    public String getMessage() {
        return "a run would go deeper than " + limit + " lazy decoders at "
                + path().logText("the root");
    }

    private static Path at(String[] segments) {
        Path path = Path.ROOT;
        for (String segment : segments) {
            path = path.append(segment);
        }
        return path;
    }

    /**
     * Takes the stream's values only as a thrown exception could hold them: a positive limit, and
     * a location that is a path, in an array no other object of the stream can reach.
     */
    @Serial
    private void readObject(ObjectInputStream in) throws IOException, ClassNotFoundException {
        in.defaultReadObject();
        if (limit <= 0) {
            throw new InvalidObjectException("a stopped run's limit is not positive");
        }
        if (segments == null) {
            throw new InvalidObjectException("a stopped run's location is missing");
        }
        // The stream may hand the same array to another object, so the copy is what is checked
        // and kept.
        String[] own = segments.clone();
        for (String segment : own) {
            if (segment == null) {
                throw new InvalidObjectException("a stopped run's location has a missing segment");
            }
        }
        try {
            at(own);
        } catch (IllegalArgumentException e) {
            throw new InvalidObjectException("a stopped run's location is no path", e);
        }
        segments = own;
    }
}

package net.unit8.raoh;

import net.unit8.raoh.internal.Text;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * An immutable path representing a location in the input structure.
 * Used for error reporting in validation issues.
 *
 * <p>Internally stored as a persistent cons-list so that {@link #append(String)} is O(1).
 * {@link #segments()} builds the flat list on each call, in time proportional to the depth.
 *
 * <p>A path a decoder is given also carries how many {@link net.unit8.raoh.decode.Decoders#lazy
 * lazy} decoders the run is inside along the chain of calls that reached it. That count is state
 * of the run, not part of the location: {@link #equals}, {@link #hashCode}, {@link #segments()}
 * and the JSON Pointer ignore it, and an {@link Issue} or a stopped run keeps its path without it.
 * A decoder that calls another as part of the same run passes the path it was given, or one made
 * from it with {@link #append(String)}; a path made with {@link #of} or {@link #ROOT} starts a run
 * of its own.
 */
public final class Path {
    /** The root path (empty segments). */
    public static final Path ROOT = new Path(null, null, 0);

    /** The deepest a run goes into {@code lazy} decoders. */
    static final int LAZY_DEPTH_LIMIT = 128;

    private final @Nullable Path parent;
    private final @Nullable String head;

    /**
     * How many {@code lazy} decoders the run is inside. Only the path a decoder is given has its
     * count read; the count of a parent is read by nothing, since a path never gives out its
     * parent.
     */
    private final int lazyDepth;

    private Path(@Nullable Path parent, @Nullable String head, int lazyDepth) {
        this.parent = parent;
        this.head = head;
        this.lazyDepth = lazyDepth;
    }

    /**
     * Creates a path from one or more segments.
     *
     * <p>This is a shorthand for {@code Path.ROOT.append(first).append(...)}.
     *
     * @param first the first segment (e.g., a field name)
     * @param rest  additional segments
     * @return a path with all segments appended to root
     * @throws IllegalArgumentException if a segment holds half a surrogate pair
     */
    public static Path of(String first, String... rest) {
        Path p = ROOT.append(first);
        for (String segment : rest) {
            p = p.append(segment);
        }
        return p;
    }

    /**
     * Appends a segment to this path, in time that does not grow with the path's depth.
     *
     * <p>A segment is a member name or an index, and is text: a sequence of Unicode scalar
     * values, which a JSON Pointer and every other form of a path can write. A string that holds
     * half a surrogate pair names no member of an input, and is refused.
     *
     * @param segment the segment to append (e.g., a field name or array index)
     * @return a new path with the segment appended
     * @throws IllegalArgumentException if {@code segment} holds half a surrogate pair
     */
    public Path append(String segment) {
        return new Path(this, Text.require(segment, "a path segment"), lazyDepth);
    }

    /**
     * Appends all segments of another path to this path.
     *
     * <p>The result is part of the run this path is part of; the other path's run is not.
     *
     * @param other the path to append
     * @return a new combined path
     */
    public Path append(Path other) {
        var result = this;
        // A rebased issue appends its path once per level it is passed up, so no list is made.
        for (var seg : other.segmentArray()) {
            // The other path's segments were checked when it was made.
            result = new Path(result, seg, lazyDepth);
        }
        return result;
    }

    /**
     * The segments in order, in an array of their exact number, read off the chain with no list
     * made.
     *
     * @return a new array of the segments
     */
    String[] segmentArray() {
        int count = 0;
        for (var cur = this; cur.parent != null; cur = cur.parent) {
            count++;
        }
        var heads = new String[count];
        int i = count;
        for (var cur = this; cur.parent != null; cur = cur.parent) {
            // Only the root has no head, and the walk stops before it.
            String head = cur.head;
            if (head != null) {
                heads[--i] = head;
            }
        }
        return heads;
    }

    /**
     * Whether this is the root of the input: a path with no segments.
     *
     * @return {@code true} if this path has no segments
     */
    public boolean isRoot() {
        return parent == null;
    }

    /**
     * The path a {@code lazy} decoder hands the decoder it supplies: this location, one
     * {@code lazy} deeper in the run.
     *
     * <p>Only {@link net.unit8.raoh.decode.Decoders#lazy} calls it.
     *
     * @return this location, one {@code lazy} deeper
     * @throws EvaluationLimitExceededException if the run is already as deep in {@code lazy}
     *                                          decoders as it goes, which stops the run
     */
    public Path enterLazy() {
        if (lazyDepth >= LAZY_DEPTH_LIMIT) {
            throw new EvaluationLimitExceededException(LAZY_DEPTH_LIMIT, this);
        }
        return new Path(parent, head, lazyDepth + 1);
    }

    /**
     * This location without the state of the run it was given in, as an issue keeps it.
     *
     * @return this location, part of no run
     */
    Path located() {
        if (lazyDepth == 0) {
            return this;
        }
        return parent == null ? ROOT : new Path(parent, head, 0);
    }

    /**
     * Returns the path segments as an immutable list.
     * This operation is O(depth) and allocates a list.
     *
     * @return the path segments
     */
    public List<String> segments() {
        if (parent == null) return List.of();
        var segs = new ArrayList<String>();
        var cur = this;
        while (cur.parent != null) {
            segs.add(cur.head);
            cur = cur.parent;
        }
        Collections.reverse(segs);
        return Collections.unmodifiableList(segs);
    }

    /**
     * Converts this path to a JSON Pointer string (RFC 6901).
     *
     * <p>Each segment is written as a reference token: {@code ~} becomes {@code ~0} and {@code /}
     * becomes {@code ~1}. A segment {@code "a/b"} is therefore {@code "/a~1b"}, distinct from the
     * two segments {@code "a"} and {@code "b"} ({@code "/a/b"}), so two different paths never share
     * a pointer. {@link #segments()} keeps the raw, unescaped names.
     *
     * @return the JSON Pointer (e.g., {@code "/address/city"}), or empty string for root
     */
    public String toJsonPointer() {
        if (parent == null) return "";
        var sb = new StringBuilder();
        for (var seg : segments()) {
            sb.append('/').append(escapeReferenceToken(seg));
        }
        return sb.toString();
    }

    private static String escapeReferenceToken(String segment) {
        // '~' first: escaping '/' first would turn the '~' of the '~1' it produces into '~0'.
        return segment.replace("~", "~0").replace("/", "~1");
    }

    /**
     * This path written for a line of a log: {@code root} at the root, and elsewhere its JSON
     * Pointer as {@link Text#pointerForLog} writes it, so that no member name can make one line
     * read as two or move the end of the path. Every text of Raoh's that names a path for a person
     * writes it with this.
     */
    String logText(String root) {
        return parent == null ? root : Text.pointerForLog(toJsonPointer());
    }

    /**
     * Returns the JSON Pointer of this path, as {@link #toJsonPointer()} does. Member names are
     * written as they are, so the text of a path is no line of a log by itself.
     *
     * @return the JSON Pointer
     */
    @Override
    public String toString() {
        return toJsonPointer();
    }

    @Override
    public boolean equals(@Nullable Object o) {
        if (this == o) return true;
        if (!(o instanceof Path other)) return false;
        // Both chains are walked from the last segment; a node they share ends the walk, since
        // everything above it is the same.
        Path a = this;
        Path b = other;
        while (a.parent != null && b.parent != null) {
            if (a == b) return true;
            String ha = a.head;
            if (ha == null || !ha.equals(b.head)) return false;
            a = a.parent;
            b = b.parent;
        }
        return a.parent == null && b.parent == null;
    }

    /**
     * The hash code of {@link #segments()}, worked out from the chain without making the list.
     */
    @Override
    public int hashCode() {
        // List.hashCode is 31^n plus each segment's hash times 31 to the number of segments after
        // it; walking from the last segment, that power is the one built up so far.
        int hash = 0;
        int power = 1;
        for (var cur = this; cur.parent != null; cur = cur.parent) {
            String h = cur.head;
            hash += power * (h == null ? 0 : h.hashCode());
            power *= 31;
        }
        return hash + power;
    }
}

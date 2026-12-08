package net.unit8.raoh.internal;

import net.unit8.raoh.Presence;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * How a metadata value is written into a message.
 *
 * <p>A value of the model ({@link MetaValues}) is written as Java has always written it: a string
 * as itself, a number, a {@code java.time} value, a {@link java.util.UUID} or a
 * {@link java.net.URI} as its {@code toString}, which the JDK's own final class defines; a list or
 * set as its elements between brackets, {@code [a, b]}; a map as {@code {key=value, ...}}; and a
 * {@link Presence} and an {@link Optional} as their records write them. An enum constant is
 * written by its name, which its class cannot change. A string, {@code URI} or enum name that
 * holds half a surrogate pair, which only a map a caller hands to
 * {@code MessageResolver.interpolate} can hold, is written as the words that name it
 * ({@code String with an unpaired surrogate}), so a message is always text.
 *
 * <p>No other code of a value's class runs. A value that is not of the model, which only a
 * metadata map a caller hands to {@code MessageResolver.interpolate} can hold, is written as its
 * class's name between angle brackets ({@code <CustomerId>}), and a list, set or map met again
 * inside itself as {@code <cycle>}. The issues of a {@code one_of_failed}'s {@code candidates}
 * are written by how many candidates there are, {@code <issues of 2 candidates>}: the issues
 * themselves are what {@code Issues.toJsonList()} writes.
 *
 * <p>Not part of Raoh's API. It is public only so that Raoh's other packages can use it, and it
 * may change or go in any release.
 */
public final class MessageForm {

    /** The most values one message writes of a value. */
    static final int VALUES = 1000;

    /** How many levels deep a message writes a value, a list, set, map, Presence or Optional each being one. */
    static final int DEPTH = 16;

    private MessageForm() {}

    /**
     * The message form of {@code value}.
     *
     * <p>It writes at most {@value #VALUES} values, each value a list, set or map holds counting
     * one and a map's key one more, and goes {@value #DEPTH} levels deep; past either, what is
     * left is written {@code …}. A list, set or map is read only to the last element written.
     *
     * @param value the value
     * @return what a message writes for it
     */
    public static String of(@Nullable Object value) {
        var form = new Form();
        form.write(value);
        return form.out.toString();
    }

    private static final class Form {
        final StringBuilder out = new StringBuilder();
        final List<Object> holders = new ArrayList<>();
        int left = VALUES;
        int depth;

        /** Writes {@code value}, spending one of the values left, or {@code …} where none is. */
        void write(@Nullable Object value) {
            if (left <= 0) {
                out.append('…');
                return;
            }
            left--;
            if (value == null) {
                out.append("null");
            } else if (value instanceof String || MetaValues.isScalar(value)) {
                out.append(MetaValues.textOf(value));
            } else if (value instanceof Presence<?> presence) {
                switch (presence) {
                    case Presence.Absent<?> _ -> out.append("Absent[]");
                    case Presence.PresentNull<?> _ -> out.append("PresentNull[]");
                    case Presence.Present<?> present -> below("Present[value=", present.value(), "]");
                }
            } else if (value instanceof Optional<?> optional) {
                if (optional.isEmpty()) {
                    out.append("Optional.empty");
                } else {
                    below("Optional[", optional.get(), "]");
                }
            } else if (value instanceof CandidateFailures candidates) {
                // Read as a list, the candidates would be serialized whole to write even one.
                out.append("<issues of ").append(candidates.size()).append(" candidates>");
            } else if (value instanceof Collection<?> || value instanceof Map<?, ?>) {
                held(value);
            } else {
                out.append('<').append(Text.classNameOf(value)).append('>');
            }
        }

        private void below(String open, Object value, String close) {
            if (depth >= DEPTH) {
                out.append('…');
                return;
            }
            depth++;
            out.append(open);
            write(value);
            out.append(close);
            depth--;
        }

        private void held(Object value) {
            for (Object holder : holders) {
                if (holder == value) {
                    out.append("<cycle>");
                    return;
                }
            }
            if (depth >= DEPTH) {
                out.append('…');
                return;
            }
            depth++;
            holders.add(value);
            if (value instanceof Map<?, ?> map) {
                out.append('{');
                String separator = "";
                for (Map.Entry<?, ?> entry : map.entrySet()) {
                    out.append(separator);
                    // An entry is a key and a value: one left writes only the key.
                    if (left < 2) {
                        out.append('…');
                        break;
                    }
                    write(entry.getKey());
                    out.append('=');
                    write(entry.getValue());
                    separator = ", ";
                }
                out.append('}');
            } else {
                out.append('[');
                String separator = "";
                for (Object element : (Collection<?>) value) {
                    out.append(separator);
                    if (left <= 0) {
                        out.append('…');
                        break;
                    }
                    write(element);
                    separator = ", ";
                }
                out.append(']');
            }
            holders.remove(holders.size() - 1);
            depth--;
        }
    }
}

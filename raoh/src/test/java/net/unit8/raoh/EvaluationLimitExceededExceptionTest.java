package net.unit8.raoh;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InvalidObjectException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.lang.reflect.Field;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EvaluationLimitExceededExceptionTest {

    /** The bytes a stream writes the segment {@code abc} as: a new string, its length, its text. */
    private static final byte[] SEGMENT_ABC = {0x74, 0x00, 0x03, 'a', 'b', 'c'};

    @Test
    void aCopyReadBackKeepsTheLimitAndWhereTheRunStopped() throws Exception {
        var stop = new EvaluationLimitExceededException(128, Path.of("x", "abc").enterLazy());

        var copy = (EvaluationLimitExceededException) read(written(stop));

        assertEquals(128, copy.limit());
        assertEquals(Path.of("x", "abc"), copy.path());
    }

    @Test
    void itsMessageWritesThePathAsAnIssuesLineDoes() {
        assertEquals("a run would go deeper than 128 lazy decoders at the root",
                new EvaluationLimitExceededException(128, Path.ROOT).getMessage());
        // DEL and LINE SEPARATOR, written by code point so that the source holds no such character.
        String name = "a: \n\\" + Character.toString(0x7F) + Character.toString(0x2028);
        var stop = new EvaluationLimitExceededException(128, Path.of(name, "d/e"));
        assertEquals("a run would go deeper than 128 lazy decoders at /a\\u{3a} \\n\\\\\\u{7f}\\u{2028}/d~1e",
                stop.getMessage());
        assertEquals(Path.of(name, "d/e"), stop.path());
    }

    @Test
    void aStreamWhoseLocationIsNoPathIsRefused() throws Exception {
        byte[] bytes = written(new EvaluationLimitExceededException(128, Path.of("x", "abc")));

        // Half a surrogate pair, as a stream writes the character U+D800.
        byte[] halfAPair = replaced(bytes, new byte[] {0x74, 0x00, 0x03, (byte) 0xED, (byte) 0xA0, (byte) 0x80});
        assertEquals("a stopped run's location is no path",
                assertThrows(InvalidObjectException.class, () -> read(halfAPair)).getMessage());
        // A null in place of the segment.
        byte[] missing = replaced(bytes, new byte[] {0x70});
        assertEquals("a stopped run's location has a missing segment",
                assertThrows(InvalidObjectException.class, () -> read(missing)).getMessage());
        // The limit, an int of the class's data, as zero.
        byte[] noLimit = replaced(bytes, new byte[] {0, 0, 0, (byte) 128}, new byte[] {0, 0, 0, 0});
        assertEquals("a stopped run's limit is not positive",
                assertThrows(InvalidObjectException.class, () -> read(noLimit)).getMessage());
    }

    @Test
    void aStreamThatHandsTheLocationToAnotherObjectCannotChangeIt() throws Exception {
        var stop = new EvaluationLimitExceededException(128, Path.of("x", "abc"));
        Field segments = EvaluationLimitExceededException.class.getDeclaredField("segments");
        segments.setAccessible(true);
        // The stream writes the exception's array once and hands the list the same array.
        var written = new Object[] {stop, segments.get(stop)};

        var copy = (Object[]) read(written(written));
        ((String[]) copy[1])[1] = "changed";

        assertEquals(Path.of("x", "abc"), ((EvaluationLimitExceededException) copy[0]).path());
    }

    private static byte[] written(Object value) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var out = new ObjectOutputStream(bytes)) {
            out.writeObject(value);
        }
        return bytes.toByteArray();
    }

    private static Object read(byte[] bytes) throws IOException, ClassNotFoundException {
        try (var in = new ObjectInputStream(new ByteArrayInputStream(bytes))) {
            return in.readObject();
        }
    }

    /** {@code bytes} with its one occurrence of {@link #SEGMENT_ABC} replaced by {@code with}. */
    private static byte[] replaced(byte[] bytes, byte[] with) {
        return replaced(bytes, SEGMENT_ABC, with);
    }

    /** {@code bytes} with its one occurrence of {@code what} replaced by {@code with}. */
    private static byte[] replaced(byte[] bytes, byte[] what, byte[] with) {
        int at = -1;
        for (int i = 0; i + what.length <= bytes.length; i++) {
            if (Arrays.equals(bytes, i, i + what.length, what, 0, what.length)) {
                assertEquals(-1, at, "the bytes are written more than once");
                at = i;
            }
        }
        assertTrue(at >= 0, "the bytes are not written");
        var out = new ByteArrayOutputStream();
        out.write(bytes, 0, at);
        out.writeBytes(with);
        out.write(bytes, at + what.length, bytes.length - at - what.length);
        return out.toByteArray();
    }
}

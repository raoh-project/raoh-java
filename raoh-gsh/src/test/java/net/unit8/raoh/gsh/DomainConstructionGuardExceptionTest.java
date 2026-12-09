package net.unit8.raoh.gsh;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InvalidObjectException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DomainConstructionGuardExceptionTest {

    private static final String NAME = "com.example.Email";

    @Test
    void aCopyReadBackKeepsTheClassNameAndSaysIt() throws Exception {
        var copy = (DomainConstructionGuardException) read(written(new DomainConstructionGuardException(NAME)));

        assertEquals(NAME, copy.getClassName());
        assertEquals(new DomainConstructionGuardException(NAME).getMessage(), copy.getMessage());
    }

    @Test
    void aStreamWithoutTheClassNameIsRefused() throws Exception {
        byte[] bytes = written(new DomainConstructionGuardException(NAME));
        // The name as a stream writes a new string: its tag, its length, its text.
        var name = new ByteArrayOutputStream();
        name.write(0x74);
        name.write(0);
        name.write(NAME.length());
        name.writeBytes(NAME.getBytes(StandardCharsets.UTF_8));

        byte[] missing = replaced(bytes, name.toByteArray(), new byte[] {0x70});
        assertEquals("a guarded construction's class name is missing",
                assertThrows(InvalidObjectException.class, () -> read(missing)).getMessage());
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

package net.unit8.raoh;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static net.unit8.raoh.decode.map.MapDecoders.*;
import static net.unit8.raoh.decode.ObjectDecoders.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ResultToStringTest {

    @Test
    void okToString() {
        Result<String> result = Result.ok("hello");
        assertEquals("Ok[hello]", result.toString());
    }

    @Test
    void okToStringNull() {
        Result<String> result = Result.ok(null);
        assertEquals("Ok[null]", result.toString());
    }

    @Test
    void errToStringRootPath() {
        Result<String> result = string().decode(null, Path.ROOT);
        assertEquals("Err[(root): is required]", result.toString());
    }

    @Test
    void errToStringFieldPath() {
        Result<String> result = field("name", string()).decode(Map.of("name", 42), Path.ROOT);
        assertEquals("Err[/name: expected string]", result.toString());
    }

    @Test
    void issuesErrAndGetOrThrowWriteALineForEachIssueThatNoInputCanSplit() {
        var issues = new Issues(List.of(
                Issue.of(Path.of("a\nb\\c\u007f "), "x", "m\n/b: forged", Map.of()),
                Issue.of(Path.ROOT, "y", "n", Map.of())));
        Result<?> result = Result.err(issues);
        String lines = "/a\\nb\\\\c\\u{7f}\\u{2028}: m\\n/b: forged\n(root): n";

        assertEquals(lines, issues.toString());
        assertEquals("Err[" + lines + "]", result.toString());
        assertEquals("Decode failed:\n" + lines,
                assertThrows(IllegalStateException.class, result::getOrThrow).getMessage());
    }
}

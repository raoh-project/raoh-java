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
    void issuesErrAndGetOrThrowWriteALineForEachIssueThatNoInputCanSplitOrReorder() {
        String escaped = "\n\\\u0000\t\r\u001b\u007f\u0085\u009b\u2028\u2029\u061c\u202e\uD83D\uDE00";
        String written = "\\n\\\\\\u{0}\\t\\r\\u{1b}\\u{7f}\\u{85}\\u{9b}\\u{2028}\\u{2029}\\u{61c}"
                + "\\u{202e}\uD83D\uDE00";
        var issues = new Issues(List.of(
                Issue.of(Path.of("a: " + escaped), "x", "m: " + escaped, Map.of()),
                Issue.of(Path.of(""), "y", "e", Map.of()),
                Issue.of(Path.ROOT, "z", "n", Map.of())));
        Result<?> result = Result.err(issues);
        // A colon in a path is escaped, so the first colon of a line ends the path.
        String lines = "/a\\u{3a} " + written + ": m: " + written + "\n/: e\n(root): n";

        assertEquals(lines, issues.toString());
        assertEquals("Err[" + lines + "]", result.toString());
        assertEquals("Decode failed:\n" + lines,
                assertThrows(IllegalStateException.class, result::getOrThrow).getMessage());
    }
}

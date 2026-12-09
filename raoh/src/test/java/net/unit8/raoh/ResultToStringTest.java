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
    void issuesErrAndGetOrThrowWriteALineForEachIssueAsTheSpecificationWritesIt() {
        // Every character the specification's table escapes, as the table writes it.
        var held = new StringBuilder("\\");
        var written = new StringBuilder("\\\\");
        int[][] escapedRanges = {
            {0x0000, 0x001F}, {0x007F, 0x009F}, {0x061C, 0x061C}, {0x200E, 0x200F},
            {0x2028, 0x202E}, {0x2066, 0x2069}};
        for (int[] range : escapedRanges) {
            for (int c = range[0]; c <= range[1]; c++) {
                held.appendCodePoint(c);
                written.append(switch (c) {
                    case '\t' -> "\\t";
                    case '\n' -> "\\n";
                    case '\r' -> "\\r";
                    default -> "\\u{" + Integer.toHexString(c) + "}";
                });
            }
        }
        // The characters just outside each range, and one outside the BMP, are written as they are.
        var kept = new StringBuilder();
        for (int c : new int[] {0x0020, 0x007E, 0x00A0, 0x061B, 0x061D, 0x200D, 0x2010, 0x2027,
                0x202F, 0x2065, 0x206A, 0x1F600}) {
            kept.appendCodePoint(c);
        }
        String name = "a: " + held + kept;
        String message = "m: " + held + kept;
        var issues = new Issues(List.of(
                Issue.of(Path.of(name), "x", message, Map.of()),
                Issue.of(Path.of(""), "y", "e", Map.of()),
                Issue.of(Path.ROOT, "z", "n", Map.of())));
        Result<?> result = Result.err(issues);
        // A colon in a path is escaped, so the first colon of a line ends the path; U+007E is the
        // JSON Pointer's ~0.
        String lines = "/a\\u{3a} " + written + kept.toString().replace("~", "~0")
                + ": m: " + written + kept + "\n/: e\n(root): n";

        assertEquals(lines, issues.toString());
        assertEquals("Err[" + lines + "]", result.toString());
        assertEquals("Decode failed:\n" + lines,
                assertThrows(IllegalStateException.class, result::getOrThrow).getMessage());
        // Writing the line leaves the issue as it was.
        assertEquals(message, issues.asList().get(0).message());
        assertEquals(List.of(name), issues.asList().get(0).path().segments());
    }
}

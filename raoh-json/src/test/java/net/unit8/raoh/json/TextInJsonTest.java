package net.unit8.raoh.json;

import net.unit8.raoh.Err;
import net.unit8.raoh.ErrorCodes;
import net.unit8.raoh.Issue;
import net.unit8.raoh.Path;
import net.unit8.raoh.Result;
import org.junit.jupiter.api.Test;
import tools.jackson.core.exc.StreamReadException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.StringNode;

import java.util.Set;

import static net.unit8.raoh.json.JsonDecoders.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Strings and member names that hold half a surrogate pair: JSON can write one as an escape, and
 * none is text, so none reaches a decoded value, a path or an issue as it is.
 */
class TextInJsonTest {

    private static Issue only(Result<?> result) {
        var issues = assertInstanceOf(Err.class, result).issues().asList();
        assertEquals(1, issues.size(), issues.toString());
        return issues.getFirst();
    }

    @Test
    void theReaderRefusesAStringOrAMemberNameThatIsNoText() {
        assertThrows(StreamReadException.class, () -> readTree("\"\\ud800\""));
        assertThrows(StreamReadException.class, () -> readTree("[\"a\\udc00b\"]"));
        assertThrows(StreamReadException.class, () -> readTree("{\"\\ud83d\":1}"));
        assertEquals("\uD83D\uDE00", readTree("\"\\ud83d\\ude00\"").asString());
    }

    @Test
    void aStringNodeThatIsNoTextIsNoString() {
        var issue = only(string().decode(StringNode.valueOf("\uD800"), Path.ROOT));
        assertEquals(ErrorCodes.TYPE_MISMATCH, issue.code());
        assertEquals("String with an unpaired surrogate", issue.meta().get("actual"));
    }

    @Test
    void anObjectWithAMemberNameThatIsNoTextIsNoObjectToMapOrStrict() {
        JsonNode node = JsonNodeFactory.instance.objectNode().put("a", 1).put("b\uDC00", 2);

        var mapped = only(map(int_()).decode(node, Path.ROOT));
        assertEquals(ErrorCodes.TYPE_MISMATCH, mapped.code());
        assertEquals(Path.ROOT, mapped.path());

        var strict = only(strict((in, path) -> Result.ok(in), Set.of("a")).decode(node, Path.ROOT));
        assertEquals(ErrorCodes.TYPE_MISMATCH, strict.code());
        assertEquals(Path.ROOT, strict.path());
        assertEquals("String with an unpaired surrogate", strict.meta().get("actual"));
    }
}

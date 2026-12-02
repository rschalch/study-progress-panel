package study.progresspanel.data;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MiniJsonTest {
    @Test
    void parsesNestedValues() {
        Object data = MiniJson.parse("{\"a\": [1, 2.5, \"x\\n\\u00e9\", true, null], \"b\": {}}");
        Map<?, ?> map = (Map<?, ?>) data;
        assertEquals(java.util.Arrays.asList(1.0, 2.5, "x\n\u00e9", true, null), map.get("a"));
        assertEquals(Map.of(), map.get("b"));
    }

    @Test
    void rejectsBadInput() {
        for (String bad : new String[]{"{not json", "[1, 2", "{\"a\": }", "[1] x", ""}) {
            assertThrows(IllegalArgumentException.class, () -> MiniJson.parse(bad), bad);
        }
    }

    @Test
    void quoteEscapes() {
        assertEquals("\"a\\\"b\\\\c\\n\"", MiniJson.quote("a\"b\\c\n"));
    }
}

package net.ledok.attributes_ld.lang;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Kev's attribute panel runs the {@code description.*} lines through {@code I18n.get}, i.e. {@code String.format}:
 * a bare % ("100 = +100%") made it show "Format error" (fixed in 1.2.5 with %%).
 * It also draws the description as one line without wrapping: the long 1.2.4 weapon texts ran off a 1920x1080
 * screen, so 1.2.6 keeps every description at most {@link #MAX_DESCRIPTION} characters as shown.
 */
class LangFormatTest {
    static final int MAX_DESCRIPTION = 80;

    @Test
    void descriptionsAreValidFormatStrings() throws Exception {
        for (String lang : new String[] {"en_us", "uk_ua"}) {
            JsonObject json;
            try (var in = getClass().getResourceAsStream("/assets/attributes_ld/lang/" + lang + ".json")) {
                assertNotNull(in, lang);
                json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            }
            List<String> bad = new ArrayList<>();
            List<String> tooLong = new ArrayList<>();
            int checked = 0;
            for (Map.Entry<String, com.google.gson.JsonElement> e : json.entrySet()) {
                if (!e.getKey().startsWith("description.")) {
                    continue;
                }
                checked++;
                try {
                    String shown = String.format(e.getValue().getAsString());
                    if (shown.length() > MAX_DESCRIPTION) {
                        tooLong.add(e.getKey() + " (" + shown.length() + ")");
                    }
                } catch (java.util.IllegalFormatException ex) {
                    bad.add(e.getKey());
                }
            }
            assertTrue(checked > 50, lang + ": only " + checked + " descriptions");
            assertEquals(List.of(), bad, lang);
            assertEquals(List.of(), tooLong, lang + ": longer than " + MAX_DESCRIPTION);
        }
    }

    @Test
    void percentShowsAsOneSign() {
        assertEquals("(100 = +100%).", String.format("(100 = +100%%)."));
    }
}

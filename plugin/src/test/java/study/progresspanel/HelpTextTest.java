package study.progresspanel;

import org.junit.jupiter.api.Test;
import study.progresspanel.data.Contract;

import static org.junit.jupiter.api.Assertions.assertTrue;

class HelpTextTest {
    @Test
    void helpMentionsEveryFieldAliasButtonAndCategory() {
        String html = HelpText.html();
        for (Contract.Field field : Contract.FIELDS.values()) {
            assertTrue(html.contains(field.name()), field.name());
            for (String alias : field.aliases()) {
                assertTrue(html.contains(alias), alias);
            }
        }
        for (String category : Contract.CATEGORIES) {
            assertTrue(html.contains(category.replace("right_with_note", "right+note")) || html.contains(category), category);
        }
        for (String button : new String[]{"Choose folder...", "Subject map...", "Clear map", "Level rules...", "Default rules", "Reload", "Help"}) {
            assertTrue(html.contains(button), button);
        }
        for (java.util.List<String> words : Contract.resultWords().values()) {
            for (String word : words) {
                assertTrue(html.contains(word), word);
            }
        }
        for (String tier : study.progresspanel.data.LevelModel.TIERS) {
            assertTrue(html.contains(tier), tier);
        }
        for (String name : study.progresspanel.data.LevelModel.NAMES.values()) {
            assertTrue(html.contains(name), name);
        }
        assertTrue(HelpText.GUIDE_URL.startsWith("https://"));
    }
}

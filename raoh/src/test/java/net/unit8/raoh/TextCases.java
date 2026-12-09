package net.unit8.raoh;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Texts for a test that holds a reader to an oracle, chosen by what the reader tells apart rather
 * than drawn in bulk: every way of putting together the parts a grammar has, and every text one
 * edit away from one, where a text the grammar accepts turns into one it refuses.
 */
public final class TextCases {

    private TextCases() {
    }

    /**
     * Every text made by taking one choice from each part, in order.
     *
     * @param parts the choices for each part
     * @return the texts, one for each way of choosing
     */
    @SafeVarargs
    public static List<String> product(List<String>... parts) {
        List<String> texts = List.of("");
        for (List<String> choices : parts) {
            var longer = new ArrayList<String>(texts.size() * choices.size());
            for (String text : texts) {
                for (String choice : choices) {
                    longer.add(text + choice);
                }
            }
            texts = longer;
        }
        return texts;
    }

    /**
     * Every text one edit away from {@code text}: a character taken out, replaced by one of
     * {@code alphabet}, or one of {@code alphabet} put before a character or at the end.
     *
     * @param text     the text
     * @param alphabet the characters an edit puts in
     * @return the texts, without repeats
     */
    public static Set<String> oneEditAway(String text, String alphabet) {
        var edits = new LinkedHashSet<String>();
        for (int at = 0; at <= text.length(); at++) {
            String before = text.substring(0, at);
            if (at < text.length()) {
                edits.add(before + text.substring(at + 1));
            }
            for (int c = 0; c < alphabet.length(); c++) {
                String put = alphabet.substring(c, c + 1);
                edits.add(before + put + text.substring(at));
                if (at < text.length()) {
                    edits.add(before + put + text.substring(at + 1));
                }
            }
        }
        return edits;
    }
}

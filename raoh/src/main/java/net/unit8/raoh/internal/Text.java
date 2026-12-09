package net.unit8.raoh.internal;

import net.unit8.notation199x.ScalarValues;
import org.jspecify.annotations.Nullable;

import java.util.Collection;

/**
 * Text as the Raoh Specification defines a string: a sequence of Unicode scalar values.
 *
 * <p>A Java {@link String} is a sequence of UTF-16 code units and can hold half a surrogate pair,
 * which is no scalar value. So a {@code String} is a string of the model only where it holds no
 * such half, and everything an issue says has to be one: its code, message key, message, path and
 * metadata. Where a string comes from decides what is done with one that is not text, and this
 * class is the one place that asks:
 *
 * <ul>
 *   <li>an input that is not text is no string of the input model, and a decoder refuses it as it
 *       does any other value it does not read;</li>
 *   <li>a key of an input map that is not text is no member name, and the map is no object of the
 *       model; it is never put into a path;</li>
 *   <li>what a caller configures (a field name, a symbol, a message, an issue they build) is refused
 *       with an {@link IllegalArgumentException} where it is given, through {@link #require}.</li>
 * </ul>
 *
 * <p>A string that is not text is never written with U+FFFD in place of its halves: two different
 * strings would then read as one.
 *
 * <p>Not part of Raoh's API. It is public only so that Raoh's other packages can use it, and it
 * may change or go in any release.
 */
public final class Text {

    /** How a decoder names, as the {@code actual} of a type mismatch, a string that is not text. */
    public static final String NOT_TEXT = "String with an unpaired surrogate";

    private Text() {}

    /**
     * Whether {@code s} is a sequence of Unicode scalar values.
     *
     * @param s the string
     * @return {@code true} if it holds no half of a surrogate pair
     */
    public static boolean is(String s) {
        return ScalarValues.halfAPairAt(s) < 0;
    }

    /**
     * Returns {@code s}, refusing it where it is not text.
     *
     * @param s    the string a caller gave
     * @param what what the string is, for the exception's message
     * @return {@code s}
     * @throws IllegalArgumentException if {@code s} holds half a surrogate pair
     */
    public static String require(String s, String what) {
        int at = ScalarValues.halfAPairAt(s);
        if (at >= 0) {
            throw new IllegalArgumentException(
                    what + " holds half a surrogate pair at index " + at + ", and is no text");
        }
        return s;
    }

    /**
     * Returns {@code strings}, refusing them where one is not text.
     *
     * @param <C>     the collection's type
     * @param strings the strings a caller gave
     * @param what    what each string is, for the exception's message
     * @return {@code strings}
     * @throws IllegalArgumentException if one of them holds half a surrogate pair
     */
    public static <C extends Collection<String>> C requireEach(C strings, String what) {
        for (String s : strings) {
            require(s, what);
        }
        return strings;
    }

    /**
     * Returns {@code s} written for a line of a log, as the Raoh Specification's "Issues in a log"
     * writes a message: a backslash as two, a tab, line feed or carriage return as {@code \t},
     * {@code \n} or {@code \r}, and any other control character (U+0000 to U+001F, U+007F to
     * U+009F), a line or paragraph separator (U+2028, U+2029) or a character that sets the
     * bidirectional order without being seen (U+061C, U+200E, U+200F, U+202A to U+202E, U+2066 to
     * U+2069) as {@code \}{@code u{…}} with its code point in lowercase hexadecimal. Text from the
     * input cannot make one line read as two, and the text is read back from what is written
     * exactly. This keeps the characters a program reads, not what a viewer shows: right-to-left
     * letters are still ordered by their own direction.
     *
     * @param s the string
     * @return the string as a log line writes it
     */
    public static String forLog(String s) {
        return forLog(s, false);
    }

    /**
     * Returns the JSON Pointer {@code pointer} written for a line of a log, as {@link #forLog}
     * writes text and with a colon as {@code \}{@code u{3a}} too: the first colon of a line that
     * starts with a path ends the path.
     *
     * @param pointer the JSON Pointer
     * @return the pointer as a log line writes it
     */
    public static String pointerForLog(String pointer) {
        return forLog(pointer, true);
    }

    private static String forLog(String s, boolean pointer) {
        var out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\' -> out.append("\\\\");
                case '\t' -> out.append("\\t");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                default -> {
                    // Every character escaped here is one UTF-16 unit, so a surrogate is copied
                    // as it is.
                    if (Character.isISOControl(c) || isSeparatorOrBidiControl(c)
                            || pointer && c == ':') {
                        out.append("\\u{").append(Integer.toHexString(c)).append('}');
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.toString();
    }

    private static boolean isSeparatorOrBidiControl(char c) {
        // Numbers, not character literals: javac reads a Unicode escape as the character itself.
        return c == 0x2028 || c == 0x2029 || c == 0x061C || c == 0x200E || c == 0x200F
                || c >= 0x202A && c <= 0x202E || c >= 0x2066 && c <= 0x2069;
    }

    /**
     * What a key of an input map is, where it is no member name of the input model, and
     * {@code null} where it is one.
     *
     * <p>A member name is a {@code String} that is text. Anything else is named by its class, as
     * the {@code actual} of a type mismatch names an input; a {@code String} that is not text is
     * named {@link #NOT_TEXT}.
     *
     * @param key a key of an input map
     * @return what the key is, or {@code null} if it is a member name
     */
    public static @Nullable String notAName(@Nullable Object key) {
        if (key instanceof String s) {
            return is(s) ? null : NOT_TEXT;
        }
        return key == null ? "null" : classNameOf(key);
    }

    /**
     * The simple name of the class of {@code value}, as the {@code actual} of a type mismatch
     * names an input of a type no decoder reads.
     *
     * <p>The name is the program's: it is used only where it is text and not empty, and otherwise
     * the value is named {@code Object}.
     *
     * @param value the value
     * @return the name of its class
     */
    public static String classNameOf(Object value) {
        return nameOf(value.getClass());
    }

    /**
     * The simple name of {@code type}, as {@link #classNameOf(Object)} gives it.
     *
     * @param type the class
     * @return its name
     */
    public static String nameOf(Class<?> type) {
        String name = type.getSimpleName();
        return !name.isEmpty() && is(name) ? name : "Object";
    }
}

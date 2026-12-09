package net.unit8.raoh.internal;

import net.unit8.raoh.TextCases;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

class DecimalConversionTest {

    /** The form toDecimal() accepted before DecimalConversion, as the regular expression it was. */
    private static final Pattern FORM = Pattern.compile(
            "[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?");

    private static final List<String> SIGNS = List.of("", "+", "-");

    /** Coefficients of each shape: digits on one side of the point or both, and zeros. */
    private static final List<String> SHAPES = List.of("0", "7", "12.5", "5.", ".5", "000.000");

    /**
     * A coefficient of each shape, and one built each other way: a BigInteger read whole, and
     * one read in parts. The sign and the exponent are read alike whichever way it is built.
     */
    private static final List<String> BUILT = concat(SHAPES, List.of("9".repeat(19), digits(1025)));

    /**
     * Coefficients on both sides of each length where the way it is built changes: 18 and 19
     * digits, where a long stops holding them, leading zeros counted; 1024 and 1025, where the
     * digits start to be read in parts; 2048, 2049 and 4097, where a part is split again. Runs of
     * zeros put zeros at the head of every low part, and make every low part zero.
     */
    private static final List<String> LENGTHS = List.of(
            "9".repeat(18), "9".repeat(19), "0".repeat(18), "0".repeat(18) + "1", "99999999.9999999999",
            ".9999999999999999999", digits(1024), digits(1025), digits(2048), digits(2049), digits(4097),
            "1" + "0".repeat(2047) + "1", "1" + "0".repeat(4095) + "1", "1" + "0".repeat(4096),
            digits(1500) + "." + digits(600));

    /** Exponents of each shape, and ones that put the scale at and past the ends of the int range. */
    private static final List<String> EXPONENTS = List.of(
            "", "e0", "E+3", "e-4", "e0007", "e2147483647", "E-2147483647", "e-2147483648", "e2147483649");

    /** {@code new BigDecimal(text)} where the form holds, or null where it throws. */
    private static BigDecimal expected(String text) {
        if (!FORM.matcher(text).matches()) {
            return null;
        }
        try {
            return new BigDecimal(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * The value, scale included, is the one {@code new BigDecimal(String)} gives, for text of every
     * shape the form has: each sign and exponent with a coefficient built each way, and each
     * length where the way changes.
     */
    @Test
    void readsWhatBigDecimalReads() {
        var wrong = new ArrayList<String>();
        for (String text : concat(TextCases.product(SIGNS, BUILT, EXPONENTS), LENGTHS)) {
            check(wrong, text);
        }
        assertEquals(List.of(), wrong);
    }

    /** Text outside the form is refused exactly where the regular expression refused it. */
    @Test
    void refusesWhatTheFormRefuses() {
        var wrong = new ArrayList<String>();
        // One edit away from text in the form is where text leaves it.
        for (String text : TextCases.product(SIGNS, SHAPES, List.of("", "e3", "E-4"))) {
            for (String edited : TextCases.oneEditAway(text, "01+-.eE x١")) {
                check(wrong, edited);
            }
        }
        for (var text : List.of("", "+", "-", ".", "+.", "e3", ".e3", "1e", "1e+", "1..2", "1.2.3",
                "١٢", "1 ", " 1", "NaN", "Infinity", "0x10", "1_000")) {
            check(wrong, text);
        }
        assertEquals(List.of(), wrong);
    }

    /** A value conversion: the sign of a zero is not a BigDecimal's to keep. */
    @Test
    void aNegativeZeroGivesTheValueZero() {
        assertEquals(new BigDecimal("0"), DecimalConversion.toBigDecimal("-0"));
        assertEquals(new BigDecimal("0.0"), DecimalConversion.toBigDecimal("-0.0"));
        assertEquals(new BigDecimal("0E+7"), DecimalConversion.toBigDecimal("-0.000e10"));
    }

    @Test
    void anExponentThatPutsTheScaleOutsideTheIntRangeGivesNothing() {
        assertNull(DecimalConversion.toBigDecimal("1e2147483649"));
        assertNull(DecimalConversion.toBigDecimal("1e-2147483648"));
        assertNull(DecimalConversion.toBigDecimal("1.5e-2147483647"));
        assertNull(DecimalConversion.toBigDecimal("1e99999999999999999999"));
        // The int range takes both of its ends as a scale, Integer.MIN_VALUE included.
        assertEquals(new BigDecimal("1e2147483648"), DecimalConversion.toBigDecimal("1e2147483648"));
        assertEquals(new BigDecimal("1e-2147483647"), DecimalConversion.toBigDecimal("1e-2147483647"));
        assertEquals(new BigDecimal("0.1e2147483649"), DecimalConversion.toBigDecimal("0.1e2147483649"));
    }

    /**
     * Not a performance contract: a bound only the quadratic reading it replaced fails. Half a
     * million digits take that reading, {@code new BigDecimal(String)}, over four seconds, and
     * this one about sixty milliseconds.
     */
    @Test
    void halfAMillionDigitsAreNotReadInQuadraticTime() {
        var text = digits(500_000);
        var read = assertTimeoutPreemptively(Duration.ofSeconds(1), () -> DecimalConversion.toBigDecimal(text));
        assertEquals(500_000, read.precision(), "every digit is held");
        assertEquals(0, read.scale());
    }

    private static void check(List<String> wrong, String text) {
        var expected = expected(text);
        var actual = DecimalConversion.toBigDecimal(text);
        // equals, not compareTo: the scale is part of the value.
        if (expected == null ? actual != null : !expected.equals(actual)) {
            wrong.add('"' + (text.length() > 60 ? text.substring(0, 60) + "…" : text) + "\": expected "
                    + expected + ", read " + actual);
        }
    }

    /** {@code count} digits, every one of them used, with no zero at the head. */
    private static String digits(int count) {
        return "1234567890".repeat(count / 10 + 1).substring(0, count);
    }

    private static List<String> concat(List<String> first, List<String> second) {
        var all = new ArrayList<>(first);
        all.addAll(second);
        return all;
    }
}

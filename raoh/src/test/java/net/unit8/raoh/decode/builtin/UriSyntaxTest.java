package net.unit8.raoh.decode.builtin;

import net.unit8.raoh.TextCases;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks {@link UriSyntax} and {@link IpSyntax} over the texts their grammars tell apart and every
 * text one edit away from those (issue #144).
 *
 * <p>The JDK is not the oracle for what is accepted. {@link java.net.URI} is the oracle for what is
 * representable, in both directions: among the texts the grammar accepts, those marked
 * representable must build a {@code URI} whose text is unchanged, and those marked otherwise must
 * be refused by it. So the URIs {@code uri()} refuses only because of {@code java.net.URI} are
 * exactly those it cannot hold, and the list in the Javadoc cannot drift wider. The IPv6 rule is
 * compared with a regular expression transcribed from the RFC 3986 ABNF, which shares no code with
 * the scanner.
 */
class UriSyntaxTest {

    /**
     * IPv6 addresses of every structure the scanner tells apart: each number of groups up to one
     * more than an address holds, without {@code ::} and with it at each place, each ending in a
     * group or in an IPv4 address.
     */
    private static final List<String> IPV6_SHAPES = ipv6Shapes();

    /** Addresses holding the values a group or an octet is told apart by, at their edges. */
    private static final List<String> IPV6_EDGES = List.of(
            "ffff:FFFF:0:1:2:3:4:5", "1::ffff", "::", "1::", "::1.2.3.4", "1:2:3:4:5:6:255.255.255.0",
            "::ffff:0.0.0.0", "1:2::9.99.199.249");

    @Test
    void anAcceptedUriIsMarkedRepresentableExactlyWhenJavaNetUriHoldsIt() {
        var failures = new ArrayList<String>();
        // Every kind of host with a port that does or does not fit an int: java.net.URI reads an
        // authority with an oversized port as registry-based, which a bracketed host cannot be.
        var texts = new ArrayList<>(TextCases.product(List.of("http://", "a://u@"),
                List.of("", "h", "my_host", "example.com", "1.2.3.4", "[::1]", "[v1.x]"),
                List.of("", ":", ":0", ":2147483647", ":2147483648", ":99999999999"),
                List.of("", "/", "/p", "?q", "#f")));
        texts.addAll(List.of("a:", "a:#f", "a:?q", "a:p", "http:", "http:#f", "a://", "a://#f", "a://?q", "http://"));
        // One edit away from a text with every part, in each kind of authority, is where a
        // character java.net.URI reads otherwise lands in each part.
        for (var text : List.of("a:p?q#f", "a:/p", "a://u@h:1/p?q#f", "a://u%1F@h/p%1F?q%1F#f%1F",
                "a://h!'_-.F/", "a://[v1.x]:1/p", "a://[::1]:1/p")) {
            texts.addAll(TextCases.oneEditAway(text, "a:/?#[]@%1v.F-!'_"));
        }
        // Each IPv6 structure as a host, with and without a user and a port.
        for (var address : IPV6_SHAPES) {
            if (IpSyntax.isIpv6(address)) {
                texts.addAll(List.of("http://[" + address + "]/", "a://u@[" + address + "]:",
                        "a://[" + address + "]:2147483647", "a://[" + address + "]:2147483648"));
            }
        }
        for (var text : texts) {
            checkRepresentable(failures, text);
        }
        assertTrue(failures.isEmpty(), () -> String.join("\n", failures.subList(0, Math.min(20, failures.size()))));
    }

    @Test
    void ipv6MatchesTheRfc3986Abnf() {
        var h16 = "[0-9A-Fa-f]{1,4}";
        var decOctet = "(?:25[0-5]|2[0-4][0-9]|1[0-9]{2}|[1-9][0-9]|[0-9])";
        var ipv4 = decOctet + "\\." + decOctet + "\\." + decOctet + "\\." + decOctet;
        var ls32 = "(?:" + h16 + ":" + h16 + "|" + ipv4 + ")";
        // IPv6address, RFC 3986 section 3.2.2, one alternative per line of the ABNF.
        var abnf = Pattern.compile(String.join("|",
                groups(h16, 6) + ls32,
                "::" + groups(h16, 5) + ls32,
                upTo(h16, 0) + "::" + groups(h16, 4) + ls32,
                upTo(h16, 1) + "::" + groups(h16, 3) + ls32,
                upTo(h16, 2) + "::" + groups(h16, 2) + ls32,
                upTo(h16, 3) + "::" + h16 + ":" + ls32,
                upTo(h16, 4) + "::" + ls32,
                upTo(h16, 5) + "::" + h16,
                upTo(h16, 6) + "::"));
        var texts = new ArrayList<>(IPV6_SHAPES);
        // One edit away from an address with a value at each edge: a fifth hex digit, a 256, a
        // leading zero, a character outside the alphabet, a colon too many or too few.
        for (var address : IPV6_EDGES) {
            texts.addAll(TextCases.oneEditAway(address, "0:.1256fFg"));
        }
        var mismatches = new ArrayList<String>();
        int accepted = 0;
        for (var text : texts) {
            boolean expected = abnf.matcher(text).matches();
            if (expected) {
                accepted++;
            }
            if (IpSyntax.isIpv6(text) != expected) {
                mismatches.add(text + " expected " + expected);
            }
        }
        assertTrue(mismatches.isEmpty(), () -> String.join("\n", mismatches.subList(0, Math.min(20, mismatches.size()))));
        assertTrue(accepted > 0 && accepted < texts.size(), "the texts reach addresses accepted and refused");
    }

    @Test
    void ipv6FirstGroupReadsTheLeadingGroup() {
        assertEquals(0xfe80, IpSyntax.ipv6FirstGroup("fe80::1"));
        assertEquals(0xFF02, IpSyntax.ipv6FirstGroup("FF02::1"));
        assertEquals(0, IpSyntax.ipv6FirstGroup("::1"));
        assertEquals(1, IpSyntax.ipv6FirstGroup("1:2:3:4:5:6:1.2.3.4"));
    }

    private static void checkRepresentable(List<String> failures, String text) {
        var parsed = UriSyntax.parse(text);
        if (parsed == null) {
            return;
        }
        boolean representable = parsed.representableAsJavaUri();
        try {
            var uri = new URI(text);
            if (!representable) {
                failures.add(text + " is marked unrepresentable, but java.net.URI holds it");
            } else if (!uri.toString().equals(text)) {
                failures.add(text + " -> " + uri);
            }
        } catch (URISyntaxException e) {
            if (representable) {
                failures.add(text + " -> " + e.getMessage());
            }
        }
    }

    private static List<String> ipv6Shapes() {
        var shapes = new ArrayList<String>();
        for (int before = 0; before <= 9; before++) {
            String left = String.join(":", Collections.nCopies(before, "1"));
            shapes.add(left);
            for (int after = 0; before + after <= 9; after++) {
                shapes.add(left + "::" + String.join(":", Collections.nCopies(after, "1")));
            }
        }
        var withIpv4 = new ArrayList<String>();
        for (var shape : shapes) {
            if (shape.endsWith("1")) {
                withIpv4.add(shape.substring(0, shape.length() - 1) + "1.2.3.4");
            }
        }
        shapes.addAll(withIpv4);
        return List.copyOf(shapes);
    }

    private static String groups(String h16, int count) {
        return "(?:" + h16 + ":){" + count + "}";
    }

    private static String upTo(String h16, int colons) {
        return "(?:(?:" + h16 + ":){0," + colons + "}" + h16 + ")?";
    }
}

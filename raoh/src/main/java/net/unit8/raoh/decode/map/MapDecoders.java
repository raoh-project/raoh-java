package net.unit8.raoh.decode.map;

import net.unit8.raoh.decode.Decoder;
import net.unit8.raoh.decode.Decoders;
import net.unit8.raoh.decode.InputFields;
import net.unit8.raoh.decode.combinator.CombinePart;
import net.unit8.raoh.decode.ObjectDecoders;
import net.unit8.raoh.ErrorCodes;
import net.unit8.raoh.MessageKeys;
import net.unit8.raoh.Path;
import net.unit8.raoh.Presence;
import net.unit8.raoh.Result;
import net.unit8.raoh.decode.combinator.*;
import net.unit8.raoh.internal.Text;

import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Boundary factory for {@code Map<String, Object>} input.
 *
 * <p>Usage:
 * <pre>{@code
 * import static net.unit8.raoh.decode.map.MapDecoders.*;
 * import static net.unit8.raoh.decode.ObjectDecoders.*;
 * }</pre>
 *
 * <p>For primitive decoders ({@code string()}, {@code int_()}, etc.) that work on raw
 * {@code Object} values, see {@link net.unit8.raoh.decode.ObjectDecoders}.
 */
public final class MapDecoders {

    private MapDecoders() {}

    /**
     * How to enumerate the keys of a {@code Map} input.
     *
     * <p>Every field factory here hands this to the {@link CombinePart} it builds, so a combiner
     * assembled from them can be made strict. A {@code null} map has no keys.
     */
    public static final InputFields<Map<String, Object>> MAP_FIELDS =
            in -> in == null ? List.of() : List.copyOf(in.keySet());

    // --- field / optionalField / optionalNullableField ---

    /**
     * Creates a required field decoder that extracts a value from a map by key
     * and decodes it with the given decoder.
     *
     * <p>The field path is appended to the current path for error reporting.
     *
     * @param <T>  the decoded value type
     * @param name the field name (map key)
     * @param dec  the decoder for the field value
     * @return a field decoder for {@code Map<String, Object>} input
     */
    public static <T> CombinePart<Map<String, Object>, T> field(String name, Decoder<@Nullable Object, T> dec) {
        return CombinePart.named(name, (in, fieldPath) -> {
            if (in == null) {
                return Result.fail(fieldPath, ErrorCodes.REQUIRED, "is required");
            }
            return dec.decode(in.get(name), fieldPath);
        }, MAP_FIELDS);
    }

    /**
     * Creates an optional field decoder. If the field is absent from the map,
     * the result is {@code Optional.empty()} rather than an error.
     *
     * <p>The returned {@link CombinePart} keeps its field declaration through {@code map},
     * {@code refine}, {@code pipe} and the other component combinators, so {@code strict()} still
     * sees the name after composition. Convert it with {@code asDecoder()} where a plain
     * {@link Decoder} is required, giving up that declaration deliberately.
     *
     * @param <T>  the decoded value type
     * @param name the field name (map key)
     * @param dec  the decoder for the field value when present
     * @return a decoder that produces {@code Optional<T>}
     */
    public static <T> CombinePart<Map<String, Object>, Optional<T>> optionalField(String name, Decoder<@Nullable Object, T> dec) {
        return CombinePart.named(name, (in, fieldPath) -> {
            if (in == null || !in.containsKey(name)) {
                return Result.ok(Optional.empty());
            }
            return dec.decode(in.get(name), fieldPath).map(Optional::of);
        }, MAP_FIELDS);
    }

    /**
     * Adapts a {@code Decoder<Map<String, Object>, T>} for use as a field value decoder.
     *
     * <p><strong>Why this is needed</strong></p>
     * <p>{@link #field} and {@link net.unit8.raoh.decode.ObjectDecoders#list(Decoder) ObjectDecoders.list} accept a {@code Decoder<@Nullable Object, T>} for the value,
     * because field values arrive as raw {@code Object} from the enclosing map.
     * But a decoder built with {@link #combine} + {@link #field} internally produces a
     * {@code Decoder<Map<String, Object>, T>} — there is a type gap between {@code Object}
     * and {@code Map<String, Object>} that {@code nested()} bridges.
     *
     * <p>Returns {@code required} if the value is {@code null}, and {@code type_mismatch} at the
     * value's path if it is not a {@link Map} or any of its keys is not a non-null {@link String}.
     * All keys are checked before {@code dec} runs.
     *
     * <p><strong>Usage example</strong></p>
     * <pre>{@code
     * // Address decoder expects Map<String, Object> as its input
     * Decoder<Map<String, Object>, Address> addressDecoder = combine(
     *     field("zip",  string().minLength(3)),
     *     field("city", string())
     * ).map(Address::new);
     *
     * // nested() lets you embed it inside an outer field() call
     * Decoder<Map<String, Object>, User> userDecoder = combine(
     *     field("name",    string()),
     *     field("address", nested(addressDecoder))  // ← nested() required here
     * ).map(User::new);
     * }</pre>
     *
     * <p>Without {@code nested()}, the compiler rejects the second {@code field()} call because
     * {@code addressDecoder} has type {@code Decoder<Map<String,Object>, Address>} but
     * {@code field()} requires {@code Decoder<@Nullable Object, Address>}.
     *
     * <p><strong>Note:</strong> {@code net.unit8.raoh.json.JsonDecoders} does not need a
     * {@code nested()} equivalent because all decoders there share the same input type
     * ({@code tools.jackson.databind.JsonNode}).
     *
     * @param <T> the decoded output type
     * @param dec the inner decoder that expects a {@code Map<String, Object>}
     * @return a decoder whose input type is {@code Object}, suitable for use with {@link #field}
     */
    @SuppressWarnings("unchecked")
    public static <T> Decoder<@Nullable Object, T> nested(Decoder<Map<String, Object>, T> dec) {
        return (in, path) -> {
            if (in == null) {
                return Result.fail(path, ErrorCodes.REQUIRED, "is required");
            }
            if (!(in instanceof Map<?, ?> rawMap)) {
                return Result.fail(path, ErrorCodes.TYPE_MISMATCH, "expected object",
                        Map.of("expected", "object", "actual", Text.classNameOf(in)));
            }
            // Every key must be a String before the cast; the inner decoder never sees a bad key.
            var keyType = nonStringKeyType(rawMap);
            if (keyType != null) {
                return Result.fail(path, ErrorCodes.TYPE_MISMATCH, MessageKeys.TYPE_MISMATCH_STRING_KEYS,
                        "expected object with string keys, found " + keyType + " key",
                        Map.of("expected", "object with string keys", "actual", keyType));
            }
            return dec.decode((Map<String, Object>) rawMap, path);
        };
    }

    /**
     * Names the type of the first key of {@code map} that is not a {@link String}, or returns
     * {@code null} if every key is one. Every key is checked: a map is a {@code Map<String, ?>} only if all of
     * them are, and the first key says nothing about the rest. A {@code String} key that is not
     * text is no member name either ({@link Text#notAName}), and never reaches a path.
     *
     * <p>{@code ObjectDecoders.map()} applies the same check at the same boundary.
     */
    private static @Nullable String nonStringKeyType(Map<?, ?> map) {
        for (var key : map.keySet()) {
            var notAName = Text.notAName(key);
            if (notAName != null) {
                return notAName;
            }
        }
        return null;
    }

    /**
     * Creates a three-state field decoder that distinguishes between absent, present-null,
     * and present-with-value.
     *
     * <p>Returns {@link Presence.Absent} if the key is missing from the map,
     * {@link Presence.PresentNull} if the key is present with a {@code null} value,
     * and {@link Presence.Present} with the decoded value otherwise.
     * This is useful for PATCH-style updates where the three states have different semantics.
     *
     * <p>The returned {@link CombinePart} keeps its field declaration through {@code map},
     * {@code refine}, {@code pipe} and the other component combinators, so {@code strict()} still
     * sees the name after composition. Convert it with {@code asDecoder()} where a plain
     * {@link Decoder} is required, giving up that declaration deliberately.
     *
     * @param <T>  the decoded value type
     * @param name the field name (map key)
     * @param dec  the decoder for the field value when present and non-null
     * @return a decoder that produces {@link Presence Presence&lt;T&gt;}
     */
    public static <T> CombinePart<Map<String, Object>, Presence<T>> optionalNullableField(String name, Decoder<@Nullable Object, T> dec) {
        return CombinePart.named(name, (in, fieldPath) -> {
            if (in == null || !in.containsKey(name)) {
                return Result.ok(new Presence.Absent<>());
            }
            var value = in.get(name);
            if (value == null) {
                return Result.ok(new Presence.PresentNull<>());
            }
            return dec.decode(value, fieldPath)
                    .map(v -> (Presence<T>) new Presence.Present<>(v));
        }, MAP_FIELDS);
    }

    /**
     * Creates a field decoder that lands directly on a {@code @Nullable T}: a missing key or a
     * present {@code null} value both decode to {@code null}, and any other value is decoded with
     * {@code dec}.
     *
     * <p>This is the {@code @Nullable}-target sibling of {@link #optionalField} (which targets
     * {@link Optional Optional&lt;T&gt;}) and {@link #optionalNullableField} (which targets
     * {@link Presence Presence&lt;T&gt;}). Unlike {@code optionalNullableField}, it does <em>not</em>
     * preserve the absent/present-null distinction — it collapses both to {@code null}. Use it to
     * populate a plain {@code @Nullable} domain field or constructor argument without an intermediate
     * {@code Optional} or {@code Presence}.
     *
     * <p>It is the natural read-back for the encoder-side
     * {@link net.unit8.raoh.encode.MapEncoders#nullableProperty(String, java.util.function.Function, net.unit8.raoh.encode.Encoder)
     * nullableProperty}: bridging by hand with {@code optionalField(name, dec).map(o -> o.orElse(null))}
     * instead fails on a present {@code null}, because {@code optionalField} only treats an absent key
     * as empty and then feeds the {@code null} value to a non-null {@code dec}.
     *
     * <p>The returned {@link CombinePart} keeps its field declaration through {@code map},
     * {@code refine}, {@code pipe} and the other component combinators, so {@code strict()} still
     * sees the name after composition. Convert it with {@code asDecoder()} where a plain
     * {@link Decoder} is required, giving up that declaration deliberately.
     *
     * @param <T>  the decoded value type
     * @param name the field name (map key)
     * @param dec  the decoder for the field value when present and non-null
     * @return a decoder that produces the decoded value, or {@code null} when the key is absent or its
     *         value is {@code null}
     */
    // Returns a Decoder<..., @Nullable T>. NullAway cannot verify the type-parameter nullness of the
    // @Nullable T return, the same honest widening already suppressed in ObjectDecoders.nullable.
    @SuppressWarnings("NullAway")
    public static <T> CombinePart<Map<String, Object>, @Nullable T> nullableField(String name, Decoder<@Nullable Object, T> dec) {
        // A null map is treated as absent (-> null), consistent with optionalField / optionalNullableField;
        // field(...) alone would reject it as a required error. For a non-null map, field handles the rest:
        // an absent key reaches nullable(dec) as a null value, which decodes to null.
        var inner = ObjectDecoders.nullable(dec);
        return CombinePart.named(name,
                (in, fieldPath) -> in == null
                        ? Result.<@Nullable T>ok(null)
                        : inner.decode(in.get(name), fieldPath),
                MAP_FIELDS);
    }

    // --- discriminate ---

    /**
     * Creates a decoder that dispatches to different decoders based on a discriminator field.
     *
     * <p>Extracts the value of the given field as a string, looks up the corresponding
     * decoder in the variants map, and delegates decoding to it.
     *
     * @param <T>       the decoded type
     * @param fieldName the discriminator field name (e.g., {@code "type"})
     * @param variants  a map from discriminator values to decoders
     * @return a discriminating decoder
     */
    public static <T> Decoder<Map<String, Object>, T> discriminate(
            String fieldName,
            Map<String, Decoder<Map<String, Object>, ? extends T>> variants) {
        return Decoders.discriminate(fieldName, field(fieldName, ObjectDecoders.string()).asDecoder(), variants);
    }

    /**
     * Creates a {@link Decoders.Variant} for use with {@link #discriminate(String, Decoders.Variant[])},
     * with the input type pinned to {@code Map<String, Object>}.
     *
     * @param <S>     the value type this variant decodes to
     * @param tag     the discriminator value that selects this variant
     * @param decoder the decoder producing the variant value
     * @return a variant for use with {@link #discriminate(String, Decoders.Variant[])}
     */
    public static <S> Decoders.Variant<Map<String, Object>, S> variant(
            String tag, Decoder<Map<String, Object>, S> decoder) {
        return Decoders.variant(tag, decoder);
    }

    /**
     * Typed, cast-free variant of {@link #discriminate(String, Map)}: dispatches on the string value
     * of the discriminator field. See {@link Decoders#discriminate(String, Decoder, Decoders.Variant[])}.
     *
     * @param <T>       the decoded (supertype) type
     * @param fieldName the discriminator field name (e.g., {@code "type"})
     * @param variants  the variants, each pairing a tag with its decoder
     * @return a discriminating decoder
     * @throws IllegalArgumentException if two variants share the same tag
     */
    @SafeVarargs
    public static <T> Decoder<Map<String, Object>, T> discriminate(
            String fieldName, Decoders.Variant<Map<String, Object>, ? extends T>... variants) {
        return Decoders.discriminate(fieldName, field(fieldName, ObjectDecoders.string()).asDecoder(), variants);
    }

    /**
     * Wraps a decoder to reject maps containing keys not in the given set.
     *
     * @param <T>         the decoded value type
     * @param dec         the inner decoder
     * @param knownFields the set of allowed field names
     * @return a decoder that fails with {@code unknown_field} for unrecognized keys
     */
    public static <T> Decoder<Map<String, Object>, T> strict(Decoder<Map<String, Object>, T> dec, java.util.Set<String> knownFields) {
        return Decoders.strict(dec, knownFields, MAP_FIELDS);
    }

    /**
     * Lifts a decoder that reads the same whole map into a {@code combine} component, for splitting
     * a flat row across several decoders.
     *
     * <p>This is the top-level counterpart of {@link #nested}: {@code nested} adapts a map decoder
     * for use as one field's <em>value</em>, while {@code flat} lets several decoders each read
     * their own fields out of the same flat input — the shape a JOIN query returns.
     *
     * <pre>{@code
     * // SELECT o.order_id, o.customer_name, l.product_id, l.qty FROM orders o JOIN order_lines l ...
     * var rowDec = combine(
     *     flat(headerDec),
     *     flat(lineDec)
     * ).map(Map::entry);
     * }</pre>
     *
     * <p>The decoder is opaque, so the component declares no fields and the combiner cannot be made
     * strict. Use {@link #field} for components whose field names are known.
     *
     * @param <T> the decoded value type
     * @param dec the decoder to read the same map with
     * @return a combine component reading the whole input
     */
    public static <T> CombinePart<Map<String, Object>, T> flat(Decoder<Map<String, Object>, T> dec) {
        return CombinePart.flat(dec);
    }

    // --- Delegate combine to Decoders ---

    /**
     * Combines two decoders so that all fields are decoded in parallel with error accumulation.
     *
     * <p>Overloads for 2–16 decoders are provided. Call {@code .map(MyRecord::new)} on the
     * returned combiner to produce the final {@code Decoder<Map<String, Object>, T>}.
     *
     * @param <A> the first decoded type
     * @param <B> the second decoded type
     * @param da  the first decoder
     * @param db  the second decoder
     * @return a combiner that can be finished with {@code map}
     */
    public static <A, B> Combiner2<Map<String, Object>, A, B> combine(
            CombinePart<Map<String, Object>, A> da, CombinePart<Map<String, Object>, B> db) {
        return Decoders.combine(da, db);
    }

    /** 3-arity variant of {@link #combine}. See that method for details.
     *
     * @param <A> the first decoded type
     * @param <B> the second decoded type
     * @param <C> the third decoded type
     * @param da  the first decoder
     * @param db  the second decoder
     * @param dc  the third decoder
     * @return a combiner that can be finished with {@code map}
     */
    public static <A, B, C> Combiner3<Map<String, Object>, A, B, C> combine(
            CombinePart<Map<String, Object>, A> da, CombinePart<Map<String, Object>, B> db,
            CombinePart<Map<String, Object>, C> dc) {
        return Decoders.combine(da, db, dc);
    }

    /**
     * Combines 4 map-field decoders into an applicative builder.
     *
     * @param <A> the first decoder's output type
     * @param <B> the second decoder's output type
     * @param <C> the third decoder's output type
     * @param <D> the fourth decoder's output type
     * @param da  the first decoder
     * @param db  the second decoder
     * @param dc  the third decoder
     * @param dd  the fourth decoder
     * @return a combiner that can be applied with a function
     * @see #combine
     */
    public static <A, B, C, D> Combiner4<Map<String, Object>, A, B, C, D> combine(
            CombinePart<Map<String, Object>, A> da, CombinePart<Map<String, Object>, B> db,
            CombinePart<Map<String, Object>, C> dc, CombinePart<Map<String, Object>, D> dd) {
        return Decoders.combine(da, db, dc, dd);
    }

    /**
     * Combines 5 map-field decoders into an applicative builder.
     *
     * @param <A> the first decoder's output type
     * @param <B> the second decoder's output type
     * @param <C> the third decoder's output type
     * @param <D> the fourth decoder's output type
     * @param <E> the fifth decoder's output type
     * @param da  the first decoder
     * @param db  the second decoder
     * @param dc  the third decoder
     * @param dd  the fourth decoder
     * @param de  the fifth decoder
     * @return a combiner that can be applied with a function
     * @see #combine
     */
    public static <A, B, C, D, E> Combiner5<Map<String, Object>, A, B, C, D, E> combine(
            CombinePart<Map<String, Object>, A> da, CombinePart<Map<String, Object>, B> db,
            CombinePart<Map<String, Object>, C> dc, CombinePart<Map<String, Object>, D> dd,
            CombinePart<Map<String, Object>, E> de) {
        return Decoders.combine(da, db, dc, dd, de);
    }

    /**
     * Combines 6 map-field decoders into an applicative builder.
     *
     * @param <A> the first decoder's output type
     * @param <B> the second decoder's output type
     * @param <C> the third decoder's output type
     * @param <D> the fourth decoder's output type
     * @param <E> the fifth decoder's output type
     * @param <F> the sixth decoder's output type
     * @param da  the first decoder
     * @param db  the second decoder
     * @param dc  the third decoder
     * @param dd  the fourth decoder
     * @param de  the fifth decoder
     * @param df  the sixth decoder
     * @return a combiner that can be applied with a function
     * @see #combine
     */
    public static <A, B, C, D, E, F> Combiner6<Map<String, Object>, A, B, C, D, E, F> combine(
            CombinePart<Map<String, Object>, A> da, CombinePart<Map<String, Object>, B> db,
            CombinePart<Map<String, Object>, C> dc, CombinePart<Map<String, Object>, D> dd,
            CombinePart<Map<String, Object>, E> de, CombinePart<Map<String, Object>, F> df) {
        return Decoders.combine(da, db, dc, dd, de, df);
    }

    /**
     * Combines 7 map-field decoders into an applicative builder.
     *
     * @param <A> the first decoder's output type
     * @param <B> the second decoder's output type
     * @param <C> the third decoder's output type
     * @param <D> the fourth decoder's output type
     * @param <E> the fifth decoder's output type
     * @param <F> the sixth decoder's output type
     * @param <G> the seventh decoder's output type
     * @param da  the first decoder
     * @param db  the second decoder
     * @param dc  the third decoder
     * @param dd  the fourth decoder
     * @param de  the fifth decoder
     * @param df  the sixth decoder
     * @param dg  the seventh decoder
     * @return a combiner that can be applied with a function
     * @see #combine
     */
    public static <A, B, C, D, E, F, G> Combiner7<Map<String, Object>, A, B, C, D, E, F, G> combine(
            CombinePart<Map<String, Object>, A> da, CombinePart<Map<String, Object>, B> db,
            CombinePart<Map<String, Object>, C> dc, CombinePart<Map<String, Object>, D> dd,
            CombinePart<Map<String, Object>, E> de, CombinePart<Map<String, Object>, F> df,
            CombinePart<Map<String, Object>, G> dg) {
        return Decoders.combine(da, db, dc, dd, de, df, dg);
    }

    /**
     * Combines 8 map-field decoders into an applicative builder.
     *
     * @param <A> the first decoder's output type
     * @param <B> the second decoder's output type
     * @param <C> the third decoder's output type
     * @param <D> the fourth decoder's output type
     * @param <E> the fifth decoder's output type
     * @param <F> the sixth decoder's output type
     * @param <G> the seventh decoder's output type
     * @param <H> the eighth decoder's output type
     * @param da  the first decoder
     * @param db  the second decoder
     * @param dc  the third decoder
     * @param dd  the fourth decoder
     * @param de  the fifth decoder
     * @param df  the sixth decoder
     * @param dg  the seventh decoder
     * @param dh  the eighth decoder
     * @return a combiner that can be applied with a function
     * @see #combine
     */
    public static <A, B, C, D, E, F, G, H> Combiner8<Map<String, Object>, A, B, C, D, E, F, G, H> combine(
            CombinePart<Map<String, Object>, A> da, CombinePart<Map<String, Object>, B> db,
            CombinePart<Map<String, Object>, C> dc, CombinePart<Map<String, Object>, D> dd,
            CombinePart<Map<String, Object>, E> de, CombinePart<Map<String, Object>, F> df,
            CombinePart<Map<String, Object>, G> dg, CombinePart<Map<String, Object>, H> dh) {
        return Decoders.combine(da, db, dc, dd, de, df, dg, dh);
    }

    /**
     * Combines 9 map-field decoders into an applicative builder.
     *
     * @param <A> the first decoder's output type
     * @param <B> the second decoder's output type
     * @param <C> the third decoder's output type
     * @param <D> the fourth decoder's output type
     * @param <E> the fifth decoder's output type
     * @param <F> the sixth decoder's output type
     * @param <G> the seventh decoder's output type
     * @param <H> the eighth decoder's output type
     * @param <J> the ninth decoder's output type
     * @param da  the first decoder
     * @param db  the second decoder
     * @param dc  the third decoder
     * @param dd  the fourth decoder
     * @param de  the fifth decoder
     * @param df  the sixth decoder
     * @param dg  the seventh decoder
     * @param dh  the eighth decoder
     * @param dj  the ninth decoder
     * @return a combiner that can be applied with a function
     * @see #combine
     */
    public static <A, B, C, D, E, F, G, H, J> Combiner9<Map<String, Object>, A, B, C, D, E, F, G, H, J> combine(
            CombinePart<Map<String, Object>, A> da, CombinePart<Map<String, Object>, B> db,
            CombinePart<Map<String, Object>, C> dc, CombinePart<Map<String, Object>, D> dd,
            CombinePart<Map<String, Object>, E> de, CombinePart<Map<String, Object>, F> df,
            CombinePart<Map<String, Object>, G> dg, CombinePart<Map<String, Object>, H> dh,
            CombinePart<Map<String, Object>, J> dj) {
        return Decoders.combine(da, db, dc, dd, de, df, dg, dh, dj);
    }

    /**
     * Combines 10 map-field decoders into an applicative builder.
     *
     * @param <A> the first decoder's output type
     * @param <B> the second decoder's output type
     * @param <C> the third decoder's output type
     * @param <D> the fourth decoder's output type
     * @param <E> the fifth decoder's output type
     * @param <F> the sixth decoder's output type
     * @param <G> the seventh decoder's output type
     * @param <H> the eighth decoder's output type
     * @param <J> the ninth decoder's output type
     * @param <K> the tenth decoder's output type
     * @param da  the first decoder
     * @param db  the second decoder
     * @param dc  the third decoder
     * @param dd  the fourth decoder
     * @param de  the fifth decoder
     * @param df  the sixth decoder
     * @param dg  the seventh decoder
     * @param dh  the eighth decoder
     * @param dj  the ninth decoder
     * @param dk  the tenth decoder
     * @return a combiner that can be applied with a function
     * @see #combine
     */
    public static <A, B, C, D, E, F, G, H, J, K> Combiner10<Map<String, Object>, A, B, C, D, E, F, G, H, J, K> combine(
            CombinePart<Map<String, Object>, A> da, CombinePart<Map<String, Object>, B> db,
            CombinePart<Map<String, Object>, C> dc, CombinePart<Map<String, Object>, D> dd,
            CombinePart<Map<String, Object>, E> de, CombinePart<Map<String, Object>, F> df,
            CombinePart<Map<String, Object>, G> dg, CombinePart<Map<String, Object>, H> dh,
            CombinePart<Map<String, Object>, J> dj, CombinePart<Map<String, Object>, K> dk) {
        return Decoders.combine(da, db, dc, dd, de, df, dg, dh, dj, dk);
    }

    /**
     * Combines 11 map-field decoders into an applicative builder.
     *
     * @param <A> the first decoder's output type
     * @param <B> the second decoder's output type
     * @param <C> the third decoder's output type
     * @param <D> the fourth decoder's output type
     * @param <E> the fifth decoder's output type
     * @param <F> the sixth decoder's output type
     * @param <G> the seventh decoder's output type
     * @param <H> the eighth decoder's output type
     * @param <J> the ninth decoder's output type
     * @param <K> the tenth decoder's output type
     * @param <L> the eleventh decoder's output type
     * @param da  the first decoder
     * @param db  the second decoder
     * @param dc  the third decoder
     * @param dd  the fourth decoder
     * @param de  the fifth decoder
     * @param df  the sixth decoder
     * @param dg  the seventh decoder
     * @param dh  the eighth decoder
     * @param dj  the ninth decoder
     * @param dk  the tenth decoder
     * @param dl  the eleventh decoder
     * @return a combiner that can be applied with a function
     * @see #combine
     */
    public static <A, B, C, D, E, F, G, H, J, K, L> Combiner11<Map<String, Object>, A, B, C, D, E, F, G, H, J, K, L> combine(
            CombinePart<Map<String, Object>, A> da, CombinePart<Map<String, Object>, B> db,
            CombinePart<Map<String, Object>, C> dc, CombinePart<Map<String, Object>, D> dd,
            CombinePart<Map<String, Object>, E> de, CombinePart<Map<String, Object>, F> df,
            CombinePart<Map<String, Object>, G> dg, CombinePart<Map<String, Object>, H> dh,
            CombinePart<Map<String, Object>, J> dj, CombinePart<Map<String, Object>, K> dk,
            CombinePart<Map<String, Object>, L> dl) {
        return Decoders.combine(da, db, dc, dd, de, df, dg, dh, dj, dk, dl);
    }

    /**
     * Combines 12 map-field decoders into an applicative builder.
     *
     * @param <A> the first decoder's output type
     * @param <B> the second decoder's output type
     * @param <C> the third decoder's output type
     * @param <D> the fourth decoder's output type
     * @param <E> the fifth decoder's output type
     * @param <F> the sixth decoder's output type
     * @param <G> the seventh decoder's output type
     * @param <H> the eighth decoder's output type
     * @param <J> the ninth decoder's output type
     * @param <K> the tenth decoder's output type
     * @param <L> the eleventh decoder's output type
     * @param <M> the twelfth decoder's output type
     * @param da  the first decoder
     * @param db  the second decoder
     * @param dc  the third decoder
     * @param dd  the fourth decoder
     * @param de  the fifth decoder
     * @param df  the sixth decoder
     * @param dg  the seventh decoder
     * @param dh  the eighth decoder
     * @param dj  the ninth decoder
     * @param dk  the tenth decoder
     * @param dl  the eleventh decoder
     * @param dm  the twelfth decoder
     * @return a combiner that can be applied with a function
     * @see #combine
     */
    public static <A, B, C, D, E, F, G, H, J, K, L, M> Combiner12<Map<String, Object>, A, B, C, D, E, F, G, H, J, K, L, M> combine(
            CombinePart<Map<String, Object>, A> da, CombinePart<Map<String, Object>, B> db,
            CombinePart<Map<String, Object>, C> dc, CombinePart<Map<String, Object>, D> dd,
            CombinePart<Map<String, Object>, E> de, CombinePart<Map<String, Object>, F> df,
            CombinePart<Map<String, Object>, G> dg, CombinePart<Map<String, Object>, H> dh,
            CombinePart<Map<String, Object>, J> dj, CombinePart<Map<String, Object>, K> dk,
            CombinePart<Map<String, Object>, L> dl, CombinePart<Map<String, Object>, M> dm) {
        return Decoders.combine(da, db, dc, dd, de, df, dg, dh, dj, dk, dl, dm);
    }

    /**
     * Combines 13 map-field decoders into an applicative builder.
     *
     * @param <A> the first decoder's output type
     * @param <B> the second decoder's output type
     * @param <C> the third decoder's output type
     * @param <D> the fourth decoder's output type
     * @param <E> the fifth decoder's output type
     * @param <F> the sixth decoder's output type
     * @param <G> the seventh decoder's output type
     * @param <H> the eighth decoder's output type
     * @param <J> the ninth decoder's output type
     * @param <K> the tenth decoder's output type
     * @param <L> the eleventh decoder's output type
     * @param <M> the twelfth decoder's output type
     * @param <N> the thirteenth decoder's output type
     * @param da  the first decoder
     * @param db  the second decoder
     * @param dc  the third decoder
     * @param dd  the fourth decoder
     * @param de  the fifth decoder
     * @param df  the sixth decoder
     * @param dg  the seventh decoder
     * @param dh  the eighth decoder
     * @param dj  the ninth decoder
     * @param dk  the tenth decoder
     * @param dl  the eleventh decoder
     * @param dm  the twelfth decoder
     * @param dn  the thirteenth decoder
     * @return a combiner that can be applied with a function
     * @see #combine
     */
    public static <A, B, C, D, E, F, G, H, J, K, L, M, N> Combiner13<Map<String, Object>, A, B, C, D, E, F, G, H, J, K, L, M, N> combine(
            CombinePart<Map<String, Object>, A> da, CombinePart<Map<String, Object>, B> db,
            CombinePart<Map<String, Object>, C> dc, CombinePart<Map<String, Object>, D> dd,
            CombinePart<Map<String, Object>, E> de, CombinePart<Map<String, Object>, F> df,
            CombinePart<Map<String, Object>, G> dg, CombinePart<Map<String, Object>, H> dh,
            CombinePart<Map<String, Object>, J> dj, CombinePart<Map<String, Object>, K> dk,
            CombinePart<Map<String, Object>, L> dl, CombinePart<Map<String, Object>, M> dm,
            CombinePart<Map<String, Object>, N> dn) {
        return Decoders.combine(da, db, dc, dd, de, df, dg, dh, dj, dk, dl, dm, dn);
    }

    /**
     * Combines 14 map-field decoders into an applicative builder.
     *
     * @param <A> the first decoder's output type
     * @param <B> the second decoder's output type
     * @param <C> the third decoder's output type
     * @param <D> the fourth decoder's output type
     * @param <E> the fifth decoder's output type
     * @param <F> the sixth decoder's output type
     * @param <G> the seventh decoder's output type
     * @param <H> the eighth decoder's output type
     * @param <J> the ninth decoder's output type
     * @param <K> the tenth decoder's output type
     * @param <L> the eleventh decoder's output type
     * @param <M> the twelfth decoder's output type
     * @param <N> the thirteenth decoder's output type
     * @param <O> the fourteenth decoder's output type
     * @param da  the first decoder
     * @param db  the second decoder
     * @param dc  the third decoder
     * @param dd  the fourth decoder
     * @param de  the fifth decoder
     * @param df  the sixth decoder
     * @param dg  the seventh decoder
     * @param dh  the eighth decoder
     * @param dj  the ninth decoder
     * @param dk  the tenth decoder
     * @param dl  the eleventh decoder
     * @param dm  the twelfth decoder
     * @param dn  the thirteenth decoder
     * @param do_ the fourteenth decoder
     * @return a combiner that can be applied with a function
     * @see #combine
     */
    public static <A, B, C, D, E, F, G, H, J, K, L, M, N, O> Combiner14<Map<String, Object>, A, B, C, D, E, F, G, H, J, K, L, M, N, O> combine(
            CombinePart<Map<String, Object>, A> da, CombinePart<Map<String, Object>, B> db,
            CombinePart<Map<String, Object>, C> dc, CombinePart<Map<String, Object>, D> dd,
            CombinePart<Map<String, Object>, E> de, CombinePart<Map<String, Object>, F> df,
            CombinePart<Map<String, Object>, G> dg, CombinePart<Map<String, Object>, H> dh,
            CombinePart<Map<String, Object>, J> dj, CombinePart<Map<String, Object>, K> dk,
            CombinePart<Map<String, Object>, L> dl, CombinePart<Map<String, Object>, M> dm,
            CombinePart<Map<String, Object>, N> dn, CombinePart<Map<String, Object>, O> do_) {
        return Decoders.combine(da, db, dc, dd, de, df, dg, dh, dj, dk, dl, dm, dn, do_);
    }

    /**
     * Combines 15 map-field decoders into an applicative builder.
     *
     * @param <A> the first decoder's output type
     * @param <B> the second decoder's output type
     * @param <C> the third decoder's output type
     * @param <D> the fourth decoder's output type
     * @param <E> the fifth decoder's output type
     * @param <F> the sixth decoder's output type
     * @param <G> the seventh decoder's output type
     * @param <H> the eighth decoder's output type
     * @param <J> the ninth decoder's output type
     * @param <K> the tenth decoder's output type
     * @param <L> the eleventh decoder's output type
     * @param <M> the twelfth decoder's output type
     * @param <N> the thirteenth decoder's output type
     * @param <O> the fourteenth decoder's output type
     * @param <P> the fifteenth decoder's output type
     * @param da  the first decoder
     * @param db  the second decoder
     * @param dc  the third decoder
     * @param dd  the fourth decoder
     * @param de  the fifth decoder
     * @param df  the sixth decoder
     * @param dg  the seventh decoder
     * @param dh  the eighth decoder
     * @param dj  the ninth decoder
     * @param dk  the tenth decoder
     * @param dl  the eleventh decoder
     * @param dm  the twelfth decoder
     * @param dn  the thirteenth decoder
     * @param do_ the fourteenth decoder
     * @param dp  the fifteenth decoder
     * @return a combiner that can be applied with a function
     * @see #combine
     */
    public static <A, B, C, D, E, F, G, H, J, K, L, M, N, O, P> Combiner15<Map<String, Object>, A, B, C, D, E, F, G, H, J, K, L, M, N, O, P> combine(
            CombinePart<Map<String, Object>, A> da, CombinePart<Map<String, Object>, B> db,
            CombinePart<Map<String, Object>, C> dc, CombinePart<Map<String, Object>, D> dd,
            CombinePart<Map<String, Object>, E> de, CombinePart<Map<String, Object>, F> df,
            CombinePart<Map<String, Object>, G> dg, CombinePart<Map<String, Object>, H> dh,
            CombinePart<Map<String, Object>, J> dj, CombinePart<Map<String, Object>, K> dk,
            CombinePart<Map<String, Object>, L> dl, CombinePart<Map<String, Object>, M> dm,
            CombinePart<Map<String, Object>, N> dn, CombinePart<Map<String, Object>, O> do_,
            CombinePart<Map<String, Object>, P> dp) {
        return Decoders.combine(da, db, dc, dd, de, df, dg, dh, dj, dk, dl, dm, dn, do_, dp);
    }

    /**
     * Combines 16 map-field decoders into an applicative builder.
     *
     * @param <A> the first decoder's output type
     * @param <B> the second decoder's output type
     * @param <C> the third decoder's output type
     * @param <D> the fourth decoder's output type
     * @param <E> the fifth decoder's output type
     * @param <F> the sixth decoder's output type
     * @param <G> the seventh decoder's output type
     * @param <H> the eighth decoder's output type
     * @param <J> the ninth decoder's output type
     * @param <K> the tenth decoder's output type
     * @param <L> the eleventh decoder's output type
     * @param <M> the twelfth decoder's output type
     * @param <N> the thirteenth decoder's output type
     * @param <O> the fourteenth decoder's output type
     * @param <P> the fifteenth decoder's output type
     * @param <Q> the sixteenth decoder's output type
     * @param da  the first decoder
     * @param db  the second decoder
     * @param dc  the third decoder
     * @param dd  the fourth decoder
     * @param de  the fifth decoder
     * @param df  the sixth decoder
     * @param dg  the seventh decoder
     * @param dh  the eighth decoder
     * @param dj  the ninth decoder
     * @param dk  the tenth decoder
     * @param dl  the eleventh decoder
     * @param dm  the twelfth decoder
     * @param dn  the thirteenth decoder
     * @param do_ the fourteenth decoder
     * @param dp  the fifteenth decoder
     * @param dq  the sixteenth decoder
     * @return a combiner that can be applied with a function
     * @see #combine
     */
    public static <A, B, C, D, E, F, G, H, J, K, L, M, N, O, P, Q> Combiner16<Map<String, Object>, A, B, C, D, E, F, G, H, J, K, L, M, N, O, P, Q> combine(
            CombinePart<Map<String, Object>, A> da, CombinePart<Map<String, Object>, B> db,
            CombinePart<Map<String, Object>, C> dc, CombinePart<Map<String, Object>, D> dd,
            CombinePart<Map<String, Object>, E> de, CombinePart<Map<String, Object>, F> df,
            CombinePart<Map<String, Object>, G> dg, CombinePart<Map<String, Object>, H> dh,
            CombinePart<Map<String, Object>, J> dj, CombinePart<Map<String, Object>, K> dk,
            CombinePart<Map<String, Object>, L> dl, CombinePart<Map<String, Object>, M> dm,
            CombinePart<Map<String, Object>, N> dn, CombinePart<Map<String, Object>, O> do_,
            CombinePart<Map<String, Object>, P> dp, CombinePart<Map<String, Object>, Q> dq) {
        return Decoders.combine(da, db, dc, dd, de, df, dg, dh, dj, dk, dl, dm, dn, do_, dp, dq);
    }

    /**
     * Returns a {@link CombinerList} for combining more than 16 components.
     *
     * @param parts the components to combine
     * @return a combiner on which {@code .map(f)} or {@code .flatMap(f)} can be called
     * @see Decoders#combine(List)
     */
    public static CombinerList<Map<String, Object>> combine(List<CombinePart<Map<String, Object>, ?>> parts) {
        return Decoders.combine(parts);
    }
}

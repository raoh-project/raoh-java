package net.unit8.raoh.decode;

import net.unit8.raoh.CodePointOrder;
import net.unit8.raoh.Err;
import net.unit8.raoh.ErrorCodes;
import net.unit8.raoh.EvaluationLimitExceededException;
import net.unit8.raoh.Issue;
import net.unit8.raoh.Issues;
import net.unit8.raoh.MessageKeys;
import net.unit8.raoh.Ok;
import net.unit8.raoh.Path;
import net.unit8.raoh.Result;
import net.unit8.raoh.internal.CandidateFailures;
import net.unit8.raoh.internal.IssueProvenance;
import net.unit8.raoh.internal.MessageForm;
import net.unit8.raoh.internal.MetaValues;
import net.unit8.raoh.internal.Text;

import net.unit8.raoh.decode.combinator.*;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Core combinators and utility decoders that work with any input type.
 *
 * <p>For input-specific factories, see {@code net.unit8.raoh.json.JsonDecoders}
 * and {@link net.unit8.raoh.decode.map.MapDecoders}.
 */
public final class Decoders {

    private Decoders() {}

    // --- combine overloads ---

    /**
     * Combines two decoders for applicative-style validation.
     * All decoders run independently and errors are accumulated.
     *
     * @param <I> the input type
     * @param <A> the first decoder's output type
     * @param <B> the second decoder's output type
     * @param da  the first decoder
     * @param db  the second decoder
     * @return a combiner that can be applied with a function
     */
    public static <I, A, B> Combiner2<I, A, B> combine(
            CombinePart<I, A> da, CombinePart<I, B> db) {
        return new Combiner2<>(da, db);
    }

    /**
     * Combines 3 decoders into an applicative builder.
     *
     * @param <I> the input type
     * @param <A> the first decoder's output type
     * @param <B> the second decoder's output type
     * @param <C> the third decoder's output type
     * @param da  the first decoder
     * @param db  the second decoder
     * @param dc  the third decoder
     * @return a combiner that can be applied with a function
     * @see #combine
     */
    public static <I, A, B, C> Combiner3<I, A, B, C> combine(
            CombinePart<I, A> da, CombinePart<I, B> db, CombinePart<I, C> dc) {
        return new Combiner3<>(da, db, dc);
    }

    /**
     * Combines 4 decoders into an applicative builder.
     *
     * @param <I> the input type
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
    public static <I, A, B, C, D> Combiner4<I, A, B, C, D> combine(
            CombinePart<I, A> da, CombinePart<I, B> db, CombinePart<I, C> dc, CombinePart<I, D> dd) {
        return new Combiner4<>(da, db, dc, dd);
    }

    /**
     * Combines 5 decoders into an applicative builder.
     *
     * @param <I> the input type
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
    public static <I, A, B, C, D, E> Combiner5<I, A, B, C, D, E> combine(
            CombinePart<I, A> da, CombinePart<I, B> db, CombinePart<I, C> dc, CombinePart<I, D> dd,
            CombinePart<I, E> de) {
        return new Combiner5<>(da, db, dc, dd, de);
    }

    /**
     * Combines 6 decoders into an applicative builder.
     *
     * @param <I> the input type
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
    public static <I, A, B, C, D, E, F> Combiner6<I, A, B, C, D, E, F> combine(
            CombinePart<I, A> da, CombinePart<I, B> db, CombinePart<I, C> dc, CombinePart<I, D> dd,
            CombinePart<I, E> de, CombinePart<I, F> df) {
        return new Combiner6<>(da, db, dc, dd, de, df);
    }

    /**
     * Combines 7 decoders into an applicative builder.
     *
     * @param <I> the input type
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
    public static <I, A, B, C, D, E, F, G> Combiner7<I, A, B, C, D, E, F, G> combine(
            CombinePart<I, A> da, CombinePart<I, B> db, CombinePart<I, C> dc, CombinePart<I, D> dd,
            CombinePart<I, E> de, CombinePart<I, F> df, CombinePart<I, G> dg) {
        return new Combiner7<>(da, db, dc, dd, de, df, dg);
    }

    /**
     * Combines 8 decoders into an applicative builder.
     *
     * @param <I> the input type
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
    public static <I, A, B, C, D, E, F, G, H> Combiner8<I, A, B, C, D, E, F, G, H> combine(
            CombinePart<I, A> da, CombinePart<I, B> db, CombinePart<I, C> dc, CombinePart<I, D> dd,
            CombinePart<I, E> de, CombinePart<I, F> df, CombinePart<I, G> dg, CombinePart<I, H> dh) {
        return new Combiner8<>(da, db, dc, dd, de, df, dg, dh);
    }

    /**
     * Combines 9 decoders into an applicative builder.
     *
     * @param <I> the input type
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
    public static <I, A, B, C, D, E, F, G, H, J> Combiner9<I, A, B, C, D, E, F, G, H, J> combine(
            CombinePart<I, A> da, CombinePart<I, B> db, CombinePart<I, C> dc, CombinePart<I, D> dd,
            CombinePart<I, E> de, CombinePart<I, F> df, CombinePart<I, G> dg, CombinePart<I, H> dh,
            CombinePart<I, J> dj) {
        return new Combiner9<>(da, db, dc, dd, de, df, dg, dh, dj);
    }

    /**
     * Combines 10 decoders into an applicative builder.
     *
     * @param <I> the input type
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
    public static <I, A, B, C, D, E, F, G, H, J, K> Combiner10<I, A, B, C, D, E, F, G, H, J, K> combine(
            CombinePart<I, A> da, CombinePart<I, B> db, CombinePart<I, C> dc, CombinePart<I, D> dd,
            CombinePart<I, E> de, CombinePart<I, F> df, CombinePart<I, G> dg, CombinePart<I, H> dh,
            CombinePart<I, J> dj, CombinePart<I, K> dk) {
        return new Combiner10<>(da, db, dc, dd, de, df, dg, dh, dj, dk);
    }

    /**
     * Combines 11 decoders into an applicative builder.
     *
     * @param <I> the input type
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
    public static <I, A, B, C, D, E, F, G, H, J, K, L> Combiner11<I, A, B, C, D, E, F, G, H, J, K, L> combine(
            CombinePart<I, A> da, CombinePart<I, B> db, CombinePart<I, C> dc, CombinePart<I, D> dd,
            CombinePart<I, E> de, CombinePart<I, F> df, CombinePart<I, G> dg, CombinePart<I, H> dh,
            CombinePart<I, J> dj, CombinePart<I, K> dk, CombinePart<I, L> dl) {
        return new Combiner11<>(da, db, dc, dd, de, df, dg, dh, dj, dk, dl);
    }

    /**
     * Combines 12 decoders into an applicative builder.
     *
     * @param <I> the input type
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
    public static <I, A, B, C, D, E, F, G, H, J, K, L, M> Combiner12<I, A, B, C, D, E, F, G, H, J, K, L, M> combine(
            CombinePart<I, A> da, CombinePart<I, B> db, CombinePart<I, C> dc, CombinePart<I, D> dd,
            CombinePart<I, E> de, CombinePart<I, F> df, CombinePart<I, G> dg, CombinePart<I, H> dh,
            CombinePart<I, J> dj, CombinePart<I, K> dk, CombinePart<I, L> dl, CombinePart<I, M> dm) {
        return new Combiner12<>(da, db, dc, dd, de, df, dg, dh, dj, dk, dl, dm);
    }

    /**
     * Combines 13 decoders into an applicative builder.
     *
     * @param <I> the input type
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
    public static <I, A, B, C, D, E, F, G, H, J, K, L, M, N> Combiner13<I, A, B, C, D, E, F, G, H, J, K, L, M, N> combine(
            CombinePart<I, A> da, CombinePart<I, B> db, CombinePart<I, C> dc, CombinePart<I, D> dd,
            CombinePart<I, E> de, CombinePart<I, F> df, CombinePart<I, G> dg, CombinePart<I, H> dh,
            CombinePart<I, J> dj, CombinePart<I, K> dk, CombinePart<I, L> dl, CombinePart<I, M> dm,
            CombinePart<I, N> dn) {
        return new Combiner13<>(da, db, dc, dd, de, df, dg, dh, dj, dk, dl, dm, dn);
    }

    /**
     * Combines 14 decoders into an applicative builder.
     *
     * @param <I> the input type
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
    public static <I, A, B, C, D, E, F, G, H, J, K, L, M, N, O> Combiner14<I, A, B, C, D, E, F, G, H, J, K, L, M, N, O> combine(
            CombinePart<I, A> da, CombinePart<I, B> db, CombinePart<I, C> dc, CombinePart<I, D> dd,
            CombinePart<I, E> de, CombinePart<I, F> df, CombinePart<I, G> dg, CombinePart<I, H> dh,
            CombinePart<I, J> dj, CombinePart<I, K> dk, CombinePart<I, L> dl, CombinePart<I, M> dm,
            CombinePart<I, N> dn, CombinePart<I, O> do_) {
        return new Combiner14<>(da, db, dc, dd, de, df, dg, dh, dj, dk, dl, dm, dn, do_);
    }

    /**
     * Combines 15 decoders into an applicative builder.
     *
     * @param <I> the input type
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
    public static <I, A, B, C, D, E, F, G, H, J, K, L, M, N, O, P> Combiner15<I, A, B, C, D, E, F, G, H, J, K, L, M, N, O, P> combine(
            CombinePart<I, A> da, CombinePart<I, B> db, CombinePart<I, C> dc, CombinePart<I, D> dd,
            CombinePart<I, E> de, CombinePart<I, F> df, CombinePart<I, G> dg, CombinePart<I, H> dh,
            CombinePart<I, J> dj, CombinePart<I, K> dk, CombinePart<I, L> dl, CombinePart<I, M> dm,
            CombinePart<I, N> dn, CombinePart<I, O> do_, CombinePart<I, P> dp) {
        return new Combiner15<>(da, db, dc, dd, de, df, dg, dh, dj, dk, dl, dm, dn, do_, dp);
    }

    /**
     * Combines 16 decoders into an applicative builder.
     *
     * @param <I> the input type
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
    public static <I, A, B, C, D, E, F, G, H, J, K, L, M, N, O, P, Q> Combiner16<I, A, B, C, D, E, F, G, H, J, K, L, M, N, O, P, Q> combine(
            CombinePart<I, A> da, CombinePart<I, B> db, CombinePart<I, C> dc, CombinePart<I, D> dd,
            CombinePart<I, E> de, CombinePart<I, F> df, CombinePart<I, G> dg, CombinePart<I, H> dh,
            CombinePart<I, J> dj, CombinePart<I, K> dk, CombinePart<I, L> dl, CombinePart<I, M> dm,
            CombinePart<I, N> dn, CombinePart<I, O> do_, CombinePart<I, P> dp, CombinePart<I, Q> dq) {
        return new Combiner16<>(da, db, dc, dd, de, df, dg, dh, dj, dk, dl, dm, dn, do_, dp, dq);
    }

    // --- fallback for 17+ fields ---

    /**
     * Returns a {@link CombinerList} for combining more than 16 decoders.
     *
     * <p>Use this when the typed {@code combine(da, db, ...)} overloads (up to 16 arguments)
     * are not sufficient. See {@link CombinerList} for usage examples.
     *
     * @param <I>      the input type
     * @param parts the components to combine; must not be empty
     * @return a combiner on which {@code .map(f)} or {@code .flatMap(f)} can be called
     */
    public static <I> CombinerList<I> combine(List<CombinePart<I, ?>> parts) {
        return new CombinerList<>(parts);
    }

    // --- Utility combinators ---

    /**
     * Creates a lazily-evaluated decoder. Useful for recursive decoder definitions.
     *
     * <p>A run goes at most 128 {@code lazy} decoders deep, counted along the chain of calls that
     * reached it; the depth one field, element or candidate reaches is not carried to the next.
     * A run that would enter the 129th stops there, without calling {@code supplier}: it throws
     * {@link EvaluationLimitExceededException}, which is not an issue, so no decoder recovers from
     * it or tries another candidate. A decoder that calls another as part of the same run passes
     * it the {@link Path} it was given, or one made from it; a decode started from a fresh path is
     * a new run with its own limit, and recursion across such runs is not counted. The limit bounds
     * recursion through {@code lazy}; it does not promise that every decoder fits on the stack.
     *
     * @param <I>      the input type
     * @param <T>      the output type
     * @param supplier supplies the decoder on each invocation
     * @return a lazy decoder
     */
    public static <I extends @Nullable Object, T> Decoder<I, T> lazy(Supplier<Decoder<I, T>> supplier) {
        return (in, path) -> {
            // Entered first, so a run past the limit never calls the supplier.
            Path inside = path.enterLazy();
            return supplier.get().decode(in, inside);
        };
    }

    /**
     * Wraps a decoder to recover from any error with a fixed fallback value.
     *
     * @param <I>      the input type
     * @param <T>      the output type
     * @param dec      the underlying decoder
     * @param fallback the recovery value
     * @return a decoder that never fails
     */
    public static <I extends @Nullable Object, T> Decoder<I, T> recover(Decoder<I, T> dec, T fallback) {
        return (in, path) -> {
            var r = dec.decode(in, path);
            return switch (r) {
                case Ok<T> ok -> ok;
                case Err<T> _ -> Result.ok(fallback);
            };
        };
    }

    /**
     * Like {@link #recover(Decoder, Object)}, but computes the fallback from the issues.
     *
     * @param <I>      the input type
     * @param <T>      the output type
     * @param dec      the underlying decoder
     * @param fallback function to compute the recovery value from issues
     * @return a decoder that never fails
     */
    public static <I extends @Nullable Object, T> Decoder<I, T> recover(Decoder<I, T> dec, Function<? super Issues, ? extends T> fallback) {
        return (in, path) -> {
            var r = dec.decode(in, path);
            return switch (r) {
                case Ok<T> ok -> ok;
                case Err<T> err -> Result.ok(fallback.apply(err.issues()));
            };
        };
    }

    /**
     * Tries each candidate decoder in order and returns the first successful result.
     * If all candidates fail, returns an error with all candidate-specific issues.
     *
     * @param <I>        the input type
     * @param <T>        the output type
     * @param candidates the candidate decoders to try
     * @return a decoder that succeeds if any candidate succeeds
     */
    @SafeVarargs
    public static <I extends @Nullable Object, T> Decoder<I, T> oneOf(Decoder<I, ? extends T>... candidates) {
        // A copy, so changing the array passed in afterwards does not change the candidates.
        List<Decoder<I, ? extends T>> tried = List.of(candidates);
        return (in, path) -> {
            var failedIssues = new java.util.ArrayList<Issues>(tried.size());
            for (Decoder<I, ? extends T> candidate : tried) {
                var r = candidate.decode(in, path);
                if (r instanceof Ok<?>) {
                    @SuppressWarnings("unchecked")
                    var ok = (Result<T>) r;
                    return ok;
                }
                if (r instanceof Err<?> err) {
                    failedIssues.add(err.issues());
                }
            }
            // The candidates' issues stay Issues, so resolve() and rebase() reach them; they are
            // written out as maps only when the metadata is read or serialized.
            return Result.fail(path, ErrorCodes.ONE_OF_FAILED, "no variant matched",
                    Map.of("candidates", new CandidateFailures(failedIssues)));
        };
    }

    /**
     * Wraps a decoder to reject fields that are present in the input but not in
     * {@code knownFields}.
     *
     * <p>{@code inputFields} is what makes this work on any boundary: it decides how the field
     * names of {@code I} are enumerated, so this method never needs to know whether the input is a
     * {@code Map}, a {@code JsonNode}, or something else. {@code MapDecoders.strict} and
     * {@code JsonDecoders.strict} are the boundary-specific conveniences over this one.
     *
     * <p>Unknown fields are reported as {@link ErrorCodes#UNKNOWN_FIELD} issues at the field's path,
     * in the order {@code inputFields} gives the names, after whatever {@code dec} itself reports, so
     * a payload with both an unknown field and an invalid known one produces both. The result of
     * {@code dec} is discarded when there is an unknown field. The field names are read before
     * {@code dec} runs, so a {@code dec} that changes a mutable input does not change which fields
     * are checked. An input with a name that is no member name, a key that is no {@code String} or
     * a string that is not text, is no object: it is a {@link ErrorCodes#TYPE_MISMATCH} at its
     * path, and {@code dec} does not run on it.
     *
     * <p>A field is reported once, by the innermost {@code strict} that does not know it: a field
     * {@code dec} already reported as unknown at the same path, through a {@code strict} inside it,
     * is not reported again. So {@code strict(strict(d, K1), K2)} accepts only fields in both
     * {@code K1} and {@code K2}, and reports each other field once. Only an issue a {@code strict}
     * made counts: an {@code unknown_field} issue that a decoder of your own returns, or an issue
     * of another code at the field's path, does not keep the field from being reported. Issues
     * inside another issue's metadata, such as a {@code one_of_failed} issue's candidates, do not
     * count either.
     *
     * @param <I>         the input type
     * @param <T>         the output type
     * @param dec         the underlying decoder
     * @param knownFields the set of allowed field names
     * @param inputFields how to enumerate the field names present in the input
     * @return a strict decoder that fails on unknown fields
     */
    public static <I extends @Nullable Object, T> Decoder<I, T> strict(
            Decoder<I, T> dec, Set<String> knownFields, InputFields<I> inputFields) {
        // A copy, so changing the set passed in afterwards does not change which fields are known.
        Set<String> known = Text.requireEach(new HashSet<>(knownFields), "a known field");
        return (in, path) -> {
            // The names are read before dec runs: dec may be code of the caller's that changes a
            // mutable input, and strict checks the input it was given. Only reporting waits for dec.
            // They are read as objects: a Map whose type was erased can hold a key of any class.
            List<?> names = new ArrayList<>(inputFields.fieldNames(in));
            // A name that is no member name of the input model is unknown, but has no path to be
            // reported at: the input is then no object strict can check, which is said at its path,
            // and dec, which reads an object, does not run on it.
            for (Object name : names) {
                var notAName = Text.notAName(name);
                if (notAName != null) {
                    return Result.err(new Issues(List.of(Issue.of(path, ErrorCodes.TYPE_MISMATCH,
                            MessageKeys.TYPE_MISMATCH_STRING_KEYS,
                            "expected object with string keys, found " + notAName + " key",
                            Map.of("expected", "object with string keys", "actual", notAName)))));
                }
            }
            var decResult = dec.decode(in, path);
            var reported = decResult instanceof Err<T> err ? unknownFieldsReported(err.issues()) : Set.<Path>of();

            var unknown = new ArrayList<Issue>();
            for (Object each : names) {
                var name = (String) each;
                var fieldPath = path.append(name);
                if (!known.contains(name) && !reported.contains(fieldPath)) {
                    unknown.add(Issue.of(fieldPath, ErrorCodes.UNKNOWN_FIELD,
                            "unknown field", Map.of("field", name)));
                }
            }
            if (unknown.isEmpty()) {
                return decResult;
            }

            var issues = new Issues(IssueProvenance.unknownMembers(unknown));
            return switch (decResult) {
                case Ok<T> _ -> Result.err(issues);
                case Err<T> err -> Result.err(err.issues().merge(issues));
            };
        };
    }

    /**
     * The paths at which a {@code strict} has already reported an unknown field, among the issues
     * themselves and not the issues their metadata holds.
     *
     * @param issues the issues the inner decoder gave
     * @return the paths of the {@code unknown_field} issues a {@code strict} made
     */
    private static Set<Path> unknownFieldsReported(Issues issues) {
        var list = issues.asList();
        if (!(list instanceof IssueProvenance provenance)) {
            return Set.of();
        }
        var paths = new HashSet<Path>();
        for (int i = 0; i < list.size(); i++) {
            var issue = list.get(i);
            if (provenance.fromUnknownMembers(i) && issue.code().equals(ErrorCodes.UNKNOWN_FIELD)) {
                paths.add(issue.path());
            }
        }
        return paths;
    }

    /**
     * Decodes a string into an enum constant (ASCII case-insensitive).
     *
     * <p>Matching is ASCII case-insensitive: {@code A}-{@code Z} are equivalent to
     * {@code a}-{@code z}. Every other character must match the constant name exactly. No Unicode
     * case mapping or normalization is performed, so the accepted names do not depend on the JDK's
     * Unicode version.
     *
     * <p>On a miss, the issue lists the constant names with {@code A}-{@code Z} lower-cased as
     * {@code allowed}, in {@link CodePointOrder code point order}.
     *
     * @param <I>       the input type
     * @param <E>       the enum type
     * @param cls       the enum class
     * @param stringDec the string decoder to use
     * @return a decoder that produces enum constants
     * @throws IllegalArgumentException if two constant names are equal under ASCII
     *                                  case-insensitive matching
     */
    public static <I extends @Nullable Object, E extends Enum<E>> Decoder<I, E> enumOf(Class<E> cls, Decoder<I, String> stringDec) {
        return enumOf(cls, stringDec, null);
    }

    /**
     * Decodes a string into an enum constant (ASCII case-insensitive), with a custom message.
     *
     * <p>Matches as {@link #enumOf(Class, Decoder)} does. The message replaces that of the
     * {@code invalid_format} issue for a string that names no constant; an issue {@code stringDec}
     * gives keeps its own message.
     *
     * @param <I>       the input type
     * @param <E>       the enum type
     * @param cls       the enum class
     * @param stringDec the string decoder to use
     * @param message   custom error message, or {@code null} for the default
     * @return a decoder that produces enum constants
     * @throws IllegalArgumentException if two constant names are equal under ASCII
     *                                  case-insensitive matching
     */
    public static <I extends @Nullable Object, E extends Enum<E>> Decoder<I, E> enumOf(
            Class<E> cls, Decoder<I, String> stringDec, @Nullable String message) {
        // Build lookup table and allowed-list once at decoder construction time.
        var lookup = new HashMap<String, E>();
        for (var c : cls.getEnumConstants()) {
            var key = asciiLowerCase(Text.require(c.name(), "an enum constant's name"));
            var previous = lookup.put(key, c);
            if (previous != null) {
                throw new IllegalArgumentException("enum constants '" + previous.name() + "' and '"
                        + c.name() + "' of " + cls.getName()
                        + " are equal under ASCII case-insensitive matching");
            }
        }
        var allowed = MetaValues.configured(CodePointOrder.sorted(lookup.keySet()));
        return (in, path) -> {
            var r = stringDec.decode(in, path);
            return switch (r) {
                case Err<String> err -> err.coerce();
                case Ok<String> ok -> {
                    var constant = lookup.get(asciiLowerCase(ok.value()));
                    if (constant != null) yield Result.ok(constant);
                    yield Result.failWith(path, ErrorCodes.INVALID_FORMAT, MessageKeys.INVALID_FORMAT_ENUM,
                            message, "invalid value", Map.of("allowed", allowed));
                }
            };
        };
    }

    /**
     * Lower-cases {@code A}-{@code Z} and leaves every other character as it is.
     *
     * <p>Kept private and duplicated in {@code StringDecoder}: the two live in different packages,
     * and sharing it would make a few lines of internal machinery public API.
     */
    private static String asciiLowerCase(String value) {
        int first = 0;
        while (first < value.length() && (value.charAt(first) < 'A' || value.charAt(first) > 'Z')) {
            first++;
        }
        if (first == value.length()) {
            return value;
        }
        var chars = value.toCharArray();
        for (int i = first; i < chars.length; i++) {
            if (chars[i] >= 'A' && chars[i] <= 'Z') {
                chars[i] += 'a' - 'A';
            }
        }
        return new String(chars);
    }

    /**
     * Creates a decoder that dispatches to different decoders based on a discriminator value.
     *
     * <p>Decodes the discriminator using {@code tagDec}, looks up the corresponding decoder
     * in {@code variants}, and delegates to it. This is the input-type-agnostic version;
     * boundary factories like {@code MapDecoders.discriminate} and {@code JsonDecoders.discriminate}
     * provide convenient two-argument overloads.
     *
     * @param <I>       the input type
     * @param <T>       the decoded type
     * @param fieldName the discriminator field name, used for error path reporting
     * @param tagDec    a decoder that extracts the discriminator value as a string
     * @param variants  a map from discriminator values to decoders
     * @return a discriminating decoder
     */
    public static <I extends @Nullable Object, T> Decoder<I, T> discriminate(
            String fieldName,
            Decoder<I, String> tagDec,
            Map<String, Decoder<I, ? extends T>> variants) {
        Text.require(fieldName, "a discriminator field");
        // A copy, so changing the map passed in afterwards does not change the variants.
        Map<String, Decoder<I, ? extends T>> byTag = new HashMap<>(variants);
        Text.requireEach(byTag.keySet(), "a variant tag");
        var allowed = MetaValues.configured(CodePointOrder.sorted(byTag.keySet()));
        var unknownTag = "must be one of " + MessageForm.of(allowed);
        return (in, path) -> {
            var tag = tagDec.decode(in, path);
            return switch (tag) {
                case Err<String> err -> err.coerce();
                case Ok<String> ok -> {
                    var dec = byTag.get(ok.value());
                    if (dec == null) {
                        yield Result.fail(path.append(fieldName),
                                ErrorCodes.NOT_ALLOWED, unknownTag, Map.of("allowed", allowed));
                    }
                    @SuppressWarnings("unchecked")
                    var result = (Result<T>) dec.decode(in, path);
                    yield result;
                }
            };
        };
    }

    /**
     * A single tagged variant of a discriminated (tagged-union) decoder: the discriminator tag
     * and the decoder that produces the variant's value.
     *
     * <p>Created via {@link #variant(String, Decoder)} and consumed by the typed
     * {@link #discriminate(String, Decoder, Variant[])}. This is the decode-side mirror of
     * {@link net.unit8.raoh.encode.MapEncoders.Variant MapEncoders.Variant}, but dispatches on the
     * tag <em>string</em> rather than the runtime class, so it carries no {@code Class} token.
     *
     * @param <I>     the input type
     * @param <S>     the value type this variant decodes to
     * @param tag     the discriminator value that selects this variant; must not be {@code null}
     * @param decoder the decoder producing the variant value; must not be {@code null}
     */
    public record Variant<I extends @Nullable Object, S>(String tag, Decoder<I, S> decoder) {
        /**
         * Creates a variant, rejecting a {@code null} tag or decoder.
         *
         * @throws NullPointerException if {@code tag} or {@code decoder} is {@code null}
         */
        public Variant {
            Objects.requireNonNull(tag, "tag must not be null");
            Objects.requireNonNull(decoder, "decoder must not be null");
        }
    }

    /**
     * Creates a {@link Variant} binding a discriminator tag to its decoder.
     *
     * @param <I>     the input type
     * @param <S>     the value type this variant decodes to
     * @param tag     the discriminator value that selects this variant
     * @param decoder the decoder producing the variant value
     * @return a variant for use with {@link #discriminate(String, Decoder, Variant[])}
     */
    public static <I extends @Nullable Object, S> Variant<I, S> variant(String tag, Decoder<I, S> decoder) {
        return new Variant<>(tag, decoder);
    }

    /**
     * Typed, cast-free variant of {@link #discriminate(String, Decoder, Map)}: dispatches to a
     * {@link Variant}'s decoder by the decoded tag.
     *
     * <p>This is the decode-side mirror of
     * {@link net.unit8.raoh.encode.MapEncoders#discriminate(String, net.unit8.raoh.encode.MapEncoders.Variant[])
     * MapEncoders.discriminate}. Because each variant is typed {@code Variant<I, ? extends T>} and
     * {@code T} is pinned by the target type, no per-arm up-cast to the supertype is needed
     * (unlike the {@code Map}-based overload, whose common value type forces a cast on every arm).
     *
     * <p>Passing zero variants is permitted and yields a decoder that fails every tag with
     * {@link ErrorCodes#NOT_ALLOWED}, matching {@code discriminate(fieldName, tagDec, Map.of())}.
     *
     * @param <I>       the input type
     * @param <T>       the decoded (supertype) type
     * @param fieldName the discriminator field name, used for error path reporting
     * @param tagDec    a decoder that extracts the discriminator value as a string
     * @param variants  the variants, each pairing a tag with its decoder
     * @return a discriminating decoder
     * @throws IllegalArgumentException if two variants share the same tag
     */
    @SafeVarargs
    public static <I extends @Nullable Object, T> Decoder<I, T> discriminate(
            String fieldName, Decoder<I, String> tagDec, Variant<I, ? extends T>... variants) {
        var map = HashMap.<String, Decoder<I, ? extends T>>newHashMap(variants.length);
        for (var v : variants) {
            // Detect duplicates via an explicit presence check rather than the return of put(...),
            // so it does not hinge on values being non-null.
            if (map.containsKey(v.tag())) {
                throw new IllegalArgumentException("duplicate variant tag '" + v.tag() + "'");
            }
            map.put(v.tag(), v.decoder());
        }
        return discriminate(fieldName, tagDec, map);
    }

    /**
     * Decodes a string and asserts it equals the expected value.
     *
     * @param <I>       the input type
     * @param expected  the expected string value
     * @param stringDec the string decoder to use
     * @return a decoder that succeeds only when the string matches
     */
    public static <I extends @Nullable Object> Decoder<I, String> literal(String expected, Decoder<I, String> stringDec) {
        return literal(expected, stringDec, null);
    }

    /**
     * Decodes a string and asserts it equals the expected value, with a custom message.
     *
     * <p>The message replaces that of the {@code invalid_format} issue for a string other than
     * {@code expected}; an issue {@code stringDec} gives keeps its own message.
     *
     * @param <I>       the input type
     * @param expected  the expected string value
     * @param stringDec the string decoder to use
     * @param message   custom error message, or {@code null} for the default
     * @return a decoder that succeeds only when the string matches
     */
    public static <I extends @Nullable Object> Decoder<I, String> literal(
            String expected, Decoder<I, String> stringDec, @Nullable String message) {
        Text.require(expected, "the expected string");
        return (in, path) -> {
            var r = stringDec.decode(in, path);
            return switch (r) {
                case Err<String> err -> err.coerce();
                case Ok<String> ok -> {
                    if (!expected.equals(ok.value())) {
                        yield Result.failWith(path, ErrorCodes.INVALID_FORMAT, MessageKeys.INVALID_FORMAT_LITERAL,
                                message, "invalid value", Map.of("expected", expected));
                    }
                    yield Result.ok(ok.value());
                }
            };
        };
    }
}

package net.unit8.raoh;

import java.util.Objects;

/**
 * A tri-state type representing the presence of a field in the input.
 *
 * <ul>
 *   <li>{@link Absent} — the field is not present in the input</li>
 *   <li>{@link PresentNull} — the field is present but its value is {@code null}</li>
 *   <li>{@link Present} — the field is present with a non-null value</li>
 * </ul>
 *
 * @param <T> the type of the value when present
 */
public sealed interface Presence<T> {
    /**
     * The field is absent from the input.
     *
     * @param <T> the type of the value when present
     */
    record Absent<T>() implements Presence<T> {}

    /**
     * The field is present with an explicit {@code null} value.
     *
     * @param <T> the type of the value when present
     */
    record PresentNull<T>() implements Presence<T> {}

    /**
     * The field is present with a non-null value.
     *
     * @param <T>   the type of the value
     * @param value the decoded value
     */
    record Present<T>(T value) implements Presence<T> {
        /**
         * The hash code of its value, as an {@link java.util.Optional}'s is.
         *
         * @return the hash code of the value
         */
        @Override
        public int hashCode() {
            return Objects.hashCode(value);
        }
    }
}

package net.unit8.raoh;

import org.jspecify.annotations.Nullable;

/**
 * A failed decoding result containing validation issues.
 *
 * @param issues the accumulated validation issues
 * @param <T>    the expected value type (not present due to failure)
 */
public record Err<T extends @Nullable Object>(Issues issues) implements Result<T> {
    /**
     * Coerces this error to a different value type. Safe because errors carry no value.
     *
     * @param <U> the target type
     * @return this error with the new type parameter
     */
    @SuppressWarnings("unchecked")
    public <U extends @Nullable Object> Err<U> coerce() {
        return (Err<U>) this;
    }

    /**
     * Returns the issues of this failed result inside {@code Err[...]}, one to a line, as
     * {@link Issues#toString()} writes them. Example: {@code Err[(root): is required]}, or for two
     * issues {@code Err[/name: must not be blank}, a line feed, and {@code /age: is required]}.
     *
     * @return a string of the form {@code Err[path: message]}, with a line for each issue
     */
    @Override
    public String toString() {
        return "Err[" + issues.toString() + "]";
    }
}

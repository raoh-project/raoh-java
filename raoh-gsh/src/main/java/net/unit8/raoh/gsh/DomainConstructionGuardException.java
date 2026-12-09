package net.unit8.raoh.gsh;

import java.io.IOException;
import java.io.InvalidObjectException;
import java.io.ObjectInputStream;
import java.io.Serial;

/**
 * Thrown when a guarded domain object is constructed without going through a Decoder.
 *
 * <p>This exception indicates that within a {@link DomainConstructionScope},
 * a domain object was instantiated directly (via {@code new}) instead of
 * through an allowed decode scope.
 *
 * <p>The exception keeps the class name alone, and its message is made from it whenever it is
 * asked for. A serialized copy keeps the name the same way, and a stream without one is refused.
 */
public class DomainConstructionGuardException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    /** The fully qualified name of the domain class; never {@code null}. */
    private final String className;

    /**
     * Creates a new exception for the given domain class.
     *
     * @param className the fully qualified name of the domain class that was constructed without a Decoder
     */
    public DomainConstructionGuardException(String className) {
        super((String) null);
        this.className = className;
    }

    /**
     * Returns the fully qualified class name of the domain object that triggered this exception.
     *
     * @return the class name
     */
    public String getClassName() {
        return className;
    }

    /**
     * Says which class was constructed outside a decode scope, as {@link #getClassName()} does.
     *
     * @return the message
     */
    @Override
    public String getMessage() {
        return className + " was constructed outside of an allowed decode scope. "
                + "Use a Decoder to create this domain object instead of calling new directly.";
    }

    /** Takes the stream's class name only as a thrown exception could hold it: present. */
    @Serial
    private void readObject(ObjectInputStream in) throws IOException, ClassNotFoundException {
        in.defaultReadObject();
        if (className == null) {
            throw new InvalidObjectException("a guarded construction's class name is missing");
        }
    }
}

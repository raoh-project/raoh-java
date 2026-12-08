package net.unit8.raoh.internal;

import net.unit8.raoh.Issues;
import net.unit8.raoh.Path;
import org.jspecify.annotations.Nullable;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.RandomAccess;

/**
 * The {@code candidates} metadata of a {@code one_of_failed} issue: the issues each candidate
 * failed with, in candidate order.
 *
 * <p>Read as metadata it is the list it has always been, one map per candidate with
 * {@code candidate} (its index) and {@code issues} (its issues as {@link Issues#toJsonList()}
 * writes them). Underneath it keeps the {@link Issues} themselves, so resolving or rebasing the
 * {@code one_of_failed} issue reaches the candidates' issues too.
 *
 * <p>Equality is the list's: two values are equal when they read as equal lists, and a value
 * equals a plain list with the same maps, or a list of metadata Raoh holds with the same maps.
 * What the maps do not show, such as a nested issue's message key or whether its message is
 * custom, takes no part in it. No list or map it reads as can be changed, at any depth, so its
 * hash code, worked out once, stays the list's. Comparing it with a value Raoh holds, and working out its hash
 * code, walk what it reads as with a stack of their own, so the depth of the issues below never
 * reaches the call stack.
 *
 * <p>Not part of Raoh's API. It is public only so that Raoh's other packages can use it, and it
 * may change or go in any release.
 */
public final class CandidateFailures extends AbstractList<Map<String, Object>>
        implements IssueBearingMeta, RandomAccess {

    /** The issues as given, before {@link #prefix} is applied. */
    private final List<Issues> given;

    /** The prefix {@link #rebased(Path)} recorded, not yet applied to {@link #given}. */
    private final Path prefix;

    /** {@link #given} with {@link #prefix} applied, worked out the first time it is read. */
    private @Nullable List<Issues> failures;

    /** The list as read, built the first time it is read. */
    private @Nullable List<Map<String, Object>> projected;

    /** The hash code, worked out the first time it is asked for. */
    private @Nullable Integer hash;

    /**
     * Creates the metadata.
     *
     * @param failures the issues of each candidate, in candidate order
     */
    public CandidateFailures(List<Issues> failures) {
        this(List.copyOf(failures), Path.ROOT);
    }

    private CandidateFailures(List<Issues> given, Path prefix) {
        this.given = given;
        this.prefix = prefix;
    }

    @Override
    public List<Issues> children() {
        List<Issues> children = failures;
        if (children == null) {
            // Path.ROOT is the only empty path; comparing with it avoids building the prefix's
            // segments, which takes time in its length.
            if (prefix == Path.ROOT) {
                children = given;
            } else {
                // One level: an issue below that holds issues of its own records the prefix in
                // turn, so reading this level costs its own issues only.
                var rebased = new ArrayList<Issues>(given.size());
                for (Issues failure : given) {
                    rebased.add(failure.rebase(prefix));
                }
                children = List.copyOf(rebased);
            }
            failures = children;
        }
        return children;
    }

    @Override
    public CandidateFailures rebased(Path prefix) {
        return new CandidateFailures(given, prefix.append(this.prefix));
    }

    @Override
    public CandidateFailures withChildren(List<Issues> children) {
        if (children.size() != given.size()) {
            throw new IllegalArgumentException(
                    "expected " + given.size() + " candidates, got " + children.size());
        }
        return new CandidateFailures(children);
    }

    @Override
    public List<Map<String, Object>> project(List<List<Map<String, Object>>> children) {
        var out = new ArrayList<Map<String, Object>>(children.size());
        for (int i = 0; i < children.size(); i++) {
            out.add(Map.of("candidate", i, "issues", children.get(i)));
        }
        return List.copyOf(out);
    }

    @Override
    public Map<String, Object> get(int index) {
        return read().get(index);
    }

    @Override
    public int size() {
        return given.size();
    }

    @Override
    public boolean equals(@Nullable Object o) {
        return o != null && MetaValues.Order.held(o) ? MetaValues.Order.same(this, o) : super.equals(o);
    }

    @Override
    public int hashCode() {
        Integer h = hash;
        if (h == null) {
            h = MetaValues.Order.hashOfParts(this);
            hash = h;
        }
        return h;
    }

    @Override
    public String toString() {
        return MessageForm.of(this);
    }

    private List<Map<String, Object>> read() {
        List<Map<String, Object>> read = projected;
        if (read == null) {
            List<Issues> failures = children();
            var children = new ArrayList<List<Map<String, Object>>>(failures.size());
            for (Issues failure : failures) {
                // Each map of toJsonList is made for this call, and what it holds cannot be
                // changed; wrapped, none of what the list reads as can be, so its hash code holds.
                List<Map<String, Object>> serialized = failure.toJsonList();
                var held = new ArrayList<Map<String, Object>>(serialized.size());
                for (Map<String, Object> issue : serialized) {
                    held.add(Collections.unmodifiableMap(issue));
                }
                children.add(Collections.unmodifiableList(held));
            }
            read = project(children);
            projected = read;
        }
        return read;
    }
}

package net.unit8.raoh;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * An immutable collection of {@link Issue}s accumulated during decoding.
 *
 * <p>The list is copied when the {@code Issues} is created, so changing the list passed in
 * afterwards does not change it.
 *
 * <p>{@link #add(Issue)} and {@link #merge(Issues)} take time in the issues added, not in the
 * issues already here, when they extend the result of the previous {@code add} or {@code merge}:
 * accumulating n issues one failure at a time takes time in n. Extending an {@code Issues} that
 * was already extended, or putting issues in front with {@code other.merge(this)}, copies this
 * one's issues.
 *
 * @param asList the list of issues
 */
public record Issues(List<Issue> asList) {

    /**
     * Creates the issues, copying {@code asList}.
     *
     * @param asList the list of issues
     * @throws NullPointerException if {@code asList} or one of its issues is {@code null}
     */
    public Issues {
        asList = IssueList.copyOf(asList);
    }

    /** An empty issues instance. */
    public static final Issues EMPTY = new Issues(IssueList.EMPTY);

    /**
     * Returns {@code true} if this collection contains no issues.
     *
     * @return {@code true} if empty
     */
    public boolean isEmpty() {
        return asList.isEmpty();
    }

    /**
     * Returns a new {@code Issues} with the given issue appended.
     *
     * @param i the issue to add
     * @return a new issues instance
     */
    public Issues add(Issue i) {
        return new Issues(((IssueList) asList).append(i));
    }

    /**
     * Merges this issues with another, combining all issues.
     *
     * @param other the other issues to merge
     * @return a new merged issues instance
     */
    public Issues merge(Issues other) {
        if (this.asList.isEmpty()) return other;
        if (other.asList.isEmpty()) return this;
        return new Issues(((IssueList) asList).append((IssueList) other.asList));
    }

    /**
     * Rebases all issue paths by prepending the given prefix, the paths of the issues their
     * metadata holds included (see {@link Issue#rebase(Path)}).
     *
     * @param prefix the path prefix
     * @return a new issues instance with rebased paths
     */
    public Issues rebase(Path prefix) {
        return new Issues(((IssueList) asList).replacedBy(asList.stream().map(i -> i.rebase(prefix)).toList()));
    }

    /**
     * Resolves all issue messages using the given resolver, the issues their metadata holds
     * included (see {@link Issue#resolve(MessageResolver)}).
     *
     * @param resolver the message resolver
     * @return a new issues instance with resolved messages
     */
    public Issues resolve(MessageResolver resolver) {
        if (!IssueTree.anyHoldsIssues(asList)) {
            return new Issues(((IssueList) asList).replacedBy(asList.stream().map(i -> i.resolvedAlone(resolver)).toList()));
        }
        return IssueTree.map(this, i -> i.resolvedAlone(resolver));
    }

    /**
     * Resolves all issue messages using the given resolver and locale.
     *
     * @param resolver the message resolver
     * @param locale   the target locale for the messages
     * @return a new issues instance with resolved messages
     */
    public Issues resolve(MessageResolver resolver, Locale locale) {
        if (!IssueTree.anyHoldsIssues(asList)) {
            return new Issues(((IssueList) asList).replacedBy(
                    asList.stream().map(i -> i.resolvedAlone(resolver, locale)).toList()));
        }
        return IssueTree.map(this, i -> i.resolvedAlone(resolver, locale));
    }

    /**
     * Flattens issues into a map of JSON Pointer paths to lists of error messages.
     *
     * <p>Both the keys and the messages under each key keep the order in which the issues were
     * accumulated: paths appear in first-seen order, and each path's messages in the order they were
     * added. This lets callers render errors in input order rather than an arbitrary one.
     *
     * @return a map from path to error messages, in accumulation order
     */
    public Map<String, List<String>> flatten() {
        return asList.stream()
                .collect(Collectors.groupingBy(
                        i -> i.path().toJsonPointer(),
                        LinkedHashMap::new,
                        Collectors.mapping(Issue::message, Collectors.toList())
                ));
    }

    /**
     * Formats issues as a nested map structure mirroring the input structure,
     * with {@code _errors} keys holding the error messages at each level.
     *
     * <p><strong>Note:</strong> {@code "_errors"} is a reserved key in the output map. If any
     * field in the input schema is literally named {@code "_errors"}, the behaviour of this
     * method is undefined. Use {@link #flatten()} or {@link #toJsonList()} as alternatives.
     *
     * @return a nested map representation of the issues
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> format() {
        Map<String, Object> root = new LinkedHashMap<>();
        for (var issue : asList) {
            List<String> segments = issue.path().segments();
            Map<String, Object> current = root;
            for (String seg : segments) {
                var existing = current.get(seg);
                if (existing instanceof Map<?, ?>) {
                    current = (Map<String, Object>) existing;
                } else {
                    // If existing value is a List (i.e. "_errors" was used as a field name),
                    // create a sibling map to avoid ClassCastException.
                    var next = new LinkedHashMap<String, Object>();
                    current.put(seg, next);
                    current = next;
                }
            }
            var errorsObj = current.get("_errors");
            List<String> errors;
            if (errorsObj instanceof List<?>) {
                errors = (List<String>) errorsObj;
            } else {
                errors = new ArrayList<>();
                current.put("_errors", errors);
            }
            errors.add(issue.message());
        }
        return root;
    }

    /**
     * Converts issues to a list of maps suitable for JSON serialization.
     * Each map contains {@code path}, {@code code}, {@code message}, and {@code meta}.
     *
     * <p>An issue that holds other issues in its metadata, such as a {@code one_of_failed}
     * issue's {@code candidates}, has them written the same way inside its {@code meta}, so the
     * result is made of lists, maps and scalars only, however deep the issues go. A set in the
     * metadata is written as a list, and a {@code Presence} and an {@code Optional} as the Raoh
     * Specification observes them: {@code "absent"}, {@code "null"} or a map of {@code present}
     * to the value; {@code null} or the value.
     *
     * <p>Each map of the list is made for this call, and the caller may change it, such as to
     * remove {@code meta}. The list, and everything a map holds, cannot be changed: the
     * {@code meta} and the issues it holds are the issue's.
     *
     * <p><strong>Security note:</strong> The {@code meta} map may contain raw user-supplied
     * values (e.g., {@code "actual"} from type-mismatch or literal errors). Filter or omit
     * {@code meta} before returning this list in an HTTP response to avoid unintentional
     * information disclosure.
     *
     * @return a list of issue maps
     */
    public List<Map<String, Object>> toJsonList() {
        List<Map<String, Object>> held = IssueTree.project(this);
        var each = new ArrayList<Map<String, Object>>(held.size());
        for (Map<String, Object> issue : held) {
            each.add(new LinkedHashMap<>(issue));
        }
        return Collections.unmodifiableList(each);
    }

    /**
     * Groups issues by their JSON Pointer path.
     *
     * <p>Like {@link #flatten()}, paths appear in first-seen order and the issues under each path
     * keep their accumulation order.
     *
     * @return a map from path to list of issues at that path, in accumulation order
     */
    public Map<String, List<Issue>> groupByPath() {
        return asList.stream()
                .collect(Collectors.groupingBy(
                        i -> i.path().toJsonPointer(),
                        LinkedHashMap::new,
                        Collectors.toList()
                ));
    }

    /**
     * Returns the issues one to a line, each as {@link Issue#toString()} writes it, so that no
     * input can make one issue read as two; no issues are the empty string.
     *
     * @return the lines, separated by a line feed
     */
    @Override
    public String toString() {
        var lines = new StringBuilder();
        String separator = "";
        for (Issue issue : asList) {
            lines.append(separator).append(issue.toString());
            separator = "\n";
        }
        return lines.toString();
    }
}

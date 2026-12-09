# Raoh Decoder Practical Guide

This guide walks you through Raoh's decoders interactively using jetshell, from the basics to patterns commonly found in real-world applications.

---

<!-- souther-section: why-decoders -->
## Why decoders?

In web applications and batch processing, data arriving from the outside world cannot be trusted. HTTP request bodies, CSV files, external API responses, database column values — none of these are guaranteed to satisfy the types and constraints your application expects.

A common approach is to write validation code for each field individually. However, this has several problems:

- **Errors stop at the first failure.** A chain of `if` statements aborts on the first error found, so when both the email address and the age are invalid, only one of them is reported.
- **Conversion and validation are hard to separate.** The pipeline of "receive a string, validate it, convert it to a domain type" tends to scatter across check code and cast code.
- **Error structure is lost.** Communicating which field has which problem to the caller requires custom exception classes or ad-hoc return-value conventions.

**Raoh's decoders solve all three problems at once.**

A decoder is "a function that takes an input value and returns either `Ok[value]` or `Err[errors]`". When you compose multiple decoders with `combine`, errors from all fields accumulate together. Each error is automatically tagged with a path to the offending field (like `/address/zip`). And when decoding succeeds, the value is already converted into a domain type.

```text
External input (Object / Map / JsonNode / JooqRecord)
    ↓  decoder.decode(input)
Ok[domain object]  or  Err[{path: "/email", code: "invalid_format", ...}, ...]
```

Values that pass through the decoder at the boundary can be treated as "already correct" inside the application. This prevents missed validations and ensures domain rules are enforced by types.

This guide progresses from validating primitive values to nested objects, lists, cross-field validation, and real-world business scenarios.

---

<!-- souther-section: setup -->
## 0. Setup

Start [jetshell](https://github.com/kawasima/jetshell) and load Raoh:

```bash
jetshell
/resolve net.unit8.raoh:raoh:0.6.0
import static net.unit8.raoh.decode.ObjectDecoders.*;
import static net.unit8.raoh.decode.map.MapDecoders.*;
import static net.unit8.raoh.decode.Decoders.*;
import net.unit8.raoh.*;
import net.unit8.raoh.decode.map.*;
import java.util.stream.*;
import java.time.*;
```

All subsequent examples assume these imports are in place.
`java.util.*`, `java.math.*`, `java.util.regex.*` etc. are already imported by jetshell's default startup.

---

<!-- souther-section: primitive-values -->
## 1. Decoding primitive values

The smallest unit in Raoh is a decoder that reads a single value. `ObjectDecoders` provides `string()`, `int_()`, `decimal()`, and `bool()` for the corresponding types.

```java
string().decode("hello")
// ==> Ok[hello]

int_().decode(42)
// ==> Ok[42]

bool().decode(true)
// ==> Ok[true]

decimal().decode(19.99)
// ==> Ok[19.99]

double_().decode(3.14)
// ==> Ok[3.14]

float_().decode(2.5f)
// ==> Ok[2.5]

bytes().decode(new byte[]{1, 2, 3})
// ==> Ok[[B@...]  (the byte[] passed in, unchanged)
```

Each method returns a `Decoder<Object, T>`. If the value is not the expected type, a `type_mismatch` error is returned.

```java
int_().decode("not a number")
// ==> Err[(root): expected integer]
```

Boundary modules like `JsonDecoders`, `MapDecoders`, and `JooqRecordDecoders` are all built on top of these primitive decoders.

---

<!-- souther-section: constraints -->
## 2. Adding constraints

Constraints can be chained onto decoders. A violated constraint causes decoding to fail.

<!-- souther-section: string-constraints -->
### String constraints

```java
string().trim().toLowerCase().email().decode("  USER@Example.COM  ")
// ==> Ok[user@example.com]

string().trim().toLowerCase().email().decode("not-email")
// ==> Err[(root): not a valid email]

string().minLength(3).maxLength(20).decode("ab")
// ==> Err[(root): must be at least 3 characters]

string().pattern("^\\d{3}-\\d{4}$").decode("123-4567")
// ==> Ok[123-4567]

string().uuid().decode("550e8400-e29b-41d4-a716-446655440000")
// ==> Ok[550e8400-e29b-41d4-a716-446655440000]
```

<!-- souther-section: normalization -->
### Normalization

`minLength` / `maxLength` / `fixedLength` count code points, but the same が is one code point composed (U+304C) and two decomposed (U+304B U+3099). Decomposed text is not exotic: filenames originating from HFS+, and some macOS, IME and clipboard paths, deliver it in that form. Chaining `normalize()` first makes the count the same whichever form arrives.

```java
String nfd = "か\u3099";   // decomposed が (U+304B U+3099)

string().maxLength(1).decode(nfd)
// ==> Err[(root): must be at most 1 characters]

string().normalize().maxLength(1).decode(nfd)
// ==> Ok[が]
```

The default is NFC; `normalize(Normalizer.Form.NFKC)` selects another form. NFKC also erases the distinction between halfwidth ｱ and fullwidth ア, which suits a search key but not a stored name.

It is a transform like `trim()` and `toLowerCase()`, so it applies in the order written: `maxLength(20).normalize()` checks the length of the input as it arrived, then normalizes.

How much a form unifies differs: NFC and NFD unify canonically equivalent strings and keep compatibility distinctions, while NFKC and NFKD fold compatibility equivalents as well. Under every form a variation sequence (葛 + U+E0101) stays two code points, and counting what a user perceives as one character needs grapheme cluster segmentation, which is a separate thing.

The value is normalized; the arguments of later constraints are not. Java does not normalize string literals, so `oneOf("か\u3099")` keeps its decomposed argument and will not match a value normalized to NFC. Write the literal in the same form, or normalize it explicitly.

<!-- souther-section: uri-url -->
### URI / URL validation

```java
string().uri().decode("file:///tmp/data.csv")
// ==> Ok[file:///tmp/data.csv]

string().url().decode("https://example.com/api")
// ==> Ok[https://example.com/api]

string().url().decode("ftp://example.com")
// ==> Err[(root): not a valid URL]
```

`uri()` accepts RFC 3986 URI syntax of any scheme, subject to the restrictions of the `java.net.URI` it returns, which are listed in the Javadoc of `uri()`. The Raoh Specification's `uri` accepts every RFC 3986 URI, so raoh-java differs from it here on purpose, to return the type Java code holds URIs in. The scheme itself is required, so a relative reference such as `foo/bar` is rejected. `url()` accepts what `uri()` accepts, with the `http` or `https` scheme (in any case) and a non-empty host. The host is the RFC 3986 host rather than a DNS name, so `http://my_host/` is accepted, and `URI#getHost()` returns `null` for it. The length is not limited; put `maxLength()` first, as in `string().maxLength(2048).url()`, to bound it. Both are terminal methods — they produce `URI`, not `String`.

<!-- souther-section: numeric-constraints -->
### Numeric constraints

```java
int_().range(0, 150).decode(25)
// ==> Ok[25]

int_().range(0, 150).decode(300)
// ==> Err[(root): must be between 0 and 150]

int_().positive().decode(-1)
// ==> Err[(root): must be positive]

decimal().scale(4).decode(new BigDecimal("0.1234"))
// ==> Ok[0.1234]
```

<!-- souther-section: temporal-constraints -->
### Temporal constraints

```java
string().date().decode("2025-06-15")
// ==> Ok[2025-06-15]

string().iso8601().decode("2025-06-15T10:30:00Z")
// ==> Ok[2025-06-15T10:30:00Z]

date().after(LocalDate.of(2020, 1, 1)).decode(LocalDate.of(2025, 6, 15))
// ==> Ok[2025-06-15]

date().before(LocalDate.of(2030, 1, 1)).decode(LocalDate.of(2035, 1, 1))
// ==> Err[(root): must be before 2030-01-01]

date().between(LocalDate.of(2020, 1, 1), LocalDate.of(2030, 12, 31)).decode(LocalDate.of(2025, 6, 15))
// ==> Ok[2025-06-15]
```

There is no `past()` or `future()`: a decoder does not read the clock, so the same input always decodes the same way. To compare with the current time, take the time where the request is handled and pass it as a bound:

```java
var now = Instant.parse("2025-06-15T12:00:00Z"); // e.g. clock.instant() where the request is handled
iso8601().before(now).decode(Instant.parse("2025-06-15T11:00:00Z"))
// ==> Ok[2025-06-15T11:00:00Z]
```

<!-- souther-section: coerce -->
### String-to-type conversions (coerce)

In form data and query parameters, numbers and booleans arrive as strings. `toInt()`, `toLong()`, `toDecimal()`, and `toBool()` parse the string and return a typed decoder. Constraints can be chained directly after the conversion.

```java
string().toInt().decode("42")
// ==> Ok[42]

string().toInt().range(0, 150).decode("25")
// ==> Ok[25]

string().toInt().decode("abc")
// ==> Err[(root): expected integer]

string().toLong().decode("9999999999")
// ==> Ok[9999999999]

string().toDecimal().scale(2).decode("19.99")
// ==> Ok[19.99]

string().toDecimal().decode("abc")
// ==> Err[(root): expected decimal]
```

`toBool()` recognises common form-data representations, ASCII case-insensitively.

```java
string().toBool().decode("true")
// ==> Ok[true]

string().toBool().decode("1")
// ==> Ok[true]

string().toBool().decode("no")
// ==> Ok[false]

string().toBool().decode("maybe")
// ==> Err[(root): expected boolean]

// Use isTrue() to enforce agreement (e.g., terms of service)
string().toBool().isTrue().decode("true")
// ==> Ok[true]

string().toBool().isTrue().decode("false")
// ==> Err[(root): must be true]
```

Recognised values: `true`/`1`/`yes`/`on` → `true`, `false`/`0`/`no`/`off` → `false`.

Chain `trim()` before conversion to handle whitespace-padded input.

```java
string().trim().toInt().decode("  42  ")
// ==> Ok[42]
```

---

<!-- souther-section: domain-primitives -->
## 3. Mapping to domain primitives

`map` converts a raw value into a domain-specific type. This is the core of Raoh. By promoting values to domain types at the boundary, only "already validated and converted values" flow inside the application.

```java
record Email(String value) {}
record Age(int value) {}
record UserId(UUID value) {}

var emailDec = string().trim().toLowerCase().email().map(Email::new);
var ageDec = int_().range(0, 150).map(Age::new);
var userIdDec = string().uuid().map(UserId::new);

emailDec.decode("  ALICE@example.com  ")
// ==> Ok[Email[value=alice@example.com]]

ageDec.decode(25)
// ==> Ok[Age[value=25]]

userIdDec.decode("550e8400-e29b-41d4-a716-446655440000")
// ==> Ok[UserId[value=550e8400-e29b-41d4-a716-446655440000]]
```

These decoders can be passed directly to `field()` in boundary modules. `map` only runs on success; on failure, `Err` is returned as-is.

---

<!-- souther-section: objects -->
## 4. Decoding objects — combine + field

From here we switch to `MapDecoders`. Fields are extracted from a `Map<String, Object>` using `field()` and assembled into objects with `combine()`.

`combine` is an applicative composition: errors from each field accumulate independently. This naturally fits the requirement "return all errors at once" in form validation.

```java
record User(UserId id, Email email, Age age) {}

var userDec = combine(
        field("id", string().uuid().map(UserId::new)),
        field("email", string().trim().toLowerCase().email().map(Email::new)),
        field("age", int_().range(0, 150).map(Age::new))
).map(User::new);

userDec.decode(Map.of(
        "id", "550e8400-e29b-41d4-a716-446655440000",
        "email", "alice@example.com",
        "age", 30
))
// ==> Ok[User[id=UserId[...], email=Email[value=alice@example.com], age=Age[value=30]]]
```

With invalid input, errors from all three fields are returned at once — processing is not cut short.

```java
userDec.decode(Map.of("id", "not-uuid", "email", "invalid", "age", 300))
// ==> Err[/id: not a valid UUID
// /email: not a valid email
// /age: must be between 0 and 150]
```

---

<!-- souther-section: nested-objects -->
## 5. Nested objects

Nesting is expressed by passing an object decoder inside `field`. Error paths are automatically composed as `/address/city`.

```java
record Address(String city, String zip) {}
record Customer(String name, Address address) {}

var addressDec = combine(
        field("city", string().nonBlank()),
        field("zip", string().pattern("^\\d{3}-\\d{4}$"))
).map(Address::new);

var customerDec = combine(
        field("name", string().nonBlank()),
        field("address", nested(addressDec))
).map(Customer::new);

customerDec.decode(Map.of(
        "name", "Alice",
        "address", Map.of("city", "Tokyo", "zip", "100-0001")
))
// ==> Ok[Customer[name=Alice, address=Address[city=Tokyo, zip=100-0001]]]

customerDec.decode(Map.of(
        "name", "",
        "address", Map.of("city", "", "zip", "bad")
))
// ==> Err[/name: must not be blank
// /address/city: must not be blank
// /address/zip: invalid format]
```

---

<!-- souther-section: flat -->
## 6. Structuring flat data — flat

DB JOIN results and CSV files often arrive as flat data with all columns at the same level. Using `flat`, you can assemble a structured domain model from this flat input.

Whereas `field("address", nested(addressDec))` in section 5 requires a nested structure in the input, `flat` lets each decoder read its own fields from the same flat input.

```java
record UserName(String first, String last) {}
record Department(String name, String code) {}
record Employee(UserName name, Department dept) {}

var userNameDec = combine(
        field("first_name", string().nonBlank()),
        field("last_name", string().nonBlank())
).map(UserName::new);

var deptDec = combine(
        field("dept_name", string().nonBlank()),
        field("dept_code", string().nonBlank())
).map(Department::new);

// flat(...) lifts a whole-input decoder into a combine component
var employeeDec = combine(flat(userNameDec), flat(deptDec)).map(Employee::new);
```

Pass a flat Map that resembles a JOIN result:

```java
employeeDec.decode(Map.of(
        "first_name", "Alice",
        "last_name", "Smith",
        "dept_name", "Engineering",
        "dept_code", "ENG"
))
// ==> Ok[Employee[name=UserName[first=Alice, last=Smith], dept=Department[name=Engineering, code=ENG]]]
```

With `combine(flat(decA), flat(decB))`, both decoders share the same flat input. In contrast, `field("address", nested(decA))` extracts the value for the `address` key and passes it to `decA`.

A `flat` component reads the input opaquely, so a combiner containing one cannot be made `strict` — see section 17.

If field names collide (e.g., both tables have a `name` column), use SQL aliases to disambiguate before decoding.

```java
// SELECT u.name AS user_name, d.name AS dept_name FROM ...
var userDec2 = field("user_name", string().nonBlank());
var deptDec2 = field("dept_name", string().nonBlank());

combine(userDec2, deptDec2)
        .map((userName, deptName) -> Map.of("user", userName, "dept", deptName))
        .decode(Map.of("user_name", "Alice", "dept_name", "Engineering"))
// ==> Ok[{user=Alice, dept=Engineering}]
```

With a LEFT JOIN, when the joined side does not exist, all JOIN columns become `null`. Use `optionalNullableField` and `Presence` to represent "row was not joined" in a type-safe way.

```java
record EmployeeWithDept(UserName name, Presence<Department> dept) {}

var deptPresenceDec = optionalNullableField("dept_name", string().nonBlank());

var row = new HashMap<String, Object>();
row.put("first_name", "Bob");
row.put("last_name", "Jones");
row.put("dept_name", null);
row.put("dept_code", null);

deptPresenceDec.decode(row)
// ==> Ok[PresentNull[]]  — indicates the row was not joined
```

<!-- souther-section: one-to-many-join -->
### One-to-many JOIN — assembling a parent-child model from flat rows

A one-to-many JOIN query returns a list of flat rows with repeated parent columns. To assemble them into a parent-child domain model like `Order { lines: [OrderLine] }`, decode each row with `flat` and then group by the parent key.

`flat(dec)` lifts a decoder that reads the *same whole input* into a combine component, as opposed to `field(name, dec)`, which reads one named field. A `flat` component reads the input opaquely, so a combiner containing one cannot be made `strict` — there is no way to say which fields the schema covers.

```java
record OrderHeader(String orderId, String customerName) {}
record OrderLine(String productId, int quantity, BigDecimal unitPrice) {}
record OrderWithLines(OrderHeader header, List<OrderLine> lines) {}

// Parent decoder (orders table columns)
var headerDec = combine(
        field("order_id", string().nonBlank()),
        field("customer_name", string().nonBlank())
).map(OrderHeader::new);

// Child decoder (order_lines table columns)
var lineDec = combine(
        field("product_id", string().nonBlank()),
        field("qty", int_().positive()),
        field("unit_price", decimal().positive())
).map(OrderLine::new);

// Decode parent and child from each row simultaneously
var rowDec = combine(
        flat(headerDec),
        flat(lineDec)
).map((h, l) -> Map.entry(h, l));
```

Flat rows simulating a JOIN query result — `order_id` and `customer_name` repeat per row:

```java
// SELECT o.order_id, o.customer_name, l.product_id, l.qty, l.unit_price
// FROM orders o JOIN order_lines l ON o.order_id = l.order_id
var joinRows = List.<Map<String, Object>>of(
        Map.of("order_id", "ORD-001", "customer_name", "Alice", "product_id", "A01", "qty", 2, "unit_price", 1500),
        Map.of("order_id", "ORD-001", "customer_name", "Alice", "product_id", "B02", "qty", 1, "unit_price", 3000),
        Map.of("order_id", "ORD-002", "customer_name", "Bob",   "product_id", "A01", "qty", 5, "unit_price", 1500)
);
```

Decode all rows, group by parent key, and assemble the parent-child model:

```java
var decodedRows = Result.traverse(joinRows, rowDec::decode, Path.of("rows"));
var orders = decodedRows.map(entries ->
        entries.stream()
                .collect(Collectors.groupingBy(
                        Map.Entry::getKey,
                        LinkedHashMap::new,
                        Collectors.mapping(Map.Entry::getValue, Collectors.toList())
                ))
                .entrySet().stream()
                .map(e -> new OrderWithLines(e.getKey(), e.getValue()))
                .toList()
);
orders
// ==> Ok[[OrderWithLines[header=OrderHeader[orderId=ORD-001, ...], lines=[...]], ...]]
```

Key points:

- `nested` decodes parent and child simultaneously from each flat row
- `Result.traverse` accumulates errors from all rows
- `Result.map` + `Collectors.groupingBy` groups by parent key
- Decoding (validation) and grouping (structural transformation) are clearly separated

---

<!-- souther-section: lists -->
## 7. Decoding lists

All elements in a list are checked, and which element failed is reported in an index-tagged path.

```java
record OrderItem(String productId, int quantity) {}

var orderItemDec = combine(
        field("productId", string().nonBlank()),
        field("quantity", int_().positive())
).map(OrderItem::new);

var orderItemsDec = field("items", list(nested(orderItemDec)).nonempty());

orderItemsDec.decode(Map.of("items", List.of(
        Map.of("productId", "A001", "quantity", 3),
        Map.of("productId", "", "quantity", -1)
)))
// ==> Err[/items/1/productId: must not be blank
// /items/1/quantity: must be positive]
```

List constraints beyond `nonempty()`:

```java
field("tags", list(string()).minSize(1).maxSize(10)).decode(Map.of("tags", List.of("a", "b")))
// ==> Ok[[a, b]]

field("tags", list(string()).unique()).decode(Map.of("tags", List.of("a", "b", "a")))
// ==> Err[/tags: must not contain duplicates: [a]]

field("codes", list(string()).fixedSize(3)).decode(Map.of("codes", List.of("X", "Y")))
// ==> Err[/codes: must have exactly 3 elements]
```

The list constraints (`nonempty` / `minSize` / `maxSize` / `fixedSize` / `contains` / `unique`) and the record size constraints each take an optional trailing custom message, like the string/numeric constraints — handy for multi-select form validation:

```java
field("tags", list(string()).minSize(1, "select at least one tag")).decode(Map.of("tags", List.of()))
// ==> Err[/tags: select at least one tag]
```

---

<!-- souther-section: maps -->
## 8. Decoding maps

For dictionary structures with dynamic keys, use `map(decoder)`.

```java
var pricesDec = field("prices", map(decimal().positive()).minSize(1));

pricesDec.decode(Map.of("prices", Map.of("apple", 120, "banana", 80)))
// ==> Ok[{apple=120, banana=80}]
```

<!-- souther-section: json-in-string -->
### Decoding JSON stored in a string

JSON is often kept as a string — a `VARCHAR` column holding JSON, or a JSON body field whose value is itself a JSON string (double-encoded). The naive approach hand-parses with Jackson and swallows the exception:

```java
// Anti-pattern: a parse failure becomes an empty map and the error vanishes
field("params", string()).map(s -> {
    try { return mapper.readValue(s, Map.class); }
    catch (Exception e) { return Map.of(); }   // silent data loss
});
```

A malformed row then decodes as a "valid row with empty params", defeating Raoh's issue-accumulation model.

With `pipe` you can insert the parse step as a decoder that reports failures as issues: string → parse → inner decoder. This example uses Jackson as the parser (`var mapper = new tools.jackson.databind.ObjectMapper();` — already on your classpath if you use raoh-json).

```java
// A decoder that parses a String as JSON, reporting failures as issues instead of swallowing them
Decoder<String, Map<String, Object>> parseJson = (s, path) -> {
    try {
        Map<String, Object> parsed = (Map<String, Object>) mapper.readValue(s, Map.class);
        return Result.ok(parsed);
    } catch (Exception e) {
        return Result.fail(path, "invalid_format", "cannot be parsed as JSON");
    }
};

record Params(String kind, int count) {}
var paramsDec = combine(
        field("kind",  string()),
        field("count", int_())
).map(Params::new);

// "params" is a string column holding JSON
var dec = field("params", string().pipe(parseJson).pipe(paramsDec));

dec.decode(Map.of("params", "{\"kind\":\"like\",\"count\":3}"))
// ==> Ok[Params[kind=like, count=3]]

dec.decode(Map.of("params", "not json"))
// ==> Err[/params: cannot be parsed as JSON]

dec.decode(Map.of("params", "{\"kind\":\"like\"}"))
// ==> Err[/params/count: is required]
```

A parse failure surfaces at the `params` path; a missing inner field surfaces at a **nested path** like `/params/count`. The JSON-in-a-string stays inside the `Result` / `Issues` pipeline end to end — nothing is swallowed.

---

<!-- souther-section: optional-nullable -->
## 9. Optional / Nullable / Three-state fields

The three states — "field absent", "null explicitly sent", "value present" — can be separated at the type level.

```java
// Field required, null not allowed
field("email", string().email()).decode(Map.of("email", "a@b.com"))
// ==> Ok[a@b.com]

// Field required, null allowed
field("nickname", nullable(string())).decode(Map.of("nickname", "alice"))
// ==> Ok[alice]

// Field itself is optional
optionalField("middleName", string()).decode(Map.of())
// ==> Ok[Optional.empty]
```

Three-state values are handled with `optionalNullableField`. The returned `Presence<T>` distinguishes all three states.

```java
optionalNullableField("bio", string()).decode(Map.of("bio", "hello"))
// ==> Ok[Present[value=hello]]

var m = new HashMap<String, Object>(); m.put("bio", null);
optionalNullableField("bio", string()).decode(m)
// ==> Ok[PresentNull[]]

optionalNullableField("bio", string()).decode(Map.of())
// ==> Ok[Absent[]]
```

- `Presence.Present(value)` — value is set
- `Presence.PresentNull` — null was explicitly sent
- `Presence.Absent` — the field itself does not exist

This is useful in PATCH APIs where "clear the value" must be distinguished from "leave unchanged".

```java
record ProfilePatch(Presence<String> nickname, Presence<String> bio) {}

var profilePatchDec = combine(
        optionalNullableField("nickname", string().maxLength(50)),
        optionalNullableField("bio", string().maxLength(500))
).map(ProfilePatch::new);

profilePatchDec.decode(Map.of("nickname", "alice"))
// ==> Ok[ProfilePatch[nickname=Present[value=alice], bio=Absent[]]]
```

---

<!-- souther-section: enums -->
## 10. Decoding enum values

Java enums can be decoded ASCII case-insensitively.

```java
enum Role { ADMIN, MEMBER, GUEST }

field("role", enumOf(Role.class)).decode(Map.of("role", "admin"))
// ==> Ok[ADMIN]

field("role", enumOf(Role.class)).decode(Map.of("role", "ADMIN"))
// ==> Ok[ADMIN]

field("role", withDefault(enumOf(Role.class), Role.MEMBER)).decode(Map.of())
// ==> Ok[MEMBER]
```

---

<!-- souther-section: one-of -->
## 11. Union types — discrimination with oneOf

A pattern for discriminating by a `kind` field and decoding different structures accordingly.

```java
sealed interface Contact {}
record EmailContact(String address) implements Contact {}
record PhoneContact(String number) implements Contact {}

var contactDec = oneOf(
        combine(
                field("kind", literal("email")),
                field("value", string().email())
        ).map((kind, value) -> (Contact) new EmailContact(value)),
        combine(
                field("kind", literal("phone")),
                field("value", string().pattern("^\\d{10,15}$"))
        ).map((kind, value) -> (Contact) new PhoneContact(value))
);

contactDec.decode(Map.of("kind", "email", "value", "a@b.com"))
// ==> Ok[EmailContact[address=a@b.com]]

contactDec.decode(Map.of("kind", "phone", "value", "09012345678"))
// ==> Ok[PhoneContact[number=09012345678]]

contactDec.decode(Map.of("kind", "fax", "value", "123"))
// ==> Err[(root): no variant matched]
```

When no candidate matches, a `no variant matched` error is returned.

<!-- souther-section: discriminate -->
### discriminate — dispatch by field value

When the discriminator field name is fixed, `discriminate()` provides a cleaner alternative to `oneOf()`. List the arms as `variant(tag, decoder)`; each arm can return its own subtype directly. The result type `Decoder<..., Shape>` pins `T = Shape`, so no `(Shape)` up-cast is needed:

```java
sealed interface Shape {}
record Circle(double radius) implements Shape {}
record Rect(double width, double height) implements Shape {}

Decoder<Map<String, Object>, Shape> shapeDec = discriminate("type",
        variant("circle", field("radius", double_().positive()).map(Circle::new).asDecoder()),
        variant("rect", combine(
                field("width", double_().positive()),
                field("height", double_().positive())
        ).map(Rect::new)));

shapeDec.decode(Map.of("type", "circle", "radius", 5.0))
// ==> Ok[Circle[radius=5.0]]

shapeDec.decode(Map.of("type", "rect", "width", 3.0, "height", 4.0))
// ==> Ok[Rect[width=3.0, height=4.0]]

shapeDec.decode(Map.of("type", "hexagon"))
// ==> Err[/type: must be one of [circle, rect]]
```

`discriminate()` reads the field value first and dispatches to the matching decoder — it does not try all candidates like `oneOf()`. This is more efficient and produces clearer error messages. Two variants sharing a tag fail with `IllegalArgumentException` at construction.

`variant` takes a `Decoder`. A `combine(...).map(...)` is one, but a single `field(...)` is a `CombinePart`, so the circle arm turns it into a decoder with `asDecoder()`.

To assemble the variant set at run time, the `Map`-taking form `discriminate("type", Map.of(...))` is still available (there each arm must be up-cast to the supertype). This mirrors `MapEncoders.variant(...)` / `discriminate(...)` on the encode side.

---

<!-- souther-section: cross-field-validation -->
## 12. Cross-field validation — flatMap

Use `flatMap` for consistency checks across multiple fields. Fields are read with `combine`, then domain rules are applied.

```java
record DateRange(LocalDate start, LocalDate end) {
    static Result<DateRange> parse(LocalDate start, LocalDate end) {
        if (!start.isBefore(end)) {
            return Result.fail(Path.ROOT, "invalid_range", "start must be before end");
        }
        return Result.ok(new DateRange(start, end));
    }
}

var dateRangeDec = combine(
        field("start", string().date()),
        field("end", string().date())
).flatMap(DateRange::parse);

dateRangeDec.decode(Map.of("start", "2025-01-01", "end", "2025-12-31"))
// ==> Ok[DateRange[start=2025-01-01, end=2025-12-31]]

dateRangeDec.decode(Map.of("start", "2025-12-31", "end", "2025-01-01"))
// ==> Err[(root): start must be before end]
```

The path of a `Result.fail` returned inside `flatMap` is automatically rebased to the caller's path. If used as `field("period", dateRangeDec)`, the error path becomes `/period`.

`flatMap` only executes the second stage when the first succeeds. Use `Result.map2` (see below) when composing two independent results.

---

<!-- souther-section: conditional-decoding -->
## 13. Conditional decoding — branching on a method field

A case where the decoding method for subsequent fields changes based on the value of one field. Written as a `Decoder<I, T>` lambda, the `method` field is read first and then the remaining fields are switched accordingly.

```java
interface Payment {}
record CreditCard(String number, String expiry) implements Payment {}
record BankTransfer(String bankCode, String accountNumber) implements Payment {}

Decoder<Map<String, Object>, Payment> paymentDec = (in, path) -> {
    var mr = field("method", string()).decode(in, path);
    if (mr instanceof Err<String> e) return Result.err(e.issues());
    return switch (((Ok<String>) mr).value()) {
        case "credit_card" -> combine(
                field("number", string().nonBlank()),
                field("expiry", string().pattern("^\\d{2}/\\d{2}$"))
        ).map((n, e) -> (Payment) new CreditCard(n, e)).decode(in, path);
        case "bank_transfer" -> combine(
                field("bankCode", string().nonBlank()),
                field("accountNumber", string().nonBlank())
        ).map((b, a) -> (Payment) new BankTransfer(b, a)).decode(in, path);
        default -> Result.fail("unsupported_method", "Unknown payment method: " + ((Ok<String>) mr).value());
    };
};

paymentDec.decode(Map.of("method", "credit_card", "number", "4111111111111111", "expiry", "12/26"))
// ==> Ok[CreditCard[number=4111111111111111, expiry=12/26]]

paymentDec.decode(Map.of("method", "bank_transfer", "bankCode", "0001", "accountNumber", "1234567"))
// ==> Ok[BankTransfer[bankCode=0001, accountNumber=1234567]]
```

---

<!-- souther-section: result-map2 -->
## 14. Composing results from different sources — Result.map2

`combine` composes by extracting fields from the same input. To compose two `Result` values obtained from different data sources (different tables, different API responses, etc.), use `Result.map2`.

```java
record PersonalName(String first, String last) {}
record ContactInfo(String email, String phone) {}
record CustomerProfile(PersonalName name, ContactInfo contact) {}

var nameDec = combine(
        field("first", string().nonBlank()),
        field("last", string().nonBlank())
).map(PersonalName::new);

var contactInfoDec = combine(
        field("email", string().email()),
        field("phone", string().nonBlank())
).map(ContactInfo::new);

var nameResult = nameDec.decode(Map.of("first", "Alice", "last", "Smith"));
var contactResult = contactInfoDec.decode(Map.of("email", "a@b.com", "phone", "090-1234-5678"));

Result.map2(nameResult, contactResult, CustomerProfile::new)
// ==> Ok[CustomerProfile[name=PersonalName[...], contact=ContactInfo[...]]]
```

When both fail, errors from both sides are merged. `combine` is "pre-decode" composition; `Result.map2` is "post-decode" composition.

---

<!-- souther-section: result-traverse -->
## 15. Bulk decoding of list elements — Result.traverse

When converting multiple rows to a list of domain objects, `Result.traverse` checks all rows and accumulates errors.

```java
record Order(String orderId, BigDecimal total) {}

var orderDec = combine(
        field("order_id", string().nonBlank()),
        field("total", decimal().nonNegative())
).map(Order::new);

var rows = List.<Map<String, Object>>of(
        Map.of("order_id", "A001", "total", 1000),
        Map.of("order_id", "", "total", -500),
        Map.of("order_id", "A003", "total", 300)
);

Result.traverse(rows, orderDec::decode, Path.of("orders"))
// ==> Err[/orders/1/order_id: must not be blank
// /orders/1/total: must be non-negative]
```

Index-tagged paths (like `/orders/1/order_id`) tell you exactly which row failed.

---

<!-- souther-section: defaults-and-recovery -->
## 16. Default values and recovery

<!-- souther-section: with-default -->
### withDefault — fallback when missing

Applies a default value only when the value is absent or `null`. When the value is present, it is decoded and the result is returned as it is: a present but invalid value is an error.

```java
field("role", withDefault(enumOf(Role.class), Role.MEMBER)).decode(Map.of())
// ==> Ok[MEMBER]

field("role", withDefault(enumOf(Role.class), Role.MEMBER)).decode(Map.of("role", "admin"))
// ==> Ok[ADMIN]

field("role", withDefault(enumOf(Role.class), Role.MEMBER)).decode(Map.of("role", "invalid"))
// ==> Err[/role: ...]
```

`withDefault` looks at the value it is given before the inner decoder runs, and never looks at what the inner decoder returns. Put it inside `field(...)`, where the value is the member's. A `field(...)` is a `CombinePart`, not a `Decoder`, so `withDefault` cannot wrap it. To default a whole input, wrap a decoder of the whole input, such as `withDefault(nested(combine(...).map(...)), fallback)`: a `null` gives `fallback`, and a map with missing members still fails with their `required`.

For a map, absent and `null` both arrive as `null`, and `withDefault` comes from `ObjectDecoders`. For JSON, use `JsonDecoders.withDefault`, which takes a JSON `null` and a missing member. For a jOOQ record, a column holding SQL `NULL` is defaulted, but a column the record does not have is refused with `missing_field` by `field(...)` before the value decoder runs; to default both a missing column and SQL `NULL`, write `optionalField("role", withDefault(enumOf(Role.class), Role.MEMBER)).map(r -> r.orElse(Role.MEMBER))`. `optionalField` alone passes SQL `NULL` to the value decoder, which refuses it with `required`.

<!-- souther-section: recover -->
### recover — fallback from any failure

Absorbs any decoding failure, including invalid values, with a fallback value.

```java
field("pageSize", recover(int_().range(1, 100), 20)).decode(Map.of("pageSize", 999))
// ==> Ok[20]

field("pageSize", recover(int_().range(1, 100), 20)).decode(Map.of())
// ==> Ok[20]
```

Use `withDefault` for "conceptually optional" fields, and `recover` for "must not break no matter what input arrives".

---

<!-- souther-section: strict-mode -->
## 17. Strict mode — rejecting unknown fields

Reject any fields not defined in the schema.

```java
record ApiRequest(String action, int amount) {}

var apiRequestDec = combine(
        field("action", string().nonBlank()),
        field("amount", int_().positive())
).strict(ApiRequest::new);

apiRequestDec.decode(Map.of("action", "transfer", "amount", 100))
// ==> Ok[ApiRequest[action=transfer, amount=100]]

apiRequestDec.decode(Map.of("action", "transfer", "amount", 100, "extra", true))
// ==> Err[/extra: unknown field]
```

---

<!-- souther-section: lazy -->
## 18. Recursive structures — lazy

When a type references itself, use `lazy` to resolve the circular reference.

```java
record Comment(String body, List<Comment> replies) {}

@SuppressWarnings("unchecked")
Decoder<Map<String, Object>, Comment>[] self = new Decoder[1];
self[0] = combine(
        field("body", string().nonBlank()),
        field("replies", withDefault(list(nested(lazy(() -> self[0]))), List.of()))
).map(Comment::new);
var commentDec = self[0];

commentDec.decode(Map.of(
        "body", "top",
        "replies", List.of(
                Map.of("body", "reply1", "replies", List.of()),
                Map.of("body", "reply2", "replies", List.of(
                        Map.of("body", "nested", "replies", List.of())
                ))
        )
))
// ==> Ok[Comment[body=top, replies=[Comment[body=reply1, ...], Comment[body=reply2, ...]]]]
```

A run goes at most 128 `lazy` decoders deep. Replies nested deeper than that stop the run with
`EvaluationLimitExceededException`. The limit bounds recursion through `lazy` alone: it does not
promise that every decoder fits on the stack. The exception is not an
issue: `recover` does not turn it into a fallback, and `oneOf` does not try another candidate.

---

<!-- souther-section: error-handling -->
## 19. Error handling patterns in practice

Raoh errors are structured and can be extracted in multiple representations depending on the use case.

```java
var checkDec = combine(
        field("email", string().email()),
        field("age", int_().range(0, 150))
).map((email, age) -> Map.<String, Object>of("email", email, "age", age));

var result = checkDec.decode(Map.of("email", "bad", "age", 300));
```

<!-- souther-section: flatten -->
### For forms — flatten

A flat map with path as key and a list of messages as value. Maps directly to front-end form validation display.

```java
switch (result) {
    case Err(var issues) -> issues.flatten();
    default -> {}
}
// ==> {/email=[not a valid email], /age=[must be between 0 and 150]}
```

<!-- souther-section: to-json-list -->
### For APIs — toJsonList

Returns each error as a list of objects containing `path`, `code`, `message`, and `meta`. Maps directly to REST API error responses.

```java
switch (result) {
    case Err(var issues) -> issues.toJsonList();
    default -> {}
}
// ==> [{path=/email, code=invalid_format, message=not a valid email, meta={}}, ...]
```

<!-- souther-section: locale-aware-messages -->
### Locale-aware messages

Combined with `ResourceBundleMessageResolver`, you can generate locale-appropriate messages without changing the decoders.

```java
var resolver = new ResourceBundleMessageResolver("messages");
switch (result) {
    case Err(var issues) -> issues.resolve(resolver, Locale.JAPANESE);
    default -> {}
}
```

---

<!-- souther-section: user-registration -->
## 20. Business scenario: User registration API

A real-world example combining the patterns covered so far.

```java
sealed interface ContactMethod {}
record EmailMethod(String address) implements ContactMethod {}
record PhoneMethod(String number) implements ContactMethod {}
record Password(String value) {}
record UserRegistration(Email email, Password password, Role role, List<ContactMethod> contacts) {}

var contactMethodDec = oneOf(
        combine(
                field("kind", literal("email")),
                field("value", string().email())
        ).map((k, v) -> (ContactMethod) new EmailMethod(v)),
        combine(
                field("kind", literal("phone")),
                field("value", string().pattern("^\\d{10,15}$"))
        ).map((k, v) -> (ContactMethod) new PhoneMethod(v))
);

var userRegDec = combine(
        field("email", string().trim().toLowerCase().email().map(Email::new)),
        field("password", string().minLength(8).maxLength(128).map(Password::new)),
        field("role", withDefault(enumOf(Role.class), Role.MEMBER)),
        field("contacts", list(nested(contactMethodDec)).nonempty())
).map(UserRegistration::new);

userRegDec.decode(Map.of(
        "email", "  ALICE@Example.com  ",
        "password", "secureP@ss1",
        "contacts", List.of(
                Map.of("kind", "email", "value", "alice@example.com"),
                Map.of("kind", "phone", "value", "09012345678")
        )
))
// ==> Ok[UserRegistration[email=Email[value=alice@example.com], password=Password[...], role=MEMBER, contacts=[EmailMethod[...], PhoneMethod[...]]]]
```

Verify that all errors accumulate with invalid input:

```java
userRegDec.decode(Map.of(
        "email", "bad",
        "password", "short",
        "contacts", List.of(
                Map.of("kind", "email", "value", "not-email")
        )
))
// ==> Err[/email: not a valid email
// /password: must be at least 8 characters
// /contacts/0: no variant matched]
```

For Spring MVC controllers receiving JSON input, swap in `JsonDecoders` (reference). Take the body as text and read it with `readTree`: binding it to `JsonNode` lets Spring's `ObjectMapper` turn every number with a fraction into a `double` first. `readTree` throws a Jackson `StreamReadException` for a body that is not JSON; `examples/spring` maps it to 400.

```java
// import static net.unit8.raoh.json.JsonDecoders.*;
//
// @PostMapping("/users")
// ResponseEntity<?> register(@RequestBody String body) {
//     return switch (userRegDec.decode(readTree(body))) {
//         case Ok(var reg) -> ResponseEntity.status(201).body(userService.register(reg));
//         case Err(var issues) -> ResponseEntity.badRequest().body(issues.toJsonList());
//     };
// }
```

---

<!-- souther-section: list-to-map -->
## 21. Converting a list to a Map

**Scenario:** When a product master API returns data as `[{"id": "APPLE", "price": 120}, ...]`, you may want to hold it internally as `Map<String, BigDecimal>`. If you repeatedly look up by ID, a list requires linear search each time, so converting to a Map at decode time is natural.

Decode the list with `list()`, then apply `Collectors.toMap` via `map`.

```java
record Product(String id, BigDecimal price) {}

var productDec = combine(
        field("id", string().nonBlank()),
        field("price", decimal().positive())
).map(Product::new);

// Decode the list then convert to a Map
var priceMapDec = field("products",
        list(nested(productDec))
                .map(products -> products.stream()
                        .collect(Collectors.toMap(Product::id, Product::price))));

priceMapDec.decode(Map.of("products", List.of(
        Map.of("id", "APPLE",  "price", new BigDecimal("120")),
        Map.of("id", "BANANA", "price", new BigDecimal("80"))
)))
// ==> Ok[{APPLE=120, BANANA=80}]
```

Duplicate IDs are a domain rule violation. A check can be added with `flatMap`. `Collectors.toMap` throws on duplicate keys, but returning a Raoh error is more user-friendly.

```java
var strictPriceMapDec = field("products",
        list(nested(productDec))
                .flatMap(products -> {
                    var ids = products.stream().map(Product::id).toList();
                    var duplicates = ids.stream()
                            .filter(id -> ids.stream().filter(id::equals).count() > 1)
                            .distinct().toList();
                    if (!duplicates.isEmpty())
                        return Result.fail("duplicate_ids", "duplicate product ids: " + duplicates);
                    return Result.ok(products.stream()
                            .collect(Collectors.toMap(Product::id, Product::price)));
                }));

strictPriceMapDec.decode(Map.of("products", List.of(
        Map.of("id", "APPLE",  "price", new BigDecimal("120")),
        Map.of("id", "APPLE",  "price", new BigDecimal("99"))
)))
// ==> Err[/products: duplicate product ids: [APPLE]]
```

---

<!-- souther-section: remaining-fields -->
## 22. Known fields + collecting remaining fields into a Map

**Scenario:** When handling entities with "fixed attributes + free extension attributes" like products or events, fixed schema fields and dynamic additional attributes coexist in the same Map. For example, in `{"name": "T-shirt", "color": "red", "size": "L"}`, `name` is a required field, while `color` and `size` are extension attributes that vary by category.

The equivalent of Jackson's `@JsonAnySetter` is achieved with `Result.map2`. While `strict` rejects unknown fields, this pattern **collects** them into a `Map`.

```java
record Item(String name, Map<String, String> attrs) {}

// Set of known fields
var knownFields = Set.of("name");

Decoder<Map<String, Object>, Item> itemDec = (in, path) -> {
    // Decode fixed fields
    var nameDec = field("name", string().nonBlank());
    // Collect all remaining fields as String
    Decoder<Map<String, Object>, Map<String, String>> attrsDec = (m, p) -> {
        var attrs = m.entrySet().stream()
                .filter(e -> !knownFields.contains(e.getKey()))
                .collect(Collectors.toMap(
                        Map.Entry::getKey,
                        e -> String.valueOf(e.getValue())));
        return Result.ok(attrs);
    };
    // Use map2 to run both independently and merge errors
    return Result.map2(
            nameDec.decode(in, path),
            attrsDec.decode(in, path),
            Item::new);
};

itemDec.decode(Map.of("name", "T-shirt", "color", "red", "size", "L"))
// ==> Ok[Item[name=T-shirt, attrs={color=red, size=L}]]
```

Using `Result.map2` ensures that fixed field validation errors and remaining field collection run independently. To validate the values of remaining fields with `string()`, pipe each value through `string().decode(e.getValue(), ...)` inside `attrsDec`.

---

<!-- souther-section: password-confirmation -->
## 23. Password confirmation — a classic cross-field validation

**Scenario:** A password change form has two cross-field rules: "new password and confirmation password must match" and "new password must differ from the current password". Neither is a constraint on an individual field; both apply to a combination of multiple field values.

Fields are validated independently with `combine`, then cross-field checks are added with `flatMap`. The rules inside `flatMap` only execute after all preceding validations pass.

```java
record PasswordChange(String current, String newPassword) {}

var passwordChangeDec = combine(
        field("currentPassword", string().nonBlank()),
        field("newPassword",     string().minLength(8).maxLength(128)),
        field("confirmPassword", string().nonBlank())
).flatMap((current, newPw, confirm) -> {
    if (!newPw.equals(confirm))
        return Result.fail("password_mismatch", "newPassword and confirmPassword do not match");
    if (current.equals(newPw))
        return Result.fail("same_password", "new password must differ from current password");
    return Result.ok(new PasswordChange(current, newPw));
});

passwordChangeDec.decode(Map.of(
        "currentPassword", "oldSecret",
        "newPassword",     "newSecret1",
        "confirmPassword", "newSecret1"
))
// ==> Ok[PasswordChange[current=oldSecret, newPassword=newSecret1]]

passwordChangeDec.decode(Map.of(
        "currentPassword", "oldSecret",
        "newPassword",     "short",
        "confirmPassword", "different"
))
// ==> Err[/newPassword: must be at least 8 characters]
// (flatMap is skipped when the first stage fails; the match check only runs when all fields are valid)
```

---

<!-- souther-section: pagination -->
## 24. Pagination / query parameters

**Scenario:** A search API receives query parameters like `page`, `size`, and `sort`. These have two dimensions: "default value when omitted" and "policy for malformed values". Typically, `page` should explicitly error on negative numbers, while `size` and `sort` should fall back to a safe default and continue operating even with slightly wrong values.

Using `withDefault` (fallback only when missing) and `recover` (fallback from any failure) enables explicit control of resilience per parameter.

```java
enum SortOrder { ASC, DESC }
record PageRequest(int page, int size, SortOrder order) {}

var pageRequestDec = combine(
        // page: default 0 when absent, but negative is an explicit error
        field("page", withDefault(int_().range(0, Integer.MAX_VALUE), 0)),
        // size: both absent and malformed fall back to 20
        field("size", recover(withDefault(int_().range(1, 100), 20), 20)),
        // order: both absent and invalid fall back to ASC
        field("sort", recover(withDefault(enumOf(SortOrder.class), SortOrder.ASC), SortOrder.ASC))
).map(PageRequest::new);

// Normal request
pageRequestDec.decode(Map.of("page", 2, "size", 50, "sort", "desc"))
// ==> Ok[PageRequest[page=2, size=50, order=DESC]]

// All parameters omitted — defaults are used
pageRequestDec.decode(Map.of())
// ==> Ok[PageRequest[page=0, size=20, order=ASC]]

// size out of range — recovered by fallback
pageRequestDec.decode(Map.of("size", 9999))
// ==> Ok[PageRequest[page=0, size=20, order=ASC]]

// negative page — explicit error as per specification
pageRequestDec.decode(Map.of("page", -1))
// ==> Err[/page: must be between 0 and 2147483647]
```

`withDefault` expresses "this field is conceptually optional, but if sent it must be valid". `recover` expresses "must operate safely no matter what value arrives".

---

<!-- souther-section: amount-currency -->
## 25. Amount and currency cross-field validation

**Scenario:** Payment systems and accounting often receive amount and currency code pairs. Amount validity differs by currency: JPY allows no decimal places, USD/EUR allow up to 2. This rule cannot be determined from individual fields alone — it requires both fields together, making it a cross-field rule.

```java
enum Currency { JPY, USD, EUR }
record Money(BigDecimal amount, Currency currency) {}

var moneyDec = combine(
        field("amount",   decimal()),
        field("currency", enumOf(Currency.class))
).flatMap((amount, currency) -> {
    // Maximum decimal places allowed per currency
    int maxScale = switch (currency) {
        case JPY -> 0;
        case USD, EUR -> 2;
    };
    if (amount.scale() > maxScale)
        return Result.fail("invalid_scale",
                currency + " does not allow more than " + maxScale + " decimal places");
    if (amount.compareTo(BigDecimal.ZERO) < 0)
        return Result.fail("negative_amount", "amount must not be negative");
    return Result.ok(new Money(amount, currency));
});

moneyDec.decode(Map.of("amount", new BigDecimal("1000"), "currency", "jpy"))
// ==> Ok[Money[amount=1000, currency=JPY]]

moneyDec.decode(Map.of("amount", new BigDecimal("10.5"), "currency", "jpy"))
// ==> Err[(root): JPY does not allow more than 0 decimal places]

moneyDec.decode(Map.of("amount", new BigDecimal("9.99"), "currency", "usd"))
// ==> Ok[Money[amount=9.99, currency=USD]]
```

---

<!-- souther-section: csv-import -->
## 26. CSV import — accumulating errors with row numbers

**Scenario:** Bulk member registration or data migration often involves uploading a CSV file. Rather than stopping at the first error, checking all rows and reporting "email on row 2 is invalid, age on row 4 is out of range" all at once is friendlier to users. `Result.traverse` fits this pattern.

```java
record MemberImport(String email, String name, int age) {}

var memberDec = combine(
        field("email", string().trim().toLowerCase().email()),
        field("name",  string().trim().nonBlank().maxLength(100)),
        field("age",   int_().range(0, 150))
).map(MemberImport::new);

// Assume CSV is parsed into a list of Maps
var rows = List.<Map<String, Object>>of(
        Map.of("email", "alice@example.com", "name", "Alice", "age", 30),
        Map.of("email", "bad-email",          "name", "",      "age", 200),
        Map.of("email", "bob@example.com",   "name", "Bob",   "age", 25),
        Map.of("email", "also-bad",           "name", "Carol", "age", -1)
);

var result = Result.traverse(rows, memberDec::decode, Path.of("rows"));
switch (result) {
    case Ok(var members) -> System.out.println("Imported: " + members.size());
    case Err(var issues) -> issues.flatten().forEach((path, msgs) ->
            System.out.println(path + ": " + msgs));
}
// /rows/1/email: [not a valid email]
// /rows/1/name:  [is required]
// /rows/1/age:   [must be between 0 and 150]
// /rows/3/email: [not a valid email]
// /rows/3/age:   [must be between 0 and 150]
```

Row numbers are included in the paths, so you can return directly to users which rows have problems in the UI or error report. Even when errors span multiple rows, a single decode call collects all of them.

---

<!-- souther-section: configuration-files -->
## 27. Decoding configuration files — nested structure + withDefault

**Scenario:** When loading application configuration files (YAML/TOML parsed into a Map), required and optional sections coexist: "DB connection is required, but cache settings should use defaults if absent", "log level defaults to INFO if omitted". Decoding with type safety lets you detect configuration errors at application startup.

```java
record DbConfig(String host, int port, String database) {}
record CacheConfig(String host, int port, int ttlSeconds) {}
record AppConfig(DbConfig db, CacheConfig cache, String logLevel) {}

var dbConfigDec = combine(
        field("host",     string().nonBlank()),
        field("port",     withDefault(int_().range(1, 65535), 5432)),
        field("database", string().nonBlank())
).map(DbConfig::new);

var cacheConfigDec = combine(
        field("host",       withDefault(string().nonBlank(), "localhost")),
        field("port",       withDefault(int_().range(1, 65535), 6379)),
        field("ttlSeconds", withDefault(int_().positive(), 300))
).map(CacheConfig::new);

var appConfigDec = combine(
        field("db",    nested(dbConfigDec)),
        // cache section itself is optional — use default config if absent
        field("cache", withDefault(nested(cacheConfigDec),
                new CacheConfig("localhost", 6379, 300))),
        field("logLevel", withDefault(string().nonBlank(), "INFO"))
).map(AppConfig::new);

// Only db specified — others use defaults
appConfigDec.decode(Map.of(
        "db", Map.of("host", "db.example.com", "database", "myapp")
))
// ==> Ok[AppConfig[db=DbConfig[host=db.example.com, port=5432, database=myapp],
//                  cache=CacheConfig[host=localhost, port=6379, ttlSeconds=300],
//                  logLevel=INFO]]

// db host is empty — detected as an error at startup
appConfigDec.decode(Map.of(
        "db", Map.of("host", "", "database", "myapp")
))
// ==> Err[/db/host: must not be blank]
```

Running the configuration decoder at application startup lets you catch missing environment variables and type mismatches before they reach production code.

<!-- souther-section: tuples -->
## 28. Tuple types — lightweight result containers

When you use `combine(...).map(...)`, you normally define a dedicated record for the result.
If the combined value is only used in a single `switch` expression and does not warrant its own type,
you can use the built-in `Tuple2` through `Tuple8` types instead:

```java
import net.unit8.raoh.decode.combinator.Tuple2;

var dec = combine(
        field("name", string()),
        field("age", int_())
).map(Tuple2::new);

switch (dec.decode(input)) {
    case Ok(Tuple2(var name, var age)) -> {
        // name: String, age: Integer — fully validated
    }
    case Err(var issues) -> { /* handle errors */ }
}
```

For more fields, use `Tuple3` through `Tuple8`:

```java
import net.unit8.raoh.decode.combinator.Tuple4;

var dec = combine(
        field("customerId", long_()),
        field("items", list(string())),
        field("address", string()),
        field("desiredDeliveryDate", string().date())
).map(Tuple4::new);

switch (dec.decode(input)) {
    case Ok(Tuple4(var customerId, var items, var address, var date)) -> {
        // all four values available here
    }
    case Err(var issues) -> { /* handle errors */ }
}
```

Tuple elements are accessed as `_1`, `_2`, ... `_8` when not using pattern matching.

---

<!-- souther-section: encoding -->
## 29. Encoding — domain objects to Map

Raoh also provides encoders that perform the reverse operation: converting domain objects into `Map<String, Object>` for JDBC binding, JSON serialization, or other boundary output.

```java
import static net.unit8.raoh.encode.MapEncoders.*;
import static net.unit8.raoh.encode.ObjectEncoders.*;

record ItemId(long value) {}
record Item(ItemId id, String name, BigDecimal price) {}

Encoder<Item, Map<String, Object>> ITEM_ENCODER = object(
        property("id",    Item::id,    long_().contramap(ItemId::value)),
        property("name",  Item::name,  string()),
        property("price", Item::price, decimal())
);

Map<String, Object> row = ITEM_ENCODER.encode(new Item(new ItemId(42L), "Widget", new BigDecimal("9.99")));
// {id=42, name=Widget, price=9.99}
```

The encoder API mirrors the decoder side:

| Decoder | Encoder |
| --- | --- |
| `field("name", string())` | `property("name", T::name, string())` |
| `combine(...).map(T::new)` | `object(property(...), ...)` |
| `nested(subDecoder)` | `nested(subEncoder)` |
| `list(elementDecoder)` | `list(elementEncoder)` |
| `nullable(dec)` | `nullableProperty("x", T::x, enc)` |
| `withDefault(dec, v)` | `propertyWithDefault("x", T::x, enc, v)` |

<!-- souther-section: encoding-nullable -->
## 30. Encoding — nullableProperty and propertyWithDefault

Null handling lives in the property layer, not inside the encoder. Value encoders (such as
`string()`) always receive a non-null value, mirroring `field` / `optionalField` on the decoder side.

Use `nullableProperty` for a getter that may return null; when it does, the value encoder is not
invoked and null is written to the map:

```java
nullableProperty("description", Item::description, string())
// getter null → null in output
```

Use `propertyWithDefault` when null should be replaced with a default:

```java
propertyWithDefault("tags", Article::tags, list(nested(TAG_ENCODER)), List.of())
// getter null → [] in output
```

<!-- souther-section: null-analysis -->
### One line for consumers running null analysis

If your own code is `@NullMarked` and you run strict null analysis (Eclipse JDT / ecj,
NullAway, IntelliJ), you may see "unchecked conversion to `@NonNull`" warnings at the boundary
with raoh. These are not nullness defects — they are the well-known interop noise between a
`@NullMarked` module and non-null-annotated JDK / library types. raoh itself silences them with
one line in its `.settings/org.eclipse.jdt.core.prefs`:

```
org.eclipse.jdt.core.compiler.problem.nullUncheckedConversion=ignore
```

For a batch ecj build, pass this key via `-properties`. Genuine null-contract violations
(`nullSpecViolation`) stay enabled.

<!-- souther-section: encoding-nested -->
## 31. Encoding — nested objects

Use `nested()` to embed structured encoders inside a parent, and `list()` to encode collections:

```java
Encoder<Order, Map<String, Object>> ORDER_ENCODER = object(
        property("id",        Order::id,        long_()),
        property("customer",  Order::customer,  nested(CUSTOMER_ENCODER)),
        property("items",     Order::items,     list(nested(ITEM_ENCODER)))
);
```

<!-- souther-section: encoding-discriminate -->
## 32. Encoding — discriminate (tagged unions)

Encode a sealed interface (tagged union) with `discriminate()`, which selects a variant by the value's runtime type and writes the discriminator tag into the output. It mirrors the decoder-side `discriminate()` (section 11): the decoder reads the tag from the input data, while the encoder chooses the tag from the value's type.

```java
sealed interface Shape permits Circle, Rect {}
record Circle(double radius) implements Shape {}
record Rect(double width, double height) implements Shape {}

Encoder<Circle, Map<String, Object>> CIRCLE_ENCODER =
        object(property("radius", Circle::radius, double_()));
Encoder<Rect, Map<String, Object>> RECT_ENCODER = object(
        property("width",  Rect::width,  double_()),
        property("height", Rect::height, double_()));

Encoder<Shape, Map<String, Object>> SHAPE_ENCODER = discriminate("type",
        variant(Circle.class, "circle", CIRCLE_ENCODER),
        variant(Rect.class,   "rect",   RECT_ENCODER));

SHAPE_ENCODER.encode(new Circle(2.0));
// => {type=circle, radius=2.0}
```

Declare each variant with `variant(type, tag, encoder)`. The tag is injected first and is authoritative, so variant encoders do not write it themselves. Dispatch is by exact `getClass()` match, which fits a sealed hierarchy whose permitted types are records or final classes. Since encoding is a total function, passing an unregistered type throws `IllegalArgumentException` (asymmetric with the decoder, which returns a `not_allowed` error).

# Raohデコーダー実践ガイド

このガイドは jetshell を使ってRaohのデコーダーをインタラクティブに学ぶためのチュートリアルです。基礎から始めて、実業務で頻出するパターンまで順を追って説明します。

---

<!-- souther-section: why-decoders -->
## なぜデコーダーなのか？

Webアプリケーションやバッチ処理では、外部からやってくるデータを信頼することはできません。HTTPリクエストのボディ、CSVファイル、外部APIのレスポンス、データベースのカラム値——これらはどれも、アプリケーションが期待する型や制約を満たしている保証がありません。

典型的な対処として、各フィールドを個別にバリデーションするコードを書くことが多いでしょう。しかし、この方法にはいくつかの問題があります。

- **エラーが途中で止まる。** `if` 文の連鎖では、最初に見つかったエラーで処理が打ち切られ、「メールアドレスも年齢も不正」という場合に一方しか報告できません。
- **変換とバリデーションが分離しにくい。** 「文字列を受け取って検証し、ドメイン型に変換する」という一連の作業が、チェック処理とキャスト処理に分散しがちです。
- **エラーの構造が失われる。** どのフィールドのどんな問題かを呼び出し元に伝えるために、独自の例外クラスや戻り値の規約を設けることになります。

**Raohのデコーダーは、これら3つの問題を同時に解決します。**

デコーダーは「入力値を受け取り、`Ok[値]` か `Err[エラー群]` を返す関数」です。`combine` を使って複数のデコーダーを合成すると、全フィールドのエラーが一度に蓄積されます。エラーにはフィールドへのパス（`/address/zip` のような）が自動的に付与されます。そしてデコードが成功した時点で、値はすでにドメイン型に変換済みです。

```text
外部入力 (Object / Map / JsonNode / JooqRecord)
    ↓  decoder.decode(input)
Ok[ドメインオブジェクト]  または  Err[{path: "/email", code: "invalid_format", ...}, ...]
```

境界でデコードを通過した値は、アプリケーションの内側では「すでに正しい」ものとして扱えます。バリデーション漏れを防ぎ、型によってドメインルールが保証されます。

このガイドでは、プリミティブ値の検証から始めて、ネストしたオブジェクト、リスト、クロスフィールドバリデーション、実業務のシナリオまでを段階的に学びます。

---

<!-- souther-section: setup -->
## 0. 準備

[jetshell](https://github.com/kawasima/jetshell) を起動してRaohを読み込みます。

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

以降のサンプルでは、上記のimportが完了していることを前提としています。`/resolve` コマンドでMavenリポジトリから直接取得することもできます（jetshellのバージョンによって対応が異なります）。

---

<!-- souther-section: primitive-values -->
## 1. プリミティブ値のデコード

Raohの最小単位は、単一の値を読み取るデコーダーです。`ObjectDecoders` の `string()`, `int_()`, `decimal()`, `bool()` がそれぞれの型に対応しています。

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
// ==> Ok[[B@...]  （渡した byte[] がそのまま返る）
```

各メソッドは `Decoder<Object, T>` を返します。期待する型でなければ `type_mismatch` エラーになります。

```java
int_().decode("not a number")
// ==> Err[(root): expected integer]
```

`JsonDecoders`, `MapDecoders`, `JooqRecordDecoders` などの境界モジュールは、すべてこのプリミティブデコーダーの上に構築されています。

---

<!-- souther-section: constraints -->
## 2. 制約の付与

デコーダーにはチェーンで制約を付けられます。制約に違反するとデコード失敗になります。

<!-- souther-section: string-constraints -->
### 文字列の制約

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
### 正規化

`minLength` / `maxLength` / `fixedLength` はコードポイントで数えますが、同じ「が」でも合成済み（U+304C）と分解済み（U+304B U+3099）ではコードポイント数が違います。HFS+ 由来のファイル名や、macOS 上の一部の経路、IME、クリップボードから、分解形のテキストが届くことがあります。`normalize()` を前に挟むと、どちらの形で届いても同じ数え方になります。

```java
String nfd = "か\u3099";   // 「が」の分解形（U+304B U+3099）

string().maxLength(1).decode(nfd)
// ==> Err[(root): must be at most 1 characters]

string().normalize().maxLength(1).decode(nfd)
// ==> Ok[が]
```

デフォルトは NFC で、`normalize(Normalizer.Form.NFKC)` のように形式を指定することもできます。NFKC は半角ｱと全角アの区別まで消すので、検索キーには向きますが、名前を保存する用途には向きません。

`trim()` や `toLowerCase()` と同じ変換なので、書いた順に効きます。`maxLength(20).normalize()` と書けば、届いたままの形で長さを検査してから正規化します。

同一化される範囲は指定した形式によって異なります。NFC と NFD は正準等価な文字列を揃え、NFKC と NFKD は互換等価な文字列も揃えます。どの形式であっても異体字セレクタ（葛 + U+E0101）は2コードポイントのままですし、ユーザーが1文字と認識する単位で数えたい場合は書記素クラスタの分割が必要で、これは正規化とは別の処理です。

なお、正規化されるのは値だけで、後続の制約に渡す引数は正規化されません。Java は文字列リテラルを正規化しないので、`oneOf("か\u3099")` と書けば引数は分解形のままで、NFC に正規化された値とはマッチしません。リテラルは同じ形式で書くか、明示的に正規化してください。

<!-- souther-section: uri-url -->
### URI / URL バリデーション

```java
string().uri().decode("file:///tmp/data.csv")
// ==> Ok[file:///tmp/data.csv]

string().url().decode("https://example.com/api")
// ==> Ok[https://example.com/api]

string().url().decode("ftp://example.com")
// ==> Err[(root): not a valid URL]
```

`uri()` は RFC 3986 の URI 構文を受け入れ、`java.net.URI` を返します。ただし `java.net.URI` で保持できない形は受け付けません。その一覧は `uri()` の Javadoc にあります。Raoh Specification の `uri` は RFC 3986 の URI をすべて受け付けますが、raoh-java は Java のコードが URI を持つ型を返すために、ここを意図して仕様と違えています。スキームの種類は問いませんが、スキームがあることは必須なので、`foo/bar` のような相対参照は拒否します。`url()` は `uri()` が受け付けるもののうち、`http` または `https` スキーム（大文字小文字は区別しません）と空でないホストを持つものを受け付けます。ホストは DNS 名ではなく RFC 3986 の host なので `http://my_host/` も通りますが、このとき `URI#getHost()` は `null` を返します。長さは制限しないので、上限が必要なら `string().maxLength(2048).url()` のように前に `maxLength()` を置いてください。どちらも終端メソッドで、`String` ではなく `URI` を返します。

<!-- souther-section: numeric-constraints -->
### 数値の制約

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
### 日時の制約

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

`past()` や `future()` はありません。デコーダーは時計を読まないので、同じ入力はいつも同じ結果になります。現在時刻と比べたいときは、リクエストを処理する場所で時刻を取得し、境界値として渡します。

```java
var now = Instant.parse("2025-06-15T12:00:00Z"); // 例: リクエストを処理する場所で clock.instant()
iso8601().before(now).decode(Instant.parse("2025-06-15T11:00:00Z"))
// ==> Ok[2025-06-15T11:00:00Z]
```

<!-- souther-section: coerce -->
### 文字列からの型変換（coerce）

フォームデータやクエリパラメータでは、数値や真偽値もすべて文字列として届きます。`toInt()`, `toLong()`, `toDecimal()`, `toBool()` を使うと、文字列をパースして型付きデコーダーに変換できます。変換後はそのまま制約をチェーンできます。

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

`toBool()` はフォームデータでよく使われる文字列を、ASCII の大文字小文字を区別せずに認識します。

```java
string().toBool().decode("true")
// ==> Ok[true]

string().toBool().decode("1")
// ==> Ok[true]

string().toBool().decode("no")
// ==> Ok[false]

string().toBool().decode("maybe")
// ==> Err[(root): expected boolean]

// isTrue() で「利用規約への同意」を強制
string().toBool().isTrue().decode("true")
// ==> Ok[true]

string().toBool().isTrue().decode("false")
// ==> Err[(root): must be true]
```

`toBool()` が認識する値: `true`/`1`/`yes`/`on` → `true`、`false`/`0`/`no`/`off` → `false`。

前段で `trim()` を挟むと、ホワイトスペース付きの入力にも対応できます。

```java
string().trim().toInt().decode("  42  ")
// ==> Ok[42]
```

---

<!-- souther-section: domain-primitives -->
## 3. ドメインプリミティブへの変換

`map` を使うと、生の値をドメイン固有の型に変換できます。これがRaohの核心です。境界でドメイン型に昇格させることで、アプリケーションの内側では「すでに検証済み・変換済みの値」だけが流通します。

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

これらのデコーダーは境界モジュールの `field()` にそのまま渡せます。`map` はデコード成功時のみ実行されます。失敗時はそのまま `Err` が返ります。

---

<!-- souther-section: objects -->
## 4. オブジェクトのデコード — combine + field

ここから `MapDecoders` に切り替えます。`Map<String, Object>` を入力として `field()` と `combine()` でオブジェクトを組み立てます。

```java
import static net.unit8.raoh.decode.map.MapDecoders.*
```

`combine` はapplicative合成であり、各フィールドのエラーが独立に蓄積されます。フォームバリデーションで「全エラーを一度に返したい」という要件に自然にフィットします。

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

不正な入力では、3フィールドすべてのエラーが一度に返ります。途中で打ち切られません。

```java
userDec.decode(Map.of("id", "not-uuid", "email", "invalid", "age", 300))
// ==> Err[/id: not a valid UUID
// /email: not a valid email
// /age: must be between 0 and 150]
```

---

<!-- souther-section: nested-objects -->
## 5. ネストしたオブジェクト

`field` の中にオブジェクトデコーダーを渡すだけでネスト構造を表現できます。エラーパスは自動的に `/address/city` のように合成されます。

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
## 6. フラットデータの構造化 — flat

DBのJOIN結果やCSVでは、すべてのカラムが同一階層に並んだフラットな形式で届きます。`flat` を使うと、このフラットデータから構造化されたドメインモデルを組み立てられます。

セクション5の `field("address", nested(addressDec))` が入力にネスト構造を要求するのに対し、`flat` を使うと同じフラット入力の中から各デコーダーがそれぞれのフィールドを読み取ります。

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

// combine に直接渡すとフラット入力を共有してデコードする
var employeeDec = combine(flat(userNameDec), flat(deptDec)).map(Employee::new);
```

JOINの結果をイメージしたフラットなMapを渡します。

```java
employeeDec.decode(Map.of(
        "first_name", "Alice",
        "last_name", "Smith",
        "dept_name", "Engineering",
        "dept_code", "ENG"
))
// ==> Ok[Employee[name=UserName[first=Alice, last=Smith], dept=Department[name=Engineering, code=ENG]]]
```

`combine(flat(decA), flat(decB))` では、両デコーダーが同じフラット入力を参照します。一方 `field("address", nested(decA))` は入力から `address` キーの値を取り出してから `decA` に渡します。

`flat` 成分は入力を不透明に読むので、これを含む combiner は `strict` にできません。セクション17を参照してください。

フィールド名が衝突する場合（両テーブルに `name` がある等）は、SQLのエイリアスで区別してからデコードします。

```java
// SELECT u.name AS user_name, d.name AS dept_name FROM ...
var userDec2 = field("user_name", string().nonBlank());
var deptDec2 = field("dept_name", string().nonBlank());

combine(userDec2, deptDec2)
        .map((userName, deptName) -> Map.of("user", userName, "dept", deptName))
        .decode(Map.of("user_name", "Alice", "dept_name", "Engineering"))
// ==> Ok[{user=Alice, dept=Engineering}]
```

LEFT JOINで結合先が存在しない場合、JOINカラムがすべて `null` になります。`optionalNullableField` と `Presence` で「行がJOINされなかった」を型安全に表現できます。

```java
record EmployeeWithDept(UserName name, Presence<Department> dept) {}

var deptPresenceDec = optionalNullableField("dept_name", string().nonBlank());

var row = new HashMap<String, Object>();
row.put("first_name", "Bob");
row.put("last_name", "Jones");
row.put("dept_name", null);
row.put("dept_code", null);

deptPresenceDec.decode(row)
// ==> Ok[PresentNull[]]  — JOINされなかったことを示す
```

<!-- souther-section: one-to-many-join -->
### 1対多 JOIN — フラット行から親子モデルへの組み上げ

DBの1対多JOINクエリは、親カラムが重複したフラット行のリストを返します。これを `Order { lines: [OrderLine] }` のような親子ドメインモデルに組み上げるには、`flat` で各行をデコードした後、親キーでグルーピングします。

`flat(dec)` は、**同じ入力全体**を読むデコーダーを combine の成分に持ち上げます。1つの名前付きフィールドを読む `field(name, dec)` との対比です。`flat` 成分は入力を不透明に読むため、これを含む combiner は `strict` にできません。スキーマがどのフィールドを覆うか言えないからです。

```java
record OrderHeader(String orderId, String customerName) {}
record OrderLine(String productId, int quantity, BigDecimal unitPrice) {}
record OrderWithLines(OrderHeader header, List<OrderLine> lines) {}
// 親デコーダー（ordersテーブルのカラム）
var headerDec = combine(
        field("order_id", string().nonBlank()),
        field("customer_name", string().nonBlank())
).map(OrderHeader::new);
// 子デコーダー（order_linesテーブルのカラム）
var lineDec = combine(
        field("product_id", string().nonBlank()),
        field("qty", int_().positive()),
        field("unit_price", decimal().positive())
).map(OrderLine::new);
// 1行ごとに親と子を同時にデコード
var rowDec = combine(
        flat(headerDec),
        flat(lineDec)
).map((h, l) -> Map.entry(h, l));
```

JOINクエリの結果をイメージしたフラット行です。`order_id` と `customer_name` が行ごとに重複しています。

```java
// SELECT o.order_id, o.customer_name, l.product_id, l.qty, l.unit_price
// FROM orders o JOIN order_lines l ON o.order_id = l.order_id
var joinRows = List.<Map<String, Object>>of(
        Map.of("order_id", "ORD-001", "customer_name", "Alice", "product_id", "A01", "qty", 2, "unit_price", 1500),
        Map.of("order_id", "ORD-001", "customer_name", "Alice", "product_id", "B02", "qty", 1, "unit_price", 3000),
        Map.of("order_id", "ORD-002", "customer_name", "Bob",   "product_id", "A01", "qty", 5, "unit_price", 1500)
);
```

各行をデコードし、親キーでグルーピングして親子モデルを組み立てます。

```java
// 全行をデコード
var decodedRows = Result.traverse(joinRows, rowDec::decode, Path.of("rows"));
// 親キーでグルーピング → OrderWithLines に組み上げ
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
// ==> Ok[[OrderWithLines[header=OrderHeader[orderId=ORD-001, ...], lines=[OrderLine[...A01...], OrderLine[...B02...]]], OrderWithLines[header=OrderHeader[orderId=ORD-002, ...], lines=[OrderLine[...A01...]]]]]
```

ポイント:

- `nested` でフラット行から親・子を同時デコード
- `Result.traverse` で全行のエラーを蓄積
- `Result.map` + `Collectors.groupingBy` で親キー単位にグルーピング
- デコード（検証）とグルーピング（構造変換）が明確に分離される

---

<!-- souther-section: lists -->
## 7. リストのデコード

リスト内の全要素が検査され、どの要素で失敗したかがインデックス付きのパスで報告されます。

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

`nonempty()` 以外のリスト制約:

```java
field("tags", list(string()).minSize(1).maxSize(10)).decode(Map.of("tags", List.of("a", "b")))
// ==> Ok[[a, b]]

field("tags", list(string()).unique()).decode(Map.of("tags", List.of("a", "b", "a")))
// ==> Err[/tags: must not contain duplicates: [a]]

field("codes", list(string()).fixedSize(3)).decode(Map.of("codes", List.of("X", "Y")))
// ==> Err[/codes: must have exactly 3 elements]
```

リスト制約（`nonempty` / `minSize` / `maxSize` / `fixedSize` / `contains` / `unique`）とレコードのサイズ制約は、末尾に任意のカスタムメッセージを取る overload を持ちます（数値・文字列の制約と同様）。マルチセレクトのフォーム検証などで有用です:

```java
field("tags", list(string()).minSize(1, "タグは1つ以上選んでください")).decode(Map.of("tags", List.of()))
// ==> Err[/tags: タグは1つ以上選んでください]
```

---

<!-- souther-section: maps -->
## 8. マップのデコード

キーが動的な辞書構造には `map(decoder)` を使います。

```java
var pricesDec = field("prices", map(decimal().positive()).minSize(1));

pricesDec.decode(Map.of("prices", Map.of("apple", 120, "banana", 80)))
// ==> Ok[{apple=120, banana=80}]
```

<!-- souther-section: json-in-string -->
### 文字列に格納された JSON をデコードする

JSON を文字列として持つケースはよくあります。`VARCHAR` カラムに JSON を保存する、あるいは JSON ボディのフィールド値自体が JSON 文字列（二重エンコード）になっている、といった形です。素朴に書くと、Jackson で手パースして例外を握り潰しがちです。

```java
// アンチパターン: パース失敗が空マップに化けて、エラーが闇に消える
field("params", string()).map(s -> {
    try { return mapper.readValue(s, Map.class); }
    catch (Exception e) { return Map.of(); }   // silent data loss
});
```

これでは不正な行が「空の params を持つ正常な行」になり、Raoh の issue 蓄積モデルが台無しです。

`pipe` を使えば、パース段を「失敗を issue として報告するデコーダー」として挟めます。文字列 → パース → 内側のデコーダー、と繋ぐだけです。この例では JSON パーサーとして Jackson を使います（`var mapper = new tools.jackson.databind.ObjectMapper();`。raoh-json を使っているなら既に classpath にあります）。

```java
// String を JSON としてパースするデコーダー。失敗は握り潰さず issue にする（ここが肝）
Decoder<String, Map<String, Object>> parseJson = (s, path) -> {
    try {
        Map<String, Object> parsed = (Map<String, Object>) mapper.readValue(s, Map.class);
        return Result.ok(parsed);
    } catch (Exception e) {
        return Result.fail(path, "invalid_format", "JSONとして解析できません");
    }
};

record Params(String kind, int count) {}
var paramsDec = combine(
        field("kind",  string()),
        field("count", int_())
).map(Params::new);

// "params" は JSON を格納した文字列カラム
var dec = field("params", string().pipe(parseJson).pipe(paramsDec));

dec.decode(Map.of("params", "{\"kind\":\"like\",\"count\":3}"))
// ==> Ok[Params[kind=like, count=3]]

dec.decode(Map.of("params", "not json"))
// ==> Err[/params: JSONとして解析できません]

dec.decode(Map.of("params", "{\"kind\":\"like\"}"))
// ==> Err[/params/count: is required]
```

パース失敗は `params` のパスに、内側のフィールド不足は `/params/count` のように**ネストしたパス**で報告されます。JSON-in-a-string も最後まで `Result` / `Issues` のパイプラインに留まり、握り潰しが起きません。

---

<!-- souther-section: optional-nullable -->
## 9. Optional / Nullable / 三値フィールド

「フィールドが存在しない」「`null` が明示的に送られた」「値がある」の3状態を型レベルで分離できます。

```java
// フィールド必須、nullは不可
field("email", string().email()).decode(Map.of("email", "a@b.com"))
// ==> Ok[a@b.com]

// フィールド必須、nullは許可
field("nickname", nullable(string())).decode(Map.of("nickname", "alice"))
// ==> Ok[alice]

// フィールド自体が省略可能
optionalField("middleName", string()).decode(Map.of())
// ==> Ok[Optional.empty]
```

三値は `optionalNullableField` で扱います。戻り値の `Presence<T>` が3状態を区別します。

```java
optionalNullableField("bio", string()).decode(Map.of("bio", "hello"))
// ==> Ok[Present[value=hello]]

var m = new HashMap<String, Object>(); m.put("bio", null);
optionalNullableField("bio", string()).decode(m)
// ==> Ok[PresentNull[]]

optionalNullableField("bio", string()).decode(Map.of())
// ==> Ok[Absent[]]
```

- `Presence.Present(value)` — 値がセットされている
- `Presence.PresentNull` — 明示的に `null` が送られた
- `Presence.Absent` — フィールド自体が存在しない

PATCH APIで「値をクリアする」と「変更しない」を区別する場面で有用です。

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
## 10. Enum値のデコード

JavaのEnumを、ASCII の大文字小文字を区別せずにデコードできます。ASCII 以外の文字は完全一致が必要です。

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
## 11. Union型 — oneOf による判別

`kind` フィールドで型を判別し、それぞれ異なる構造をデコードするパターンです。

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

すべての候補がマッチしなかった場合、`no variant matched` エラーが返ります。

<!-- souther-section: discriminate -->
### discriminate — フィールド値によるディスパッチ

ディスクリミネーターフィールド名が固定の場合、`discriminate()` は `oneOf()` よりクリーンな代替手段です。`variant(tag, decoder)` を並べると、各アームは部分型のデコーダーをそのまま書けます。戻り値の型 `Decoder<..., Shape>` が `T = Shape` を固定するので、`(Shape)` へのアップキャストは要りません:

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

`discriminate()` はフィールド値を先に読み取り、一致するデコーダーにディスパッチします。`oneOf()` のようにすべての候補を試すわけではないため、より効率的でエラーメッセージも明確です。同じタグが2つあると構築時に `IllegalArgumentException` になります。

`variant` は `Decoder` を受け取ります。`combine(...).map(...)` はそのまま渡せますが、`field(...)` 単体は `CombinePart` なので、circle のアームでは `asDecoder()` で `Decoder` に変換しています。

バリアントの集合を実行時に組み立てたい場合は、`Map` を取る `discriminate("type", Map.of(...))` 形式も使えます（この場合は各アームをスーパータイプへキャストする必要があります）。エンコード側の `MapEncoders.variant(...)` / `discriminate(...)` と対称です。

---

<!-- souther-section: cross-field-validation -->
## 12. クロスフィールドバリデーション — flatMap

複数フィールド間の整合性チェックには `flatMap` を使います。`combine` でフィールドを読み取った後、ドメインルールを適用します。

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

`flatMap` 内で返した `Result.fail` のパスは呼び出し元のパスに自動でリベースされます。`field("period", dateRangeDec)` として使えばエラーパスは `/period` になります。

`flatMap` は前段が成功した場合だけ後段が実行されます。独立した2つの結果を合成する用途には `Result.map2` を使います（後述）。

---

<!-- souther-section: conditional-decoding -->
## 13. 条件付きデコード — method フィールドによる分岐

あるフィールドの値によって後続のデコード方法が変わるケースです。`Decoder<I, T>` ラムダとして記述し、最初に `method` フィールドを読んでから残りのフィールドを切り替えます。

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
## 14. 異なるソースの合成 — Result.map2

`combine` は同一入力からフィールドを取り出す合成です。異なるデータソース（別テーブル、別API応答など）から得た2つの `Result` を合成するには `Result.map2` を使います。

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

両方失敗しても双方のエラーがマージされます。`combine` は「デコード前」の合成、`Result.map2` は「デコード後」の合成です。

---

<!-- souther-section: result-traverse -->
## 15. リスト要素の一括デコード — Result.traverse

複数行をドメインオブジェクトのリストに変換する場合、`Result.traverse` がすべての行を検査しエラーを蓄積します。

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

インデックス付きのパス（`/orders/1/order_id` など）でどの行が失敗したかわかります。

---

<!-- souther-section: defaults-and-recovery -->
## 16. デフォルト値とリカバリ

<!-- souther-section: with-default -->
### withDefault — 欠損時のフォールバック

値が存在しないか `null` のときだけデフォルト値を適用します。値があるときはそれをデコードし、結果をそのまま返します。値があって不正な場合はエラーになります。

```java
field("role", withDefault(enumOf(Role.class), Role.MEMBER)).decode(Map.of())
// ==> Ok[MEMBER]

field("role", withDefault(enumOf(Role.class), Role.MEMBER)).decode(Map.of("role", "admin"))
// ==> Ok[ADMIN]

field("role", withDefault(enumOf(Role.class), Role.MEMBER)).decode(Map.of("role", "invalid"))
// ==> Err[/role: ...]
```

`withDefault` は内側のデコーダーを呼ぶ前に、受け取った値を見ます。内側のデコーダーが返した結果は見ません。そのため `field(...)` の内側に置いて、メンバーの値を見せてください。`field(...)` は `Decoder` ではなく `CombinePart` なので、`withDefault` で包むことはできません。入力全体にデフォルト値を与えたいときは、`withDefault(nested(combine(...).map(...)), fallback)` のように入力全体のデコーダーを包みます。`null` なら `fallback` になり、メンバーが欠けた Map はそれぞれの `required` で失敗します。

Map では、キーがないときも値が `null` のときも `null` が渡ります。`withDefault` は `ObjectDecoders` のものを使います。JSON では `JsonDecoders.withDefault` を使い、JSON の `null` とメンバーの欠落の両方にデフォルト値を適用します。jOOQ のレコードでは、SQL の `NULL` が入った列にはデフォルト値が適用されますが、レコードに列そのものがない場合は、値のデコーダーを呼ぶ前に `field(...)` が `missing_field` で拒否します。列がない場合と SQL の `NULL` の両方にデフォルト値を与えたいときは、`optionalField("role", withDefault(enumOf(Role.class), Role.MEMBER)).map(r -> r.orElse(Role.MEMBER))` と書きます。`optionalField` だけだと SQL の `NULL` は値のデコーダーに渡り、`required` で拒否されます。

<!-- souther-section: recover -->
### recover — あらゆる失敗からのフォールバック

値が不正な場合も含め、あらゆるデコード失敗をフォールバック値で吸収します。

```java
field("pageSize", recover(int_().range(1, 100), 20)).decode(Map.of("pageSize", 999))
// ==> Ok[20]

field("pageSize", recover(int_().range(1, 100), 20)).decode(Map.of())
// ==> Ok[20]
```

`withDefault` は「概念的にオプショナル」な場面、`recover` は「どんな入力が来ても壊れてほしくない」場面で使い分けます。

---

<!-- souther-section: strict-mode -->
## 17. strictモード — 未知フィールドの拒否

スキーマに定義されていないフィールドが混入していたら拒否します。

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
## 18. 再帰構造 — lazy

型が自分自身を参照する場合は `lazy` で循環参照を解決します。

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

1回のデコードで入れ子になる `lazy` は 128 個までです。返信がそれより深く入れ子になっていると、`EvaluationLimitExceededException` でデコードが止まります。この上限が抑えるのは `lazy` を通る再帰だけで、どんなデコーダでもスタックに収まると約束するものではありません。この例外は Issue ではないので、`recover` は代わりの値にせず、`oneOf` も別の候補を試しません。

---

<!-- souther-section: error-handling -->
## 19. エラーハンドリングの実践パターン

Raohのエラーは構造化されており、用途に応じて複数の表現形式で取り出せます。

```java
var checkDec = combine(
        field("email", string().email()),
        field("age", int_().range(0, 150))
).map((email, age) -> Map.<String, Object>of("email", email, "age", age));

var result = checkDec.decode(Map.of("email", "bad", "age", 300));
```

<!-- souther-section: flatten -->
### フォーム向け — flatten

パスをキー、メッセージのリストを値とするフラットなマップです。フロントのフォームバリデーション表示に直結します。

```java
switch (result) {
    case Err(var issues) -> issues.flatten();
    default -> {}
}
// ==> {/email=[not a valid email], /age=[must be between 0 and 150]}
```

<!-- souther-section: to-json-list -->
### API向け — toJsonList

各エラーを `path`, `code`, `message`, `meta` を含むオブジェクトのリストとして返します。REST APIのエラーレスポンスに直結します。

```java
switch (result) {
    case Err(var issues) -> issues.toJsonList();
    default -> {}
}
// ==> [{path=/email, code=invalid_format, message=not a valid email, meta={}}, ...]
```

<!-- souther-section: locale-aware-messages -->
### ロケール対応メッセージ

`ResourceBundleMessageResolver` と組み合わせると、デコーダーを変更することなくロケールに応じたメッセージを生成できます。

```java
var resolver = new ResourceBundleMessageResolver("messages");
switch (result) {
    case Err(var issues) -> issues.resolve(resolver, Locale.JAPANESE);
    default -> {}
}
```

---

<!-- souther-section: user-registration -->
## 20. 業務シナリオ: ユーザー登録API

ここまでのパターンを組み合わせた実例です。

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

不正な入力で全エラーが蓄積されることを確認します。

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

Spring MVC Controller でJSON入力を受け取る場合は `JsonDecoders` に差し替えます（参考コード）。ボディは文字列で受け取り、`readTree` で読みます。`JsonNode` にバインドすると、Spring の `ObjectMapper` が小数部のある数値を先に `double` へ変換してしまうからです。JSON でないボディに対して `readTree` は Jackson の `StreamReadException` を投げます。`examples/spring` ではそれを 400 にしています。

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
## 21. リストをMapに変換する

**シーン:** 商品マスタAPIが `[{"id": "APPLE", "price": 120}, ...]` のようなリスト形式でデータを返す場合、アプリ内部では `Map<String, BigDecimal>` として持ちたいことがあります。ID→価格のルックアップを繰り返すなら、リストのままでは毎回線形探索になるため、デコード時点でMapに変換してしまうのが自然です。

`list()` でリストをデコードした後、`map` で `Collectors.toMap` を適用します。

```java
record Product(String id, BigDecimal price) {}

var productDec = combine(
        field("id", string().nonBlank()),
        field("price", decimal().positive())
).map(Product::new);

// リストをデコードしてからMapに変換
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

IDの重複はドメインルール違反です。`flatMap` でチェックを追加できます。`Collectors.toMap` は重複キーで例外を投げますが、Raohのエラーとして返すほうがユーザーフレンドリーです。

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
## 22. 既知フィールド＋残余フィールドのMap収集

**シーン:** 商品やイベントのような「基本属性＋自由な拡張属性」を持つエンティティを扱うとき、スキーマで決まった固定フィールドと動的な追加属性が同一のMapに混在することがあります。たとえば `{"name": "T-shirt", "color": "red", "size": "L"}` の `name` は必須フィールドですが、`color` や `size` はカテゴリによって変わる拡張属性です。

Jacksonの `@JsonAnySetter` に相当するパターンを、`Result.map2` で実現します。`strict` は未知フィールドを拒否しますが、このパターンでは未知フィールドを `Map` として**収集**します。

```java
record Item(String name, Map<String, String> attrs) {}

// 既知フィールドのセット
var knownFields = Set.of("name");

Decoder<Map<String, Object>, Item> itemDec = (in, path) -> {
    // 固定フィールドをデコード
    var nameDec = field("name", string().nonBlank());
    // 残余フィールドをすべて String として収集
    Decoder<Map<String, Object>, Map<String, String>> attrsDec = (m, p) -> {
        var attrs = m.entrySet().stream()
                .filter(e -> !knownFields.contains(e.getKey()))
                .collect(Collectors.toMap(
                        Map.Entry::getKey,
                        e -> String.valueOf(e.getValue())));
        return Result.ok(attrs);
    };
    // map2 で両方を独立に実行し、エラーを蓄積しながら合成
    return Result.map2(
            nameDec.decode(in, path),
            attrsDec.decode(in, path),
            Item::new);
};

itemDec.decode(Map.of("name", "T-shirt", "color", "red", "size", "L"))
// ==> Ok[Item[name=T-shirt, attrs={color=red, size=L}]]
```

`Result.map2` を使うことで、固定フィールドのバリデーションエラーと残余収集が独立して実行されます。残余フィールドの値を `string()` でバリデーションしたい場合は `attrsDec` 内で各値を `string().decode(e.getValue(), ...)` に通します。

---

<!-- souther-section: password-confirmation -->
## 23. パスワード確認 — 典型的クロスフィールドバリデーション

**シーン:** パスワード変更フォームでは「新パスワードと確認パスワードが一致すること」「新パスワードが現在のパスワードと異なること」という2つのクロスフィールドルールがあります。これらはいずれも個別フィールドの制約ではなく、複数フィールドの値の組み合わせに対するルールです。

`combine` でフィールドを独立に検証した後、`flatMap` でクロスフィールドチェックを追加します。前段のバリデーションが全部通って初めて、`flatMap` 内のルールが実行されます。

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
// (flatMap は前段失敗で打ち切り。前段が全成功して初めて一致チェックが走る)
```

---

<!-- souther-section: pagination -->
## 24. ページネーション / クエリパラメータ

**シーン:** 検索APIでは `page`, `size`, `sort` のようなクエリパラメータを受け取ります。これらには「省略された場合のデフォルト値」と「壊れた値への対処方針」の2軸があります。`page` は負数を明示的にエラーにしたい一方、`size` や `sort` は多少おかしな値でも安全なデフォルトにフォールバックして動作継続させたい、という違いが典型的です。

`withDefault`（欠損時のみフォールバック）と `recover`（あらゆる失敗をフォールバック）を使い分けることで、パラメータごとの耐障害性を明示的にコントロールできます。

```java
enum SortOrder { ASC, DESC }
record PageRequest(int page, int size, SortOrder order) {}

var pageRequestDec = combine(
        // page: 省略時は0だが、負数は明示的にエラー
        field("page", withDefault(int_().range(0, Integer.MAX_VALUE), 0)),
        // size: 省略時・不正な値どちらも20にフォールバック
        field("size", recover(withDefault(int_().range(1, 100), 20), 20)),
        // order: 省略時・不正値どちらもASCにフォールバック
        field("sort", recover(withDefault(enumOf(SortOrder.class), SortOrder.ASC), SortOrder.ASC))
).map(PageRequest::new);

// 通常リクエスト
pageRequestDec.decode(Map.of("page", 2, "size", 50, "sort", "desc"))
// ==> Ok[PageRequest[page=2, size=50, order=DESC]]

// 全パラメータ省略 — デフォルト値が使われる
pageRequestDec.decode(Map.of())
// ==> Ok[PageRequest[page=0, size=20, order=ASC]]

// size が範囲外 — recover でフォールバック
pageRequestDec.decode(Map.of("size", 9999))
// ==> Ok[PageRequest[page=0, size=20, order=ASC]]

// page の負数 — 仕様違反として明示的にエラー
pageRequestDec.decode(Map.of("page", -1))
// ==> Err[/page: must be between 0 and 2147483647]
```

`withDefault` は「このフィールドは省略可能だが、送られてきたら正しい値でなければならない」という意味論を表現します。`recover` は「どんな値が来ても安全に動作させたい」という意味論です。

---

<!-- souther-section: amount-currency -->
## 25. 金額と通貨のクロスフィールドバリデーション

**シーン:** 決済システムや会計処理では、金額と通貨コードのペアを受け取る場面が頻繁にあります。金額の妥当性チェックは通貨ごとに異なります。JPYは小数点以下を許さない、USD/EURは2桁まで、というルールは個別フィールドの制約ではなく、両フィールドを合わせて初めて判定できるクロスフィールドルールです。

```java
enum Currency { JPY, USD, EUR }
record Money(BigDecimal amount, Currency currency) {}

var moneyDec = combine(
        field("amount",   decimal()),
        field("currency", enumOf(Currency.class))
).flatMap((amount, currency) -> {
    // 通貨ごとに許容する小数点以下桁数が異なる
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
## 26. CSVインポート — 行番号付きエラー蓄積

**シーン:** 会員一括登録やデータ移行では、CSVファイルをアップロードしてもらう機能がよくあります。このとき、1行目でエラーが見つかっても即座に止めずに全行を検査して「2行目のemailが不正、4行目のageが範囲外」のように一度にフィードバックすることが、ユーザーにとって親切です。`Result.traverse` がこのパターンにフィットします。

```java
record MemberImport(String email, String name, int age) {}

var memberDec = combine(
        field("email", string().trim().toLowerCase().email()),
        field("name",  string().trim().nonBlank().maxLength(100)),
        field("age",   int_().range(0, 150))
).map(MemberImport::new);

// CSVをパースしてMapのリストとして渡す想定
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

行番号がパスに含まれるため、UIやエラーレポートでどの行に問題があるかを直接ユーザーに返せます。エラーが複数行に渡っても、1回のデコードで全エラーが揃います。

---

<!-- souther-section: configuration-files -->
## 27. 設定ファイルのデコード — ネスト構造 + withDefault

**シーン:** アプリケーション設定ファイル（YAML/TOMLをMapにパースしたもの）を読み込む場面では、「DBの接続先は必須だが、キャッシュ設定はなければデフォルトで動かしたい」「ログレベルは省略時はINFOで十分」のように、必須セクションとオプショナルセクションが混在します。型安全にデコードすることで、設定ミスをアプリ起動時に検出できます。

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
        // cache セクション自体が省略可能 — なければデフォルト設定を使う
        field("cache", withDefault(nested(cacheConfigDec),
                new CacheConfig("localhost", 6379, 300))),
        field("logLevel", withDefault(string().nonBlank(), "INFO"))
).map(AppConfig::new);

// db のみ指定 — その他はデフォルト
appConfigDec.decode(Map.of(
        "db", Map.of("host", "db.example.com", "database", "myapp")
))
// ==> Ok[AppConfig[db=DbConfig[host=db.example.com, port=5432, database=myapp],
//                  cache=CacheConfig[host=localhost, port=6379, ttlSeconds=300],
//                  logLevel=INFO]]

// db の host が空文字 — 起動時にエラーで検出
appConfigDec.decode(Map.of(
        "db", Map.of("host", "", "database", "myapp")
))
// ==> Err[/db/host: must not be blank]
```

設定デコーダーをアプリ起動時に実行することで、環境変数の設定漏れや型ミスを本番コードに入る前に検出できます。

<!-- souther-section: tuples -->
## 28. タプル型 — 軽量な結果コンテナ

`combine(...).map(...)` では通常、結果用の専用 record を定義します。
しかし `switch` 式の中でしか使わない一時的な値であれば、
組み込みの `Tuple2` 〜 `Tuple8` を使うことで record 定義を省略できます:

```java
import net.unit8.raoh.decode.combinator.Tuple2;

var dec = combine(
        field("name", string()),
        field("age", int_())
).map(Tuple2::new);

switch (dec.decode(input)) {
    case Ok(Tuple2(var name, var age)) -> {
        // name: String, age: Integer — バリデーション済み
    }
    case Err(var issues) -> { /* エラー処理 */ }
}
```

フィールドが多い場合は `Tuple3` 〜 `Tuple8` を使用します:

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
        // 4つの値がすべて利用可能
    }
    case Err(var issues) -> { /* エラー処理 */ }
}
```

パターンマッチを使わない場合は `_1`, `_2`, ... `_8` でアクセスできます。

---

<!-- souther-section: encoding -->
## 29. エンコード — ドメインオブジェクトから Map へ

Raoh はデコーダーの逆操作として、ドメインオブジェクトを `Map<String, Object>` に変換するエンコーダーも提供しています。JDBC バインディングや JSON シリアライズに使えます。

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

エンコーダー API はデコーダーと対称になっています：

| デコーダー | エンコーダー |
| --- | --- |
| `field("name", string())` | `property("name", T::name, string())` |
| `combine(...).map(T::new)` | `object(property(...), ...)` |
| `nested(subDecoder)` | `nested(subEncoder)` |
| `list(elementDecoder)` | `list(elementEncoder)` |
| `nullable(dec)` | `nullableProperty("x", T::x, enc)` |
| `withDefault(dec, v)` | `propertyWithDefault("x", T::x, enc, v)` |

<!-- souther-section: encoding-nullable -->
## 30. エンコード — nullableProperty と propertyWithDefault

null を扱う分岐はエンコーダー本体ではなく property 層が担います。値エンコーダー（`string()` など）は常に非null 値を受け取る形のままで、デコーダー側の `field` / `optionalField` と対称です。

getter が null を返しうるプロパティは `nullableProperty` を使います。null のときは値エンコーダーを呼ばず、マップに null を書き込みます：

```java
nullableProperty("description", Item::description, string())
// getter が null → 出力でも null
```

null をデフォルト値に置き換えたい場合は `propertyWithDefault` を使います：

```java
propertyWithDefault("tags", Article::tags, list(nested(TAG_ENCODER)), List.of())
// getter が null → 出力では []
```

<!-- souther-section: null-analysis -->
### null 解析を有効にしている場合の一行設定

consumer 側のコードを `@NullMarked` にして厳格な null 解析（Eclipse JDT / ecj、NullAway、IntelliJ）を有効にしていると、raoh との境界で「unchecked conversion（`@NonNull` への未検査変換）」系の警告が出ることがあります。これらは nullness の欠陥ではなく、`@NullMarked` モジュールと非注釈の JDK / ライブラリ型との相互運用で生じる既知のノイズです。raoh 自身も `.settings/org.eclipse.jdt.core.prefs` に次の一行を置いて抑制しています。

```
org.eclipse.jdt.core.compiler.problem.nullUncheckedConversion=ignore
```

ecj のバッチ実行では `-properties` でこのキーを渡せば同じ効果になります。真の null 契約違反（`nullSpecViolation`）は有効なままです。

<!-- souther-section: encoding-nested -->
## 31. エンコード — ネストしたオブジェクト

`nested()` で構造化エンコーダーを親に埋め込み、`list()` でコレクションをエンコードします：

```java
Encoder<Order, Map<String, Object>> ORDER_ENCODER = object(
        property("id",        Order::id,        long_()),
        property("customer",  Order::customer,  nested(CUSTOMER_ENCODER)),
        property("items",     Order::items,     list(nested(ITEM_ENCODER)))
);
```

<!-- souther-section: encoding-discriminate -->
## 32. エンコード — discriminate（タグ付きユニオン）

sealed インターフェース（タグ付きユニオン）は `discriminate()` でエンコードします。値の実行時型でバリアントを選び、ディスクリミネーターのタグを出力に書き込みます。デコーダー側の `discriminate()`（第11節）の鏡像です。デコーダーが入力データからタグを読むのに対し、エンコーダーは値の型からタグを選びます。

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

各バリアントは `variant(型, タグ, エンコーダー)` で宣言します。タグは出力の先頭に注入され、コンビネータが権威を持つため、バリアントエンコーダー側はタグを書きません。ディスパッチは `getClass()` の完全一致で、permits がすべて record / final の sealed 階層に適します。エンコードは総関数なので、未登録の型を渡すと `IllegalArgumentException` を投げます（デコーダーが `not_allowed` エラーを返すのと非対称です）。

# melody-json

JSON reader and writer. The class is `com.distantmelody.library.json.J`. The JDK is its only dependency. Requires Java 8.

```xml
<dependency>
  <groupId>com.distantmelody</groupId>
  <artifactId>melody-json</artifactId>
  <version>1.1.0</version>
</dependency>
```

```
mvn test
```

Apache License 2.0. See [LICENSE](LICENSE).

Publishing to Maven Central uses `mvn -Prelease deploy`. It needs a Central Portal token in `settings.xml` under server id `central`, and working GPG signing.

Object members keep their order, both when parsed and when built. Numbers are parsed exactly into `BigDecimal`, so `0.1` stays `0.1` and `12.50` keeps its scale. `isArray()` tells a one element array from a single value. Empty or blank text is not JSON: parsing it throws.

Parsing takes time in proportion to the length of the text, so it is safe on text from anyone. It throws a
`RuntimeException` on text that is not JSON, that nests objects and arrays deeper than `J.MAX_DEPTH` (500), or that has a
number longer than `J.MAX_NUMBER_LENGTH` (1000 characters) or with a scale past `J.MAX_NUMBER_SCALE` (1000, either sign).
It does not limit the length of the text: a caller that reads text from outside caps that itself. Text after the value,
or a missing closing bracket, fails since 1.1.0; a comma before a closing bracket, and values separated by commas
without brackets at the top, still parse.

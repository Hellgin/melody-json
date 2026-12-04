# melody-json

JSON reader and writer. The class is `com.distantmelody.library.json.J`. The JDK is its only dependency. Requires Java 8.

```xml
<dependency>
  <groupId>com.distantmelody</groupId>
  <artifactId>melody-json</artifactId>
  <version>1.0.2</version>
</dependency>
```

```
mvn test
```

Apache License 2.0. See [LICENSE](LICENSE).

Publishing to Maven Central uses `mvn -Prelease deploy`. It needs a Central Portal token in `settings.xml` under server id `central`, and working GPG signing.

Object members keep their order, both when parsed and when built. Numbers are parsed exactly into `BigDecimal`, so `0.1` stays `0.1` and `12.50` keeps its scale. `isArray()` tells a one element array from a single value. Empty or blank text is not JSON: parsing it throws.

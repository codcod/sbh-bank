# Lesson 9: Architecture tests

⏱ ~30 min · tag `lesson-09` · next: [Lesson 10, Security](lesson-10.md)

## Why this lesson

The README gives the dependency rule: `adapter → application → domain`.
Until now, only the Java visibility rules and code reviews keep this rule.
In this lesson, three ArchUnit rules make the build fail if the code breaks
the dependency rule.  Then you break the rules on purpose and examine the
failure messages.  The production code does not change.

## What you will build

| File | Change |
| --- | --- |
| `pom.xml` | `+ com.tngtech.archunit:archunit-junit5:1.5.1` (test scope, a fixed version) |
| `test/.../ArchitectureTest.java` | **New**: 3 rules.  The domain is plain Java, the application does not use adapters, and adapters do not use other adapters |

## Run it

```bash
git checkout lesson-09
./mvn verify                             # Run all tests (65 tests, approximately 20 s).
./mvn test -Dtest=ArchitectureTest       # Run only the rules (approximately 1 s).
```

```text
Running com.example.bank.ArchitectureTest
Tests run: 3, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 1.118 s -- in com.example.bank.ArchitectureTest
```

## Key ideas

### 1. The dependency rule as a test

```java
@AnalyzeClasses(packages = "com.example.bank", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule domainUsesOnlyJava = classes()
            .that().resideInAPackage("..domain..")
            .should().onlyDependOnClassesThat().resideInAnyPackage("..domain..", "java..")
            .because("the domain is plain Java: no Spring, no Jakarta, no adapters");

    @ArchTest
    static final ArchRule applicationDoesNotUseAdapters = noClasses()
            .that().resideInAPackage("..application..")
            .should().dependOnClassesThat().resideInAPackage("..adapter..")
            .because("the application reaches the outside only through its ports");

    // One slice per adapter: adapter.in.web, adapter.out.persistence, and any new one.
    @ArchTest
    static final ArchRule adaptersDoNotUseEachOther = slices()
            .matching("..adapter.(*).(*)..")
            .should().notDependOnEachOther()
            .because("an adapter talks to the application, not to another adapter");
}
```

- `@AnalyzeClasses` reads the **compiled classes** in `com.example.bank`
  one time for each test class.  `DoNotIncludeTests` removes the classes in
  `target/test-classes`.
- Each `@ArchTest` field is one test, with the name of the field.  The text
  of `because(...)` is a part of the failure message.
- `..domain..` is a package with the name `domain` at any level.  `java..`
  is the package `java` and all packages below it.
- The test does not start a Spring context or a container.  The name of the
  class ends in `Test`, so `./mvn test -Dtest='*Test'` includes it.  This
  command now runs 35 tests in approximately 3 s.
- Spring Boot does not manage the version of ArchUnit.  For this reason,
  `pom.xml` gives a fixed version.

### 2. The domain rule is a list of permitted packages

The plan of the course was "the domain does not use Spring, Jakarta or an
adapter".  That is a list of prohibited packages.  It finds only the
packages that you put on the list.  Jackson, Hibernate, Lombok or Guava in
the domain do not break such a rule.

The rule in this lesson is a list of **permitted** packages: the JDK and
the domain.  A dependency on a different package breaks the rule.

### 3. Break the domain rule

In `AccountId`, replace `Objects.requireNonNull` with the `Assert` class of
Spring.  Use the fully qualified name, so that there is no `import` line:

```java
org.springframework.util.Assert.notNull(value, "value must not be null");
```

```text
ArchitectureTest.domainUsesOnlyJava Architecture Violation [Priority: MEDIUM] - Rule 'classes that reside in a package '..domain..'
should only depend on classes that reside in any package ['..domain..', 'java..'], because the domain is plain Java: no Spring,
no Jakarta, no adapters' was violated (1 times):
Constructor <com.example.bank.domain.AccountId.<init>(java.util.UUID)> calls method
<org.springframework.util.Assert.notNull(java.lang.Object, java.lang.String)> in (AccountId.java:10)
Tests run: 3, Failures: 1, Errors: 0, Skipped: 0
```

A search for `import org.springframework` in the domain finds nothing here.
ArchUnit reads the bytecode, so it finds the call.  The message gives the
class, the constructor and the line.  Put `Objects.requireNonNull` back.

### 4. The compiler protects the adapters, until a class becomes public

All adapter classes and services are package-private (lessons 4, 5 and
7a).  Give the controller a field for the repository:

```java
class AccountController {

    private com.example.bank.adapter.out.persistence.AccountJpaRepository repository;
```

```text
AccountController.java:[34,53] com.example.bank.adapter.out.persistence.AccountJpaRepository is not public
in com.example.bank.adapter.out.persistence; cannot be accessed from outside package
```

The quick fix of the IDE is "make it public".  If you make the repository
public, the code compiles.  ArchUnit does not use the visibility rules:

```text
ArchitectureTest.adaptersDoNotUseEachOther Architecture Violation [Priority: MEDIUM] - Rule 'slices matching '..adapter.(*).(*)..'
should not depend on each other, because an adapter talks to the application, not to another adapter' was violated (1 times):
Slice in - web depends on Slice out - persistence:
Field <com.example.bank.adapter.in.web.AccountController.repository> has type
<com.example.bank.adapter.out.persistence.AccountJpaRepository> in (AccountController.java:0)
```

Each `(*)` in `..adapter.(*).(*)..` captures the name of one package.  For
this reason, `adapter.in.web` is the slice `in - web`.  A new adapter is a
new slice, and the rule does not change.  Undo the changes in the two
files.

### 5. Which protection stops which dependency

| Rule | Package-private classes | ArchUnit |
| --- | --- | --- |
| The domain is plain Java | No.  The classes of Spring and Jakarta are public | ✔ |
| The application does not use adapters | ✔ if all adapter classes stay package-private | ✔ also if an adapter class becomes public |
| Adapters do not use other adapters | ✔ the same condition | ✔ the same |

The visibility rules are the first protection, and they cost nothing.
ArchUnit finds the dependencies that the visibility rules cannot stop.  It
also changes a comment in a code review into a build that fails.

## Known problems

- **Keep `DoNotIncludeTests`.**  If you remove it, `MoneyTest` and the
  other tests in `..domain..` are domain classes for ArchUnit.  They use
  JUnit and AssertJ, and the domain rule fails 108 times.
- **ArchUnit finds a mistake in a package name.**  A rule for
  `"..domian.."` fails with `failed to check any classes`.  In ArchUnit
  1.x, a rule that finds no classes is an error.
- **Annotations are dependencies.**  `@JsonIgnore` on a domain record
  breaks the domain rule (exercise 1).
- **ArchUnit reads bytecode, not source code.**  It finds calls with fully
  qualified names.  It does not find annotations with `SOURCE` retention,
  for example most annotations of Lombok.  It also does not find the
  constants that the compiler copied into the code.
- **The rules contain the decisions of this project.**  The application
  uses `@Service`, `@Transactional` and `config.BankProperties`, a
  `@ConfigurationProperties` record of Spring.  The rules permit this,
  because lesson 4 made this decision.  A stricter project can also
  prohibit `org.springframework..` in `application`.
- **The version of ArchUnit is fixed.**  The BOM of Spring Boot does not
  update it, so you must update it.  Do this at the latest when you use a
  newer JDK, because ArchUnit must read that version of bytecode.  The log
  shows `Detected Java version 21`.

## Try it yourself

1. Add `@JsonIgnore` (`com.fasterxml.jackson.annotation`) to the component
   `at` of the record `Transaction`.  Run
   `./mvn test -Dtest=ArchitectureTest`.  How many violations occur, and
   why?  Does a list of prohibited packages with Spring and Jakarta find
   this dependency?
   <details><summary>Hint</summary>A record component becomes a field and an
   accessor method.  Examine the package of the annotation.  Jackson 3 moved its
   classes to <code>tools.jackson</code>, but it did not move the
   annotations.</details>
2. Add a second inbound adapter: a class `AccountPrinter` in `adapter.in.cli`.
   It shows an account with `AccountResponse.from(account)`.  Make the code
   compile, then run the rules.  Which slices does the failure message
   show?
   <details><summary>Hint</summary>The compiler stops you two times:
   <code>AccountResponse</code> and its method <code>from</code> are
   package-private.  You did not change the rule for the new package.  Why does
   the rule apply to it?  Examine the two <code>(*)</code> in
   <code>matching</code>.</details>
3. Write a fourth rule: only methods in `application.service` have
   `@Transactional`.  Make sure that the rule passes.  Then remove
   `DoNotIncludeTests` for a short time.  What does your rule find?
   <details><summary>Hint</summary><code>ArchRuleDefinition</code> has
   <code>noMethods()</code> next to <code>noClasses()</code>.  Find a
   <code>that()</code> condition for the class that declares the method.  A
   test method in lesson 7b has an unusual
   <code>@Transactional</code>.</details>

## Summary

- ArchUnit examines the package dependencies of the compiled classes in a
  plain JUnit test.  It takes approximately 1 s and needs no Spring
  context.
- Three rules protect the hexagon.  The domain uses only the JDK, the
  application does not use adapters, and adapters do not use other
  adapters.
- A list of permitted packages for the domain also finds libraries that
  you did not expect.  A list of prohibited packages finds only the
  packages on the list.
- Package-private classes already stop most incorrect dependencies.
  ArchUnit keeps the rule when a class becomes public.  For the domain,
  ArchUnit is the only protection.
- Break each new rule one time on purpose.  Then you know that the rule can
  fail, and you know its message.

## Going deeper (optional)

<details>
<summary>Why not the built-in rule onionArchitecture()?</summary>

ArchUnit has ready rules for common architectures in
`com.tngtech.archunit.library.Architectures`:

```java
@ArchTest
static final ArchRule onion = Architectures.onionArchitecture()
        .domainModels("..domain..")
        .applicationServices("..application..")
        .adapter("web", "..adapter.in.web..")
        .adapter("persistence", "..adapter.out.persistence..")
        .withOptionalLayers(true);
```

This rule passes on the code of this lesson.  Without
`withOptionalLayers(true)`, it fails with `Layer 'domain service' is
empty`, because this project has no separate package for domain services.

The rule examines only the dependencies between the layers that it knows.
It does not prohibit Spring or Jackson in the domain.  For that, you still
need the list of permitted packages.  Also, you must add each new adapter to
the rule.  The three rules of this lesson are shorter to read, and the
slice rule finds new adapters automatically.
</details>

<details>
<summary>Which protections are stronger than ArchUnit?</summary>

- **Maven modules.**  Put the domain in a module with no dependency on
  Spring.  Then a Spring import in the domain does not compile.  The cost is
  more `pom.xml` files and a more complex build.
- **Java modules (JPMS).**  A `module-info.java` exports only some
  packages.  Spring Boot applications seldom use this, because many
  libraries need reflective access.
- **Spring Modulith.**  It examines the dependencies between the modules
  of an application.  A module is a package below the main package, for
  example `accounts` or `payments`.  It checks a different axis: the
  business modules, not the layers of the hexagon.

For one small application, a package structure with ArchUnit is
sufficient.  Change to Maven modules when more teams work on the code.
</details>

<details>
<summary>How do you add rules to old code with many violations?</summary>

Use `FreezingArchRule`:

```java
@ArchTest
static final ArchRule domainUsesOnlyJava = FreezingArchRule.freeze(classes()
        .that().resideInAPackage("..domain..")
        .should().onlyDependOnClassesThat().resideInAnyPackage("..domain..", "java.."));
```

By default, ArchUnit does not make a new store.  The first run fails with
`Creating new violation store is disabled`.  To permit the store, add this
line to `src/test/resources/archunit.properties`:

```properties
freeze.store.default.allowStoreCreation=true
```

At the first run, ArchUnit writes all current violations to the store, by
default the folder `archunit_store`.  After that, the rule fails only for
new violations.  When you remove an old violation, ArchUnit also removes
it from the store.  Put the store in Git, so that all developers and the
CI use the same list.
</details>

<details>
<summary>Which other rules are useful?</summary>

`com.tngtech.archunit.library.GeneralCodingRules` has ready rules.  Some
examples are:

- `NO_CLASSES_SHOULD_USE_FIELD_INJECTION`: no `@Autowired` on fields.
- `NO_CLASSES_SHOULD_USE_JAVA_UTIL_LOGGING`: use SLF4J.
- `NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS`: no `System.out` in the
  production code.
- `NO_CLASSES_SHOULD_THROW_GENERIC_EXCEPTIONS`: no
  `throw new RuntimeException(...)`.

A rule for cycles between the top packages is also frequent:
`slices().matching("com.example.bank.(*)..").should().beFreeOfCycles()`.
Add a rule only for a problem that occurred or that a review found.  Each
rule is code that you must keep.
</details>

# Lesson 1: Hello Boot

⏱ ~30 min · tag `lesson-01` · next: [Lesson 2, Configuration](lesson-02.md)

## Why this lesson

A Boot application contains a small quantity of your code.  Boot adds much
configuration to it.  In this lesson, you make a project, run it in Docker,
and find the configuration that Boot added.

## What you will build

| File | Function |
| --- | --- |
| `pom.xml` | The parent `spring-boot-starter-parent` 4.1.2, Java 21, `spring-boot-starter-webmvc`, and `-webmvc-test` for the tests |
| `src/main/java/com/example/bank/BankApplication.java` | `@SpringBootApplication` and the `main` method |
| `src/main/java/com/example/bank/HelloController.java` | `GET /hello` returns `Hello from bank`.  This is a temporary demo.  Lesson 5 replaces it |
| `src/main/resources/application.properties` | `spring.application.name=bank` |
| `src/test/java/com/example/bank/BankApplicationTests.java` | `contextLoads()` fails if the application context cannot start |
| `compose.yaml` | A new `app` service that runs the application from the source code |

The project comes from start.spring.io.  You do not need an IDE:

```bash
curl https://start.spring.io/starter.zip \
  -d type=maven-project -d language=java -d bootVersion=4.1.2 -d javaVersion=21 \
  -d groupId=com.example -d artifactId=bank -d packageName=com.example.bank \
  -d dependencies=web -o bank.zip
```

From the zip file, keep `pom.xml` and `src/`.  Do not keep the Maven Wrapper
(`mvnw`, `.mvn/`), because `./mvn` does the same work.  You can also remove
the empty blocks, for example `<licenses>` and `<scm>`, from `pom.xml`.

## Run it

```bash
git checkout lesson-01
./mvn verify                   # Compile, test and package. The result is target/bank-0.0.1-SNAPSHOT.jar.
docker compose up app          # Start db, wait for the healthy state, then start the application.
curl localhost:8080/hello      # The output is: Hello from bank
```

To stop the application, run `docker compose down`.  If a different process
uses port 8080, run `APP_PORT=8081 docker compose up app`.

This is the new `app` service:

```yaml
app:
  image: maven:3.9-eclipse-temurin-21
  working_dir: /app
  command: mvn -q spring-boot:run      # Run from the source code. A jar is not necessary.
  ports:
    - "${APP_PORT:-8080}:8080"
  volumes:
    - .:/app
    - bank-m2:/root/.m2                # The same cache as ./mvn
  depends_on:
    db:
      condition: service_healthy
```

The application does not use the database at this time.  Lesson 7a needs the
`depends_on` setting.

## Key ideas

### 1. The POM has no versions

The dependencies in `pom.xml` have no `<version>`.  The versions come from the
parent POMs:

```text
pom.xml
 └─ spring-boot-starter-parent 4.1.2    plugin configuration, Java version, resource filtering
     └─ spring-boot-dependencies 4.1.2  the BOM: one tested version for each library
```

You select one Boot version.  Boot then selects compatible versions of Spring,
Tomcat, Jackson, the Postgres driver and other libraries.

### 2. Starters

A starter is a set of dependencies that go together.  The command `./mvn
dependency:tree -Dscope=compile` shows the dependencies of one starter:

```text
\- spring-boot-starter-webmvc:4.1.2
   +- spring-boot-starter:4.1.2            logging, spring-boot-autoconfigure
   +- spring-boot-starter-jackson:4.1.2    → jackson-databind:3.1.7
   +- spring-boot-starter-tomcat:4.1.2     → tomcat-embed-core:11.0.27
   ...
```

In Boot 4, each technology has its own auto-configuration module, for example
`spring-boot-tomcat` and `spring-boot-jackson`.  Each starter adds its module.

### 3. `@SpringBootApplication` contains three annotations

- `@SpringBootConfiguration`: this class is a `@Configuration` class.
- `@ComponentScan`: Spring scans **this package and its subpackages**.  For
  this reason, `BankApplication` is in the root package `com.example.bank`.
- `@EnableAutoConfiguration`: Spring loads the auto-configuration classes on
  the classpath.

### 4. Auto-configuration is `@Configuration` with conditions

To show the conditions report, set `DEBUG=true`:

```bash
docker compose run --rm --service-ports -e DEBUG=true app
```

These lines are from the report:

```text
TomcatServletWebServerAutoConfiguration matched:
   - @ConditionalOnClass found required classes ... 'org.apache.catalina.startup.Tomcat' ... (OnClassCondition)

JacksonAutoConfiguration#jacksonJsonMapper matched:
   - @ConditionalOnMissingBean (types: tools.jackson.databind.json.JsonMapper; ...) did not find any beans (OnBeanCondition)

GsonHttpMessageConvertersConfiguration:
   Did not match:
      - @ConditionalOnClass did not find required class 'com.google.gson.Gson' (OnClassCondition)
```

- `@ConditionalOnClass` asks: "Is the library on the classpath?"  For this
  reason, a new starter adds a new feature.
- `@ConditionalOnMissingBean` asks: "Did you define this bean?"  **If you
  define your own bean, Boot does not make its default bean.**  This is the
  full override model.

The report has four sections: *Positive matches*, *Negative matches*,
*Exclusions* and *Unconditional classes*.  The word `DataSource` does not occur
in the report.  Without a JDBC starter, Boot does not examine database
configuration.

### 5. Relaxed binding

The environment variable `DEBUG=true` becomes the property `debug=true`.  In
the same way, `SERVER_PORT` becomes `server.port`, and
`SPRING_APPLICATION_NAME` becomes `spring.application.name`.  Docker
configurations use this rule frequently.  Lesson 2 gives more information.

### 6. The fat jar

`spring-boot-maven-plugin` packages the build again into
`target/bank-0.0.1-SNAPSHOT.jar`.  This jar contains your code, all
dependencies and an embedded Tomcat.  You can start it with `java -jar`.
Lesson 12 puts the jar into a Docker image.

## Known problems

- **`external volume "bank-m2" not found`.**  Run `./mvn -v` one time before
  you start Compose.  This command makes the cache volume.  Compose does not
  make the volume, because the volume is `external`.
- **Test starters.**  Each technology has its own test starter, for example
  `spring-boot-starter-webmvc-test`.
- **Mockito warnings.**  `./mvn verify` shows warnings about "self-attaching"
  and "loaded dynamically".  You can ignore them at this time.

## Try it yourself

1. Set `DEBUG=true` and find `ErrorMvcAutoConfiguration` in the report.  Why
   did it match?  Then run `curl localhost:8080/nope`.  Which component made
   the JSON response?
   <details><summary>Hint</summary>The report shows the conditions.  You did
   not write the controller for the JSON response.  Find
   <code>basicErrorController</code> in the report.</details>
2. Start the application with `-e SPRING_APPLICATION_NAME=piggybank`.  Then
   call `/hello`.  Which value does Boot use: the environment variable, or the
   value in `application.properties`?
   <details><summary>Hint</summary>Use <code>docker compose run --rm
   --service-ports -e SPRING_APPLICATION_NAME=piggybank app</code>.  Boot
   reads the property sources in a fixed sequence.  Lesson 2 shows the full
   list.</details>
3. Define your own `JsonMapper` bean in `BankApplication`.  In which section of
   the report is `jacksonJsonMapper` now?
   <details><summary>Hint</summary><code>@Bean JsonMapper jsonMapper() {
   return JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();
   }</code>.  Then examine the <em>Negative matches</em> section.</details>

## Summary

- The parent POM and its BOM select tested versions.  Your dependencies do not
  need versions.
- A starter adds a library and its auto-configuration.
- `@SpringBootApplication` contains the configuration, the component scan from
  the root package, and the auto-configuration.
- Auto-configuration is a `@Configuration` class with conditions.
  `DEBUG=true` shows the conditions that matched, and the reasons.
- Your own bean replaces the default bean of Boot
  (`@ConditionalOnMissingBean`).

## Going deeper (optional)

<details>
<summary>What does the BOM contain?</summary>

The BOM is the file `spring-boot-dependencies-4.1.2.pom`.  It has 3,761 lines.
To show it, run this command:

```bash
docker run --rm -v bank-m2:/m2 alpine cat \
  /m2/repository/org/springframework/boot/spring-boot-dependencies/4.1.2/spring-boot-dependencies-4.1.2.pom
```

The BOM has three parts:

1. Version properties, for example:

   ```xml
   <spring-framework.version>7.0.10</spring-framework.version>
   <tomcat.version>11.0.27</tomcat.version>
   <jackson-bom.version>3.1.7</jackson-bom.version>
   <hibernate.version>7.4.13.Final</hibernate.version>
   <postgresql.version>42.7.14</postgresql.version>
   <flyway.version>12.4.0</flyway.version>
   <testcontainers.version>2.0.5</testcontainers.version>
   ```

2. One `<dependencyManagement>` entry for each artifact.  The entry refers to
   its property:

   ```xml
   <dependency>
     <groupId>org.postgresql</groupId>
     <artifactId>postgresql</artifactId>
     <version>${postgresql.version}</version>
   </dependency>
   ```

3. Imports of the BOMs of other projects (46 imports), for example Spring
   Framework, Spring Security, Jackson, JUnit and Testcontainers.  A large
   project publishes its own BOM.  Boot imports that BOM and does not list each
   artifact.

</details>

<details>
<summary>How do I change a version that the BOM sets?</summary>

Set the property again in your `pom.xml`:

```xml
<properties>
  <postgresql.version>42.7.15</postgresql.version>
</properties>
```

Use this only for a bug fix or a security fix.  Boot tested the default
versions together.
</details>

<details>
<summary>What if my company has its own parent POM?</summary>

Then you cannot use `spring-boot-starter-parent` as the parent.  Import the
BOM in `<dependencyManagement>` with `<type>pom</type>` and
`<scope>import</scope>`.  You then lose the plugin configuration of the
parent.  The version properties of the previous answer also do not work.
You must override the version of each artifact.
</details>

<details>
<summary>Which libraries need a version in the POM?</summary>

Only the libraries that the BOM does not manage.  ArchUnit in lesson 9 is the
first library of this type in this course.  To show the full POM after Maven
merges all parents, run `./mvn help:effective-pom`.  The output is very long.
</details>

<details>
<summary>Which changes from Boot 3 are visible in this lesson?</summary>

- The web starter is `spring-boot-starter-webmvc`.  In Boot 3, the name was
  `spring-boot-starter-web`.  The old name is still available.
- The auto-configuration is in modules for each technology, for example
  `spring-boot-tomcat`.  In Boot 3, all auto-configuration was in
  `spring-boot-autoconfigure`.
- Jackson 3 replaces Jackson 2.  The packages start with `tools.jackson`.
- Spring Framework 7 and Jakarta EE 11 replace Spring Framework 6 and Jakarta
  EE 10.

</details>

<details>
<summary>Why does the <code>app</code> service use <code>mvn
spring-boot:run</code> and not the jar?</summary>

`spring-boot:run` compiles the source code and starts the application in one
step.  You do not run `./mvn package` after each change.  To use a change,
stop the application and start it again.  Lesson 12 builds a real image from
the jar.
</details>

<details>
<summary>Why is <code>HelloController</code> not <code>public</code>?</summary>

Spring can make beans from package-private classes and constructors.  If a
class is not public, other packages cannot use it.  This course uses the
smallest visibility that works.  Later lessons use this rule to keep the
adapters separate from each other.
</details>

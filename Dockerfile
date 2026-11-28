# syntax=docker/dockerfile:1

# Build stage: Maven and the JDK. Only the extracted layers go to the next stage.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
COPY src src
# The tests need Docker for Testcontainers, so run them with ./mvn verify before the image build.
RUN --mount=type=cache,target=/root/.m2 mvn -q package -DskipTests
RUN java -Djarmode=tools -jar target/*.jar extract --layers --launcher --destination extracted

# Runtime stage: only the JRE and the application, as a user without root rights.
FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 --no-create-home bank
WORKDIR /app
# From the layer that changes least to the layer that changes most. A change in src rebuilds only the last layer.
COPY --from=build /build/extracted/dependencies/ ./
COPY --from=build /build/extracted/spring-boot-loader/ ./
COPY --from=build /build/extracted/snapshot-dependencies/ ./
COPY --from=build /build/extracted/application/ ./
# A number, not a name: Kubernetes can then check runAsNonRoot.
USER 10001
ENV SPRING_PROFILES_ACTIVE=prod
EXPOSE 8080
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]

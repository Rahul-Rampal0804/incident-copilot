# Two stages: build the jar with Maven, then run it on a slim Java runtime.
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /src
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B -DskipTests package

FROM eclipse-temurin:17-jre
# Hugging Face Spaces runs containers as user 1000; give it a home directory (the tokenizer caches native libs there).
RUN useradd -m -u 1000 app
USER app
WORKDIR /home/app
COPY --from=build --chown=app /src/target/incident-copilot-*.jar app.jar
ENV SPRING_PROFILES_ACTIVE=groq,space \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
EXPOSE 7860
ENTRYPOINT ["java", "-jar", "app.jar"]

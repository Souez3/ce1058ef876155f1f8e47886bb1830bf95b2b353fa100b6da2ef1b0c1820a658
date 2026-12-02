# syntax=docker/dockerfile:1
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace
COPY gradlew build.gradle settings.gradle .editorconfig ./
COPY gradle/wrapper/ gradle/wrapper/
COPY contracts/build.gradle contracts/build.gradle
COPY identity-service/build.gradle identity-service/build.gradle
COPY inventory-service/build.gradle inventory-service/build.gradle
COPY order-service/build.gradle order-service/build.gradle
COPY integration-tests/build.gradle integration-tests/build.gradle
COPY contracts/src/main/ contracts/src/main/
COPY inventory-service/src/main/ inventory-service/src/main/
RUN --mount=type=cache,id=darkstore-gradle,target=/root/.gradle,sharing=locked \
    chmod +x gradlew && ./gradlew :inventory-service:bootJar --no-daemon --max-workers=2 && \
    cp inventory-service/build/libs/*.jar /app.jar

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
RUN addgroup -S app && adduser -S -G app app
COPY --from=build --chown=app:app /app.jar /app/app.jar
USER app
EXPOSE 8082
ENTRYPOINT ["java", "-jar", "/app/app.jar"]

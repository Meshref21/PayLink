FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY pom.xml .
COPY src ./src
RUN mvn -B -DskipTests package

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
RUN addgroup -S mockbillers && adduser -S mockbillers -G mockbillers
COPY --from=build --chown=mockbillers:mockbillers /workspace/target/mock-billers-0.0.1-SNAPSHOT.jar app.jar
USER mockbillers
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "app.jar"]

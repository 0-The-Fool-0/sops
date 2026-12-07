FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml .
COPY src ./src
RUN mvn --batch-mode package

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /build/target/tender-service-*.jar /app/service.jar
ENTRYPOINT ["java", "-jar", "/app/service.jar"]

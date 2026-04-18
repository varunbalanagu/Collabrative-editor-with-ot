FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
COPY src ./src
RUN mvn -q -DskipTests package

FROM eclipse-temurin:17-jre
WORKDIR /app
RUN apt-get update && apt-get install -y curl && rm -rf /var/lib/apt/lists/*
COPY --from=build /app/target/collaborative-editor-0.0.1-SNAPSHOT.jar app.jar
EXPOSE 8080
ENV APP_PORT=8080
ENTRYPOINT ["sh", "-c", "java -jar app.jar --server.port=${APP_PORT:-8080}"]

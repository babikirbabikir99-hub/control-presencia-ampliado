FROM maven:3.9.13-eclipse-temurin-21-noble AS build
WORKDIR /src
COPY pom.xml .
COPY presencia-core presencia-core
COPY presencia-backend presencia-backend
COPY presencia-frontend presencia-frontend
RUN mvn -B --no-transfer-progress -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
RUN mkdir -p /app/data && chown -R 10001:10001 /app
COPY --from=build /src/presencia-frontend/target/presencia-frontend-1.0.0.jar /app/presencia.jar
USER 10001:10001
EXPOSE 5181 8091
ENTRYPOINT ["java", "-jar", "/app/presencia.jar"]

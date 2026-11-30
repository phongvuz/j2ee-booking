FROM maven:3.9-eclipse-temurin-21 AS build
ARG SERVICE
WORKDIR /workspace
COPY . .
RUN mvn -B -f ${SERVICE}/pom.xml -DskipTests package

FROM eclipse-temurin:21-jre
ARG SERVICE
WORKDIR /app
COPY --from=build /workspace/${SERVICE}/target/*.jar /app/service.jar
RUN mkdir -p /app/keys && chown 10001:0 /app/keys
USER 10001
ENTRYPOINT ["java", "-jar", "/app/service.jar"]

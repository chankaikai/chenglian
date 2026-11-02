FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /workspace
COPY settings.xml /root/.m2/settings.xml
COPY pom.xml .
RUN mvn -s /root/.m2/settings.xml -q -DskipTests dependency:go-offline
COPY src ./src
COPY settings-fallback.xml /root/.m2/settings-fallback.xml
RUN mvn -s /root/.m2/settings-fallback.xml -q -DskipTests package
FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /workspace/target/scm-system-1.0.0.jar app.jar
EXPOSE 8081
ENTRYPOINT ["java","-Duser.timezone=Asia/Shanghai","-jar","/app/app.jar"]

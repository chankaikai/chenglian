FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY settings.xml /root/.m2/settings.xml
COPY pom.xml .
# 依赖缓存挂载到 /root/.m2：即使某次下载中断，已下载的部分也会保留，重试时不会从头再来
RUN --mount=type=cache,target=/root/.m2/repository \
    mvn -B -q -Dmaven.wagon.http.retryHandler.count=5 dependency:go-offline
COPY src ./src
RUN --mount=type=cache,target=/root/.m2/repository \
    mvn -B -q -Dmaven.wagon.http.retryHandler.count=5 package -DskipTests

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/target/scm.jar app.jar
ENV TZ=Asia/Shanghai
EXPOSE 8080
# 2GB 小内存服务器：堆上限 400MB、元空间 160MB、串行 GC，整个 JVM 约 550MB；机器更大时可用环境变量 JAVA_TOOL_OPTIONS 覆盖
ENV JAVA_TOOL_OPTIONS="-Xms96m -Xmx400m -XX:MaxMetaspaceSize=160m -XX:ReservedCodeCacheSize=64m -XX:+UseSerialGC -Xss512k -XX:TieredStopAtLevel=1 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["java", "-jar", "app.jar"]

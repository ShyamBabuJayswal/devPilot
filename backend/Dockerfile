FROM eclipse-temurin:25-jdk AS build
WORKDIR /build
COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN ./mvnw -B -q dependency:go-offline
COPY src src
RUN ./mvnw -B -q package -DskipTests \
    && java -Djarmode=tools -jar target/*.jar extract --destination /app \
    && mv /app/*.jar /app/app.jar

FROM eclipse-temurin:25-jre AS java

# A trial start with an empty database saves what Java learns about the classes. The real server then starts faster.
FROM pgvector/pgvector:pg17 AS trial
COPY --from=java /opt/java/openjdk /opt/java/openjdk
WORKDIR /app
COPY --from=build /app ./
RUN install -d -o postgres /tmp/db \
    && su postgres -c "/usr/lib/postgresql/17/bin/initdb -D /tmp/db -A trust >/dev/null \
        && /usr/lib/postgresql/17/bin/pg_ctl -D /tmp/db -w -o '-c listen_addresses=127.0.0.1 -k /tmp' start >/dev/null" \
    && DB_URL=jdbc:postgresql://127.0.0.1:5432/postgres TOKEN_ENCRYPTION_KEY=only-for-this-trial-start-not-a-real-key \
        /opt/java/openjdk/bin/java -Xmx300m -XX:+UseSerialGC \
        -XX:AOTCacheOutput=app.aot -Dspring.context.exit=onRefresh -jar app.jar

FROM java
WORKDIR /app
COPY --from=trial /app ./
RUN useradd --system devpilot
USER devpilot
# Fits a server with 512 MB of memory and a small part of a processor.
ENV JAVA_TOOL_OPTIONS="-Xms160m -Xmx230m -Xss512k -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -XX:MaxMetaspaceSize=160m -XX:ReservedCodeCacheSize=48m"
CMD ["java", "-XX:AOTCache=app.aot", "-jar", "app.jar"]

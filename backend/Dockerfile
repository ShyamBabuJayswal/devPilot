FROM maven:3.9.16-eclipse-temurin-25 AS build
WORKDIR /build
COPY pom.xml ./
COPY src src
# Maven's own server often refuses shared build servers (error 429), so Google's copy of it is asked first.
RUN echo '<settings><mirrors><mirror><id>google</id><mirrorOf>central</mirrorOf><url>https://maven-central.storage-download.googleapis.com/maven2/</url></mirror></mirrors></settings>' > google.xml \
    && (mvn -B -q -s google.xml package -DskipTests || mvn -B -q package -DskipTests) \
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
        API_DOCS=false \
        /opt/java/openjdk/bin/java -Xmx300m -XX:+UseSerialGC \
        -XX:AOTCacheOutput=app.aot -Dspring.context.exit=onRefresh -jar app.jar

FROM java
WORKDIR /app
COPY --from=trial /app ./
RUN useradd --system devpilot
USER devpilot
# Swagger UI is for work on your own computer. Without it the server is smaller and shows less.
ENV API_DOCS=false
# Fits a server with 512 MB of memory and a small part of a processor.
ENV JAVA_TOOL_OPTIONS="-Xms160m -Xmx230m -Xss512k -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -XX:MaxMetaspaceSize=160m -XX:ReservedCodeCacheSize=48m"
CMD ["java", "-XX:AOTCache=app.aot", "-jar", "app.jar"]

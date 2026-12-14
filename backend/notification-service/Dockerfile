FROM eclipse-temurin:17-jdk-jammy AS build
WORKDIR /workspace
COPY backend/notification-service/ ./
RUN --mount=type=cache,target=/root/.gradle \
    set -eux; \
    sed -i 's/\r$//' gradlew; \
    chmod +x gradlew; \
    printf "def mirror = new URI('https://maven-central.storage-download.googleapis.com/maven2')\nsettingsEvaluated { s -> s.pluginManagement.repositories.all { r -> if (r instanceof MavenArtifactRepository && r.url.toString().contains('repo.maven.apache.org')) { r.url = mirror } } }\nallprojects { buildscript.repositories { maven { url = mirror } }; buildscript.repositories.all { r -> if (r instanceof MavenArtifactRepository && r.url.toString().contains('repo.maven.apache.org')) { r.url = mirror } }; repositories.all { r -> if (r instanceof MavenArtifactRepository && r.url.toString().contains('repo.maven.apache.org')) { r.url = mirror } } }\n" > /tmp/mirror.init.gradle; \
    (./gradlew --no-daemon --max-workers=2 --init-script /tmp/mirror.init.gradle clean bootJar -x test || (sleep 5 && ./gradlew --no-daemon --max-workers=2 --init-script /tmp/mirror.init.gradle --refresh-dependencies --info clean bootJar -x test)); \
    jar="$(find build/libs -maxdepth 1 -type f -name '*.jar' ! -name '*-plain.jar' | head -n 1)"; \
    test -n "$jar"; \
    cp "$jar" /workspace/app.jar; \
    java -Djarmode=tools -jar /workspace/app.jar extract --layers --launcher --destination /workspace/extracted

FROM eclipse-temurin:17-jre-jammy
WORKDIR /app
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system app && useradd --system --gid app --create-home app \
    && mkdir -p /app/uploads/logos /app/uploads/recruitments \
    && chown -R app:app /app
COPY --from=build --chown=app:app /workspace/extracted/dependencies/ ./
COPY --from=build --chown=app:app /workspace/extracted/spring-boot-loader/ ./
COPY --from=build --chown=app:app /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build --chown=app:app /workspace/extracted/application/ ./
USER app
HEALTHCHECK --interval=30s \
    --timeout=5s \
    --start-period=60s \
    --retries=3 \
    CMD curl -fsS http://localhost:8087/actuator/health || exit 1
EXPOSE 8087
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "org.springframework.boot.loader.launch.JarLauncher"]

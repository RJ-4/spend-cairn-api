# The backend's server image. CI builds it on an ARM machine, the same processor type as
# the server. Each base image is fixed by its digest: change a tag and its digest together.

# Builds the jar. Only the jar leaves this stage. CI runs the tests before a release.
FROM eclipse-temurin:25-jdk-noble@sha256:4b8048a40721206a8880e8cd3a6a699fb3d94be4afb5c8ff587bbd8b303149a1 AS build
WORKDIR /src
COPY . .
RUN ./gradlew bootJar --no-daemon && cp build/libs/*.jar /app.jar

# What runs on the server: Java without its development tools, and the jar.
FROM eclipse-temurin:25-jre-noble@sha256:e1f573688f5faf6da5726c0edc3a52bfd8b160f512532ba3aa5a37a79d5c9ffb
# Ubuntu has fixed a high flaw (CVE-2026-150246) in these two packages, but the base image
# does not have the fix yet. Remove this step when it does.
RUN apt-get update \
    && apt-get install --yes --no-install-recommends --only-upgrade login passwd \
    && rm -rf /var/lib/apt/lists/*
# An account without rights, so that a fault in the program cannot change the image's files.
RUN useradd --system --no-create-home --uid 10001 app
COPY --from=build /app.jar /app/app.jar
USER 10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]

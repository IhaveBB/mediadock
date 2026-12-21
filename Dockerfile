FROM --platform=$BUILDPLATFORM node:24-bookworm-slim AS ui
WORKDIR /app
COPY sdk sdk
RUN npm ci --prefix sdk && npm run build --prefix sdk
COPY console console
RUN npm ci --prefix console && npm run build --prefix console

FROM --platform=$BUILDPLATFORM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY server server
COPY --from=ui /app/console/dist console/dist
RUN mvn -B -f server/pom.xml package

FROM eclipse-temurin:21-jre-noble
RUN apt-get update && apt-get install -y --no-install-recommends ffmpeg libimage-exiftool-perl && rm -rf /var/lib/apt/lists/* \
    && mkdir /data && chown 10001:10001 /data
COPY --from=build /app/server/target/mediadock.jar /app.jar
ENV MEDIA_ROOT=/data
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app.jar"]

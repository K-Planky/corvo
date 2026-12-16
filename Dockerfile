# syntax=docker/dockerfile:1
# Bundle the React client into the Spring jar so the API and UI share an origin.

FROM node:22-alpine AS web
WORKDIR /web
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build   # -> /web/dist

FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN ./mvnw -B -ntp dependency:go-offline
COPY src/ src/
COPY --from=web /web/dist/ src/main/resources/static/
RUN ./mvnw -B -ntp -DskipTests clean package

FROM eclipse-temurin:21-jre-alpine AS runtime
WORKDIR /app
# Apply available OS fixes released since the base image was built.
RUN apk -U upgrade --no-cache \
 && addgroup -S app && adduser -S -G app app
COPY --from=build /app/target/othello-server-*.jar app.jar
USER app
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]

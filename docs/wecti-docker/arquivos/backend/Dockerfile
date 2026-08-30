# syntax=docker/dockerfile:1
# =============================================================================
# API do WECTI: build com Maven + JAR sobre uma JRE 17 enxuta.
# =============================================================================

FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app

# pom.xml sozinho primeiro: enquanto as dependencias nao mudarem, o docker
# reaproveita a camada e nao rebaixa ~200 MB do Maven Central a cada build.
COPY pom.xml .
RUN mvn -B -e -DskipTests dependency:go-offline

COPY src ./src
RUN mvn -B -DskipTests package

FROM eclipse-temurin:17-jre-alpine
# fontconfig/fontes: o certificado em PDF e renderizado a partir de HTML+SVG
# (openhtmltopdf + Batik) e passa pelo AWT, que quebra numa imagem sem
# fontconfig. tzdata: sem ele o TZ=America/Sao_Paulo do compose e ignorado e
# os horarios de evento/check-in ficam em UTC.
RUN apk add --no-cache fontconfig ttf-dejavu tzdata
ENV TZ=America/Sao_Paulo
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=5s --start-period=90s --retries=10 \
  CMD wget -qO- http://127.0.0.1:8080/health >/dev/null || exit 1
ENTRYPOINT ["java", "-Djava.awt.headless=true", "-jar", "app.jar"]

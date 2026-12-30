FROM maven:3.9-eclipse-temurin-25@sha256:93b8a14ea2f412782e4e842651273b4d903e35cc496284f178fbbe2d67d00976 AS montar
# Só para quem monta atrás de um intermediário: docker compose build --build-arg JAVA_TOOL_OPTIONS. Não fica na imagem final.
ARG JAVA_TOOL_OPTIONS
WORKDIR /montar
COPY pom.xml ./
COPY src/main src/main
# As duas partes em Java dividem as bibliotecas baixadas, uma de cada vez.
RUN --mount=type=cache,id=porteiro-maven,target=/root/.m2,sharing=locked \
    mvn -B -ntp -q -Dmaven.test.skip=true package && mv target/app-*.jar /app.jar

FROM eclipse-temurin:25-jre@sha256:daac5882d913911e9e6a8636545b89fa774963a97a2f18f57825d288246ff15a
COPY --from=montar /app.jar /app/app.jar
USER 10001:10001
EXPOSE 8082
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=60", "-jar", "/app/app.jar", "--server.port=8082"]

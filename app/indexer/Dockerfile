FROM mcr.microsoft.com/openjdk/jdk:17-mariner AS build

WORKDIR /workspace/app/indexer/
EXPOSE 3100

COPY mvnw .
COPY .mvn .mvn
COPY pom.xml .
COPY vequity-core vequity-core
COPY vequity-indexer-api vequity-indexer-api

RUN chmod +x ./mvnw
# Convert CRLF to LF
RUN sed -i 's/\r$//' ./mvnw
RUN ./mvnw package -DskipTests
RUN mkdir -p target/dependency && (cd target/dependency; jar -xf ../../vequity-indexer-api/target/*.jar)

FROM mcr.microsoft.com/openjdk/jdk:17-mariner

ARG DEPENDENCY=/workspace/app/indexer/target/dependency
COPY --from=build ${DEPENDENCY}/BOOT-INF/lib /app/lib
COPY --from=build ${DEPENDENCY}/META-INF /app/META-INF
COPY --from=build ${DEPENDENCY}/BOOT-INF/classes /app

RUN curl -s -LJ -o /app/applicationinsights-agent-3.4.19.jar https://github.com/microsoft/ApplicationInsights-Java/releases/download/3.4.19/applicationinsights-agent-3.4.19.jar
RUN pwd && ls -al
COPY /vequity-indexer-api/applicationinsights.json /app

ENTRYPOINT ["java","-javaagent:/app/applicationinsights-agent-3.4.19.jar","-noverify", "-XX:MaxRAMPercentage=70", "-XX:+UseParallelGC", "-XX:ActiveProcessorCount=2", "-cp","app:app/lib/*","com.vequity.openai.indexer.service.IndexerApplication"]

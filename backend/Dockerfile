FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
COPY src ./src
RUN mvn -B -DskipTests package

FROM eclipse-temurin:21-jre-jammy
RUN apt-get update && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system talentgraph \
    && useradd --system --gid talentgraph --no-create-home talentgraph \
    && install -d -m 0700 -o talentgraph -g talentgraph \
       /var/lib/talentgraph/storage /var/lib/talentgraph/journal
WORKDIR /app
COPY --from=build /src/target/*.jar app.jar
USER talentgraph
ENTRYPOINT ["java", "-jar", "/app/app.jar"]

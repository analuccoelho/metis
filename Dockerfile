FROM maven:3.9-eclipse-temurin-21 AS build

WORKDIR /app
COPY . .
RUN mvn clean package -DskipTests

FROM eclipse-temurin:21-jre

RUN apt-get update && apt-get install -y python3 \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app

COPY --from=build /app/target/metis-0.7.0-SNAPSHOT.jar app.jar

ENV METIS_DATA=/app/data
ENV METIS_PYTHON=python3

EXPOSE 8080

CMD ["sh", "-c", "METIS_PORT=${PORT:-8080} java -Xmx256m -jar app.jar"]

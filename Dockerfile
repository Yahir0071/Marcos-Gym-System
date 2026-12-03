# Etapa 1: compilación del JAR con Maven y Java 21
FROM maven:3.9-eclipse-temurin-21-alpine AS build
WORKDIR /app

COPY pom.xml .
RUN mvn dependency:go-offline -B

COPY src ./src
RUN mvn clean package -DskipTests -B

# Etapa 2: imagen ligera de ejecución (JRE 21)
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

RUN addgroup -S appgroup && adduser -S appuser -G appgroup
COPY --from=build /app/target/*.jar /app/app.jar
RUN mkdir -p /app/uploads/productos \
    && chown -R appuser:appgroup /app/uploads \
    && chown appuser:appgroup /app/app.jar

USER appuser

# Puerto configurable por variable de entorno PORT (por defecto 6767)
ENV PORT=6767
EXPOSE 6767

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]

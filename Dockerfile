# Samma upplägg som CarAdvice: bygg med Maven-wrappern, kör på en ren JRE.
FROM eclipse-temurin:27-jdk AS build
WORKDIR /app
COPY pom.xml .
COPY .mvn ./.mvn
COPY mvnw .
RUN chmod +x mvnw && ./mvnw -B dependency:go-offline
COPY src ./src
RUN ./mvnw -B clean package -DskipTests

FROM eclipse-temurin:27-jre
WORKDIR /app
COPY --from=build /app/target/dokumentlasaren-webb-1.0.0.jar app.jar
EXPOSE 8080
# Render-instanserna har lite minne: låt JVM:en använda högst 75 % av det.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]

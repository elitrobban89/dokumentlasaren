# Samma upplägg som CarAdvice: bygg med Maven-wrappern, kör på en ren JRE.
FROM eclipse-temurin:27-jdk AS build
WORKDIR /app
COPY pom.xml .
COPY .mvn ./.mvn
COPY mvnw .
RUN chmod +x mvnw && ./mvnw -B dependency:go-offline
COPY src ./src
RUN ./mvnw -B clean package -DskipTests
# Uppackad jar: krävs för Javas startcache
RUN java -Djarmode=tools -jar target/dokumentlasaren-webb-1.0.0.jar extract --destination target/app

FROM eclipse-temurin:27-jre
WORKDIR /app
COPY --from=build /app/target/app/lib ./lib
COPY --from=build /app/target/app/dokumentlasaren-webb-1.0.0.jar app.jar
# Startcachen: appen startas en gång och stängs när den är redo, så att tjänsten vaknar snabbare.
# Adresserna leder ingenstans: inget i bygget når Atlas, Redis eller Voyage AI.
RUN MONGO_URI="mongodb://127.0.0.1:1/?serverSelectionTimeoutMS=500" REDIS_URL=redis://127.0.0.1:1 VOYAGE_API_KEY=bygge ADMIN_KEY=bygge \
    java -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -XX:AOTCacheOutput=app.aot -Dspring.context.exit=onRefresh -jar app.jar && test -s app.aot
EXPOSE 8080
# Render-instanserna har lite minne: låt JVM:en använda högst 75 % av det.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1", "-XX:AOTCache=app.aot", "-jar", "app.jar"]

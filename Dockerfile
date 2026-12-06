FROM eclipse-temurin:21-jdk AS backend-build
WORKDIR /build
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
COPY src/main/ src/main/
RUN sh ./mvnw -B -DskipTests package

FROM eclipse-temurin:21-jre AS backend
WORKDIR /app
COPY --from=backend-build /build/target/plantplan-*.jar ./plantplan.jar
ENV SERVER_ADDRESS=:: SPRING_PROFILES_ACTIVE=production SPRING_JPA_SHOW_SQL=false
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/plantplan.jar"]

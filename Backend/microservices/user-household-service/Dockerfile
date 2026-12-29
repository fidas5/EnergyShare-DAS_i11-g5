FROM eclipse-temurin:17-jre
WORKDIR /app
COPY target/user-household-service-*.jar app.jar
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "app.jar"]

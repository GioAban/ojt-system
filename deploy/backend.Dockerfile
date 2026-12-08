# Build ng Spring Boot jar, tapos runtime na jar lang ang laman.
# Kung hindi mahanap ang tag ng Java 25, tingnan ang Docker Hub: maven / eclipse-temurin.
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /src
COPY backend/pom.xml .
RUN mvn -q -B dependency:go-offline
COPY backend/src ./src
RUN mvn -q -B -DskipTests package && cp target/*.jar /app.jar

FROM eclipse-temurin:25-jre
# Batch 32: nakapirmi ang uid/gid 999 (gaya ng nasa live server) para laging tugma ang may-ari ng mga file
# sa volume na uploads, kahit mag-rollback o magbago ang base image
RUN groupadd --system --gid 999 app && useradd --system --uid 999 --gid 999 --create-home app
USER app
WORKDIR /home/app
# Batch 32: dapat may folder na, pag-aari ni app, BAGO i-mount ang volume (docker-compose.yml: uploads).
# Kinokopya ng Docker ang may-ari nito sa bagong volume; kung wala ito, root ang may-ari at "Permission denied"
RUN mkdir -p /home/app/uploads
COPY --from=build /app.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]

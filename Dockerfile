# Imagen única: compila la interfaz Angular, la copia como recurso estático de Spring Boot y empaqueta el jar.
# Se construye con:  docker build -t prevenia .

# --- 1. Interfaz (Angular) ---
FROM node:24-alpine AS frontend
WORKDIR /frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

# --- 2. Backend (Maven) ---
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml ./
# Descarga las dependencias en su propia capa para que se reutilice si solo cambia el código.
RUN mvn -B -q dependency:go-offline
COPY src ./src
COPY --from=frontend /frontend/dist/frontend/browser ./src/main/resources/static
RUN mvn -B -q package -DskipTests

# --- 3. Ejecución ---
FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system --uid 1001 prevenia
COPY --from=build /build/target/prevenia-*.jar app.jar
USER prevenia
EXPOSE 8080
# Perfil por defecto de la imagen: cloud (en un contenedor no hay Ollama).
ENV SPRING_PROFILES_ACTIVE=cloud
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]

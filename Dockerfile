# 안암3교시 — React 화면 + Spring Boot API 를 하나의 컨테이너로 (Render, 메모리 512MB)

# ---------- 1) React 빌드 ----------
FROM node:24-alpine AS web
WORKDIR /web
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

# ---------- 2) Spring Boot 빌드 (React 결과물을 static 으로 포함) ----------
FROM eclipse-temurin:25-jdk AS api
WORKDIR /app
COPY backend/.mvn .mvn
COPY backend/mvnw backend/pom.xml ./
# Maven Central 이 가끔 429(요청이 너무 많음)를 돌려줘서 받기는 20 · 40 · 60초 쉬며 세 번 더 해 본다.
# 연결이 멈추면 Maven 은 30분을 기다리므로 한 번에 5분까지만
RUN chmod +x mvnw && for n in 1 2 3 4; do \
      timeout 300 ./mvnw -B -q dependency:go-offline && exit 0; \
      [ "$n" = 4 ] || { echo "받기 실패, $((n * 20))초 뒤 다시 ($n/3)"; sleep $((n * 20)); }; \
    done; exit 1
COPY backend/src src
COPY --from=web /web/dist src/main/resources/static
RUN ./mvnw -B -q package -DskipTests

# ---------- 3) 실행 ----------
FROM eclipse-temurin:25-jre
WORKDIR /app
RUN useradd --system --uid 1001 app
COPY --from=api /app/target/anam3.jar app.jar
USER app

# 메모리 512MB (Render Starter) 에 맞춘 JVM 설정
ENV SPRING_PROFILES_ACTIVE=prod \
    JAVA_TOOL_OPTIONS="-Xmx224m -Xss512k -XX:MaxMetaspaceSize=150m -XX:ReservedCodeCacheSize=48m -XX:+UseSerialGC -XX:TieredStopAtLevel=1"

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]

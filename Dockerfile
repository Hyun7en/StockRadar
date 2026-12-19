# 백엔드(Spring Boot) 이미지 (#91). 운영 compose(docker-compose.prod.yml)가 VM에서 빌드한다.
FROM eclipse-temurin:17-jdk AS build
WORKDIR /src
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
RUN ./gradlew --no-daemon dependencies > /dev/null
COPY src src
# 테스트는 CI가 돌린다. plain jar는 빼고 실행 가능한 jar만 남긴다
RUN ./gradlew --no-daemon bootJar \
    && cp "$(ls build/libs/*.jar | grep -v plain)" app.jar

FROM eclipse-temurin:17-jre
WORKDIR /app
RUN useradd --system app && mkdir logs && chown app logs
COPY --from=build /src/app.jar app.jar
USER app
ENV SPRING_PROFILES_ACTIVE=prod
# 시각을 LocalDateTime(서버 시간대)으로 저장하므로 한국 시간으로 맞춘다 (기본값은 UTC)
ENV TZ=Asia/Seoul
EXPOSE 8099
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70", "-jar", "app.jar"]

# Runtime image - JAR is pre-built in CI
FROM eclipse-temurin:21-jre-alpine

WORKDIR /app

# 타임존 설정 및 wget 설치 (health check용)
RUN apk add --no-cache tzdata wget && \
    cp /usr/share/zoneinfo/Asia/Seoul /etc/localtime && \
    echo "Asia/Seoul" > /etc/timezone

# 로그 디렉토리 생성
RUN mkdir -p /app/logs

# CI에서 빌드된 JAR 파일 복사
COPY app.jar app.jar

EXPOSE 8080

# 프로파일은 환경 변수로 둔다. compose environment로 덮어쓸 수 있다
ENV SPRING_PROFILES_ACTIVE=dev

# exec형이라 java가 PID 1로 SIGTERM을 받아 graceful 종료한다
ENTRYPOINT ["java", \
    "-Duser.timezone=Asia/Seoul", \
    "-Dserver.port=8080", \
    "-jar", "app.jar"]

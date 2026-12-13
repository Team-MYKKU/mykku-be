#!/bin/bash
# dev 배포 스크립트. CD가 `sudo -E sh`로 실행하므로 POSIX sh 문법만 쓴다.
#
# 순서
#   1. 입력·compose 검사, 새 이미지 pull (실패하면 기존 컨테이너를 건드리지 않고 exit 1)
#   2. 실행 중이던 이미지(태그·ID), 그 컨테이너의 정상 여부, flyway_schema_history 상태를 기록한다
#   3. 기존 컨테이너를 내리고 새 컨테이너를 올린다
#   4. 컨테이너 안 liveness가 연속 2번 200이면 성공이다. 외부 HTTPS 결과는 경고로만 남긴다
#   5. 성공하면 지금·직전 이미지와 latest만 남기고 다른 sha 태그를 지운다
#   6. 실패(재시작 반복, 시간 초과, compose 오류)면 로그를 남긴다.
#      직전 컨테이너가 배포 전에 정상이었고 새 마이그레이션 기록이 없을 때만 직전 이미지로 되돌린다.
#      되돌려도 exit 1로 끝낸다
#
# 운영에서 넣는 값: DOCKER_USERNAME, IMAGE_TAG, MYSQL_ROOT_PASSWORD, MYSQL_DATABASE, LETSENCRYPT_EMAIL
# 시나리오 검증용으로만 바꾸는 값: MYKKU_APP_DIR, MYKKU_HEALTH_TIMEOUT, MYKKU_FLYWAY_EXTRA_WAIT, MYKKU_PUBLIC_HEALTH_URL

set -e

APP_DIR="${MYKKU_APP_DIR:-/home/ubuntu/app}"
COMPOSE_FILE="$APP_DIR/docker-compose.dev.yml"
ENV_FILE="$APP_DIR/.env"
DEPLOY_HISTORY_FILE="$APP_DIR/deploy-history.log"
APP_CONTAINER="mykku-app"
APP_SERVICE="mykku-app"
MYSQL_CONTAINER="mysql"
PUBLIC_HEALTH_URL="${MYKKU_PUBLIC_HEALTH_URL:-https://api.dev.mykku.kr/actuator/health/liveness}"
HEALTH_TIMEOUT="${MYKKU_HEALTH_TIMEOUT:-240}"
HEALTH_INTERVAL=5
RESTART_LIMIT=3
FLYWAY_EXTRA_WAIT="${MYKKU_FLYWAY_EXTRA_WAIT:-600}"

DOCKER_USERNAME="${DOCKER_USERNAME:-}"
IMAGE_TAG="${IMAGE_TAG:-}"
LETSENCRYPT_EMAIL="${LETSENCRYPT_EMAIL:-admin@mykku.kr}"
MYSQL_ROOT_PASSWORD="${MYSQL_ROOT_PASSWORD:-}"
MYSQL_DATABASE="${MYSQL_DATABASE:-mykku}"

echo "=== MyKKU Docker Deployment ==="
echo "Image: ${DOCKER_USERNAME}/mykku-be:${IMAGE_TAG}"
echo "Compose file: ${COMPOSE_FILE}"

if [ -z "$DOCKER_USERNAME" ]; then
    echo "Error: DOCKER_USERNAME is not set"
    exit 1
fi

if [ -z "$IMAGE_TAG" ]; then
    echo "Error: IMAGE_TAG is not set (latest 기본값은 쓰지 않는다)"
    exit 1
fi

if [ -z "$MYSQL_ROOT_PASSWORD" ]; then
    echo "Error: MYSQL_ROOT_PASSWORD is not set"
    exit 1
fi

if [ ! -f "$COMPOSE_FILE" ]; then
    echo "Error: docker-compose.dev.yml not found at $COMPOSE_FILE"
    exit 1
fi

export DOCKER_USERNAME
export IMAGE_TAG
export LETSENCRYPT_EMAIL
export MYSQL_ROOT_PASSWORD
export MYSQL_DATABASE

IMAGE_REPO="${DOCKER_USERNAME}/mykku-be"
NEW_IMAGE="${IMAGE_REPO}:${IMAGE_TAG}"

cd "$APP_DIR"

filter_app_log() {
    grep -v -e 'binding parameter' -e 'rejected value' || true
}

print_app_log_tail() {
    APP_LOG_STATUS=0
    APP_LOG_TAIL=$(timeout 20 docker logs "$APP_CONTAINER" --tail 30 2>&1) || APP_LOG_STATUS=$?
    if [ "$APP_LOG_STATUS" -ne 0 ]; then
        printf '%s\n' "$APP_LOG_TAIL" | filter_app_log >&2
        return "$APP_LOG_STATUS"
    fi
    printf '%s\n' "$APP_LOG_TAIL" | filter_app_log
}

print_failure_logs() {
    echo "=== mykku-app logs ==="
    print_app_log_tail || echo "(mykku-app 로그를 읽지 못했다)"
    echo "=== nginx-proxy logs ==="
    timeout 20 docker logs nginx-proxy --tail 20 2>/dev/null || echo "nginx-proxy not running"
}

# "상태 재시작횟수". 컨테이너가 없으면 "missing 0"
container_state() {
    timeout 15 docker inspect -f '{{.State.Status}} {{.RestartCount}}' "$APP_CONTAINER" 2>/dev/null || echo "missing 0"
}

container_image_id() {
    timeout 15 docker inspect -f '{{.Image}}' "$APP_CONTAINER" 2>/dev/null || true
}

container_image_tag() {
    IMAGE_REF=$(timeout 15 docker inspect -f '{{.Config.Image}}' "$APP_CONTAINER" 2>/dev/null) || IMAGE_REF=""
    case "$IMAGE_REF" in
        "$IMAGE_REPO":*) echo "${IMAGE_REF#"$IMAGE_REPO":}" ;;
        *) echo "" ;;
    esac
}

direct_health() {
    timeout 15 docker exec "$APP_CONTAINER" \
        wget -q -T 5 --spider http://localhost:8080/actuator/health/liveness >/dev/null 2>&1
}

# 컨테이너가 running이고 마지막 Flyway 로그가 "Migrating schema"면 마이그레이션이 도는 중이다.
# 마이그레이션 중에 죽어 재시작 중인 컨테이너는 도는 중으로 보지 않는다
flyway_in_progress() {
    FLYWAY_STATE=$(container_state)
    [ "${FLYWAY_STATE% *}" = "running" ] || return 1
    LAST_FLYWAY_LINE=$(timeout 20 docker logs --tail 300 "$APP_CONTAINER" 2>&1 \
        | grep -E 'Migrating schema|Successfully applied|is up to date|Migration .* failed|APPLICATION FAILED TO START|Started [A-Za-z]+ in' \
        | tail -n 1) || LAST_FLYWAY_LINE=""
    case "$LAST_FLYWAY_LINE" in
        *"Migrating schema"*) return 0 ;;
    esac
    return 1
}

# "행 수:최대 installed_rank". 읽지 못하면 빈 문자열
flyway_snapshot() {
    MYSQL_PWD="$MYSQL_ROOT_PASSWORD" timeout 20 docker exec -e MYSQL_PWD "$MYSQL_CONTAINER" \
        mysql -uroot -N -B -e \
        "SELECT COUNT(*), COALESCE(MAX(installed_rank), 0) FROM \`$MYSQL_DATABASE\`.flyway_schema_history" \
        2>/dev/null | tr '\t' ':' || true
}

# 0 정상, 1 시간 초과, 2 재시작 반복·컨테이너 없음
wait_healthy() {
    LIMIT=$1
    ELAPSED=0
    OK_COUNT=0
    EXTENDED=0
    while :; do
        STATE=$(container_state)
        STATUS=${STATE% *}
        RESTARTS=${STATE#* }
        if [ "$STATUS" = "missing" ]; then
            echo "mykku-app 컨테이너가 없다"
            return 2
        fi
        if [ "$STATUS" = "running" ] && direct_health; then
            OK_COUNT=$((OK_COUNT + 1))
            if [ "$OK_COUNT" -ge 2 ]; then
                echo "App container is healthy (liveness 200, restarts=$RESTARTS, ${ELAPSED}s)"
                return 0
            fi
        else
            OK_COUNT=0
        fi
        if [ "$RESTARTS" -ge "$RESTART_LIMIT" ] && ! flyway_in_progress; then
            echo "mykku-app이 재시작을 반복한다 (restarts=$RESTARTS, status=$STATUS)"
            return 2
        fi
        if [ "$ELAPSED" -ge "$LIMIT" ]; then
            if [ "$EXTENDED" -eq 0 ] && flyway_in_progress; then
                echo "Flyway 마이그레이션이 도는 중이라 ${FLYWAY_EXTRA_WAIT}s 더 기다린다"
                LIMIT=$((LIMIT + FLYWAY_EXTRA_WAIT))
                EXTENDED=1
            else
                echo "Health check timeout (${ELAPSED}s, status=$STATUS, restarts=$RESTARTS)"
                return 1
            fi
        fi
        echo "Waiting for health check... (${ELAPSED}/${LIMIT}s, status=$STATUS, restarts=$RESTARTS)"
        sleep "$HEALTH_INTERVAL"
        ELAPSED=$((ELAPSED + HEALTH_INTERVAL))
    done
}

wait_flyway_finished() {
    WAITED=0
    while flyway_in_progress; do
        if [ "$WAITED" -ge "$FLYWAY_EXTRA_WAIT" ]; then
            return 1
        fi
        echo "Flyway 마이그레이션이 끝나기를 기다린다 (${WAITED}s)"
        sleep "$HEALTH_INTERVAL"
        WAITED=$((WAITED + HEALTH_INTERVAL))
    done
    return 0
}

remove_app_container() {
    if timeout 15 docker ps -q -f "name=^${APP_CONTAINER}\$" | grep -q .; then
        docker stop -t 30 "$APP_CONTAINER" || true
    fi
    docker rm -f "$APP_CONTAINER" 2>/dev/null || true
}

# .env의 IMAGE_TAG 줄만 바꾼다. 다른 줄과 파일 권한은 그대로 둔다
record_image_tag() {
    TMP_ENV="$ENV_FILE.tmp.$$"
    if [ -f "$ENV_FILE" ]; then
        grep -v '^IMAGE_TAG=' "$ENV_FILE" > "$TMP_ENV" || true
        printf 'IMAGE_TAG=%s\n' "$1" >> "$TMP_ENV"
        cat "$TMP_ENV" > "$ENV_FILE"
        rm -f "$TMP_ENV"
    else
        printf 'IMAGE_TAG=%s\n' "$1" > "$ENV_FILE"
        chmod 644 "$ENV_FILE"
    fi
    echo "Recorded IMAGE_TAG=$1 in $ENV_FILE"
}

# 지금 이미지와 직전 이미지만 남기고 다른 sha 태그를 지운다. latest는 사용처를 확인하기 전까지 남긴다.
# 컨테이너가 쓰는 이미지는 rmi가 거부하므로 실패는 넘긴다
remove_old_images() {
    timeout 30 docker images "$IMAGE_REPO" --format '{{.Tag}}' 2>/dev/null | while read -r OLD_TAG; do
        case "$OLD_TAG" in
            ""|"<none>"|latest|"$IMAGE_TAG"|"$PREV_TAG") continue ;;
        esac
        echo "Removing old image ${IMAGE_REPO}:${OLD_TAG}"
        timeout 60 docker rmi "${IMAGE_REPO}:${OLD_TAG}" >/dev/null 2>&1 || echo "  (지우지 못했다: ${OLD_TAG})"
    done
    return 0
}

record_history() {
    printf '%s %s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)" "$1" >> "$DEPLOY_HISTORY_FILE" 2>/dev/null || true
}

# 0 되돌림 성공, 1 되돌리지 않음·실패
rollback() {
    if [ -z "$PREV_TAG" ]; then
        echo "Rollback skipped: 배포 전 실행 중이던 mykku-app 이미지가 없다"
        return 1
    fi
    if [ "$PREV_HEALTHY" != "yes" ]; then
        echo "Rollback skipped: 직전 컨테이너가 배포 전에도 정상 응답하지 않았다 ($PREV_TAG)"
        return 1
    fi
    if [ "$PREV_TAG" = "$IMAGE_TAG" ]; then
        echo "Rollback skipped: 직전 이미지가 새 이미지와 같다 ($PREV_TAG)"
        return 1
    fi

    # 재시작 반복이 새 마이그레이션을 시작하지 않게 멈춘 뒤 판단한다
    docker update --restart=no "$APP_CONTAINER" >/dev/null 2>&1 || true
    if ! wait_flyway_finished; then
        echo "Rollback skipped: Flyway 마이그레이션이 ${FLYWAY_EXTRA_WAIT}s 넘게 돌고 있어 컨테이너를 내리지 않는다"
        docker update --restart=unless-stopped "$APP_CONTAINER" >/dev/null 2>&1 || true
        return 1
    fi

    FLYWAY_AFTER=$(flyway_snapshot)
    if [ -z "$FLYWAY_BEFORE" ] || [ -z "$FLYWAY_AFTER" ]; then
        echo "Rollback skipped: flyway_schema_history를 읽지 못했다 (before='$FLYWAY_BEFORE' after='$FLYWAY_AFTER')"
        docker update --restart=unless-stopped "$APP_CONTAINER" >/dev/null 2>&1 || true
        return 1
    fi
    if [ "$FLYWAY_BEFORE" != "$FLYWAY_AFTER" ]; then
        echo "Rollback skipped: 새 마이그레이션 기록이 생겼다 (before=$FLYWAY_BEFORE after=$FLYWAY_AFTER)"
        echo "직전 이미지가 새 스키마에서 맞게 도는지 확인한 뒤 손으로 되돌린다: IMAGE_TAG=$PREV_TAG"
        docker update --restart=unless-stopped "$APP_CONTAINER" >/dev/null 2>&1 || true
        return 1
    fi

    # 태그가 다른 이미지로 바뀌었으면 배포 전에 돌던 것과 다른 이미지가 뜬다. 그때는 되돌리지 않는다
    PREV_IMAGE="${IMAGE_REPO}:${PREV_TAG}"
    PREV_IMAGE_ID_NOW=$(timeout 15 docker image inspect -f '{{.Id}}' "$PREV_IMAGE" 2>/dev/null) || PREV_IMAGE_ID_NOW=""
    if [ -z "$PREV_IMAGE_ID_NOW" ] || [ "$PREV_IMAGE_ID_NOW" != "$PREV_IMAGE_ID" ]; then
        echo "Rollback skipped: $PREV_IMAGE가 배포 전 이미지($PREV_IMAGE_ID)와 다르거나 없다 (now='$PREV_IMAGE_ID_NOW')"
        docker update --restart=unless-stopped "$APP_CONTAINER" >/dev/null 2>&1 || true
        return 1
    fi

    echo "=== Rolling back to $PREV_IMAGE ==="
    remove_app_container
    IMAGE_TAG="$PREV_TAG"
    export IMAGE_TAG
    if ! docker compose -f "$COMPOSE_FILE" up -d --no-deps "$APP_SERVICE"; then
        echo "Rollback failed: docker compose up 실패"
        return 1
    fi
    if ! wait_healthy "$HEALTH_TIMEOUT"; then
        echo "Rollback failed: 직전 이미지도 정상 응답하지 않는다"
        print_failure_logs
        return 1
    fi
    record_image_tag "$PREV_TAG"
    return 0
}

fail_deploy() {
    echo "=== Deployment FAILED: $1 ==="
    print_failure_logs
    if rollback; then
        echo "=== Rolled back to ${IMAGE_REPO}:${PREV_TAG}. 새 이미지 ${NEW_IMAGE}는 배포되지 않았다 ==="
        record_history "FAILED $NEW_TAG_FOR_HISTORY reason=$1 rolled-back-to=$PREV_TAG"
    else
        echo "=== 자동 롤백하지 않았다. 지금 mykku-app 상태를 확인한다 ==="
        record_history "FAILED $NEW_TAG_FOR_HISTORY reason=$1 rolled-back-to=none"
    fi
    timeout 15 docker ps -a --filter "name=^${APP_CONTAINER}\$" --format "table {{.Names}}\t{{.Image}}\t{{.Status}}" || true
    exit 1
}

echo "Validating compose file..."
if ! docker compose -f "$COMPOSE_FILE" config -q; then
    echo "Error: docker compose config 실패. 기존 컨테이너는 그대로 둔다"
    exit 1
fi

echo "Pulling new app image..."
if ! docker pull "$NEW_IMAGE"; then
    echo "Error: 이미지 pull 실패 ($NEW_IMAGE). 기존 컨테이너는 그대로 둔다"
    exit 1
fi

# P10 등에서 넣는 사전 검사는 이 아래, remove_app_container 전에 둔다

PREV_TAG=$(container_image_tag)
PREV_IMAGE_ID=$(container_image_id)
PREV_HEALTHY=no
if [ -n "$PREV_TAG" ] && direct_health; then
    PREV_HEALTHY=yes
fi
FLYWAY_BEFORE=$(flyway_snapshot)
NEW_TAG_FOR_HISTORY="$IMAGE_TAG"
echo "Previous image: ${PREV_TAG:-<none>} ${PREV_IMAGE_ID} healthy=${PREV_HEALTHY}"
echo "flyway_schema_history before deploy: ${FLYWAY_BEFORE:-<unknown>}"

echo "Stopping app container with graceful shutdown..."
echo "Removing old app container..."
remove_app_container

echo "Starting/updating all services..."
if ! docker compose -f "$COMPOSE_FILE" up -d; then
    fail_deploy "docker compose up failed"
fi

echo "Waiting for application to be healthy..."
HEALTH_RESULT=0
wait_healthy "$HEALTH_TIMEOUT" || HEALTH_RESULT=$?
if [ "$HEALTH_RESULT" -eq 2 ]; then
    fail_deploy "restart loop"
elif [ "$HEALTH_RESULT" -ne 0 ]; then
    fail_deploy "health check timeout"
fi

PUBLIC_STATUS=$(curl -s -m 10 -o /dev/null -w "%{http_code}" "$PUBLIC_HEALTH_URL" 2>/dev/null) || true
if [ "$PUBLIC_STATUS" = "200" ]; then
    echo "Application is healthy via nginx-proxy! (HTTPS $PUBLIC_STATUS)"
else
    echo "Warning: 외부 HTTPS 확인이 200이 아니다 (HTTPS ${PUBLIC_STATUS:-000}). nginx-proxy 라우팅·인증서를 확인한다"
fi

record_image_tag "$IMAGE_TAG"
record_history "OK $IMAGE_TAG prev=${PREV_TAG:-none}"

echo "Cleaning up old images (keep ${IMAGE_TAG} ${PREV_TAG:-}, latest)..."
remove_old_images
timeout 120 docker image prune -f || true

echo "=== Deployment Complete ==="
echo "Container status:"
docker ps --format "table {{.Names}}\t{{.Status}}\t{{.Ports}}" || true
echo ""
echo "To view logs:"
echo "  App: docker logs -f mykku-app"
echo "  Nginx: docker logs -f nginx-proxy"
echo "  SSL: docker logs -f letsencrypt"
echo "  File: tail -f /home/ubuntu/app/logs/mykku.log"

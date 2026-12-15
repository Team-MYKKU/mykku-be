#!/bin/bash
# dev 배포 스크립트. CD가 sudo로 실행한다. bash·dash 어느 쪽에서도 돌도록 POSIX sh 문법만 쓴다.
#
# 순서
#   1. 호스트 잠금, 입력·compose 검사, 새 이미지 pull. 이전 배포의 마이그레이션이 도는 중이면 멈춘다
#      (여기서 실패하면 기존 컨테이너를 건드리지 않고 exit 1)
#   2. 실행 중이던 이미지(태그·ID), 그 컨테이너의 정상 여부, flyway_schema_history 상태를 기록한다
#   3. 기존 컨테이너를 내리고 새 컨테이너를 올린다
#   4. 컨테이너 안 liveness가 연속 2번 200·UP이면 성공이다. 외부 HTTPS 결과는 경고로만 남긴다
#   5. 성공하면 ~/app/.env에 IMAGE_TAG를 기록하고, 1단계에서 떠 둔 설정 파일(compose·nginx·monitoring)을
#      그 태그와 함께 ~/app/.deploy-config/last-good에 남긴다. 지금·직전 이미지와 latest 말고 다른 sha 태그를 지운다
#   6. 실패(재시작 반복, 시간 초과, compose 오류)면 로그를 남기고 새 컨테이너를 멈춘 뒤 판단한다.
#      아래가 모두 맞을 때만 직전 이미지로 되돌린다. 되돌려도 exit 1로 끝낸다.
#      last-good이 직전 태그의 것이고, 그 compose가 검사를 통과하고, 상태를 가진 서비스(mysql 등) 정의가
#      같을 때만 설정 파일도 함께 되돌린다. 일부만 되돌려졌으면 롤백 실패로 본다
#        - 새 컨테이너 로그를 읽을 수 있고 마이그레이션을 시작한 흔적("Migrating schema")이 없다
#        - flyway_schema_history가 배포 전과 같다
#        - 직전 컨테이너가 배포 전에 정상이었고, 직전 태그가 지금도 같은 이미지 ID다
#      되돌리지 않으면 새 컨테이너를 다시 띄우고 .env의 IMAGE_TAG를 지운다.
#      그래야 손으로 compose up을 해도 옛 이미지가 새 스키마 위에서 뜨지 않는다
#
# 운영에서 넣는 값: DOCKER_USERNAME, IMAGE_TAG, MYSQL_ROOT_PASSWORD, MYSQL_DATABASE, LETSENCRYPT_EMAIL
# 시나리오 검증용으로만 바꾸는 값: MYKKU_APP_DIR, MYKKU_HEALTH_TIMEOUT, MYKKU_FLYWAY_EXTRA_WAIT,
#   MYKKU_PUBLIC_HEALTH_URL, MYKKU_TAG_PATTERN

set -e

APP_DIR="${MYKKU_APP_DIR:-/home/ubuntu/app}"
COMPOSE_FILE="$APP_DIR/docker-compose.dev.yml"
ENV_FILE="$APP_DIR/.env"
LOCK_FILE="$APP_DIR/.deploy.lock"
# 성공한 배포의 설정 파일. CD가 새 설정을 내려받아 덮어써도 실패하면 여기서 되돌린다
CONFIG_BACKUP_DIR="$APP_DIR/.deploy-config"
LAST_GOOD_DIR="$CONFIG_BACKUP_DIR/last-good"
# 이번 배포가 쓰는 설정 파일. 잠금을 잡은 뒤 바로 떠 둔다. 성공하면 last-good이 된다
CANDIDATE_DIR="$CONFIG_BACKUP_DIR/candidate"
CONFIG_ITEMS="docker-compose.dev.yml nginx monitoring"
# 이름 있는 볼륨에 데이터를 둔 서비스. 정의가 바뀐 배포는 설정을 되돌리지 않는다(예: 올라간 MySQL을 내리지 않는다)
STATEFUL_SERVICES="mysql redis loki grafana"
# 앱 종료 단계(timeout-per-shutdown-phase 30s)보다 길게 준다. compose의 stop_grace_period와 같다
STOP_TIMEOUT=45
DEPLOY_HISTORY_FILE="$APP_DIR/deploy-history.log"
APP_CONTAINER="mykku-app"
APP_SERVICE="mykku-app"
MYSQL_CONTAINER="mysql"
# nginx가 /actuator를 막으므로 외부 확인(경고용)은 정적 문서 경로로 한다
PUBLIC_HEALTH_URL="${MYKKU_PUBLIC_HEALTH_URL:-https://api.dev.mykku.kr/docs/index.html}"
HEALTH_TIMEOUT="${MYKKU_HEALTH_TIMEOUT:-240}"
HEALTH_INTERVAL=5
RESTART_LIMIT=3
FLYWAY_EXTRA_WAIT="${MYKKU_FLYWAY_EXTRA_WAIT:-600}"
# CD가 붙이는 이미지 태그(커밋 sha). 정리 대상은 이 형식만이다
TAG_PATTERN='^[0-9a-f]{40}$'
if [ -n "${MYKKU_TAG_PATTERN:-}" ]; then
    TAG_PATTERN="$MYKKU_TAG_PATTERN"
fi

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

# 손으로 돌린 배포와 CD가 겹치지 않게 한다. 잠금은 스크립트가 끝날 때 풀린다
exec 9>"$LOCK_FILE"
if ! flock -n 9; then
    echo "Error: 다른 배포가 돌고 있다 ($LOCK_FILE). 기존 컨테이너는 그대로 둔다"
    exit 1
fi

filter_app_log() {
    grep -v -e 'binding parameter' -e 'rejected value' || true
}

print_app_log_tail() {
    APP_LOG_STATUS=0
    APP_LOG_TAIL=$(docker logs mykku-app --tail 30 2>&1) || APP_LOG_STATUS=$?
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

now() {
    date +%s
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

# 리다이렉트를 따라간 로그인 화면 같은 응답을 정상으로 보지 않게 본문의 UP까지 본다
direct_health() {
    HEALTH_BODY=$(timeout 15 docker exec "$APP_CONTAINER" \
        wget -q -T 5 -O - http://localhost:8080/actuator/health/liveness 2>/dev/null) || return 1
    case "$HEALTH_BODY" in
        *'"status":"UP"'*) return 0 ;;
    esac
    return 1
}

# 0 마이그레이션 중, 1 아님, 2 알 수 없음(로그를 못 읽음).
# 컨테이너가 running이고 마지막 Flyway 로그가 "Migrating schema"일 때만 도는 중으로 본다.
# 마이그레이션 중에 죽어 재시작 중인 컨테이너는 도는 중으로 보지 않는다
flyway_state() {
    FLYWAY_CONTAINER_STATE=$(container_state)
    [ "${FLYWAY_CONTAINER_STATE% *}" = "running" ] || return 1
    FLYWAY_LOG=$(timeout 30 docker logs --tail 300 "$APP_CONTAINER" 2>&1) || return 2
    LAST_FLYWAY_LINE=$(printf '%s\n' "$FLYWAY_LOG" \
        | grep -E 'Migrating schema|Successfully applied|is up to date|Migration .* failed|APPLICATION FAILED TO START|Started [A-Za-z]+ in' \
        | tail -n 1) || LAST_FLYWAY_LINE=""
    case "$LAST_FLYWAY_LINE" in
        *"Migrating schema"*) return 0 ;;
    esac
    return 1
}

flyway_in_progress() {
    FLYWAY_RESULT=0
    flyway_state || FLYWAY_RESULT=$?
    [ "$FLYWAY_RESULT" -eq 0 ]
}

# 이 컨테이너가 마이그레이션을 시작한 적이 있는지 전체 로그에서 본다. 0 있음, 1 없음, 2 알 수 없음
migration_attempted() {
    ATTEMPT_LOG=$(timeout 60 docker logs "$APP_CONTAINER" 2>&1) || return 2
    if printf '%s\n' "$ATTEMPT_LOG" | grep -q 'Migrating schema'; then
        return 0
    fi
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
    DEADLINE=$(( $(now) + $1 ))
    STARTED_AT=$(now)
    OK_COUNT=0
    EXTENDED=0
    while :; do
        STATE=$(container_state)
        STATUS=${STATE% *}
        RESTARTS=${STATE#* }
        ELAPSED=$(( $(now) - STARTED_AT ))
        if [ "$STATUS" = "missing" ]; then
            echo "mykku-app 컨테이너가 없다"
            return 2
        fi
        if [ "$STATUS" = "running" ] && direct_health; then
            OK_COUNT=$((OK_COUNT + 1))
            if [ "$OK_COUNT" -ge 2 ]; then
                echo "App container is healthy (liveness UP, restarts=$RESTARTS, ${ELAPSED}s)"
                return 0
            fi
        else
            OK_COUNT=0
        fi
        if [ "$RESTARTS" -ge "$RESTART_LIMIT" ] && ! flyway_in_progress; then
            echo "mykku-app이 재시작을 반복한다 (restarts=$RESTARTS, status=$STATUS)"
            return 2
        fi
        if [ "$(now)" -ge "$DEADLINE" ]; then
            if [ "$EXTENDED" -eq 0 ] && flyway_in_progress; then
                echo "Flyway 마이그레이션이 도는 중이라 ${FLYWAY_EXTRA_WAIT}s 더 기다린다"
                DEADLINE=$(( $(now) + FLYWAY_EXTRA_WAIT ))
                EXTENDED=1
            else
                echo "Health check timeout (${ELAPSED}s, status=$STATUS, restarts=$RESTARTS)"
                return 1
            fi
        fi
        echo "Waiting for health check... (${ELAPSED}s, status=$STATUS, restarts=$RESTARTS)"
        sleep "$HEALTH_INTERVAL"
    done
}

# 0 끝남, 1 시간 안에 안 끝남, 2 로그를 못 읽어 알 수 없음
wait_flyway_finished() {
    FLYWAY_DEADLINE=$(( $(now) + FLYWAY_EXTRA_WAIT ))
    while :; do
        FLYWAY_RESULT=0
        flyway_state || FLYWAY_RESULT=$?
        case "$FLYWAY_RESULT" in
            1) return 0 ;;
            2) return 2 ;;
        esac
        if [ "$(now)" -ge "$FLYWAY_DEADLINE" ]; then
            return 1
        fi
        echo "Flyway 마이그레이션이 끝나기를 기다린다"
        sleep "$HEALTH_INTERVAL"
    done
}

remove_app_container() {
    if timeout 15 docker ps -q -f "name=^${APP_CONTAINER}\$" | grep -q .; then
        docker stop -t "$STOP_TIMEOUT" "$APP_CONTAINER" || true
    fi
    docker rm -f "$APP_CONTAINER" 2>/dev/null || true
}

# .env의 IMAGE_TAG 줄을 바꾸거나($1이 비면) 지운다. 다른 줄과 소유자·권한은 그대로 두고,
# 같은 디렉터리의 0600 임시 파일에 다 쓴 뒤에만 바꿔 넣는다
write_image_tag() {
    TMP_ENV=$(mktemp "$ENV_FILE.tmp.XXXXXX") || { echo "Warning: .env 임시 파일을 만들지 못했다"; return 1; }
    if [ -f "$ENV_FILE" ]; then
        GREP_STATUS=0
        grep -v '^IMAGE_TAG=' "$ENV_FILE" > "$TMP_ENV" || GREP_STATUS=$?
        if [ "$GREP_STATUS" -gt 1 ]; then
            rm -f "$TMP_ENV"
            echo "Warning: $ENV_FILE을 읽지 못했다"
            return 1
        fi
        chown --reference="$ENV_FILE" "$TMP_ENV" 2>/dev/null || true
        chmod --reference="$ENV_FILE" "$TMP_ENV" 2>/dev/null || true
    else
        chmod 644 "$TMP_ENV"
    fi
    if [ -n "$1" ] && ! printf 'IMAGE_TAG=%s\n' "$1" >> "$TMP_ENV"; then
        rm -f "$TMP_ENV"
        echo "Warning: $ENV_FILE에 쓰지 못했다"
        return 1
    fi
    if ! mv -f "$TMP_ENV" "$ENV_FILE"; then
        rm -f "$TMP_ENV"
        echo "Warning: $ENV_FILE을 바꾸지 못했다"
        return 1
    fi
    if [ -n "$1" ]; then
        echo "Recorded IMAGE_TAG=$1 in $ENV_FILE"
    else
        echo "Removed IMAGE_TAG from $ENV_FILE. 다음 compose up 전에 어떤 이미지를 띄울지 정해서 넣는다"
    fi
}

# 지금 이미지와 직전 이미지만 남기고 다른 sha 태그를 지운다. latest와 sha 형식이 아닌 태그는 건드리지 않는다.
# 컨테이너가 쓰는 이미지는 rmi가 거부하므로 실패는 넘긴다
remove_old_images() {
    timeout 30 docker images "$IMAGE_REPO" --format '{{.Tag}}' 2>/dev/null | while read -r OLD_TAG; do
        printf '%s\n' "$OLD_TAG" | grep -Eq "$TAG_PATTERN" || continue
        [ "$OLD_TAG" = "$IMAGE_TAG" ] && continue
        [ "$OLD_TAG" = "$PREV_TAG" ] && continue
        echo "Removing old image ${IMAGE_REPO}:${OLD_TAG}"
        timeout 60 docker rmi "${IMAGE_REPO}:${OLD_TAG}" >/dev/null 2>&1 || echo "  (지우지 못했다: ${OLD_TAG})"
    done
    return 0
}

# 이번 배포가 쓰는 설정 파일을 candidate에 떠 둔다. 0 성공, 1 실패(그러면 이번 배포는 설정 백업·복원을 하지 않는다)
snapshot_candidate_config() {
    mkdir -p "$CONFIG_BACKUP_DIR" 2>/dev/null && chmod 700 "$CONFIG_BACKUP_DIR" 2>/dev/null \
        || { echo "Warning: $CONFIG_BACKUP_DIR을 만들지 못했다"; return 1; }
    rm -rf "$CANDIDATE_DIR" "$CONFIG_BACKUP_DIR"/tmp.* 2>/dev/null || true
    SNAP_TMP=$(mktemp -d "$CONFIG_BACKUP_DIR/tmp.XXXXXX") || { echo "Warning: 설정 스냅숏 임시 디렉터리를 만들지 못했다"; return 1; }
    for ITEM in $CONFIG_ITEMS; do
        [ -e "$APP_DIR/$ITEM" ] || continue
        if ! cp -a "$APP_DIR/$ITEM" "$SNAP_TMP/"; then
            rm -rf "$SNAP_TMP"
            echo "Warning: $ITEM을 설정 스냅숏에 복사하지 못했다"
            return 1
        fi
    done
    if ! mv "$SNAP_TMP" "$CANDIDATE_DIR"; then
        rm -rf "$SNAP_TMP"
        echo "Warning: 설정 스냅숏을 두지 못했다"
        return 1
    fi
}

# 성공하면 candidate를 태그와 함께 last-good으로 바꿔 넣는다. TAG까지 다 쓴 뒤에만 바꾼다
save_last_good_config() {
    if [ "$CANDIDATE_OK" != "yes" ] || [ ! -d "$CANDIDATE_DIR" ]; then
        echo "Warning: 이번 배포의 설정 스냅숏이 없다"
        return 1
    fi
    if ! printf '%s\n' "$1" > "$CANDIDATE_DIR/TAG" || [ "$(cat "$CANDIDATE_DIR/TAG" 2>/dev/null)" != "$1" ]; then
        rm -f "$CANDIDATE_DIR/TAG"
        echo "Warning: 설정 스냅숏에 태그를 쓰지 못했다"
        return 1
    fi
    rm -rf "$LAST_GOOD_DIR.old"
    if [ -d "$LAST_GOOD_DIR" ] && ! mv "$LAST_GOOD_DIR" "$LAST_GOOD_DIR.old"; then
        echo "Warning: 이전 설정 백업을 옮기지 못했다"
        return 1
    fi
    if ! mv "$CANDIDATE_DIR" "$LAST_GOOD_DIR"; then
        mv "$LAST_GOOD_DIR.old" "$LAST_GOOD_DIR" 2>/dev/null || true
        echo "Warning: 설정 백업을 바꿔 넣지 못했다"
        return 1
    fi
    rm -rf "$LAST_GOOD_DIR.old"
    echo "Saved deploy config for $1 in $LAST_GOOD_DIR"
}

compose_services() {
    docker compose --project-directory "$APP_DIR" -f "$1" config --services 2>/dev/null
}

# 두 compose 파일에서 한 서비스의 해석된 정의. 같은 프로젝트 이름·디렉터리로 해석해 파일 위치 차이를 없앤다
compose_service_def() {
    docker compose -p mykku-compare --project-directory "$APP_DIR" -f "$1" config "$2" 2>/dev/null || echo "(none)"
}

# 0 같음, 1 다름
stateful_services_unchanged() {
    for SVC in $STATEFUL_SERVICES; do
        if [ "$(compose_service_def "$LAST_GOOD_DIR/docker-compose.dev.yml" "$SVC")" \
            != "$(compose_service_def "$CANDIDATE_DIR/docker-compose.dev.yml" "$SVC")" ]; then
            CHANGED_STATEFUL="$SVC"
            return 1
        fi
    done
    return 0
}

# last-good을 지금 설정 파일 자리로 되돌린다. 0 되돌림, 1 안 함(조건 안 맞음), 2 일부만 되돌림.
# nginx-proxy 등은 파일 하나를 바인드 마운트해 inode를 잡고 있으므로 파일을 바꿔 끼우지 않고 내용을 덮어쓴다.
# 이번 배포에만 있던 파일은 지우지 않고 .deploy-config/removed-<시각>으로 옮긴다
restore_last_good_config() {
    CONFIG_CHANGED_ITEMS=""
    CANDIDATE_ONLY_SERVICES=""
    if [ ! -f "$LAST_GOOD_DIR/TAG" ]; then
        echo "Config restore skipped: 설정 백업($LAST_GOOD_DIR)이 없다. 새 배포의 설정 파일을 그대로 쓴다"
        return 1
    fi
    BACKUP_TAG=$(cat "$LAST_GOOD_DIR/TAG" 2>/dev/null) || BACKUP_TAG=""
    if [ "$BACKUP_TAG" != "$1" ]; then
        echo "Config restore skipped: 설정 백업이 직전 이미지 것이 아니다 (backup=${BACKUP_TAG:-?} prev=$1). 새 배포의 설정 파일을 그대로 쓴다"
        return 1
    fi
    if [ "$CANDIDATE_OK" != "yes" ] || [ ! -f "$CANDIDATE_DIR/docker-compose.dev.yml" ]; then
        echo "Config restore skipped: 이번 배포의 설정 스냅숏이 없어 무엇이 바뀌었는지 모른다. 새 배포의 설정 파일을 그대로 쓴다"
        return 1
    fi
    if [ ! -f "$LAST_GOOD_DIR/docker-compose.dev.yml" ] \
        || ! docker compose --project-directory "$APP_DIR" -f "$LAST_GOOD_DIR/docker-compose.dev.yml" config -q >/dev/null 2>&1; then
        echo "Config restore skipped: 설정 백업의 docker-compose.dev.yml이 검사를 통과하지 못했다. 새 배포의 설정 파일을 그대로 쓴다"
        return 1
    fi
    CHANGED_STATEFUL=""
    if ! stateful_services_unchanged; then
        echo "Config restore skipped: 상태를 가진 서비스 $CHANGED_STATEFUL 정의가 바뀌었다. 데이터가 새 정의로 바뀌었을 수 있어"
        echo "  설정을 되돌리지 않고 앱만 되돌린다. 필요하면 확인한 뒤 손으로 되돌린다: $LAST_GOOD_DIR"
        return 1
    fi

    BACKUP_SERVICES=$(compose_services "$LAST_GOOD_DIR/docker-compose.dev.yml")
    for SVC in $(compose_services "$CANDIDATE_DIR/docker-compose.dev.yml"); do
        printf '%s\n' "$BACKUP_SERVICES" | grep -qx "$SVC" || CANDIDATE_ONLY_SERVICES="$CANDIDATE_ONLY_SERVICES $SVC"
    done
    for ITEM in $CONFIG_ITEMS; do
        if [ -e "$CANDIDATE_DIR/$ITEM" ] || [ -e "$LAST_GOOD_DIR/$ITEM" ]; then
            diff -r -q "$CANDIDATE_DIR/$ITEM" "$LAST_GOOD_DIR/$ITEM" >/dev/null 2>&1 \
                || CONFIG_CHANGED_ITEMS="$CONFIG_CHANGED_ITEMS $ITEM"
        fi
    done

    QUARANTINE_DIR="$CONFIG_BACKUP_DIR/removed-$(date -u +%Y%m%dT%H%M%SZ)"
    for ITEM in $CONFIG_ITEMS; do
        [ -e "$LAST_GOOD_DIR/$ITEM" ] || continue
        if [ -d "$LAST_GOOD_DIR/$ITEM" ]; then
            mkdir -p "$APP_DIR/$ITEM" && cp -a "$LAST_GOOD_DIR/$ITEM/." "$APP_DIR/$ITEM/"
        else
            cp -a "$LAST_GOOD_DIR/$ITEM" "$APP_DIR/$ITEM"
        fi || { echo "Config restore failed: $ITEM을 되돌리지 못했다. 설정 파일이 섞여 있을 수 있다 (백업: $LAST_GOOD_DIR)"; return 2; }
        [ -d "$CANDIDATE_DIR/$ITEM" ] || continue
        if ! (cd "$CANDIDATE_DIR" && find "$ITEM" -type f) | while IFS= read -r REL; do
            [ -e "$LAST_GOOD_DIR/$REL" ] && continue
            [ -e "$APP_DIR/$REL" ] || continue
            mkdir -p "$QUARANTINE_DIR/$(dirname "$REL")" && mv "$APP_DIR/$REL" "$QUARANTINE_DIR/$REL" || exit 1
            echo "Moved $REL (이번 배포에만 있던 파일) to $QUARANTINE_DIR"
        done; then
            echo "Config restore failed: 이번 배포에만 있던 $ITEM 파일을 옮기지 못했다 (백업: $LAST_GOOD_DIR)"
            return 2
        fi
    done
    echo "Restored deploy config of $1 (changed:${CONFIG_CHANGED_ITEMS:- none})"
    return 0
}

# 되돌린 설정 파일을 이미 읽은 서비스를 다시 띄우고, 이번 배포에만 있던 서비스는 멈춘다(지우지 않는다)
reconcile_restored_services() {
    LIVE_SERVICES=$(compose_services "$COMPOSE_FILE")
    for ITEM in $CONFIG_CHANGED_ITEMS; do
        case "$ITEM" in
            nginx) CONSUMERS="nginx-proxy" ;;
            monitoring) CONSUMERS="loki promtail grafana" ;;
            *) CONSUMERS="" ;;
        esac
        for SVC in $CONSUMERS; do
            printf '%s\n' "$LIVE_SERVICES" | grep -qx "$SVC" || continue
            echo "Restarting $SVC ($ITEM 설정을 되돌림)"
            timeout 120 docker compose -f "$COMPOSE_FILE" restart "$SVC" >/dev/null 2>&1 \
                || echo "Warning: $SVC를 다시 띄우지 못했다"
        done
    done
    for SVC in $CANDIDATE_ONLY_SERVICES; do
        echo "Stopping $SVC (이번 배포에만 있던 서비스, 컨테이너는 남긴다)"
        timeout 120 docker compose --project-directory "$APP_DIR" -f "$CANDIDATE_DIR/docker-compose.dev.yml" stop "$SVC" \
            >/dev/null 2>&1 || echo "Warning: $SVC를 멈추지 못했다"
    done
}

record_history() {
    printf '%s %s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)" "$1" >> "$DEPLOY_HISTORY_FILE" 2>/dev/null || true
}

# 되돌리지 않을 때: 멈춰 둔 새 컨테이너를 원래 재시작 정책으로 다시 띄운다
resume_candidate() {
    docker update --restart=unless-stopped "$APP_CONTAINER" >/dev/null 2>&1 || echo "Warning: 재시작 정책을 되돌리지 못했다"
    docker start "$APP_CONTAINER" >/dev/null 2>&1 || echo "Warning: mykku-app을 다시 띄우지 못했다"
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

    # 새 컨테이너가 마이그레이션 도중이면 내리지 않는다. 끝나면 멈춘 뒤에 DB와 로그를 본다
    docker update --restart=no "$APP_CONTAINER" >/dev/null 2>&1 || true
    FLYWAY_WAIT_RESULT=0
    wait_flyway_finished || FLYWAY_WAIT_RESULT=$?
    if [ "$FLYWAY_WAIT_RESULT" -eq 1 ]; then
        echo "Rollback skipped: Flyway 마이그레이션이 ${FLYWAY_EXTRA_WAIT}s 넘게 돌고 있어 컨테이너를 내리지 않는다"
        resume_candidate
        return 1
    fi
    if [ "$FLYWAY_WAIT_RESULT" -eq 2 ]; then
        echo "Rollback skipped: mykku-app 로그를 읽지 못해 마이그레이션 상태를 알 수 없다"
        resume_candidate
        return 1
    fi
    docker stop -t "$STOP_TIMEOUT" "$APP_CONTAINER" >/dev/null 2>&1 || true

    ATTEMPT_RESULT=0
    migration_attempted || ATTEMPT_RESULT=$?
    if [ "$ATTEMPT_RESULT" -ne 1 ]; then
        if [ "$ATTEMPT_RESULT" -eq 0 ]; then
            echo "Rollback skipped: 새 컨테이너가 마이그레이션을 시작했다. MySQL DDL은 기록 전에 반영될 수 있다"
        else
            echo "Rollback skipped: mykku-app 로그를 읽지 못해 마이그레이션 시도 여부를 알 수 없다"
        fi
        echo "직전 이미지가 지금 스키마에서 맞게 도는지 확인한 뒤 손으로 되돌린다: IMAGE_TAG=$PREV_TAG"
        resume_candidate
        return 1
    fi
    FLYWAY_AFTER=$(flyway_snapshot)
    if [ -z "$FLYWAY_BEFORE" ] || [ -z "$FLYWAY_AFTER" ]; then
        echo "Rollback skipped: flyway_schema_history를 읽지 못했다 (before='$FLYWAY_BEFORE' after='$FLYWAY_AFTER')"
        resume_candidate
        return 1
    fi
    if [ "$FLYWAY_BEFORE" != "$FLYWAY_AFTER" ]; then
        echo "Rollback skipped: 새 마이그레이션 기록이 생겼다 (before=$FLYWAY_BEFORE after=$FLYWAY_AFTER)"
        echo "직전 이미지가 새 스키마에서 맞게 도는지 확인한 뒤 손으로 되돌린다: IMAGE_TAG=$PREV_TAG"
        resume_candidate
        return 1
    fi

    # 태그가 다른 이미지로 바뀌었으면 배포 전에 돌던 것과 다른 이미지가 뜬다. 그때는 되돌리지 않는다
    PREV_IMAGE="${IMAGE_REPO}:${PREV_TAG}"
    PREV_IMAGE_ID_NOW=$(timeout 15 docker image inspect -f '{{.Id}}' "$PREV_IMAGE" 2>/dev/null) || PREV_IMAGE_ID_NOW=""
    if [ -z "$PREV_IMAGE_ID_NOW" ] || [ "$PREV_IMAGE_ID_NOW" != "$PREV_IMAGE_ID" ]; then
        echo "Rollback skipped: $PREV_IMAGE가 배포 전 이미지($PREV_IMAGE_ID)와 다르거나 없다 (now='$PREV_IMAGE_ID_NOW')"
        resume_candidate
        return 1
    fi

    echo "=== Rolling back to $PREV_IMAGE ==="
    IMAGE_TAG="$PREV_TAG"
    export IMAGE_TAG
    RESTORE_RESULT=0
    restore_last_good_config "$PREV_TAG" || RESTORE_RESULT=$?
    if [ "$RESTORE_RESULT" -eq 2 ]; then
        echo "Rollback failed: 설정 파일을 일부만 되돌렸다. 새 컨테이너를 다시 띄우고 손으로 맞춘다"
        resume_candidate
        return 1
    fi
    remove_app_container
    # pull_policy 기본값(missing)이라 위에서 확인한 로컬 이미지를 쓴다. 뜬 뒤 ID를 한 번 더 본다.
    # 설정을 되돌렸으면 다른 서비스도 직전 정의로 맞추고, 아니면 앱만 띄운다
    if [ "$RESTORE_RESULT" -eq 0 ]; then
        if ! docker compose -f "$COMPOSE_FILE" up -d; then
            echo "Rollback failed: docker compose up 실패"
            return 1
        fi
        reconcile_restored_services
    elif ! docker compose -f "$COMPOSE_FILE" up -d --no-deps "$APP_SERVICE"; then
        echo "Rollback failed: docker compose up 실패"
        return 1
    fi
    if [ "$(container_image_id)" != "$PREV_IMAGE_ID" ]; then
        echo "Rollback failed: 되돌린 컨테이너의 이미지가 배포 전과 다르다 ($(container_image_id))"
        return 1
    fi
    if ! wait_healthy "$HEALTH_TIMEOUT"; then
        echo "Rollback failed: 직전 이미지도 정상 응답하지 않는다"
        print_failure_logs
        return 1
    fi
    write_image_tag "$PREV_TAG" || true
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
        write_image_tag "" || true
        record_history "FAILED $NEW_TAG_FOR_HISTORY reason=$1 rolled-back-to=none"
    fi
    timeout 15 docker ps -a --filter "name=^${APP_CONTAINER}\$" --format "table {{.Names}}\t{{.Image}}\t{{.Status}}" || true
    exit 1
}

# CD는 잠금 전에 설정 파일을 내려받는다. 잠금을 잡은 뒤 바로 떠 두어, 기다리는 동안 다른 배포가
# 파일을 바꿔도 이번 배포의 백업·비교는 이 스냅숏으로 한다
CANDIDATE_OK=no
if snapshot_candidate_config; then
    CANDIDATE_OK=yes
fi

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

# 이전 배포가 롤백하지 않고 남긴 컨테이너가 아직 마이그레이션 중이면 내리지 않는다
FLYWAY_RESULT=0
flyway_state || FLYWAY_RESULT=$?
if [ "$FLYWAY_RESULT" -eq 0 ]; then
    echo "Error: 지금 mykku-app이 Flyway 마이그레이션 중이다. 끝난 뒤 다시 배포한다. 기존 컨테이너는 그대로 둔다"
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

# 상태 코드만 보므로 HEAD로 묻는다(문서 본문 약 1.4MB를 받지 않는다)
PUBLIC_STATUS=$(curl -s -I -m 10 -o /dev/null -w "%{http_code}" "$PUBLIC_HEALTH_URL" 2>/dev/null) || true
if [ "$PUBLIC_STATUS" = "200" ]; then
    echo "Application is healthy via nginx-proxy! (HTTPS $PUBLIC_STATUS)"
else
    echo "Warning: 외부 HTTPS 확인이 200이 아니다 (HTTPS ${PUBLIC_STATUS:-000}). nginx-proxy 라우팅·인증서를 확인한다"
fi

write_image_tag "$IMAGE_TAG" || echo "Warning: 배포는 성공했지만 .env에 IMAGE_TAG를 기록하지 못했다"
record_history "OK $IMAGE_TAG prev=${PREV_TAG:-none}"
save_last_good_config "$IMAGE_TAG" || echo "Warning: 배포는 성공했지만 설정 백업을 남기지 못했다. 다음 실패 때 설정 파일은 되돌리지 않는다"

echo "Cleaning up old images (keep ${IMAGE_TAG} ${PREV_TAG:-}, latest)..."
remove_old_images
timeout 120 docker image prune -f --filter "until=24h" || true

echo "=== Deployment Complete ==="
echo "Container status:"
docker ps --format "table {{.Names}}\t{{.Status}}\t{{.Ports}}" || true
echo ""
echo "To view logs:"
echo "  App: docker logs -f mykku-app"
echo "  Nginx: docker logs -f nginx-proxy"
echo "  SSL: docker logs -f letsencrypt"
echo "  File: tail -f /home/ubuntu/app/logs/mykku.log"

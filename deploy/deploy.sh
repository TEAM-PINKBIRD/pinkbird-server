#!/usr/bin/env bash
# EC2에서 root로 실행된다. GitHub Actions가 SSM Run Command로 호출한다.
# 사용법: deploy.sh <ECR 이미지 URI>
set -euo pipefail

IMAGE="$1"
REGION="ap-northeast-2"
PARAM_PATH="/pinkbird/prod"
DIR="$(cd "$(dirname "$0")" && pwd)"
APP="pinkbird-app"
PREV="pinkbird-app-prev"
NETWORK="pinkbird"
ENV_FILE="$DIR/.env"
FAILURE_LOG="$DIR/last-failure.log"

umask 077
rm -f "$FAILURE_LOG"
params="$(aws ssm get-parameters-by-path --region "$REGION" --path "$PARAM_PATH" \
  --with-decryption --query 'Parameters[].[Name,Value]' --output text)"
while IFS=$'\t' read -r name value; do
  printf '%s=%s\n' "${name##*/}" "$value"
done <<<"$params" >"$ENV_FILE"

for key in DB_URL DB_USERNAME DB_PASSWORD; do
  grep -q "^$key=." "$ENV_FILE" || { echo "Parameter Store에 $PARAM_PATH/$key 값이 없습니다."; exit 1; }
done

aws ecr get-login-password --region "$REGION" |
  docker login --username AWS --password-stdin "${IMAGE%%/*}"
docker pull "$IMAGE"

# SITE_ADDRESS가 도메인이면 Caddy가 HTTPS 인증서를 자동 발급하고, 없으면 HTTP(80)로 동작한다.
site_address="$(sed -n 's/^SITE_ADDRESS=//p' "$ENV_FILE")"
# 실행 중인 서버를 건드리기 전에 Caddy 설정 오류를 먼저 걸러낸다.
docker run --rm -e SITE_ADDRESS="${site_address:-:80}" \
  -v "$DIR/Caddyfile:/etc/caddy/Caddyfile:ro" caddy:2-alpine \
  caddy validate --config /etc/caddy/Caddyfile

docker network inspect "$NETWORK" >/dev/null 2>&1 || docker network create "$NETWORK"

# 사용법: healthy <curl 인자...>
healthy() {
  for _ in $(seq 1 60); do
    curl -fsS --max-time 2 "$@" >/dev/null 2>&1 && return 0
    sleep 2
  done
  return 1
}
APP_URL="http://127.0.0.1:8080/api/health"

# 이전 컨테이너는 헬스체크가 끝날 때까지 롤백용으로 남겨둔다.
if docker container inspect "$PREV" >/dev/null 2>&1; then
  # 지난 배포가 중간에 끊긴 경우다. 검증되지 않은 APP을 버리고 정상이던 PREV를 지킨다.
  docker rm -f "$APP" >/dev/null 2>&1 || true
elif docker container inspect "$APP" >/dev/null 2>&1; then
  docker stop "$APP"
  docker rename "$APP" "$PREV"
fi

if docker run -d --name "$APP" --network "$NETWORK" --restart unless-stopped \
  -p 127.0.0.1:8080:8080 --env-file "$ENV_FILE" -e SPRING_PROFILES_ACTIVE=prod \
  --log-opt max-size=10m --log-opt max-file=5 "$IMAGE" && healthy "$APP_URL"; then
  echo "새 버전 헬스체크 성공: $IMAGE"
else
  # 공개 저장소의 Actions 로그에 DB 주소 등이 남지 않도록 서버 파일에만 저장한다.
  docker logs --tail 500 "$APP" >"$FAILURE_LOG" 2>&1 || true
  echo "새 버전 기동 실패. 서버의 ${FAILURE_LOG}를 확인하세요."
  docker rm -f "$APP" >/dev/null 2>&1 || true
  if docker container inspect "$PREV" >/dev/null 2>&1; then
    docker rename "$PREV" "$APP"
    docker start "$APP"
    if healthy "$APP_URL"; then
      echo "이전 버전으로 되돌렸습니다."
    else
      echo "이전 버전도 응답하지 않습니다. 서버를 직접 확인해야 합니다."
    fi
  fi
  exit 1
fi

docker rm -f "$PREV" >/dev/null 2>&1 || true

docker rm -f pinkbird-caddy >/dev/null 2>&1 || true
docker run -d --name pinkbird-caddy --network "$NETWORK" --restart unless-stopped \
  -p 80:80 -p 443:443 -e SITE_ADDRESS="${site_address:-:80}" \
  -v "$DIR/Caddyfile:/etc/caddy/Caddyfile:ro" -v pinkbird-caddy-data:/data \
  --log-opt max-size=10m --log-opt max-file=5 caddy:2-alpine

# 앱이 정상이어도 Caddy가 응답하지 않으면 외부에서 접속할 수 없으므로 배포 실패로 처리한다.
if [[ -z "$site_address" || "$site_address" == :80 ]]; then
  proxy_check=(http://127.0.0.1/api/health)
else
  proxy_check=(--resolve "$site_address:443:127.0.0.1" "https://$site_address/api/health")
fi
if ! healthy "${proxy_check[@]}"; then
  docker logs --tail 500 pinkbird-caddy >"$FAILURE_LOG" 2>&1 || true
  echo "Caddy가 응답하지 않습니다. 서버의 ${FAILURE_LOG}를 확인하세요."
  exit 1
fi

docker image prune -af >/dev/null

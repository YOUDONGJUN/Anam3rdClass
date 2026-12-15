#!/usr/bin/env bash
# Maven Central 이 GitHub 서버에 가끔 429(요청이 너무 많음)를 돌려준다.
# 받기만 하는 명령(의존성 · Maven 내려받기)을 20 · 40 · 60초 쉬며 세 번 더 해 본다.
# 테스트 · 빌드처럼 코드 때문에 실패할 수 있는 명령에는 쓰지 않는다 (같은 실패를 되풀이하게 된다).
# 연결이 멈추면 Maven 은 30분을 기다리므로 한 번에 5분까지만 기다리고 다시 한다.
set -u
for n in 1 2 3 4; do
  timeout 300 "$@" && exit 0
  [ "$n" = 4 ] && break
  echo "::warning::받기에 실패해서 $((n * 20))초 뒤 다시 해 봐요 ($n/3): $*"
  sleep $((n * 20))
done
exit 1

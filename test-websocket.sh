#!/usr/bin/env bash
set -euo pipefail

API_URL="${API_URL:-http://localhost:8080}"
WS_URL="${WS_URL:-ws://localhost:8080/ws}"

if ! command -v curl >/dev/null 2>&1; then
  echo "curl is required"
  exit 1
fi

if ! command -v websocat >/dev/null 2>&1; then
  echo "websocat is required. Install from https://github.com/vi/websocat"
  exit 1
fi

echo "Creating document..."
DOC_JSON=$(curl -sS -X POST "$API_URL/api/documents" \
  -H "Content-Type: application/json" \
  -d '{"title":"OT Test","content":"abc"}')

DOC_ID=$(echo "$DOC_JSON" | sed -n 's/.*"id"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p')
if [ -z "$DOC_ID" ]; then
  echo "Failed to extract document id from: $DOC_JSON"
  exit 1
fi

TMP_DIR=$(mktemp -d)
A_IN="$TMP_DIR/a.in"
B_IN="$TMP_DIR/b.in"
A_OUT="$TMP_DIR/a.out"
B_OUT="$TMP_DIR/b.out"

mkfifo "$A_IN" "$B_IN"

cleanup() {
  set +e
  [ -n "${A_PID:-}" ] && kill "$A_PID" >/dev/null 2>&1
  [ -n "${B_PID:-}" ] && kill "$B_PID" >/dev/null 2>&1
  rm -rf "$TMP_DIR"
}
trap cleanup EXIT

echo "Starting two websocket clients..."
(cat "$A_IN" | websocat "$WS_URL" | tee "$A_OUT") &
A_PID=$!
(cat "$B_IN" | websocat "$WS_URL" | tee "$B_OUT") &
B_PID=$!

sleep 1

echo "Sending JOIN messages..."
printf '{"type":"JOIN","documentId":"%s","userId":"u1","username":"Alice"}\n' "$DOC_ID" > "$A_IN"
printf '{"type":"JOIN","documentId":"%s","userId":"u2","username":"Bob"}\n' "$DOC_ID" > "$B_IN"

sleep 1

echo "Sending concurrent OPERATION messages..."
printf '{"type":"OPERATION","documentId":"%s","userId":"u1","operation":{"type":"insert","position":0,"text":"X"},"clientVersion":0}\n' "$DOC_ID" > "$A_IN" &
printf '{"type":"OPERATION","documentId":"%s","userId":"u2","operation":{"type":"insert","position":3,"text":"Y"},"clientVersion":0}\n' "$DOC_ID" > "$B_IN" &

sleep 2

echo "---- Client A Messages ----"
cat "$A_OUT" || true
echo "---- Client B Messages ----"
cat "$B_OUT" || true

echo "Fetching final document state..."
FINAL_DOC=$(curl -sS "$API_URL/api/documents/$DOC_ID")
echo "$FINAL_DOC"

kill "$A_PID" >/dev/null 2>&1 || true
kill "$B_PID" >/dev/null 2>&1 || true

echo "Done."

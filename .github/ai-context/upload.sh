#!/usr/bin/env bash
# Upload one snapshot to the AI-Context Drive folder through the Apps Script webhook.
#
# Usage: DRIVE_WEBHOOK_URL=... DRIVE_WEBHOOK_TOKEN=... bash upload.sh <file> [drive-name] [folder]
#   drive-name defaults to the file's base name and must match [A-Za-z0-9._-]+\.txt
#   folder: subfolder of AI-Context (the repo label, e.g. ironlog); empty = the AI-Context root
#
# Prints the webhook's JSON reply. Exits 0 only when the reply contains "ok":true
# (Apps Script answers HTTP 200 even when the script fails, so the status code proves nothing).
# AI_SYNC_CURL=<path> replaces curl (offline tests only).
# Used by CI (copied into repos as .github/ai-context/upload.sh) and by scripts/sync-snapshot.sh.
set -euo pipefail

file="${1:?usage: upload.sh <file> [drive-name]}"
name="${2:-$(basename "$file")}"
folder="${3:-}"
: "${DRIVE_WEBHOOK_URL:?DRIVE_WEBHOOK_URL is not set}"
: "${DRIVE_WEBHOOK_TOKEN:?DRIVE_WEBHOOK_TOKEN is not set}"
[[ -f "$file" ]] || { echo "upload.sh: no such file: $file" >&2; exit 1; }
[[ "$name" =~ ^[A-Za-z0-9][A-Za-z0-9._-]*\.txt$ ]] || { echo "upload.sh: bad drive name: $name" >&2; exit 1; }
[[ -z "$folder" || "$folder" =~ ^[A-Za-z0-9][A-Za-z0-9._-]*$ ]] || { echo "upload.sh: bad folder: $folder" >&2; exit 1; }
[[ "$DRIVE_WEBHOOK_TOKEN" =~ ^[A-Za-z0-9_-]+$ ]] || { echo "upload.sh: token must be URL-safe ([A-Za-z0-9_-])" >&2; exit 1; }

# No -X POST: with -L, curl must re-issue Google's 302 redirect as a GET to fetch the reply.
# Google sometimes answers with an HTML error page instead of the script's JSON (seen in CI on
# the 7th of 9 uploads); those, and network errors, are retried. A JSON {"ok":false} is final.
attempts="${AI_SYNC_ATTEMPTS:-4}"
for ((i = 1; i <= attempts; i++)); do
  reply="$("${AI_SYNC_CURL:-curl}" -sS -L --retry 3 --retry-delay 5 --max-time 300     -H 'Content-Type: text/plain; charset=utf-8'     --data-binary "@${file}"     "${DRIVE_WEBHOOK_URL}?token=${DRIVE_WEBHOOK_TOKEN}&name=${name}${folder:+&folder=${folder}}")" || reply=""
  verdict="$(printf '%s' "$reply" | node -e '
    let s = ""; process.stdin.on("data", (d) => (s += d)).on("end", () => {
      try { const j = JSON.parse(s); console.log(j && j.ok === true ? "ok" : "refused"); } catch { console.log("garbled"); }
    });')"
  case "$verdict" in
    ok) echo "$reply"; exit 0 ;;
    refused) echo "upload.sh: webhook refused ${name}: ${reply:0:300}" >&2; exit 1 ;;
  esac
  if (( i < attempts )); then
    echo "upload.sh: no JSON reply for ${name} (attempt ${i}/${attempts}); retrying in $((i * ${AI_SYNC_RETRY_DELAY:-15}))s" >&2
    sleep $((i * ${AI_SYNC_RETRY_DELAY:-15}))
  fi
done
echo "upload.sh: webhook did not confirm ${name} after ${attempts} attempts. Last reply (first 300 chars): ${reply:0:300}" >&2
exit 1

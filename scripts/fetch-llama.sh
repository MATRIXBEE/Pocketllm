#!/usr/bin/env bash
# Fetch the pinned llama.cpp source into app/src/main/cpp/third_party/llama.cpp.
#
# Reproducible: the tag and the exact commit come from ../llama.cpp.pin, and the
# script fails if the checked-out commit is not the pinned one.
#
# Usage: scripts/fetch-llama.sh          (no-op if the pinned commit is present)
#        scripts/fetch-llama.sh --force  (delete and re-fetch)
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck disable=SC1091
source <(grep -E '^LLAMA_CPP_[A-Z_]+=' "$ROOT/llama.cpp.pin")

DEST="$ROOT/app/src/main/cpp/third_party/llama.cpp"

if [[ "${1:-}" == "--force" ]]; then
  rm -rf "$DEST"
fi

if [[ -d "$DEST/.git" ]]; then
  CURRENT="$(git -C "$DEST" rev-parse HEAD)"
  if [[ "$CURRENT" == "$LLAMA_CPP_COMMIT" ]]; then
    echo "llama.cpp already at pinned commit $LLAMA_CPP_COMMIT ($LLAMA_CPP_TAG)"
    exit 0
  fi
  echo "llama.cpp checkout is at $CURRENT, expected $LLAMA_CPP_COMMIT. Re-run with --force." >&2
  exit 1
fi

mkdir -p "$(dirname "$DEST")"
echo "Cloning $LLAMA_CPP_REPO tag $LLAMA_CPP_TAG ..."
git clone --depth 1 --branch "$LLAMA_CPP_TAG" "$LLAMA_CPP_REPO" "$DEST"

ACTUAL="$(git -C "$DEST" rev-parse HEAD)"
if [[ "$ACTUAL" != "$LLAMA_CPP_COMMIT" ]]; then
  echo "Pinned commit mismatch: tag $LLAMA_CPP_TAG resolved to $ACTUAL, expected $LLAMA_CPP_COMMIT" >&2
  rm -rf "$DEST"
  exit 1
fi

echo "llama.cpp $LLAMA_CPP_TAG checked out at $ACTUAL"

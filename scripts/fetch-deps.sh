#!/usr/bin/env bash
# 拉取编译所需的 vendored 依赖。
# llama.cpp / whisper.cpp 体量大（合计约 170MB），不放进仓库，克隆后跑一遍这个脚本即可。
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CPP="$ROOT/app/src/main/cpp"

LLAMA_REPO="${LLAMA_REPO:-https://github.com/ggml-org/llama.cpp.git}"
LLAMA_REF="${LLAMA_REF:-master}"
WHISPER_REPO="${WHISPER_REPO:-https://github.com/ggml-org/whisper.cpp.git}"
WHISPER_REF="${WHISPER_REF:-v1.9.6}"

fetch() {
  local repo="$1" ref="$2" dest="$3"
  if [ -d "$dest" ] && [ -n "$(ls -A "$dest" 2>/dev/null)" ]; then
    echo "== $dest 已存在，跳过"
    return 0
  fi
  rm -rf "$dest"
  if git clone --depth 1 --branch "$ref" "$repo" "$dest"; then
    echo "== $dest <- $ref"
  else
    echo "== 找不到 $ref，改用默认分支"
    rm -rf "$dest"
    git clone --depth 1 "$repo" "$dest"
  fi
}

fetch "$LLAMA_REPO"   "$LLAMA_REF"   "$CPP/llama.cpp"
fetch "$WHISPER_REPO" "$WHISPER_REF" "$CPP/whisper.cpp"

echo
echo "依赖就绪。语音模型还需要跑一次 ./scripts/build-voice-android.sh 生成 libvoice.so。"

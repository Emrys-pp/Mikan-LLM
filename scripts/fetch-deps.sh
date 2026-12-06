#!/usr/bin/env bash
# 拉取编译所需的第三方源码。
# llama.cpp / whisper.cpp 体量大（合计约 170MB），不随仓库分发，克隆后跑一次这个脚本即可。
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CPP="$ROOT/app/src/main/cpp"

LLAMA_REPO="${LLAMA_REPO:-https://github.com/ggml-org/llama.cpp.git}"
LLAMA_REF="${LLAMA_REF:-9fa7a33c}"        # 本项目开发时对齐的上游提交
WHISPER_REPO="${WHISPER_REPO:-https://github.com/ggml-org/whisper.cpp.git}"
WHISPER_REF="${WHISPER_REF:-v1.9.6}"

# 按 tag / 分支浅克隆
fetch_ref() {
  local repo="$1" ref="$2" dest="$3"
  if [ -d "$dest" ] && [ -n "$(ls -A "$dest" 2>/dev/null)" ]; then
    echo "== ${dest#$ROOT/} 已存在，跳过"
    return 0
  fi
  rm -rf "$dest"
  git clone -q --depth 1 --branch "$ref" "$repo" "$dest"
  echo "== ${dest#$ROOT/} <- $ref"
}

# 按 commit 取源码。GitHub 不允许按 SHA 单独 fetch，所以先做只带提交历史的
# blobless clone（几十 MB），再 checkout 目标提交，文件按需按拉取。
fetch_commit() {
  local repo="$1" sha="$2" dest="$3"
  if [ -d "$dest" ] && [ -n "$(ls -A "$dest" 2>/dev/null)" ]; then
    echo "== ${dest#$ROOT/} 已存在，跳过"
    return 0
  fi
  rm -rf "$dest"
  if git clone -q --filter=blob:none --no-checkout "$repo" "$dest" 2>/dev/null \
     && git -C "$dest" checkout -q "$sha" 2>/dev/null; then
    echo "== ${dest#$ROOT/} <- ${sha:0:9}"
    return 0
  fi
  rm -rf "$dest"
  return 1
}

if ! fetch_commit "$LLAMA_REPO" "$LLAMA_REF" "$CPP/llama.cpp"; then
  echo "== 取不到 $LLAMA_REF，退回 master（上游 API 若已变动，编译会报错）"
  fetch_ref "$LLAMA_REPO" master "$CPP/llama.cpp"
fi

fetch_ref "$WHISPER_REPO" "$WHISPER_REF" "$CPP/whisper.cpp"

echo
echo "依赖就绪。语音库 libvoice.so 已随仓库提供；需要重新生成时跑 ./scripts/build-voice-android.sh"

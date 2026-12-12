#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")"
command -v codex >/dev/null || { echo "找不到 Codex CLI，请在普通终端执行或使用 npm run config --silent。" >&2; exit 1; }
node_bin="$(command -v node)"
node -e 'if (Number(process.versions.node.split(".")[0])<22)process.exit(1)' || { echo '需要 Node.js 22 或更高版本。' >&2; exit 1; }
if codex mcp get pulsetrace >/dev/null 2>&1; then
    echo '已存在名为 pulsetrace 的配置，本脚本未覆盖它。'
    exit 1
fi
if [ ! -d node_modules/@modelcontextprotocol/sdk ]; then npm ci --ignore-scripts --no-audit --no-fund; fi
npm run smoke
case "$#" in
  0) codex mcp add pulsetrace --env "PULSETRACE_ADB=" -- "$node_bin" "$PWD/src/server.mjs" ;;
  1) [ "$1" = --usb ] || { echo '仅支持可选参数 --usb' >&2; exit 2; }
     adb_bin="$(command -v adb)" || { echo '找不到 adb' >&2; exit 1; }
     codex mcp add pulsetrace --env "PULSETRACE_ADB=$adb_bin" -- "$node_bin" "$PWD/src/server.mjs" ;;
  *) echo '仅支持可选参数 --usb' >&2; exit 2 ;;
esac
codex mcp get pulsetrace

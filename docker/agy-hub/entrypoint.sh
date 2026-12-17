#!/usr/bin/env bash
set -euo pipefail

export HOME=/home/node
export PATH="/home/node/.local/bin:$PATH"

mkdir -p /home/node/.gemini/config /home/node/.gemini/antigravity-cli /data /workspace
chmod 0700 /home/node/.gemini || true

cp /app/config/mcp_config.json /home/node/.gemini/config/mcp_config.json

exec "$@"

FROM node:26-bookworm-slim

ENV DEBIAN_FRONTEND=noninteractive
ENV HOME=/home/node
ENV PATH="/home/node/.local/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"
ENV GEMINI_FORCE_FILE_STORAGE=true

RUN apt-get update && apt-get install -y --no-install-recommends \
    curl \
    ca-certificates \
    dbus \
    libsecret-1-0 \
    libxkbcommon0 \
    libx11-6 \
    libxi6 \
    libxcb1 \
    libxext6 \
    libxtst6 \
    libxfixes3 \
    libxrandr2 \
    jq \
    git \
    tini \
    && rm -rf /var/lib/apt/lists/*

RUN npm install -g @playwright/mcp \
    && npm cache clean --force

RUN mkdir -p \
    /home/node/.gemini/config \
    /home/node/.gemini/antigravity-cli \
    /data \
    /workspace \
    /app/config \
    /app/public \
    && chown -R node:node /home/node /data /workspace /app

COPY --chown=node:node docker/agy-hub/entrypoint.sh /usr/local/bin/agy-hub-entrypoint.sh
RUN sed -i 's/\r$//' /usr/local/bin/agy-hub-entrypoint.sh \
    && chmod 0755 /usr/local/bin/agy-hub-entrypoint.sh

USER node
WORKDIR /home/node

RUN curl -fsSL https://antigravity.google/cli/install.sh | bash \
    && agy --version \
    && agy acp --help >/dev/null \
    && curl -fsSL https://cua.ai/driver/install.sh | bash -s -- \
       --no-modify-path \
       --no-connect \
       --no-test \
    && cua-driver --help >/dev/null

WORKDIR /app
COPY --chown=node:node server/package*.json ./
RUN npm ci

COPY --chown=node:node server/tsconfig.json ./tsconfig.json
COPY --chown=node:node server/src ./src
RUN npm run build && npm prune --omit=dev

COPY --chown=node:node server/config ./config
COPY --chown=node:node server/public ./public

EXPOSE 8787
ENTRYPOINT ["tini", "-s", "--", "/usr/local/bin/agy-hub-entrypoint.sh"]
CMD ["node", "/app/dist/index.js"]

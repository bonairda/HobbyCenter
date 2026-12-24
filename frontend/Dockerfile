# Imagen web: compila el frontend y lo sirve con Caddy, que además hace de proxy
# inverso de /api hacia el backend y gestiona el HTTPS (ADR-041).
# Construcción: docker build -t hobbycenter-web frontend/

FROM node:24-alpine AS build
WORKDIR /src
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build
# Comprimida de antemano y al máximo: Caddy solo la entrega (ADR-290)
RUN node scripts/compress.mjs dist/hobbycenter/browser

FROM caddy:2-alpine
COPY --from=build /src/dist/hobbycenter/browser /srv
COPY Caddyfile /etc/caddy/Caddyfile

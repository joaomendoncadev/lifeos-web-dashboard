# syntax=docker/dockerfile:1
# =============================================================================
# Site do WECTI: build do Vite (Node) + entrega estatica por nginx.
# Node so existe no estagio de build - a imagem final e nginx + arquivos.
# =============================================================================

FROM node:22-alpine AS build
WORKDIR /app

# package.json/lock antes do resto: enquanto as dependencias nao mudam, o
# docker reaproveita esta camada e o "npm ci" nao roda de novo.
COPY package.json package-lock.json ./
RUN npm ci

COPY . .

# O endereco da API e gravado DENTRO do bundle (import.meta.env) - por isso
# entra como argumento de build, e nao como variavel do container. Trocar
# depois exige rebuild da imagem.
ARG VITE_API_URL=http://localhost:8080
ENV VITE_API_URL=$VITE_API_URL
RUN npm run build

FROM nginx:1.27-alpine
# Equivalente do public/.htaccess (o nginx nao le .htaccess): landing na raiz
# e fallback de SPA. Sem isso, /login e os links de QR code dariam 404.
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
HEALTHCHECK --interval=10s --timeout=3s --start-period=5s --retries=5 \
  CMD wget -qO- http://127.0.0.1/ >/dev/null || exit 1

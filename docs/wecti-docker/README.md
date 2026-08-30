# WECTI no Docker Compose — engenharia reversa e passo a passo

Análise do repositório [`Allan-Maia/WECTI`](https://github.com/Allan-Maia/WECTI)
e o caminho completo para subir a aplicação inteira (banco + API + site) com
um `docker compose up`.

Tudo que está descrito aqui foi executado de verdade contra o código do
repositório — a seção [11. O que foi testado](#11-o-que-foi-testado) lista o
que passou e o que não deu para validar.

---

## 1. A primeira descoberta: a aplicação não está na branch `main`

| Branch | O que tem |
|---|---|
| `main` (padrão) | Só a **landing** do evento: `index.html`, `style.css`, `favicon.svg` e 127 fotos (229 MB). Nenhum backend, nenhum `package.json`, nada para conteinerizar. |
| **`feature/backend`** | O **sistema completo**: API em Spring Boot (`backend/`), site em React/Vite (`frontend/`), migrations, documentação de deploy e um `backend/docker-compose.yml`. |

Quem clona o repositório e tenta "subir no Docker" cai na `main` e não encontra
aplicação nenhuma. **Todo o resto deste guia usa a branch `feature/backend`.**

E mesmo nela o Compose existente **não sobe a aplicação**: o
`backend/docker-compose.yml` tem um único serviço, o MySQL. A API e o site
continuavam sendo rodados na mão (`mvn spring-boot:run` e `npm run dev`).
O que este guia entrega é o Compose que faltava.

---

## 2. Arquitetura (o que a engenharia reversa mostrou)

```
   navegador
      │
      ├──► :5173  site (nginx)          arquivos estáticos gerados pelo Vite
      │            ├── home.html         landing pública do evento
      │            ├── index.html        sistema React (login, eventos, check-in)
      │            └── fotos/, palestrantes/
      │
      └──► :8080  API (Spring Boot)     JWT, JPA/Hibernate, Flyway
                     │                   /health, /docs, /auth/*, /eventos/*, ...
                     └──► :3306 MySQL 8  único componente que fala com o banco
```

| Peça | Stack | Onde |
|---|---|---|
| API | Java 17, Spring Boot **4.1.0**, Spring Security + JWT (jjwt), JPA/Hibernate, Flyway, springdoc, ZXing (QR code), PDFBox + openhtmltopdf (certificado em PDF) | `backend/` |
| Site | React 19, Vite 8, TypeScript, Tailwind 4, React Router 6, Axios, React Hook Form + Zod | `frontend/` |
| Banco | MySQL 8.0, schema versionado por Flyway (`V1`…`V6`) | `backend/src/main/resources/db/migration/` |

O que o sistema faz: cadastro de alunos, inscrição em eventos, check-in e
check-out por QR code projetado na sala (com código rotativo por janela de
tempo), pontuação por período/semestre, ranking, penalidade por *no-show* e
emissão de certificado em PDF com código de validação pública.

---

## 3. As sete restrições que o Compose precisa respeitar

Cada uma saiu da leitura do código e todas explicam por que o `compose.yml`
deste guia é como é.

1. **Perfil `dev` não serve dentro de container.** `application-dev.yml` aponta
   para `localhost:3307` — o endereço do MySQL visto *do host*. Dentro do
   container, `localhost` é o próprio container. Os serviços usam o **perfil
   padrão** e recebem `DB_HOST=db` / `DB_PORT=3306` (nome e porta internos do
   serviço no Compose).

2. **Três variáveis são obrigatórias e não têm default:** `DB_USER`,
   `DB_PASSWORD` e `JWT_SECRET`. É proposital (`application.yml`) — sem elas a
   aplicação falha no boot com `PlaceholderResolutionException` em vez de subir
   com um segredo exposto no código.

3. **O banco não é criado por Hibernate.** `ddl-auto: validate` + Flyway: o
   schema sai das seis migrations, aplicadas sozinhas no primeiro start. Por
   isso a API só pode subir **depois** que o MySQL estiver aceitando conexões —
   daí o `healthcheck` no `db` e o `depends_on: condition: service_healthy`.

4. **`CORS_ALLOWED_ORIGINS` é o endereço do SITE, nunca o da API.** É de onde o
   *navegador* chama. Errar isso é o motivo clássico de "login falha mesmo com
   a senha certa".

5. **`VITE_API_URL` é gravado dentro do bundle no build**, não lido em tempo de
   execução. Logo entra como `ARG`/`ENV` no `Dockerfile` do site, e mudá-la
   exige `docker compose build web` — não basta reiniciar o container.
   (Há um fallback no código: sem a variável, o site chama
   `<mesmo-host>:8080`.)

6. **O `.htaccess` não existe no nginx.** `frontend/public/.htaccess` faz duas
   coisas que o site depende: `DirectoryIndex home.html` (a raiz abre a landing,
   não a tela de login) e `FallbackResource /index.html` (as rotas do React —
   `/login`, `/validar/...`, `/checkin/confirmar/...` — não são arquivos no
   disco). O `nginx.conf` deste guia traduz as duas regras. Sem ele, **todo QR
   code escaneado cai em 404**.

7. **Fuso horário importa.** Horário de evento, janela do QR rotativo,
   tolerâncias de check-in e o job de *no-show* comparam com o relógio da JVM.
   Container sem `TZ` roda em UTC e tudo anda 3 horas. Os serviços recebem
   `TZ=America/Sao_Paulo` (e a imagem da API instala `tzdata`, senão o Alpine
   ignora a variável).

Um detalhe extra que vale conhecer antes de mexer no `application.yml`: a API
lê `app.datasource.*`, e **não** `spring.datasource.*`. Não é enfeite — a
hospedagem usada em produção injeta `SPRING_DATASOURCE_USERNAME/PASSWORD` no
processo, e variável de ambiente vence qualquer arquivo. "Padronizar" esses
nomes quebra a conexão em produção.

---

## 4. Pré-requisitos

- Docker Engine 24+ com o plugin Compose v2 (`docker compose version`), ou
  Podman 4+ com `podman compose`.
- ~2 GB de disco para as imagens e ~1,5 GB de download na primeira build.
- Portas livres no host: **5173**, **8080** e **3307** (ajustáveis no `.env`).

Não precisa de Java, Maven ou Node instalados: tudo é compilado dentro das
imagens.

---

## 5. Passo a passo

### 5.1 Clonar a branch certa

```bash
git clone -b feature/backend https://github.com/Allan-Maia/WECTI.git
cd WECTI
```

### 5.2 Copiar os arquivos novos

Os arquivos prontos estão em [`arquivos/`](arquivos) ao lado deste guia. O
destino de cada um, a partir da raiz do repositório WECTI:

| Arquivo daqui | Vai para | Para quê |
|---|---|---|
| `arquivos/compose.yml` | `compose.yml` (raiz) | orquestra banco + API + site |
| `arquivos/env.example` | `.env.example` (raiz) | modelo das variáveis; você copia para `.env` |
| `arquivos/frontend/Dockerfile` | `frontend/Dockerfile` | build do Vite + entrega por nginx |
| `arquivos/frontend/nginx.conf` | `frontend/nginx.conf` | tradução do `.htaccess` |
| `arquivos/frontend/dockerignore` | `frontend/.dockerignore` | mantém `node_modules`/`dist` fora do contexto |
| `arquivos/backend/Dockerfile` | `backend/Dockerfile` | **substitui** o existente (ver 5.3) |
| `arquivos/backend/dockerignore` | `backend/.dockerignore` | mantém `target/` fora do contexto |

> Os dois `dockerignore` estão sem o ponto inicial só para ficarem visíveis
> neste diretório — ao copiar, renomeie para `.dockerignore`.

O `backend/docker-compose.yml` original (só o MySQL) pode continuar onde está:
o novo `compose.yml` fica na raiz e não conflita. Rodar os dois ao mesmo tempo,
porém, briga pela porta 3307.

### 5.3 O que muda no `backend/Dockerfile`

O `Dockerfile` que já existia funciona; o deste guia acrescenta quatro coisas:

- `fontconfig` + `ttf-dejavu` — o certificado é renderizado de HTML+SVG
  (openhtmltopdf + Batik) e passa pelo AWT, que quebra numa imagem sem
  fontconfig;
- `tzdata` + `TZ=America/Sao_Paulo` — restrição 7 acima;
- `HEALTHCHECK` em `/health` — o `docker compose ps` passa a dizer se a API
  subiu de verdade, não só se o processo está vivo;
- `-Djava.awt.headless=true` — container não tem display.

### 5.4 Preencher o `.env`

```bash
cp .env.example .env
```

Gere um segredo real para os tokens e coloque em `JWT_SECRET`:

```bash
openssl rand -base64 48
```

Sem `JWT_SECRET` o Compose recusa a subir com uma mensagem explicando o que
falta — de propósito.

### 5.5 Subir

```bash
docker compose up -d --build
```

A primeira execução leva alguns minutos (Maven baixa as dependências, o Vite
compila o site). As próximas usam cache e sobem em segundos.

Acompanhe:

```bash
docker compose ps          # os três serviços devem ficar "Up" / "healthy"
docker compose logs -f api
```

No log da API, um start correto mostra, nesta ordem:

```
Successfully applied 6 migrations to schema `wecti`, now at version v6
Tomcat started on port 8080 (http)
Started WectiApiApplication in X.X seconds
```

---

## 6. Conferir que subiu

```bash
curl http://localhost:8080/health
# {"timestamp":"...","status":"ok"}

curl -s http://localhost:5173/ | grep -o "<title>[^<]*</title>"
# a landing do evento: "WECTI – Tech Revolution: ..."

curl -s -o /dev/null -w "%{http_code}\n" http://localhost:5173/validar
# 200  <- este é o teste do fallback de SPA; 404 aqui significa nginx.conf errado
```

O teste do `/validar` é o que costuma ser esquecido: a home funciona sem o
fallback, o problema só aparece quando alguém escaneia um QR code.

No navegador:

- <http://localhost:5173> — landing do evento
- <http://localhost:5173/login> — sistema
- <http://localhost:8080/docs> — Swagger UI (ligado por `SPRINGDOC_ENABLED`)

---

## 7. Primeiro acesso (o sistema não cria admin sozinho)

O cadastro público (`/cadastro`) só cria **aluno**. O primeiro **admin** nasce
de uma linha no banco, e a senha é definida pela própria tela de recuperação —
o mesmo procedimento que o `docs/DEPLOY.md` do projeto descreve para produção.

```bash
docker compose exec db mysql -uwecti -pwecti wecti -e \
"INSERT INTO usuarios (id, nome, email, senha, perfil, cpf, criado_em)
 VALUES (UUID(),'Nome do Admin','admin@unicid.edu.br','definir-pela-tela','ADMIN','12345678901',NOW());"
```

O texto em `senha` não é um hash válido de propósito: ninguém entra com ele.
Agora defina a senha real em <http://localhost:5173/recuperar-senha>, usando o
e-mail e o CPF cadastrados (ou por API):

```bash
curl -X POST http://localhost:8080/auth/redefinir-senha \
  -H 'Content-Type: application/json' \
  -d '{"email":"admin@unicid.edu.br","identificador":"12345678901","nova_senha":"uma-senha-boa"}'
```

**Antes do primeiro evento, crie o período (semestre)** — o cadastro de evento
é recusado se a data não cair dentro de um período existente, e não há tela
para isso:

```bash
TOKEN=$(curl -s -X POST http://localhost:8080/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"email":"admin@unicid.edu.br","senha":"uma-senha-boa"}' | jq -r .token)

curl -X POST http://localhost:8080/periodos \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"nome":"2026.2","data_inicio":"2026-08-01","data_fim":"2026-12-20"}'
```

Depois disso o fluxo é todo por tela: cadastrar evento, gerar o QR de
entrada/saída, aluno se inscreve e confirma presença.

---

## 8. Comandos do dia a dia

```bash
docker compose ps                  # estado dos serviços
docker compose logs -f api         # log da API
docker compose restart api         # reinicia só a API

docker compose build web           # refaz o site (obrigatório ao mudar VITE_API_URL)
docker compose up -d --build       # rebuild + sobe tudo

docker compose stop                # para, preservando o banco
docker compose down                # remove containers, preserva o volume do banco
docker compose down -v             # remove TAMBÉM o banco (apaga tudo; Flyway
                                   # recria o schema vazio no próximo start)

docker compose exec db mysql -uwecti -pwecti wecti   # console SQL
```

O banco também fica acessível de fora em `localhost:3307` (DBeaver, Workbench):
usuário `wecti`, senha `wecti`, base `wecti`.

---

## 9. Quando der errado

| Sintoma | Causa | O que fazer |
|---|---|---|
| `required variable JWT_SECRET is missing a value` | `.env` não existe ou está sem o segredo | `cp .env.example .env` e preencher `JWT_SECRET` |
| API reinicia em loop com `PlaceholderResolutionException` | falta `DB_USER`/`DB_PASSWORD`/`JWT_SECRET` no ambiente do container | conferir a seção `environment:` do serviço `api` |
| `Communications link failure` no log da API | subiu antes do MySQL | conferir se o `healthcheck` do `db` está no compose; `docker compose restart api` resolve o caso pontual |
| `Access denied for user 'wecti'` depois de mudar a senha no `.env` | o volume do banco guarda o usuário criado na **primeira** subida; mudar a variável depois não muda o banco | `docker compose down -v` e subir de novo (apaga os dados) |
| Login falha com a senha certa, e o console do navegador mostra erro de CORS | `CORS_ALLOWED_ORIGINS` não bate com o endereço do site | ajustar `SITE_URL` no `.env` e `docker compose up -d api` |
| `/login` abre, mas `/validar` dá 404 | `nginx.conf` não foi copiado / SPA sem fallback | conferir o `COPY nginx.conf` no `frontend/Dockerfile` |
| A raiz `/` abre a tela de login em vez da landing | falta o `index home.html index.html;` no `nginx.conf` | idem |
| Porta ocupada (`bind: address already in use`) | 5173/8080/3307 em uso | mudar `WEB_PORT_HOST` / `API_PORT_HOST` / `DB_PORT_HOST` no `.env` |
| Trocou `VITE_API_URL` e nada mudou | o endereço fica dentro do bundle | `docker compose build web && docker compose up -d web` |

---

## 10. Se for para valer (produção)

Este Compose é para desenvolvimento e demonstração. Para um servidor real, no
mínimo:

- `SPRINGDOC_ENABLED=false` (fecha `/docs` e `/api-docs`);
- `JWT_SECRET` exclusivo de produção e senha de banco forte no `.env`
  (o `.env` fica fora do Git — o `.gitignore` do projeto já cuida disso);
- remover a publicação da porta do MySQL (`ports:` do serviço `db`) — dentro da
  rede do Compose a API alcança o banco sem expor 3307 na internet;
- HTTPS por um proxy na frente (Caddy, Traefik, nginx) e, **só nesse caso**,
  `FORWARD_HEADERS_STRATEGY=framework` (é o padrão da aplicação; o Compose deste
  guia usa `none` justamente porque não há proxy na frente). Sem isso, o limite
  de tentativas de login enxergaria o IP do proxy para todo mundo;
- `SITE_URL` e `VITE_API_URL` com o domínio real, em `https://` nos dois — e
  rebuild do site depois de trocar;
- backup do volume `wecti-db-data` (`docker compose exec db mysqldump ...`):
  inscrições, presenças e certificados emitidos não se reconstroem.

O `docs/DEPLOY.md` do próprio repositório cobre o cenário alternativo, de
hospedagem compartilhada (cPanel + Integrator Spring Boot), que continua válido
— o Compose não substitui aquele caminho, é outra forma de rodar.

---

## 11. O que foi testado

Executado contra o commit `3d15750` da branch `feature/backend`:

| Verificação | Resultado |
|---|---|
| `mvn package` da API (93 arquivos Java) | JAR de 74 MB gerado |
| `npm ci && npm run build` do site | `dist/` com `home.html`, `index.html`, `assets/`, `fotos/`, `palestrantes/`, `.htaccess` |
| `docker compose config` | válido; `JWT_SECRET` ausente é recusado com mensagem explicativa |
| Imagem da API (build Maven + Alpine + fontconfig/tzdata) | construída e `healthy` |
| Stack de pé (`db` + `api` + `web`) | os três sobem na ordem certa, API só depois do banco `healthy` |
| Flyway | `Successfully applied 6 migrations ... now at version v6` |
| `GET /health` | `{"status":"ok"}` |
| `/` no site | entrega a landing (`home.html`) |
| `/login`, `/validar` | 200 pelo fallback de SPA |
| `/fotos/*.jpg`, `/palestrantes/*.html` | 200, com `Cache-Control: max-age=31536000` |
| Preflight CORS do site para a API | `Access-Control-Allow-Origin: http://localhost:5173` |
| Cadastro de aluno + login | token JWT devolvido |
| Admin via SQL + `/auth/redefinir-senha` | token de `ADMIN` devolvido |
| Criar período, criar evento, abrir sessão de check-in e gerar o QR | tudo 200; o PNG do QR volta em base64 e o horário respeita `America/Sao_Paulo` (evento 16:00–18:00 → sessão expira 18:30, com a tolerância de 30 min) |

**Uma ressalva honesta:** o passo `npm ci` *dentro* do container falhou no
ambiente onde esta análise rodou, com `npm error Exit handler never called!` —
uma falha do npm sobre o overlayfs aninhado da sandbox, não do projeto (o mesmo
`npm ci` passa fora do container, e o erro se repete igual em `node:22-alpine` e
`node:22-slim`). Por isso a imagem do site foi construída a partir do `dist/`
gerado fora, e o `nginx.conf` foi validado com essa imagem. Na sua máquina o
`docker compose build web` faz os dois passos de uma vez; se por acaso você
esbarrar nesse mesmo erro do npm, o contorno é gerar o `dist/` fora e trocar o
estágio de build por um `COPY dist /usr/share/nginx/html`.

Também não foi exercitada a **geração do certificado em PDF**: ela exige
check-in, check-out e 75% de permanência num evento já encerrado. É por causa
dela que a imagem da API instala `fontconfig` e as fontes — vale conferir esse
fluxo na primeira vez que usar o sistema para valer.

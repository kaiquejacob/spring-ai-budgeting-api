<div align="center">

<img src="https://readme-typing-svg.demolab.com?font=JetBrains+Mono&weight=600&size=17&duration=2500&pause=700&color=2F81F7&center=true&vCenter=true&width=1000&lines=%5BSYSTEM%5D+BUDGETING+APPLICATION+ONLINE;%5BSYSTEM%5D+WEB+INTERFACE+READY;%5BSYSTEM%5D+GROQ+LLM+%26+WHISPER+CONNECTED;%5BSYSTEM%5D+GEMINI+VISION+%26+TEXT+CONNECTED;%5BSYSTEM%5D+READY+FOR+TRANSACTIONS..." alt="Animação de apresentação do projeto">

<h1>GESTÃO FINANCEIRA IA</h1>

[![CI](https://github.com/kaiquejacob/spring-ai-budgeting-api/actions/workflows/ci.yml/badge.svg)](https://github.com/kaiquejacob/spring-ai-budgeting-api/actions/workflows/ci.yml)

<p>
  <strong>KAIQUE JACOB</strong> · Java · Spring Boot · Spring AI · Groq · Gemini · MySQL
</p>

<p>
  Assistente financeiro multimodal com interface web, operações controladas pelo backend e Educação financeira com fontes públicas.
</p>

</div>

---

<div align="center">

![Java](https://img.shields.io/badge/Java%2025-0B0F14?style=for-the-badge&logo=openjdk&logoColor=2F81F7)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot%204-0B0F14?style=for-the-badge&logo=springboot&logoColor=2F81F7)
![Spring AI](https://img.shields.io/badge/Spring%20AI-0B0F14?style=for-the-badge&logo=spring&logoColor=2F81F7)
![Groq](https://img.shields.io/badge/Groq%20API-0B0F14?style=for-the-badge&logo=fastapi&logoColor=2F81F7)
![Gemini](https://img.shields.io/badge/Gemini%20API-0B0F14?style=for-the-badge&logo=google&logoColor=2F81F7)
![MySQL](https://img.shields.io/badge/MySQL-0B0F14?style=for-the-badge&logo=mysql&logoColor=2F81F7)
![Docker](https://img.shields.io/badge/Docker-0B0F14?style=for-the-badge&logo=docker&logoColor=2F81F7)
![HTML](https://img.shields.io/badge/HTML5-0B0F14?style=for-the-badge&logo=html5&logoColor=2F81F7)
![CSS](https://img.shields.io/badge/CSS3-0B0F14?style=for-the-badge&logo=css&logoColor=2F81F7)
![JavaScript](https://img.shields.io/badge/JavaScript-0B0F14?style=for-the-badge&logo=javascript&logoColor=2F81F7)

</div>

## `SOBRE`


Aplicação de gestão financeira em Java 25, Spring Boot 4 e Spring AI, com API REST, interface web e persistência no MySQL 8.4.

- 💬 Consulte movimentações da sua conta em linguagem natural.
- 🎙️ Envie áudios ou recibos para preparar transações e confirme os dados antes de registrar.
- 📚 Tire dúvidas de Educação financeira com fontes públicas.

> Projeto de estudo e demonstração local. Use dados fictícios.

---

## `INTERFACE WEB`

<div align="center">

<img src="docs/images/interface.png" alt="Assistente financeiro com compositor, sugestões e navegação lateral" width="1100">

</div>

A página inicial pública apresenta a prévia do Dashboard e os acessos para criar conta ou entrar. Depois do login, use o **Assistente** para conversar ou registrar movimentações. É possível gravar pelo navegador por até **60 segundos**; depois, ouça a prévia, descarte a gravação ou envie-a. Áudios e recibos podem gerar um cartão editável para revisar descrição, valor, data, tipo e categoria. Nenhuma transação é gravada até a confirmação explícita no cartão. Consulte o [DESIGN.md](DESIGN.md) para detalhes da interface.

<details>
<summary>Ver página inicial e cartão editável (dados fictícios)</summary>

<div align="center">

<img src="docs/images/pagina-inicial.png" alt="Página inicial pública com prévia fictícia do Dashboard e ações para criar conta ou entrar" width="1100">

<img src="docs/images/rascunho-editavel.png" alt="Cartão editável de áudio com descrição Blusa, valor fictício de R$ 200,00, data, despesa e categoria Outros, ainda sem confirmação" width="1100">

</div>

</details>

### Tela de acesso

<div align="center">

<img src="docs/images/login.png" alt="Tela de login com campos de e-mail e senha" width="1100">

</div>

### Cadastro

<div align="center">

<img src="docs/images/cadastro.png" alt="Tela de cadastro com Nome de exibição, E-mail, Senha e controle Mostrar senha" width="1100">

</div>

### Educação financeira

Abra **Educação financeira** para consultar notas públicas do Banco Central e da CVM com fontes clicáveis. **Assistente** consulta as transações da conta e **Recentes** abre o histórico em modo somente leitura.

<details>
<summary>Ver captura</summary>

<div align="center">

<img src="docs/images/educacao-financeira.png" alt="Painel de Educação financeira com pergunta sobre orçamento, resposta e fonte do Banco Central" width="1100">

</div>

</details>

### Dashboard, Transações e Cotações

- **Dashboard.** Veja receitas, despesas, saldo do mês, gastos por categoria e as últimas movimentações.
- **Transações.** Navegue pela lista paginada e filtre por período, tipo e categoria.
- **Cotações.** Consulte os fechamentos de Dólar, Euro e Libra em reais e selecione uma moeda para ver seu histórico no gráfico ou na tabela.

As três capturas usam dados fictícios.

<details>
<summary>Ver capturas de Dashboard, Transações e Cotações</summary>

<div align="center">

<img src="docs/images/dashboard.png" alt="Dashboard com receitas, despesas, saldo, barras por categoria e movimentações recentes" width="1100">

<img src="docs/images/transacoes.png" alt="Lista de transações do mês atual com filtros de período, tipo e categoria" width="1100">

<img src="docs/images/cotacoes.png" alt="Cotações de Dólar, Euro e Libra em reais com o gráfico de fechamentos do Dólar selecionado" width="1100">

</div>

</details>

### Gravação e envio de arquivos

Grave um áudio de até **60 segundos** pelo microfone do navegador. Antes de enviar, ouça a prévia; é possível descartar a gravação e começar de novo. O limite é de **9 MB por arquivo**. Os áudios aceitos são **WebM, MP3, M4A e WAV**; recibos aceitos são **JPG, JPEG e PNG**. A análise pode apresentar um cartão editável quando faltarem dados ou quando a categoria precisar de revisão. O envio ou a análise não registra a movimentação: ela só é persistida após confirmar o cartão.

---

## `FLUXO DA IA`


| Entrada | Processamento |
|---|---|
| Áudio | Whisper transcreve. Groq interpreta a intenção. |
| Recibo | Gemini extrai os dados da proposta. |
| Chat financeiro | Groq usa memória de conversa e ferramentas somente de leitura. |
| Educação financeira | Ollama recupera até três trechos com `bge-m3` e similaridade acima de `0,55`. Se houver evidência e modelo configurado, gera uma resposta com referências. |

O backend valida as propostas e registra a transação após confirmação. Veja [Propostas e confirmação](#propostas-e-confirmação).

### Opções de áudio e recibo

As três propriedades abaixo têm valor padrão `false`. Configure explicitamente `true` para habilitar cada opção.

| Propriedade | Efeito ao habilitar |
|---|---|
| `app.ai.chat.audio-json-schema-enabled` | Envia o JSON Schema na interpretação do áudio pelo Groq. |
| `app.gemini.receipt-json-schema-enabled` | Envia `responseJsonSchema` na requisição de extração do recibo ao Gemini. |
| `app.ai.chat.audio-gemini-fallback-enabled` | Permite uma chamada ao Gemini para interpretar a mesma transcrição e a mesma data de referência quando o Groq sofre uma falha transitória ou o circuito bloqueia a interpretação. |


Na interpretação de áudio do Groq, o circuito abre com três falhas transitórias em cinco chamadas contabilizadas. Após 30 segundos, permite uma chamada de teste. O Micrometer registra `ai.audio.provider.call` (contagem e duração), `ai.audio.fallback` e `ai.audio.circuit.blocked`. O Actuator expõe apenas `health` e `info` por padrão.

---

## `SESSÕES E MEMÓRIA`

- **Login.** O Spring Security usa o cookie `JSESSIONID`. Após reiniciar a aplicação, faça login novamente.
- **Conversa.** Reuse o `sessionId` no chat para manter o contexto. A validade é renovada por 15 minutos ao usar uma sessão válida da conta.
- **Memória e histórico.** O MySQL persiste a janela de até 20 mensagens e as trocas de texto concluídas. O histórico continua acessível após expiração ou reinício. Perguntas de Educação financeira ficam fora do histórico.

### Propostas e confirmação


O token de uma proposta completa ou de um rascunho editável vale cinco minutos. A limpeza de propostas vencidas roda a cada cinco minutos por padrão (`budgeting.proposal.cleanup.interval`). O consumo do token e a gravação são atômicos. Repetir uma confirmação concluída retorna `404`.

---

## `ENDPOINTS DA API`

As rotas de transações, dashboard, cotações, conversas e educação exigem sessão autenticada. Consulte o [Swagger UI local](http://localhost:8080/swagger-ui/index.html) ou o [OpenAPI local](http://localhost:8080/v3/api-docs) após entrar.

### Autenticação e CSRF

| Método e rota | Entrada | Resposta |
|---|---|---|
| `GET /auth/csrf` | Sem corpo, acessível antes do login | `200` com `{ "headerName": "X-CSRF-TOKEN", "token": "..." }` |
| `POST /auth/register` | JSON com `displayName`, `email` e `password`, mais o header CSRF | `201` com `id`, `email` e `displayName`, `400` para dados inválidos ou `409` para e-mail duplicado |
| `POST /auth/login` | Formulário `application/x-www-form-urlencoded` com `email` e `password`, mais o header CSRF | `204` sem corpo, com renovação da sessão, ou `401` para credenciais inválidas |
| `GET /auth/me` | Cookie de sessão | `200` com `id`, `email` e `displayName` ou `401` sem sessão autenticada |
| `POST /auth/logout` | Cookie e header CSRF, sem corpo | `204` sem corpo, com encerramento da sessão |

Use a mesma sessão para preservar o cookie `JSESSIONID`. Envie o token retornado por `GET /auth/csrf` no header indicado, inclusive em uploads. Renove o token após login ou logout. Uma sessão ausente recebe `401` nas rotas protegidas. Um POST autenticado com token inválido ou ausente recebe `403`.

O cadastro exige um `displayName` de 1 a 80 caracteres após aparar as extremidades. Exemplo no PowerShell 7, com um e-mail novo:

```powershell
$base = 'http://localhost:8080'
$displayName = Read-Host 'Nome de exibição'
$email = Read-Host 'E-mail'
$password = Read-Host 'Senha' -MaskInput
$csrf = Invoke-RestMethod "$base/auth/csrf" -SessionVariable webSession
$headers = @{ ($csrf.headerName) = $csrf.token }

Invoke-RestMethod "$base/auth/register" -Method Post -WebSession $webSession -Headers $headers `
    -ContentType 'application/json' -Body (@{ displayName = $displayName; email = $email; password = $password } | ConvertTo-Json)
Invoke-RestMethod "$base/auth/login" -Method Post -WebSession $webSession -Headers $headers `
    -ContentType 'application/x-www-form-urlencoded' -Body @{ email = $email; password = $password }
Remove-Variable password

Invoke-RestMethod "$base/auth/me" -WebSession $webSession
$csrf = Invoke-RestMethod "$base/auth/csrf" -WebSession $webSession
$headers = @{ ($csrf.headerName) = $csrf.token }

Invoke-RestMethod "$base/auth/logout" -Method Post -WebSession $webSession -Headers $headers
```

### Transações

| Operação | Método / Endpoint |
|---|---|
| Processar áudio | `POST /transactions/ai` |
| Processar recibo | `POST /transactions/ai/receipt` |
| Chat financeiro | `POST /transactions/ai/chat` |
| Sugerir categoria | `POST /transactions/suggest-category` |
| Comparar provedores | `POST /transactions/ai/compare` |
| Confirmar transação | `POST /transactions/{token}/confirm` |
| Confirmar rascunho revisado | `POST /transactions/drafts/{token}/confirm` |
| Criar transação | `POST /transactions` |
| Listar transações com filtros e paginação | `GET /transactions` |
| Buscar por categoria | `GET /transactions/{category}` |

Use `?sessionId=<UUID>` no endpoint de chat para [manter o contexto](#sessões-e-memória). No cadastro manual, `type` tem padrão `EXPENSE` e `occurredAt` tem padrão de instante de criação. Totais por período usam a data da ocorrência.

Em `GET /transactions`, os filtros podem ser combinados.

- `period` aceita `CURRENT_MONTH` (padrão, com o mesmo recorte do Dashboard), `LAST_MONTH` (mês civil anterior) ou `ALL_TIME` (todo o histórico, incluindo registros sem data de ocorrência).
- `type` é opcional e aceita `INCOME` ou `EXPENSE`.
- `category` é opcional e aceita `GROCERIES`, `PHARMA`, `AUTO` ou `OTHER` (**Outros**).

A resposta paginada traz `{ items, page, size, hasNext }`. Use `page=0` e `size=20` por padrão. As páginas começam em zero e o tamanho aceito vai de 1 a 100. A lista vem da ocorrência mais recente à mais antiga, com datas ausentes no fim.

#### Rascunho editável e confirmação

O processamento de áudio (`POST /transactions/ai`) ou recibo (`POST /transactions/ai/receipt`) pode retornar `transactionDraft` quando os dados extraídos precisam de revisão. O objeto contém `token`, `description`, `amountInCents`, `occurredOn`, `type` e `category`; os campos ainda não identificados podem ser `null`. `amountInCents` é um inteiro em centavos e `occurredOn` é uma data civil `yyyy-MM-dd`. A categoria `OTHER` corresponde a **Outros**.

Confirme o rascunho enviando `POST /transactions/drafts/{token}/confirm` com CSRF e um JSON completo: `{"description":"Blusa","amountInCents":20000,"type":"EXPENSE","category":"OTHER","occurredOn":"2026-11-30"}`. Na confirmação, `amountInCents` também é inteiro em centavos, `type` aceita `INCOME` ou `EXPENSE`, `category` aceita `GROCERIES`, `PHARMA`, `AUTO` ou `OTHER`, e `occurredOn` deve ser uma data válida entre hoje e os últimos dez anos. O rascunho expira em cinco minutos. Uma resposta bem-sucedida inclui `createdTransaction`; só então a movimentação foi persistida.

Esse fluxo difere da proposta completa: nela, a resposta de processamento traz `confirmationToken` e `proposedTransaction` com `description`, `amount` em reais, `category`, `type` e `occurredAt` como instante. Confirme com `POST /transactions/{token}/confirm` (sem corpo JSON; `sessionId` é opcional). Também é necessário confirmar em até cinco minutos. Não envie os campos de um fluxo no endpoint do outro.

### Dashboard e cotações

- **`GET /dashboard/summary`.** Resume as movimentações da conta do início do mês atual até o fim de hoje no fuso do projeto (`America/Sao_Paulo` por padrão). O início é inclusivo e a próxima meia-noite é exclusiva. Os totais vêm em centavos, as despesas são positivas e o saldo é **receitas − despesas**. A resposta também traz despesas por categoria e até cinco movimentações recentes.
- **`GET /quotes`.** Retorna o fechamento de venda de USD, EUR e GBP em reais pela [PTAX do Banco Central](https://www.bcb.gov.br/conteudo/dadosabertos/BCBDepin/gnastportal-dados-abertostaxas-de-cambio---todos-os-boletins-diarios.pdf). A série cobre os últimos 30 dias corridos e inclui apenas datas com fechamento publicado. A variação percentual usa o fechamento anterior e é nula quando há apenas um. A data do fechamento e o instante da última consulta bem-sucedida vêm em campos separados. O cache compartilhado vale uma hora e, se a atualização falhar, a API retorna o último conjunto completo com indicação de cache ou responde `503` quando ainda não há dados disponíveis.

### Educação financeira na API

Envie `POST /education/ask` com sessão, CSRF e JSON `{"question":"O que é CET?"}`. Perguntas em branco ou acima de 2.000 caracteres recebem HTTP `400`. O resultado traz `status`, `answer`, `references` e `passages`.

| HTTP | Estado | Resultado |
|---|---|---|
| `200` | `ANSWERED` | Resposta e fontes citadas. |
| `200` | `INSUFFICIENT_EVIDENCE` | A busca não encontrou trechos acima do limiar. |
| `200` | `ANSWER_NOT_GENERATED` | Trechos e fontes quando a geração está desativada, indisponível ou retorna uma resposta inválida. |
| `503` | `SEARCH_UNAVAILABLE` | Busca local indisponível. É possível tentar novamente. |

### Histórico de conversas

As rotas retornam `items`, `page`, `size` e `hasNext`. Use `page=0` e `size=20` por padrão. O tamanho aceito vai de 1 a 100.

| Rota | Resultado |
|---|---|
| `GET /conversations` | Conversas da conta, da troca mais recente à mais antiga. |
| `GET /conversations/{id}/messages` | Perguntas e respostas em ordem cronológica. Retorna `404` para conversas inexistentes ou de outra conta. |

---

## `COMO EXECUTAR`

### Pré-requisitos

- Docker e Docker Compose.
- Chaves da [Groq](https://console.groq.com/) e do [Google AI Studio / Gemini](https://aistudio.google.com/) para usar os recursos desses provedores.
- Java 25 caso a aplicação seja executada localmente.

### Configuração

```powershell
Copy-Item .env.example .env
```

Preencha no `.env`:

```properties
GROQ_API_KEY=sua-chave-do-groq
GROQ_CHAT_MODEL=openai/gpt-oss-20b
GEMINI_API_KEY=sua-chave-do-gemini
GEMINI_CHAT_MODEL=seu-modelo-gemini-disponivel
```

O arquivo `.env` contém segredos e não deve ser versionado.

### Aplicação e banco com Docker

Use este caminho com o schema padrão `transaction` vazio. Para a demonstração em um schema separado, siga [Banco com Docker e aplicação local](#banco-com-docker-e-aplicação-local).

```bash
docker compose --profile docker up --build -d
```

Acesse `http://localhost:8080/`. Para acompanhar os logs:

```bash
docker compose logs -f app
```

### Banco com Docker e aplicação local


Provisione o [schema vazio de demonstração](#migração-do-schema-mysql) no MySQL do Compose e conceda acesso ao usuário da aplicação. No PowerShell:

```powershell
docker compose up -d mysql
.\gradlew.bat bootRun --args="--spring.docker.compose.enabled=false --spring.datasource.url=jdbc:mysql://localhost:3307/budgeting_signup_dev"
```


Se necessário, configure `SPRING_DATASOURCE_USERNAME` e `SPRING_DATASOURCE_PASSWORD` no processo. Configure também as chaves dos provedores usados. O `bootRun` usa o ambiente do processo. O Compose lê o `.env`.

O fuso padrão é `America/Sao_Paulo` (`app.timezone`). Use uma única instância da API por porta.

### Educação financeira com Ollama local


Execute o Spring no host para acessar o Ollama em loopback. A aplicação inicia sem Ollama. A geração fica desativada até configurar o modelo.

**Terminal 1 — Ollama em CPU.** Deixe o servidor aberto. Se a porta estiver em uso por outra instância do Ollama, encerre essa instância primeiro.

```powershell
$env:OLLAMA_HOST = '127.0.0.1:11434'
$env:OLLAMA_NO_CLOUD = '1'
$env:OLLAMA_LLM_LIBRARY = 'cpu'
ollama serve
```

**Terminal 2 — modelos e Spring.** Na primeira configuração, baixe os modelos. O download inicial exige internet. Com os modelos instalados, a busca e a geração do RAG executam localmente.

```powershell
$env:OLLAMA_HOST = '127.0.0.1:11434'
ollama pull bge-m3
ollama pull qwen2.5:1.5b
ollama list
```

Com o MySQL e o schema `budgeting_signup_dev` preparados conforme a seção anterior, execute o mesmo `bootRun` com o modelo de geração habilitado:

```powershell
.\gradlew.bat bootRun --args="--spring.docker.compose.enabled=false --spring.datasource.url=jdbc:mysql://localhost:3307/budgeting_signup_dev --education.ollama.generation-model=qwen2.5:1.5b"
```

---

## `TESTES`

`./gradlew test` roda com H2 em memória, sem Docker, MySQL ou Ollama. Para executar sem chamadas a provedores externos, mantenha as chaves de IA fora do ambiente. Os testes opcionais que acessam o Groq exigem `GROQ_API_KEY`. A aplicação usa Java 25; Node.js é necessário apenas para a suíte de navegador Playwright.

```bash
./gradlew test
```

No Windows:

```powershell
.\gradlew.bat clean test --offline
```

O modo `--offline` usa as dependências já presentes no cache do Gradle.

A suíte Playwright exercita a interface contra a aplicação Spring real, com H2 descartável e simulações locais dos provedores externos. Instalação e execução no Windows: [guia da suíte de navegador](e2e/README.md).

```powershell
npm.cmd ci
npx.cmd playwright install chromium
npm.cmd test
```

A avaliação de prompts da Groq exige `GROQ_API_KEY`:

```bash
./gradlew groqEvaluationTest
```

### Verificações de IA na Fase 5

- **Provedores simulados.** A suíte padrão cobre os payloads de Groq e Gemini, schema opcional, fallback, circuit breaker e métricas de áudio. Os testes de Educação financeira simulam busca e geração por HTTP local e verificam autenticação, CSRF, citações e falhas.
- **Ollama real.** Na validação do endpoint com `bge-m3` e `qwen2.5:1.5b`, as perguntas sobre CET e orçamento retornaram respostas com fontes. A pergunta sobre previsão do tempo retornou `INSUFFICIENT_EVIDENCE`. A primeira resposta de CET levou cerca de 25 segundos em CPU, incluindo a indexação inicial.

Para avaliar a recuperação semântica separadamente, deixe o Ollama ativo em `127.0.0.1:11434` com `bge-m3` instalado. A tarefa compara a busca semântica com a busca por palavras-chave e usa apenas o modelo de embeddings.

```powershell
.\gradlew.bat educationSemanticEvaluation --offline
```


### Migração do schema MySQL

Em um schema vazio, o Flyway aplica V1 a V10 na inicialização. Para a demonstração, use um schema novo, como `budgeting_signup_dev`. Bancos com contas antigas sem nome de exibição exigem tratamento próprio na migração V9. O guia legado até V8 continua disponível abaixo.

A suíte abaixo usa MySQL 8.4 descartável via Testcontainers e exige Docker.

```powershell
.\gradlew.bat mysqlMigrationTest
```

Consulte o [guia de migração legado até a V8](docs/mysql-migration-legacy.md).

---

## `LIMITAÇÕES CONHECIDAS`

- O login expira ao reiniciar a aplicação. O [histórico e a memória](#sessões-e-memória) persistem no MySQL.
- A gravação pelo navegador depende de permissão de microfone, contexto seguro e suporte a `MediaRecorder`; o envio de arquivo continua disponível como alternativa.
- Chat, áudio e recibos dependem da disponibilidade e dos limites dos provedores configurados.
- Educação financeira cobre os temas das notas públicas incluídas na base. A latência depende do hardware e tende a ser maior na primeira consulta, quando o índice e os modelos ainda precisam ser carregados.
- A IA pode interpretar informações incorretamente; revise toda proposta antes de confirmar.

---

## `ESTRUTURA DO PROJETO`

```text
src/main/java/dio/budgeting/
├── domain/                  # Entidades, value objects e contratos
├── application/             # Casos de uso e serviços
│   ├── transaction/         # Registro e consulta de transações
│   ├── proposal/            # Propostas pendentes e confirmação
│   ├── conversation/        # Sessões, chat financeiro e ferramentas
│   ├── assistant/           # Intenções, áudio, recibos e categorias
│   ├── education/           # Recuperação semântica e respostas com fontes
│   └── ai/                  # Contratos de IA e provedores de texto
└── infrastructure/
    ├── ai/                  # Configurações e integrações
    ├── http/                # Controllers, DTOs e erros
    ├── persistence/         # JPA e repositórios
    └── time/                # Relógio e fuso horário

src/main/resources/
├── education/               # Notas públicas de educação financeira
├── prompts/                 # Instruções dos modelos
└── static/                  # Interface web
```

---

## `ESTUDO COMPARATIVO`

O estudo Groq × Gemini está disponível em [`docs/ai-provider-comparison.md`](docs/ai-provider-comparison.md). Ele registra diferenças de interpretação, aderência ao JSON, latência, falhas observadas e ajustes de prompt.

---

## `EVOLUÇÕES PLANEJADAS`

```text
[x] Cadastro, login e logout com Spring Security e proteção CSRF
[x] Página inicial pública com prévia do Dashboard e acesso à conta
[x] Identidade autenticada nas rotas de transações
[x] Tela de acesso e chip do usuário com logout
[x] Gravação de áudio pelo navegador com limite de 60 segundos, prévia e descarte
[x] Cartão editável para dados de áudio e recibo, com confirmação antes de persistir
[x] Chave estrangeira entre transações e contas
[x] Persistência do histórico do chat
[x] Confirmação atômica com token persistido e proteção contra duplicidade
[x] Consulta de conversas anteriores em modo somente leitura
[x] Educação financeira no desktop e no celular, com busca local e fontes
[x] Schemas opcionais para interpretação de áudio e extração de recibos
[x] Fallback opt-in, circuit breaker e métricas na interpretação de áudio
[x] Dashboard com resumo do mês e gráfico de despesas por categoria
[x] Lista de transações com filtros e paginação
[x] Cotações de Dólar, Euro e Libra com histórico PTAX
[x] Testes de interface Playwright em desktop e viewport móvel
```

---

## `TECNOLOGIAS`

<div align="center">

<pre>
[SYSTEM STATUS]

Language  : JAVA 25
Framework : SPRING BOOT 4 & SPRING AI
Frontend  : HTML, CSS & JAVASCRIPT
AI        : GROQ + GEMINI + WHISPER + OLLAMA LOCAL
Memory    : MESSAGE WINDOW / MYSQL JDBC
Database  : MYSQL 8.4
Runtime   : DOCKER
Testing   : JUNIT 5, MOCKITO & PLAYWRIGHT
Browser   : NODE.JS (PLAYWRIGHT E2E)
Build     : GRADLE

STATUS    : LOCAL_DEMO_READY

&gt; keep_learning();
&gt; keep_building();
</pre>

</div>

---

<div align="center">

### `SYSTEM // END`

Java • Spring Boot • Spring AI • Groq • Gemini • MySQL • Docker • HTML • CSS • JavaScript

</div>

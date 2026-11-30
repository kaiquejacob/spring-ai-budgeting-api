import { execFileSync, spawn } from "node:child_process";
import { createServer } from "node:http";
import { createServer as createTcpServer } from "node:net";
import { mkdir, readFile, writeFile } from "node:fs/promises";
import { join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const root = resolve(fileURLToPath(new URL("..", import.meta.url)));

function localDate(daysFromToday = 0) {
  const parts = new Intl.DateTimeFormat("en-CA", {
    timeZone: "America/Sao_Paulo",
    year: "numeric",
    month: "2-digit",
    day: "2-digit"
  }).formatToParts(new Date());
  const today = new Date(Date.UTC(
    Number(parts.find(part => part.type === "year").value),
    Number(parts.find(part => part.type === "month").value) - 1,
    Number(parts.find(part => part.type === "day").value) + daysFromToday
  ));
  return today.toISOString().slice(0, 10);
}

async function availablePort() {
  const server = createTcpServer();
  await new Promise((resolveListen, reject) => {
    server.once("error", reject);
    server.listen(0, "127.0.0.1", resolveListen);
  });
  const { port } = server.address();
  await new Promise((resolveClose, reject) => server.close(error => error ? reject(error) : resolveClose()));
  return port;
}

async function readRequest(request) {
  const chunks = [];
  for await (const chunk of request) chunks.push(chunk);
  return Buffer.concat(chunks);
}

function openAiResponse(content) {
  return {
    id: "playwright-response",
    object: "chat.completion",
    created: 1,
    model: "playwright-stub",
    choices: [{
      index: 0,
      message: { role: "assistant", content },
      finish_reason: "stop"
    }]
  };
}

function completeAudioExtraction() {
  return {
    intent: "CREATE_TRANSACTION",
    description: "Remédio",
    amountInCents: 7500,
    category: "PHARMA",
    type: "EXPENSE",
    occurredOn: localDate(-1)
  };
}

function audioTranscript(prompt) {
  const marker = "Transcrição:";
  const start = prompt.lastIndexOf(marker);
  return (start < 0 ? prompt : prompt.slice(start + marker.length)).toLocaleLowerCase("pt-BR");
}

function createMockServices() {
  return createServer(async (request, response) => {
    const url = new URL(request.url, "http://127.0.0.1");
    const json = body => {
      response.writeHead(200, { "content-type": "application/json" });
      response.end(JSON.stringify(body));
    };

    if (request.method === "POST" && url.pathname.endsWith("/v1/audio/transcriptions")) {
      const body = (await readRequest(request)).toString("utf8");
      json({
        text: body.includes("complete-proposal.wav")
          ? "Comprei um remédio na farmácia por 75 reais ontem."
          : "Comprei uma blusa por duzentos reais."
      });
      return;
    }

    if (request.method === "POST" && url.pathname.endsWith("/v1/chat/completions")) {
      const payload = JSON.parse((await readRequest(request)).toString("utf8"));
      const prompt = payload.messages.map(message => JSON.stringify(message.content)).join("\n");
      if (prompt.includes("Transcrição:")) {
        const transcript = audioTranscript(prompt);
        if (transcript.includes("farmácia")) {
          response.writeHead(503, { "content-type": "application/json" });
          response.end(JSON.stringify({ error: "Local Groq stub triggers the Gemini fallback" }));
          return;
        }
        if (transcript.includes("blusa")) {
          json(openAiResponse(JSON.stringify({
            intent: "CREATE_TRANSACTION",
            description: "Blusa",
            amountInCents: 20000,
            type: "EXPENSE"
          })));
        } else {
          json(openAiResponse(JSON.stringify(completeAudioExtraction())));
        }
        return;
      }

      json(openAiResponse(
        "Uma boa forma de organizar o orçamento é anotar a renda e as despesas e revisar os gastos regularmente."
      ));
      return;
    }

    if (request.method === "POST" && url.pathname.endsWith("/models/playwright-stub:generateContent")) {
      const payload = JSON.parse((await readRequest(request)).toString("utf8"));
      const prompt = payload.contents?.[0]?.parts?.[0]?.text ?? "";
      const extraction = audioTranscript(prompt).includes("farmácia")
        ? completeAudioExtraction()
        : { intent: "CLARIFICATION_NEEDED", messageToUser: "Informações insuficientes para o teste." };
      json({
        candidates: [{
          content: {
            parts: [{ text: JSON.stringify(extraction) }]
          }
        }]
      });
      return;
    }

    if (request.method === "POST" && url.pathname === "/api/embed") {
      const payload = JSON.parse((await readRequest(request)).toString("utf8"));
      if (payload.model !== "bge-m3" || !Array.isArray(payload.input)) {
        response.writeHead(400).end();
        return;
      }
      const embeddings = payload.input.length > 1
        ? payload.input.map((_, index) => index === 0 ? [1, 0, 0] : [0, 1, 0])
        : [[1, 0, 0]];
      json({ embeddings });
      return;
    }

    if (request.method === "POST" && url.pathname === "/api/generate") {
      const payload = JSON.parse((await readRequest(request)).toString("utf8"));
      const prompt = JSON.parse(payload.prompt);
      const citationIds = prompt.passages.slice(0, 1).map(passage => passage.id);
      json({
        response: JSON.stringify({
          answer: "Um orçamento pessoal ajuda a planejar a renda e acompanhar as despesas.",
          citationIds
        }),
        done: true
      });
      return;
    }

    if (request.method === "GET" && url.pathname.includes("CotacaoMoedaPeriodo")) {
      const currency = url.searchParams.get("@moeda")?.replaceAll("'", "") ?? "USD";
      const values = { USD: [5.2, 5.3], EUR: [6.1, 6.0], GBP: [7.3, 7.4] }[currency] ?? [5.2, 5.3];
      json({
        value: [
          { cotacaoVenda: values[0], dataHoraCotacao: `${localDate(-1)} 13:00:00`, tipoBoletim: "Fechamento" },
          { cotacaoVenda: values[1], dataHoraCotacao: `${localDate()} 13:00:00`, tipoBoletim: "Fechamento" }
        ]
      });
      return;
    }

    response.writeHead(404, { "content-type": "application/json" });
    response.end(JSON.stringify({ error: "No local mock for this request" }));
  });
}

async function listen(server, port) {
  await new Promise((resolveListen, reject) => {
    server.once("error", reject);
    server.listen(port, "127.0.0.1", resolveListen);
  });
}

async function waitForApplication(url, child, output) {
  const deadline = Date.now() + 120_000;
  while (Date.now() < deadline) {
    if (child.exitCode !== null) {
      throw new Error(`A aplicação encerrou durante a inicialização.\n${output()}`);
    }
    try {
      const response = await fetch(url);
      if (response.ok) return;
    } catch {
      // The application is still starting.
    }
    await new Promise(resolveWait => setTimeout(resolveWait, 300));
  }
  throw new Error(`A aplicação não ficou pronta em 120 segundos.\n${output()}`);
}

export default async function globalSetup() {
  const classpathTask = process.platform === "win32"
    ? "gradlew.bat playwrightTestClasspath --no-daemon --console=plain"
    : "./gradlew playwrightTestClasspath --no-daemon --console=plain";
  if (process.platform === "win32") {
    execFileSync(process.env.ComSpec ?? "cmd.exe", ["/d", "/s", "/c", classpathTask], {
      cwd: root,
      stdio: "inherit"
    });
  } else {
    execFileSync("./gradlew", ["playwrightTestClasspath", "--no-daemon", "--console=plain"], {
      cwd: root,
      stdio: "inherit"
    });
  }

  const classpath = (await readFile(join(root, "build", "playwright", "test-classpath.txt"), "utf8")).trim();
  const mockServer = createMockServices();
  await listen(mockServer, 0);
  const mockPort = mockServer.address().port;
  const appPort = await availablePort();
  const baseUrl = `http://127.0.0.1:${appPort}`;
  const java = process.env.JAVA_HOME
    ? join(process.env.JAVA_HOME, "bin", process.platform === "win32" ? "java.exe" : "java")
    : "java";
  const args = [
    "-Duser.timezone=UTC",
    "-cp", classpath,
    "dio.budgeting.BudgetingApplication",
    "--spring.profiles.active=test",
    "--server.address=127.0.0.1",
    `--server.port=${appPort}`,
    "--spring.datasource.url=jdbc:h2:mem:playwright;MODE=MySQL;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
    "--spring.datasource.username=sa",
    "--spring.datasource.password=",
    "--spring.datasource.driver-class-name=org.h2.Driver",
    "--spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
    "--spring.jpa.hibernate.ddl-auto=create-drop",
    "--spring.sql.init.mode=always",
    "--spring.sql.init.schema-locations=classpath:browser-test-schema.sql",
    "--spring.jpa.defer-datasource-initialization=true",
    "--spring.flyway.enabled=false",
    "--spring.docker.compose.enabled=false",
    "--spring.jpa.show-sql=false",
    `--spring.ai.openai.base-url=http://127.0.0.1:${mockPort}`,
    "--spring.ai.openai.api-key=playwright-local-stub-key",
    `--app.gemini.base-url=http://127.0.0.1:${mockPort}/gemini`,
    "--app.gemini.api-key=playwright-local-stub-key",
    "--app.gemini.model=playwright-stub",
    "--app.ai.chat.audio-gemini-fallback-enabled=true",
    `--app.ptax.base-url=http://127.0.0.1:${mockPort}/odata`,
    `--education.ollama.port=${mockPort}`,
    "--education.ollama.generation-model=playwright-stub"
  ];
  const argsFile = join(root, "build", "playwright", "application.args");
  await mkdir(join(root, "build", "playwright"), { recursive: true });
  const escapeArgument = value => `"${value.replaceAll("\\", "\\\\").replaceAll('"', '\\"')}"`;
  await writeFile(argsFile, `${args.map(escapeArgument).join("\n")}\n`, "utf8");
  const app = spawn(java, [`@${argsFile}`], { cwd: root, stdio: ["ignore", "pipe", "pipe"] });
  let logs = "";
  const append = chunk => {
    logs = `${logs}${chunk.toString()}`.slice(-30_000);
  };
  app.stdout.on("data", append);
  app.stderr.on("data", append);
  const output = () => logs;

  try {
    await waitForApplication(baseUrl, app, output);
  } catch (error) {
    app.kill();
    mockServer.close();
    throw error;
  }

  process.env.PLAYWRIGHT_BASE_URL = baseUrl;
  return async () => {
    const stopped = new Promise(resolveExit => app.once("exit", resolveExit));
    app.kill();
    await Promise.all([
      stopped,
      new Promise(resolveClose => mockServer.close(resolveClose))
    ]);
  };
}

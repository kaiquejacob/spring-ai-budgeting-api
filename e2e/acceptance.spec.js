import { expect, test } from "@playwright/test";

const chatAnswer = "Uma boa forma de organizar o orçamento é anotar a renda e as despesas e revisar os gastos regularmente.";

function uniqueEmail() {
  return `e2e-${Date.now()}-${Math.random().toString(16).slice(2)}@example.test`;
}

function todayInSaoPaulo() {
  const parts = new Intl.DateTimeFormat("en-US", {
    timeZone: "America/Sao_Paulo",
    year: "numeric",
    month: "2-digit",
    day: "2-digit"
  }).formatToParts(new Date());
  const value = type => parts.find(part => part.type === type).value;
  return `${value("year")}-${value("month")}-${value("day")}`;
}

async function openHome(page) {
  await page.goto(process.env.PLAYWRIGHT_BASE_URL);
  await expect(page.getByRole("heading", { name: "Cuide melhor do seu dinheiro." })).toBeVisible();
}

async function registerAndSignIn(page) {
  await openHome(page);
  const email = uniqueEmail();
  await page.getByRole("button", { name: "Criar conta", exact: true }).click();
  await page.getByLabel("Nome de exibição").fill("Conta de teste");
  await page.getByLabel("E-mail").fill(email);
  await page.getByLabel("Senha").fill("senha-de-teste-2026");
  await page.getByRole("button", { name: "Criar minha conta" }).click();
  await expect(page.locator("#access-status")).toContainText("Conta criada");
  await page.getByLabel("Senha").fill("senha-de-teste-2026");
  await page.getByRole("button", { name: "Entrar", exact: true }).click();
  await expect(page.getByRole("button", { name: "Dashboard", exact: true })).toBeVisible();
  return email;
}

async function attachAudio(page, fileName) {
  await page.locator("#audio-input").setInputFiles({
    name: fileName,
    mimeType: "audio/wav",
    buffer: silentWav()
  });
  await expect(page.getByRole("button", { name: "Enviar mensagem" })).toBeEnabled();
  await page.getByRole("button", { name: "Enviar mensagem" }).click();
}

function silentWav() {
  const sampleRate = 8_000;
  const samples = sampleRate / 10;
  const wav = Buffer.alloc(44 + samples, 128);
  wav.write("RIFF", 0);
  wav.writeUInt32LE(36 + samples, 4);
  wav.write("WAVEfmt ", 8);
  wav.writeUInt32LE(16, 16);
  wav.writeUInt16LE(1, 20);
  wav.writeUInt16LE(1, 22);
  wav.writeUInt32LE(sampleRate, 24);
  wav.writeUInt32LE(sampleRate, 28);
  wav.writeUInt16LE(1, 32);
  wav.writeUInt16LE(8, 34);
  wav.write("data", 36);
  wav.writeUInt32LE(samples, 40);
  return wav;
}

async function noHorizontalOverflow(page) {
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
}

test.beforeEach(async ({ page }) => {
  const origin = new URL(process.env.PLAYWRIGHT_BASE_URL).origin;
  await page.route("**/*", route => {
    if (new URL(route.request().url()).origin === origin) return route.continue();
    return route.abort();
  });
});

test("página inicial, cadastro, login, recarga autenticada e logout", async ({ page }) => {
  await openHome(page);
  const preview = page.getByRole("img", { name: /Prévia fictícia do Dashboard/ });
  await expect(preview).toBeVisible();
  await expect.poll(() => preview.evaluate(image => image.naturalWidth)).toBeGreaterThan(0);

  await page.getByRole("button", { name: "Entrar", exact: true }).click();
  await page.getByLabel("E-mail").fill(uniqueEmail());
  await page.getByLabel("Senha").fill("senha-incorreta");
  await page.getByRole("button", { name: "Entrar", exact: true }).click();
  await expect(page.locator("#access-error")).toHaveText("E-mail ou senha inválidos.");

  const email = uniqueEmail();
  await page.getByRole("button", { name: "Criar conta", exact: true }).click();
  await page.getByLabel("Nome de exibição").fill("Acesso E2E");
  await page.getByLabel("E-mail").fill(email);
  await page.getByLabel("Senha").fill("senha-de-teste-2026");
  await page.getByRole("button", { name: "Criar minha conta" }).click();
  await expect(page.locator("#access-status")).toContainText("Conta criada");
  await page.getByLabel("Senha").fill("senha-de-teste-2026");
  await page.getByRole("button", { name: "Entrar", exact: true }).click();
  await expect(page.locator("#user-name")).toHaveText("Acesso E2E");

  await page.reload();
  await expect(page.getByRole("button", { name: "Dashboard", exact: true })).toBeVisible();
  await page.getByRole("button", { name: "Sair" }).click();
  await expect(page.getByRole("heading", { name: "Cuide melhor do seu dinheiro." })).toBeVisible();
  await expect(page.locator("#public-status")).toContainText("Você saiu da sua conta.");
});

test("rascunho de áudio editável e persistência de uma única movimentação em tela móvel", async ({ page }) => {
  await page.setViewportSize({ width: 375, height: 812 });
  await openHome(page);
  await noHorizontalOverflow(page);
  await registerAndSignIn(page);
  await noHorizontalOverflow(page);

  await page.getByRole("button", { name: "Dashboard", exact: true }).click();
  await expect(page.getByRole("heading", { name: "Dashboard", exact: true })).toBeVisible();
  await page.getByRole("button", { name: "Assistente", exact: true }).click();
  await attachAudio(page, "clothing-purchase.wav");

  const draft = page.getByRole("region", { name: "Rascunho de transação editável" });
  await expect(draft).toBeVisible();
  await expect(draft.getByLabel("Descrição")).toHaveValue("Blusa");
  await expect(draft.getByLabel("Valor em reais")).toHaveValue("200,00");
  await expect(draft.getByLabel("Tipo")).toHaveValue("EXPENSE");
  await draft.getByLabel("Categoria").selectOption({ label: "Outros" });
  await draft.getByLabel("Data").fill(todayInSaoPaulo());
  await noHorizontalOverflow(page);
  await draft.getByRole("button", { name: "Confirmar transação" }).click();

  await expect(page.getByRole("log", { name: "Mensagens da conversa" })).toContainText("R$ 200,00");
  await page.getByRole("button", { name: "Transações", exact: true }).click();
  await expect(page.getByRole("heading", { name: "Transações", exact: true })).toBeVisible();
  const rows = page.getByRole("list", { name: "Movimentações" }).getByRole("listitem");
  await expect(rows).toHaveCount(1);
  await expect(rows.first()).toContainText("Blusa");
  await expect(rows.first()).toContainText("R$ 200,00");
  await noHorizontalOverflow(page);
});

test("proposta completa de áudio exige confirmação explícita pelo fluxo anterior", async ({ page }) => {
  await registerAndSignIn(page);
  await attachAudio(page, "complete-proposal.wav");

  const proposal = page.getByRole("region", { name: "Proposta de transação" });
  await expect(proposal).toBeVisible();
  await expect(proposal).toContainText("Remédio");
  await expect(proposal).toContainText("R$ 75,00");
  await expect(proposal.getByRole("button", { name: "Confirmar registro" })).toBeEnabled();

  await proposal.getByRole("button", { name: "Confirmar registro" }).click();
  await expect(page.getByRole("log", { name: "Mensagens da conversa" })).toContainText("Transação registrada com sucesso.");
  await page.getByRole("button", { name: "Transações", exact: true }).click();
  await page.getByLabel("Período").selectOption("ALL_TIME");
  const rows = page.getByRole("list", { name: "Movimentações" }).getByRole("listitem");
  await expect(rows).toHaveCount(1);
  await expect(rows.first()).toContainText("Remédio");
});

test("resposta do chat aparece em Recentes e rascunho de mensagem sobrevive à navegação", async ({ page }) => {
  await registerAndSignIn(page);
  const question = "Como posso organizar melhor meu orçamento mensal?";
  await page.getByRole("textbox", { name: "Mensagem para o assistente" }).fill(question);
  await page.getByRole("button", { name: "Enviar mensagem" }).click();
  await expect(page.getByRole("log", { name: "Mensagens da conversa" })).toContainText(chatAnswer);

  const conversation = page.locator("#recent-items").getByRole("button", { name: new RegExp(question) });
  await expect(conversation).toBeVisible();
  await conversation.click();
  await expect(page.getByRole("heading", { name: "Histórico da conversa" })).toBeVisible();
  await expect(page.locator("#history-messages")).toContainText(question);
  await expect(page.locator("#history-messages")).toContainText(chatAnswer);
  await page.getByRole("button", { name: "Voltar ao assistente" }).click();

  const composer = page.getByRole("textbox", { name: "Mensagem para o assistente" });
  const draftMessage = "rascunho que deve continuar aqui";
  await composer.fill(draftMessage);
  await page.getByRole("button", { name: "Dashboard", exact: true }).click();
  await expect(page.getByRole("heading", { name: "Dashboard", exact: true })).toBeVisible();
  await page.getByRole("button", { name: "Assistente", exact: true }).click();
  await expect(composer).toHaveValue(draftMessage);
});

test("Dashboard, Educação financeira com fonte e troca da moeda no gráfico de Cotações", async ({ page }) => {
  await registerAndSignIn(page);
  const occurredAt = `${todayInSaoPaulo()}T12:00:00-03:00`;
  await page.evaluate(async occurredAt => {
    const blocked = await fetch("/education/ask", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ question: "O que é um orçamento pessoal?" })
    });
    if (blocked.status !== 403) throw new Error(`CSRF deveria bloquear a requisição sem token: HTTP ${blocked.status}`);
    const csrf = await fetch("/auth/csrf").then(response => response.json());
    for (const transaction of [
      { description: "Renda de teste", category: "OTHER", amount: 500, type: "INCOME", occurredAt },
      { description: "Despesa de teste", category: "OTHER", amount: 200, type: "EXPENSE", occurredAt }
    ]) {
      const response = await fetch("/transactions", {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          [csrf.headerName]: csrf.token
        },
        body: JSON.stringify(transaction)
      });
      if (!response.ok) throw new Error(`Falha ao criar dado de teste: HTTP ${response.status}`);
    }
  }, occurredAt);

  await page.getByRole("button", { name: "Dashboard", exact: true }).click();
  await expect(page.getByRole("heading", { name: "Dashboard", exact: true })).toBeVisible();
  await expect(page.locator("#dashboard-income")).toHaveText("R$ 500,00");
  await expect(page.locator("#dashboard-expense")).toHaveText("R$ 200,00");
  await expect(page.locator("#dashboard-balance")).toHaveText("R$ 300,00");

  await page.getByRole("button", { name: "Educação financeira", exact: true }).click();
  await page.getByLabel("Sua pergunta").fill("O que é um orçamento pessoal?");
  await page.getByRole("button", { name: "Perguntar" }).click();
  await expect(page.getByRole("region", { name: "Resultado da consulta" })).toContainText(
    "Um orçamento pessoal ajuda a planejar a renda"
  );
  await expect(page.getByRole("heading", { name: "Fontes" })).toBeVisible();
  await expect(page.locator("#education-result .education-source")).toHaveCount(1);

  await page.getByRole("button", { name: "Cotações", exact: true }).click();
  await expect(page.getByRole("heading", { name: "Dólar · Fechamentos dos últimos 30 dias" })).toBeVisible();
  const dollarLine = await page.locator("#quote-plot polyline").getAttribute("points");
  await page.getByRole("button", { name: /EuroEUR/ }).click();
  await expect(page.getByRole("heading", { name: "Euro · Fechamentos dos últimos 30 dias" })).toBeVisible();
  await expect(page.getByRole("button", { name: /EuroEUR/ })).toHaveAttribute("aria-pressed", "true");
  await expect(page.locator("#quote-plot polyline")).not.toHaveAttribute("points", dollarLine);
});

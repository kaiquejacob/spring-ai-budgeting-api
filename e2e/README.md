# Suíte de navegador

Requisitos: Node.js e Java 25. Na raiz do projeto, no PowerShell:

```powershell
npm.cmd ci
npx.cmd playwright install chromium
npm.cmd test
```

O lockfile fixa o Playwright. A suíte compila o classpath de testes Gradle e inicia a aplicação Spring em uma JVM separada, com H2 descartável e porta local disponível. Groq, Gemini, Ollama e PTAX respondem por simuladores HTTP locais; requisições do navegador para outras origens são bloqueadas. Os testes usam contas próprias e não alteram a CI existente.

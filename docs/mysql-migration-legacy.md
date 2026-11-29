# Migração de bancos legados até a V8

Este procedimento é para um banco MySQL 8.4 legado e termina na **V8**. A adoção da V9 em um banco com contas antigas sem nome de exibição exige um tratamento separado. Para a demonstração atual, siga a [configuração local do README](../README.md#banco-com-docker-e-aplicação-local) e use um schema novo e vazio.

O baseline automático está desativado. Após confirmar que o DDL do legado corresponde à V1, marque a V1 como baseline explícito. A V2 preenche `type` com `EXPENSE` e copia `created_at` para `occurred_at`, inclusive quando o valor histórico é nulo. As [migrations do projeto](../src/main/resources/db/migration) incluem propostas pendentes na V5, memória JDBC na V6, histórico de trocas na V7 e o índice de limpeza na V8.

Execute os comandos Bash a partir da raiz do repositório.

## 1. Conferir o destino e validar o backup

Para preparar um banco legado, pause as escritas e confirme host, porta, schema
e usuário com a mesma conexão que será usada pelo Flyway. Nos exemplos Bash,
preencha `DB_HOST`, `DB_PORT`, `DB_USER` e `DB_NAME` com o destino conferido.
Use `mysql_config_editor` para configurar o login path `budgeting-baseline`.

```bash
mysql_target=(--login-path=budgeting-baseline --protocol=TCP --host="$DB_HOST" --port="$DB_PORT" --user="$DB_USER")
mysql "${mysql_target[@]}" "$DB_NAME" -e 'SELECT DATABASE(), @@hostname, @@port, @@server_uuid, CURRENT_USER(); SHOW TABLES;'
mysqldump "${mysql_target[@]}" --single-transaction --no-tablespaces --set-gtid-purged=OFF --result-file=budgeting-before-flyway.sql "$DB_NAME"
```

Valide o backup restaurando-o em outro banco descartável e confira as tabelas e os registros restaurados.

## 2. Comparar o DDL com a V1

Provisione um schema vazio em MySQL 8.4 com os mesmos padrões de charset e collation. Com a
CLI apontada para esse schema descartável, execute
`flyway -locations=filesystem:src/main/resources/db/migration -target=1 migrate`.
Compare o `SHOW CREATE TABLE` das duas tabelas do legado com o da V1,
incluindo colunas, tipos, nulabilidade, chaves, índices, UUIDs, enums e precisão
dos timestamps. Com `mysql_reference` configurado para o destino descartável
no login path `budgeting-reference` e `REFERENCE_DB` definido para o schema migrado:

```bash
mysql_reference=(--login-path=budgeting-reference)
ddl='SHOW CREATE TABLE conversation_sessions; SHOW CREATE TABLE transaction_entity;'
mysql "${mysql_target[@]}" --batch --raw --skip-column-names "$DB_NAME" -e "$ddl" > legacy-schema.sql
mysql "${mysql_reference[@]}" --batch --raw --skip-column-names "$REFERENCE_DB" -e "$ddl" > v1-schema.sql
diff -u v1-schema.sql legacy-schema.sql
```

## 3. Marcar o baseline explicitamente

Prossiga somente se os schemas coincidirem e o legado ainda não tiver a tabela
`flyway_schema_history`. Use a CLI do Flyway da mesma versão resolvida pelo
Gradle (`./gradlew dependencyInsight --dependency flyway-core --configuration runtimeClasspath`).
Configure `FLYWAY_USER` e `FLYWAY_PASSWORD` no ambiente da sessão para o destino
conferido.

```bash
export FLYWAY_URL="jdbc:mysql://${DB_HOST}:${DB_PORT}/${DB_NAME}"
flyway -locations=filesystem:src/main/resources/db/migration -baselineVersion=1 baseline
flyway -locations=filesystem:src/main/resources/db/migration info
mysql "${mysql_target[@]}" "$DB_NAME" -e 'SELECT version, type, success FROM flyway_schema_history ORDER BY installed_rank;'
```

## 4. Conferir transações órfãs antes da V4

Confira a linha `1 / BASELINE / 1` e aplique até a V3 para verificar se há
transações órfãs antes da V4. Em um banco já migrado até a V3, comece pela
conferência de órfãos.

```bash
flyway -locations=filesystem:src/main/resources/db/migration -target=3 migrate
mysql "${mysql_target[@]}" "$DB_NAME" -e '
  SELECT HEX(t.user_id) AS user_id, COUNT(*) AS transactions
  FROM transaction_entity t
  LEFT JOIN users u ON u.id = t.user_id
  WHERE u.id IS NULL
  GROUP BY t.user_id;'
```

A V4 exige que cada `transaction_entity.user_id` corresponda ao `users.id` de
uma conta existente. A consulta deve retornar zero linhas antes de aplicar a
V4. Se houver órfãos, interrompa a migração até identificar e provisionar as
contas reais com os UUIDs correspondentes. A V4 não altera as transações e
restringe a exclusão de contas que possuem transações.

## 5. Aplicar até a V8 e validar

Com a consulta de órfãos vazia, confirme novamente o destino e aplique até a V8.

```bash
flyway -locations=filesystem:src/main/resources/db/migration -target=8 migrate
flyway -locations=filesystem:src/main/resources/db/migration -target=8 validate
mysql "${mysql_target[@]}" "$DB_NAME" -e 'SELECT version, type, success FROM flyway_schema_history ORDER BY installed_rank;'
```

Antes de retomar as escritas, confira em `flyway_schema_history` as versões 2 a 8 com
`type = SQL` e `success = 1`. Se você marcou a V1 como baseline, confira também
a linha `1 / BASELINE / 1`. Compare as colunas originais com o backup e
confira o preenchimento de `type` e `occurred_at`.

A validação desse procedimento termina na V8. Confira a versão no histórico antes de apontar qualquer aplicação para o schema.

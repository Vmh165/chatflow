# ChatFlow Backend

Node.js/Express API and Socket.IO server for the ChatFlow Android client. This directory contains the active source mirror, Prisma schema/migrations, test suite and verification scripts. Uploaded user files, local `.env`, node modules and development checkpoints are excluded.

## Requirements and local setup

- Node.js compatible with this project's package lock (Node 24 was used for the latest Windows test run).
- PostgreSQL configured through `DATABASE_URL` for a server process.
- A `JWT_SECRET` with at least 32 characters.

```powershell
Copy-Item .env.example .env
# Edit .env locally; never commit it.
npm ci
npm test
```

`npm start` runs `src/server.js`; `npm run dev` uses the same entry point. The default listen port is 3000 unless `PORT` is set. Configure explicit production `CORS_ORIGINS`; do not use a wildcard in production. `HOST`, `TRUSTED_PROXY_ADDRESSES`, STUN and TURN variables are documented in `.env.example`.

## Database safety

Prisma schema is `prisma/schema.prisma`; ordered migrations are in `prisma/migrations/`. This repository contains migration source but no instruction to run it against a live database. Before applying a migration, verify the exact target and credentials outside this documentation workflow.

PostgreSQL integration tests require both `CHATFLOW_TEST_DATABASE_URL` and `CHATFLOW_TEST_MIGRATOR_DATABASE_URL`. The test guard requires database `chatflow_test` at `127.0.0.1:5433`, runtime role `chatflow_test`, and cleanup role `chatflow_test_migrator`. It checks the connected database identity before fixture writes. Never point these URLs at a primary or production database.

```powershell
npm test
```

Without the dedicated URLs, the two database integration tests are skipped; passing unit/socket tests are not evidence of live database persistence.

## Important source areas

- `src/server.js`: Express setup, readiness checks and Socket.IO initialization.
- `src/routes/`, `src/controllers/`: REST route mounting and authorization.
- `src/socket/chatSocket.js`, `src/socket/callSocket.js`: chat and call realtime protocols.
- `src/services/callLogService.js`: terminal call history persistence/idempotency.
- `prisma/schema.prisma`, `prisma/migrations/`: data model and schema evolution.
- `test/`: unit, socket mock and opt-in database integration coverage.

See the repository-root [TECHNICAL_HANDOFF.md](../TECHNICAL_HANDOFF.md) for endpoint, event and call recovery details. Call Log database persistence is not yet verified against the isolated PostgreSQL instance.

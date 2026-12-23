# Repository Guidelines

## Project Structure & Module Organization

This repository contains a Spring Boot backend and a Vite/Vue frontend.

- `sign-up-backend/`: Java backend, REST APIs, MyBatis mappers, database scripts.
  - `src/main/java/com/example/signupbackend/`: controllers, services, mappers, entities, utilities.
  - `src/main/resources/db/`: SQL schema and migration/backfill scripts.
  - `src/test/java/`: JUnit tests.
- `sign-up-frontend/`: Vue 3 frontend.
  - `src/views/`: page-level views for user, admin, and organizer flows.
  - `src/components/`: reusable UI components.
  - `src/utils/`: API clients and shared business helpers.
  - `src/assets/`: static frontend assets.
- `scripts/`, `deploy/`, and `output/`: operational scripts, deployment artifacts, and generated exports/backups.

## Build, Test, and Development Commands

Backend commands:

```bash
cd sign-up-backend
sh ./mvnw test
sh ./mvnw spring-boot:run
sh ./mvnw package -DskipTests
```

Frontend commands:

```bash
cd sign-up-frontend
npm run dev
npm run build
npm run preview
```

Use `npm run build` before shipping frontend changes. Use `sh ./mvnw test` before shipping backend changes.

## Coding Style & Naming Conventions

Backend code uses Java 17, Spring Boot, MyBatis annotations, and Lombok entities. Keep controller logic thin; put business rules in services or focused utility classes. Use `PascalCase` for Java classes, `camelCase` for fields and methods, and descriptive mapper method names such as `findByConditions`.

Frontend code uses Vue single-file components and ES modules. Use `camelCase` for variables/functions, `PascalCase` for components, and keep shared domain logic in `src/utils/` instead of duplicating it across views.

## AI Feature Development

Before changing AI features, read [AI 功能开发规范](docs/ai-development-guidelines.md). Use Kimi for open-ended language understanding and draft generation. Keep permissions, validation, confirmation and execution in application code. When a new phrasing breaks a feature, review the failure layer and test unseen wording before adding another pattern. Report regression, blind evaluation and actual user outcomes separately.

## UI Design Guidelines

Avoid unnecessary secondary labels and descriptions. Let the layout do the explaining.

## Testing Guidelines

Backend tests use JUnit 5 and Mockito. Place tests under matching packages in `sign-up-backend/src/test/java/`. Name tests after the behavior under test, for example `TeamMemberRulesTest`.

The frontend currently relies on build validation and targeted Node-based checks for shared utilities. For UI-affecting changes, verify the relevant admin/user pages manually in local dev.

## Commit & Pull Request Guidelines

Recent commits use short imperative English summaries, for example `Add dashboard and event regulation management`. Follow that style: start with a verb and describe the user-visible change.

For pull requests, include:

- A short summary of behavior changes.
- Database migration notes, if any.
- Test commands run and results.
- Screenshots for visible UI changes.
- Any local-only data scripts that must not be run against production.

## Security & Configuration Tips

Backend configuration reads optional `.env` files. Do not commit secrets, database passwords for production, OSS credentials, generated uploads, `target/`, `dist/`, or `node_modules/`. Treat SQL files in `src/main/resources/db/` as migration artifacts and state clearly whether they are local-only or production-safe.

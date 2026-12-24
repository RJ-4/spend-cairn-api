# AGENTS.md

Instructions for coding agents working on `spend-cairn-api`, the backend of SpendCairn: Java 25, Spring Boot 4.2, Spring Security 7, Flyway and PostgreSQL 19.

**Read [`../AGENTS.md`](https://github.com/RJ-4/spend-cairn/blob/main/AGENTS.md) first.** It has the rules for all SpendCairn repositories: how we work, approval before commits, privacy, and how to keep these files current. This repository is normally cloned inside `spend-cairn`, so the shared documents are in `../docs/`. If they are not there, use the link.

## Status and layout

No code yet. The planned modules are in section 2.3 of the design. Replace this section with the real layout when the first code is added.

## Commands

None yet. Add the commands to build, run, run all tests and run one test with the first code.

## Rules for this code

Sections 3 to 8 of the design explain these.

- **One formula:** "my expense" and "pending back" are generated columns in PostgreSQL. Do not calculate them anywhere else.
- **One place for totals:** only `ReportingService` adds up expenses.
- **Two layers of data separation:** every expense query includes the user ID from the session, and row-level security is on. Keep both.
- **Not found:** another user's expense gives the same 404 as one that does not exist (SEC-1).
- **SQL:** parameterized queries only.
- **Dates:** "today" is the date in India, from a clock that tests can replace.
- **Migrations:** each one must also work with the previous version of the backend, so that a rollback works. Never edit one that has reached `main`.
- **API changes:** add fields, but do not rename or remove them while an older app version is allowed.
- **AI:** redact text before it leaves the backend. Saving an expense never depends on the AI. AI tools can create drafts but never save.

## Testing

- Test money rules through the API against a real PostgreSQL 19, not an in-memory database. The cases are in section 3.2 of the specification.
- Test every new endpoint that returns or changes user data with a second user's IDs.
- Section 12 of the design lists what else needs tests.

## Keeping this file current

Before you call a change finished, compare it with this file and update it in the same pull request:

- **Commands, layout and testing:** add or correct them as the code grows, after checking that they work.
- **Mistakes:** if the owner corrects you, or something fails in a surprising way that could happen again, add a rule that prevents it, with the reason.
- **Old lines:** delete what is wrong, or what a test or tool now enforces. Stay under 150 lines.
- **Summary:** say what you changed here, or that nothing needed changing.

The full rules are in `../AGENTS.md`, under "Keeping the AGENTS.md files current".

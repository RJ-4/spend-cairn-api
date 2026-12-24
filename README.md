# spend-cairn-api

The backend of [SpendCairn](https://github.com/RJ-4/spend-cairn), a personal expense tracker for users in India. A user logs in, records expenses, and sees what they really spent, separately from money they paid for others and expect back.

**Status:** no code yet. Instructions for running and testing it will be added with the first version.

## What it does

- Provides the REST API used by the [Android app](https://github.com/RJ-4/spend-cairn-android)
- Holds all business rules, permissions and data, and calculates every total
- Checks Google logins and manages sessions
- Hides personal details before sending text to the [AI service](https://github.com/RJ-4/spend-cairn-ai)

## Technology

Java 25, Spring Boot 4.2, Spring Security 7, Flyway and PostgreSQL 19.

## Documents

- [Specification](https://github.com/RJ-4/spend-cairn/blob/main/docs/spec.md)
- [Technical design](https://github.com/RJ-4/spend-cairn/blob/main/docs/technical-design.md)

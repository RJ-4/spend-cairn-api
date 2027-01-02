# AGENTS.md

Instructions for coding agents working on `spend-cairn-api`, the backend of SpendCairn: Java 25, Spring Boot 4.2, Spring Security 7, Spring Data JPA (Hibernate), Flyway and PostgreSQL 19.

**Read [`../AGENTS.md`](https://github.com/RJ-4/spend-cairn/blob/main/AGENTS.md) first.** It has the rules for all SpendCairn repositories: how we work, approval before commits, privacy, and how to keep these files current. This repository is normally cloned inside `spend-cairn`, so the shared documents are in `../docs/`. If they are not there, use the link.

## Status and layout

It starts, runs the Flyway migrations and serves `GET /actuator/health`. The database has the tables for users, logins, sessions, expenses and collections, with row-level security on `expense`, `collection` and `collection_expense`. The features are the Google login, sessions, logout, the profile at `/api/v1/me` with a change of the display name, account deletion (`DELETE /api/v1/me`), the privacy notice with its acceptance, adding, viewing, editing and deleting an expense, adding, renaming and deleting a collection, the list of expenses of a period, by date or by amount, searched by description if asked, with its totals, the home summary, the breakdown of a period, the trend of a month and the comparison of two months. Spring Security refuses every request without a session, except those named in `auth/security/SecurityConfig`, which also adds the checks of every API request: app version, rate limit, body size, blocked user and accepted notice (design 5.3). Everything that is logged holds approved fields only (design 10.1). Of the modules in section 2.3 of the design, `auth`, `user`, `expense`, `reporting` and `common` exist, and `collection`.

| Path | Contents |
|---|---|
| `build.gradle.kts` | Versions, dependencies and the coverage check. The Spring Boot version also fixes the library versions. |
| `gradle.lockfile` | The exact version of every library. Written by Gradle, not by hand. |
| `Dockerfile`, `.dockerignore` | The server image. CI builds, starts and scans it. Docker is not needed on the PC. |
| `src/main/java/io/github/rj_4/spendcairn/` | The application. A module's data is in `entity` (JPA classes), `dto/request` and `dto/response` (what the API receives and sends), `enums` and `model` (values passed between layers). Its MapStruct mappers are in `mapper`. |
| `src/main/java/io/github/rj_4/spendcairn/common/` | Code that the modules share. `UserTransaction` runs database work for one user. `ApiException` refuses a request, and `ApiErrorHandler` gives every error its format. `ApprovedFieldsLayout` writes every log line, and `RequestLogFilter` logs each API request. `AssignedIdEntity` is the base of an entity whose ID we set. `AmountText` writes every amount of an answer, and `QueryParameters` reads a parameter for a request record. |
| `src/main/java/io/github/rj_4/spendcairn/auth/` | Google login and sessions, in packages by layer: `controller`, `service` (login, sessions, one-time values, the check of Google's ID token), `repository`, `security` (the security rules and the checks of every request, `ApiFilter` and its subclasses), `config`, `entity`, `dto` and `model` |
| `src/main/java/io/github/rj_4/spendcairn/user/` | Accounts and their logins, `/api/v1/me`, and the privacy notice, whose text and version are in `config/PrivacyNoticeConfig`. In packages by layer, as `auth` is. Other modules see only `service`. |
| `src/main/java/io/github/rj_4/spendcairn/expense/` | Expenses, in packages by layer. `service/ExpenseRequestReader` checks what was sent, for a new expense or an edit, and fills the defaults, and `service/ExpenseService` holds the other rules, such as retries and the version of an edit. `service/ExpenseListService` reads the list, page by page after a cursor. |
| `src/main/java/io/github/rj_4/spendcairn/reporting/` | Periods (`service/PeriodResolver`), totals and the count of a user's expenses (`service/ReportingService`, with its SQL in `repository`), the home summary, `GET /api/v1/reports/summary`, the breakdown, `GET /api/v1/reports/breakdown`, the trend, `GET /api/v1/reports/trend`, and the comparison, `GET /api/v1/reports/comparison` (its days are picked in `service/ComparisonResolver`), in `controller`, `dto` and `mapper`. `expense` and `user` use this module, so it uses nothing of either: a category is its code here. Other modules see only `service` and `model`. |
| `src/main/java/io/github/rj_4/spendcairn/collection/` | Collections of expenses, in packages by layer. `expense` uses it: `service/ExpenseCollectionsService` runs in the caller's transaction. Other modules see only `service` and `model`, and `collection` uses no code of `expense`: it only reads that table, to check who owns an expense. `reporting` adds up what collections hold. |
| `src/main/resources/logback.xml` | Sends everything that is logged through `ApprovedFieldsLayout` |
| `src/main/resources/application.yml` | All settings. YAML only, not `.properties` files. Database settings come from environment variables. |
| `src/main/resources/db/migration/` | Flyway migrations, named `V<number>__<name>.sql` |
| `src/main/resources/application-local.yml` | Database connection for this PC, read with the `local` profile. Ignored by Git; never open it (`../AGENTS.md`). `application-local.example.yml` beside it lists its keys. |
| `.github/` | CI, the Release button (`release.yml`, which calls `ci.yml`), and the script that works out version numbers, with its test |
| `src/test/` | Tests, and `resources/config/application.yml`, which points them at the test database |

## Commands

PowerShell. In a POSIX shell, use `./gradlew`. The database setup and all environment variables are in `README.md`.

| What | Command |
|---|---|
| Build the jar, without tests | `.\gradlew.bat bootJar --no-daemon` |
| Run | `.\gradlew.bat bootRun --no-daemon` |
| All tests | `.\gradlew.bat test --no-daemon` |
| Build the jar and run all tests with the 80% check, as in CI | `.\gradlew.bat build --continue --no-daemon` |
| After changing a library | `.\gradlew.bat dependencies --write-locks --no-daemon` |
| Scan the code with Semgrep | `uvx semgrep@1.190.0 scan --config p/default --metrics=off --strict` |
| Test the version script of releases, in Git Bash | `bash .github/scripts/test_next_version.sh` |
| One class or test | `.\gradlew.bat test --no-daemon --tests "*HealthEndpointTest"` |

On Windows, Semgrep cannot read the `Dockerfile` with CRLF line endings, and ends with status 3. CI checks it out with LF.

## Rules for this code

Sections 3 to 8 of the design explain these.

- **Layers:** controller, service, repository, each a package of that name inside its module from section 2.3 of the design; `common` has none. A controller has no rules and never calls a repository. A class is `public` only when another package needs it. `ModuleBoundariesTest` fails when a module uses more of another than its root package and its packages marked `@NamedInterface`, but it does not check the layers.
- **Names:** a variable that holds a collaborator is named after its type (`accountRepository`, not `accounts`), because short names hid what was called.
- **Amount columns:** `numeric` without a scale, so that a third decimal is refused and not rounded. A new amount column needs the same two-decimal check. The stored scale varies (`500` or `500.00`), so compare by value.
- **One formula:** "my expense" and "pending back" are generated columns in PostgreSQL. Do not calculate them anywhere else.
- **One place for totals:** only `ReportingService` adds up expenses.
- **Account deletion (PROF-3):** it removes the row of `app_user`, and `ON DELETE CASCADE` removes the rest, so a new table with a user's data needs that foreign key; `user/AccountDeletionTest` then needs a row of it. A transaction that adds or changes such rows calls `AccountService.holdAccount` first, or a deletion at the same moment makes it fail with 500. One that also locks other rows locks or inserts for the account first, as `SessionService.start` does: the deletion locks in that order.
- **Two layers of data separation:** every query on a user's data includes the user ID from the session, and row-level security is on. Keep both. A foreign key between two tables of user data includes `user_id`, because PostgreSQL checks it without row security.
- **`ON CONFLICT DO NOTHING` names no column.** With a second unique index, such as `(id, user_id)`, naming the ID made two identical requests at the same moment fail on the other index.
- **Not found:** another user's expense gives the same 404 as one that does not exist (SEC-1).
- **Sessions:** a new endpoint needs a session by itself. Add a path to the open ones in `SecurityConfig` only if the design says it works without login. A controller gets the user's ID with `@AuthenticationPrincipal UUID userId`, never from the request.
- **Privacy notice:** a new endpoint needs the accepted notice by itself. Add to the exempt ones in `auth/security/NoticeFilter` only what design 5.3 exempts, each with its method. A test that calls another endpoint with a session accepts the notice first. Design section 4 says how to change the notice.
- **401 means "log in again":** the app deletes its token on it, so never answer 401 for a failure of the server.
- **Filters:** make one with `new` in `SecurityConfig`, not as a bean, which Spring Boot would also run outside Spring Security. A check of API requests extends `ApiFilter`. Add ours before `AnonymousAuthenticationFilter`, in the order they run: one added after another of ours ran after the anonymous user was named, and all callers without a session shared one limit.
- **Caller's address:** only `request.getRemoteAddr()`, which Tomcat fills from what Caddy forwards. Never read `X-Forwarded-For` yourself: a caller can write it.
- **Request bodies:** JSON with a `Content-Length` of at most 64 KB. A feature that needs more, or streams, must change `BodyLimitFilter` and the design.
- **Query parameters:** one request record for each endpoint, in `dto/request`, with text that the service checks. Do not let Spring bind the record: it splits a `List` at commas, reads an empty value as none, takes headers and names such as `category[0]`, and answered `period.x` with a 500. Fill it as `expense/controller/ExpenseListRequestResolver` does, with `common/QueryParameters`. A value sent twice for a `String` arrives joined by a comma, so the check must refuse that. A broken address is answered by `ApiErrorHandler`: Tomcat fails when the parameters are read, which was a 500.
- **Field types:** where a number must be refused, such as an amount, the request record takes `Object` and the service checks the type, because Jackson turns a number into text for a `String` field. `expense/dto/request/ExpenseAddRequest` does this.
- **Database access:** Spring Data JPA, with one repository for each entity, named after it. Use a derived query first, then `@Query`, and native SQL only for what JPQL cannot say, such as a PostgreSQL function. Reports stay SQL, run with `JdbcClient` in `reporting/repository`, because a repository of JPA would need the entity of `expense`. `JdbcTemplate` is for `UserTransaction` and the tests. Parameterized queries only. A query with many values takes a record, read as `:#{#expense.billAmount()}`. The compiler does not check these names, so each such query needs a database test. Do not put a list into an `ARRAY[...]` of native SQL: Hibernate writes two values as `(?,?)`, a record. `reporting/model/DescriptionSearch` sends one text instead.
- **Entities:** they stay in their module; a service gives records or simple values. Map only the columns the code uses, without associations unless one is needed. An entity whose ID we set extends `AssignedIdEntity`, or `save` reads first and overwrites a row that exists. A column that the database fills and the code reads, such as a generated one, is `insertable = false, updatable = false`, and is read again after a save.
- **Lombok:** only `@Getter` and a protected `@NoArgsConstructor`, only on entities. Never `@Data` or `@Setter`, nor a generated `equals` or `toString`: an entity changes only through its own methods or queries, and must not print personal data.
- **DTOs:** what the API receives, as a body or as query parameters, is in `dto/request` and ends in `Request`. What it sends is in `dto/response` and ends in `Response`.
- **Mappers:** every MapStruct mapper is in its module's `mapper` package and ends in `Mapper`, also when only one layer uses it.
- **MapStruct:** for copies of many fields, as in `expense`; a copy of two or three fields stays written by hand. A target field that nothing fills fails the build. Every amount goes through `common/AmountText`, because MapStruct's own gives `500`, not `500.00`. Rules stay in code written by hand.
- **Changes:** a changed entity writes all its updatable columns at commit. Where that could undo someone else's change, such as a block, or raise `version`, as the AI's category must not (design 7), use a `@Modifying` query of just those columns. Give it `clearAutomatically = true` when the row was read before and is read again, or the second read gives the old values. Remove rows with one too: `delete` and `deleteById` fail if the row went meanwhile. A `@Modifying` query needs a transaction, so put `@Transactional` on the service method.
- **Errors:** refuse a request with `ApiException`, giving the code the app reads (design section 4). Its text is sent to the caller, so it holds no personal data. An error answer sets its content type, as `ApiErrorHandler` does: Spring otherwise takes it from the `Accept` header, and a character set it cannot write turned a refusal into 500.
- **Logs (SEC-6):** `ApprovedFieldsLayout` leaves out every exception message and every message a library writes, also under the name of our class, so log an exception itself, never its message as text. Of our own messages it writes the fixed text without the values filled into it. A value goes in with `addKeyValue`, under a key of `APPROVED_KEYS`; a new key needs the design. Never join a value into the text of a message, and add no appender or encoder without this layout. Never write to `System.out` or call `printStackTrace`.
- **Dates:** "today" is the date in India, from a clock that tests can replace.
- **Migrations:** each one must also work with the previous version of the backend, so that a rollback works. Never edit one that has reached `main`.
- **Controllers:** return the response record itself, with `@ResponseStatus` for a fixed success code other than 200. Use `ResponseEntity` only where the status or the headers vary.
- **API changes:** add fields, but do not rename or remove them while an older app version is allowed.
- **AI:** redact text before it leaves the backend. Saving an expense never depends on the AI. AI tools can create drafts but never save.
- **Health:** the only actuator endpoint, with no details. It answers 503 `DOWN` when the database cannot be reached. It must answer well within the 5 seconds the Android app waits, or the app reports an unreachable server, so keep the connection timeouts below that.
- **Database accounts:** the backend connects as `sc_app`, and the migrations run as `sc_owner`, which owns the tables (design 3.1). Row-level security does not apply to the owner, so never connect the backend as `sc_owner`. No migration can create `sc_app`, and each migration that adds a table must grant `sc_app` its rights.
- **User data:** run every query on `expense` or a collection inside `UserTransaction.execute`, also the `findById` and `save` that its repository inherits, which otherwise run in a transaction of their own without a user. Outside it no rows are visible and none can be written. Do not call it inside another transaction, which it refuses, so the service method that calls it is not `@Transactional`.
- **Flyway on PostgreSQL 19:** Flyway 12.11.0 works, but warns that it is verified only up to 18. Do not hide the warning. When Flyway or PostgreSQL changes, run the tests and check it again.
- **Server image:** `.dockerignore` lets in only the files it names, so that local secret files stay out. Add a new file that the build needs, or the image job fails.
- **Releases:** `release.yml` stores the image that `ci.yml` built and checked, so never build a second one for it. Keep `--provenance=false`, or ECR may count extra entries among the images it keeps. `.github/scripts/` is the same in `spend-cairn-ai`: change both.
- **Gradle:** `gradlew` must stay executable in Git (`git add --chmod=+x gradlew`), because Windows does not record it and Linux CI needs it. Update the wrapper with its `wrapper` task and the published distribution checksum.
- **Javadoc:** every class, record, interface, constructor and method has it, private and test ones too. Say the purpose and use `@param`, `@return` and `@throws`. If nothing is thrown, write "Throws no exceptions." A getter that Lombok generates is documented on its field.

## Testing

- Tests need a running PostgreSQL 19 with the test database and the roles `sc_owner` and `sc_app`. The passwords come from `SPENDCAIRN_TEST_DB_PASSWORD` (`sc_app`) and `SPENDCAIRN_TEST_DB_OWNER_PASSWORD` (`sc_owner`), or from `application-local.yml` with the `local` profile. Never add `spring.*` settings to that file: with the profile active they override the test settings, and tests run against the development database. Set `SPENDCAIRN_TEST_DB_URL` if it is not on port 5432. Without a database they fail.
- A Git worktree has no `application-local.yml`. Do not copy it there: set `SPRING_PROFILES_ACTIVE=local`, and `SPRING_CONFIG_ADDITIONAL_LOCATION` to `file:` and the path of that one file in the main clone. Naming its folder would also load the main `application.yml`, which overrides the test settings.
- The `test` task always runs, because Gradle cannot see the database. Do not remove `doNotTrackState`.
- Worktrees share the test database. Once a branch with a new migration has run there, `DatabaseMigrationTest` fails in a branch without it, and a change to that migration fails Flyway's validation everywhere. CI starts with an empty database.
- A test is in the package of the class it tests when it needs what only that package sees. End-to-end tests of a module, and the helpers that its tests share, are in its root test package.
- Each application that a test starts opens its connection pool at once, and cached ones stay open. The test settings therefore keep `minimum-idle: 1`, or PostgreSQL runs out of connections.
- A test that starts the application gets the test database without any annotation. `LocalHttp` sends real HTTP requests to it, with an `Authorization` header if given. It adds the app version and a new made-up address to each, so that tests share no rate limit. `LocalHttp.exchange` sends only the headers you give.
- Only `user/config/PrivacyNoticeTest` writes the number of the notice's version, so that a new notice breaks no other test. The others take it from `LocalHttp.noticeVersion`, or from `PrivacyNoticeConfig` in the `user/config` package.
- `auth/SafeLogsTest` plants values in what a caller sends and what is stored, and fails if one is logged. A new endpoint, field or table with personal data adds its values there. To test that a database error logs no value, use an error that quotes it, and check that the test fails when the layout writes exception messages: with row-level security, a refused row of `expense` is not in the error.
- `TestData.createSession` gives a user a token without a Google login. To move time, replace the `clock` bean with `auth/MovableClock` through `@TestBean`, as in `SessionTest`. `TestData` stamps sessions with the real time, so a date more than 30 days ahead of it ends them. A test that sends more than 100 requests as one user moves the clock on by a minute, as `reporting/ReportSummaryTest` does.
- `auth/FakeGoogle` signs ID tokens with its own key pair and serves the public key on this PC. A login test points `spendcairn.auth.google-keys-url` at it with `@DynamicPropertySource`. The test settings give a client ID and allowed addresses of their own, and no test calls Google.
- `expense/ExpenseApiTestBase` gives a test a user who may add expenses. Send a value that Java would change, such as half of a surrogate pair, as raw JSON text: the HTTP client sends it as `?`, and the test then checks another value.
- `TestData` creates made-up users and expenses as `sc_app`, and `assertRejectedBy` checks which constraint refused a statement. Call `deleteUsers()` after each test, or the rows stay in the database.
- The tests connect as `sc_app`, which cannot read `flyway_schema_history` or change tables. A test that needs the owner's rights uses the data source of the autowired `Flyway` bean: `flyway.getConfiguration().getDataSource()`.
- To test a database that has gone away, start with the settings in `DatabaseDownTest`: the pool does not connect first, or it fails at once and the test cannot catch a slow answer, and Hibernate gets the dialect, which it otherwise asks the database for.
- Test money rules through the API against a real PostgreSQL 19, not an in-memory database. The cases are in section 3.2 of the specification.
- `reporting/ReportSummaryTest` checks home, the list, the breakdown, the trend, the comparison and the collections against its own simple calculation of random expenses (MON-10). A new report or total is added there.
- Tests that use the real PostgreSQL count towards the 80% coverage. Do not replace them with mocks to reach it.
- `OtherUsersDataTest` reads the application's endpoints and fails until a new one under `/api/` is named in it. One that takes an ID of user data goes in `WITH_ID`, with a body that its owner succeeds with. Never list it under `WITHOUT_ID` to get past the test.
- Row-level security hides a query that forgot its user filter, so the API tests cannot see it. Add each new query on `expense` to `expense/repository/ExpenseRepositoryTest`, or `reporting/repository/ReportingRepositoryTest` for a report, which run them in the owner's transaction with another user's ID.
- To test what happens between a request's read and its write, keep another change of the row open in the test until the request waits for it, as `editWhileAnotherChangeIsOpen` in `ExpenseEditTest` does.
- A migration that changes rows needs a test with rows of the version before: see `cat1V4MovesRentHomeExpensesToOtherHousehold` in `DatabaseMigrationTest`, which uses a schema of its own.
- Section 12 of the design lists what else needs tests.

## Keeping this file current

Before you call a change finished, compare it with this file and update it in the same pull request:

- **Commands, layout and testing:** add or correct them as the code grows, after checking that they work.
- **Mistakes:** if the owner corrects you, or something fails in a surprising way that could happen again, add a rule that prevents it, with the reason.
- **Old lines:** delete what is wrong, or what a test or tool now enforces. Stay under 150 lines.
- **Summary:** say what you changed here, or that nothing needed changing.

The full rules are in `../AGENTS.md`, under "Keeping the AGENTS.md files current".

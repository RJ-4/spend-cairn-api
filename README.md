# spend-cairn-api

The backend of [SpendCairn](https://github.com/RJ-4/spend-cairn), a personal expense tracker for users in India. A user logs in, records expenses, and sees what they really spent, separately from money they paid for others and expect back.

**Status:** it starts, updates the database and reports its health. Its logs hold no personal data. The database has the tables for users, logins, sessions, expenses and collections, and keeps each user's data apart. A user can log in with Google, read their profile and change their display name, accept the privacy notice, log out and delete their account. Every other request needs a session, which ends after 30 days without use, and the accepted notice. A user can add, view, edit and delete an expense, add, rename and delete a collection of expenses, list the expenses of a period with their totals, get the totals and categories of a period for the home screen, see the share of each category (the breakdown), see the spending of each day and month (the trend) and compare a month with an earlier one. Every request to the API is checked: the app's version, a limit of 100 requests in a minute, the size of its body, whether the user is blocked and whether the current privacy notice is accepted.

## What it will do

- Provide the REST API used by the [Android app](https://github.com/RJ-4/spend-cairn-android)
- Hold all business rules, permissions and data, and calculate every total
- Check Google logins and manage sessions
- Hide personal details before sending text to the [AI service](https://github.com/RJ-4/spend-cairn-ai)

## Technology

Java 25, Spring Boot 4.2, Spring Security 7 (for the check of Google's ID tokens and of each request's session), Spring Data JPA (Hibernate), Flyway and PostgreSQL 19.

## What you need

- Java 25
- PostgreSQL 19, running on your PC
- An internet connection for the first build. You do not need to install Gradle: `gradlew` downloads it.

The commands below are for PowerShell, run in this folder.

## Create the database (once)

Open the PostgreSQL shell as the administrator. It asks for the password of the `postgres` user, which you chose when you installed PostgreSQL.

```powershell
& "C:\Program Files\PostgreSQL\19\bin\psql.exe" -U postgres -h localhost
```

Then run these lines one by one. `\password` asks you to choose a password for a new role, twice. Choose a different new one for each role, and do not put them in any file that Git tracks.

```
CREATE ROLE sc_owner LOGIN;
\password sc_owner
CREATE ROLE sc_app LOGIN;
\password sc_app
CREATE DATABASE spendcairn OWNER sc_owner;
CREATE DATABASE spendcairn_test OWNER sc_owner;
\q
```

The `spendcairn` database is for running the backend, and `spendcairn_test` is for the tests only. There are two accounts (design section 3.1), and both work on both databases:

- `sc_owner` owns the tables and runs the migrations.
- `sc_app` is the account the backend connects with. It can only read and change rows, and row-level security hides other users' expenses from it.

Do not make either of them a superuser, which would pass by row-level security.

### If you set this up before there was `sc_app`

Do this once. Open the PostgreSQL shell as above and run:

```
CREATE ROLE sc_app LOGIN;
\password sc_app
\q
```

Then change `src\main\resources\application-local.yml` to match the example file:

| Line | Change |
|---|---|
| `SPENDCAIRN_DB_USER` | Change `sc_owner` to `sc_app` |
| `SPENDCAIRN_DB_PASSWORD` | Change to the password of `sc_app` |
| `SPENDCAIRN_DB_OWNER_PASSWORD` | Add, with the password of `sc_owner` |
| `SPENDCAIRN_TEST_DB_PASSWORD` | Change to the password of `sc_app` |
| `SPENDCAIRN_TEST_DB_OWNER_PASSWORD` | Add, with the password of `sc_owner` |

If you set any of these as environment variables instead, for example in IntelliJ, change them there.

## Save the database connection (once)

Copy the example file, then write the passwords into the copy. The comment above each password line names the role:

```powershell
Copy-Item src\main\resources\application-local.example.yml src\main\resources\application-local.yml
notepad src\main\resources\application-local.yml
```

Git ignores `application-local.yml`. Spring Boot reads it only when the `local` profile is active:

- **IntelliJ:** in the run or debug configuration, set **Active profiles** to `local`, or add the environment variable `SPRING_PROFILES_ACTIVE=local`.
- **PowerShell:** run `$env:SPRING_PROFILES_ACTIVE = "local"` once in the window.

Keep the names from the example. A `spring.datasource.*` setting in this file would override the test settings, and the tests would run against your development database.

The file holds the passwords as plain text, and a build on your PC includes it. Use it only for your own PC.

## Run it

```powershell
$env:SPRING_PROFILES_ACTIVE = "local"
.\gradlew.bat bootRun --no-daemon
```

The backend is ready when the log says `Started SpendCairnApplication`. In a second window:

```powershell
curl.exe http://localhost:8080/actuator/health
```

It answers `{"status":"UP"}`.

Every request under `/api` must state the version of the app in the header `X-App-Version`, such as this one, which starts a login:

```powershell
curl.exe -X POST -H "X-App-Version: 0.1.0" http://localhost:8080/api/v1/auth/nonce
```

It answers `{"nonce":"…"}`. Without the header, or with a version below the minimum, it answers 426 `UPDATE_REQUIRED`. Section 4 of the design lists the other refusals.

The privacy notice needs no login:

```powershell
curl.exe -H "X-App-Version: 0.1.0" http://localhost:8080/api/v1/notice
```

It answers `{"version":1,"title":"Privacy notice","paragraphs":[…]}`.

`POST /api/v1/expenses` adds an expense (design section 4). It needs the token of a session, from a Google login, and the accepted privacy notice. In PowerShell, with the token in `$token`:

```powershell
$headers = @{ Authorization = "Bearer $token"; "X-App-Version" = "0.1.0" }
$body = @{ id = [guid]::NewGuid().ToString(); date = "2026-01-15"; description = "Test expense"; paymentMode = "UPI"; billAmount = "500" } | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/v1/expenses -Headers $headers -ContentType "application/json" -Body $body
```

It answers 201 with the stored expense. The same request again answers 200 with the same expense.

`GET`, `PATCH` and `DELETE /api/v1/expenses/{id}` view, edit and delete it. An edit sends the `version` it started from and only the changed fields:

```powershell
$id = ($body | ConvertFrom-Json).id
Invoke-RestMethod -Uri "http://localhost:8080/api/v1/expenses/$id" -Headers $headers
$changes = @{ version = 0; description = "Changed expense" } | ConvertTo-Json
Invoke-RestMethod -Method Patch -Uri "http://localhost:8080/api/v1/expenses/$id" -Headers $headers -ContentType "application/json" -Body $changes
Invoke-RestMethod -Method Delete -Uri "http://localhost:8080/api/v1/expenses/$id" -Headers $headers
```

The edit answers with the expense at version 1. The same edit again answers 409 `EXPENSE_CHANGED`. The deletion answers 204 and is for good.

`DELETE /api/v1/me` removes the account of the session's user with everything that belongs to it, and answers 204. It is for good, and works without the accepted privacy notice:

```powershell
Invoke-RestMethod -Method Delete -Uri http://localhost:8080/api/v1/me -Headers $headers
```

`GET /api/v1/expenses` lists the expenses of a period, newest first unless `sort` says otherwise, 30 at a time, with the totals of all that match and of each day:

```powershell
Invoke-RestMethod -Uri "http://localhost:8080/api/v1/expenses" -Headers $headers
Invoke-RestMethod -Uri "http://localhost:8080/api/v1/expenses?period=CUSTOM&from=2026-01-01&to=2026-01-31&category=DINING&category=OTHER" -Headers $headers
```

| Parameter | Values |
|---|---|
| `period` | `WEEK`, `CURRENT_MONTH` (when not sent), `PREVIOUS_MONTH`, `CURRENT_YEAR`, `LAST_YEAR`, `ALL_TIME` or `CUSTOM` |
| `from`, `to` | `yyyy-MM-dd`, both included. Both are needed with `CUSTOM`, and refused with any other period. |
| `back` | How many weeks, months or years before the current one, 1 to 4 digits, with `WEEK`, `CURRENT_MONTH` (also when `period` is not sent) or `CURRENT_YEAR` only, as in the home summary. Above 0 the dates are the whole week, month or year. |
| `collection` | The ID of one of your collections, for its expenses only. |
| `category` | A category code, repeated for more than one. Without it, all categories. |
| `sort` | `NEWEST` (when not sent), `OLDEST`, `AMOUNT_HIGH` or `AMOUNT_LOW`. An amount is the user's own expense, and expenses of the same amount are newest first. |
| `cursor` | The `nextCursor` of the previous answer, sent with the same `sort`, for the next 30. `nextCursor` is `null` when there are no more. |

The answer has `from`, `to`, `totals` (`myExpenseAmount`, `totalPaidAmount` and `pendingBackAmount`), `expenses`, `days` and `nextCursor`. `days` has a `date` and a `myExpenseAmount` for each date among the expenses of the page, newest first: the sum of all matching expenses of that date, also of those on other pages. It is empty for the two orders by amount. A parameter that breaks a rule answers 400 `INVALID_REQUEST`.

A collection groups expenses, such as those of a trip. The app makes its ID, as for an expense:

```powershell
$collection = @{ id = [guid]::NewGuid().ToString(); name = "Mumbai trip" } | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/v1/collections -Headers $headers -ContentType "application/json" -Body $collection
```

A name has 1 to 50 characters and is used once, ignoring capitals (409 `COLLECTION_NAME_USED`), and a user has at most 200 collections (409 `COLLECTION_LIMIT`). `GET`, `PATCH` with a new `name`, and `DELETE /api/v1/collections/{id}` read, rename and delete one. Deleting keeps its expenses.

`GET /api/v1/collections` lists the collections, each with its `myExpenseAmount` and dates. It takes `period` (`ALL_TIME` when not sent, `CURRENT_YEAR` with `back`, or `CUSTOM` with `from` and `to`), `sort` (`NEWEST` when not sent, `OLDEST`, `AMOUNT_HIGH`, `AMOUNT_LOW`) and `search`, over the names. In all time the orders by date give one section for each year of the latest expense, with the empty collections first. `GET /api/v1/collections/{id}` also gives the totals and the own expense of each category.

`PUT /api/v1/collections/{id}/expenses/{expenseId}` puts an expense in a collection and `DELETE` of the same address takes it out. Both answer with the collection's `expenseCount` and `myExpenseAmount`. Adding and editing an expense also take `collectionIds`, the collections that it is in afterwards, and every expense in an answer has `collections`.

`GET /api/v1/reports/summary` gives what the home screen shows of a period:

```powershell
Invoke-RestMethod -Uri "http://localhost:8080/api/v1/reports/summary" -Headers $headers
Invoke-RestMethod -Uri "http://localhost:8080/api/v1/reports/summary?period=WEEK&back=1" -Headers $headers
```

It takes `period`, `from` and `to` as the list does, and `back`: how many weeks, months or years before the current one, 1 to 4 digits, with `WEEK`, `CURRENT_MONTH` or `CURRENT_YEAR` only. 0 is the current one, with the days the list takes. Above 0 is the whole week, month or year. The answer has `from`, `to`, `hasExpenses`, `totals` as the list has them, and `myExpenseCategories` and `totalPaidCategories`: each entry has a `category` and an `amount`, largest first, without amounts of 0.

`GET /api/v1/reports/breakdown` gives the share of each category in a period:

```powershell
Invoke-RestMethod -Uri "http://localhost:8080/api/v1/reports/breakdown" -Headers $headers
Invoke-RestMethod -Uri "http://localhost:8080/api/v1/reports/breakdown?period=CUSTOM&from=2026-01-01&to=2026-01-31" -Headers $headers
```

It takes `period`, `from` and `to` as the list does, and no `back`. The answer has `from`, `to`, `hasExpenses`, and `myExpenses` and `totalPaid`: each has a `total` and `categories`, whose entries have a `category`, an `amount` and a `percentage` of that total with one decimal, largest first, without amounts of 0.

`GET /api/v1/reports/trend` gives the spending of each day of a month and each month of its year:

```powershell
Invoke-RestMethod -Uri "http://localhost:8080/api/v1/reports/trend" -Headers $headers
Invoke-RestMethod -Uri "http://localhost:8080/api/v1/reports/trend?month=2026-01" -Headers $headers
```

It takes `month` as `yyyy-MM`, from 1900-01 to the current month, which is the default. The answer has `month`, `from`, `to` (today in the current month), `days` with every `date` from `from` to `to`, `dayTotals`, `months` with every `month` of the year up to the current one, and `yearTotals`. Each day, month and total has a `myExpenseAmount` and a `totalPaidAmount`, `0.00` when nothing was spent.

`GET /api/v1/reports/comparison` compares a month with another one:

```powershell
Invoke-RestMethod -Uri "http://localhost:8080/api/v1/reports/comparison" -Headers $headers
Invoke-RestMethod -Uri "http://localhost:8080/api/v1/reports/comparison?month=2026-03&with=2025-03" -Headers $headers
```

It takes `month` as `yyyy-MM`, by default the current one, and `with`: the month before, which is the default, or the same month of an earlier year. The answer has `month`, `with`, `from`, `to`, `withFrom`, `withTo`, `hasEarlierData`, `otherYears`, and `myExpenses` and `totalPaid`. Each of the two has `total`, `withTotal`, `change`, `percentage` and `categories`. The current month counts up to today, against the same day numbers of the other month. A `percentage` is `null` where the other amount is 0.

Stop the backend with Ctrl+C.

## Logs

The logs hold approved fields only (SEC-6, design section 10.1). Each API request gives one line:

```
2026-12-27T10:15:30.123Z INFO [http-nio-8080-exec-1] io.github.rj_4.spendcairn.common.RequestLogFilter - Request method=GET route=/api/v1/me status=200 durationMs=12
```

A line of a library has no message, only the place in the code that logged it, such as `at com.zaxxer.hikari.pool.HikariPool.checkFailFast(HikariPool.java:580)`. An error names its exceptions, their places and the database's code (`SQLSTATE`), but no message. To read what a library meant, open the named line of its source.

## Test it

The tests need PostgreSQL 19 to be running. They fail, and are not skipped, when they cannot reach it.

```powershell
$env:SPRING_PROFILES_ACTIVE = "local"
.\gradlew.bat test --no-daemon
```

One class, or one test:

```powershell
.\gradlew.bat test --no-daemon --tests "*DatabaseMigrationTest"
.\gradlew.bat test --no-daemon --tests "*HealthEndpointTest.healthIsUpAndShowsNoDetails"
```

The report is in `build\reports\tests\test\index.html`.

On every push, GitHub builds the jar, runs all tests against its own PostgreSQL and fails if they cover less than 80% of the lines. Each run has the reports as a download. `SpendCairnApplication`, which only starts Spring Boot, is not counted in that figure. To run the same check here:

```powershell
.\gradlew.bat build --continue --no-daemon
```

The coverage report is in `build\reports\jacoco\test\html\index.html`.

GitHub also scans the code with [Semgrep](https://semgrep.dev/docs/) and the libraries in `gradle.lockfile` with [Trivy](https://trivy.dev/). A high or critical finding fails the run (SEC-7). Both use current rules and vulnerability lists, so a run can fail although nothing here changed. To run the same scans here (they need uv and Trivy installed):

```
uvx semgrep@1.190.0 scan --config p/default --metrics=off --strict
trivy fs --scanners vuln --severity HIGH,CRITICAL --include-dev-deps --exit-code 1 .
```

Semgrep prints findings of every level, and findings alone do not fail it. In CI, a later step fails the run on `ERROR`, `HIGH` and `CRITICAL`.

## Change a library

`gradle.lockfile` holds the exact version of every library, and the build fails if it would use another. After adding, removing or updating one, write the file again and commit it:

```powershell
.\gradlew.bat dependencies --write-locks --no-daemon
```

## Settings

Each setting can be an environment variable, or, with the `local` profile, a line with the same name in `src/main/resources/application-local.yml`. The environment variable wins.

| Variable | Default | Used by |
|---|---|---|
| `SPENDCAIRN_DB_URL` | `jdbc:postgresql://localhost:5432/spendcairn` | The backend and its migrations |
| `SPENDCAIRN_DB_USER` | `sc_app` | The backend |
| `SPENDCAIRN_DB_PASSWORD` | none | The backend |
| `SPENDCAIRN_DB_OWNER_USER` | `sc_owner` | The migrations |
| `SPENDCAIRN_DB_OWNER_PASSWORD` | none | The migrations |
| `SPENDCAIRN_TEST_DB_URL` | `jdbc:postgresql://localhost:5432/spendcairn_test` | The tests |
| `SPENDCAIRN_TEST_DB_USER` | `sc_app` | The tests |
| `SPENDCAIRN_TEST_DB_PASSWORD` | none | The tests |
| `SPENDCAIRN_TEST_DB_OWNER_USER` | `sc_owner` | The tests' migrations |
| `SPENDCAIRN_TEST_DB_OWNER_PASSWORD` | none | The tests' migrations |
| `SERVER_PORT` | `8080` | The backend |
| `SPENDCAIRN_MIN_APP_VERSION` | `0.1.0` | The oldest app version that the API serves |
| `SPENDCAIRN_GOOGLE_CLIENT_ID` | none | The Google login: the "Web" client ID from Google Cloud |
| `SPENDCAIRN_ALLOWED_EMAILS` | none | The Google login: the addresses that may log in, separated by commas |

With either of the last two empty, nobody can log in. To try a login on your PC, add them to `application-local.yml` with the names from the example file. The tests need neither.

## When the database is not running

- **At startup:** the backend stops with an error after a few seconds. It never serves requests with a database it could not update.
- **While it runs:** `/actuator/health` answers status 503 with `{"status":"DOWN"}` within a few seconds, and `UP` again once the database is back.

## Server image

The server runs this service from a Docker image, built from the `Dockerfile`: Java 25 without its development tools, and the jar. It runs as an account without rights and listens on port 8080. Only the files named in `.dockerignore` go into the build.

On every push, GitHub builds the image on an ARM machine, as the server has, starts it, calls its health endpoint and scans it with Trivy. It needs a PostgreSQL database, so CI starts an empty one for it. A push stores no image. All high and critical findings are listed in the run, and those that have a fix fail it. You do not need Docker on your PC.

## Release a new version

On GitHub: **Actions → Release → Run workflow**, on `main`. Choose patch (the default), minor or major.

The release runs all the checks of a push again. Then it stores the image that passed them in Amazon ECR, under the next version number, and tags the commit, for example `v0.1.0`. The run's summary shows the number. If a check fails, nothing is stored and no number is used. On any other branch, it runs the checks and then refuses to store.

The repository needs the secret `AWS_ROLE_ARN`, as the [AWS setup guide](https://github.com/RJ-4/spend-cairn/blob/main/docs/aws-setup.md) describes.

If a run stored the image but failed at "Tag the commit", add the tag to that commit by hand. Otherwise the next release works out the same number again, and ECR refuses it:

```
git tag v0.1.0 <commit>
git push origin v0.1.0
```

## Documents

- [Specification](https://github.com/RJ-4/spend-cairn/blob/main/docs/spec.md)
- [Technical design](https://github.com/RJ-4/spend-cairn/blob/main/docs/technical-design.md)

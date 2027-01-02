# 20/20 Developer's Guide

This document describes how to set up a developer's environment.

## Requirements

- JDK 25 and Maven 3.9+; `JAVA_HOME` must be an **absolute path** to the JDK.
- Node 20.19+, 22.12+, or 24+ and npm (the machine's default Node 10 is too old).
- PostgreSQL with the four databases and users below already provisioned. No SMTP configuration is needed by this application.

| Purpose | JDBC URL | Username | Development password |
| --- | --- | --- | --- |
| Catalog | `jdbc:postgresql://192.168.56.200:5418/data` | `user1` | `pass1` |
| Accounting | `jdbc:postgresql://192.168.56.200:5418/accounting` | `user2` | `pass2` |
| Sales | `jdbc:postgresql://192.168.56.200:5418/sales` | `user3` | `pass3` |
| Email queue | `jdbc:postgresql://192.168.56.200:5418/email` | `emailuser1` | `emailpass1` |

Only the catalog and email queue development defaults remain in `src/main/resources/application.yml`; override them using `PRIMARY_DB_URL`, `PRIMARY_DB_USERNAME`, `PRIMARY_DB_PASSWORD`, and `EMAIL_DB_*`. Secondary report connections are configured in `public."database"` through the administrator **Databases** page. The Accounting/Sales values above are examples to enter there, not automatically installed credentials. The former `app.databases` settings and `ACCOUNTING_DB_*` / `SALES_DB_*` overrides are no longer used.

## Initialize the catalog and sample databases

From the repository root, apply the catalog script **once**. It creates the catalog tables in `public`. The secondary scripts are only for databases that do not already have the sample tables. None of these scripts creates databases or roles:

```bash
PGPASSWORD=pass1 psql -h 192.168.56.200 -p 5418 -U user1 -d data -v ON_ERROR_STOP=1 -1 -f src/main/database/main/1.0.0/build.sql
PGPASSWORD=pass1 psql -h 192.168.56.200 -p 5418 -U user1 -d data -v ON_ERROR_STOP=1 -1 -f src/main/database/main/1.2.0/build.sql
PGPASSWORD=pass1 psql -h 192.168.56.200 -p 5418 -U user1 -d data -v ON_ERROR_STOP=1 -1 -f src/main/database/main/1.3.0/build.sql
PGPASSWORD=pass1 psql -h 192.168.56.200 -p 5418 -U user1 -d data -v ON_ERROR_STOP=1 -1 -f src/main/database/main/1.4.0/build.sql
PGPASSWORD=pass1 psql -h 192.168.56.200 -p 5418 -U user1 -d data -v ON_ERROR_STOP=1 -1 -f src/main/database/main/1.5.0/build.sql
PGPASSWORD=pass1 psql -h 192.168.56.200 -p 5418 -U user1 -d data -v ON_ERROR_STOP=1 -1 -f src/main/database/main/1.6.0/build.sql
PGPASSWORD=pass1 psql -h 192.168.56.200 -p 5418 -U user1 -d data -v ON_ERROR_STOP=1 -1 -f src/main/database/main/1.7.0/build.sql
PGPASSWORD=pass1 psql -h 192.168.56.200 -p 5418 -U user1 -d data -v ON_ERROR_STOP=1 -1 -f src/main/database/main/1.8.0/build.sql
PGPASSWORD=pass1 psql -h 192.168.56.200 -p 5418 -U user1 -d data -v ON_ERROR_STOP=1 -1 -f src/main/database/main/1.9.0/build.sql
PGPASSWORD=pass1 psql -h 192.168.56.200 -p 5418 -U user1 -d data -v ON_ERROR_STOP=1 -1 -f src/main/database/main/1.10.0/build.sql
PGPASSWORD=pass1 psql -h 192.168.56.200 -p 5418 -U user1 -d data -v ON_ERROR_STOP=1 -1 -f src/main/database/main/1.11.0/build.sql
PGPASSWORD=pass1 psql -h 192.168.56.200 -p 5418 -U user1 -d data -v ON_ERROR_STOP=1 -1 -f src/main/database/main/1.12.0/build.sql
PGPASSWORD=pass1 psql -h 192.168.56.200 -p 5418 -U user1 -d data -v ON_ERROR_STOP=1 -1 -f src/main/database/main/1.13.0/build.sql
PGPASSWORD=pass1 psql -h 192.168.56.200 -p 5418 -U user1 -d data -v ON_ERROR_STOP=1 -1 -f src/main/database/main/1.14.0/build.sql
PGPASSWORD=pass1 psql -h 192.168.56.200 -p 5418 -U user1 -d data -v ON_ERROR_STOP=1 -1 -f src/main/database/main/1.15.0/build.sql
PGPASSWORD=pass1 psql -h 192.168.56.200 -p 5418 -U user1 -d data -v ON_ERROR_STOP=1 -1 -f src/main/database/main/1.16.0/build.sql
PGPASSWORD=pass1 psql -h 192.168.56.200 -p 5418 -U user1 -d data -v ON_ERROR_STOP=1 -1 -f src/main/database/main/1.17.0/build.sql
PGPASSWORD=pass1 psql -h 192.168.56.200 -p 5418 -U user1 -d data -v ON_ERROR_STOP=1 -1 -f src/main/database/main/1.18.0/build.sql
PGPASSWORD=pass2 psql -h 192.168.56.200 -p 5418 -U user2 -d accounting -v ON_ERROR_STOP=1 -1 -f src/main/database/accounting/1.0.0/build.sql
PGPASSWORD=pass2 psql -h 192.168.56.200 -p 5418 -U user2 -d accounting -v ON_ERROR_STOP=1 -1 -f src/main/database/accounting/1.1.0/build.sql
PGPASSWORD=pass3 psql -h 192.168.56.200 -p 5418 -U user3 -d sales -v ON_ERROR_STOP=1 -1 -f src/main/database/sales/1.0.0/build.sql
PGPASSWORD=pass3 psql -h 192.168.56.200 -p 5418 -U user3 -d sales -v ON_ERROR_STOP=1 -1 -f src/main/database/sales/1.1.0/build.sql
```

The supplied server has the draft catalog tables in `data.public`, `account`/`tx` in Accounting, and `clients`/`orders` in Sales. Leave those tables intact and run **only the catalog commands** for that server. For an existing catalog, apply only the missing migrations in order through `1.13.0`; do not rerun `1.0.0`. A catalog already at `1.12.0` needs only `main/1.13.0/build.sql`; a catalog at `1.9.0` needs `1.10.0`, `1.11.0`, `1.12.0`, and `1.13.0`. The additive `1.2.0` script renames `automated`/`query_automated` to `scheduled`/`query_scheduled`, preserving constraints and data, and adds nullable `cron_schedule`. Migration `1.3.0` adds the administrator flag and permits `BOOLEAN` parameter definitions. Migration `1.4.0` adds schedule options and widens `cron_schedule` to `text`. Migration `1.5.0` changes email eligibility; `1.6.0` removes the remaining action flags. Migration `1.7.0` adds user management and history; `1.8.0` renames the scoped management role to maintainer as described below. Migration `1.9.0` adds the Research and Development and Baking report libraries. Migration `1.10.0` fills missing schedules on queries already marked as scheduled. Migration `1.11.0` extends parameter types, `1.12.0` adds query icon colors, and `1.13.0` replaces their inline values with references to `color`. Existing reports, users, and grants are preserved; no users are automatically promoted. Legacy users/queries are not automatically copied into the new catalog. The runtime catalog connection uses `public`; administrative SQL should qualify catalog tables with this schema or set its search path explicitly.

Migration **`main/1.5.0/build.sql`**, applied after `1.4.0`, drops `saved_query.allow_email` (and its dependent check constraint) and adds `attachment_type`, constrained to `CSV` or `XLSX`, with existing rows defaulting to `XLSX`. Email availability follows `scheduled`: non-scheduled queries no longer offer manual email. Previously email-disabled scheduled queries with a valid schedule and recipients become eligible; disable them before upgrading if email is not intended. The migration does not create schedules or invent recipients.

Migration **`main/1.6.0/build.sql`**, applied after `1.5.0`, drops `allow_preview`, `allow_csv`, `allow_xlsx`, and any remaining `allow_email` column from `saved_query`. Preview, CSV and XLSX are always allowed for users with access to an enabled query; previously disabled downloads become available. Send email is allowed only when `scheduled=true`. Existing schedules, recipients, attachment types, users and grants are unchanged. Earlier migrations remain unchanged for recorded migration history.

Migration **`main/1.7.0/build.sql`**, applied after `1.6.0`, adds the original `app_user.manager` flag, `app_user.security_version`, the `manager_database` assignment table, and `user_status_history`. Database triggers record account creation and real enabled/disabled transitions atomically, and increment the security version on username, password, status, or role changes. Each existing user receives one **migration baseline** at migration time; earlier active/inactive history is unknown and is not invented. Rerunning that migration does not duplicate baselines. Existing accounts are not automatically granted management privileges or database assignments.

Apply **`main/1.8.0/build.sql` after `1.7.0` before starting this version**. It renames `app_user.manager` to `app_user.maintainer` and `manager_database` to `maintainer_database`, preserving existing role flags, account IDs, database assignments, report grants, and status history. It updates the security trigger and invalidates existing maintainer and administrator sessions once so they sign in with the renamed authority. Rerunning `1.8.0` does not invalidate sessions again. Team-scoped role definitions use the `TEAM MAINTAINER` role type; the security authority and capability flag remain `MAINTAINER` and `maintainer`. Historical migrations remain unchanged and must not be rerun after this upgrade.

Migration **`main/1.10.0/build.sql`**, applied after `1.9.0`, saves a **daily 08:00 schedule** for every query already marked `scheduled=true` whose `schedule_options` is NULL and whose `cron_schedule` is NULL, empty, or whitespace-only. This includes the four original scheduled reports (Account balances, Client directory, Transaction totals by account, and VIP client orders) and any custom scheduled reports. It stores both structured options and the equivalent Quartz cron `0 0 8 * * ?`; Quartz interprets that wall-clock time in the server process's default time zone. Existing structured/legacy schedules, recipients, enabled flags, SQL, parameters, users, and grants are unchanged; reruns preserve administrator edits. Unscheduled reports stay unscheduled. **Already-scheduled queries with valid recipients can begin background execution when the application starts.** Queries without recipients remain ineligible; no addresses are invented. Review recipients and disable scheduled queries or their source databases before startup if automatic execution is not wanted.

Apply **`main/1.11.0/build.sql` after `1.10.0` before using the new parameter types**. It widens `query_parameter.type` and extends its allowed values without changing existing definitions, queries, users, or grants. A catalog already at `1.10.0` needs only this migration; earlier catalogs need the preceding migrations in order. Reruns preserve existing data. The application does not apply migrations on startup.

Migration **`main/1.12.0/build.sql`**, applied after `1.11.0`, originally added `saved_query.query_color` and assigned inline palette colors. Keep it unchanged in recorded migration history; do not rerun it after `1.13.0`.

Apply **`main/1.13.0/build.sql` after `1.12.0` before starting this version**, in one transaction. It replaces `saved_query.query_color` with a required `color_id` foreign key referencing `color.id`. The existing `color.rbg` column (spelling retained) stores hexadecimal RGB values in `#RRGGBB` format. Existing palette IDs and values are preserved. Legacy query colors are matched case-insensitively; missing values are added to `color` so query icons do not change during the upgrade. A missing or empty palette is initialized with the 40 seeded colors; preserved legacy colors can increase that count. Reruns preserve later color selections and palette edits. SQL, parameters, schedules, enabled flags, users, and query grants are unchanged.

In **Manage queries**, the palette now comes from `color`, not a hardcoded application list. New queries are offered an unused color in the selected database, or the least-used color when every palette entry is used. Administrators and maintainers may reuse any palette color. The admin catalog's `queryColors` contains `{id, rbg}` objects; managed queries and create/update/detail definitions use numeric `colorId` instead of `queryColor`. Omitting `colorId` suggests a color on create and preserves the current reference on update. Deploy external admin clients together with this change. Query Library responses retain the derived `queryColor` hex value for rendering. Editing a referenced `color.rbg` updates all associated icons on the next catalog load. Referenced colors cannot be deleted. Direct SQL inserts default to the lowest palette ID present when the migration runs.

Apply **`main/1.14.0/build.sql` after `1.13.0` before starting this version**. It adds `twenty_twenty.query_execution_log` without changing existing reports, users, grants, or schedules. Existing catalogs need only the missing migrations in order through `1.14.0`; a catalog at `1.13.0` needs only this new script. Earlier migration notes describe their historical upgrade steps. The application does not apply schema changes on startup.

Apply **`main/1.15.0/build.sql` after `1.14.0` before starting this version**, in one transaction with application instances stopped. It replaces execution-log `database_code` and `username` with nullable foreign keys `database_id → query_database.id` and `user_id → app_user.id`, backfilling matching current codes and interactive usernames. Scheduled executions have no initiating user and receive NULL `user_id`, even if an account named `scheduler` exists. Unmatched legacy codes/names also become NULL; no accounts or database registrations are invented. The text columns are removed; export them before upgrading if their historical spellings must be retained. Existing execution IDs, titles, timestamps, outcomes, and unfinished records are preserved. Deleting a referenced database or user sets only the log reference to NULL, not the history row. Reruns preserve the new references. Do not rerun `1.14.0` after this migration.

Migration `1.15.0` also supplies missing indexes for catalog foreign keys, including the complete composite parameter reference. Existing primary-key, unique, and leading-column indexes are reused rather than duplicated. Accounting, Sales, and email each have a separate **`1.1.0/build.sql` index-only migration** for `tx.account_id`, `orders.client_id`, and `attachment.email_id`; apply these to the corresponding existing databases without rerunning their initialization scripts. Research and Baking already cover all foreign keys with indexes.

Apply **`main/1.16.0/build.sql` after `1.15.0`**, with application instances stopped. It adds `url`, `username`, `password`, and `driver_location` to `query_database`. Existing registrations without connection details are disabled, preserving all database/query IDs, individual query flags, schedules, and user/maintainer assignments. Environment-specific YAML/environment credentials cannot be inferred by SQL: transfer the effective values into each existing registration using **Databases → Save database**, then explicitly enable it. Alternatively, an operator can populate these columns securely while the application is stopped. The driver location format is tightened by `1.17.0` below. Reruns preserve configured connections and enabled states. No credentials are seeded, and no drivers or queries run during migration.

Apply **`main/1.17.0/build.sql` after `1.16.0` before starting this version**. Drivers must now be local JARs under **`./lib` or its subfolders**, and `driver_location` stores only a path relative to `lib` (without a `lib/` prefix). The former PostgreSQL classpath default becomes `postgresql-42.7.15.jar`; install that file under `lib` or choose another installed filename. Other absolute/classpath/traversal locations are cleared and their registrations disabled, preserving credentials, queries, and assignments so an administrator can select the correct relative path and re-enable them. A table constraint rejects invalid nonempty locations; an empty location is allowed only on disabled registrations. Filesystem and symlink confinement are additionally checked at load time. Reruns preserve migrated settings. Do not rerun historical migrations after upgrading.

Apply **`main/1.18.0/build.sql` after `1.17.0` before starting this version**. It adds `query_database.driver_class`, backfilling **`org.postgresql.Driver` for PostgreSQL** and **`com.mysql.cj.jdbc.Driver` for MySQL** based on their JDBC URLs (or recognized JAR names when the URL is unconfigured). Other vendors are disabled until an administrator explicitly supplies the appropriate class. Credentials, database/query IDs, queries, schedules, and assignments are retained; reruns preserve explicit class edits. An empty class is permitted only for disabled registrations. The admin page requires manual JDBC driver class entry without defaults or suggestions. New database forms start blank; editing preserves the saved class, and changing the URL or JAR never replaces it. Deploy API clients with the new `driverClass` field.

The pre-existing Debbie plugin and `db1`/`db2` profiles remain available for your migration workflow; `db3` initializes the optional Research and Development database below, and `db4` initializes Baking. The primary target is now `1.18.0`; Accounting (`db1`), Sales (`db2`), and email target `1.1.0`. Apply only missing migrations in order through these versions; earlier notes describe historical upgrade steps. Use your existing migration workflow or the direct commands above; do not reset recorded migration history. Automatic application SQL initialization is deliberately disabled. `clean.sql` is destructive and only intended for disposable development databases.

The original catalog contains **five Accounting reports and five Sales reports**. Its six additions beyond the first four reports are:

| Database | New reports |
| --- | --- |
| Accounting | Transaction totals by account; Accounts by minimum balance; Transactions by type |
| Sales | VIP client orders; Sales totals by client; Orders in date range |

Apply **`main/1.9.0/build.sql` after `1.8.0`** to add **four R&D reports and seven Baking reports**, bringing a fresh catalog to **21 reports**. The migration runs on the primary catalog only; initialize the corresponding secondary databases separately. It finds database registrations by `config_code` (`rd` and `baking`) and creates missing registrations without assuming numeric IDs. It uses generated report IDs, leaves existing reports and grants unchanged, and skips existing database/title pairs on rerun so SQL and parameter edits are preserved. All eleven reports start **unscheduled**, with no recipients or automatic access grants. Use **User access** to grant them; the existing opt-in `demo` bootstrap also grants all enabled reports on its next run.

| Database | Report | Filters |
| --- | --- | --- |
| R&D | Research project progress | Optional project status |
| R&D | Research goal timelines | Optional exact project code, e.g. `RD-001` |
| R&D | Research task backlog | Required due-through date; optional unfinished task status |
| R&D | Research assignee workload | None; includes researchers without tasks |
| Baking | Bakery operating summary | None; counts and completed-order value without join inflation |
| Baking | Baker order workload | Optional bakery ID; excludes completed/cancelled orders |
| Baking | Baking product catalog | Optional product category; active bakeries/products only |
| Baking | Baking orders by date | Required inclusive UTC dates; optional bakery ID and status |
| Baking | Baking order details | Optional exact order number, e.g. `BO-2026-00001` |
| Baking | Baking product sales | Optional product category; completed orders only |
| Baking | Baking daily revenue | Required inclusive UTC completion dates; completed orders only |

Revenue uses historical order-item prices, not current product prices. Daily revenue uses **completion date**; order searches use **placed date**. End dates include the entire selected UTC day. Research remaining effort is an estimate based on task progress, not weekly utilization. Preview limits are 1,000 rows per new report; normal application download limits still apply.

For production, initialize secondary schemas as a separate schema owner and give the runtime users only `CONNECT`, schema `USAGE`, and table `SELECT`. Do not give report users table ownership, write privileges, or access to unsafe security-definer functions. Keep catalog administration separate from ordinary application users.

### Third secondary database: Research and Development

`src/main/database/research/1.0.0/` contains an optional PostgreSQL sample database, separate from Accounting, Sales, the catalog, and the email queue. Its deterministic, fictional dataset contains **4,080 rows**:

| Table | Rows | Purpose |
| --- | ---: | --- |
| `assignees` | 120 | Researchers, specialties, and weekly capacity |
| `projects` | 60 | R&D initiatives, leads, budgets, dates, and status |
| `goals` | 300 | Five measurable goals per project, each with an owner and deadline |
| `timelines` | 600 | Two ordered, dated phases per goal, each assigned to a researcher |
| `tasks` | 3,000 | Five assigned work items per phase, with dates, priorities, effort, and progress |

The hierarchy is `projects → goals → timelines → tasks`. Each task also references its goal; a composite foreign key prevents linking it to another goal's timeline. Project leads, goal owners, phase owners, and task assignees reference `assignees`. Date-range, status, budget, effort, and progress constraints protect individual records; all seeded child dates fit within their parents. Sample topics include recyclable composites, laboratory robotics, solar storage, sensor data, sustainable biomaterials, and accessible product design. Research assignees are sample business data, not application login accounts.

Provision an **empty `research` database** and a migration-owner role using your normal administrator workflow; these scripts do not create databases or roles. To use Debbie, copy the connection template, fill in your own host and credentials, and build using **only the `db3` database profile**:

```bash
cp src/main/database/research/sandbox.properties.template src/main/database/research/sandbox.properties
# Edit the copied file before running the migration; it is ignored by Git.
mvn -Pdb3 debbie:build
```

Alternatively, set `RESEARCH_DATABASE_URL` to a libpq connection URL for that empty database, supply the owner credentials through `.pgpass` or your secret-management workflow, and initialize it once:

```bash
psql "$RESEARCH_DATABASE_URL" -v ON_ERROR_STOP=1 -1 -f src/main/database/research/1.0.0/build.sql
```

Do not rerun `build.sql` against existing tables. `research/1.0.0/clean.sql` drops these five tables and their data in dependency order and is **only for disposable databases**.

For regression checks against a disposable, freshly initialized research database:

```bash
psql "$TEST_RESEARCH_DATABASE_URL" -v ON_ERROR_STOP=1 -f src/test/database/research.sql
```

This verifies exact per-table counts, date containment, assignments, relationship integrity, identity sequences, and constraint rejection. Test data changes roll back, but sequence values may advance. It is not run automatically against any configured database.

To expose this dataset in the application, create or select the **Research & Development** database registration, regardless of whether the physical database is named `research` or `rd`. Catalog migration `1.9.0` registers the prior code-based record if absent and installs four reports. Configure the registration's URL and credentials in **Databases**, select an enabled JDBC Driver, enable the database, and grant the reports through **User access**. Use a separate read-only runtime role rather than the migration owner. Existing databases and reports are not rewritten.

### Fourth secondary database: Baking

`src/main/database/baking/1.0.0/` contains a PostgreSQL **12+** sample database with **9,810 deterministic, fictional rows**:

| Table | Rows | Purpose |
| --- | ---: | --- |
| `bakeries` | 30 | Bakery branches, locations, and opening dates |
| `bakers` | 180 | Six bakers per bakery, with specialties and hourly rates |
| `baking_products` | 600 | Twenty products per bakery, with lead bakers, prices, weights, and baking times |
| `baking_orders` | 3,000 | One hundred orders per bakery, with customers, assigned bakers, deadlines, and status |
| `baking_order_items` | 6,000 | Two distinct products per order, with quantities, historical prices, and generated line totals |

Products cover bread, pastry, cake, cookies, and breakfast items. Orders span one hundred days in 2026 and all six statuses: `RECEIVED`, `CONFIRMED`, `BAKING`, `READY`, `COMPLETED`, and `CANCELLED`. Composite foreign keys keep product leads, assigned bakers, products, and order items within the same bakery. Checks enforce positive prices, quantities, weights, baking times, and wages, valid deadlines, and completion timestamps. Order totals can be calculated by summing their generated item `line_total` values; historical item prices remain unchanged when product prices change. Bakers and customers are sample business data, not application login accounts.

Provision an **empty `baking` database** and migration-owner role first. These scripts create tables and sample data, not databases or roles. Copy the connection template, edit the copied file with your own connection details, then use **only the `db4` database profile**:

```bash
cp src/main/database/baking/sandbox.properties.template src/main/database/baking/sandbox.properties
# Edit the copied file before migrating; local credentials are ignored by Git.
mvn -Pdb4 debbie:build
```

Alternatively, set `BAKING_DATABASE_URL` to a **libpq** connection URL, supply owner credentials through `.pgpass` or secret storage, and initialize once:

```bash
psql "$BAKING_DATABASE_URL" -v ON_ERROR_STOP=1 -1 -f src/main/database/baking/1.0.0/build.sql
```

Do not rerun initialization against existing tables. `baking/1.0.0/clean.sql` drops all five sample tables in dependency order and is **only for disposable databases**. Verify a freshly initialized disposable database with:

```bash
psql "$TEST_BAKING_DATABASE_URL" -v ON_ERROR_STOP=1 -f src/test/database/baking.sql
```

Regression checks cover exact row counts, distribution, cross-bakery rejection, identities, dates, status, quantities, historical prices, and generated totals. Test data changes roll back; sequence values may advance. They never run automatically against a configured database.

The existing application connection key is `baking`. Override it independently with `BAKING_DB_URL` (a **JDBC** URL), `BAKING_DB_USERNAME`, and `BAKING_DB_PASSWORD`. Catalog migration `1.9.0` registers this code if absent and installs seven reports; grant them through **User access**. Use a separate read-only runtime role; the migration owner needs write/DDL access. Existing catalog migrations and reports are not rewritten.

## Run locally

Backend:

```bash
export JAVA_HOME=/absolute/path/to/jdk-25
export PATH="$JAVA_HOME/bin:$PATH"
export BOOTSTRAP_USERNAME=admin
export BOOTSTRAP_PASSWORD='admin'
mvn spring-boot:run
```

Apply catalog migrations through `1.9.0` to install all sample reports before starting the updated backend. The current bootstrap accepts nonblank passwords of 1–72 characters; the short password above is for isolated local development only. Use a long, unique password (at least 12 characters) outside that environment. Usernames created or changed through **Users** require 6–100 characters. Passwords created or reset through **Users** require at least 6 characters and at most 72 UTF-8 bytes. A newly created bootstrap user named `admin` has `admin=true`; other bootstrap/sample users are non-admin. Existing users' administrator flags are not changed by provisioning. The default bootstrap user, `demo`, receives access to **all saved queries** (currently 21 sample reports), including when the account already exists. A different `BOOTSTRAP_USERNAME`, including `admin`, receives the original four sample reports only on first creation. Three additional development users are also created with the **same configured `BOOTSTRAP_PASSWORD`**, each stored with a separately salted BCrypt hash:

| Username | Accounting queries | Sales queries | R&D queries | Baking queries | Granted reports |
| --- | ---: | ---: | ---: | ---: | --- |
| `demo` | 5 | 5 | 4 | 7 | All saved queries |
| `no-queries` | 0 | 0 | 0 | 0 | None |
| `accounting-user` | 3 | 0 | 0 | 0 | Account balances; Account transactions; Transaction totals by account |
| `sales-user` | 0 | 4 | 0 | 0 | Client directory; Orders by date; VIP client orders; Sales totals by client |

Provisioning does **not** overwrite existing passwords. When `BOOTSTRAP_USERNAME=demo`, each opt-in run adds any missing query grants to `demo` without duplicates; other existing users' grants remain unchanged. Disabled databases and queries remain unavailable through the API even if granted. An existing bootstrap user does not prevent creation of missing sample users. `BOOTSTRAP_USERNAME` must differ from the three sample usernames. With no `BOOTSTRAP_PASSWORD`, no users are created or grants added. Remove this variable after provisioning; there is no built-in universal password. These shared-password accounts are development examples, not production users.

Frontend, in a second terminal:

```bash
cd frontend
npm ci
npm start
```

Open **http://localhost:4200** and sign in with the bootstrap credentials. The development proxy forwards `/api/**` to port 8080. Keep frontend/API on the same origin: Angular sends the CSRF cookie token on POST, PUT, and DELETE requests and the browser retains the HTTP-only login session cookie.

The username field receives focus when the login page appears, including after logout or an expired session.

## Using reports

- Only queries granted through `access` are returned. Disabled users, databases, and queries cannot execute reports.
- Queries are grouped by database in three desktop columns (two on tablets, one on phones).
- Preview / CSV / XLSX are always available for accessible queries. Send email is available for scheduled queries only; there are no independently configurable action permissions. The API enforces the same rules. The `actions` response object is derived metadata: preview/CSV/XLSX are always true and email equals `scheduled`. Legacy action flags in admin requests are ignored; new clients can omit `actions` entirely.
- Query cards expose `public."query".scheduled`, structured `schedule` options, and legacy/generated `cronSchedule`. Structured schedules display a readable summary of all five restrictions. Scheduled queries show **Scheduled**; non-scheduled queries show an orange **Parameters** badge only if they have parameters. Parameterless queries run immediately without a dialog. Queries with parameter definitions open the parameters dialog and wait for **Run**, including when all parameters are optional. Scheduled queries cannot have parameters.
- `parameter.query_scheduled` must be `false`; its composite foreign key to `(public."query".id, public."query".scheduled)` prevents parameters from being assigned to scheduled queries. The application loads parameter definitions only for interactive queries; **Run** validates submitted values before execution.
- Parameter types: `STRING`, `NUMERIC` (BigDecimal), `DATE` (ISO `yyyy-MM-dd`), `DATETIME` (ISO local date/time), and `BOOLEAN` (checkbox). A checkbox always submits `true` or `false`, bound as JDBC `BOOLEAN`; unchecked `false` satisfies a required boolean parameter. The API rejects other boolean strings. Rules support required/optional values, full-match Java regex, maximum length, numeric minimum/maximum, and `YEAR` bounds. YEAR bounds default to 1900–2100. Boolean definitions do not use text/numeric constraints. Empty optional values bind as typed SQL `NULL`; an API client may omit an optional boolean to bind NULL, while the checkbox UI always supplies true/false.
- SQL uses named value parameters such as `:minimum_amount`; these become typed JDBC prepared-statement bindings. Parameters must never represent SQL fragments, table names, column names, or sort expressions. There is no SQL string concatenation or replacement with submitted values.
- SQL is curated by trusted administrators or database-assigned maintainers and must start with `SELECT` or `WITH`. PostgreSQL transactions are enforced read-only. SQL text and connection credentials are never included in the report library's catalog responses.
- Preview defaults to 100 rows per query; all actions are bounded by `app.max-rows` (10,000) and `app.timeout-seconds` (30). Truncation is shown in previews, downloads, and email bodies.
- XLSX uses **FastExcel**; large numbers are stored as text to avoid Excel precision loss. CSV is UTF-8 with BOM, quotes/escapes values, and neutralizes spreadsheet formula prefixes on strings.

### Additional parameter types

The query editor and execution form also support the following types. The run request is a `parameters` object; most types map each **definition name** to a string. `YEAR_MONTH` expands to `<name>_year` and `<name>_month`, while `YEAR_MONTH_RANGE` expands each endpoint into `<name>_from_year`, `<name>_from_month`, `<name>_to_year`, and `<name>_to_month`. Other ranges submit one `from/to` string and expose two SQL bindings, `:name_from` and `:name_to`. Do not create separate definitions for generated names. Every generated placeholder must appear in SQL, and generated names must not collide with another parameter's bindings.

| Type | Input / request value | JDBC binding |
| --- | --- | --- |
| `DATE_RANGE` | Two dates, e.g. `2026-01-01/2026-12-31` | `_from` and `_to`: `DATE` |
| `DATE_TIME_RANGE` | Two local date/times, e.g. `2026-01-01T08:30/2026-01-02T17:00` | `_from` and `_to`: `TIMESTAMP` |
| `YEAR` | Whole year spinner; configurable inclusive bounds default to `1900`–`2100`, e.g. `2026` | `INTEGER` |
| `YEAR_MONTH` | Separate year and month controls, e.g. December 2026 | `_year` and `_month`: `INTEGER` |
| `YEAR_RANGE` | Two years, e.g. `2025/2026` | `_from` and `_to`: `INTEGER` |
| `YEAR_MONTH_RANGE` | Separate From/To years and months | `_from_year`, `_from_month`, `_to_year`, `_to_month`: `INTEGER` |
| `SET_OF_WEEKDAYS` | Monday–Sunday checkboxes, e.g. `1,3,7` (ISO Monday=1, Sunday=7) | List of `INTEGER` values for `IN (:name)` |
| `STRING_SELECT_MANY` | Checkboxes for configured text choices; request value is comma-separated | List of `VARCHAR` values for `IN (:name)` |
| `NUMERIC_SELECT_MANY` | Checkboxes for configured numeric choices; request value is comma-separated | List of `NUMERIC` values for `IN (:name)` |
| `TIME` | Hour/minute dropdowns, e.g. `08:30` | `TIME`, no time zone |
| `TIME_RANGE` | Two dropdown-selected local times, e.g. `08:30/17:00` | `_from` and `_to`: `TIME` |

The API and editor use `TIME` and `TIME_RANGE`. Legacy catalog values `HOUR` and `HOUR_RANGE` are mapped to their renamed types when read; new definitions are stored as `TIME` and `TIME_RANGE`.

Ranges require both endpoints together, with From ≤ To; equal endpoints are valid. Overnight time ranges are not implicit: `23:00/01:00` is rejected. Blank optional ranges bind **both** endpoints to typed SQL NULLs; partial ranges are invalid even when optional. Empty optional weekday sets and multi-selects bind SQL NULL; required sets need at least one selection. Unknown, duplicate, or out-of-range weekday values and unknown or duplicate multi-select choices are rejected. Regex and maximum-length rules apply to the complete serialized value only for parameter types that support them; `YEAR` and `YEAR_MONTH` use built-in validation and do not support either rule. Numeric minimum/maximum rules apply to `NUMERIC`, and whole-year bounds apply to `YEAR` (defaulting to 1900–2100).

SQL determines inclusivity. For a `DATE_RANGE` definition named `period`, a date column can use `report_date between :period_from and :period_to`; timestamp columns may need `< :period_to + interval '1 day'` to include the final date. For `YEAR_MONTH`, compare against `:period_year` and `:period_month`; for `YEAR_MONTH_RANGE`, build the first day of each endpoint month from its integer year/month values, then use an exclusive upper bound at the month after To to include the full final month. A weekday filter can use `extract(isodow from created_at) in (:days)` for a definition named `days`. Lists and endpoints remain prepared-statement values, never SQL text substitutions. Times are local, without a timezone conversion; SQL authors choose the relevant report timezone explicitly.

## Query execution history

Every authorized execution reaching the shared query service creates a record in **`public.query_execution_log`**, including library Preview/CSV/XLSX/Run now, unsaved editor previews, and Quartz firings. Authorization denials and definition checks that never reach execution are not query executions. Parameter-validation failures during execution are recorded as failed attempts.

- `started_at` and nullable `ended_at` are PostgreSQL timestamps with time zone. Database tools can display them in UTC by setting their session time zone.
- `status` starts as **`IN_PROGRESS`**, changes to **`SUCCESSFUL`** after the read-only report transaction commits, or to **`FAILED`** after a caught execution failure. Completed records have an end timestamp; unfinished ones do not.
- `user_id` references the authenticated browser user's `profile.id`. `execution_type` is **`INTERACTIVE`** for all manual actions, even when the report has a schedule. Background firings use **`SCHEDULED`** with NULL `user_id`; no browser user initiates these jobs. User renames do not change the stored ID.
- `query_id`, `query_title`, `database_id`, and `action` identify the report and operation. `database_id` references `"database".id`, not a connection-code snapshot. Unsaved editor previews have a NULL query ID. Titles remain snapshots; removing a referenced query, database, or user sets its corresponding log reference to NULL instead of deleting history.
- `error_type` stores only the Java exception class for failed executions. SQL text, parameter values, result rows, connection credentials, and raw exception messages are not copied into the log.

The initial insert commits in its own writable **primary-catalog transaction before** validation or secondary-database access. Completion updates also use independent transactions, so query rollback cannot erase history. If the application stops or an execution never returns, its committed row remains `IN_PROGRESS` with no end timestamp, including after restart. Such records mean **no final outcome was recorded**, not necessarily that the query is still active. If completion logging is unavailable, the application logs an operational error and leaves the existing row unchanged rather than retrying the query or hiding its original failure. If the initial log cannot be committed, execution does not start.

History describes **SQL execution**, not subsequent export rendering, email queue submission, or email delivery: these operations can fail after a query has successfully committed. There is no public execution-history API or UI; inspect the table using authorized database tooling. Grant the runtime catalog role SELECT/INSERT and identity-sequence access on `query_execution_log`, plus UPDATE on `status`, `ended_at`, and `error_type`; do not grant DELETE. Apply an appropriate retention policy through a separate database administrator role.

Backend tests verify independent catalog commits, SQL success/failure and rollback ordering, actor/origin attribution, draft previews, unfinished execution records, and logging outages using mocked JDBC. For the historical log-creation checks, use a **disposable PostgreSQL catalog at `1.13.0` or `1.14.0` only** and run `psql "$TEST_DATABASE_URL" -v ON_ERROR_STOP=1 -f src/test/database/query-execution-log.sql`. For the new references upgrade, use a disposable catalog at **`1.14.0` only** and run `psql "$TEST_DATABASE_URL" -v ON_ERROR_STOP=1 -f src/test/database/query-execution-log-references-migration.sql`. It checks backfills, scheduled/unmatched actors, foreign-key rejection, reference deletion/renaming, preserved outcomes, all catalog foreign-key indexes, and rerun safety. Changes roll back; sequence values may advance. These checks never run automatically against any configured application database.

After migrating each disposable catalog or secondary database, run `psql "$TEST_DATABASE_URL" -v ON_ERROR_STOP=1 -f src/test/database/foreign-key-indexes.sql` against each one. This read-only check rejects any foreign key in `public` without a valid, non-partial B-tree index whose leading columns cover the entire reference; primary-key and unique indexes count.

## Administrator and maintainer screens

Administrators (`profile.admin=true`) see **Query Library**, **User access**, **Manage queries**, **Users & Roles**, and the other administrator management screens. The administrator **Users & Roles** view contains account management and role controls; the account selected in its **Accounts** section is shared with the **Roles** section. Maintainers (`profile.maintainer=true`) select one assigned enabled team as their active context. A single available team is selected automatically; multiple-team maintainers must choose before the main menu is shown and may switch in-session. **Users & Roles**, **Databases**, **Team summary**, and query-management views are scoped to that active team. They may grant/revoke team-scoped roles for existing accounts and create/edit/enable/disable database registrations in that team. They cannot change account identity or status, manage other teams, define teams or roles, administer JDBC drivers, move a database outside their scope, or grant/revoke global `ADMIN` roles. Ordinary users see only their report library. Neither administrator nor maintainer status bypasses per-user report execution grants. Administrators can do everything maintainers can do, across every registered database and team. To provision the first administrator, a trusted database operator can run:

```sql
update public.profile set admin = true, maintainer = false where username = 'your-admin-username';
```

Sign in again after a role change. Each authenticated session carries the account ID and security version, checked against the database on every subsequent request. Changing username, password, role, or enabled status invalidates old sessions, including after re-enabling a disabled account. Renaming an account and reusing its old username cannot transfer an existing session to the new account. Database scope is also checked live on every query-management operation. There is no public registration endpoint.

- **Users — create/edit (administrators only):** select **New user** or an existing account, enter a username, choose **User**, **Maintainer**, or **Administrator**, and set/reset a password. Leaving the edit password empty keeps the existing password. New accounts start enabled. Usernames accept 1–100 letters, digits, dots, underscores, `@`, or hyphens, starting with a letter or digit. Duplicate usernames are rejected. Accounts are retained rather than deleted, preserving their IDs, query grants, and history. Administrators cannot remove their own administrator role or disable their own account, preventing loss of the last active administrator through the API. Updating your own username/password returns you to login.
- **Team scope:** active `TEAM MAINTAINER` grants define the teams a maintainer may select. `GET /api/maintainer/summary/teams` lists enabled team options before selection; after selection, the frontend sends the ID in `X-Active-Team` on API requests. Each scoped request validates that the header is a positive ID for an enabled team with a live maintainer grant for the caller. Missing selection returns `428`, malformed selection returns `400`, and a team not assigned to the caller returns `403`. Database, role-grant, summary, query-management, query-library, preview, and execution paths apply the active team server-side. Maintainers can grant/revoke only non-global roles in that team and can create/edit/status-change only databases in that team; database creation takes its team from the validated active-team context, not a client-provided `teamId`. Administrators do not need an active-team header and retain global scope.
- **Users — status/history:** **Disable user** / **Enable user** saves immediately, independently of unsaved form edits. Disabling prevents login and use of old sessions while retaining query grants. **Active / inactive history** shows each interval's start, end (or **Present**), actor username, and event type in UTC. Creation records the initial state; repeating the same status does not add a transition. Migration baselines are explicitly marked, and earlier history remains unknown. Triggers also capture direct database changes, labeling an unset actor as system/database operator. The application supplies the actor transaction-locally, so failed/rolled-back changes do not leave audit events. There are no API operations for altering or deleting audit events.
- **Databases:** administrators manage all registrations; maintainers manage only registrations belonging to their assigned teams. Add a title, JDBC URL, username, password, and select an enabled JDBC driver. New registrations start disabled. Select a registration to edit its connection details or clone it as a new registration; an empty edit password keeps the existing value, while **Clear the saved password** explicitly sets an empty password. Passwords are never returned by the API. Maintainers cannot transfer a registration to an unassigned team; team and driver catalogs are independently scoped/controlled, and JDBC driver definitions remain administrator-managed. **Enable database** loads and validates the driver against the saved URL and checks the connection before activation. **Disable database** blocks new interactive requests, downloads, manual email runs, editor previews, and scheduled executions, including stale metadata or cached DataSource handles. Already-running work may finish. Queries, schedules and assignments remain intact and become eligible again on enable; scheduled catalogs refresh at most every 60 seconds and recheck status on each fire. Status actions do not save unsaved form edits.
- **JDBC Drivers (administrators only):** define a database engine, installed JAR path relative to `lib`, and JDBC driver class. New definitions start disabled. A definition must load successfully as a JDBC `Driver` before it can be enabled; it cannot be changed or disabled while enabled databases use it. Clone an existing definition to create a separate disabled copy.
- **User access:** select an existing user and check or uncheck individual queries. Each change is saved immediately; unrelated grants remain unchanged. Maintainers see and can change only grants in their assigned databases; they can grant those reports to any existing account. Only queries whose own status and database are enabled can be added; the API rejects attempts to add disabled reports even if the screen is stale. The screen still lists disabled queries so existing legacy grants can be removed. The regular catalog and execution endpoints continue to enforce current grants on every request.
- **Manage queries — create:** choose **New query**, select an enabled catalog database, enter a title, description, and trusted SELECT/WITH SQL, configure a preview row limit, and optionally configure email/scheduling. Preview and both downloads are always available; there are no action permission switches. Add/remove parameters in display order, selecting name, label, type, required flag, regex/length rules, and numeric bounds where applicable. Every named placeholder must have exactly one definition; positional placeholders, duplicates, malformed rules, and parameters on scheduled queries are rejected. Saving creates the query and all parameters in one transaction without executing the SQL. Use **User access** afterward to grant it, including to the administrator if desired.
- **Manage queries — edit:** select an existing query to load its SQL, settings, and ordered parameter definitions. Edit any definition fields, add/remove/change parameters, and select **Save changes**. The query keeps its ID, current enabled status, and existing user grants. Replacing parameters and updating the query are atomic, including when switching between scheduled and non-scheduled modes. **Reload query** discards unsaved edits and refreshes the assignment count.
- **Manage queries — status:** **Disable query** is available only when the query is not assigned to any user. “In use” means at least one `access` row, including assignments to disabled users; remove all assignments before disabling. Disabled queries can be reenabled using **Enable query**. Status changes save immediately without saving unsaved definition edits. Assignment and status changes lock the same catalog rows, so concurrent requests cannot assign a disabled query or disable a newly assigned query. Disabling also makes the query ineligible for subsequent scheduled executions under the existing scheduler checks. Development bootstrap grants likewise skip disabled queries/databases.
- New scheduled queries with configured recipients can begin background execution at the next scheduler refresh. Scheduled queries imply email; choose **CSV** or **XLSX** as the attachment type (default **XLSX**). This setting does not restrict manual downloads. Checking **Scheduled query** immediately displays the required schedule controls, with a default of daily at 08:00. There is no separate Email automation field. A scheduled query cannot be saved without a valid schedule. Existing cron schedules are displayed read-only and preserved automatically until explicitly replaced.

`/api/admin/**` is an authenticated route namespace, not an authorization grant; each controller performs live role and scope checks. `GET/POST /api/admin/users`, `PUT /api/admin/users/{id}`, `PUT /api/admin/users/{id}/enabled`, and `GET /api/admin/users/{id}/history` remain administrator-only. `/api/admin/databases` list/create/update/status and `/api/admin/databases/drivers` allow administrators or maintainers, with the latter returning only enabled driver definitions; database mutations validate the current database/team and submitted team against the caller's active team grants. `/api/admin/grants` returns a maintainer-filtered catalog, while grant/revoke operations permit only team-scoped non-`ADMIN` roles in the caller's assigned teams. Exact username lookup is only for selecting an existing account; account creation and lifecycle changes remain administrator-only. Team definitions, JDBC-driver administration, and global `ADMIN` grants remain administrator-only. The team role type is `TEAM MAINTAINER`; login authorities and `/api/auth/me` capability flags use `MAINTAINER` and `maintainer`. The separate user status endpoint takes `{ "enabled": true|false }`. Query-assignment routes under `/api/admin/roles/{roleId}/queries` remain available to scoped maintainers. All writes require CSRF protection. Maintainers' catalogs and query details are team/database-scoped; query details expose SQL/parameters for editing, never connection credentials, and database responses never expose saved passwords.

The primary catalog connection needs SELECT/row-lock privileges for metadata and `public.profile`, SELECT on `public.color`, SELECT/INSERT/UPDATE/sequence access for `public."database"`, INSERT/UPDATE/sequence access for `public.profile` and `public."query"`, INSERT/DELETE/sequence access for `public.parameter`, INSERT/DELETE for `public.access` and `public.maintainer_database`, and SELECT/INSERT/sequence access for `public.user_status_history` (the trigger writes history using the current database role). Do not grant the runtime role UPDATE/DELETE on user-status history. Execution-log privileges are described above. Report connections remain read-only. Reserve administrator and maintainer roles for trusted SQL authors. Apply catalog migrations through `1.18.0` before using this version.

## Scheduled query emails (Quartz)

The admin screen no longer requires cron syntax. Choose **Scheduled query**, enter recipients, choose the **Email attachment type** (`CSV` or `XLSX`), and adjust the schedule controls shown directly below it. There is no separate Send email switch or Email automation selector. Each of **day of the month (1–31)**, **hour (00–23)**, **minute**, **weekday (Monday first)**, and **month (January–December)** supports every value or a checkbox selection of one or more values. The minute checkboxes offer only **00, 05, 10, …, 55**. Day-of-month checkboxes use three columns, hours and minutes four, and weekdays/months one. Hours and minutes additionally support **every N** (1–24 hours or 1–60 minutes); these interval rules are unchanged. Range controls are no longer offered; representable existing ranges load as equivalent checkbox selections. Existing minute selections or ranges containing values outside five-minute increments require an explicit replacement selection before saving; the editor does not silently round or discard part of a schedule. The initial schedule is daily at 08:00, is included automatically when saving a scheduled query, and can be adjusted before saving.

Day-of-month, month, hour, and minute selections fill down each column before continuing in the next column; the column counts are unchanged. An English **Schedule summary** appears immediately after the schedule definition in a larger blue callout and updates as selections change. It includes the combined day-of-month and weekday restrictions and uses 24-hour time in the server's default time zone. Existing read-only cron definitions use the same highlighted summary. Incomplete or invalid editor selections show a completion prompt instead of a misleading description.

The **Day of the month rule** also offers **Last day of the month**. This uses the final calendar day (28, 29, 30, or 31, including leap-year February), not the last business day. Month and weekday restrictions still apply; a month is skipped if its final day does not match the selected weekdays. The API represents this as `dayOfMonth.mode = "LAST_DAY"` and generates Quartz `L` in the day-of-month cron field. Other fields reject `LAST_DAY`.

Every N is aligned to the calendar field, starting at zero: every 3 hours means 00:00, 03:00, …, 21:00 when minute is 00; every 20 minutes means :00, :20, :40 within the selected hours. Intervals reset each day/hour; they are not elapsed timers from the save time. All five restrictions apply together, including **both** day-of-month and weekday. Impossible dates (such as February 31) have no firing. Seconds are always zero. All Quartz schedules use the server process's default time zone; configure the host or Java runtime time zone and account for daylight-saving changes as needed.

The API stores the `schedule` object in `public."query".schedule_options` (JSONB). Each of `dayOfMonth`, `hour`, `minute`, `weekday`, and `month` contains `mode` (`ALL`, `VALUES`, `EVERY`, or day-of-month-only `LAST_DAY`) and, as applicable, `values` (integer array) or `every`. The API and scheduler continue to support legacy `RANGE` definitions with inclusive `from`/`to` bounds; the editor converts these to `VALUES` without changing the saved configuration until Save changes is selected. Weekday numbers are ISO: Monday=1 through Sunday=7. Both browser and API validate bounds, nonempty selections, and supported intervals. Quartz uses generated cron plus a time-zone-aware weekday calendar to implement the intersection. `cron_schedule` contains generated cron for compatibility, but **does not alone express the weekday filter**; `schedule_options` is authoritative when present.

Existing `cron_schedule` values remain supported with their original Quartz six-field syntax (optional seventh year field); five-field Unix cron is not accepted. The editor displays them read-only and preserves them unchanged automatically. **Replace schedule** opens the standard schedule controls; the replacement takes effect only after saving. Turning off **Scheduled query** clears the schedule when saved. Migration `1.10.0` supplies daily 08:00 only where an already-scheduled query has no structured options and no nonblank cron; it does not overwrite existing invalid definitions, which still require an administrator correction.

After applying all migrations through `1.8.0`, a trusted catalog administrator can also opt in a parameterless query with legacy cron, for example:

```sql
update public."query"
set scheduled = true, schedule_options = null, cron_schedule = '0 0 8 * * ?',
	attachment_type = 'CSV', email_to = 'reports@your-company.example'
where id = 101;
```

Replace the example recipient before use. To stop automation, turn off **Scheduled query** in the editor (which clears automation and returns the query to interactive mode), or disable an unassigned query while retaining its schedule. Scheduling requires an enabled query and database, `scheduled=true`, a nonblank recipient, valid schedule options or legacy cron, and no parameter definitions. Missing/invalid schedules already present in the catalog are skipped without preventing other jobs from running. Creating or editing a scheduled query through the API requires recipients and a valid `cron_schedule`, generated from structured schedule options when supplied; null, blank, or malformed cron is rejected. There is no **Off / paused** option for scheduled queries.

The scheduler refreshes catalog definitions on startup and every **60 seconds**, updating and removing triggers when configuration changes. Every firing rechecks current eligibility and the complete schedule before executing; disabling a query or database or changing weekdays blocks stale triggers even before refresh. These are administrator-configured background jobs, independent of browser sessions and per-user `access` assignments. They use the existing bounded, read-only query execution and queue the current configured CSV/XLSX attachment using the same email service as manual actions. Messages are **queued**, not delivered through SMTP.

Only one execution of a given query runs at a time. Firings missed while the app is stopped are not replayed. Quartz cron misfires (at least 60 seconds late by default) use the skip policy; shorter delays may still execute when a worker becomes available. Failures are logged without immediate retries that might duplicate a committed email. Quartz uses an in-memory job store rebuilt from the catalog on startup and shuts down with the application. Scheduling is always active while the application is running. **Run only one active application instance**: this configuration is not clustered and multiple active instances would queue duplicate emails. To prevent future scheduled runs, disable Scheduled query on affected reports or disable their source databases. No additional Quartz database tables are needed.

## Email queue

Email actions **save messages for later delivery**, rather than sending them through SMTP. Recipients, subjects, and `attachment_type` are configured on `public."query"`, not supplied by report users. The admin API exposes `attachmentType` (`CSV` or `XLSX`); omitted values default to `XLSX`, and unsupported formats are rejected. `actions.email` remains derived response metadata and is never an independent permission. Change the sample `accounting@example.com` / `sales@example.com` addresses before use. Each queued email contains the selected CSV/XLSX result and notes truncation. CSV uses the same BOM, escaping, and spreadsheet-formula protection as CSV downloads.

**Manage queries** provides **Email recipients**, optional **CC**, and an optional **Email body**. Recipients and CC must be comma-separated lists of plain email addresses, with at most **200 characters per list**. Spaces around addresses are removed when saved; empty entries, trailing commas, display names, semicolon separators, and header/control characters are rejected. Scheduled queries require at least one recipient; CC can be empty. Validation runs in the editor, on create/update, and again before queueing. The admin API fields are `emailTo`, `emailCc`, and `emailBody`, stored in the existing `public."query".email_to`, `email_cc`, and `email_body` columns; no schema migration is required. The body accepts up to **1,000 characters of plain text**, including line breaks, and is followed by the generated report summary and any truncation warning. Omitted or blank bodies retain the existing generated message. These settings apply to both manual and scheduled email actions.

The separate writable connection uses `app.email-database`. Override its configuration externally, for example:

```bash
export EMAIL_DB_URL=jdbc:postgresql://192.168.56.200:5418/email
export EMAIL_DB_USERNAME=emailuser1
export EMAIL_DB_PASSWORD='your-email-database-secret'
export EMAIL_FROM=reports@example.com
```

The existing `email.public.email` and `email.public.attachment` tables are used unchanged. For a fresh email database only, initialize them once:

```bash
PGPASSWORD=emailpass1 psql -h 192.168.56.200 -p 5418 -U emailuser1 -d email -v ON_ERROR_STOP=1 -1 -f src/main/database/email/1.0.0/build.sql
PGPASSWORD=emailpass1 psql -h 192.168.56.200 -p 5418 -U emailuser1 -d email -v ON_ERROR_STOP=1 -1 -f src/main/database/email/1.1.0/build.sql
```

Do **not** rerun initialization on the supplied server: its email tables already exist. Apply only the new `email/1.1.0/build.sql` index migration there. The `email` Maven profile remains available for the existing Debbie migration workflow. No application-startup DDL or destructive cleanup is performed.

Each submission inserts `from_email`, `subject`, the normalized `to_list` and `cc_list` (empty when CC is omitted), the composed `body`, and status **`SUBMITTED`**, plus the selected attachment's matching `.csv`/`.xlsx` name and binary content. Both inserts commit in one transaction; an attachment failure rolls back the message. The endpoint returns `emailId`, a queued confirmation, and the truncation flag only after commit. Sender, each recipient list, and subject are limited to 200 characters by the existing schema; header line breaks and invalid or empty address entries are rejected before queueing.

An external delivery worker can process `SUBMITTED` messages and update their status to `SENT` or `FAILED`; implementing that worker is outside this application. The application never sends SMTP messages or marks queued messages as sent. Queue database failures return a safe service-unavailable response. In production, grant the queue connection only the necessary schema usage, table insert, identity-sequence, and returned-ID read permissions; do not use the read-only secondary report connections for queue writes.

## Adding databases, reports, and users

1. Sign in as an administrator and use **JDBC Drivers** to define and enable a driver for an installed JAR. Then use **Databases → New database**, enter a title, JDBC URL, database username/password, and select the enabled driver. New database registrations start disabled. To configure an existing registration, select it rather than creating a duplicate; use **Clone as new database** when a separate registration is intended.
2. Install the JDBC JAR under **`lib` in the backend process's working directory**, or any of its subfolders. Store **only the relative path** in `driver_location`: for example, `postgresql-42.7.15.jar` resolves to `./lib/postgresql-42.7.15.jar`, while `postgres/postgresql.jar` resolves to `./lib/postgres/postgresql.jar`. Do not include `lib/`, an absolute path, or a classpath reference. Empty segments, `.` / `..` segments, URI schemes, and symlinks resolving outside `lib` are rejected. Set **`driver_class` to `org.postgresql.Driver` for PostgreSQL or `com.mysql.cj.jdbc.Driver` for MySQL**; other vendors require their own `java.sql.Driver` implementation. The loader initializes that exact class from the installed JAR, never substitutes a bundled driver, and verifies that it accepts the JDBC URL. A JDBC service declaration is not required. Vendor JAR indexes (including MySQL Connector/J's `META-INF/INDEX.LIST`) are supported; both index references and manifest dependencies are checked to remain within `lib`, with remote/outside references rejected. Only trusted, operator-installed, read-only JARs are appropriate: JDBC drivers execute code with application privileges. Save the connection and **Enable database**. Active drivers are loaded at startup and on enable; disabled registrations do not load drivers. A synchronized registry shares a loader per canonical JAR path (including safe internal symlinks) and reuses instances of each configured class; different databases retain separate connection pools. Replacing a loaded JAR requires a restart. Connection checkout always rechecks the table, and changes to connection settings or the configured class replace the pool. Deploy the external `lib` folder with the application and set its working directory explicitly; the executable JAR does not embed or copy this folder. The PostgreSQL dependency bundled for the primary catalog/email queue remains independent of secondary drivers.
3. Use the admin **New query** screen (or insert rows directly into `public."query"`), selecting the database, trusted SQL, preview limit, and optional email configuration. Preview, CSV and XLSX are always allowed for users granted access. Set `scheduled=true` only for parameterless queries; configure schedule options, attachment type, and real recipients to enable background execution.
4. For non-scheduled queries, define each named placeholder in the screen's parameter editor (or `parameter` with `query_scheduled=false`), selecting its type and validation rules. Labels and `position` control the form. Use simple, reviewed Java regex patterns to avoid expensive backtracking. Scheduled SQL must not contain user-supplied named placeholders.
5. Use **Users & Roles** as an administrator to create accounts and assign application roles and maintainer databases. Grant reports through **User access** or explicit `(user_id, query_id)` pairs in `access`. Query creation is available to administrators and database-assigned maintainers; there is no public registration endpoint. For operator-managed provisioning, store BCrypt hashes using Spring's `BCryptPasswordEncoder`, leaving both `admin=false` and `maintainer=false` for ordinary users.

The JDBC Drivers page lists readable `.jar` files recursively under `lib`, sorted by relative path (without a `lib/` prefix), without loading driver code. Directory symlinks are not traversed, and JAR symlinks escaping `lib` are excluded. Use **Refresh JDBC drivers** after installing or removing JARs. If no JARs are available, install one before saving a driver. A saved path that is no longer available remains visible as **unavailable** rather than being silently replaced; select an installed JAR or restore the missing file and refresh before saving. The Databases page offers only enabled JDBC Driver definitions.

`GET/POST /api/admin/databases`, `GET /api/admin/databases/drivers`, `PUT /api/admin/databases/{id}`, and `PUT /api/admin/databases/{id}/enabled` are administrator-only, enforced against the current catalog role as well as the security filter chain. Database definitions contain `title`, `url`, `username`, `password`, and `jdbcDriverId`; password values are never returned, and a null/omitted edit password preserves the saved value. New databases are disabled by default and use their database ID as the connection identity. JDBC Driver management is available at `/api/admin/jdbc-drivers`, with enabled definitions at `/enabled` and installed relative JAR locations at `/locations`. Driver definitions contain `databaseEngine`, `driverLocation`, and `driverClass`; new definitions are disabled until the configured class loads successfully as a JDBC `Driver`. Writes require CSRF. The status body is `{ "enabled": true|false }`. Maintainer catalogs still expose only database IDs, titles and status, never connection settings.

Connection passwords must remain recoverable to connect to the target database; they are stored as catalog values, not hashes. Protect catalog access and backups, use appropriate encryption at rest and TLS in transit, and restrict credentials to read-only report roles. Keep passwords out of JDBC URLs and application logs. PostgreSQL retains server-enforced read-only transactions and statement timeouts; other drivers use JDBC read-only and query-timeout facilities and must support the required JDBC features. Always enforce read-only permissions at the target database too.

## Verify and deploy

To check driver-class migration `1.18.0`, use a **disposable catalog at `1.17.0` only** and run `psql "$TEST_DATABASE_URL" -v ON_ERROR_STOP=1 -f src/test/database/driver-class-migration.sql` from the repository root. It checks PostgreSQL/MySQL backfills, disabled and unknown registrations, class validation, catalog preservation, and rerun safety. Changes roll back; sequence values may advance. It never runs against the configured application database automatically. Backend tests also exercise explicit classes without service declarations, multiple classes sharing one JAR loader, safe indexed JARs, escaping index references, and the operator-installed MySQL JAR when available, without opening network connections.

Database connection tests cover administrator/CSRF checks, secret-free responses, password retention, enable/disable, post-commit pool eviction, stale DataSource handles, all interactive actions and scheduled execution, and shared local-JAR drivers. Driver tests cover nested relative paths, concurrent reuse, classpath isolation, traversal/symlink escapes, and manifest dependency confinement. To check the original connection schema upgrade, use a **disposable catalog at `1.15.0` only** and run `psql "$TEST_DATABASE_URL" -v ON_ERROR_STOP=1 -f src/test/database/database-connections-migration.sql` from the repository root. It applies historical `1.16.0` twice and verifies safe legacy disabling, preservation of queries/accounts/assignments, activation constraints, password whitespace, and rerun safety. To check the current lib-relative upgrade, use a **disposable catalog at `1.16.0` only** and run `psql "$TEST_DATABASE_URL" -v ON_ERROR_STOP=1 -f src/test/database/lib-driver-locations-migration.sql`; it applies `1.17.0` twice and checks conversion, constraints, catalog preservation, and rerun safety. Both scripts roll back changes; sequence values may advance. Neither runs against the configured application database automatically.

```bash
mvn clean verify
cd frontend
npm ci
npm test
npm run build
```

Backend tests use mocked JDBC connections and require no external databases. They check sample-user grants, BCrypt passwords, preservation of existing accounts, type/rule validation, boolean bindings, bound injection-like strings, read-only execution, authorization, CSV escaping, and valid FastExcel output. HTTP tests exercise the security filter chain, CSRF, session login/logout and version invalidation, admin-only user operations, password reset/retention, maintainer scope/revocation, audit interval responses, individual query grants, safe catalog responses, query validation, and rollback on parameter-insert failure. Frontend tests cover login focus, role-aware navigation, user editing and status history, maintainer database assignments, query grant changes/failures, query/parameter editing, and existing report behavior. Database trigger execution itself requires PostgreSQL; mocked-JDBC tests do not validate DDL.

For database-level audit regression checks, apply migrations through `1.8.0` or later to a **disposable PostgreSQL database**, then run `psql "$TEST_DATABASE_URL" -v ON_ERROR_STOP=1 -f src/test/database/user-management.sql` from the repository root. This checks creation, enable/disable transitions, no-op updates, actor attribution, active/inactive intervals, security versions, and rollback consistency. To check the role-rename upgrade and rerun safety, use a separate disposable catalog at `1.7.0` and run `psql "$TEST_DATABASE_URL" -v ON_ERROR_STOP=1 -f src/test/database/maintainer-migration.sql`. To check the report-library upgrade, use a disposable catalog at **`1.8.0` only** and run `psql "$TEST_DATABASE_URL" -v ON_ERROR_STOP=1 -f src/test/database/report-library.sql`; it applies `1.9.0` twice and checks report metadata, parameter counts, rerun safety, and preservation of settings, administrator edits, users, grants, scope, and history. These scripts roll back their changes; sequence values may advance. They never run automatically against the configured application database.

To check the missing-schedule upgrade, use a disposable catalog at **`1.9.0` only** and run `psql "$TEST_DATABASE_URL" -v ON_ERROR_STOP=1 -f src/test/database/schedule-migration.sql`. It applies `1.10.0` twice and checks NULL/empty/whitespace schedules, custom and disabled scheduled queries, preservation of existing structured/legacy schedules and unscheduled queries, administrator edits, unrelated catalog data, and rerun safety. All changes roll back; sequence values may advance. No application jobs or emails are executed by this test.

To check the parameter-types upgrade, use a disposable catalog at **`1.10.0`** and run `psql "$TEST_DATABASE_URL" -v ON_ERROR_STOP=1 -f src/test/database/parameter-types-migration.sql`. It applies `1.11.0` twice, verifies data preservation and acceptance of all nine new types, and checks rejection of unsupported types. Changes roll back; sequence values may advance. Backend and frontend unit tests also cover new input controls, value parsing, SQL bindings, invalid ranges, weekday selection, and editor round-trips.

To check the multi-select parameter upgrade, use a disposable catalog at **`1.19.0`** and run `psql "$TEST_DATABASE_URL" -v ON_ERROR_STOP=1 -f src/test/database/multi-select-parameter-migration.sql`. It applies `1.20.0` twice, verifies preservation and acceptance of both new types, and checks the updated type and required-choice constraints. Changes roll back; sequence values may advance. Backend and frontend tests cover checkbox selection, choice validation, and typed `IN (:name)` bindings.

The frontend lockfile pins tested dependencies. Build-tool transitive dependency overrides keep patched versions while staying on Angular 21; `npm audit` checks both runtime and build dependencies. Re-test these overrides when updating Angular.

Run the backend with `java -jar target/2020-1.0.0-SNAPSHOT.jar`. Serve `frontend/dist/twenty-twenty/browser/` with a web server, routing `/api/**` to the backend on the **same origin**. Use HTTPS and set `SESSION_COOKIE_SECURE=true`; configure trusted forwarded headers if TLS terminates at a proxy. Add login rate-limiting at the gateway, an appropriate Content Security Policy, and production monitoring. Do not expose the backend or development server directly to untrusted networks. Keep deployment credentials and catalog write access restricted.

# Build a Single Spring Boot App

Run:

- `./build.sh`
- `./build.sh --skip-tests`

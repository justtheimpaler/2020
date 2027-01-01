# 20/20 Installation and Preparation Manual

## 1. Scope and installation sequence

This manual is for the person deploying and preparing **an already-built application**. It covers a Linux installation of the executable Spring Boot JAR with its embedded Angular frontend. **Do not compile the application or run Maven, npm, or an Angular development server on the installation host.** Java 25 is required; build tools are not.

The browser procedures are in the [User Manual](USER_MANUAL.md). Application role **Administrator** is different from the operating-system/database operator responsible for this installation.

Follow this order:

1. Obtain and verify the release JAR, matching SQL migrations, and approved JDBC drivers.
2. Prepare the service account, directories, databases, and network access.
3. Initialize or upgrade the catalog and email queue with all application instances stopped.
4. Review migrated database registrations and install runtime permissions.
5. Configure and start privately; scheduling starts automatically, so review eligible reports and recipients before the first startup.
6. Provision the first administrator and remove development/bootstrap access.
7. Configure report databases, maintainers, queries, users, and grants.
8. Verify HTTPS, each role, reports, and email queue/delivery.
9. Keep only one application instance active (the scheduler is not clustered), then hand over the service.

## 2. Required inputs and prerequisites

### Release materials

Obtain these from the release provider; they are separate deployment inputs:

| Material | Purpose |
| --- | --- |
| Executable JAR, currently `2020-1.0.0-SNAPSHOT.jar` | Backend and embedded production frontend |
| Matching `src/main/database/` scripts | Catalog migrations and optional sample/queue initialization; not automatically executed by the JAR |
| Approved secondary JDBC JARs and their required local dependencies | Report database drivers; deployed externally under `lib` |
| Release checksum/provenance and these manuals | Verify the artifact and prepare an auditable installation |

Do not deploy `*.jar.original`; it is not the repackaged executable. A backend-only JAR may lack the frontend: request the complete deployable artifact rather than building it on the installation host.

### Host and infrastructure

- A supported **Java 25 runtime** compatible with the supplied artifact. Verify `java -version`; explicitly configure the service's Java executable. The examples use `/usr/lib/jvm/java-25/bin/java`; replace it with the installed absolute path.
- A non-root service account and sufficient memory, CPU, temporary space, and database connection capacity for the expected workloads. No fixed sizing minimum is defined by this application; measure representative exports before production use.
- A primary **PostgreSQL** catalog database and a separate PostgreSQL email-queue database, with migration-owner and runtime credentials. Secondary report databases can use other vendors with compatible JDBC features and approved drivers.
- PostgreSQL client tools (`psql`, and backup/restore tools) on an authorized administration host. A current supported PostgreSQL release is recommended; the optional Baking scripts require PostgreSQL 12+ features.
- A reverse proxy/gateway, production DNS name, and trusted TLS certificate. A modern supported browser must be able to retain cookies and download files.
- An **external email delivery worker** if actual delivery is required. 20/20 queues messages; it has no SMTP sender or delivery worker.
- Approved secret storage, backups, monitoring, and an operational owner.

Permit outbound connections from the application host to the catalog, email queue, and configured report databases. Permit browsers to reach only the HTTPS gateway. Bind the backend to loopback for a local proxy, or restrict it to the trusted proxy's private network. Do not expose database ports or the backend directly to untrusted users.

## 3. Filesystem and service identity

The following layout is an example; consistently substitute local paths:

```text
/opt/twenty-twenty/
  application.jar                 # supplied executable JAR, renamed for stable service configuration
  lib/
    postgresql-42.7.15.jar         # example approved secondary driver
    mysql/mysql-connector.jar     # optional example
  database/
    main/<version>/build.sql
    email/<version>/build.sql
    accounting/<version>/build.sql
    sales/<version>/build.sql
    research/1.0.0/build.sql
    baking/1.0.0/build.sql
/etc/twenty-twenty/
  runtime.env                     # root-readable configuration/secrets
  bootstrap.env                   # temporary first-start secret only
```

Copy the supplied contents of `src/main/database/` to the example `database/` location if using the commands below. The application does not read that directory at runtime; it is for the database operator.

Create a system service account such as `twenty-twenty` without interactive login. Make the application, `lib`, and configuration directories operator-owned, not writable by the service account. Give the service read/traverse access to the JAR and driver files; protect configuration files, for example with owner `root` and mode `0600` when systemd loads them. Use the organization's service-account and secret-management procedure.

Verify the provider's checksum and provenance before copying the artifact. If `unzip` is available, this non-executing inspection should show both entries:

```bash
unzip -l /opt/twenty-twenty/application.jar | grep -E 'BOOT-INF/classes/static/index.html|org/springframework/boot/loader/launch/JarLauncher.class'
```

The **process working directory must be `/opt/twenty-twenty`** in this layout. Secondary drivers resolve against `./lib`, not against the directory containing the JAR. Moving the JAR alone does not move its drivers.

## 4. Prepare the databases

### 4.1 Separate the three connection purposes

| Connection | Stored/configured in | Required behavior |
| --- | --- | --- |
| Primary catalog | `PRIMARY_DB_*` settings | Writable metadata, accounts, grants, and execution history in the `public` schema |
| Email queue | `EMAIL_DB_*` settings | Inserts into `public.email` and `public.attachment` in the email database |
| Each report database | `public."database"`, through **Databases** | Read-only reporting using an external JDBC driver |

These database logins are **not application login accounts**. Provision the databases and roles with normal DBA tooling; the supplied scripts do not create databases or roles. Physical database names are site-specific. Use a separate owner/migration role for DDL and runtime roles without ownership, superuser, or unnecessary write privileges.

Use TLS and authenticated database connections according to site policy. Supply administrative passwords through approved secrets or a protected `.pgpass` file (mode `0600`), not command-line arguments, source files, or shell history. In the commands below, owner URLs are **libpq URLs**, for example `postgresql://catalog_owner@db.example.org:5432/data?sslmode=verify-full`; runtime configuration uses **JDBC URLs**, not libpq URLs.

### 4.2 Initialize a new catalog or upgrade an existing one

**Before changing any existing database:** back it up, confirm restore capability, export protected connection configuration if needed, and record the current migration level. Stop **all application instances**, including the scheduling instance. The application does not migrate its schema on startup.

The current primary catalog target is **1.20.0**. There is **no main/1.1.0 migration** in the supplied release. Apply the actual catalog versions in this order:

`1.0.0 → 1.2.0 → 1.3.0 → 1.4.0 → 1.5.0 → 1.6.0 → 1.7.0 → 1.8.0 → 1.9.0 → 1.10.0 → 1.11.0 → 1.12.0 → 1.13.0 → 1.14.0 → 1.15.0 → 1.16.0 → 1.17.0 → 1.18.0 → 1.19.0 → 1.20.0`

**Important supplied-script warning:** `main/1.17.0/build.sql` includes unconditional updates to registrations with **IDs 1–4**, setting them enabled and replacing their URLs/usernames/passwords with development values at `192.168.56.200:5418`. This is not just a driver-location migration and must not be assumed to preserve site connection settings. Protect/export existing settings before applying it, review the script with the DBA, and restore the correct site settings before enabling service. Do not point production traffic at these development targets. Rerunning the script can overwrite administrator changes again.

For a **new catalog only**, with no existing catalog tables in `public`, set `CATALOG_OWNER_URL` to the owner's libpq URL and run:

```bash
for version in 1.0.0 1.2.0 1.3.0 1.4.0 1.5.0 1.6.0 1.7.0 1.8.0 1.9.0 1.10.0 1.11.0 1.12.0 1.13.0 1.14.0 1.15.0 1.16.0 1.17.0 1.18.0 1.19.0 1.20.0; do
  psql "$CATALOG_OWNER_URL" -X -v ON_ERROR_STOP=1 -1 \
    -f "/opt/twenty-twenty/database/main/$version/build.sql" || exit 1
done
```

Each script runs in one transaction and stops on SQL errors. Record each successful version in the site's migration/change record. The fresh catalog scripts create a sample library of 21 reports; they do not create application users. They use `public`; legacy data is not automatically imported.

For an **existing catalog**, run **only missing scripts**, in order, using the same `psql -X -v ON_ERROR_STOP=1 -1 -f` pattern. For example, a catalog at 1.19.0 needs 1.20.0. Do not run the fresh-install loop, rerun 1.0.0, replay historical migrations, or use `clean.sql`. If the version is unknown, reconcile migration records/schema with the DBA before proceeding. Do not guess from the application JAR version.

Relevant upgrade effects to review:

- 1.5.0/1.6.0 remove individual action flags: all accessible reports allow Preview/CSV/XLSX; scheduled reports allow manual email.
- 1.7.0/1.8.0 introduce account history/security versioning and the **Maintainer** role; role/security changes can invalidate sessions. Earlier active/inactive history is not reconstructed.
- 1.10.0 supplies daily 08:00 for already-scheduled reports with no schedule. Valid recipients can make those reports automatically eligible at startup.
- 1.11.0 adds parameter types; 1.13.0 replaces inline query colors with palette references.
- 1.19.0 adds string/numeric radio and dropdown choices for query parameters.
- 1.20.0 adds string/numeric multi-select choices and updates the parameter type/choice-list constraints.
- 1.14.0/1.15.0 introduce execution history and ID references. 1.15.0 removes old text username/database-code snapshots; export them before migration if their historical spellings are required. Scheduled actors have NULL user IDs.
- 1.16.0 disables registrations lacking connection settings; 1.17.0 restricts drivers to lib-relative local JAR paths **and includes the site-specific overrides described above**; 1.18.0 requires an explicit driver class and disables unknown/unconfigured classes.

After all catalog scripts, while instances remain stopped, inspect the registration list with authorized tooling. Record which databases should ultimately be enabled. For controlled first preparation, or a planned upgrade verification window, disable report registrations before starting:

```sql
update public."database" set enabled = false;
```

This preserves queries, schedules, and grants while preventing report access until connections are corrected and reviewed. It deliberately changes availability; plan the maintenance window and later re-enable only the intended registrations. Use **Databases** to restore verified site details, not the development values from the script.

### 4.3 Prepare the email queue

Set `EMAIL_OWNER_URL` to the email database owner's libpq URL. For a **fresh email database only**, initialize the tables in `public` and apply the index migration:

```bash
psql "$EMAIL_OWNER_URL" -X -v ON_ERROR_STOP=1 -1 \
  -c 'set search_path to public' -f /opt/twenty-twenty/database/email/1.0.0/build.sql
psql "$EMAIL_OWNER_URL" -X -v ON_ERROR_STOP=1 -1 \
  -f /opt/twenty-twenty/database/email/1.1.0/build.sql
```

For existing compatible `public.email`/`public.attachment` tables, do not rerun 1.0.0. Apply only a missing 1.1.0 index migration. The target version is **1.1.0**. Verify the schema even if a delivery worker already uses it; 20/20 expects those exact tables and columns.

### 4.4 Prepare report sources and optional sample databases

Production sources normally already exist. Give each report runtime login only database `CONNECT`, relevant schema `USAGE`, and table/view `SELECT`. Do not grant ownership, DDL, data writes, or access to unsafe privileged functions. PostgreSQL reports also use server-enforced read-only transactions; other vendors must support the required JDBC read-only, transaction, timeout, and binding features. Database-enforced least privilege is required regardless of driver behavior.

The shipped sample scripts are optional and are only for the corresponding **empty/disposable sample databases**, not for initializing a live business source:

| Sample source | Catalog code | Initialization/migration files |
| --- | --- | --- |
| Accounting | `accounting` | `accounting/1.0.0/build.sql`, then `accounting/1.1.0/build.sql` |
| Sales | `sales` | `sales/1.0.0/build.sql`, then `sales/1.1.0/build.sql` |
| Research & Development | `rd` | `research/1.0.0/build.sql` |
| Baking | `baking` | `baking/1.0.0/build.sql` |

Run each selected script against its **own source database** as its owner, using `psql "$SOURCE_OWNER_URL" -X -v ON_ERROR_STOP=1 -1 -f /opt/twenty-twenty/database/<source>/<version>/build.sql`. Use the expected `public` schema for these sample tables. For existing Accounting/Sales samples, apply only a missing 1.1.0 index migration. Never run sample initialization or `clean.sql` on existing production tables.

The physical R&D database may be named `research` or otherwise; the catalog code remains **`rd`**. Initializing sample data does not configure the connection or grant users any reports. Disable or leave unused sample registrations unavailable if not part of the installation.

### 4.5 Grant catalog and queue runtime permissions

Have the DBA create runtime roles and assign the following **after migrations**, without making them owners. The examples assume existing roles `twenty_twenty_app` and `twenty_twenty_email`; substitute the actual names. Restrict database CONNECT and PostgreSQL authentication rules to approved hosts/roles.

In the catalog database:

```sql
grant connect on database data to twenty_twenty_app; -- replace the physical database name
grant usage on schema public to twenty_twenty_app;
grant select on public.profile, public."database",
  public."query", public.parameter,
  public.access, public.maintainer_database, public.team, public.role, public."grant",
  public.color, public.user_status_history,
  public.query_execution_log to twenty_twenty_app;
grant insert, update on public.profile, public."database",
  public."query" to twenty_twenty_app;
grant insert, update on public.team to twenty_twenty_app;
grant insert on public."grant" to twenty_twenty_app;
grant update (revoked_at) on public."grant" to twenty_twenty_app;
grant insert, delete on public.parameter,
  public.access, public.maintainer_database to twenty_twenty_app;
grant insert on public.user_status_history,
  public.query_execution_log to twenty_twenty_app;
grant update (status, ended_at, error_type)
  on public.query_execution_log to twenty_twenty_app;
grant usage, select on sequence public.profile_id_seq,
  public.database_id_seq, public.query_id_seq,
  public.team_id_seq, public.role_id_seq, public.grant_id_seq,
  public.parameter_id_seq, public.user_status_history_id_seq,
  public.query_execution_log_id_seq to twenty_twenty_app;
```

These grants also permit metadata row locking. Audit triggers insert account history using the runtime role; verify the final triggers are present after migrations. Do **not** grant runtime UPDATE/DELETE on `user_status_history` or DELETE on `query_execution_log`. Keep retention, palette administration, and DDL with separate DBA roles. Review inherited/public privileges as well: omitting a GRANT does not revoke privileges the role already has.

In the email database:

```sql
grant connect on database email to twenty_twenty_email; -- replace the physical database name
grant usage on schema public to twenty_twenty_email;
grant insert on public.email, public.attachment to twenty_twenty_email;
grant select (id) on public.email to twenty_twenty_email;
grant usage, select on sequence public.email_id_seq, public.attachment_id_seq
  to twenty_twenty_email;
```

The returned-email-ID read permission is required by `INSERT ... RETURNING id`. The external delivery worker needs its own reviewed read/update privileges; do not expand the application's queue login just to accommodate that worker.

## 5. Install and configure secondary JDBC drivers

Place each approved readable `.jar` under `/opt/twenty-twenty/lib` or a real subdirectory. The executable JAR does **not** embed/copy these report drivers. The PostgreSQL driver bundled for the primary catalog and email queue does not replace the external secondary-driver requirement.

Record the exact relative path and fully qualified `java.sql.Driver` class for each report source:

| Vendor | Example lib-relative path | Driver class |
| --- | --- | --- |
| PostgreSQL | `postgresql-42.7.15.jar` | `org.postgresql.Driver` |
| MySQL Connector/J | `mysql/mysql-connector.jar` | `com.mysql.cj.jdbc.Driver` |

Use the actual approved installed filenames/versions, not an assumed name. Other vendors require their correct driver implementation class and compatible Java version. The application does not infer a class in the database form or fall back to the bundled catalog driver.

Paths must be relative to `lib`, without `lib/`, an absolute path, URI/classpath scheme, empty segment, or `.`/`..` segment. Symlinks escaping `lib` are rejected. Directory symlinks are not traversed by the driver dropdown. Manifest dependencies and JAR index references must also stay inside `lib`; remote/outside dependencies are rejected. A JDBC service declaration is not required because the configured class is loaded directly.

JARs execute code with application privileges. Verify provenance and applicable licenses, restrict installation to trusted operators, and prevent runtime users from modifying drivers. Drivers are shared by canonical JAR path/class while databases keep separate pools. **Replacing an already-loaded JAR requires a restart.** After adding/removing files, the administrator uses **Refresh databases** to refresh the path dropdown.

## 6. Configure the runtime

Create a protected `/etc/twenty-twenty/runtime.env` using approved secrets. The following illustrates a local HTTPS proxy deployment; replace every site placeholder and do not copy credentials from development examples:

```dotenv
PRIMARY_DB_URL=jdbc:postgresql://catalog-db.example.org:5432/data?sslmode=verify-full
PRIMARY_DB_USERNAME=twenty_twenty_app
PRIMARY_DB_PASSWORD='REPLACE_WITH_CATALOG_SECRET'
EMAIL_DB_URL=jdbc:postgresql://email-db.example.org:5432/email?sslmode=verify-full
EMAIL_DB_USERNAME=twenty_twenty_email
EMAIL_DB_PASSWORD='REPLACE_WITH_EMAIL_QUEUE_SECRET'
EMAIL_FROM=reports@example.org
PORT=8080
SERVER_ADDRESS=127.0.0.1
SESSION_COOKIE_SECURE=true
SERVER_FORWARD_HEADERS_STRATEGY=framework
APP_MAX_ROWS=10000
APP_TIMEOUT_SECONDS=30
```

Use valid systemd environment-file quoting for real secrets; do not add `export`. Configure PostgreSQL trusted CA/client certificate locations for the service identity as required by your TLS policy. `sslmode=verify-full` requires a trusted certificate chain and matching database hostname. Protect report connection credentials in the catalog and backups too; they are recoverable values, not password hashes.

| Setting | Purpose / shipped default |
| --- | --- |
| `PRIMARY_DB_URL`, `PRIMARY_DB_USERNAME`, `PRIMARY_DB_PASSWORD` | Catalog connection; shipped values are development credentials and must be overridden |
| `EMAIL_DB_URL`, `EMAIL_DB_USERNAME`, `EMAIL_DB_PASSWORD` | Separate writable queue connection; override development values even if initially unused |
| `EMAIL_FROM` | Queued sender; default `reports@example.com`, replace with the approved real sender |
| `PORT` | Backend listening port; default 8080 |
| `SERVER_ADDRESS` | Standard Spring Boot bind address; set loopback/private access explicitly |
| `SESSION_COOKIE_SECURE` | Default false; set true for production HTTPS |
| `SERVER_FORWARD_HEADERS_STRATEGY` | Standard Boot proxy-header handling; enable only behind a controlled trusted proxy |
| `APP_MAX_ROWS` | Global maximum for reports, exports, emails, and capped previews; default 10,000 |
| `APP_TIMEOUT_SECONDS` | Report/query timeout; default 30 seconds |
| `BOOTSTRAP_USERNAME`, `BOOTSTRAP_PASSWORD` | Temporary opt-in development/bootstrap provisioning; see section 8, leave password absent in normal operation |

Quartz schedules use the server process's default time zone. Configure the operating system or Java runtime time zone before starting the service; there is no application-level time-zone override.

Session inactivity timeout defaults to 30 minutes; standard `SERVER_SERVLET_SESSION_TIMEOUT` can override it. Cookies are HTTP-only for the login session and SameSite Strict. Keep the frontend and `/api/**` on the **same origin**, preserving cookies and CSRF headers. Do not disable CSRF or add cross-origin workarounds for deployment mistakes.

Secondary connections are configured in **Databases**, not in YAML/environment variables. Legacy `app.databases`, `ACCOUNTING_DB_*`, `SALES_DB_*`, `RESEARCH_DB_*`, and `BAKING_DB_*` settings do not configure current report registrations.

## 7. Start the service and expose it securely

### 7.1 Example systemd unit

Install an operator-owned `/etc/systemd/system/twenty-twenty.service` after adjusting Java and paths:

```ini
[Unit]
Description=20/20 reporting application
Wants=network-online.target
After=network-online.target

[Service]
Type=simple
User=twenty-twenty
Group=twenty-twenty
WorkingDirectory=/opt/twenty-twenty
EnvironmentFile=/etc/twenty-twenty/runtime.env
EnvironmentFile=-/etc/twenty-twenty/bootstrap.env
ExecStart=/usr/lib/jvm/java-25/bin/java -jar /opt/twenty-twenty/application.jar
Restart=on-failure
RestartSec=5
UMask=0077
NoNewPrivileges=true
PrivateTmp=true
ProtectSystem=strict
ProtectHome=true

[Install]
WantedBy=multi-user.target
```

The optional bootstrap file is deliberately separate. With `ProtectHome=true`, place required certificate/trust material somewhere readable outside home directories and configure its paths explicitly. Review service sandboxing with your site's driver/TLS requirements; do not grant unnecessary filesystem writes. Set a measured JVM memory budget if required by the host policy.

After configuring the first-start bootstrap in section 8, start privately:

```bash
sudo systemctl daemon-reload
sudo systemctl start twenty-twenty.service
sudo systemctl status twenty-twenty.service --no-pager
sudo journalctl -u twenty-twenty.service -n 100 --no-pager
```

Check startup logs for catalog access, missing schema/permissions, driver warnings, and application startup. Starting successfully does not prove the queue or source databases are reachable: those pools can acquire connections on demand. Keep scheduling false and user traffic restricted until functional verification is complete.

### 7.2 HTTPS gateway

Configure the gateway to serve the application at the **origin root `/`** and proxy both frontend assets and `/api/**` to the JAR. A separate frontend server is unnecessary. For example, an Nginx HTTPS virtual host on the application machine can contain:

```nginx
server {
    listen 443 ssl;
    server_name reports.example.org;
    ssl_certificate /etc/nginx/tls/reports-fullchain.pem;
    ssl_certificate_key /etc/nginx/tls/reports-key.pem;

    location / {
        proxy_pass http://127.0.0.1:8080;
        proxy_set_header Host $host;
        proxy_set_header X-Forwarded-Host $host;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_set_header X-Forwarded-Port $server_port;
        proxy_set_header X-Forwarded-For $remote_addr;
        proxy_read_timeout 60s;
    }
}
```

Replace hostname/certificate paths, validate the configuration, and reload using the site's proxy procedure. Configure HTTP-to-HTTPS redirection, approved TLS settings, gateway login rate limiting, an appropriate Content Security Policy, and monitoring. Preserve request bodies, session/CSRF cookies, CSRF headers, and download/truncation headers. Do not cache authenticated API responses or exports. Size proxy timeouts/body limits for reviewed workloads, not unlimited requests.

The example overwrites forwarded headers and assumes the backend is reachable only through that gateway. If using additional proxies, explicitly configure the trusted chain rather than trusting arbitrary client-supplied forwarding headers. Do not sign in over plain HTTP when Secure cookies are enabled, and do not disable Secure cookies to fix an incorrect production proxy setup.

## 8. Provision the first administrator safely

There is no public registration endpoint or built-in universal password. The current opt-in bootstrap is development-oriented: **any nonblank `BOOTSTRAP_PASSWORD` also creates missing `no-queries`, `accounting-user`, and `sales-user` accounts with the same password**. Keep this first start isolated from ordinary users.

For a new catalog:

1. Before starting, disable scheduled queries and/or their source databases unless their automatic execution is approved; scheduling starts with the application.
2. Create root-readable `/etc/twenty-twenty/bootstrap.env` containing `BOOTSTRAP_USERNAME=admin` and `BOOTSTRAP_PASSWORD` set to a long, unique temporary secret. Use an ASCII secret of at least 12 characters and at most 72 bytes for compatibility with BCrypt limits. Do not use the example password `admin`.
3. Start the service as in section 7 and sign in through the restricted HTTPS gateway.
4. A **new** bootstrap account named exactly `admin` has Administrator status. Other bootstrap names are ordinary users. Existing usernames are not overwritten: bootstrap does not reset existing passwords or promote an existing `admin` account.
5. In **Users & Roles**, immediately disable the three sample accounts, and any unneeded pre-existing/demo accounts. Verify they cannot sign in. Their grants are retained on disabling; revoke unnecessary grants as well.
6. Remove the temporary bootstrap file before a further startup. This stops future bootstrap provisioning and avoids recreating `admin` if you later rename it.
7. Create a second named Administrator through **Users & Roles**, using a separate strong password, and test that login.
8. Rename/reset the initial `admin` through **Users & Roles** to an approved username of **6–100 characters** and a unique password, or disable it using the second administrator after establishing the permanent account. The special bootstrap name `admin` is shorter than the account form's minimum; supply a valid longer username when editing it. Changes to your own credentials require signing in again.
9. Restart without bootstrap secrets and confirm the permanent administrator can still sign in.

No passwords are changed on bootstrap reruns. With bootstrap name `demo`, reruns add grants for all currently enabled reports/databases to that account. Other newly created bootstrap users receive only selected original sample grants where enabled. This is not a production-access provisioning mechanism; manage grants explicitly through **User access**.

For an existing catalog with no usable administrator, use a trusted database recovery procedure rather than assuming bootstrap will reset/promote an account. If an appropriate existing account and its password are known, the DBA can promote it:

```sql
update public.profile
set admin = true, maintainer = false, enabled = true
where username = 'approved-existing-account';
```

Verify exactly the intended account was affected and sign in again. This does not create an account or set its password. If no suitable account exists, provision one through approved tooling with a Spring-compatible BCrypt hash; never store plaintext in `password_hash`. Keep the runtime role separate from this recovery/administration authority.

## 9. Prepare the application for use

Use the [User Manual](USER_MANUAL.md) for detailed screen instructions. Perform this checklist as a permanent administrator while the worker is still disabled:

1. **JDBC Drivers and Databases:** define and enable each required JDBC Driver using its installed JAR and driver class. Select each existing sample/migrated database registration to configure it; restore the real JDBC URL and read-only username/password, select its enabled driver, save, then enable it. For a new source use **New database → Add database**, select the enabled driver, then enable the database.
2. **Verify connectivity:** Enable validates the local driver/class and URL compatibility, **not network access**. Run a known safe **Manage queries → Preview** for each source to test login, schema/table privileges, SQL, bindings, and timeout support.
3. **Review the library:** adapt/disable unwanted sample queries and review all SQL for business appropriateness and data sensitivity. Do not treat fictional sample data as live business data.
4. **Scheduled reports:** replace all sample recipients such as `accounting@example.com`/`sales@example.com` with approved real addresses, or turn off Scheduled query. Confirm CC, subject/body, attachment format, and the full schedule summary in the chosen time zone. Scheduled reports cannot have parameters. Saving a scheduled definition is safe from automatic runs only while the worker is disabled.
5. **Users & Roles:** create permanent maintainer accounts, then grant each account a `TEAM MAINTAINER` role for the teams it will manage. Maintainers work in one selected team at a time: one enabled team is selected automatically, while maintainers with multiple teams must choose one and can switch from the top banner. Verify that database registrations, team-scoped roles, summaries, and query catalogs change to the selected team's scope. Account lifecycle, team definitions, JDBC drivers, and global Administrator grants remain administrator-only. Also create ordinary users and any other administrators. Team membership alone does not grant report execution.
6. **User access:** grant approved enabled reports to each account, including administrators/maintainers who will run them from Query Library. Query creation does not grant anyone access. Document a business owner for each report.
7. **External delivery:** configure the separate worker to process `SUBMITTED` rows and attachments, deliver with the approved sender, and update status to `SENT` or `FAILED`. That worker's SMTP/provider configuration belongs to it, not to 20/20.
8. **Verify roles:** test User, Maintainer, and Administrator using separate accounts, including denial outside scope and revoked/disabled access.

Database passwords are not returned to the browser but remain recoverable in the catalog. Protect catalog access/backups, encrypt at rest where appropriate, and rotate source credentials according to policy.

## 10. Acceptance checks before handover

Complete these using controlled data and approved test recipients:

| Check | Expected result |
| --- | --- |
| Open the production HTTPS root | Login page and version footer load from the embedded frontend; certificate is trusted |
| Request `/api/auth/csrf` | Successful CSRF response; session/write cookies and headers function through the proxy |
| Request `/api/queries` without login | HTTP 401, not public report data |
| Sign in as User | Only individually granted enabled reports are visible; no management navigation |
| Parameterized report Preview | Form validates required/type/range/rule values; result opens in a modal overlay |
| CSV and XLSX | Valid files download, correct columns/values, truncation warning if capped |
| Maintainer account | Can author/preview/grant within assigned databases, manage database registrations and team-role grants only in assigned teams; cannot manage account lifecycle, teams, JDBC drivers, global Administrator roles, or out-of-scope records |
| Administrator account | Can manage accounts and connections; still needs individual grants to execute from Query Library |
| Account disable/re-enable or password change | Old sessions stop working; fresh sign-in is required; history records real status transitions |
| Revoke grant or disable database | Subsequent report actions are blocked, including stale browser metadata |
| Scheduled report **Run now**, with worker disabled | SQL runs manually and queues one message/attachment; automatic worker toggle does not disable manual queueing |
| External email worker | Approved test recipient receives the attachment and queue status is updated by that worker |

For a simple unauthenticated check, without exposing credentials:

```bash
curl --fail --silent --show-error https://reports.example.org/api/auth/csrf
curl --silent --output /dev/null --write-out '%{http_code}\n' https://reports.example.org/api/queries
```

There is no configured Actuator health endpoint; do not assume `/actuator/health` is available. Combine process checks with these HTTP checks and actual report/queue tests. Do not run the repository's migration regression scripts against production; some expect earlier disposable schema versions or modify test data.

### Inspecting logs and queue state

The DBA can inspect `public.query_execution_log` and, in the queue database, `public.email`/`public.attachment` using authorized tools:

- Manual Preview/CSV/XLSX/Run now and draft previews are `INTERACTIVE` executions. Background firings are `SCHEDULED`, with NULL initiating `user_id`.
- Execution records start as `IN_PROGRESS` and finish `SUCCESSFUL` or `FAILED`. A row left in progress after shutdown means no final outcome was recorded; it is not proof that a query remains active.
- Query execution logging commits separately from report transactions. If the initial log insert cannot commit, execution does not start. Missing runtime log/sequence permissions therefore block reports.
- `SUCCESSFUL` describes committed SQL execution, **not** completed export rendering, queue submission, or delivery. Check queue state separately.
- Queue submission inserts one `SUBMITTED` email and its CSV/XLSX attachment in one transaction. 20/20 never marks it sent. Only the external worker performs delivery/status updates.

Establish authorized audit retention and monitoring without giving the application DELETE privileges on execution history or modification privileges on user-status history.

## 11. Review scheduling and release the service

Only after reviewing connections, recipients, schedules, time zone, and queue delivery:

1. Run only **one** application instance; scheduling starts automatically and is not clustered.
2. Confirm the configured recipients, schedules, source databases, and time zone are approved before startup.
3. Start the service during a controlled window and observe a known schedule and its queue entry.
4. Enable service startup at boot and open approved user traffic:

```bash
sudo systemctl enable twenty-twenty.service
sudo systemctl restart twenty-twenty.service
sudo journalctl -u twenty-twenty.service -n 100 --no-pager
```

The scheduler rebuilds its in-memory jobs from the catalog at startup and refreshes every **60 seconds**. It requires an enabled query/database, Scheduled flag, no parameters, a valid schedule, and configured recipients. It rechecks eligibility at every fire and runs without browser sessions or individual query grants. No Quartz database tables are required.

**The scheduler is not clustered.** Multiple active scheduling instances can queue duplicate emails. Missed jobs while stopped are not replayed; cron misfires use the skip policy and failures do not receive immediate retries. Do not design a critical guaranteed-delivery workflow around replay behavior that is not provided.

For multiple application instances, note that browser sessions are also not configured as a shared session store; use an appropriate affinity strategy or a separately reviewed session architecture. A restart can require users to sign in again.

Handover should record the production URL/version, service/Java paths, working directory, ports, database owners/runtime roles, installed driver paths/classes, permanent administrators, maintainer scopes, approved grants/recipients, scheduling instance/time zone, delivery-worker owner, backup/restore procedure, and support contact. Never put actual passwords in the handover document.

## 12. Operation, upgrades, and recovery

### Normal operation

- Monitor service availability, database connectivity/pool saturation, report failures/timeouts, execution rows left in progress, scheduler errors, and queue backlog/failed delivery.
- Default pool maxima per instance are **8 catalog connections**, **2 email connections**, and **4 per report database whose pool is created**. Budget across instances and the external worker; on-demand allocation does not remove maximum capacity requirements.
- Back up the catalog (including users/grants, schedules, colors, connections, and audits), email queue/attachments as required, protected runtime configuration, approved drivers, and release artifact. Protect backups because catalog connection passwords and report attachments are sensitive.
- Use `systemctl stop/start/restart twenty-twenty.service` and `journalctl` for controlled operations. Scheduling stops with the application; jobs missed during downtime are not replayed.
- There is no application-wide scheduler toggle. To prevent future scheduled runs, disable Scheduled query on each affected report or disable its source database. Work already running may finish.
- Rotate application account passwords through **Users & Roles**, source passwords through **Databases**, and catalog/queue credentials through protected runtime configuration with a controlled restart. Do not leave bootstrap secrets configured.

### Deploy a later already-built release

1. Obtain the complete verified artifact, matching migrations, release notes, and required driver updates.
2. Plan downtime; stop all instances and the scheduling worker. Protect/back up the current artifact, drivers, configuration, catalog, and queue; record enabled states and connection settings.
3. Apply only the new required migrations in order, transactionally, as the appropriate owners. Review data/privilege/connection effects before applying; do not reuse a fresh-install loop.
4. Deploy the replacement artifact/drivers and keep the same explicit working directory. Restart after any loaded-driver replacement.
5. Start with scheduling false, verify runtime permissions and source configuration, repeat acceptance checks, and then re-enable one scheduling instance.

Do not assume an older JAR is compatible with an upgraded schema. There are no automatic downgrade migrations. Rollback requires the documented restore plan and a compatible artifact/configuration/database set. Coordinate email-queue recovery with the delivery worker so already-delivered messages are not resent from a restored backup.

### Common installation failures

| Symptom | Check / corrective action |
| --- | --- |
| Unsupported Java/class-file error | Service uses the actual Java 25 executable, not an older default Java |
| Login page absent while backend starts | Artifact contains `BOOT-INF/classes/static/index.html`; gateway proxies `/` as well as `/api` |
| Catalog relation/column missing | Correct database/schema and complete matching migrations through 1.18.0 |
| Startup/queries fail with permissions errors | Runtime schema/table/row-lock/sequence and audit/execution-log privileges; use owner only for migrations |
| Database dropdown empty/unavailable driver | Correct working directory, readable real `lib` directories/files, valid relative path, correct class; Refresh databases |
| Enable succeeds but Preview fails | Network, TLS trust, authentication, read-only table/view permissions, SQL/vendor/JDBC compatibility |
| Migrated source points at a development host | Review/restore registration settings overwritten by supplied 1.17.0; keep it disabled until verified |
| Login loops or writes return 403 | HTTPS Secure cookies, same-origin API, preserved CSRF cookies/header, trusted forwarding, correct proxy routing |
| No usable administrator | Bootstrap password absent, existing account not promoted/reset, or account disabled; use approved DBA recovery |
| Emails queued but not delivered | External delivery worker, sender/recipients, attachment handling, queue status/backlog; no SMTP sender exists in 20/20 |
| Automatic runs absent | Worker enabled on chosen instance, valid zone/schedule/recipients, enabled query/database, no parameters; allow catalog refresh |
| Duplicate automatic emails | More than one scheduling instance, manual Run now alongside a schedule, or external worker replay/retry behavior |

Keep troubleshooting logs free of credentials and sensitive results. Capture the release version, instance, report/database IDs, action, and timestamp/time zone when escalating.
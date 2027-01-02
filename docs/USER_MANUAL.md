# 20/20 User Manual

This manual explains normal browser operations for the three application roles: **Query user**, **Maintainer**, and **Administrator**. For server deployment and initial preparation, see the [Installation Manual](INSTALLATION_MANUAL.md).

## Contents

1. [Roles and access](#1-roles-and-access)
2. [Signing in and common navigation](#2-signing-in-and-common-navigation)
3. [Query user: finding and running reports](#3-query-user-finding-and-running-reports)
4. [Maintainer: maintaining reports and access](#4-maintainer-maintaining-reports-and-access)
5. [Administrator: managing the application](#5-administrator-managing-the-application)
6. [Troubleshooting and support](#6-troubleshooting-and-support)

## 1. Roles and access

| Operation | Query user | Maintainer | Administrator |
| --- | --- | --- | --- |
| Run reports in Query Library | Individually granted reports | Individually granted reports | Individually granted reports |
| Create, edit, and preview query definitions | No | Assigned databases only | All registered databases |
| Grant or remove report access for existing accounts | No | Assigned databases only | All registered databases |
| Enable or disable queries | No | Assigned databases only | All registered databases |
| Create/edit accounts, reset passwords, and enable/disable accounts | No | No | Yes |
| Assign databases to maintainers | No | No | Yes |
| Create/rename/disable teams and manage role definitions | No | No | Yes |
| Grant/revoke roles in a team | No | Assigned teams only; no global Administrator role | All teams and global roles |
| Configure and enable/disable database connections | No | Assigned teams only | All registered databases |

**Management authority and report execution access are separate.** Being an administrator, maintaining a database, or creating a query does not automatically put that query in your Query Library. An individual report grant is still required. The editor's Preview is a management operation, not a Query Library grant.

Only enabled accounts may use the application. A report must be granted to the current account, and both the query and its database must be enabled, before it can run from Query Library. Changes are checked on subsequent requests, even if a browser still displays old information.

## 2. Signing in and common navigation

1. Open the application address supplied by the installer or administrator. Use the production HTTPS address, not a development server address.
2. Enter your supplied **Username** and **Password**, then select **Sign in**. The cursor starts in the username field.
3. The application opens **Query Library**. Your username and **Sign out** appear at the top; the application version appears in the footer.
4. Maintainers also see **User access**, **Queries**, **Users & Roles**, **Databases**, and **Team summary** for the currently selected team. Administrators additionally manage accounts and global roles in **Users & Roles**, manage every database connection, and see **Teams** and **JDBC Drivers**.
5. Select **Sign out** when finished, especially on shared computers. Signing out does not stop background schedules.

There is no public registration or self-service password-reset page. Ask an administrator to create your account or reset a forgotten password.

Sessions expire after 30 minutes of inactivity by default; an installation may change that setting. A change to your username, password, role, or enabled status also invalidates existing sessions. Sign in again if returned to the login page. Re-enabling an account does not restore its old session.

### Recognizing the work areas

- **Query Library** uses a light-blue outer background.
- **User access** and **Queries** use an orange outer background.
- Administrator management pages use a dark outer background.

These visual differences are reminders to check which screen you are using before changing settings; they are not substitutes for checking permissions.

**Saving rules:** form edits require the appropriate Create/Save button. Access checkboxes and Enable/Disable buttons save immediately and do not save unrelated form edits. Save or copy unfinished work before switching screens, selecting another record, refreshing, or reloading; do not rely on an unsaved-change warning.

## 3. Query user: finding and running reports

This section applies to all three roles when using **Query Library**.

### 3.1 Find the right report

1. Locate the database heading and read the report's title and description. Reports are grouped by database; the grid adapts to desktop, tablet, and phone widths.
2. Use **Search queries** to filter by title or description. Matching is case-insensitive. It searches only reports already visible to your account.
3. Use the reset icon beside the search box to clear the filter. Select **Refresh** to reload current grants and availability.
4. Check the badges:
   - **Parameters** (orange): values will be requested before running.
   - **Scheduled**: the report also runs automatically and has an **Email schedule** summary with a clock icon.
   - No badge: an ordinary report without parameters.

Scheduled times use the server's default time zone, not necessarily your computer's local time. Ask the administrator which zone the server uses.

An empty library can mean that no reports have been granted or that granted reports/databases are disabled. Clear any search filter, refresh, and contact an administrator or the responsible maintainer if expected reports are missing.

### 3.2 Preview a report

1. Select **Preview** on the report card.
2. If parameters are defined, fill in the parameter form and select **Run**. The form is shown even if every parameter is optional. Select **Cancel**, or press Escape while not running, to close it without executing.
3. Reports without parameters run immediately; there is no parameter dialog. Scheduled reports cannot have parameters.
4. Wait for the running message below the action button. Other query actions are disabled while the request is active. Preview feedback stays visible for at least half a second; other actions stay visible for at least one second. This does not indicate how long the query itself took.
5. Read the preview overlay's column headings and row count. Select the copy icon to copy the headers and rows as tab-separated text and, where supported, as an HTML table. A dash represents a SQL NULL value; an empty result is not necessarily an error.
6. Check for a truncation warning, then select **Close preview**, press Escape, or click the area outside the overlay when finished.

Preview opens in a modal overlay and shows a limited result, not the entire dataset. The limit is configured per query and is also capped by the installation's global row limit. Running another action replaces the current preview. There is no result-editing function.

### 3.3 Enter parameters correctly

Use the report labels and any displayed rules. Required values must be supplied; optional blank values normally become SQL NULL. Whether NULL means “no filter” depends on the report's SQL.

| Parameter type | Normal input | Important behavior |
| --- | --- | --- |
| `STRING` | Text | May have a required format and maximum length. |
| `NUMERIC` | A number, including decimals where allowed | Must satisfy any minimum/maximum. |
| `DATE` | Date picker; ISO date such as `2026-12-24` | A calendar date, without a time. |
| `DATETIME` | Local date and time | No automatic time-zone conversion. |
| `BOOLEAN` | Checkbox | Checked = true; unchecked = false. False satisfies a required boolean. |
| `DATE_RANGE` | From and To dates | Both endpoints must be supplied together. |
| `DATE_TIME_RANGE` | From and To local dates/times | Both endpoints must be supplied together. |
| `YEAR` | Whole-year number spinner | Example: `2026`; minimum and maximum default to 1900 and 2100 and can be changed in the query definition. |
| `YEAR_MONTH` | Separate year number and month dropdown | Example: December 2026; SQL receives the year and month number separately. |
| `YEAR_RANGE` | From and To years | Example: 2025 through 2026. |
| `YEAR_MONTH_RANGE` | Separate From/To years and months | Each endpoint's year and month number are bound separately. |
| `SET_OF_WEEKDAYS` | Monday–Sunday checkboxes | Select at least one if required. |
| `TIME` | Hour and minute dropdowns | Example: `08:30`; no time-zone conversion. |
| `TIME_RANGE` | From and To hour/minute dropdowns | Example: `08:30` through `17:00`. |
| `STRING_SELECT_ONE_RADIO` | Radio buttons | Select exactly one configured text value. |
| `NUMERIC_SELECT_ONE_RADIO` | Radio buttons | Select exactly one configured numeric value; SQL receives a number. |
| `STRING_SELECT_ONE_DROPDOWN` | Dropdown | Select exactly one configured text value. |
| `NUMERIC_SELECT_ONE_DROPDOWN` | Dropdown | Select exactly one configured numeric value; SQL receives a number. |
| `STRING_SELECT_MANY` | Checkboxes | Select one or more configured text values. |
| `NUMERIC_SELECT_MANY` | Checkboxes | Select one or more configured numeric values; SQL receives numbers. |

For every range, From must be less than or equal to To; equal endpoints are allowed. An optional range may be wholly blank, but may not have just one endpoint. Overnight time ranges are not implicit: `23:00` through `01:00` is invalid. Whether the final date/time is included depends on the report definition.

If validation fails, correct the indicated values and select **Run** again. Text regular-expression rules are checked by the server. Report inputs are values, not SQL: users do not enter table names, SQL clauses, or sort expressions as parameters.

### 3.4 Download CSV or XLSX

1. Select **CSV** or **XLSX** on the report card.
2. Supply parameters and select **Run** if a form appears.
3. Wait for the download confirmation and check for a truncation message.
4. Find `query-<id>.csv` or `query-<id>.xlsx` in your browser's download location, then open it with an approved spreadsheet or data tool.

Each action executes the report again; a download is not a copy of the previous preview. Data may change between actions. Preview, CSV, and XLSX are always available for accessible reports; they are not separate permissions.

Downloads may contain more rows than a preview but are still bounded. The default global cap is **10,000 rows** and the default query timeout is **30 seconds**; the installer can change both. Narrow the filters or ask the maintainer to revise the report if a full result cannot fit within the limit.

CSV uses UTF-8 with a byte-order mark, quoted/escaped values, and protection against spreadsheet formulas in string cells. XLSX preserves large numbers as text where needed to prevent Excel precision loss. Treat all downloaded results as business data and store/share them according to your organization's rules.

### 3.5 Run a scheduled report now

1. On a **Scheduled** report, read the schedule summary.
2. Select **Run now** to execute it immediately and queue its configured email attachment.
3. Wait for the queued confirmation and note any truncation warning.

**Run now queues an email; it does not deliver it.** Recipients, CC, subject, body, and CSV/XLSX attachment format are configured by a maintainer or administrator. Report users cannot choose another recipient or attachment format for this action.

A separate delivery service must process queued messages. A successful confirmation is not proof of delivery. The manual run does not change or cancel the automatic schedule, so an automatic run may also occur. Avoid repeated clicks or blind retries if the outcome is uncertain; ask support to check the queue first.

## 4. Maintainer: maintaining reports and access

Your active **TEAM MAINTAINER** role assigns the teams you may manage. The application uses one active team at a time: if you have one enabled assigned team, it is selected automatically; if you have several, choose one before the main menu appears. The selected team is named in the top banner. Use **Switch team** there to change teams during the session; switching returns to Query Library and reloads the team-specific content. You can manage the selected team's database connections and queries, and grant or revoke its team-scoped roles for existing accounts. Role changes are limited to that team; you cannot create or disable accounts, reset credentials, create teams or role definitions, manage other teams, or grant/revoke a global Administrator role. You cannot change your own team scope. Ask an administrator if a team or enabled JDBC driver is unavailable.

### 4.1 Normal report-maintenance workflow

1. Confirm the business purpose, intended recipients/users, source database, filters, and data sensitivity.
2. Open **Manage queries** and choose **New query** in **Create or edit a query**.
3. Select an enabled database within your scope. Enter a meaningful **Title** and **Description**.
4. Select a **Query icon color**. A new query is offered an unused palette color in that database, or the least-used one if all are used. Reusing a color is allowed.
5. Enter reviewed, read-only SQL beginning with `SELECT` or `WITH`. Use only approved data sources and functions. Do not assume the opening keyword alone makes SQL safe.
6. Set **Preview row limit** (1–20,000; the global cap still applies). The new-query form starts at 1,000.
7. Leave **Scheduled query** unchecked for parameterized/on-demand-only reports. Define parameters as described below, or configure a parameterless schedule as described in section 4.4.
8. Use **Preview** to test the current definition before saving.
9. In **Query access roles**, select every named query-user role that should receive the report. Only roles belonging to the selected database's team are listed; disabled roles cannot receive new access.
10. Select **Create query** and wait for confirmation. Creation saves the definition, parameters, and selected role access together; saving alone does not execute the SQL.
11. Verify the report with representative valid, optional, boundary, empty-result, and large-result inputs.

Keep SQL authorship restricted to trusted maintainers. Execution is bounded and read-only, but target-database permissions must also protect the source data.

### 4.2 Define parameters

For each named value placeholder, select **Add parameter** and enter:

- **SQL name:** a unique name starting with a letter and containing only letters, digits, and underscores; omit the leading colon. Maximum 100 characters.
- **Label:** the instruction the user sees, such as “Minimum amount”; maximum 200 characters.
- **Type:** one of the types in section 3.3.
- **Required value:** require a value where necessary. An unchecked required BOOLEAN is still a valid false value.
- **Java validation regex**, **Maximum length**, and, for NUMERIC only, **Minimum**/**Maximum**, as appropriate. Regex rules must match the whole submitted value; use simple reviewed patterns. DATE, DATE_RANGE, DATETIME, and DATE_TIME_RANGE use their built-in ISO date/time validation and do not support custom regexes. Choice types validate against their configured options and do not use custom regex or maximum-length validation. DATETIME values use a date picker and 24-hour hour/minute selectors. BOOLEAN has no text or numeric constraints.
- **Comma-separated choices** for single- and multi-choice types: enter 1–100 distinct values (up to 4,096 characters total), without empty entries. Trim spaces around unquoted values. For STRING choices, enclose values containing a comma or double quote in double quotes, and type each literal double quote twice (for example: `North,"East, West","The ""best"" value"`). Numeric choice values must be valid, distinct numbers.

Parameters appear in the order added; use **Remove** to delete an unwanted definition. At most 100 definitions are allowed. Definition names must match the SQL placeholders exactly; undefined placeholders, unused definitions, duplicate names, and positional `?` placeholders are rejected. A placeholder may be reused in SQL with the same definition.

**Binding conventions:**

- An ordinary definition named `minimum_amount` supplies `:minimum_amount`.
- One range definition named `period` supplies **both** `:period_from` and `:period_to`. Both must occur in SQL; do not create separate definitions for these generated names, or collide with them in another definition.
- A `YEAR_MONTH` definition named `period` supplies `:period_year` and `:period_month`, as integer values (month 1–12).
- A `YEAR_MONTH_RANGE` definition named `period` supplies `:period_from_year`, `:period_from_month`, `:period_to_year`, and `:period_to_month`, all as integers. SQL must deliberately implement the desired whole-month filtering.
- A weekday set named `days` is used as `IN (:days)` with Monday=1 through Sunday=7.
- A single-choice definition named `status` supplies one value to `:status`; its selected value must match one of the configured choices.
- Date/time range inclusivity is an SQL design choice. To include the whole final calendar day in a timestamp report, use an appropriate exclusive next-day upper bound for that database.

Optional blank values bind typed NULLs; write SQL to handle them deliberately. Named parameters are prepared-statement values, never SQL string replacement or identifiers. Scheduled queries must have **no parameter definitions and no user-value placeholders**.

### 4.3 Preview saved or unsaved definitions

1. With a new query or an existing query loaded, edit the SQL and parameter definitions.
2. Select **Preview** beside the Create/Save button. The application validates the database, SQL placeholders, preview limit, and parameter definitions first.
3. If parameters exist, fill in **Preview parameter values** and select **Run preview**. Without parameters, execution starts immediately.
4. Inspect **Query preview** in the editor. SQL execution errors appear in a light-yellow **Query execution failed** area instead of result data; definition/value validation errors are shown separately.
5. Correct the definition and preview again. Changing definition fields clears the previous preview. Use **Cancel preview** or **Close preview** as appropriate.
6. Select **Create query** or **Save changes** when ready to publish.

Editor Preview executes the current draft without saving changes, assigning access, or sending email. It can test scheduled SQL before email/schedule fields are complete, but it is still a real database execution subject to scope, read-only permissions, limits, and logging. Preview success does not verify email delivery or save the draft.

### 4.4 Configure scheduled email

1. Remove all parameters and ensure the SQL needs no user inputs.
2. Check **Scheduled query (no parameters)**. Email settings and schedule controls appear only when this is checked.
3. Fill in **Email recipients** with at least one real plain address. Use commas between addresses, for example `reports@example.org, supervisor@example.org`. Each recipient list is limited to **200 characters**. Spaces around addresses are removed on save. Do not use display names, groups, semicolons, trailing commas, empty entries, or control characters.
4. Optionally enter **CC** (same list rules), **Email subject** (up to 200 characters, no line breaks), and **Email body** (up to 1,000 plain-text characters, including line breaks). A blank subject uses the report title. The generated report summary and any truncation warning are appended to the body.
5. Select **Email attachment type**: CSV or XLSX (default XLSX). This does not restrict users' manual downloads.
6. Configure the five schedule restrictions and read the highlighted **Schedule summary** before saving.

| Schedule field | Available rules |
| --- | --- |
| Day of the month | Every value, selected days 1–31, or **Last day of the month** |
| Hour | Every value, selected hours 00–23, or every N hours (1–24) |
| Minute | Every value, selected minutes 00/05/10/…/55, or every N minutes (1–60) |
| Weekday | Every value or selected Monday–Sunday values |
| Month | Every value or selected January–December values |

The initial schedule is daily at **08:00** in the server's default time zone. Selected-value rules require at least one checked value. All five restrictions apply together, including the **intersection** of day-of-month and weekday. February 31 never fires. “Last day” means the final calendar day, not the last business day; it still has to match selected months/weekdays.

Every-N rules start at zero in the calendar field, not when you save: every 3 hours with minute 00 means 00:00, 03:00, …, 21:00; every 20 minutes means :00, :20, :40. Intervals reset each day/hour. Ask the installer to confirm the server's time zone and review daylight-saving effects where applicable.

Existing legacy cron schedules are read-only in the editor and are preserved unless you select **Replace schedule** and save a replacement. Existing representable ranges load as checkbox selections. An existing minute selection outside five-minute increments requires an explicit replacement before saving; it is not silently rounded.

**Saving an enabled scheduled query can activate automatic execution within the next scheduler refresh (up to 60 seconds), without any user grant or browser session.** The scheduler is always active while the application is running. Confirm recipients and source data before publishing; automatic emails use the same row limits and queue as Run now.

To stop one report's automation, uncheck **Scheduled query** and select **Save changes**; this clears its schedule and leaves it usable as an ordinary report for granted users. There is no separate per-query paused/off schedule option or application-wide scheduler toggle. Disabling an unassigned query also blocks future scheduled runs while retaining its definition. Work already executing may finish. Missed runs during downtime are not replayed, and scheduled failures are not immediately retried.

### 4.5 Edit, enable, or retire a report

1. Open **Manage queries** and select the report from **Create or edit a query**.
2. Review the query ID, enabled status, and assigned-role count. Load and edit the definition; select **Save changes** to publish it atomically with its parameters.
3. Use **Reload query (discard unsaved edits)** to abandon the draft and refresh the saved definition/count.

The **Query access roles** checkboxes are preselected with the query's current role access. Add or clear selections as needed; saving applies the selected role set together with the definition and parameters. The query ID and enabled status are preserved. Users in selected roles receive the revised SQL/settings on their next execution. Moving a query to another team still requires removing its old role access first.

To retire a query:

1. Remove **every** role assignment through **Role access**.
2. Reload the query to confirm the assignment count is zero.
3. Select **Disable query** and check the confirmation.

You cannot disable a query that is assigned to any role. Status changes save immediately without saving form edits. To restore a disabled query, select **Enable query**, ensure its database is enabled, then grant it to the appropriate roles. Restoring a scheduled query can also restore automatic execution; review its schedule/recipients first. The application provides disabling rather than a query-deletion screen.

### 4.6 Grant or remove access

1. In **Manage queries**, select a query and use **Query access roles** to add/remove multiple named query-user roles at once, then select **Save changes**. Roles must belong to the selected database's team.
2. Alternatively, open **Role access** to audit access/history or make an immediate single-role change. Confirm the role name and team; maintainers can manage only roles in their assigned databases.
3. If using **Role access**, locate the report by database/title and ID. Check its access box to add the query to that role, or uncheck it to remove the role's query access.
4. Wait for confirmation after each immediate change. Form-based role changes take effect only when the query is saved. If a request fails, verify the displayed state before trying again; do not assume the change succeeded.
5. Ask the user to select **Refresh** in Query Library.

Only reports whose query and database are enabled may receive new role access. Existing access for disabled reports can still be removed. Unrelated role access, including those outside a maintainer's scope, is not changed. Removing access blocks subsequent requests for every member of that role, not work already in progress. Removing a maintainer's database assignment is an administrator operation and does not itself remove the role's Query Library access.

## 5. Administrator: managing the application

Administrators perform all procedures in sections 3 and 4 across all databases, plus the following account, team, role, and connection operations. A normal onboarding order is: **configure/enable database → create teams → create accounts → grant roles and assign maintainer database scope → create/test queries → grant reports → verify as each role**.

### 5.1 Create and maintain accounts

1. Open **Users & Roles** and select **New user** in **Create or edit a user**.
2. Enter a unique **Username** of 6–100 characters: letters, digits, dots, underscores, `@`, or hyphens, starting with a letter or digit.
3. If the **Password** field is shown, enter a unique password of at least 6 characters and at most **72 UTF-8 bytes**. Non-ASCII characters can occupy several bytes. Use a substantially stronger password than the minimum and share it securely.
4. Select **Create user**. New accounts start enabled and receive no roles or report grants automatically.
5. Grant application roles separately in the **Roles** section of **Users & Roles**. Assign any required maintainer database scope in the account's **Maintainer database scope** section.
6. Use **Role access** to configure which reports each named query-user role can access, then provide the application address and credentials securely.

To edit an account, select it, change the desired fields, and select **Save user**. Account editing does not grant or revoke roles. If **Reset password** is shown, leave it empty to keep the existing password; enter a new value to reset it. Existing passwords are not displayed. Maintainer database scope is managed separately from role grants and report grants.

When the catalog's `property` table has `SSO_ENABLED` set to `false`, neither password field is shown or required. Edits preserve existing passwords; new accounts created without a supplied password receive `a`, encoded using the same BCrypt encoder as sign-in. A valid password supplied directly to the API is preserved in this mode. Accounts created by older versions with random credentials require an administrator password reset; changing the creation default does not overwrite existing accounts. An operator can set `SSO_ENABLED` to `true` to expose the existing-account reset field. Missing or invalid property values retain the password fields.

When `SSO_ENABLED` is explicitly `true`, new accounts receive the initial password `a` automatically on the server, stored as a BCrypt hash. The creation form does not request or submit a password; any creation password supplied directly to the API is ignored in this mode. Existing accounts are not changed, and their optional **Reset password** field remains available with the usual password validation. **Security warning:** `a` is a weak, shared password for password-free creation in either mode, and the current password-login endpoint still accepts it. This setting does not configure external SSO or disable local password login. Missing or invalid property values do not activate this automatic password.

Username, password, and enabled-status changes invalidate existing sessions. Role grants and revocations also invalidate the affected user's session. Changing your own credentials returns you to sign-in. You cannot disable your own account or revoke your own administrator grant. Maintain a second verified administrator account for recovery; do not rely on one person or credential.

### 5.2 Manage teams and role grants

1. Administrators create/rename/disable teams in **Teams**. Maintainers can manage only teams assigned to their active maintainer role. Disabling a team retains role definitions and grants, while making scoped roles ineffective and preventing new grants to those roles.
2. Administrators select an account in **Accounts** on **Users & Roles**. Maintainers select an existing team member or find an existing account, then choose a named role belonging to one of their teams. Maintainers cannot assign global Administrator roles or change account credentials/status. Users may hold multiple roles through separate grant records.
3. The role-grant history lists current and revoked grants within the administrator's or maintainer's scope. Select **Revoke** only for an active grant. Revocation is recorded rather than deleting the grant row; the user's session is invalidated. The final enabled administrator grant cannot be revoked.
4. A maintainer's database-management scope is inherited from the maintainer role's team. Query-user role access is defined separately in **Role access** and is inherited by every user granted that role. Maintainers can grant/revoke those team roles only for teams they maintain.

### 5.3 Disable, restore, and audit accounts

1. In **Users & Roles**, select the account and confirm its identity.
2. Select **Disable user** to block login and invalidate current sessions, or **Enable user** to restore login eligibility.
3. Verify the status. These buttons save immediately and do not save unsaved account edits. Disabling retains the account ID and report grants.
4. Review **Active / inactive history**, using **Refresh history** if needed.

History lists Active/Inactive intervals with From/Until timestamps in **UTC**, the actor, and the event type. **Present** is the current interval. A migration baseline establishes known state only from the migration onward; earlier history is unknown. Repeating an unchanged status does not add an interval. Direct database changes can appear as **System / database operator**. The screen cannot edit/delete history or delete accounts.

Disabling an account does **not** stop background report schedules: those belong to queries and run without an initiating user. Stop the relevant query's automation separately if required.

### 5.4 Add or update a report database

The installer must provision the target database/read-only account and install a trusted JDBC JAR under the backend working directory's `lib` folder first. Administrators and maintainers cannot upload/install driver JARs through this screen. Maintainers can manage connections only for the active team shown in the top banner and must use an administrator-configured enabled JDBC driver. The active team is assigned automatically when a maintainer creates a database; there is no team choice in the maintainer form.

1. Open **Databases** and select **New database**. For an existing/migrated registration, select that record instead of creating a duplicate.
2. Enter the **Title**, **JDBC URL**, read-only **Database username**, and **Password**. Keep passwords out of URLs.
3. Select an enabled **JDBC driver** from the configured list. The owning team is selectable by administrators; for maintainers it is fixed to the active team and assigned automatically.
4. Select **Add database**. A new registration starts disabled.
5. Select **Enable database** using the saved details, then test a known read-only report through **Manage queries → Preview**.

**Enable database validates the driver/class and its acceptance of the URL; it is not a network-connectivity test.** A real preview is needed to verify database login, schema/table permissions, and SQL compatibility.

For an existing connection, edit and select **Save database** before enabling. A blank edit password preserves the saved password. Use **Clear the saved password** only for an intentional passwordless connection. Passwords are never displayed back to the browser.

Use **Refresh databases** after the installer adds/removes JARs. An unavailable saved path remains marked **unavailable**, not silently substituted. Ask the installer to restore it or choose a valid installed JAR. Replacing a driver already loaded requires a backend restart.

Connection passwords are recoverable catalog data, not login-password hashes. Restrict administrator access and protect the catalog/backups. Driver code runs with application privileges; use only operator-approved JARs.

### 5.5 Disable or restore a database

1. Open **Databases**, select the registration, and confirm its title/code.
2. Select **Disable database** to block new library actions, downloads, manual emails, editor previews, and scheduled executions for all of its queries.
3. Verify the status. The action is immediate and uses saved connection details; it does not save form edits. Already-running work may finish.
4. To restore service, save correct connection settings, review scheduled recipients, select **Enable database**, and test a report.

Queries, schedules, user grants, and maintainer assignments remain intact. Enabling can make both interactive and background work eligible again. Database status is a broad operational control, not a replacement for per-user access management.

## 6. Troubleshooting and support

| Symptom | Normal next action |
| --- | --- |
| Invalid username/password or unexpectedly returned to login | Check supplied credentials; sign in again after expiry/changes. Ask an administrator about disabled status or password reset. |
| Expected query is missing | Reset search and Refresh. Have the maintainer check the individual grant and both query/database statuses. |
| Parameter validation error | Correct the named field, required values, bounds, range endpoints, or format. Ask the maintainer to explain report-specific rules. |
| “This action is not permitted” | Refresh; permissions/scope may have changed. Do not bypass the screen or reuse stale requests. |
| Query returned no rows | Check filters and business dates; a valid report can return an empty dataset. |
| Truncation warning | Narrow filters or discuss report design/global limits with the maintainer and installer. Do not treat the file as a complete dataset. |
| Database operation failed or timed out | Record report/action/time; ask the maintainer/installer to check source connectivity, SQL, permissions, and execution-log availability. |
| Query cannot be disabled | Remove every assignment, including disabled users, and Reload query to refresh the count. |
| Maintainer sees no manageable database | Ask an administrator to assign the intended database and check its enabled state. |
| Email queued but not received | Ask operations to check the external delivery worker/queue; queued does not mean sent. Avoid duplicate manual runs. |
| No JDBC JARs or unavailable driver | Ask the installer to check the backend working directory and `lib` files, then Refresh databases. |

For support, provide your username, the application version from the footer, report title/ID, database title, action, time (with time zone), and the displayed error. Do not include passwords or sensitive result data. Explain if an email submission had an uncertain outcome before requesting a retry.

**Audit distinction:** account active/inactive history is available to administrators in Users. Query execution history has no browser screen or public history API; authorized database operators inspect `twenty_twenty.query_execution_log`. It records SQL execution, not email delivery or export success. An `IN_PROGRESS` record after a restart means no final outcome was recorded, not necessarily that the query is still running.
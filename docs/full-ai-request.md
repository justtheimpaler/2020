# Full AI Request to Develop the App

This is a record of the entire list of request used to develop the app. It was used with GPT-Luna 6.1. It consumed AI credits for about $30 total.

---

Please create a project with title "20/20" using an Angular 21 frontend and a Spring Boot 4 with Java 25 backend, that has a primary PostgreSQL database (at jdbc:postgresql://192.168.56.200:5418/data with username user1 and password pass1) that stores queries, and also a variable number of secondary databases where those queries will be run. The two initial secondary databases are at jdbc:postgresql://192.168.56.200:5418/accounting with username user2 and pass2 and at jdbc:postgresql://192.168.56.200:5418/sales with username user3 and password pass3. Consider that more database can be added in the future.

Once a user is logged in, the list of queries he has access to shows up. They are separated in groups per database, and in three columns within each group. Each query includes the buttons to preview, produce a CSV, produce an XLSX, or to send an email, that could be present or absent according to the query configuration. Use FastExcel to generate XLSX.

Once an interactive query is selected, please ask for the list of parameters to the user. Once the user clicks on "run" validate the parameters according to the validation rules, and if it passes, then run the query by applying parameters to it; never implement SQL Injection to add the parameters.

Add three more queries in each secondary database. Add a user with zero queries. Add a user with three queries in one database, and another with 4 queries in the other database.

Add a search box to search queries by title or description. Include a "reset" icon to clear this filter.

Please use a more compact web design to save screen real state. Use border colors that are more visible. The current ones are too faint. In the main page remove the database icon and use the database title with the foreground, background, and accent colors speficied in the query_database table; add some fancy design to it with shadow and/or embossing, if possible.

Add all the queries to the demo user.

Please replace the email sending functionality. Instead save the emails to be sent in the "email" database located at jdbc:postgresql://192.168.56.200:5418/email with username emailuser1 and password emailpass1.

Please add icons to the buttons to preview, CSV, XLSX, and queue emails.

Please add distinct colors to the icons in the buttons, so it's easier to spot them.

Use orange for the CSV icon.

Change the button from "Queue email" to "Send email".

Please change the Preview section art so it's easy to see that it's a separate section.

Please include the version number of the app in the screen.

Please make the CSV icon less red and more orange.

I added the column "automated" to the saved_query table and the column query_automated to the query_parameter table. Please adapt the app

Please rename the column automated and query_automated to scheduled and query_scheduled. Also, please add the column cron_schedule in the saved_query table that will have a cron expression that can be used by the Quartz library to run the query automatically and send emails.

Please change the "Interactive" badge with a "Parameters" badge. Use orange color for the parameters badge. The Parameters badge should only show up for queries that have parameters. Query 204 in the database does not have parameters, so it shouldn't have the parameters badge.

Please add an boolean admin property in the user table to identify which users are administrators. Add the parameter type boolean, represented by a checkbox in the screen.

For the admin users, add a screen where they can assign and remove queries to users. Also, add a screen to create a new query; it should include the ability to add parameters to it.

Add the ability for admins to edit existing queries. Admins should also be able to disable queries only if they are not in use. Admins should be able to add enabled queries to users; disabled queries cannot be added to users.

When in the admin pages, use a light red background instead of the plain light blue to ensure the user knows these operations are risky.

The light red is good, but I want it only in the furthermost background are, not the rest of the pages.

In the admin pages the main border of the work area should be red as well.

To configure the scheduling instead of offering the cron pattern as an open field, please add simpler fields to choose the scheduling including a selection or range for each of: day of the month, hour, minute, weekday (starting on Monday), and month. For the hour and minute, also consider periodic scheduling every N units. Change the database field to accommodate these options as necessary.


To configure the scheduling instead of offering the cron pattern as an open field, please add simpler fields to choose the scheduling including a selection or range for each of: day of the month, hour, minute, weekday (starting on Monday), and month. For the hour and minute, also consider periodic scheduling every N units. Change the database field to accommodate these options as necessary.

When selecting specific values in the scheduling section, use a list of checkboxes with all the possible options. For the day of the month, arrange them in three columns; for the hour of the day arrange them in 4 columns; for the minute arrange them in 4 columns; for the weekday arrange them in one column.

In the scheduling section remove the range option for day of the month, hour, minute, month, and weekday. When selecting minutes use 5 columns.

Remove the allow_email column from the saved_query table. If a saved query is scheduled it's assumed it will be sent over email. Add an extra column to specify the attachment type (CSV or XLSX).

Remove the columns allow_preview, allow_csv, allow_xlsx, allow_email from the table saved_query. It's assumed that preview, CSV, and XLSX are always allowed. Send email is only allowed when the query is scheduled.

If the query is scheduled it must have a valid cron_schedule. Also, change the minute selection to multiple of 5 minutes only and remove the other ones; use 4 columns for the minutes.

Remove the "Email automation" field; the schedule should always be set if the query is scheduled.

In the month, hour and minute selection arrange the values in down columns first and then in the next columns. Add an English summary of the cron schedule right after the schedule definition.

Highlight the "Schedule summary" with a bigger font and color. In the days of the month, implement an extra option that reads "Last day of the month".

Please add the page so admins can add, modify, disable and enable users. Include tracking of enabling and disabling users, so it's possible to find out when a user was active and inactive.

Please also consider users of type manager that cannot add, modify, disable and/or enable users. Admin users can assign a set of databases to managers, that in turn can define queries and define which users can access which queries. Admins can also do all that managers can do.

In the login page place the cursor in the username field so the user can type immediately the username.

In the query library show the English summary of the scheduled queries.

The English summary of the scheduled queries in the query library is wrong. It differs from the summary in the query editor.

Please rename the manager role as maintainer.

Change the minimum length of the username and password to 6 characters instead of 12.

Please create a third secondary database inside the src/main/database folder with the theme of research and developement. It should have projects, goals, tasks, time lines and asignees. Include at least 3000 rows of data in total.

Please create a fourth secondary database inside the src/main/database folder with the theme of "baking". It should have bakeries, bakers, baking products, and baking orders. Include at least 3000 rows of data in total.

Add 4 queries for the research and development database, and 7 for the baking database in the database scripts.

Please add the missing schedules for all queries that are marked as scheduled.

Make sure the defined schedule for a query is always a valid Quartz expression.

Validate that the email recipients is a comma-separated list of email addresses. Add an extra field "CC" with second (possibly empty) list of comma-separated email addresses. Add the extra field "body" to include a short body in the email.

Please change the page that creates and edits queries so the email attributes show up only for scheduled queries.

Do not display the query parameters dialog when a query does not have query parameters.

Add the following parameter types: DATE_RANGE, DATE_TIME_RANGE, YEAR, YEAR_MONTH, YEAR_RANGE, YEAR_MONTH_RANGE, SET_OF_WEEKDAYS,HOUR, HOUR_RANGE.

Add a "Preview" button to run the query in the edit screen for saved and unsaved queries. Verify the parameters are well defined before running it. If the query reports an execution error, show this error with light yellow background instead of the data preview.

Please create a bash script that will build the whole application (frontend and backend) into a single spring boot jar deployable. Just focus in the Bash script creation.

In the Query Library page add a clock icon to the email schedule for queries that are scheduled.

Add a new column called query_color in the saved_query table and add an icon that precedes each query with a query icon of that color. Set different colors for each query. When creating a query offer a color that hasn't been used in that database but allow the maintainer to change it from a palette of 40 colors.

Please change the query_column in the saved_query table to be an id that references the table color. The latter has the color spec as a rbg with hexa values.

For the query color selection use a dropdown instead. Place the actual color in the dropdown alongside the rgb value.

Keep the light blue background color for the Query Library page, but change the other three background colors so they are clearly distinctive.

When running a preview in the query library page add a message to indicate the preview is at the bottom of the page.

Put the message right by the Preview button since it's not visible at the top of the page.

Show a message while the query is running for the buttons that run the query.

Place the messages for the Preview, CSV, XLSX, and Run Now buttons below the buttons.

Show the message while running for at least 1 second.

Create a table to log all query executions, including sucessful and failed ones. If a query does not complete, it should be saved anyway as "in progress". Include the start timestamp, the end timestamp (if any), the user that ran it, and if it's an interactive execution or a scheduled one.

Change the database_code in the query_execution_log table to database_id (as a foreign key) and username to user_id, also as a foreign key. Add indexes to all foreign keys in the database.

Make the secondary databases configurable and discoverable in the query_database table. Move the database URL, username, and password properties from the configuration file to the query_database table. Also add the JDBC driver location as an extra column in that table. Load the JDBC driver if the database is active, but do not load a driver twice if multiple databases use the same one. Add an extra page to add, disable, and enable databases that only the admin user can use. If a database is disabled all its queries should not be allowed to run interactively nor scheduled.

Consider that the JDBC driver can only be available in the "lib" subfolder (or any of its subfolders) and the driver_location column should be a path relative to the "lib" subfolder.

Please add the driver_class column for each database in the query_database table, that should be used when loading the corresponding JDBC driver. Use 'org.postgresql.Driver' for PostgreSQL and 'com.mysql.cj.jdbc.Driver' for MySQL.

When creating and editing a database, please use a dropdown with the relative paths of the JDBC driver jar files instead of typing the specific locations. Again, these locations are relative to the "lib" folder and jar files can be located in subfolders.

Do not suggest a driver class when creating and editing databases.


When in the admin pages, use a light red background instead of the plain light blue to ensure the user knows these operations are risky.

Use orange color in the furthermost background for the "user access" and "manage queries" pages. Use dark mode for the furthermost background of the "Users" and "Databases" pages.

Please write the user manual for all three roles on how they would normally do their operation and use. Write a separate installation manual that assumes the application is already built; this one is for a person who will be installing and preparing the application to be used.

Please change the user page so it doesn't ask for the user password when creating or editing a user, if the property "SSO_ENABLED" is set to false.

Show the error details in the console and in the page when a database cannot be enabled. Will help diagnosing bad URLs, usernames, or passwords. When in SSO_ENABLED mode set the password of new users behind the scenes to "a".

When going back to the login page, please clear the username.

Add a servlet that responds to the url "/ssologin" that receives the parameter "username", authenticates it by initiating a new session, and redirects to the main page. This servlet only operates when SSO is enabled. Focus only on creating the code and exclude other tasks such as documentation. The endpoint verification will be done later using SAML authentication. For now, just add the servlet.

Add a badge next to the tagline in the page header. Get the value for that badge from the property 'APP_BADGE' in the table property.

Please log an error when a database connection fails. When enabling a database, please check the connection to it is successful.

Add two new types of parameters: STRING_SELECT_ONE_RADIO and NUMERIC_SELECT_ONE_RADIO. They will allow the user to select one value from a list of values using a radio button. The list of values is specified as a comma-separated list of values when defining the parameter. Add two more parameter types STRING_SELECT_ONE_DROPDOWN and NUMERIC_SELECT_ONE_DROPDOWN similar to the ones before but in this case using a dropdown instead of a radio button.

Please display the query preview as an overlay.

In the preview add a button to copy the data, including headers, to the clipboard with tabular format. Use the typical copy icon instead of the button with the "Copy Data" text. For the copy icon, remove the button border and just keetp the icon. Apart from copying the data in TSV format to the clipboard, please also copy it in HTML format.

Add two new types of parameters: STRING_SELECT_MANY and NUMERIC_SELECT_MANY. They will allow the user to select one or more values from a list of values using a checkbox for each value. The list of values is specified as a comma-separated list of values when defining the parameter.

Edit the build.sql and clean.sql at src/main/database/main and rename the table app_user as user, query_database as database, and saved_query as query. Also change the script to consider the tables are in the public schema.

Change all references to the table app_user for "user", query_database for "database", and saved_query for "query"; all three enclosed in double quotes.

The database table was separated into two tables in the build.sql and clean.sql scripts, and in the running database: the jdbc_driver table that stores the driver properties, and the database table that references it. Please add a new page to define JDBC Drivers, only accessible by the admin users. Change the database page to select JDBC drivers as a dropdown; only allow enable JDBC drivers.

Remove the database config_code column. In the databases and JDBC drivers pages add a clone button. The initial values for dropdowns such as "Select a user", "New query", "New user", "New database", and "New JDBC driver" should be enclosed in "---".

Rename the button "Manage queries" as "Queries"; the main title of the page should be "Define Queries". Change the title of the page from "Manage databases" to "Manage Databases". Change the title of the page from "Manage JDBC drivers" to "Manage JDBC Drivers". In the Queries page add some margin between the buttons "Reload Query" and "Clone as new query". In the  Databases page move the "Clone as new database" button so becomes the second in the line. In the  JDBC Drivers page move the "Clone as new JDBC Driver" button so it becomes the second in the line.

In the JDBC Drivers page add some margin between the buttons "Disable JDBC Driver" and "Clone as new JDBC Driver". Add a a field hint that says "Generic name of the database type, such as PostgreSQL, Oracle, DB2, MySQL, etc.". In the admin pages change the color of the main border to the the default color (the initial one).

Use dark mode for the furthermost background of the "JDBC Drivers" page.


The database was modified in the build.sql and clean.sql scripts, and in the running database: the tables "team" and "grant" were added, and the table profile was modified. All roles now granted and revoked are recorded in the "grant" table, for all roles (admin, maintainer, and reporter). Please add a new page to manage teams only available to admin roles, and another page to grant/revoke roles, also available to admin roles only.

The database was modified in the build.sql and clean.sql scripts, and in the running database: the database table now has a foreign key to the team table to ensure that a database belongs to a team. Also, the maintainer_database table was removed; now the maintainers of a database are solely determined by the grant of the user to the team.

Database diagram:

```bash
                                       property

                                 user                          jdbc-driver
                                   ^                                ^
                                   |                                |
    profile_status_history ---> profile ------------> team <--- database ---> color
                                   ^                    ^           ^           ^
                                   |                    |           |           |
                                 grant ---> role <––– access –––> query --------'
                                                                  ^   ^
                                                                  |   |
                                                          parameter   query_execution_log


```
\* Only a QUERY USER role_grant can be referenced by an access entry.

The unique constraint (id, team_id) was added to the database table. The team_id column was added to the query table and a foreign key (database_id, team_id) was added to the query table to point to the database table. The unique constraint (id, team_id, role) was added to the role_grant table. The access table has a new foreign key to role_grant, and also another foreign key to the table query. Please update the app according to these changes.

The relationship between user and role_grant has changed. The table role_grant was separated in two: grant and role. Role now has a name and defines the access for the role. Users have a M:N relationship with roles using the grant table.

Add a page available to the TEAM MAINTAINER role that shows a summary of the team, including a list of databases (enabled and disabled), a list of users that can run queries in it (enabled and disabled), and a list of queries (enabled and disabled). The list of queries should include the title of the query, if it's a scheduled one, the database it runs on, statistics per query to show how many times a query has been run in the last 7 days, last 30 days, and all time; sort by the 7-day count descending. The default preview size was increased from 1000 to 10000. Please update the app accodingly. Also, please add a search box in the Preview window to search matching rows by text; include a "reset" icon to clear this filter. Also, allow the data to be sorted in this window by clicking in the column names.

Permissions:

- ADMIN:
    - Teams: adds/enables/disables teams across the entire application
    - JDBC Drivers: adds/enables/disables JDBC drivers across the entire application
- TEAM MAINTAINER:
    - Roles: will add/enable/disable team maintainers roles and query user roles for this team only
    - Grants: will grant/revoke this team's roles to a user. It won't tell if the user already exists or not, but will only manage the grants. The user's password is never manager here.
    - Databases: will create, enable/disable databases in this team only.
    - Queries: will create, enable and disable queries; all queries belong to a database in the current team only. For each query grant/revoke access to roles, that are for this team only.
- QUERY USER:
    - Runs predefined queries for all teams they have access to.

The role "admin" adds/enables/disables teams and JDBC drivers across the entire application. The role "team maintainer" can add/enable/disable team maintainer roles and query user_roles for this team only; it cannot manage admin users. It can also grant and revoke a role of the current team to any user. When granting a role to a user, the latter may need to be created if not listed; this is transparent to the team maintainer who won't know if the user had already been created by another team's maintainer or not. The user's password is never managed here and should set with value "a". This role also adds/enables/disables databases, but only in the current team. This role also adds/enables/disables queries that belong to a database in the current team only. This role can also grant/revoke query access in the current team for roles in the current team. The role "query user" can run predefined queries for all teams they have access to.

### Current

```
User:        --          --          --           --           enabled
JDBC Driver: --          --          --           --           enabled
Team:        created_by  created_at  modified_by  modified_at  enabled
Database:    --          --          --           --           enabled
Role:        --          created_at  --           modified_at  enabled
Grant:       granted_at  --          revoked_at   --           --
Access:      --          --          --           --           --
Query:       --          --          --           --           enabled
```

### Planned

```
User:        created_by  created_at  modified_by  modified_at  enabled
JDBC Driver: created_by  created_at  modified_by  modified_at  enabled
Team:        created_by  created_at  modified_by  modified_at  enabled
Database:    created_by  created_at  modified_by  modified_at  enabled
Role:        created_by  created_at  modified_by  modified_at  enabled
Grant:       granted_by  granted_at  revoked_by   revoked_at   --
Access:      added_by    added_at    removed_by   removed_at   --
Query:       created_by  created_at  modified_by  modified_at  enabled
```

The tables user, jddc_driver, database, role, grant, access, and query were modified to add auditing fields such as created_by, created_at, modified_by, modified_at, enabled, granted_by, granted_at, revoked_by, and revoked_at, added_by, added_at, removed_by, removed_at. Please modify the application code accordingly.


Rename the page "Users & Roles" as "Users". After the list of team users, consider a dropdown with the option "--- New User ---" and the list of existing users. When new user is selected ask for the username and then add a section to grant roles for him. When an existing user is selected just include the section to grant roles to him. Below that section show the list of roles for the user, with their details and the ability to revoke the role.

There can be only one Team Maintainer role per team. The database was modified by adding a unique index to ensure this rule. Rename the page "Roles & Access" as "Roles" with main title "Roles". This page should create, enable, and disable roles. For each role it should allow to add and remove query access.

In the Roles page add a separation between the input box for the role name and the button "Create Role". This button is not working properly; when I click on it doesn't add the role.

In the Roles page the "Role Type" dropdown should only appear for admin users. Team Maintainers can only create Query User roles.

In the Roles page the Team Maintainer role should be listed in the role definitions table only for admin users. In this table, add the columns created_by (as the username), created_at, modified_by (as the username), modified_at, and status. Remove the team column. A role can be given access to a query only when it doesn't have it already; this access can later be removed. Behind the scenes, once the access is removed the access data row in the database cannot be updated anymore; if the access needs to be added again, this will be done using a new database row. In the query access section show only one row per query; in it remove the status column and include the columns added_by (as the username) and added_at columns; also, in this table, add a button that will show the history (as a modal window) of when the query was added and removed for the role.

In the Roles page remove the legend "Role type: QUERY USER" at the right of the role name to be created. I cannot readd a query to a role once it has been removed from it. Behind the scenes, to add the query again to the role, that should be done using a brand new database row in the access table.

Swap the position of the buttons Roles an Queries. Change the title of the Databases page to "Manage Team Databases"; in this page change "Title" to "Name". Change the title of the Roles page to "Manage Team Roles".

Change the title of the Databases page to "Manage Team's Databases". Change the title of the Roles page to "Manage Team's Roles".

Change the title of the Queries page to "Manage Team's Queries".

The database has been changed by adding the team_id column in the user table. Non admin users should always belong to a team. Let's redo the Users page. Start the page with the "Add user" section that will add non admin users to the current team; this will only ask for the username to create the user in this team. The username must be unique within the team but can show up in another team as well. Then it will have the "Users roles" section where it will list all the users added to this team with a comma-separated list of roles granted to them. Then it will have the section "Grant roles"; this section will have a dropdown to select a user in the team; once a user is selected it will list all the granted roles with their granted_by (username), granted_at columns, and a button to revoke the grant. It will also have the ability to grant a role that is not currently granted. From the database point of vew, if a role had been granted and revoked before (maybe multiple times) and it needs to be granted again, it will always use a new grant row in the grant table without overwritin an old grant row.









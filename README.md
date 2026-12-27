![2020-logo](./docs/logo.png)

# 20/20 Interactive Querying &amp; Scheduled Reporting

20/20 is an app that offers a simple web interface for end users to run predefined queries.

End users see their assigned queries grouped by database, and can choose to run any of them interactively to preview their results or to download their result in CSV or XLSX formats.

A second type of user, the maintainer users, define new queries and assign these to the end users. Maintainers have SQL knowledge to craft these queries and to define the necessary parameters they need, if any.

Finally, admin users define users and define new databases, as needed.

The web interface of this app offers a simple solution for end users to get the information they need without resorting to installing any app locally in their computers. Moreover, new queries can be added and scheduled by a maintainer without the assistance of IT personnel, making it much faster to deploy.

## Features

- A simple Query Library interface for end users that show the available queries per database so they can run them with just a few clicks
- Although it has been tested with Oracle, DB/2 LUW, PostgreSQL, MySQL, and MariaDB, it should be compatible with virtually any database using a modern JDBC driver
- Queries can be scheduled to send automated emails with the query result as an attachment
- Three user roles:
    - **End Users**: run queries
    - **Maintainers**: define queries and also assign queries to users
    - **Admin Users**: manage users and set up new databases
- The authentication mechanism include SSO (Single-Sign-On) and also traditional credentials
- All user changes events (creation, enabling/disabling, grants) are logged in the database
- Can add databases dynamically just by indicating the connection details in the admin pages
- Can add any number of queries. Queries include a title, description, a color for simple identification, their SQL, and their parameter definitions, if any.
- Queries can be run interactively to preview their result, to generate CSV, or to generate XLSX files. Previewed results can also be copied to the clipboard
- Parameters are fully safe from SQL Injection since they are always applied and never concatenated
- The built-in parameter types include:
    - STRING
    - NUMERIC
    - DATE
    - DATETIME
    - BOOLEAN
    - DATE_RANGE
    - DATE_TIME_RANGE
    - YEAR
    - YEAR_MONTH
    - YEAR_RANGE
    - YEAR_MONTH_RANGE
    - SET_OF_WEEKDAYS
    - HOUR, HOUR_RANGE
    - STRING_SELECT_ONE_RADIO
    - NUMERIC_SELECT_ONE_RADIO
    - STRING_SELECT_ONE_DROPDOWN
    - NUMERIC_SELECT_ONE_DROPDOWN
    - STRING_SELECT_MANY
    - NUMERIC_SELECT_MANY
- Queries can be scheduled to send emails with attachments. Each query can configure the email subject, the email recipients (To and CCs), and a simple body
- The scheduling interface uses a simple interface that can define complex scheduling
- All query executions are logged in the query history
- Built for Java 25 embedding Spring Boot 4, and Angular 21 interface producing a single deployable JAR file
- Open source with Apache 2.0 license so it can be used by commercial and non-commercial organizations

## Sample Interface

This is a screenshot of the application as seen by an end user:

![screen-shot](./docs/screen-shot.png)

## Manuals

- The [User Manual](./docs/USER_MANUAL.md) — normal browser operations for Users, Maintainers, and Administrators.
- The [Installation and Preparation Manual](./docs/INSTALLATION_MANUAL.md) — deploy an already-built JAR, prepare databases and access, verify the service, and enable scheduling safely. Includes the supplied `1.17.0` migration's development-connection overwrite warning.
- The [Developer's Guide](./docs/developers-guide.md) &mdash; describe the inners of the app and how to setup a development environment

## AI Request

This app was fully developed using GPT-6.1 Luna for a cost of about $30. The [Full AI Request](./docs/full-ai-request.md) shows the iterative effort based on evolving requirements.




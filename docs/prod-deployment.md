# PROD Deployment

## Part 2 - Install Software

### Install Docker & PostgreSQL Image

Follow the instructions for your OS from the docker website.

### Database Set Up

Create the PostgreSQL instance and start it up:

```bash
docker create --name postgresql18.7 -e POSTGRES_PASSWORD=rootroot -p 5418:5432 postgres:18.7

docker start postgresql18.7
```

Create the databases and service accounts:

```bash
create user user1 password 'pass1';
create database main with owner user1 template template0;
revoke connect on database main from public;

create user emailuser1 password 'emailpass1';
create database email with owner emailuser1 template template0;
revoke connect on database email from public;

create user user2 password 'pass2';
create database accounting with owner user2 template template0;
revoke connect on database accounting from public;

create user user3 password 'pass3';
create database sales with owner user3 template template0;
revoke connect on database sales from public;

create user user4 password 'pass4';
create database rd with owner user4 template template0;
revoke connect on database rd from public;

create user user5 password 'pass5';
create database baking with owner user5 template template0;
revoke connect on database baking from public;
```

### Java Set Up

Download from:

- https://jdk.java.net/archive/

Decompress it to a folder of your choice and add Java to the PATH:

```bash
vi ~/.bashrc
```

    And add:

```bash
# --- JAVA ---
export JAVA_HOME=~/apps/java
export PATH=$PATH:$JAVA_HOME/bin
```

### Prepare the Database Schemas and Core Data

To connect to the database, open an extra terminal session and set up an SSH tunnel using:

```bash
ssh <account>@<host> -L 5418:localhost:5418 -N
```

Then use the the database service account at the URL:

```bash
jdbc:postgresql://localhost:5432/main
```

Run all scripts in ecah database:

- src/main/database/main/1.0.0/build.sql
- src/main/database/email/1.0.0/build.sql
- src/main/database/accounting/1.0.0/build.sql
- src/main/database/sales/1.0.0/build.sql
- src/main/database/rd/1.0.0/build.sql
- src/main/database/baking/1.0.0/build.sql

Alternatively you can configure the `sanbox.properties` files and use debbie, as in:

- mvn debbie:build
- mvn -P email debbie:build
- mvn -P db1 debbie:build
- mvn -P db2 debbie:build
- mvn -P db3 debbie:build
- mvn -P db4 debbie:build

### Install the Application

In the PROD server:

        mkdir -p ~/prod/bin

Build the Application in DEV and copy it to PROD:

        mvn clean package
        # generates target/2020-<version>.jar
        scp target/2020-<version>.jar <acount>@<host>:~/prod/bin

Prepare the configuration file:

        vi ~/prod/application.yml

And add the content:

```yaml
spring:
  application:
    name: 20-20
  datasource:
    url: ${PRIMARY_DB_URL:jdbc:postgresql://localhost:5418/main}
    username: ${PRIMARY_DB_USERNAME:user1}
    password: ${PRIMARY_DB_PASSWORD:pass1}
    hikari:
      schema: twenty_twenty
      maximum-pool-size: 8
      connection-timeout: 5000
      data-source-properties:
        connectTimeout: 5
        socketTimeout: 35
  sql:
    init:
      mode: never
  web:
    error:
      include-message: always
      include-stacktrace: never

server:
  port: ${PORT:80}
  servlet:
    session:
      timeout: 30m
      cookie:
        http-only: true
        same-site: strict
        secure: ${SESSION_COOKIE_SECURE:false}

app:
  max-rows: 10000
  timeout-seconds: 30
  email-from: ${EMAIL_FROM:reports@example.com}
  email-database:
    url: ${EMAIL_DB_URL:jdbc:postgresql://localhost:5418/email}
    username: ${EMAIL_DB_USERNAME:emailuser1}
    password: ${EMAIL_DB_PASSWORD:emailpass1}
```

Run the Application:

        cd ~/prod && java -jar bin/2020-<version>.jar

**Note**: A cron job will need to be set up for auto restart after server crashes.

# Part 6 - Automate Restart on Reboot

Create the service script:

```bash
vi ~/prod/start-app.sh
```

And add:

```bash
#!/bin/bash

echo "[ Starting 20/20 at `date` ]"

# --- JAVA ---
export JAVA_HOME=/home/admin2020/apps/java
export PATH=$PATH:$JAVA_HOME/bin

# --- Start the Database ---
docker start postgresql18.7
sleep 15

# --- Start the application ---
nohup java -jar bin/2020-1.0.0-SNAPSHOT.jar < /dev/null >> /home/admin2020/prod/app.log 2>&1 &
echo "Application launched..."
```

Make it executable:

```bash
chmod u+x start-app.sh
```

Set up the cron job:

```bash
crontab -e
```

And add:

```bash
@reboot cd /home/admin2020/prod && nohup ./start-app.sh < /dev/null >> /home/admin2020/prod/boot.log 2>&1 &
```

Test the automatic restart by restarting the server:

```bash
sudo shutdown -r now
```

After 40 seconds the application shoud be running. The logs files are:

* `~/prod/boot.log` : registers the (re)boot sequence.
* `~/prod/app.log` : is the application log.

See the demo app running at: http://162.243.207.16:8080











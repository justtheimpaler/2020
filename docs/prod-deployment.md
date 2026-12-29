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
- src/main/database/main/1.0.1/build.sql (existing catalogs only, after 1.0.0)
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


# Part 4 - Set Up the DNS record

To point the DNS record to the new IP address follow the steps:

- Login to the domain provider (Network Solutions in this case).
- Click on "`<username>`" > "Home":

        > "Domain Name"
        Select the domain to update. If only one is available it will be already selected.
        > "Advanced Tools" > "Advanced DNS Records - Manage"
        > "Add Record" or "Edit Record":

            Type: A
            Refers to: @
            Points to: 159.203.118.91
            TTL: 2 hours
            > [Add]

It can take up to 24 hours for the record to be updated everywhere. In practice, however, it took less than 30 minutes.


# Part 5 - Set Up SSL with Let's Encrypt

## Proxy Ports 80 and 443 Using Apache Web Server with mod_proxy

Intall Apache Web Server:

        sudo apt update
        sudo apt install apache2

    Verify it's up:

        sudo systemctl status apache2
        # apache2.service - The Apache HTTP Server
        # Loaded: loaded (/lib/systemd/system/apache2.service; enabled; vendor preset: enabled)
        # Active: active (running) since Tue 2022-09-20 13:23:33 UTC; 33s ago

Enable the modules `mod_proxy` and `mod_proxy_http`:

        sudo a2enmod proxy
        sudo a2enmod proxy_http
        sudo systemctl restart apache2

Set up the virtual host:

        sudo vi /etc/apache2/sites-available/000-default.conf

And change the content to:

    <VirtualHost *:80>
        ErrorLog ${APACHE_LOG_DIR}/error.log
        CustomLog ${APACHE_LOG_DIR}/access.log combined

        ProxyPreserveHost On
        ProxyPass / http://127.0.0.1:8080/
        ProxyPassReverse / http://127.0.0.1:8080/
    </VirtualHost>

Restart the Apache server to load the new configuration:

        sudo systemctl restart apache2

**Note**: Before trying the proxy, make sure you opened port 80 in the Digital Ocean firewall.

Check the Apache proxy is working as expected by connecting from the browser:

        http://159.203.118.91:80/?engine=db2luw&SL=0303456


## Set Up SSL

* Install `snapd`:

            sudo apt update && sudo apt install -y snapd

    **Logout and login**.

    Then, install the `core` snap:

            sudo snap install core

    Test snaps are working:

            sudo snap install hello-world
            # hello-world 6.3 from Canonical✓ installed
            hello-world
            # Hello World!


    Ensure that your version of snapd is up to date:

            sudo snap install core; sudo snap refresh core

* Remove certbot-auto and any Certbot OS packages.

* Install Certbot:

            sudo snap install --classic certbot

* Prepare the Certbot command:

            sudo ln -s /snap/bin/certbot /usr/bin/certbot

* Get, Install, and Revnew certificates automatically:

```
sudo certbot --apache
Saving debug log to /var/log/letsencrypt/letsencrypt.log
Enter email address (used for urgent renewal and security notices)
 (Enter 'c' to cancel): vladimir.alarcon@empiricalsoft.com

- - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - -
Please read the Terms of Service at
https://letsencrypt.org/documents/LE-SA-v1.2-November-15-2017-w-v1.3-notice.pdf.
You must agree in order to register with the ACME server. Do you agree?
- - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - -
(Y)es/(N)o: y

- - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - -
Would you be willing, once your first certificate is successfully issued, to
share your email address with the Electronic Frontier Foundation, a founding
partner of the Let's Encrypt project and the non-profit organization that
develops Certbot? We'd like to send you email about our work encrypting the web,
EFF news, campaigns, and ways to support digital freedom.
- - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - -
(Y)es/(N)o: n
Account registered.
Please enter the domain name(s) you would like on your certificate (comma and/or
space separated) (Enter 'c' to cancel): checktheplan.com
Requesting a certificate for checktheplan.com

Successfully received certificate.
Certificate is saved at: /etc/letsencrypt/live/checktheplan.com/fullchain.pem
Key is saved at:         /etc/letsencrypt/live/checktheplan.com/privkey.pem
This certificate expires on 2022-12-19.
These files will be updated when the certificate renews.
Certbot has set up a scheduled task to automatically renew this certificate in the background.

Deploying certificate
Successfully deployed certificate for checktheplan.com to /etc/apache2/sites-available/000-default-le-ssl.conf
Congratulations! You have successfully enabled HTTPS on https://checktheplan.com

- - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - -
If you like Certbot, please consider supporting our work by:
 * Donating to ISRG / Let's Encrypt:   https://letsencrypt.org/donate
 * Donating to EFF:                    https://eff.org/donate-le
- - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - - -
$
```

## Set up HTTP to HTTPS Automatic Redirection (port 80 to 443)

Edit the Apache configuration file:

        sudo cp /etc/apache2/sites-available/000-default.conf ~/000-default.conf.old
        sudo vi /etc/apache2/sites-available/000-default.conf

And add the `ServerName` and `Redirect` entries, as in:

```
    <VirtualHost *:80>
        ErrorLog ${APACHE_LOG_DIR}/error.log
        CustomLog ${APACHE_LOG_DIR}/access.log combined

        ServerName twenty20.us
        Redirect / https://twenty20.us/

    #    ProxyPreserveHost On
    #    ProxyPass / http://127.0.0.1:8080/
    #    ProxyPassReverse / http://127.0.0.1:8080/
    #RewriteEngine on
    #RewriteCond %{SERVER_NAME} =checktheplan.com
    #RewriteRule ^ https://%{SERVER_NAME}%{REQUEST_URI} [END,NE,R=permanent]
    </VirtualHost>
```

Restart the Apache server to load the new configuration:

        sudo systemctl restart apache2

Go to the hosting provider and open port 80.

Now, test the automatic redirection. Open a browser and type:

        twenty20.us

The browser should automatically redirect to HTTPS and you should see in the address bar the new address, as in:

        https://twenty20.us







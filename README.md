# PlantPlan

PlantPlan is a web app for managing seeds, seedlings, and crops in a home garden. The interface is available in Galician and Spanish. Docker Compose runs React, Spring Boot and MySQL together on your computer.

## What works today

- Browse a crop catalog with a seasonal calendar for Galicia.
- Keep a seed bank and crop records. Sow seeds, track seedling batches, transplant to a garden, and adjust quantities to account for losses.
- View today’s weather on the dashboard and a seven-day Open-Meteo forecast for gardens with coordinates. Garden illustrations reflect the current weather and daylight.
- Sign in to access your own inventory and gardens.

Signed-in users see their sowing, transplanting, and watering reminders on the dashboard. When watering is due, PlantPlan checks the garden's recent and expected rain with Open-Meteo. Sufficient rain defers the reminder until the next day. Users can still record watering manually. The default threshold is 5 mm and can be changed through `plantplan.weather.watering-rain-threshold-mm`.

PlantPlan uses React, Vite, and Tailwind CSS on the frontend, with Java 21, Spring Boot, and MySQL on the backend.

## Get the project

Clone the repository or extract the source archive and open its project directory.

```sh
git clone https://github.com/OlallaA/plantplan.git
cd plantplan
```

## Run with Docker Compose

Install [Docker Desktop](https://docs.docker.com/desktop/) on Windows or macOS, or [Docker Engine with the Compose plugin](https://docs.docker.com/compose/install/linux/) on Linux. Start Docker and run `docker version` to check that the client can reach the server.

### 1. Set up local credentials

On PowerShell 7.4 or newer, run the setup script from the repository root to generate separate MySQL passwords and a JWT signing key. An existing `.env` is reused.

```powershell
pwsh -NoProfile -File ./scripts/setup-local.ps1
```

For manual setup, copy `.env.example` to `.env` in the repository root. Use `Copy-Item .env.example .env` in PowerShell or `cp .env.example .env` in Bash. Open `.env` and set the following values.

- Use separate passwords for `MYSQL_ROOT_PASSWORD` and `MYSQL_PASSWORD`.
- Generate a random 32-byte signing key with the command below and store its Base64 output as `PLANTPLAN_JWT_SECRET`.
- Leave `PLANTPLAN_PORT` at `5173` or choose a free port, such as `5174` if Vite is already running.

```sh
docker run --rm mysql:8.4 sh -c 'head -c 32 /dev/urandom | base64'
```

### 2. Start PlantPlan

```sh
docker compose up -d --build --wait
docker compose ps
```

On the first run, Docker downloads images and dependencies. MySQL initializes the database, Flyway creates the tables, Spring Boot loads the crop catalog and Nginx serves the frontend and forwards `/api` requests.

Open [PlantPlan](http://127.0.0.1:5173/) and check that the [health endpoint](http://127.0.0.1:5173/api/health) returns JSON containing `"status":"OK"`. If you set another port in `.env`, use it in both URLs.

### 3. Load demo data

Install [PowerShell 7](https://learn.microsoft.com/powershell/scripting/install/installing-powershell) to run the demo script on Windows, macOS, or Linux. From the repository root, run the following command, using the port you selected.

```sh
pwsh -NoProfile -File ./scripts/seed-demo.ps1 -BaseUrl http://127.0.0.1:5173
```

The script prints the demo credentials. In the web app, choose **O meu espazo → Iniciar sesión** and sign in as `demo.horta@example.test`. Try the seed bank, open the garden to see its forecast, and browse the public catalog under **Que plantar**.

### Configure the privacy notice

For a deployment that accepts real accounts, set `VITE_PRIVACY_CONTROLLER` to the
name of the responsible person or organisation and `VITE_PRIVACY_CONTACT_EMAIL`
to its public privacy contact. Set them in the Compose `.env` or pass them as
Docker build arguments for the `frontend` target. Vite includes these public
values in the frontend build, so rebuild the frontend after changing them.
With either value missing, the registration form and privacy page identify the
installation as a demo for fictional data.

Before opening registration to real users, verify the privacy text against the
actual hosting and mail services, backup retention and any international transfers.

### Send email-change confirmations

To test the complete flow locally, start the optional Mailpit service and use
fictional addresses. Open [Mailpit](http://127.0.0.1:8025/) to read both messages.
Change `MAILPIT_PORT` in `.env` if the inbox port is already in use.

```sh
docker compose -f compose.yaml -f compose.mailpit.yaml up -d --build --wait
```

Use the same Compose files when stopping this setup.

The default provider is `smtp`. For SMTP, set `SPRING_MAIL_HOST`,
`SPRING_MAIL_PORT`, `SPRING_MAIL_USERNAME`, and `SPRING_MAIL_PASSWORD` as
required by the provider. Compose enables SMTP authentication and requires
STARTTLS by default. Local tests can use an SMTP inbox such as Mailpit.

For real delivery over HTTPS, verify a sending domain in [Resend](https://resend.com/docs/dashboard/domains/introduction).
Set these variables on the backend, or in your untracked `.env` for Compose.

| Variable | Setting |
| --- | --- |
| `PLANTPLAN_EMAIL_PROVIDER` | `resend` |
| `PLANTPLAN_EMAIL_RESEND_API_KEY` | A Resend API key with sending access |
| `PLANTPLAN_EMAIL_FROM` | A sender address on the verified domain |
| `PLANTPLAN_EMAIL_PUBLIC_URL` | The public HTTPS URL of the frontend |

For SMTP, set `PLANTPLAN_EMAIL_FROM` and `PLANTPLAN_EMAIL_PUBLIC_URL` as well.
Keep the API key in the backend's environment. Confirmation links contain a
one-time token, so leave link tracking disabled for these emails.

The new address stays pending until the recipient opens the link and confirms it in PlantPlan. The link expires after 30 minutes. Successful confirmation signs the account out of existing sessions.

### Stop, restart, or troubleshoot

```sh
docker compose down
docker compose up -d --build --wait
docker compose logs --tail=80 db backend frontend
```

The `mysql-data` volume stores data between runs. MySQL creates the database user when the volume is first initialized. If you later change `MYSQL_PASSWORD`, update the database user’s password in MySQL as well. The web app is published on the local address `127.0.0.1`.

### Update and roll back

Deploy the application images separately from the MySQL volume. Keep the last
working image tags and the signing key available. Before deploying a schema
change, take a database backup and verify that it restores into a separate
database. After deploying, check `/api/health` and sign in to confirm that
existing records are available. If an application update fails, redeploy the
previous images with the same database and signing key. A change that is
incompatible with the previous schema also needs a database recovery plan.

Flyway runs the scripts in `src/main/resources/db/migration` in order, and
Hibernate validates the schema on startup. For an existing installation created
before Flyway, take a backup and test the upgrade on a separate restored copy.
Once you verify that its schema matches `V1__initial_mysql_schema.sql`, set
`SPRING_FLYWAY_BASELINE_ON_MIGRATE=true` for the first startup only. This records
version 1 for the existing schema. Remove the setting after the startup succeeds.
A schema older than version 1 must first be upgraded to that schema on the test
copy. MySQL volumes with an empty database apply version 1 automatically.

#### Verify a MySQL backup with Docker Compose

Run the following on the source Compose project, from the repository root.
Replace the example backup path with a private location outside the repository.
Avoid schema changes while the dump is running.

```sh
docker compose exec -T db sh -c 'export MYSQL_PWD="$MYSQL_PASSWORD"; exec mysqldump --protocol=TCP -h 127.0.0.1 -u "$MYSQL_USER" --single-transaction --no-tablespaces --set-gtid-purged=OFF --skip-add-drop-table --result-file=/tmp/plantplan-backup.sql "$MYSQL_DATABASE"'
docker compose cp db:/tmp/plantplan-backup.sql /path/to/private/plantplan-backup.sql
```

Use a separate Compose project and a private environment file for the restore.
Choose a `PLANTPLAN_PORT` distinct from the source app. Start **only MySQL**
first, so the schema stays empty until the dump is imported. The restore
command checks that the database has no tables before importing the dump.

```sh
docker compose -p plantplan-restore --env-file /path/to/private/restore.env up -d --wait db
docker compose -p plantplan-restore --env-file /path/to/private/restore.env cp /path/to/private/plantplan-backup.sql db:/tmp/plantplan-backup.sql
docker compose -p plantplan-restore --env-file /path/to/private/restore.env exec -T db sh -c '
  export MYSQL_PWD="$MYSQL_PASSWORD"
  client() { mysql --protocol=TCP -h 127.0.0.1 -u "$MYSQL_USER" "$@"; }
  count=$(client -NBe "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE()" "$MYSQL_DATABASE") || exit 1
  [ "$count" = 0 ] || exit 2
  client "$MYSQL_DATABASE" < /tmp/plantplan-backup.sql'
docker compose -p plantplan-restore --env-file /path/to/private/restore.env up -d --build --wait
```

Sign in to the restored instance and verify a known garden, crop and stock
quantity. Keep the backup private because it contains account and garden data.

## Deploy an academic demo on Railway

Use a single Railway project and environment with services named `MySQL`,
`Backend`, and `Frontend`. Give only `Frontend` a public HTTPS domain.

1. Add MySQL with a persistent volume. Use a database account with access to
   PlantPlan's database. Keep MySQL on the private network.
2. Connect `Backend` to the repository root. Railway can use the root `Dockerfile`.
   Set `PORT=8080`, add a fresh `PLANTPLAN_JWT_SECRET` and configure the database
   variables below using the MySQL service's private connection details. Set the
   deploy health check to `/api/health`.
3. Connect `Frontend` to the repository root. Set `RAILWAY_DOCKERFILE_PATH` to
   `docker/frontend.Dockerfile`, set `PORT=8080` and point
   `PLANTPLAN_BACKEND_ORIGIN` at the private backend. Set the deploy health check
   to `/api/health` and the public domain's target port to the frontend port.
   Nginx serves the app and forwards `/api` on the same origin. Give the backend
   origin no trailing slash or path.

| Service | Variable | Setting |
| --- | --- | --- |
| Backend | `SPRING_DATASOURCE_URL` | `jdbc:mysql://${{MySQL.MYSQLHOST}}:${{MySQL.MYSQLPORT}}/${{MySQL.MYSQLDATABASE}}` |
| Backend | `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` | Credentials for the application database account. If the template provides this account, reference `${{MySQL.MYSQLUSER}}` and `${{MySQL.MYSQLPASSWORD}}`. |
| Frontend | `PLANTPLAN_BACKEND_ORIGIN` | `http://${{Backend.RAILWAY_PRIVATE_DOMAIN}}:${{Backend.PORT}}` |
| Frontend | `PLANTPLAN_CLIENT_IP_SOURCE` | `railway`, so Nginx uses Railway's edge client IP for login limits |
| Backend | `PLANTPLAN_LOGIN_TRUSTED_PROXY` | `true` when the service is private and receives requests only through PlantPlan's Nginx |

Use test accounts for an academic demo. Configure the backend with the
Resend variables above to demonstrate delivery to an inbox. Railway allows
outbound SMTP on Pro and higher plans. After deployment, check the homepage,
`/api/health`, a direct catalog link, a signed-in forecast and the confirmation
link received at the new address. Verify that a redeploy keeps previously saved
inventory. Before changing the schema, make a MySQL volume backup in the
service's [Backups tab](https://docs.railway.com/volumes/backups). Use a logical
dump to rehearse restoring into a separate environment.

## Manual setup for development

Use a **JDK 21** with `JAVA_HOME` configured, **Node.js 22.12 or later** with npm, and **MySQL 8**. An internet connection is needed to download dependencies and get live forecasts. PowerShell 7 is optional for loading demo data.

### 1. Prepare MySQL

Connect with a MySQL administrator account using `mysql -u root -p` or MySQL Workbench. Replace `YOUR_MYSQL_PASSWORD` with a password of your choice. If you already have a user with access to this database, use that user’s credentials in the next step.

```sql
CREATE DATABASE IF NOT EXISTS plantplan CHARACTER SET utf8mb4;
CREATE USER 'huerto_user'@'localhost' IDENTIFIED BY 'YOUR_MYSQL_PASSWORD';
GRANT ALL PRIVILEGES ON plantplan.* TO 'huerto_user'@'localhost';
```

### 2. Start the API

From the repository root, set the MySQL credentials and the JWT signing key. Adjust `SPRING_DATASOURCE_URL` if MySQL is listening on a different host or port. Spring requires `PLANTPLAN_JWT_SECRET` to contain valid Base64 that decodes to at least 32 bytes. The examples generate a suitable key.

**Windows with PowerShell 7.4 or later**

```powershell
$env:SPRING_DATASOURCE_URL = 'jdbc:mysql://localhost:3306/plantplan'
$env:SPRING_DATASOURCE_USERNAME = 'huerto_user'
$env:SPRING_DATASOURCE_PASSWORD = Read-Host 'MySQL password' -MaskInput
$env:PLANTPLAN_JWT_SECRET = [Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
$env:SERVER_ADDRESS = '127.0.0.1'
.\mvnw.cmd spring-boot:run
```

**macOS or Linux with Bash and OpenSSL**

```bash
export SPRING_DATASOURCE_URL='jdbc:mysql://localhost:3306/plantplan'
export SPRING_DATASOURCE_USERNAME='huerto_user'
read -r -s -p 'MySQL password: ' SPRING_DATASOURCE_PASSWORD
export SPRING_DATASOURCE_PASSWORD
export PLANTPLAN_JWT_SECRET="$(openssl rand -base64 32)"
export SERVER_ADDRESS='127.0.0.1'
sh ./mvnw spring-boot:run
```

Keep this terminal open. Spring Boot listens on `127.0.0.1` by default. Flyway initializes an empty schema and Spring Boot loads the catalog. The [API health endpoint](http://127.0.0.1:8080/api/health) should return JSON containing `"status":"OK"`.

For an existing installation that may have used the former repository default, generate a fresh key, set `PLANTPLAN_JWT_SECRET` in its startup environment (or in the Compose `.env`), and restart the backend. Signing key rotation invalidates existing tokens, so users must sign in again. On subsequent restarts, reuse the securely stored replacement key to keep existing tokens valid until they expire.

### 3. Start the frontend

In a second terminal, from the repository root:

```sh
cd frontend
npm ci
npm run dev
```

Open [PlantPlan](http://127.0.0.1:5173/). Vite serves the frontend on port 5173 and forwards API requests to Spring Boot on port 8080.

### 4. Load demo data

With the API running, open a third terminal in the repository root and run:

```sh
pwsh -NoProfile -File ./scripts/seed-demo.ps1
```

Sign in using the credentials printed by the script. On a fresh installation, the demo gardens have coordinates so you can try the live forecast.

### Troubleshoot the manual setup

| Symptom | What to check |
| --- | --- |
| Spring Boot fails to start | Check that MySQL is running and that the password matches the database user. |
| The page loads, but the catalog or inventory does not | Check that [the API through Vite](http://127.0.0.1:5173/api/health) returns JSON. If it returns HTML, restart Vite from the `frontend` directory. |
| The dashboard shows sample data | Sign in with one of the demo accounts. The session is stored in the browser tab. |
| The forecast is unavailable | Check that the garden has coordinates and that Spring can reach Open-Meteo. |

## Tests

From the repository root, run `.\mvnw.cmd test` on Windows or `sh ./mvnw test` on macOS and Linux. Backend integration tests use an in-memory H2 database.

```sh
cd frontend
npm run lint
npm test
npm run build
```

For interactive API documentation, set `PLANTPLAN_API_DOCS_ENABLED=true` in
the backend environment, or in `.env` when using Compose, and recreate the
backend. Open `/swagger-ui/index.html` on the local app URL. The OpenAPI schema
is at `/v3/api-docs`. Protected operations use a JWT obtained from login. API
documentation is disabled by default, including in the Railway setup.

See the [frontend notes in Spanish](frontend/README.md) for more detail on the interface and API routes.

## Author

Olalla Álvarez Troncoso. [GitHub](https://github.com/OlallaA) · [LinkedIn](https://linkedin.com/in/olalla-alvarez-troncoso)

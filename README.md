# GigFinder - Home Services Platform

A full-stack web app connecting clients with verified skilled workers for household and
construction jobs. It has three parts:

- **Backend**: Spring Boot REST API + WebSocket notifications (`src/`)
- **Customer app**: React app for clients and workers (`frontend/`)
- **Admin panel**: React app for admins (`admin/`)

## 🚀 Quick Start

### Prerequisites
- Java 17 or newer
- Maven 3.9+
- Node.js 18+
- PostgreSQL 14+ (only for the `postgres` profile; local development uses in-memory H2)

Or only Docker with Compose v2: see [Run with Docker](#run-with-docker).

### Run locally
```bash
./start-all.sh          # macOS/Linux
start-all.bat           # Windows (runs run.ps1)
```
Or start each part yourself:
```bash
mvn spring-boot:run                      # backend on http://localhost:8081 (dev profile)
cd frontend && npm install && npm run dev   # customer app on http://localhost:5173
cd admin && npm install && npm run dev      # admin panel on http://localhost:5174
```

`mvn spring-boot:run` and the start scripts use the **`dev`** profile unless you pick another
one (`SPRING_PROFILES_ACTIVE` or `-Dspring-boot.run.profiles=...`). A packaged jar has no
default: it refuses to start unless `dev` or `postgres` is chosen, so a server can't end up on
the throwaway dev database by accident. The `dev` profile gives you:
- an in-memory H2 database (PostgreSQL mode), reset on every restart
- the H2 console at http://localhost:8081/h2-console (JDBC URL `jdbc:h2:mem:gigfinder`, user `sa`)
- OTP codes written to the backend log (there is no SMS provider yet)
- online payments that succeed without charging anyone (test mode)
- these demo accounts:

| Role   | Email            | Password    | Phone      |
|--------|------------------|-------------|------------|
| Admin  | `admin@test.com` | `admin1234` | 7000000000 |
| Client | `user@test.com`  | `secret12`  | 7000000001 |

The demo accounts exist only in `dev`; never use these passwords anywhere else. To try the
worker side, register a worker in the customer app and approve them in the admin panel.

### Run with PostgreSQL
Create an empty database, then:
```bash
export DB_URL=jdbc:postgresql://localhost:5432/gigfinder
export DB_USERNAME=gigfinder
export DB_PASSWORD=...
export JWT_SECRET=...          # at least 32 random characters
mvn spring-boot:run -Dspring-boot.run.profiles=postgres
```
Flyway creates the schema on first start. The `cloud` profile is an alias for `postgres`.

| Variable | Needed | Purpose |
|----------|--------|---------|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | `postgres` profile | Database connection |
| `JWT_SECRET` | outside `dev` | Signs login tokens. Startup fails without it. |
| `PAYOUT_ENCRYPTION_KEY` | for withdrawals | 32 random bytes, base64 (`openssl rand -base64 32`). Encrypts workers' bank and UPI details. Without it, withdrawals are switched off. |
| `ADMIN_EMAIL`, `ADMIN_PHONE`, `ADMIN_PASSWORD` | optional | Creates the first admin on a fresh database. The password needs at least 12 characters. |
| `CORS_ALLOWED_ORIGINS` | optional | Comma-separated browser origins (default: `http://localhost:5173,http://localhost:5174`). `run.ps1` sets it to the ports it picked. |
| `DB_POOL_MAX_SIZE` | optional | Database connections per server (default 10). Also `DB_POOL_CONNECTION_TIMEOUT_MS`, `DB_POOL_MAX_LIFETIME_MS`, `DB_POOL_LEAK_DETECTION_MS`. |
| `CACHE_TYPE`, `REDIS_HOST`, `REDIS_PORT` | optional | Cache in memory (default) or in Redis; see [Performance and monitoring](#-performance-and-monitoring). |

### Run with Docker
```bash
cp .env.example .env    # then fill in at least DB_PASSWORD and JWT_SECRET
docker compose up -d --build
```
This starts PostgreSQL, the API and both web apps:

| What | Address |
|------|---------|
| Customer app | http://localhost:5173 |
| Admin panel | http://localhost:5174 |
| API | http://localhost:8081 (status: `/actuator/health`) |

Each web app is served by nginx (`frontend/nginx.conf`, `admin/nginx.conf`), which also passes
`/api` and `/ws` to the API, so the browser talks to one address. The database and uploaded
files are kept in Docker volumes; `docker compose down -v` deletes them. To get an admin
account, set `ADMIN_EMAIL`, `ADMIN_PHONE` and `ADMIN_PASSWORD` in `.env` before the first start.

### Tests
```bash
mvn test
```
This includes `PostgresSchemaTest`, which runs every migration against a real PostgreSQL
server (an embedded binary, no Docker needed) and checks the entities against the result.
The Docker image build skips the tests, so run them before building it.

## 🎯 Features

### Core
- **Accounts**: JWT login for clients, workers and admins. Public sign-up is limited to clients and workers.
- **Phone login (OTP)**: for existing clients and workers. Codes expire after 5 minutes, allow 5 attempts and are never returned by the API.
- **Job lifecycle**: OPEN → ASSIGNED → IN_PROGRESS → COMPLETED.
  - Only verified workers can accept jobs, at most 5 a day.
  - To finish a job, the worker uploads a proof photo and enters a 6-digit completion code. The client sees that code under the job in their dashboard and shares it once they're happy with the work.
- **Worker verification**: in the worker dashboard's *Profile & verification* tab, workers upload their Aadhaar card and an address proof (or a driving licence or passport), enter their Aadhaar number and submit. Admins open the documents in the admin panel and approve or reject. Only verified workers who aren't banned appear in searches and get job alerts.
- **Ratings**: after completion, the client and the worker can each rate the other once. Worker averages come straight from the stored ratings.
- **Reports**: either side of a job can report the other with the Report button on the job; admins review the reports.
- **Notifications**: a notification bell with unread count, plus live pop-ups over WebSocket. Each user receives only their own notifications.
- **Contact page**: messages go to the admin panel (*Messages*), where admins reply by email. Limited to 5 messages an hour per address.

### Matching and Instant Hire
- **Worker profile**: skills, experience, service radius and location, set in the *Profile & verification* tab.
- **Availability toggle**: workers switch themselves online or offline.
- **New-job alerts**: when a job is posted, available verified workers whose service radius covers the job's location are notified, nearest first, preferring matching skills.
- **Instant Hire**: a client can mark a job *urgent*. Nearby available workers get an "Urgent job near you" alert at once, urgent jobs are listed first, and the client sees how many workers were alerted.
- **Radius search**: nearby open jobs for workers, and *Available near me* on the Services page for clients.

### Payments and wallet
- **Paying for a job**: once a job is completed, the client pays for it from their dashboard and the amount is credited to the worker's wallet in the same step.
- **Payment gateway**: none is connected yet. In `dev`, payments succeed without charging anyone (test mode). Elsewhere, online payment answers *not available* until a gateway is added (`app.payments.simulated-gateway-enabled` must stay `false` on a real server).
- **Wallet**: balance and a full transaction history (earnings, withdrawals, refunds).
- **Withdrawals**: a worker requests a payout to a UPI id or bank account; the money is held at once. An admin sends it by bank transfer or UPI and records the bank reference (UTR) in the admin panel's *Payouts* page, or rejects it, which returns the money. Account details are stored encrypted.
- **Not built yet**: adding money to the wallet (disabled until a gateway exists), UPI or card collection, and automatic bank payouts. These need a payment provider account (e.g. Razorpay, Cashfree).

### Admin panel
- **Dashboard**: users, workers, jobs and revenue, jobs posted per day over the last 14 days, top-rated workers, the busiest areas (job demand by location, each linking to a map) and open user reports.
- **Workers**: pending verifications with their documents; approve or reject.
- **Users**: ban and unban. Bans take effect immediately: the user is signed out on their next request and can't log in again. Admin accounts can't be banned.
- **Reports**, **Payouts** and **Messages** pages; job reassignment and category management.
- Only admins can create, edit or remove service packages; signed-in users can browse them.

### Languages
The customer app's interface comes in **English, Hindi, Marathi, Bengali and Tamil**; pick one
with the language button in the navigation bar. The choice is remembered, and first-time
visitors get their browser's language if it's one of these. Translated: navigation, home
page, login, registration, both dashboards, job cards and the worker directory. Other pages,
server messages and job categories are in English. The translations haven't been reviewed by
native speakers yet; they live in `frontend/src/lib/messages.ts`.

## 🛠 Technical Stack

**Backend:** Spring Boot 3.3, Spring Security (JWT, BCrypt), Spring Data JPA/Hibernate,
Flyway, PostgreSQL (H2 for local development), HikariCP, Spring Cache, Spring Boot Actuator,
STOMP over SockJS.

**Frontend:** React 18, TypeScript, Vite, Tailwind CSS, React Router, Axios.

**Deployment:** Docker, Docker Compose, nginx.

### Database schema
Flyway owns the schema (`src/main/resources/db/migration`, plus Java migrations in
`src/main/java/db/migration`). Hibernate only validates the entities against it
(`ddl-auto=validate`), so any entity change needs a new migration.

## 📈 Performance and monitoring
- **Health checks**: `GET /actuator/health` is public (`UP`/`DOWN`, for load balancers and Docker), with `/actuator/health/liveness` and `/readiness`. Admins also see the database and disk checks.
- **Metrics**: `GET /actuator/metrics` (JVM, HTTP requests, database pool) and `/actuator/info` (version), admins only.
- **Connection pooling**: HikariCP, configured in the `postgres` profile (pool size, timeouts, leak detection; see the variables above).
- **Caching**: category lists are cached with Spring's cache abstraction and cleared when an admin changes a category. The cache is in memory by default. To share it between several servers, add `spring-boot-starter-data-redis` to `pom.xml` and set `CACHE_TYPE=redis`, `REDIS_HOST` and `REDIS_PORT`.
- **Database indexes** on the common lookups: jobs by status and location, workers by location and verification, payments, notifications, wallet history and contact messages.

## 📊 API Endpoints (main ones)

### Authentication
- `POST /api/auth/register`: sign up (CLIENT or WORKER)
- `POST /api/auth/login`: email and password login (also used by the admin panel)
- `POST /api/auth/send-otp`, `POST /api/auth/verify-otp`: phone login for existing accounts

### Jobs
- `GET /api/jobs`: open jobs. `GET /api/jobs/me`: your own jobs
- `POST /api/jobs`: create a job (client); `"urgent": true` for Instant Hire
- `PUT /api/jobs/{id}/accept`: accept (verified worker)
- `PUT /api/jobs/{id}/start`: start (assigned worker)
- `GET /api/jobs/{id}/completion-code`: the completion code (that job's client only)
- `PUT /api/jobs/{id}/complete`: complete, with body `{"otp": "<code>"}` (assigned worker)
- `POST /api/jobs/{id}/rating`: rate a completed job
- `POST /api/jobs/reports`: report the other person on a job (`jobId`, `reason`)
- `GET /api/jobs/nearby?latitude=&longitude=&radiusKm=`, `GET /api/jobs/worker/nearby`: radius search

### Workers
- `GET /api/workers`, `GET /api/workers/available?latitude=&longitude=&radiusKm=`: public lists of verified workers (no contact or ID details)
- `GET /api/workers/{id}`: public profile of one verified worker
- `GET /api/workers/me`, `POST /api/workers`: own profile (Aadhaar and PAN are shown masked)
- `PUT /api/workers/availability`: go online or offline
- `GET /api/workers/me/documents`: your uploaded documents
- `PUT /api/workers/verification`: submit for verification (`aadhaarNumber`, optional `panNumber`; needs an Aadhaar card and an address proof uploaded first)

### Files
- `POST /api/upload/document` (`documentType`: `AADHAAR_CARD`, `ADDRESS_PROOF`, `PAN_CARD`, `DRIVING_LICENSE`, `PASSPORT`, ...), `/job-image`, `/job-proof`: JPG, PNG, WEBP or PDF, up to 10 MB, only for your own profile or job
- `GET /api/files/{name}`: an uploaded file, for admins, the worker it belongs to, or the client and worker of its job

### Payments and wallet
- `POST /api/payments`, `PUT /api/payments/{id}/process`: pay for a completed job (test mode only, see above)
- `GET /api/payments/gateway`: whether online payment is available
- `GET /api/payments/client`, `GET /api/payments/worker`: your payments
- `GET /api/wallet/balance`, `GET /api/wallet/transactions`
- `POST /api/wallet/withdraw`: `{"amount", "upiId"}` or `{"amount", "accountHolder", "accountNumber", "ifsc"}`
- `POST /api/wallet/add-money`: disabled until a payment gateway is added

### Other
- `POST /api/contact`: send a message to the admins (no login needed)
- `GET /api/categories`: service categories

### Admin (ADMIN role)
- `GET /api/admin/dashboard`, `GET /api/admin/users`, `GET /api/admin/workers/pending`
- `POST /api/admin/workers/{id}/approve`, `POST /api/admin/workers/{id}/reject`
- `POST /api/admin/users/{id}/ban`, `POST /api/admin/users/{id}/unban`
- `GET /api/admin/jobs/heatmap?days=`, `GET /api/admin/workers/leaderboard`
- `GET /api/admin/fraud/reports?status=`, `PUT /api/admin/fraud/reports/{id}/status`
- `GET /api/admin/payouts?status=`, `POST /api/admin/payouts/{id}/paid`, `POST /api/admin/payouts/{id}/reject`
- `GET /api/admin/contact-messages?status=`, `PUT /api/admin/contact-messages/{id}/status`

A Postman collection with the basics is in `postman/`.

## 🔒 Security
- **Passwords**: hashed with BCrypt. Login errors don't reveal whether an email is registered.
- **Login tokens**: JWTs signed with a configurable secret (`JWT_SECRET`), with role-based access for CLIENT, WORKER and ADMIN.
- **Ownership checks**: payments, uploads, files, schedules, ratings and completion codes are limited to the people on that job.
- **Private data**: password hashes, Aadhaar and PAN numbers are never serialized from the database objects. Workers' payout accounts are encrypted (AES-GCM).
- **Content Security Policy**: both web apps only run their own scripts (a `<meta>` tag in production builds and an nginx header); API responses can't load anything or be framed.
- **Input validation** on the server, and parameterized queries throughout.
- **Rate limits**: OTP requests and attempts, and Contact messages.
- **CORS**: limited to the configured origins.
- **H2 console**: available only in `dev`.

## 🚀 Deployment
With Docker, see [Run with Docker](#run-with-docker). Without Docker:
1. Create a PostgreSQL database and set the variables above (`JWT_SECRET` is required).
2. Build the backend: `mvn clean package`, then run `java -jar target/*.jar --spring.profiles.active=postgres`
   (or set `SPRING_PROFILES_ACTIVE=postgres`). Without a profile the jar stops at startup with a message saying so.
3. Build both apps: `npm run build` in `frontend/` and `admin/`, then serve each `dist/` folder.
4. Put nginx in front: `frontend/nginx.conf` and `admin/nginx.conf` are ready to use. Change
   `backend:8081` to where the API runs; they forward `/api` and `/ws` (WebSocket) and send the
   security headers.

## 📝 License
MIT: see [LICENSE](LICENSE).

## 🤝 Contributing
1. Fork the repository
2. Create a feature branch
3. Commit your changes, with tests (`mvn test`, and `npm run build` for the web apps)
4. Push the branch and open a pull request

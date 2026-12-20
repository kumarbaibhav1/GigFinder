# GigFinder - Home Services Platform

A full-stack web app connecting clients with verified skilled workers for household and
construction jobs. It has three parts:

- **Backend**: Spring Boot REST API + WebSocket notifications (`src/`)
- **Customer app**: React app for clients and workers (`frontend/`)
- **Admin panel**: React app for admins (`admin/`)

## 🚀 Quick Start

### Prerequisites
- Java 21
- Maven 3.9+
- Node.js 18+
- PostgreSQL 14+ (only for the `postgres` profile; local development uses in-memory H2)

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
- OTP codes are written to the backend log (there is no SMS provider yet)
- these demo accounts:

| Role   | Email            | Password    | Phone      |
|--------|------------------|-------------|------------|
| Admin  | `admin@test.com` | `admin1234` | 7000000000 |
| Client | `user@test.com`  | `secret12`  | 7000000001 |

The demo accounts exist only in `dev`; never use these passwords anywhere else.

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
| `ADMIN_EMAIL`, `ADMIN_PHONE`, `ADMIN_PASSWORD` | optional | Creates the first admin on a fresh database. The password needs at least 12 characters. |
| `CORS_ALLOWED_ORIGINS` | optional | Comma-separated browser origins (default: `http://localhost:5173,http://localhost:5174`). `run.ps1` sets it to the ports it picked. |

### Tests
```bash
mvn test
```
This includes `PostgresSchemaTest`, which runs every migration against a real PostgreSQL
server (an embedded binary, no Docker needed) and checks the entities against the result.

## 🎯 Features

### Core
- **Accounts**: JWT login for clients, workers and admins. Public sign-up is limited to clients and workers.
- **Phone login (OTP)**: for existing clients and workers. Codes expire after 5 minutes, allow 5 attempts and are never returned by the API.
- **Job lifecycle**: OPEN → ASSIGNED → IN_PROGRESS → COMPLETED.
  - Only verified workers can accept jobs, at most 5 a day.
  - To finish a job, the worker uploads a proof photo and enters a 6-digit completion code. The client sees that code under the job in their dashboard and shares it once they're happy with the work.
- **Worker verification**: workers upload documents (Aadhaar, PAN, etc.) and admins approve or reject them.
- **Ratings**: after completion, the client and the worker can each rate the other once. Worker averages come straight from the stored ratings.
- **Notifications**: a notification bell with unread count, plus live pop-ups over WebSocket. Each user receives only their own notifications.

### Matching
- **Radius search**: nearby open jobs (`/api/jobs/nearby`) and nearby available workers (`/api/workers/available`).
- **Availability toggle**: workers switch themselves online or offline.

### Payments and wallet
- **Payment records**: a client creates a payment for their job and marks it paid. Payment processing is **simulated**: no payment gateway is connected yet.
- **Wallet**: balance and withdrawals work. **Adding money is disabled** (it returns 501), because without a gateway nothing confirms the money was paid. Set `app.wallet.unverified-topup-enabled=true` only for local testing.
- **Not built yet**: UPI collection, real bank payouts and a wallet transaction history.

### Admin panel
- Platform statistics, pending worker verifications, user ban/unban, job reassignment, fraud reports and category management.
- Bans take effect immediately: the user is signed out on their next request and can't log in again. Admin accounts can't be banned.
- Only admins can create, edit or remove service packages; signed-in users can browse them.
- The job location heatmap and worker leaderboard are API-only for now (no admin screen yet).

### Planned
- **Multiple languages** (English, Hindi, Marathi, Bengali, Tamil). There is a language selector component, but it isn't wired in and has no translations yet.

## 🛠 Technical Stack

**Backend:** Spring Boot 3.3, Spring Security (JWT, BCrypt), Spring Data JPA/Hibernate,
Flyway, PostgreSQL (H2 for local development), STOMP over SockJS.

**Frontend:** React 18, TypeScript, Vite, Tailwind CSS, React Router, Axios.

### Database schema
Flyway owns the schema (`src/main/resources/db/migration`). Hibernate only validates the
entities against it (`ddl-auto=validate`), so any entity change needs a new migration file.

## 📊 API Endpoints (main ones)

### Authentication
- `POST /api/auth/register`: sign up (CLIENT or WORKER)
- `POST /api/auth/login`: email and password login (also used by the admin panel)
- `POST /api/auth/send-otp`, `POST /api/auth/verify-otp`: phone login for existing accounts

### Jobs
- `GET /api/jobs`: open jobs
- `POST /api/jobs`: create a job (client)
- `PUT /api/jobs/{id}/accept`: accept (verified worker)
- `PUT /api/jobs/{id}/start`: start (assigned worker)
- `GET /api/jobs/{id}/completion-code`: the completion code (that job's client only)
- `PUT /api/jobs/{id}/complete`: complete, with body `{"otp": "<code>"}` (assigned worker)
- `POST /api/jobs/{id}/rating`: rate a completed job
- `GET /api/jobs/nearby?latitude=&longitude=&radiusKm=`: radius search

### Workers
- `GET /api/workers`, `GET /api/workers/available`: public worker lists (no contact or ID details)
- `GET /api/workers/{id}`: public profile of one verified worker
- `GET /api/workers/me`, `POST /api/workers`: own profile (Aadhaar and PAN are shown masked)
- `PUT /api/workers/availability`: toggle availability

### Uploads
- `POST /api/upload/document`, `/job-image`, `/job-proof`: JPG, PNG, WEBP or PDF, up to 10 MB, only for your own profile or job

### Payments and wallet
- `POST /api/payments`, `PUT /api/payments/{id}/process`: create and settle (simulated) a payment
- `GET /api/wallet/balance`, `POST /api/wallet/withdraw`
- `POST /api/wallet/add-money`: disabled until a payment gateway is added

### Admin (ADMIN role)
- `GET /api/admin/dashboard`, `GET /api/admin/workers/pending`
- `POST /api/admin/workers/{id}/approve`, `POST /api/admin/workers/{id}/reject`
- `POST /api/admin/users/{id}/ban`, `POST /api/admin/users/{id}/unban`
- `GET /api/admin/jobs/heatmap`, `GET /api/admin/workers/leaderboard`, `GET /api/admin/fraud/reports`

A Postman collection with the basics is in `postman/`.

## 🔒 Security
- **Passwords**: hashed with BCrypt. Login errors don't reveal whether an email is registered.
- **Login tokens**: JWTs signed with a configurable secret (`JWT_SECRET`), with role-based access for CLIENT, WORKER and ADMIN.
- **Ownership checks**: payments, uploads, schedules, ratings and completion codes are limited to the people on that job.
- **Private data**: password hashes, Aadhaar and PAN numbers are never serialized from the database objects.
- **CORS**: limited to the configured origins.
- **H2 console**: available only in `dev`.

## 🚀 Deployment
1. Create a PostgreSQL database and set the variables above (`JWT_SECRET` is required).
2. Build the backend: `mvn clean package`, then run `java -jar target/*.jar --spring.profiles.active=postgres`
   (or set `SPRING_PROFILES_ACTIVE=postgres`). Without a profile the jar stops at startup with a message saying so.
3. Build both apps: `npm run build` in `frontend/` and `admin/`, then serve each `dist/` folder.
4. Put a reverse proxy (e.g. Nginx) in front. It should forward `/api` and `/ws` (WebSocket) to the backend on port 8081.

## 📝 License
No license has been chosen yet.

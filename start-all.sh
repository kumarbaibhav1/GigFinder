#!/bin/bash
# Starts the backend, the customer app and the admin panel for local development.
# The backend uses the "dev" profile (in-memory H2) unless SPRING_PROFILES_ACTIVE is set,
# e.g. SPRING_PROFILES_ACTIVE=postgres ./start-all.sh (see README for the DB_* variables).

set -e
ROOT="$(cd "$(dirname "$0")" && pwd)"
PROFILE="${SPRING_PROFILES_ACTIVE:-dev}"

# Prefer a local Maven in tools/ (setup scripts put one there), else the one on PATH.
if [ -x "$ROOT/tools/apache-maven-3.9.9/bin/mvn" ]; then
    MVN="$ROOT/tools/apache-maven-3.9.9/bin/mvn"
else
    MVN="mvn"
fi

echo "========================================"
echo "    GigFinder - Startup Script"
echo "========================================"
echo

cleanup() {
    echo
    echo "Stopping all services..."
    kill $BACKEND_PID $FRONTEND_PID $ADMIN_PID 2>/dev/null
    echo "All services stopped."
    exit 0
}
trap cleanup SIGINT SIGTERM

for app in frontend admin; do
    if [ ! -d "$ROOT/$app/node_modules" ]; then
        echo "Installing $app dependencies..."
        (cd "$ROOT/$app" && npm install --no-progress)
    fi
done

echo "[1/3] Starting backend (profile: $PROFILE) on port 8081..."
(cd "$ROOT" && "$MVN" -q spring-boot:run -Dspring-boot.run.profiles="$PROFILE") &
BACKEND_PID=$!

echo "    Waiting for backend to start..."
sleep 20

echo "[2/3] Starting customer app on port 5173..."
(cd "$ROOT/frontend" && npm run dev -- --port 5173) &
FRONTEND_PID=$!

echo "[3/3] Starting admin panel on port 5174..."
(cd "$ROOT/admin" && npm run dev -- --port 5174) &
ADMIN_PID=$!

echo
echo "Access URLs:"
echo "    Backend API:    http://localhost:8081"
if [ "$PROFILE" = "dev" ]; then
    echo "    H2 Console:     http://localhost:8081/h2-console  (JDBC URL: jdbc:h2:mem:gigfinder)"
fi
echo "    Customer app:   http://localhost:5173"
echo "    Admin panel:    http://localhost:5174"
echo
echo "Press Ctrl+C to stop all services"

wait

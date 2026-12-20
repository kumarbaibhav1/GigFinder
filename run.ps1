Write-Host "Starting GigFinder services with automatic port handling..."

$ErrorActionPreference = 'Stop'

function Ensure-Maven {
  try { & mvn -v | Out-Null; return "mvn" } catch {
    $tools = Join-Path $PSScriptRoot "tools"
    $existing = Get-ChildItem $tools -Directory -Filter "apache-maven-*" -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $existing) { throw "Maven not found. Run setup-laptop.ps1 or install Maven." }
    return (Join-Path $existing.FullName "bin\mvn.cmd")
  }
}

function Get-FreePort {
  param([int]$preferred)
  try {
    $listener = [System.Net.Sockets.TcpListener]::new('127.0.0.1', $preferred)
    $listener.Start(); $listener.Stop(); return $preferred
  } catch {
    $tcp = New-Object System.Net.Sockets.TcpListener([System.Net.IPAddress]::Loopback,0)
    $tcp.Start(); $port = ($tcp.LocalEndpoint).Port; $tcp.Stop(); return $port
  }
}

function Kill-ProcessOnPort {
  param([int]$port)
  $conns = netstat -ano | Select-String ":$port\s" | ForEach-Object { ($_ -split "\s+")[-1] } | Sort-Object -Unique
  # ($PID is PowerShell's own read-only process id, so the loop variable needs another name.)
  foreach ($procId in $conns) { if ($procId -and $procId -ne '0') { Stop-Process -Id $procId -Force -ErrorAction SilentlyContinue } }
}

$BACKEND_PORT = Get-FreePort -preferred 8081
Kill-ProcessOnPort -port $BACKEND_PORT
$FRONTEND_PORT = Get-FreePort -preferred 5173
$ADMIN_PORT = Get-FreePort -preferred 5174

# Everything below reaches the three apps through environment variables, which the
# windows started with Start-Process inherit.
$env:BACKEND_URL = "http://localhost:$BACKEND_PORT"   # Vite proxies /api and /ws here
$env:PORT = $FRONTEND_PORT                            # customer app (frontend/vite.config.ts)
$env:ADMIN_PORT = $ADMIN_PORT                         # admin panel (admin/vite.config.ts)
$env:SERVER_PORT = $BACKEND_PORT                      # Spring Boot's server.port
# The backend rejects browser requests (and WebSocket connections) from other origins,
# so tell it the ports the two apps actually got.
$env:CORS_ALLOWED_ORIGINS = "http://localhost:$FRONTEND_PORT,http://localhost:$ADMIN_PORT"
# Profile "dev" (in-memory H2) unless SPRING_PROFILES_ACTIVE says otherwise,
# e.g. $env:SPRING_PROFILES_ACTIVE="postgres" (needs the DB_* variables, see README).
$SpringProfile = if ($env:SPRING_PROFILES_ACTIVE) { $env:SPRING_PROFILES_ACTIVE } else { "dev" }
$env:SPRING_PROFILES_ACTIVE = $SpringProfile

Write-Host "Backend on $BACKEND_PORT (profile $SpringProfile) | Frontend on $FRONTEND_PORT | Admin on $ADMIN_PORT"

$mvn = Ensure-Maven

# Each app gets its own window ("cmd /k" keeps it open, so errors stay readable).
# The outer pair of quotes around the Maven command is stripped by cmd itself; it keeps a
# Maven path with spaces in it working.
Start-Process -FilePath "cmd.exe" -WorkingDirectory $PSScriptRoot `
  -ArgumentList "/k `"`"$mvn`" -q -DskipTests spring-boot:run`""

Start-Sleep -Seconds 5

# --strictPort: fail loudly instead of drifting to a port the backend's CORS list doesn't allow.
Start-Process -FilePath "cmd.exe" -WorkingDirectory (Join-Path $PSScriptRoot "frontend") `
  -ArgumentList "/k npm install --no-progress --legacy-peer-deps && npm run dev -- --port $FRONTEND_PORT --strictPort"

if (Test-Path (Join-Path $PSScriptRoot "admin/package.json")) {
  Start-Process -FilePath "cmd.exe" -WorkingDirectory (Join-Path $PSScriptRoot "admin") `
    -ArgumentList "/k npm install --no-progress --legacy-peer-deps && npm run dev -- --port $ADMIN_PORT --strictPort"
}

Start-Sleep -Seconds 3
Start-Process "http://localhost:$FRONTEND_PORT"
if ($SpringProfile -eq "dev") { Start-Process "$env:BACKEND_URL/h2-console" }
Write-Host "All services starting. Close the spawned windows to stop." -ForegroundColor Green

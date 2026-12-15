#!/usr/bin/env bash
set -euo pipefail
export MSYS_NO_PATHCONV=1 MSYS2_ARG_CONV_EXCL='*'

HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/../../../.." && pwd)"
DB="ash_shots"
DB_LOGIN="ash_shots_app"
PORT=8089
SHUTDOWN_PORT=8006
STATE="${SHOTS_HOME:-${TMPDIR:-/tmp}/ash-shots}"

die() { echo "instance.sh: $1" >&2; exit 1; }
win() { cygpath -m "$1"; }
winb() { cygpath -w "$1"; }
sqlq() { sqlcmd -E -C -b -I -f 65001 -Q "$1"; }
sqlf() { sqlcmd -E -C -b -I -f 65001 -d "$DB" -i "$(winb "$1")"; }

case "$STATE" in
  */ash-shots) ;;
  *) die "SHOTS_HOME must end with /ash-shots (got $STATE)" ;;
esac

tomcat_source() {
  if [ -n "${CATALINA_HOME:-}" ]; then
    echo "$CATALINA_HOME"
    return
  fi
  local props="$ROOT/nbproject/private/private.properties"
  [ -f "$props" ] || die "set CATALINA_HOME to a Tomcat 9 directory"
  node -e 'const fs=require("fs");const l=fs.readFileSync(process.argv[1],"utf8").split(/\r?\n/).find(x=>x.startsWith("j2ee.server.home="));if(!l)process.exit(1);process.stdout.write(JSON.parse("\""+l.slice(17)+"\""))' "$(win "$props")" \
    || die "no j2ee.server.home in $props; set CATALINA_HOME"
}

tomcat_env() {
  if [ -z "${JAVA_HOME:-}" ]; then
    JAVA_HOME="$(java -XshowSettings:properties -version 2>&1 | sed -n 's/^ *java.home = //p' | tr -d '\r')"
  fi
  local name
  for name in $CONFIG_OVERRIDES; do
    unset "$name"
  done
  export JAVA_HOME
  export CATALINA_HOME="$(winb "$STATE/tomcat")"
  export CATALINA_BASE="$CATALINA_HOME"
  export AISTUDYHUB_CONFIG="$(winb "$STATE/app.properties")"
}

port_open() { (exec 3<>"/dev/tcp/127.0.0.1/$1") 2>/dev/null; }

CONFIG_OVERRIDES="AISTUDYHUB_CONFIG AI_ENABLED APP_HTTPS DB_PASSWORD DB_POOL_MAX DB_POOL_MAX_WAIT_MS DB_POOL_MIN_IDLE DB_URL DB_USER DEV_SEED_PASSWORD DEV_SEED_TEST_USERS GEMINI_API_KEY GEMINI_BASE_URL GEMINI_CONNECT_TIMEOUT_MS GEMINI_MAX_HISTORY_CHARS GEMINI_MAX_HISTORY_MESSAGES GEMINI_MAX_RESPONSE_BYTES GEMINI_MODEL GEMINI_READ_TIMEOUT_MS LOG_LEVEL MAX_DEPOSIT PAGE_SIZE_MAX PREMIUM_PERIOD_DAYS REMEMBER_ME_DAYS SCHEDULER_PERIOD_SECONDS SESSION_TIMEOUT_MINUTES SMTP_HOST SMTP_PASSWORD SMTP_PORT SMTP_TIMEOUT_MS SMTP_USER STORAGE_DIR JAVA_OPTS CATALINA_OPTS JAVA_TOOL_OPTIONS JDK_JAVA_OPTIONS CLASSPATH"

random_hex() { node -e 'process.stdout.write(require("crypto").randomBytes(9).toString("hex"))'; }

drop_db() {
  sqlq "IF DB_ID('$DB') IS NOT NULL BEGIN ALTER DATABASE [$DB] SET SINGLE_USER WITH ROLLBACK IMMEDIATE; DROP DATABASE [$DB]; END; IF EXISTS (SELECT 1 FROM sys.server_principals WHERE name = '$DB_LOGIN') DROP LOGIN [$DB_LOGIN];" >/dev/null
}

up() {
  command -v sqlcmd >/dev/null || die "sqlcmd not found"
  command -v javac >/dev/null || die "javac not found"
  command -v node >/dev/null || die "node not found"
  local mixed
  mixed="$(sqlcmd -E -C -h -1 -W -Q "SET NOCOUNT ON; SELECT CAST(SERVERPROPERTY('IsIntegratedSecurityOnly') AS INT)" | head -1 | tr -d '\r ')"
  [ "$mixed" = "0" ] || die "SQL Server accepts Windows logins only; enable mixed mode authentication first"
  [ ! -e "$STATE" ] || die "$STATE exists; run 'instance.sh down' first"
  if port_open "$PORT" || port_open "$SHUTDOWN_PORT"; then
    die "port $PORT or $SHUTDOWN_PORT is in use; stop whatever listens there first"
  fi

  local source
  source="$(tomcat_source)"
  [ -f "$source/bin/catalina.bat" ] || die "no Tomcat at $source"

  mkdir -p "$STATE/tomcat" "$STATE/webapp/WEB-INF/classes" "$STATE/storage"
  for d in bin lib conf; do cp -r "$source/$d" "$STATE/tomcat/$d"; done
  rm -rf "$STATE/tomcat/conf/Catalina"
  mkdir -p "$STATE/tomcat/logs" "$STATE/tomcat/temp" "$STATE/tomcat/work" "$STATE/tomcat/webapps"
  rm -f "$STATE/tomcat/bin/setenv."*
  sed -i "s/port=\"8080\"/port=\"$PORT\"/; s/port=\"8005\"/port=\"$SHUTDOWN_PORT\"/" "$STATE/tomcat/conf/server.xml"
  grep -q "port=\"$PORT\"" "$STATE/tomcat/conf/server.xml" || die "could not set the HTTP port in the copied server.xml"
  grep -q "port=\"$SHUTDOWN_PORT\"" "$STATE/tomcat/conf/server.xml" || die "could not set the shutdown port in the copied server.xml"

  local cp="$(win "$ROOT/web/WEB-INF/lib")/*;$(win "$STATE/tomcat/lib")/*;$(win "$STATE/tomcat/bin/tomcat-juli.jar")"
  find "$ROOT/src/java" -name '*.java' | while read -r f; do win "$f"; done > "$STATE/srcs.txt"
  javac --release 8 -encoding UTF-8 -nowarn -cp "$cp" -d "$(win "$STATE/webapp/WEB-INF/classes")" "@$(win "$STATE/srcs.txt")"
  cp -r "$ROOT/web/." "$STATE/webapp/"
  mv "$STATE/webapp" "$STATE/tomcat/webapps/AIStudyHub"

  drop_db
  sed "s/ai_study_hub/$DB/g" "$ROOT/ASH_Database.sql" > "$STATE/schema.sql"
  sqlcmd -E -C -b -I -f 65001 -i "$(winb "$STATE/schema.sql")" >/dev/null

  local db_password app_password
  db_password="$(random_hex)"
  app_password="Ash-$(random_hex)"
  sqlq "CREATE LOGIN [$DB_LOGIN] WITH PASSWORD = '$db_password', CHECK_POLICY = OFF; USE [$DB]; CREATE USER [$DB_LOGIN] FOR LOGIN [$DB_LOGIN]; ALTER ROLE db_owner ADD MEMBER [$DB_LOGIN];" >/dev/null

  cat > "$STATE/app.properties" <<EOF
DB_URL=jdbc:sqlserver://localhost:1433;databaseName=$DB;${SHOTS_DB_OPTS:-encrypt=true;trustServerCertificate=true;}
DB_USER=$DB_LOGIN
DB_PASSWORD=$db_password
SMTP_USER=unused@example.invalid
SMTP_PASSWORD=unused
AI_ENABLED=false
STORAGE_DIR=$(win "$STATE/storage")
DEV_SEED_TEST_USERS=true
DEV_SEED_PASSWORD=$app_password
APP_HTTPS=false
EOF

  (
    tomcat_env
    nohup cmd /c "$(winb "$STATE/tomcat/bin/catalina.bat") run" > "$STATE/tomcat.log" 2>&1 &
  )

  local code=""
  for _ in $(seq 1 90); do
    code="$(curl -s -o /dev/null -w '%{http_code}' "http://localhost:$PORT/AIStudyHub/login.jsp" || true)"
    [ "$code" = "200" ] && break
    sleep 2
  done
  if [ "$code" != "200" ]; then
    tail -60 "$STATE/tomcat.log" >&2
    die "the application did not start; log above"
  fi

  while read -r key fixture; do
    mkdir -p "$STATE/storage/$(dirname "$key")"
    cp "$HERE/fixtures/$fixture" "$STATE/storage/$key"
  done < "$HERE/fixtures/files.txt"
  sqlf "$HERE/seed.sql"

  cat > "$STATE/env.sh" <<EOF
export SHOTS_BASE=http://localhost:$PORT/AIStudyHub
export SHOTS_PASSWORD=$app_password
EOF
  echo "up: source $STATE/env.sh, then run the capture"
}

down() {
  if [ -d "$STATE/tomcat" ] && [ -f "$STATE/app.properties" ]; then
    (tomcat_env; cmd /c "$(winb "$STATE/tomcat/bin/catalina.bat") stop" >/dev/null 2>&1 || true)
    sleep 5
  fi
  drop_db || true
  rm -rf "$STATE" || echo "could not remove $STATE completely; delete it by hand" >&2
  echo "down: done"
}

case "${1:-}" in
  up) up ;;
  down) down ;;
  *) die "usage: instance.sh up|down" ;;
esac

#!/bin/sh
set -eu

export CODEGEN_JDBC_URL=jdbc:postgresql://127.0.0.1:5432/ordering_codegen
export CODEGEN_DB_USERNAME=ordering_codegen
export CODEGEN_DB_PASSWORD=ordering_codegen_build_only
codegen_data=/tmp/ordering-codegen-data
codegen_password=/tmp/ordering-codegen-password

cleanup() {
    gosu postgres pg_ctl -D "$codegen_data" -m fast -w stop || true
    rm -rf "$codegen_data" "$codegen_password"
}
trap cleanup EXIT
trap 'exit 1' HUP INT TERM

install -d -o postgres -g postgres -m 700 "$codegen_data"
printf '%s\n' "$CODEGEN_DB_PASSWORD" > "$codegen_password"
chown postgres:postgres "$codegen_password"
chmod 600 "$codegen_password"
gosu postgres initdb -D "$codegen_data" --username="$CODEGEN_DB_USERNAME" \
    --pwfile="$codegen_password" --auth-local=trust --auth-host=scram-sha-256
# pg_ctl -w waits for PostgreSQL to accept connections; timeout fails the build.
gosu postgres pg_ctl -D "$codegen_data" -l /tmp/ordering-codegen.log \
    -o '-h 127.0.0.1 -k /tmp -p 5432' -w -t 60 start
gosu postgres createdb -h /tmp -U "$CODEGEN_DB_USERNAME" ordering_codegen

# Keep generation and compilation separate, as in the existing CI workflow.
sh ./gradlew --no-daemon jooqCodegen
cleanup
trap - EXIT
sh ./gradlew --no-daemon bootJar
set -- build/libs/*.jar
[ "$#" -eq 1 ]
[ -f "$1" ]
cp "$1" build/app.jar

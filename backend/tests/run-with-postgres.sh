#!/usr/bin/env bash
set -euo pipefail
umask 077

pg_bin=${PG_BINDIR:-$(pg_config --bindir)}
qa_dir=$(mktemp -d /tmp/nubmark-pg.XXXXXX)
data_dir="$qa_dir/data"

cleanup() {
    if [[ -f "$data_dir/postmaster.pid" ]]; then
        "$pg_bin/pg_ctl" -D "$data_dir" -m fast -w stop
    fi
    rm -rf -- "$qa_dir"
}
trap cleanup EXIT

"$pg_bin/initdb" -D "$data_dir" -U nubmark_qa \
    --auth-local=trust --auth-host=reject --locale=C.UTF-8 --no-instructions >/dev/null
"$pg_bin/pg_ctl" -D "$data_dir" -l "$qa_dir/postgres.log" -w start \
    -o "-c listen_addresses= -c unix_socket_directories=$qa_dir -c unix_socket_permissions=0700 -c timezone=UTC"
"$pg_bin/createdb" -h "$qa_dir" -U nubmark_qa nubmark_test_ci
export NUBMARK_TEST_DATABASE_URL="postgresql+psycopg://nubmark_qa@/nubmark_test_ci?host=$qa_dir"
"$@"

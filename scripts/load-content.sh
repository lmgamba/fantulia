#!/usr/bin/env bash
# Loads the content files (seed/*.json) into a database:
#   scripts/load-content.sh                      the local Docker database
#   DATABASE_URL=postgresql://... scripts/load-content.sh    any other one
# The tables must already exist: start the API against that database once first.
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
content_dir="${SEED_DIR:-$root/seed}"
sql="$(mktemp)"
trap 'rm -f "$sql"' EXIT

(cd "$root/backend" && ./mvnw -q -B spring-boot:run \
	-Dspring-boot.run.main-class=com.fantulia.backend.seed.SeedSqlGenerator \
	-Dspring-boot.run.arguments="'$content_dir' '$sql'")

# psql from the database container, so nothing has to be installed locally.
psql=(docker compose --project-directory "$root" exec -T)
if [[ -n "${DATABASE_URL:-}" ]]; then
	# Print the host only: the URL contains the password.
	host="${DATABASE_URL#*@}"
	echo "Loading into ${host%%/*}"
	"${psql[@]}" -e DATABASE_URL db sh -c 'psql "$DATABASE_URL" -X -q -v ON_ERROR_STOP=1' < "$sql"
else
	echo "Loading into the local Docker database"
	"${psql[@]}" db sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -X -q -v ON_ERROR_STOP=1' < "$sql"
fi
echo "Content loaded"

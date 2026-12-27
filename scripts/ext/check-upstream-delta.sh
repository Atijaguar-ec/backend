#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"

BASE_REF="${1:-}"
if [[ -z "$BASE_REF" ]]; then
  if git rev-parse --verify --quiet vendor/agstack >/dev/null; then
    BASE_REF="$(git merge-base HEAD vendor/agstack)"
  elif git rev-parse --verify --quiet origin/vendor/agstack >/dev/null; then
    BASE_REF="$(git merge-base HEAD origin/vendor/agstack)"
  elif git rev-parse --verify --quiet upstream/main >/dev/null; then
    BASE_REF="$(git merge-base HEAD upstream/main)"
  else
    BASE_REF="$(git rev-parse v3.0.0)"
  fi
fi

# Prohibición estricta de ServiceLoader Integrator (fuga fuera de @Profile("ext")).
if [[ -e "src/main/resources/META-INF/services/org.hibernate.integrator.spi.Integrator" ]]; then
  echo "ERROR: Prohibido META-INF/services/org.hibernate.integrator.spi.Integrator (usar HibernatePropertiesCustomizer con @Profile(\"ext\"))." >&2
  exit 1
fi

# Prohibición de archivos SQL de ext dentro de db/migrations/*/ (rompe FreshInstallMigrationTest L617).
if compgen -G "src/main/resources/db/migrations/ext/*.sql" >/dev/null; then
  echo "ERROR: Prohibido ubicar SQL en src/main/resources/db/migrations/ext/; usar src/main/resources/db/ext-migrations/." >&2
  exit 1
fi

ALLOWED_CORE_FILES=()
while IFS='|' read -r raw_path _reason; do
  path="$(echo "$raw_path" | xargs)"
  [[ -z "$path" || "$path" == \#* ]] && continue
  ALLOWED_CORE_FILES+=("$path")
done < <(grep '|' docs/ext/UPSTREAM_DELTA.md || true)

is_ext_owned() {
  local f="$1"
  case "$f" in
    src/main/java/com/abelium/inatrace/ext/*|\
    src/main/java/com/abelium/ext/*|\
    src/main/resources/application-ext.properties|\
    src/main/resources/db/ext-migrations/*|\
    src/test/java/com/abelium/inatrace/ext/*|\
    src/test/resources/application-ext-test.properties|\
    docs/ext/*|\
    scripts/ext/*|\
    .github/workflows/ext-*)
      return 0
      ;;
    *)
      return 1
      ;;
  esac
}

is_allowed_core() {
  local target="$1"
  local item
  for item in "${ALLOWED_CORE_FILES[@]:-}"; do
    [[ "$item" == "$target" ]] && return 0
  done
  return 1
}

CHANGED_FILES=()
while IFS= read -r line; do
  [[ -n "$line" ]] && CHANGED_FILES+=("$line")
done < <(git diff --name-only "$BASE_REF"...HEAD; git diff --name-only; git diff --cached --name-only; git ls-files --others --exclude-standard)

VIOLATIONS=()
for f in "${CHANGED_FILES[@]:-}"; do
  [[ -z "$f" ]] && continue
  if is_ext_owned "$f" || is_allowed_core "$f"; then
    continue
  fi
  VIOLATIONS+=("$f")
done

if (( ${#VIOLATIONS[@]} > 0 )); then
  printf 'ERROR: Archivos del core modificados fuera de docs/ext/UPSTREAM_DELTA.md:\n' >&2
  printf '  - %s\n' "${VIOLATIONS[@]}" | sort -u >&2
  exit 1
fi

echo "OK: check-upstream-delta (backend) limpio contra base ${BASE_REF:0:12}."

#!/usr/bin/env bash
# Xác định module bị ảnh hưởng bởi một thay đổi.
#   scripts/ci/affected-modules.sh <base-sha> <head-sha>
#   scripts/ci/affected-modules.sh --all
# Ghi ra GITHUB_OUTPUT (nếu có) và stdout:
#   services=["learner",...]   libs=["nitrogen-platform",...]   libs_csv=libs/a,libs/b
set -euo pipefail

all_services() { find services -mindepth 1 -maxdepth 1 -type d -exec test -f {}/pom.xml \; -print | xargs -n1 basename | sort; }
all_libs()     { find libs     -mindepth 1 -maxdepth 1 -type d -exec test -f {}/pom.xml \; -print | xargs -n1 basename | sort; }
to_json()      { jq -cn '$ARGS.positional' --args "$@"; }

emit() { # emit <services...> -- <libs...>
  local -a svc=() lib=(); local target=svc
  for x in "$@"; do
    if [ "$x" = "--" ]; then target=lib; continue; fi
    if [ "$target" = svc ]; then svc+=("$x"); else lib+=("$x"); fi
  done
  local libs_csv=""
  if ((${#lib[@]})); then libs_csv=$(printf 'libs/%s,' "${lib[@]}"); libs_csv=${libs_csv%,}; fi
  {
    echo "services=$(to_json ${svc[@]+"${svc[@]}"})"
    echo "libs=$(to_json ${lib[@]+"${lib[@]}"})"
    echo "libs_csv=$libs_csv"
  } | tee -a "${GITHUB_OUTPUT:-/dev/null}"
  if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
    { echo "### Module bị ảnh hưởng"; echo "- Services: ${svc[*]:-(không có)}"; echo "- Libs: ${lib[*]:-(không có)}"; } >> "$GITHUB_STEP_SUMMARY"
  fi
}

if [ "${1:-}" = "--all" ]; then
  mapfile -t s < <(all_services); mapfile -t l < <(all_libs)
  emit "${s[@]}" -- "${l[@]}"; exit 0
fi

base="$1"; head="$2"
mapfile -t files < <(git diff --name-only "$base...$head")

declare -A mods=()
global=false
for f in "${files[@]}"; do
  case "$f" in
    services/*/*) d="services/$(cut -d/ -f2 <<<"$f")"; [ -f "$d/pom.xml" ] && mods[$d]=1 ;;
    libs/*/*)     d="libs/$(cut -d/ -f2 <<<"$f")";     [ -f "$d/pom.xml" ] && mods[$d]=1 ;;
    # Đầu vào chung của mọi service: build lại toàn bộ.
    pom.xml|mvnw|mvnw.cmd|.mvn/*|Dockerfile|.dockerignore|contracts/*|scripts/ci/*|\
    .github/workflows/ci.yml|.github/workflows/publish-image.yml) global=true ;;
    # Realm và danh sách mật khẩu cấm được KeycloakTokenLifecycleTest của nitrogen-platform nạp.
    infra/keycloak/realms/*|infra/keycloak/password-blacklists/*) mods[libs/nitrogen-platform]=1 ;;
    # documentation/, README, plans/, postman/... không ảnh hưởng build.
    *) ;;
  esac
done

if $global; then exec "$0" --all; fi
if ((${#mods[@]} == 0)); then emit --; exit 0; fi

changed=("${!mods[@]}")
has_lib=false
for m in "${changed[@]}"; do [[ $m == libs/* ]] && has_lib=true; done

if ! $has_lib; then
  # Chỉ có service thay đổi: không cần hỏi Maven.
  svc=(); for m in "${changed[@]}"; do svc+=("${m#services/}"); done
  mapfile -t svc < <(printf '%s\n' "${svc[@]}" | sort)
  emit "${svc[@]}" --; exit 0
fi

# Có lib thay đổi: để Maven tính các module phụ thuộc (-amd), không hardcode đồ thị.
pl=$(IFS=,; echo "${changed[*]}")
reactor=$(./mvnw -B --no-transfer-progress -pl "$pl" -amd validate \
  | awk '/Reactor Build Order:/ {on=1; next}
         on && /^\[INFO\] *$/ {if (n) exit; next}
         on {if (match($0, /^\[INFO\] [A-Za-z0-9._-]+ +\[[a-z-]+\]$/)) {split($0, a, " "); print a[2]; n++}}')
# Reactor chỉ có một module thì Maven không in "Reactor Build Order".
[ -z "$reactor" ] && reactor=$(printf '%s\n' "${changed[@]}" | xargs -n1 basename)

svc=(); lib=()
while read -r name; do
  [ -z "$name" ] && continue
  if [ -f "services/$name/pom.xml" ]; then svc+=("$name"); elif [ -f "libs/$name/pom.xml" ]; then lib+=("$name"); fi
done <<< "$reactor"
emit ${svc[@]+"${svc[@]}"} -- ${lib[@]+"${lib[@]}"}
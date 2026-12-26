#!/usr/bin/env bash
# Build the Angular frontend and Spring Boot backend into one executable JAR.
# Requires JDK 25+, Maven (or ./mvnw), and a Node.js version supported by frontend/package.json.
set -Eeuo pipefail

usage() {
  cat <<'USAGE'
Usage: ./build.sh [--skip-tests]

Build the production frontend and package it inside an executable Spring Boot JAR.
Frontend and backend tests run by default. Use --skip-tests to skip both suites.
The resulting JAR is written to target/ and can be run with java -jar.

Options:
  --skip-tests  Skip frontend and backend tests.
  -h, --help    Show this help.
USAGE
}

skip_tests=false
while (( $# )); do
  case "$1" in
    --skip-tests) skip_tests=true ;;
    -h|--help) usage; exit 0 ;;
    *) printf 'Unknown option: %s\n' "$1" >&2; usage >&2; exit 2 ;;
  esac
  shift
done

project_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)
readonly project_dir
readonly frontend_dir="$project_dir/frontend"
readonly target_dir="$project_dir/target"
readonly frontend_output="$target_dir/frontend"
readonly browser_dir="$frontend_output/browser"
readonly static_dir="$target_dir/classes/static"

for tool in node npm java jar; do
  if ! command -v "$tool" >/dev/null 2>&1; then
    printf 'Required command not found: %s\n' "$tool" >&2
    exit 1
  fi
done

if [[ -x "$project_dir/mvnw" ]]; then
  maven=("$project_dir/mvnw")
elif command -v mvn >/dev/null 2>&1; then
  maven=(mvn)
else
  printf 'Maven is required: install mvn or provide an executable ./mvnw.\n' >&2
  exit 1
fi
maven+=(--batch-mode --no-transfer-progress)

trap 'printf "\nBuild failed at line %s.\n" "$LINENO" >&2' ERR
cd -- "$project_dir"

printf '\nInstalling frontend dependencies…\n'
if [[ -f "$frontend_dir/package-lock.json" || -f "$frontend_dir/npm-shrinkwrap.json" ]]; then
  npm --prefix "$frontend_dir" ci --include=dev --no-audit --no-fund
else
  npm --prefix "$frontend_dir" install --include=dev --no-package-lock --no-audit --no-fund
fi

if [[ "$skip_tests" == false ]]; then
  printf '\nRunning frontend tests…\n'
  npm --prefix "$frontend_dir" test
fi

printf '\nCleaning backend build output…\n'
"${maven[@]}" clean

printf '\nBuilding production frontend…\n'
npm --prefix "$frontend_dir" run build -- --configuration production --output-path "$frontend_output"
if [[ ! -s "$browser_dir/index.html" ]]; then
  printf 'Frontend build did not produce %s/index.html.\n' "$browser_dir" >&2
  exit 1
fi

# Stage generated assets only under target/, leaving source resources untouched.
# Do not run Maven clean after this copy: package must retain these assets.
mkdir -p -- "$static_dir"
cp -R -- "$browser_dir/." "$static_dir/"

printf '\nPackaging Spring Boot application…\n'
if [[ "$skip_tests" == true ]]; then
  "${maven[@]}" -DskipTests package
else
  "${maven[@]}" package
fi

shopt -s nullglob
jars=("$target_dir"/*.jar)
if (( ${#jars[@]} != 1 )); then
  printf 'Expected one deployable JAR in %s; found %s.\n' "$target_dir" "${#jars[@]}" >&2
  exit 1
fi
readonly jar_file="${jars[0]}"
jar tf "$jar_file" > "$target_dir/jar-contents.txt"
if ! grep -Fxq 'BOOT-INF/classes/static/index.html' "$target_dir/jar-contents.txt" \
    || ! grep -Fxq 'org/springframework/boot/loader/launch/JarLauncher.class' "$target_dir/jar-contents.txt"; then
  printf 'The packaged JAR is missing the frontend or the Spring Boot launcher.\n' >&2
  exit 1
fi

printf '\nDeployable JAR: %s\n' "$jar_file"
printf 'Run: java -jar %q\n' "$jar_file"

#!/usr/bin/env bash
# Fail when a tracked, non-empty text file does not end with a newline.
# Empty files are skipped.
# Binary files are skipped. A file is binary when it contains a NUL byte,
# which is the heuristic Git uses. Removing the NUL bytes changes the file.
# The tracked file that matches is frontend/src/app/favicon.ico.
set -eu

cd "$(git rev-parse --show-toplevel)"

fail=0
while IFS= read -r -d '' path; do
  if [[ ! -s "$path" ]]; then
    continue
  fi
  if ! cmp -s <(tr -d '\0' < "$path") "$path"; then
    continue
  fi
  last="$(tail -c 1 "$path" | od -An -tu1 | tr -d '[:space:]')"
  if [[ "$last" != "10" ]]; then
    printf '%s\n' "$path"
    fail=1
  fi
done < <(git ls-files -z)

exit "$fail"

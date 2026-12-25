#!/bin/bash
#
# scan-license.sh — phase-0 gate: classifies the GPL license of every crengine
# source file in the render path (crengine/src + crengine/include).
#
# AGPL-3.0-or-later (our project, via MuPDF) is only compatible with GPL-2.0-OR-LATER,
# not with GPL-2.0-ONLY. This script reads the header of each file and
# classifies it: or-later | only | unclear.
#
# Usage:  scan-license.sh <path-to-crengine-source>
# Output: TSV "file<TAB>verdict" on STDOUT, "SUMMARY ..." on STDERR.
#
set -euo pipefail

src="${1:?path to the crengine source}"

green=0
red=0
unknown=0

while IFS= read -r f; do
  # Collapse the header to one line so that multi-line license blurbs
  # ("version 2 ... or ... any later version") are recognized as a single match.
  hdr="$(head -n 40 "${f}" | tr '\n' ' ')"
  if grep -qiE 'SPDX-License-Identifier:[[:space:]]*GPL-2\.0-or-later|GPL-3\.0' <<<"${hdr}" ||
     grep -qiE 'version 2 .*or .*(any )?later version' <<<"${hdr}"; then
    printf '%s\tor-later\n' "${f}"
    green=$((green + 1))
  elif grep -qiE 'SPDX-License-Identifier:[[:space:]]*GPL-2\.0(-only)?\b' <<<"${hdr}" ||
       grep -qiE 'GNU General Public License.*version 2' <<<"${hdr}"; then
    printf '%s\tonly\n' "${f}"
    red=$((red + 1))
  else
    printf '%s\tunclear\n' "${f}"
    unknown=$((unknown + 1))
  fi
done < <(find "${src}/crengine/src" "${src}/crengine/include" \
           -type f \( -name '*.cpp' -o -name '*.c' -o -name '*.h' -o -name '*.hpp' \) 2>/dev/null | sort)

echo "SUMMARY or-later=${green} only=${red} unclear=${unknown}" >&2

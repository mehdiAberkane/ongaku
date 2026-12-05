#!/usr/bin/env bash
# Lance ./gradlew en CI avec les arguments donnés. Si le build échoue sur un téléchargement (dépôt
# Maven qui refuse ou ne répond pas, comme le « 429 Too Many Requests » de Maven Central vu depuis
# les runners GitHub), affiche la cause en avertissement, attend, puis relance une seule fois avec
# --info pour que le journal donne l'adresse et le code HTTP (ONG-78).
#
# Rien n'est affaibli : la vérification des empreintes reste active, et un échec de vérification
# n'est pas relancé (il doit rester visible). Tout autre échec (tests, lint) est rendu tel quel.
set -uo pipefail

pause="${GRADLE_RETRY_PAUSE:-60}"
pattern='Could not (GET|HEAD|resolve)|Received status code|Too Many Requests|was not found in any of the following sources|Connection (reset|refused)|Read timed out|connect timed out|Remote host terminated the handshake'

first_log=$(mktemp)
./gradlew "$@" 2>&1 | tee "$first_log"
status=${PIPESTATUS[0]}
if [ "$status" -eq 0 ]; then
  exit 0
fi
if grep -q 'Dependency verification failed' "$first_log" || ! grep -Eq "$pattern" "$first_log"; then
  exit "$status"
fi

cause=$(grep -E "$pattern" "$first_log" | sed 's/^[[:space:]]*//' | sort -u | head -5)
echo "::warning title=Téléchargement Gradle en échec::Nouvelle tentative dans ${pause} s. Cause : $(echo "$cause" | tr '\n' ' ')"
sleep "$pause"

retry_log=$(mktemp)
./gradlew "$@" --info 2>&1 | tee "$retry_log"
status=${PIPESTATUS[0]}

# Les lignes utiles de la relance (adresses et codes HTTP) en résumé sur la page du job.
if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
  {
    echo "### Gradle relancé après un échec de téléchargement"
    echo
    echo "Premier essai :"
    echo '```'
    echo "$cause"
    echo '```'
    echo "Relance avec --info : $([ "$status" -eq 0 ] && echo réussie || echo "en échec ($status)")"
    echo '```'
    grep -E "$pattern|status code|HTTP/" "$retry_log" | sed 's/^[[:space:]]*//' | sort -u | head -20
    echo '```'
  } >> "$GITHUB_STEP_SUMMARY"
fi
exit "$status"

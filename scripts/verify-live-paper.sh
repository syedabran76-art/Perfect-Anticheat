#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TEST_DIR="${TEST_DIR:-/tmp/paper-26.4-test}"
PAPER_JAR="${PAPER_JAR:-${TEST_DIR}/paper-26.4.jar}"
JAVA_21_HOME="${JAVA_HOME:-/usr/lib/jvm/java-21-openjdk-amd64}"
JAVA_25_HOME="${JAVA_HOME_25_X64:-/usr/lib/jvm/java-25-openjdk-amd64}"

if [[ ! -f "${PAPER_JAR}" ]]; then
  echo "ERROR: Paper server JAR not found at ${PAPER_JAR}" >&2
  echo "Set TEST_DIR or PAPER_JAR to a valid Paper 26.4 test directory." >&2
  exit 1
fi

echo "[1/4] Building :paper:jar..."
JAVA_HOME="${JAVA_21_HOME}" JAVA_HOME_25_X64="${JAVA_25_HOME}" \
  gradle -p "${ROOT_DIR}" :paper:jar -Dorg.gradle.java.installations.fromEnv=JAVA_HOME_25_X64 --no-daemon --console=plain

PLUGIN_JAR="$(ls -1 "${ROOT_DIR}"/paper/build/libs/PerfectAnticheat-*.jar | head -n 1)"
mkdir -p "${TEST_DIR}/plugins"
cp "${PLUGIN_JAR}" "${TEST_DIR}/plugins/PerfectAnticheat-0.1.0-SNAPSHOT.jar"
rm -f "${TEST_DIR}/plugins/PerfectAnticheat/config.yml"

echo "[2/4] Booting Paper 26.4 headless and executing console checks..."
(
  sleep 25
  echo "perfectac status"
  sleep 1
  echo "perfectac checks"
  sleep 1
  echo "perfectac autokick off"
  sleep 1
  echo "perfectac autoban off"
  sleep 1
  echo "perfectac autokick on"
  sleep 1
  echo "perfectac autoban on"
  sleep 1
  echo "perfectac reload"
  sleep 1
  echo "stop"
) | (cd "${TEST_DIR}" && timeout 90 "${JAVA_25_HOME}/bin/java" -Xmx1G -jar "${PAPER_JAR}" --nogui)

LOG_FILE="${TEST_DIR}/logs/latest.log"
echo "[3/4] Verifying console log assertions in ${LOG_FILE}..."
grep -q "NARO STUDIOS  //  Forensic-Grade Minecraft Anticheat" "${LOG_FILE}"
grep -q "This server is protected by Perfect Anticheat" "${LOG_FILE}"
grep -q "Checks: 16" "${LOG_FILE}"
grep -q "Configuration reloaded and validated successfully." "${LOG_FILE}"

echo "[4/4] Checking for PerfectAnticheat errors/exceptions..."
if grep -iE "PerfectAnticheat.*(error|exception)|PerfectAC.*(error|exception)" "${LOG_FILE}"; then
  echo "FAIL: Found PerfectAnticheat error/exception in logs!" >&2
  exit 1
fi

echo "PASS: Live Paper 26.4 verification harness succeeded with 0 PerfectAnticheat errors."

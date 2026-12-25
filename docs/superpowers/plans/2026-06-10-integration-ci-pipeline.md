# Integration test — plan CI: GitLab pipeline (shell executor, KVM emulator)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or executing-plans. Checkbox steps.

**Goal:** a `.gitlab-ci.yml` that runs the local suite in real GitLab CI: build → JVM unit → integration (Komga fixtures up + headless KVM emulator + all `ci.*` tests + teardown). Runs on a **shell-executor runner** on the bare-metal box (Docker, `/dev/kvm`, Android SDK, NAS locally present).

**Architecture:** the integration job runs as a shell executor (tag `android-kvm`) directly on the host — full Docker daemon access (Komga fixtures via `up.sh` with real host paths, no dind/socket issue), `/dev/kvm` for the emulator, repo as a real host checkout. The job scripts are exactly the locally green commands, wrapped in two emulator helpers.

**Tech Stack:** GitLab CI (shell executor), Android cmdline-tools/emulator (KVM, headless `-no-window -gpu swiftshader_indirect`), Gradle, the `tools/ci-fixtures` orchestration.

**Verification boundary (important):** the real CI run needs `git push` + the runner — **not** executable from here. Locally verifiable: YAML syntax, `shellcheck` of the helpers, and that the wrapped commands (up.sh, emulator boot, connectedAndroidTest) are locally green (already proven). The end-to-end CI proof is the first pipeline run after the push.

---

## Runner prerequisites (one-time, by the user, root/host)

These steps are done by the user on the box (not the agent — root/registration):

1. **Register the shell executor runner**, tag `android-kvm`:
   ```bash
   sudo gitlab-runner register --non-interactive --executor shell \
     --url <GITLAB_URL> --registration-token <TOKEN> \
     --description "android-kvm-shell" --tag-list "android-kvm"
   ```
2. **Runner user needs access to:** Docker (`usermod -aG docker gitlab-runner`), KVM (`usermod -aG kvm gitlab-runner`), and an Android SDK incl. emulator + the AVD `eink_test` (Boox geometry). Either share the dev user's SDK (set `ANDROID_HOME`) or install into the runner home. NAS mounted under `/mnt/nas` (for tier-2, optional).
3. `/dev/kvm` usable by the runner user (group `kvm`, check gid).

(The docker-executor `devices=["/dev/kvm"]` fix from the spec does not apply to this path — it only applied if the emulator ran inside the docker job. Shell executor uses `/dev/kvm` directly.)

---

## Task 1: emulator helpers (headless boot/teardown)

**Files:**
- Create: `tools/ci/emulator-up.sh`
- Create: `tools/ci/emulator-down.sh`

- [ ] **Step 1: Write emulator-up.sh**

```bash
#!/bin/bash
# Boots the AVD headless with KVM and waits for full boot. Idempotent: if an emulator is
# already running, it is reused. ANDROID_HOME/CI_AVD_NAME overridable.
set -euo pipefail

readonly AVD="${CI_AVD_NAME:-eink_test}"
readonly SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-${HOME}/Android/Sdk}}"
readonly EMU="${SDK}/emulator/emulator"
readonly ADB="${SDK}/platform-tools/adb"
err() { echo "[emulator-up] $*" >&2; }

"${ADB}" start-server

if "${ADB}" devices | grep -q '^emulator-'; then
  err "Emulator already running — reusing"
else
  err "starting headless emulator '${AVD}'"
  nohup "${EMU}" -avd "${AVD}" -no-window -no-audio -no-boot-anim \
    -gpu swiftshader_indirect -no-snapshot -read-only \
    >/tmp/ci-emulator.log 2>&1 &
  echo $! > /tmp/ci-emulator.pid
fi

"${ADB}" wait-for-device
booted=""
for _i in $(seq 1 150); do
  booted="$("${ADB}" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')"
  if [[ "${booted}" == "1" ]]; then break; fi
  sleep 2
done
if [[ "${booted}" != "1" ]]; then err "Boot timeout"; exit 1; fi
"${ADB}" shell input keyevent 82 >/dev/null 2>&1 || true   # dismiss lockscreen
err "Emulator ready"
```

> **As-is:** the committed `emulator-up.sh` addresses the emulator **specifically by serial**
> (`adb -s <emulator-…>`) instead of `adb wait-for-device` — otherwise it breaks locally with "more than one
> device" when the physical Boox is connected next to the emulator. In CI (one emulator)
> both would be fine; serial-targeted is more robust.

- [ ] **Step 2: Write emulator-down.sh**

```bash
#!/bin/bash
# Shuts down the emulator started in CI (leaves an externally/locally running one alone
# when no PID file exists).
set -euo pipefail
readonly SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-${HOME}/Android/Sdk}}"
readonly ADB="${SDK}/platform-tools/adb"
err() { echo "[emulator-down] $*" >&2; }

if [[ -f /tmp/ci-emulator.pid ]]; then
  "${ADB}" -s "$("${ADB}" devices | awk '/^emulator-/{print $1; exit}')" emu kill 2>/dev/null || true
  kill "$(cat /tmp/ci-emulator.pid)" 2>/dev/null || true
  rm -f /tmp/ci-emulator.pid
  err "Emulator stopped"
else
  err "no CI PID — nothing to stop"
fi
```

- [ ] **Step 3: Executable + shellcheck**

Run: `cd tools/ci && chmod +x emulator-up.sh emulator-down.sh && shellcheck emulator-up.sh emulator-down.sh && echo CLEAN`
Expected: `CLEAN`.

- [ ] **Step 4: Local smoke (optional, since the emulator is already running here)**

Run: `tools/ci/emulator-up.sh` → must report "Emulator already running — reusing" + "Emulator ready" (the local emulator-5554 is detected, no second one started, no down).
Expected: exit 0, no new emulator. (Do NOT run emulator-down.sh here — it would kill the local one; there is no PID file anyway, so it would be a no-op.)

- [ ] **Step 5: Commit**

```bash
git add tools/ci/emulator-up.sh tools/ci/emulator-down.sh
git commit -m "feat(ci): headless KVM emulator boot/teardown helpers"
```

---

## Task 2: .gitlab-ci.yml

**Files:**
- Create: `.gitlab-ci.yml`

- [ ] **Step 1: Write the pipeline**

```yaml
# GitLab CI for the Komga Reader integration test suite.
# build/unit run on any runner; integration needs a shell-executor runner with
# Docker + /dev/kvm + Android SDK (tag android-kvm) — see plan CI / runner prerequisites.
stages:
  - build
  - unit
  - integration

variables:
  GRADLE_OPTS: "-Dorg.gradle.daemon=false -Dorg.gradle.caching=true"

build:
  stage: build
  tags: [android-kvm]
  script:
    - ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
  artifacts:
    paths:
      - app/build/outputs/apk/debug/
    expire_in: 1 day

unit:
  stage: unit
  tags: [android-kvm]
  script:
    - ./gradlew test
  artifacts:
    when: always
    paths:
      - "**/build/reports/tests/"
    expire_in: 1 week

integration:
  stage: integration
  tags: [android-kvm]
  before_script:
    - tools/ci-fixtures/up.sh          # Komga fixtures (cache hit fast)
    - tools/ci/emulator-up.sh          # boot headless KVM emulator
  script:
    # In CI there is exactly ONE emulator and no physical Boox → no ANDROID_SERIAL needed.
    - ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.package=com.komgareader.app.ci
  after_script:
    - tools/ci/emulator-down.sh
    - tools/ci-fixtures/down.sh
  artifacts:
    when: always
    paths:
      - app/build/reports/androidTests/
    expire_in: 1 week
```

- [ ] **Step 2: Validate YAML syntax**

Run: `python3 -c "import yaml,sys; yaml.safe_load(open('.gitlab-ci.yml')); print('YAML OK')"`
Expected: `YAML OK`.

- [ ] **Step 3: Commit**

```bash
git add .gitlab-ci.yml
git commit -m "feat(ci): GitLab pipeline — build/unit/integration (shell executor, KVM emulator, Komga fixtures)"
```

---

## Task 3: README note + spec update

**Files:**
- Modify: `tools/ci-fixtures/README.md` (CI section)
- Modify: `docs/superpowers/specs/2026-06-10-integration-test-suite-design.md` (§8 to as-is state)

- [ ] **Step 1: README CI section**

Append to the end of `tools/ci-fixtures/README.md`:
```markdown
## CI

The GitLab pipeline (`.gitlab-ci.yml` in the repo root) starts these fixtures automatically in the
`integration` stage (`up.sh`) and tears them down after the tests (`down.sh`). It needs a
shell-executor runner with tag `android-kvm` (Docker + /dev/kvm + Android SDK + AVD `eink_test`).
Siehe `docs/superpowers/plans/2026-06-10-integration-ci-pipeline.md`.
```

- [ ] **Step 2: Spec §8 to as-is state**

Note in §8: shell executor instead of docker executor+dind (relative volume mounts + emulator-in-container
avoided); the `devices=["/dev/kvm"]` fix only applies to the docker path and does not apply here.

- [ ] **Step 3: Commit**

```bash
git add tools/ci-fixtures/README.md docs/superpowers/specs/2026-06-10-integration-test-suite-design.md
git commit -m "docs(ci): README + spec §8 updated to the shell-executor pipeline"
```

---

## Task 4: Push + first CI run (user)

- [ ] **Step 1:** Fulfill the runner prerequisites (see above).
- [ ] **Step 2:** Push the branch, watch the pipeline. `build`+`unit` must be green on every runner; `integration` needs the `android-kvm` runner.
- [ ] **Step 3:** On a red `integration`: check the job log + the emulator/fixture logs. Common: AVD missing for the runner user, `/dev/kvm` permission, SDK path (set `ANDROID_HOME` in the runner env).

---

## Self-review (plan author)

- **Fork implemented:** shell executor (least friction; relative volume mounts + emulator work like local). docker executor+dind deliberately rejected.
- **Wrapped commands are locally green:** `up.sh`/`down.sh` (plan 1), `connectedDebugAndroidTest …package=ci` (plans 2-4). CI only adds emulator boot/teardown.
- **Verification boundary communicated openly:** real CI run = push + runner, not executable by the agent. Locally: yaml-lint + shellcheck + the fact that all job steps are individually proven.
- **Idempotent emulator helper:** detects a running emulator (the local emulator-5554 is not started/killed twice).

## Still open afterwards

- Block D17 (collections push/Pull), Block H (Plugins `[pending]`), C10-UI — all documented in spec §9b.
- Optional: separate caches (Gradle) in the runner, parallelization of build/unit on a lightweight docker runner.

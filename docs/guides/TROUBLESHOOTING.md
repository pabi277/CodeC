> **2026-10-03 — Phase 87 / AI Level 10 (agent controls and options): ✅ IMPLEMENTED, host-verified 152/152.** Three traps in this phase are worth keeping, because each one looks like a pass and is not. **(1) A control that is wired to nothing.** Every Level 10 policy is pure, so the real risk is a policy the app never calls. `AiLevel10WiringTest` pins each call site by source, and that is what caught the phase's worst bug: `AiAgentPolicy.decide` was being called *without* the task caps, so the gate inside it kept using the plain constants — a user who accepted a budget extension would have bought nothing at all, and every other test would still have passed. **(2) A counter that clamps against the wrong ceiling.** `AiCopy.agentUsageLine` clamped reads to `AiAgentLimits.MAX_TOOL_CALLS`; once `AiAgentCaps` could raise that per task, it would have rendered "24 of 24 reads" for 30 real reads — the Phase 84 defect-3 lie in a new costume. The caps now travel with `AiAgentUsage`. **(3) A pin that greps for prose.** `RepoFiles.codeOnly` blanks string literals and comments on purpose (Phase 45: *pin the button, never the word*), so any assertion on user-facing wording silently can never match — two of mine failed for exactly that reason and were rewritten to pin the code that builds the sentence. Related: the host harness in `rule.md` §9 cannot compile `AiCopy.kt`, because it transitively needs `AiEditApplier → GitDiscardEditors → GitDiscardPolicy → GitManager → ProjectsHub`, and that chain pulls in Compose-coupled sources; `AiLevel10CopyTest` (6 cases) therefore runs in CI only and is recorded as unverified locally rather than counted as a pass. **(4) A host harness on the wrong Kotlin version passes code the app cannot build.** Phase 87's CI round 1 went red on two errors the harness had accepted, because the harness ran Kotlin 2.4.20 while `gradle/libs.versions.toml` pins **2.2.10**: `AgentSession.copy()` does not exist (it is a plain class, not a data class), and 2.2.10 cannot infer the `T` in `decodeEnum<T : Enum<T>>(raw) ?: SOME_ENUM.VALUE` from the elvis right-hand side — 2.4 infers it silently. Install the project's own version (`npm install kotlin-compiler@2.2.10`) and re-run; a green harness on the wrong compiler is worth nothing. **(5) An iterative harness that drops failing files hides them.** The sweep compiles the Android-free set, drops whatever fails and repeats until clean — so a test file with a one-word typo does not fail the run, it *vanishes* from it, and the total still reads zero failures. After any sweep, list the compiled set and check every file you edited is in it. This is how a broken `AiLevel7WiringTest` reached CI twice. See [Phase 87](../phases/03-editor/chat-phase87/README.md).

> **2026-10-02 — Phase 82 / 82B: code CI GREEN; device acceptance POSTPONED; current merge authorized.** The owner wants agent optimization before the formal phone round. Repeated reads, raw tool blocks and “49 of 24 reads” are known agent-core issues, not solved by changing model IDs or merely increasing the answer cap. See §55 and [research](../research/AI_AGENT_CORE_OPTIMIZATION_RESEARCH_20261002.md). No new optimization code, no device pass or live-model guarantee.

> **2026-09-30 — Phase 75.1–75.3 editor typing reliability (✅ COMPLETE, DEVICE-PASSED & MERGED via PR #98):** the Python `def`/`for` indentation, full-level brace indentation (`{`), one-space Backspace inside indentation, leading indentation dots + Tab alignment, suggestion word-only accept, live-buffer quick-key commits, Sora cursor/selection sync, and `{}` outside empty `(|)` are all resolved, CI-green (`36679767045` / `36692498787` / `36701799600`), device-passed by the owner (*"Ok device test passed … You can complete the docs part and merged"*), and merged via [PR #98](https://github.com/pabi277/CodeC/pull/98). See §§49–51 below and [Phase 75.1](../phases/12-ui-polish-program/PHASE_75_1_EDITOR_TYPING.md).

> **2026-09-27 update — Phase 64:** installation no longer locks tabs or the
> editor drawer, and the guide/tour/typing tips are removed. “Help & guide” and
> “Reset tips” no longer exist. To inspect/retry userland setup, use Terminal’s
> progress and download action. A missing tool or busy runner may still refuse
> its own operation; that is not a navigation lock. Older guide/lock recipes
> below are historical. [Details](../phases/09-onboarding-setup/chat-phase64/README.md).

# CodeC — "Compiler blocked / Permission denied" & the Termux way

> **Bug-report mode (2026-09-01):** all phases are complete. Report a bug with
> the exact symptom and device output; the agent listens carefully, finds the
> underlying code problem, and solves it — see [`rule.md`](../../rule.md).

> In-app **Term** tab (`cc` / `./a.out` / scanf): see
> [docs/phases/01-terminal-userland/chat-phase1/README.md](../phases/01-terminal-userland/chat-phase1/README.md) for the Phase 1 problem list
> and what a new chat must not regress.

> Applies to the error:
> `error: This device is blocking execution of the downloaded compiler … Compilation failed.`

Short version: on **Android 10+** the OS refuses to run downloaded binaries that an app
keeps in its own storage **if the app targets API 29 or higher** (the "W^X" security rule).
The old CodeC builds targeted API 34, so Android blocked the downloaded Clang on *any*
Android 10+ phone — not only emulators.

**The current CodeC builds don't need any download at all.** They ship a complete C
compiler (TCC, statically linked against musl) inside the APK — the same approach as
offline IDE apps like **Coding C** and **C4droid**. You install the app, write C, tap RUN:
it compiles offline and instantly, no Termux, no module download, no network. The
downloaded Clang module and Termux are only optional fallbacks for advanced code.

---

## 0. Built-in compiler (TCC) — the "Coding C" way

- Works out of the box on **arm64-v8a** (all modern phones) and **x86_64** (emulators,
  cloud phones, Chromebooks).
- The compiler binary ships in the APK's native library directory — the one place
  Android always allows `exec()`, at any targetSdk — and the musl headers/libs are
  extracted to app storage on first use.
- Compiled programs are **fully static** (no libc dependency), so they run on any
  Android version.
- TCC covers ANSI C and most of C99 (a C99-focused subset of C11). If you need stricter
  C11/C17, **C++**, or more warnings, install the full LLVM toolchain — **Packages →
  Clang / LLVM**, or `pkg install clang` in the terminal. Since Phase 21 (2026-09-03)
  RUN ▶ offers that install automatically the first time you run a `.cpp` file, and a
  plain `.c` file keeps using the built-in TCC with no download at all.
  *(Historical note: older builds also had a downloadable Clang module — needs
  the module download) or **→ Termux**.

How the bundles are built: `scripts/build-tcc.sh` (tinycc "mob" branch at the same commit
Termux ships, cross-compiled with musl-cross toolchains). The script is CI-ready.

---

## 1. Why this happens (the real technical reason)

Android 10 introduced this documented behavior change:
["Removed execute permission for app home directory"](https://developer.android.com/about/versions/10/behavior-changes-10#execute-permission):

> Untrusted apps that target Android 10 cannot invoke exec() on files within the app's
> home directory. This execution of files from the writable app home directory is a W^X
> violation.

In practice the kernel/SELinux answers `execve()` with **EACCES (Permission denied)** for
binaries inside `/data/user/0/<app>/files/...` when the app's targetSdk ≥ 29. The error
looks like this in logcat:

```
avc: denied { execute_no_trans } for path="/data/user/0/<pkg>/files/..." tclass=file
```

This is **not** a corrupted download and **not** fixable by re-extracting the module —
reinstalling the module changes file permissions, not the OS policy.

There are two more, rarer causes with the same symptom:

- **`noexec` app storage**: some emulators, cloud phones and enterprise-managed devices
  mount `/data` (or the app data volume) with the `noexec` flag. Nothing can execute
  there — not CodeC's compiler, not Termux's. Use a real phone.
- **CPU mismatch** produces `Exec format error` (a different message): the bundled Clang
  is ARM64-only, so x86/x86_64 emulators can't run it.

### How to check your device (for bug reports)

Open **Settings → Developer Options → View App Logs** (tap "App Version" 7× in Settings →
About to unlock it on debug builds) and look for the `Device:` line logged before every
compile, e.g.:

```
Device: Android 13 (API 33), ABI: arm64-v8a, app storage mount: /dev/block/sda3 on /data/user/0/com.codeci.ide/files [rw,nosuid,nodev,relatime]
```

- ABI contains `x86` → the bundled ARM64 Clang can never run → use Termux engine.
- App storage mount flags contain `noexec` → nothing local can run → real phone needed.
- ABI is arm64 and mount is `exec` → W^X policy is the blocker → update/reinstall CodeC,
  or use the Termux engine.

---

## 2. Fix A — Update CodeC (targetSdk 28 build)

1. Open **Settings → Install APK from GitHub** (or grab the APK from the repo's
   **Actions → Build APK → Artifacts** / **Releases**).
2. Install the update.
3. **Important:** if the error persists after updating, **uninstall CodeC and install it
   again**. Android decides whether the W^X rule applies at *install* time; an in-place
   update may keep the old restricted sandbox.
4. Open **Modules → Uninstall → Download** the Clang module once more and tap RUN.

On a stock Android 10–15 phone this makes the bundled compiler work exactly like Termux's.

## 3. Fix B — Termux engine inside CodeC (recommended fallback)

> **⚠️ Changed in Phase 21 (2026-09-03):** the **Settings → Compiler Engine**
> dropdown no longer exists. TCC is always the default C compiler and CodeC
> falls back internally (built-in → downloaded Clang → Termux) without asking.
> Steps 1–3 below still apply if you want the Termux bridge available; step 4
> is obsolete — there is nothing to select.

The Termux bridge setup:

1. Install **Termux 0.109+**:
   - F-Droid: https://f-droid.org/packages/com.termux/  (recommended)
   - GitHub: https://github.com/termux/termux-app/releases
   - ⚠️ The Play Store build is outdated and does not support this integration.
2. Open Termux once (it finishes first-time setup), then run:

   ```bash
   echo "allow-external-apps=true" >> ~/.termux/termux.properties
   termux-reload-settings
   pkg update && pkg install clang
   ```

3. Grant CodeC the permission **"Run commands in Termux environment"**:
   Android Settings → Apps → CodeC IDE → Permissions → Additional permissions.
4. In CodeC: **Settings → Termux Engine** → tap **CHECK BRIDGE** — it should say
   "Ready ✓". CodeC uses Termux's Clang automatically when its own engines are
   blocked (this is also what makes x86_64 emulators work).

How it works: CodeC sends the source code to Termux through Termux's documented
`RUN_COMMAND` intent, Termux compiles it with its own Clang inside its own storage (which
Android allows because Termux targets API 28), and streams the output and the program
result back into the editor's terminal. No root needed.

## 4. Fix C — Use Termux directly (the classic "Termux way")

Termux is a full Linux environment on Android — this is the most reliable way to write and
run C on a phone, and it works on every real device regardless of CodeC.

### Install Termux

Use **F-Droid** or **GitHub Releases** (not the Play Store version):

- https://f-droid.org/packages/com.termux/
- https://github.com/termux/termux-app/releases

### Install the C toolchain

```bash
pkg update
pkg install clang
```

This installs Clang (the compiler), lld (the linker) and the standard headers.

### Your first program

```bash
nano hello.c
```

Paste:

```c
#include <stdio.h>

int main(void) {
    printf("Hello from Termux!\n");
    return 0;
}
```

Save with `Ctrl+O`, Enter, then `Ctrl+X`. Compile and run:

```bash
clang hello.c -o hello
./hello
```

### Everyday workflow

```bash
clang program.c -o program      # compile
./program                       # run
clang -Wall -Wextra -std=c11 program.c -o program   # strict checks
```

- **Edit files**: `nano` (simple) or `vim` (powerful).
- **List/copy/rename**: `ls`, `cp`, `mv`, `rm`.
- **Install more tools**: `pkg search gcc`, `pkg install git make gdb` — `gdb` is a
  debugger, `make` automates builds.
- **Get files off the phone**: `termux-setup-storage` links `~/storage` to your shared
  storage; then `cp hello.c ~/storage/downloads/`.
- **64-bit ARM check**: `uname -m` should print `aarch64` (arm64) or `x86_64` on
  emulators. Termux has packages for both.

> Note: emulators and "cloud phones" that mount storage `noexec` break Termux the same
> way they break CodeC — no local binary can run there at all. Use a real phone.

## 5. In-app terminal (`cc` / `./a.out`)

These are **not** the downloaded-Clang W^X error. Full table:
[phases/01-terminal-userland/chat-phase1/PROBLEMS.md](../phases/01-terminal-userland/chat-phase1/PROBLEMS.md).

| You see | Do this |
|---|---|
| `./a.out: Permission denied` | Need **1.3.11+**. Uninstall + reinstall. CWD must be app-private `filesDir`, not `/storage/emulated/0`. |
| `libtcc1.a: unrecognized file type` | Need **1.3.12+**. Term → refresh, compile again. |
| Prompt appears *after* you type at `scanf` | Need **1.3.13+**. Recompile. Do not add `fflush` to user C. |
| `input.out: inaccessible or not found` | Run `./input.out`, not `input.out`. |
| RUN: `exit 124` / “infinite loop” on `scanf` | Not a loop. RUN has no stdin. Use **Term**. |
| `[process exited with 137]` on refresh | Fixed in 1.3.11. |
| Keyboard delayed ~a minute | Need **1.3.11+**. Tap the terminal once. |

## 6. Frequently asked questions

**Q: I reinstalled the module in Modules — why does it still fail?**
A: Reinstalling the module only fixes file permissions. The W^X block is an OS policy on
the app's whole sandbox (because the app targeted API 29+). Update + reinstall CodeC
(Fix A) or use Termux (Fix B/C).

**Q: My phone is a real ARM64 phone — why is the error still shown?**
A: Because the old APK targeted API 34, Android 10+ blocks it on real phones too. Update
to the targetSdk-28 build (Fix A). If the mount is genuinely `noexec` (some cloud phones),
no local compiler works — that is what the "Device:" log line reveals.

**Q: Can I run the compiled program if I only have the Termux engine?**
A: Yes — CodeC executes it inside Termux too and shows the output in the terminal, with
the same 10-second execution limit.

**Q: Does CodeC still work without Termux?**
A: Yes, on any device where the bundled Clang runs (real ARM64 phone with the updated
build). Termux is only used when you choose it or when the bundled compiler is blocked.

**Q: Why does Termux not have this problem?**
A: Termux targets API 28 on purpose (see its [FAQ](https://github.com/termux/termux-packages/wiki/FAQ)),
which keeps `exec()` of downloaded binaries legal. CodeC's new builds follow the same
approach.

## 7. Related resources

- Android 10 "Removed execute permission for app home directory":
  https://developer.android.com/about/versions/10/behavior-changes-10#execute-permission
- Termux wiki (RUN_COMMAND API used by the Termux engine):
  https://github.com/termux/termux-app/wiki/RUN_COMMAND-Intent
- Termux FAQ: https://github.com/termux/termux-packages/wiki/FAQ

---

## 8. Web Preview says "File not found: <name>" (2026-09-01, fixed `d49ac47`)

**Symptom:** an HTML file opened in the editor (typically imported/copied from
storage) shows **`File not found: <name>`** in the Web Preview when launched
with the 👁/launch action or the RUN ▶ button.

**Cause (fixed):** the preview resolved the file inside the project named by
the **editor's Nav route argument**, which becomes stale when you switch the
editor's working folder in-place — via the folder button → *Open folder*
picker, or *Save to project…*. The imported HTML lived in the new project
folder (e.g. `CodeC/projects/<imported>/index.html`) but the preview looked in
the projects root (or the previously open project) and reported it missing.

**Fix:** preview navigation now carries the real project — the drawer's launch
action passes the file entry's own project, RUN ▶ passes the editor's current
project, and live-server/auto-web previews carry the project they were started
for. Installed in the build from run `33471103959`.

**If it still happens:** tell us *where the file actually lives* (`ls` in the
terminal from the folder it was created in) — the preview only serves files
inside app-managed projects under `files/CodeC/projects/<project>/`; a file
created in the terminal's `$HOME` (or with a stray `cp` into the projects
root) is not inside a project folder and must be moved/saved into one first.

---

## 9. How to run the Phase 25.1 editor bench (owner runbook, 2026-09-04)

**What this is:** the Phase 25.1 spike measures the three editor cores
(C-now = today's editor, C-sora = sora-editor, C-compose2 = the visible-window
sketch) on YOUR phone with identical scripted input. The decision on which
core CodeC adopts is made from YOUR numbers — nothing is decided by feel.

**Steps:**

1. Open this repo on github.com → **Actions** → the latest green **Build APK**
   run → **Artifacts** → download **`CodeC-Bench`**, unzip, and install the
   APK on the phone (app name: **CodeC Bench**; it installs alongside CodeC
   and cannot touch it).
2. Battery above 30 %, phone cool, nothing else in the foreground.
3. Home screen → leave **Input mode: keys** (only flip to `direct` if a
   candidate reports `typed=0` for a typing scenario — that means it ignored
   the simulated keyboard).
4. Open a candidate card (e.g. **C-now · bench.c**), wait for the corpus to
   load and "ready — run a scenario", then tap the four scenario buttons one
   at a time. Each runs 3 repetitions with cool-downs. Don't touch the screen
   while a scenario runs.
   The first screen you open also records the **cold-open** time automatically.
5. Repeat for the other candidates (bench.c first — it's the big-file case;
   bench.html is the span-density worst case).
6. Back on Home → **Copy all** → paste the markdown into the chat. That's the
   whole device round.

**If something misbehaves:** the status line under the candidate name shows
what the harness is doing ("rep 2/3…", "scenario failed: …"). The raw numbers
also live at `Android/data/com.codeci.bench/files/bench-results.md`
(exported by Copy/Share regardless).

## 10. How to run the Phase 28.1 CodeC Keys spike (owner runbook, 2026-09-05)

**What this is:** the 28.1 gate answers ONE question — can CodeC-drawn keys
feed the editor at typing speed with the system IME never opening, and does it
FEEL instant? The 25.1 bench grew two spike cores for it: **K1-codecgrid**
(today's Compose document path) and **K2-codecgrid** (the shipping sora core).
Nothing here is in the IDE; the decision lands in
`docs/research/EDITOR_MOBILE_RESEARCH.md` §9.1.

**Steps (full detail in `docs/phases/03-editor/chat-phase28/PART_28_1_SPIKE.md` §5):**

1. Actions → latest green **Build APK** on the session branch → Artifacts →
   **`CodeC-Bench`** → install (updates the 25.1 bench in place).
2. Write your three answers + verdict in the notes box on Home FIRST (they
   ride the export): Q1 Bluetooth keyboard while suppressed? Q2 stdin-route
   kept working? Q3 TalkBack reads editor + caps?
3. Per K-screen: run the four scripted scenarios, do the "IME: allowed"
   control check (the live `ime=` number must go > 0 — that proves the
   flicker detector), then the 5-min human session on the grid.
4. `tap=…/64 drop=0 dup=0 swap=no` + `p95 ≤ 16.7 ms` + `ime max=0px` on BOTH
   cores + "feels instant" ⇒ **GO** (28.2 starts on your word). Any red ⇒
   record the no-go; the strip (L0) stays the product answer.
5. Home → **Copy all** → paste into the chat.

## 11. How to run the Phase 28.2 CodeC Keys device round (owner runbook, 2026-09-05)

> **Merged 2026-09-05** (owner command after rounds 1–3). This card stays as the standing regression pass — if a check ever fails, file it like any other bug.

**What this is:** the first time the keyboard ships INSIDE the IDE — the
28.1 spike proved the latency law; 28.2 proves the layout engine under real
use. **Since owner round 2 (2026-09-05) CodeC Keys is DEFAULT ON** ("make the
keyboard default, user can off it") — with it OFF, everything else about the
editor must be exactly as 22.x–27.x shipped.

**Steps:**

1. Actions → latest green **Build APK** → Artifacts → **CodeC-IDE** (the
   debug APK is `:app`). Install over the current build.
2. Settings → **CodeC Keys** (ships ON; the preview keyboard renders in
   Settings itself — taps there are inert by design; haptics + row-height
   slider under the same toggle). Back to the editor: the grid docks where
   the soft keyboard was; the system IME must NOT open at all. **Round-2
   checks:** every rapid arrow tap moves the caret exactly once (live-buffer
   commit — old bug: same-frame taps collapsed); hold-repeat arrows glide;
   **hold SPACE until "⇄ caret" → slide → release: the caret followed and NO
   space was typed** (hold-without-slide still inserts one); arrow FLICKS
   jump Home/End/PgUp/PgDn.
3. Run the five exit checks (`PART_28_2_LAYOUT_ENGINE.md` §3):
   - **200-char C program** with symbols, all on the grid: flick-up rows for
     digits/brackets, `SYM` for the rest; no IME opens once.
   - **Gestures:** flick-up on `p` = `0`; flick-down on `()` inserts `)` only;
     long-press TAB still indents raw while a ghost is up (then TAB ▸ accepts).
     Round-1 changes to check: caps show their release in the corner (`q¹`,
     `;:`); HOLDING `;` swaps the big label to `:` before you release; arrow
     FLICKS = Home/End/PgUp/PgDn (hold still repeats); no popup bubbles
     anymore — if any draw crash persists, send the log's FIRST lines
     (exception class + message, above these frames).
   - **Layers:** `SYM` ⇄ `ABC` one tap each. Round 3 law: EVERY symbol-layer
     key is a single character — check `%`, `*`, `(`, `)` tap exactly one
     char; `->` = `-` then `>`; the letters layer no longer changes with the
     file's language (no more `->` tail on the arrow row).
   - **Deletion:** `⌫` tap deletes, hold repeats (~150 ms/40 ms), flick-up
     deletes a word; no double-deletes.
   - **OFF switch:** flip it OFF in Settings → the system IME returns exactly
     as before (22.x intact: suggestions, autocorrect, run-stdin all normal).
4. The waived four (ride this round): the OFF→ON flip above IS the
   self-check (IME visible one way, absent the other); a **real Bluetooth
   keyboard** must still type while the grid is up; caret/selection handles
   still work; and the feel line — *does it feel instant?*
5. Paste notes to the same table shape as 28.1's round (§6 of the spike doc).

**Known costs recorded up front (not bugs):** programmatic edits = no IME
composing span (28.1 S2 verdict), no caret/selection announcements by TalkBack
until 28.4, no swipe-space between letters (spacedBy 4.dp only), and popup
bubbles overflow their cap without clipping — on purpose (strip clip bug
class — superseded after round 1: bubbles were removed entirely, previews live
IN the cap (`CodecKeyboard`'s round-1 note).

## 12. How to run the Phase 29 VS Code colour device round (owner runbook, 2026-09-05) — ✅ PASSED 2026-09-06

> Phase 29 = TextMate (VS Code grammars + themes) as the editor's analyzer.
> This card is the **exit gate**: all three parts (29.1 core / 29.2 language
> parity / 29.3 regex retirement) ship in ONE build.

**What you should see change:** a `.c` / `.py` / `.html` / `.ts` file now
colours like VS Code Dark+ (the new default editor theme) instead of the old
approximation; Go / Rust / PHP / Ruby / Lua / XML / YAML files are coloured
for the first time (they were plain before); CSS no longer looks like HTML.

**Steps:**

1. Actions → latest green **Build APK** on the session branch → Artifacts →
   **CodeC-IDE** → install.
   *(APK size: measured at **+2.10 MiB** vs `main` (22.0 → 24.2 MB) —
   over the planned +1.5 MiB budget; the weight is the TextMate engine
   chain (joni/jcodings/gson/tm4e), not the grammars (~250 KB). This
   deviation is flagged for the owner's verdict — PART_29_1 §4.5 —
   please confirm accept/direct-a-strip when reporting the round.)*
2. **Dark+ look:** open a C file with keywords, strings, comments,
   preprocessor lines, numbers. Compare with VS Code Dark+ on desktop —
   keywords blue `#569CD6`, strings orange `#CE9178`, comments green
   `#6A9955`, numbers `#B5CEA8`, functions `#DCDCAA`, background `#1E1E1E`,
   caret `#AEAFAD`, current line `#282826`, selection `#264F78`.
3. **Typing still smooth:** type ~60 keys in a long `.c` file (bench.c if
   you still have it) — no stuck keys, no lag, same feel as 28.2 (the
   analyzer is INCREMENTAL now; it should feel no worse, ideally better on
   very long files).
4. **Every language:** open (or create) one file each of `.py`, `.html`,
   `.css`, `.ts`, `.tsx`, `.go`, `.rs`, `.php`, `.rb`, `.lua`, `.xml`,
   `.yaml`, `.md`, `.sh`, `.json` — each has its own distinct VS Code-like
   colour (CSS clearly different from HTML; `.lua`/`.php`/`.rb` no longer
   plain white). A plain `.txt` file must stay UNcoloured.
5. **Theme switching:** Settings → Editor Theme → switch **Monokai**,
   **Dracula**, **GitHub Dark**, back to **VS Code Dark+** — the editor
   recolors immediately, no restart, no wrong-then-right flash of token
   colors after the switch settles.
6. **Nothing else regressed:** completions/ghost/strip still appear while
   typing (engine untouched), CodeC Keys still types (its edits go through
   the same sora buffer), find/replace + selection highlighting still work.
7. Optional but useful: the FIRST open of a `.php` or `.rb` file after a
   fresh app start may take a beat longer than usual once (their grammar
   sets are ~1 MB and load lazily — PHP/Ruby warm-up was deliberately
   deferred to keep app start light). Everything after that first open is
   instant.

**Report:** PASS/FAIL per numbered item (screenshots of the C file vs
desktop VS Code are perfect evidence for item 2). Any wrong-looking color:
name the file type + what you expected vs saw.

**If the app CRASHES during this round (2026-09-06 update):** relaunch it —
the crash-report overlay appears. **COPY ALL and paste it in chat.** The
report now starts at the record's HEADER (the `java.…Exception` line +
the first ~80 frames) — earlier builds showed only a byte-tail of the
whole log file, which cut off exactly the lines that diagnose the crash;
fixed in `591be79`. Optional before reproducing: tap **CLEAR** so the
overlay shows only the new crash. Also note the file type of the file
you opened when it crashed.

**2026-09-06 update — the open-file crash is FIXED (two layers,
`288b760` + `db56824`):** the full crash record named it:
`IllegalStateException: LayoutNode should be attached to an owner` —
the editor Column (under `imePadding()`, inside the nav transition)
measuring a detached child; a Compose 1.7.1-era bug family, fixed by
bumping the Compose BOM to 2024.12.01 (1.7.6). The CI nav-transition
repro test then caught a second, deeper bug: the VM→sora full replay's
incremental delete-all dispatched `afterDelete` into a layout whose
per-line width lists sora rebuilds ASYNCHRONOUSLY after any
`createLayout()` (font-size/language-config effects) →
`BlockIntList.removeRange` on an empty list. Fixed by making the
replay an atomic `setText`. If ANY crash recurs in this round, the
§-above COPY ALL flow still applies — the report now always starts at
the exception line.

---

## 13. How to run the Phase 30 snippets + Emmet device round (owner runbook, 2026-09-06) — ✅ PASSED 2026-09-07

> Phase 30 = **what is offered** (27 fixed *how you accept*). All three parts
> ship in ONE build: 30.1 MIT snippet packs as assets, 30.2 clean-room Emmet
> for HTML/CSS/JSX, 30.3 the engine cap 8 → 50. This card is the exit gate —
> the three parts' exit conditions are merged into one pass below.
>
> **Ran 2026-09-07 on build `ca8ec57` (run `34041185149`): the owner reported
> TWO failures — accepting a suggestion kept the typed prefix (`#in` →
> `##include <stdio.h>`) and CodeC Keys closed no brackets. No other item was
> reported failing.** Both were fixed in `d63a645` and re-tested through §14
> below: **PASSED (owner: "Yes working")**, and Phase 30 merged via PR #55.
> This card stays as the standing regression pass for the offer world.
>
> **Every chip list below was MEASURED on a host JVM driving the real engine
> over the real pack assets**, so a FAIL on the phone is a real signal and not
> a guess about what the packs contain. Writing this card also caught five
> strings the as-committed build got wrong — Markdown `head` returned **zero**
> items, Python `pr` lost `print(...)`, shell `if ` dumped 16 snippets with **no
> if-block** among them, Python `def ` offered `deft`/`defs`/`defst` but not
> `def`, and `nav>ul>li*2>a[href=#]{Link $}` was unreachable when *typed* (the
> walk-back stopped at the space inside the text node). All five are fixed in
> the build this card points at; see PART_30_1 §3.5 and PART_30_2 §3.5.

**What you should see change:** typing `for` in C now offers **5** snippets
instead of one; `i` in Python offers **13** candidates and the chip row scrolls;
`ul>li*3` on a fresh line of an HTML file expands into a real nested list; `m10`
inside a CSS rule expands into `margin: 10px;`. Snippet **labels are now mostly
the short prefixes you type** (`for`, `#inc`, `main`, `bg`) — the old tables
showed whole body lines (`for (int i = 0; i < n; i++) {`); those long labels
still appear, but only as the LAST chip of a row, where the pack has nothing
shorter to offer.

**Steps** (each is one line — type exactly what is in backticks; "chips" = the
row above the keyboard, in order):

1. Actions → **Build APK** run **`34041185149`** (tip `ca8ec57`, GREEN 4m51s —
   the build that carries the §3.5 amendment; any LATER green run on the
   session branch is equally good) → Artifacts → **CodeC-IDE** → install, then
   Settings → About and check the version line carries that run's number (29.4
   — a stale APK is the classic false FAIL, and this card's chip lists only
   match the amended build).
   *(Artifact delta vs `main`: **+116 886 B (+0.11 MiB / +0.117 MB)** — 29
   snippet JSONs, 277 KB raw ≈ 54 KB deflated, plus the resolver/Emmet code;
   Phase 29's TextMate assets and engine are unchanged.)*
2. **C snippets (30.1):** open or create `main.c`, type `for` → **5 chips**
   `for` `fora` `forc` `forg` `for (int i = 0; i < n; i++) {`. Tap the first →
   a real loop appears and the caret sits at its first hole. Then type `#inc` →
   **3** (`#inc` `#incl` `#include <stdio.h>`) → tap → `#include <stdio.h>`.
   Then `main` → **3** (`main` `mainn` `int main(void) {`).
3. **Python snippets (30.1):** create `a.py`, type `for` → **3** (`for` `forr`
   `for item in iterable:`); then type `def` followed by a SPACE → **5** (`def`
   `deft` `defs` `defst` `def function():`) — the FIRST chip must be `def`
   (trigger words still work with an empty prefix).
4. **The tail (30.1 §3.5 — four strings the pack alone broke):** in `notes.md`
   type `head` → **1** chip `# Heading` (pack-only build: nothing at all); in
   `a.py` type `pr` → **2** (`property` `print(...)`); in `run.sh` type `if`
   followed by a SPACE → **exactly 2** chips, both if-blocks (`if`,
   `if [ cond ]; then ... fi`) and NOT a 16-item dump of `echo`/`read`/`else`;
   in `site.css` type `@med` → **2** (`med` = the pack's
   `@media screen and (max-width: 300px) {…}`, then CodeC's
   `@media (max-width: 600px)`).
5. **HTML regression (30.1 exit 2):** create `index.html`, type `doc` → **2**
   (`doctype` **and** `<!DOCTYPE html> skeleton`); tap the skeleton → a full
   HTML5 document with the caret inside `<body>`.
6. **Emmet markup (30.2 exit 1):** inside `<body>` of `index.html`, press Enter
   so the caret is on a FRESH line, type `ul>li*3` → **ONE** chip labelled
   `ul>li*3` → tap → a three-item nested list, caret inside the first `<li>`,
   and the typed `ul>li*3` is GONE (replaced, not appended).
7. **Emmet, more shapes** (each on a fresh line, one chip unless noted):
   `div.card>p{Hello}` → `<div class="card">` + `<p>Hello</p>`;
   `table>tr*2>td` → **2** chips (the expansion, then the pack's `td`);
   `nav>ul>li*2>a[href=#]{Link $}` → the two links must read `Link 1` and
   `Link 2`; `a{Link $}` → `<a>Link 1</a>`; `p{Hello World}` → a space inside
   `{text}` is part of the abbreviation (30.2 §3.5); and `!` alone → the HTML5
   skeleton (30.2 exit 2).
8. **Emmet CSS (30.2):** in `site.css`, inside a rule (`div {` then a new line),
   type `m10` → **1** chip `m10` → tap → `margin: 10px;` with the caret right
   after the colon. Also `d:f` → `display: flex;` (**28** candidates: the
   expansion first, then the pack's `f…` snippets, because the prefix left
   after `d:` is `f`), `p10-20` → `padding: 10px 20px;`, `m10+p20` → two
   declarations, `mt-5` → `margin-top: -5px;`, `m10!` →
   `margin: 10px !important;`.
9. **The C gate (30.2 exit 3):** in `main.c` type `ul>li` and then `!` on a
   fresh line → **no** expansion chip (ordinary snippets/keywords only). Repeat
   in a plain `.js` file: `ul>li*3` must NOT fire there either — only `.jsx`
   and `.tsx` files do (rename the same buffer to `app.jsx` and it fires).
10. **Capacity (30.3 exit 1):** in `a.py` type `i` → **13** candidates, **8**
    chips, the row scrolls sideways; tap **⌄ more** → the panel lists **13**
    rows (MORE THAN 8). Same in `main.c`: `i` → **13**.
11. **The laws (30.3 exit 2 + Phase 27):** Enter still inserts a newline and
    never accepts a suggestion; **TAB ▸** accepts the ghost in full and parks
    the caret at the snippet's first hole; **→▸** accepts one word; ESC
    rejects; swiping down on the chip row dismisses it for that identifier.
12. **Master switch (30.1 exit 3):** Settings → Editor Settings → completion
    master OFF → type `for` in `main.c` → no chips, no ghost, ⌄ does nothing.
    Switch it back ON → everything returns.
13. **Feel:** type ~60 keys in a long file (`bench.c` if you still have it) —
    completions must feel exactly as before (the engine still runs off the main
    thread behind the 120/240 ms debounce; the pack is parsed once).
14. **Attribution:** Settings → About → the licence list mentions
    "snippet packs — MIT (rafamadriz/friendly-snippets)".

**By design, NOT bugs:** one accept parks the caret at the snippet's first hole
and there is **no Tab-stop walking** (on a phone keyboard TAB is the
indent/accept cap — Phase 27 invariant 2); a snippet inserted from sora's ⌄
panel parks the caret at the END of the insert (its item type has no
caret field) while the strip and ghost honour the hole; `.json` and `.txt`
files still get no completions at all; an abbreviation glued to a tag
(`<div>ul>li*3`, no space) fires **nothing** — the walk-back would read it as
inside the tag, so start abbreviations on a fresh line; a space ends an
abbreviation EXCEPT inside `{text}` (`ul> li*2` offers only `li*2`).

**Short version (~5 min) if you only have one coffee:** steps 1, 2 (`for` in C
→ 5 chips), 4 (all four — this is the amendment that exists because of this
round), 6 (`ul>li*3`), 7's `nav>…{Link $}`, 8's `m10`, 10 (`i` → 13 rows behind
⌄), 11 (Enter = newline), 12 (master OFF = nothing).

**Report:** PASS/FAIL per numbered item, and for any FAIL the exact text you
typed, the file name, and what appeared instead (a photo of the chip row is
perfect evidence). If the app crashes, the §12 COPY ALL flow still applies —
the report starts at the exception line; paste it in chat.

## 14. Phase 30 device round 1 — the two fixes (owner runbook, 2026-09-07) — ✅ PASSED 2026-09-07

> **PASSED 2026-09-07 (owner: "Yes working") on the `c2b392e` build — CI run
> `34078739941` GREEN, artifact `CodeC-IDE` 24 375 211 B (+117 409 B / +0.11 MiB
> vs `main`).** Phase 30 is closed and merged to `main` via PR #55 on the
> owner's command. This card stays as the standing regression pass for the two
> fixes — if a check ever fails again, file it like any other bug.
>
> You reported two bugs on the `ca8ec57` build. Both were fixed in `d63a645`
> and both were reproduced + re-measured on a host JVM against the real
> production files first. This card is ONLY those two — §13 is the full
> Phase 30 pass.
>
> **Which build:** Actions → **Build APK** → run **`34078739941`** (tip
> `c2b392e`, GREEN) → Artifacts → **CodeC-IDE**. (`34077539890` is RED on a
> sora/Robolectric flake unrelated to the fixes, and a red run uploads NO APK
> artifact.) Settings → About must show the new version (it carries the CI run
> number — a stale APK is how round-1 reports went sideways in Phase 29).

**Fix 1 — accepting a suggestion now deletes what you typed (all surfaces).**

What was wrong: the accept span was the *identifier* run at the caret, and `#`
is not an identifier character — so typing `#in` and tapping
`#include <stdio.h>` replaced only `in` and left the `#` you had typed, giving
`##include <stdio.h>`. Fine while every snippet began with the word you typed;
the packs and Emmet ship items that don't.

1. `main.c`, type `#in` → tap the **`#include <stdio.h>`** chip → the line reads
   **`#include <stdio.h>`** — exactly one `#`, nothing left of `in`.
2. Same, but accept from the **⌄ more** panel (CodeC Analyzer list) → same result.
3. `int mai` → tap **`main`** → **`int main() {`** … (the whole `int mai` you
   typed is gone, not just `mai`).
4. `site.css`, type `@med` → tap **`@media`** → one `@`, no `@med@media …`.
5. `index.html`, type `doc` → tap **`doctype`** → one `<!DOCTYPE html>`, no
   `doc<!DOCTYPE html>`.
6. **Ghost law unchanged:** type `doc` in `index.html` and the ghost still shows
   the rest of `<!DOCTYPE html>`; **TAB ▸** accepts it in full; **→▸** takes one
   word; **ESC** rejects; **Enter inserts a newline and never accepts** (27.x).
7. Regression half: in `main.c` type `for` → tap a chip → the snippet replaces
   `for` (not more, not less); type `ma` where the document also contains `main`
   elsewhere → accepting an identifier must not eat other text.

**Fix 2 — CodeC Keys now auto-closes brackets, and `{` + Enter splits the pair.**

What was wrong: auto-pairing was suppressed for anything that wasn't the system
IME's text field — a leftover parameter named `isStrip` from when the only
non-IME surface was the key strip. CodeC Keys is a full typing surface (28.2),
so its brackets got strip behaviour: one character, no closer.

8. With **CodeC Keys ON** (Settings → CodeC Keys), in `main.c` type each of
   `(`, `[`, `{`, `"`, `'` → each inserts the **matching closer** and the caret
   lands **inside** the pair: `()`, `[]`, `{}`, `""`, `''`.
9. Type `int main()` then Enter, then `{` → you get

   ```c
   int main()
   {
   }
   ```

   with the caret between the braces; press **Enter** again →

   ```c
   int main()
   {
       |
   }
   ```

   the caret **indented on its own line** and `}` on the line after — this is
   the exact shape you asked for. Keep typing `return 0;`: it stays at that
   indent.
10. The pair is not doubled: with the caret between an existing `{` and `}`,
    pressing Enter still splits it (old behaviour kept); typing `{` when the
    closer is already the next character does not add a second one.
11. Python: `def f():` then Enter → the next line is indented (the `:` rule is
    untouched).
12. **The strip stays single-character:** tap a `{` or `(` chip on the key strip
    above the keyboard → it inserts **one** character (a strip tap that quietly
    adds a closer is a surprise; that half is deliberately unchanged).
13. **OFF switch:** Settings → CodeC Keys OFF → the system IME returns and
    pairing behaves exactly as it did before this round.

**By design, NOT bugs:** the ghost paints only what is byte-true after the
caret, so `<!doc` shows no ghost (case differs from `<!DOCTYPE`) while the chip
and the panel still accept it and still delete all five typed characters;
`<` pairs in markup/C-like files as it always did (SmartTyping's own language
gate decides), and a strip chip never auto-pairs (step 12).

**Report:** PASS/FAIL per numbered step; for any FAIL the exact keys you typed,
the file name, what appeared, and whether CodeC Keys was ON or OFF.

## 15. Phase 31.5/31.6 — LSP chips in the editor (owner runbook, 2026-09-08)

**Goal:** prove IntelliSense items appear in the **chip strip** (not only ⌄ more) after a language server is installed.

1. Install the C/C++ IntelliSense card: Packages → **C/C++ IntelliSense (clangd)** → install (`pkg install -y clang`). Confirm `clangd` exists (`which clangd` in Terminal).
2. Open or create a project file `main.c`. Type a small program that uses `stdio.h` (`#include <stdio.h>` then `int main() { fr`).
3. Wait ~1 s after the last key (the LSP merge is the **debounced** completion pass). The chip strip should offer `fread` / `free` / similar **members snippets cannot invent**.
4. Tap a chip → it inserts. Ghost (if visible) should match rank-0.
5. Settings → Completions **master OFF** → chips fall back to snippets only; no clangd process should stay (check Terminal `ps` if you want).
6. Master ON again → type; chips return after the debounce.

**PASS:** step 3 shows an LSP member in the chip strip. **FAIL:** chips stay snippet-only after 2 s, or the editor hangs on a keystroke.

**By design:** the first completion after install may take ~1.5 s (clangd index); later keystrokes stay snippet-instant and refresh chips after debounce. JSON files now have chips only after the vscode-json-language-server card is installed (the engine has no JSON snippets).

## 16. Phase 32 phone canvas — device round (owner runbook, 2026-09-09) — ✅ PASSED 2026-09-09

**Goal:** the editor regains screen while typing, and the hidden 5-tab bar comes back when you want it.

1. Open a C file in the editor. Tap into the code so the **soft IME** (or CodeC Keys, if Keys is default ON) appears.
   - The **5-tab bar must disappear** and those lines become editor. With CodeC Keys up, a thin **handle** ("Show tabs" + pill) sits at the very bottom.
2. **Tap the handle** (or swipe it up) — the 5-tab bar **returns** while the editor buffer is untouched (no lost text/undo).
3. **Leave the editor** (tap Terminal, then back to Editor) — the bar is **back** normally; when you focus the editor + keyboard again it hides again (reveal is not sticky across navigation).
4. **One meaning row:** with CodeC Keys ON, type a prefix that opens chips — at most **one** row of chips between the code and the letter keys; the Phase 27 utility-key strip must NOT also appear.
5. **Output peek + jump:** RUN a file with a deliberate error (e.g. `int main( {`). The output panel expands with the error. **Tap the `file:line` error** in the output — the caret lands on that line in the OPEN file (the user's file, never `source_<stamp>.c`).
6. With Keys OFF (Settings) confirm the L0 strip/IME behaviour is unchanged (the 22.x recipes still hold).

**PASS:** steps 1–6 all hold. **FAIL:** the bar stays during Keys/IME, the handle does not restore it, the buffer is lost, two chip/key rows stack, or a diagnostic tap opens/jumps to a temp `source_*.c` file.

**Result (2026-09-09, owner): "All test passed on device"** — steps 1–6 PASSED.

## 17. Phase 33 — "can't run a C file in my HTML project" (2026-09-09, fixed on `arena/01a083fc-codec`)

**Symptom (owner):** "I have a html project and where i have c files but i can't run the c file it's opening the index.html."

**Root cause:** `EditorViewModel.runActiveFile` returned early for any project typed `web` (`if (web) return`), so a C/Python file inside an HTML project could never run; and the RUN chooser's "run current file" arm still routed web projects through the old "preview the web entry" branch.

**Fix:** a pure `ProjectRunTarget.isRunnableSource(rel)` — a file with a run profile that is NOT the web preview (main.c/main.py/… run; index.html/style.css don't) — now gates both the editor's RUN dispatch (`runOpenFile`) and the ViewModel's web-project early-return, so RUN on a C file in an HTML project compiles/runs it in the panel. Superseded by §18: the chooser is now driven by the user-set default, not the project entry.

**How to verify (device):** in an HTML project, open a `main.c` (or `main.py`) file → tap RUN ▶ → it compiles and runs in the Output Panel (the open tab stays). Opening `index.html` and tapping RUN still previews it. (With a launch default set, RUN instead asks "Run default / Run open" — see §18.)

**CI:** `34309463999` ✅ GREEN first try (tip `9a11382`, 5m58s).

## 18. Phase 33 — RUN runs the open file by its type; a user-set default adds "default vs open" (2026-09-09, `arena/01a083fc-codec`)

**Owner's model:** a project that is a web showcase (`index.html` + css/js) whose real content is a folder of `.c` practice files (e.g. `Code-with-C`).

**Behaviour now:**
- RUN ▶ on a `.c` (or `.py`/`.js`) file compiles/runs it in the Output Panel **even inside a `web` project** — it never opens `index.html` for a source file.
- RUN ▶ on an `.html` file previews it.
- If you set a **default** (open a runnable file → ⋮ → **Set as launch default**), then RUN ▶ on a *different* file asks **"Run `<default>` / Run `<open>`"**. No default set → RUN just runs the open file. Clear it with ⋮ → **Clear launch default**.

**How to verify (device):**
1. In a web project with `index.html` and a `main.c`: open `main.c`, tap RUN ▶ → it compiles and runs (Output Panel), the open tab stays.
2. Set `main.c` as the launch default (⋮ → Set as launch default), open another `.c`, tap RUN ▶ → dialog offers "Run main.c / Run <other>".
3. Open `main.c` itself, tap RUN ▶ → runs directly, no dialog.
4. Open `index.html`, tap RUN ▶ → previews it (and 👁 preview still works).

## 19. Phase 33 — cloned/imported ("auto") projects: RUN on a C file opened index.html (2026-09-09, `arena/01a083fc-codec`)

**Owner bug:** "Still same problem index.html opening not the file i am in." The
`Code-with-C` repo is cloned/imported, and clone/import writes the project as
type `auto` (spec §2.3.2). RUN ▶ with a `.c` file open still previewed
`index.html`.

**Root cause (device-log + code):** for an `auto` project, `EditorViewModel.runFile`
calls `ProjectRunDetector.detect(root, activeFile)`. The detector only special-cased
`app.py` / `server.c` / `main.py` / `.html` as the active file; a plain
`C Programming/01_…_conversion.c` gave "no hint", so the root scan ran and hit
`index.html` first → `AutoRunPlan.Web("index.html")` → `webPreviewHandler` →
preview. The active file was silently shadowed by the root `index.html`.

**Fix:** `ProjectRunDetector.detect` now treats ANY other runnable source open
in an `auto` project (a registry run profile that is not the web preview —
C/C++/Python/JS/shell, via the pure `ProjectRunTarget.isRunnableSource`) as
`AutoRunPlan.Project(c|python)`, so it falls through to the normal registry
run on the open file. The no-active-file scan (Projects-hub card) is unchanged
and still reports the web family for a repo whose root has `index.html`.

**How to verify (device):** clone `Code-with-C`, open `C Programming/01_…_conversion.c`,
tap RUN ▶ → it compiles and runs in the Output Panel (tab stays on the C file);
`index.html` still previews when you open it and tap RUN ▶.

**CI:** `34317268507` ✅ GREEN first try (tip `270c70d`, 5m45s).

## 20. Phase 33 — "C Programming/02_…_of_three.c": `tcc: error: file '…/Code-with-C/C' not found` (2026-09-09, `arena/01a083fc-codec`)

**Owner bug:** after §19 (the open file now runs instead of previewing index.html),
compiling a file whose PATH has a space failed: the Output Panel showed
`cc 'C Programming/02_largest_smallest_of_three.c' -o bin/…` and TCC reported
`tcc: error: file '…/Code-with-C/C' not found` — the space path had been
word-split into `C` + `Programming/…`.

**Root cause:** the outer shell quoting was correct end-to-end (`planFor` and
`TerminalHandoff` both `shellEscape` the source), and the `cc` frontend
received the source as ONE argument. But the `cc` script itself flattened the
converted arguments into a string (`converted="$converted $arg"`) and expanded
it UNQUOTED (`… $converted …`) in the TCC invocation — `$converted` held the
absolute path `/data/user/0/…/Code-with-C/C Programming/02_…_of_three.c`, so
unquoted expansion split it at the space and TCC only saw `C`.

**Fix:** `ShellEnvironment.ccScript()` now rebuilds the argument list with
`set -- "$@" "$arg"` while iterating a saved arg count, and passes them to TCC
as `"$@"` (each converted argument stays its own word, spaces intact). The
`-o` value is still captured to `outfile` and quoted. `ShellBootstrap.prepare`
rewrites the script on every RUN, so the fix lands with the next APK.

**How to verify (device):** clone `Code-with-C`, open
`C Programming/02_largest_smallest_of_three.c`, tap RUN ▶ → it compiles and
runs in the Output Panel. Host regression: `ShellEnvironmentTest.cc script
passes a source path containing spaces as one argument` (fake TCC records its
argv; the space path must arrive as a single `ARG:` line).

**CI:** `34321154191` ✅ GREEN first try (tip `fa34750`).

## 21. Phase 33 — "tcc: error: undefined symbol 'main'" on `C Programming/01_…_conversion.c` (2026-09-09, `arena/01a083fc-codec`)

**Not a CodeC bug — the repo's structure.** `Code-with-C` is a multi-file MENU
project: `C Programming/main.c` is the ONLY file with `int main()`; each
numbered file defines `void programNN(void)` (called from the menu). Compiling
one fragment on its own links no `main`, so TCC correctly reports
`undefined symbol 'main'`.

**What CodeC now does:** when a build fails with the "no main" linker
signature (`undefined symbol 'main'` from TCC, or ``undefined reference to
`main'`` from ld), the Output Panel appends a plain-language hint —
"This file has no main(). It looks like part of a multi-file project…"
(pure `CompilerDiagnostics.looksLikeMissingMain`, host-tested).

**How to actually run the menu project (multi-file build):**
1. Open the project, tap ⋮ → **Edit run config** (the `.codec.json` override).
2. Build: `mkdir -p bin && cc 'C Programming/'*.c -o bin/menu` (compiles
   `main.c` + all the program files together).
3. Run: `./bin/menu` — the menu starts; pick a program number.
For the owner's OWN practice projects, each `.c` file should carry its own
`main()` so RUN ▶ compiles and runs that single file directly.

**How to verify (device):** open `C Programming/01_…_conversion.c` → RUN ▶ →
build fails and the hint line appears; then set the `.codec.json` above → RUN ▶
compiles all files and runs the menu.

**CI:** `34323755844` ✅ GREEN first try (tip `6a6d36b`).

## 22. Phase 33 — self-contained C files whose entry is not `main` now RUN automatically (2026-09-09, `arena/01a083fc-codec`)

**Owner model:** every `.c` practice file is a complete program; its entry may
be named `program01` / `solve` / `run` / … rather than `main`.

**Behaviour now:** RUN ▶ on a single C file with no `main` but EXACTLY one
function compiles it through a generated wrapper (written under the app cache,
never the project) that `#include`s the file and supplies `main()`, then runs
the result. So `C Programming/01_number_base_conversion.c` runs `program01()`
directly — no `.codec.json` needed. A file that defines `main` (or several
functions with no `main`) is left on the normal path; the §21 hint still
covers the genuinely ambiguous cases.

**How to verify (device):** clone `Code-with-C`, open
`C Programming/01_number_base_conversion.c`, tap RUN ▶ → the Output Panel runs
program 01 ("Enter the number: …") and accepts scanf input. Opening
`C Programming/main.c` still runs the menu.

**CI:** `34330372322` ✅ GREEN first try (tip `36e4fda`).

## 23. Phase 33 device round ✅ PASSED (2026-09-09, `arena/01a083fc-codec`, owner: "Ok working as i wanted")

The owner's practice-project model, end to end, on the Code-with-C repo:

1. Open `C Programming/01_number_base_conversion.c` in the web showcase → RUN ▶
   compiles and runs the file (the auto-project fix §19 + space-path fix §20 +
   non-`main` entry wrapper §22 all hold together), never previewing `index.html`.
2. Set a launch default (⋮ → Set as launch default) → RUN ▶ on a different file
   asks "Run default / Run open".
3. Open `index.html` → RUN ▶ still previews it.

**Result:** all steps behave as the owner described; the owner commanded the
merge ("Then merge") → **✅ MERGED to `main` via PR #57**.

## 24. Phase 33.1–33.3 first-hour UX — historical device round (owner runbook, 2026-09-09)

> **Historical:** this checklist records the original C/Python/HTML welcome flow.
> New installs now use the animated first-run introduction and Orbit Shift
> described in [`README.md`](../../README.md)
> and [`FIRST_RUN_EXPERIENCE_RESEARCH_20260930.md`](../research/FIRST_RUN_EXPERIENCE_RESEARCH_20260930.md).
> Keep the 2026-09-09 results below as history, not as the current launch checklist.

**Goal:** a fresh install opens on three starter tiles, the Packages hub opens
on Languages, and the app no longer calls itself a C-only IDE.

1. **Fresh install** (uninstall + reinstall, or Settings → About → "Show the
   welcome screen again" → restart). The app opens on the **welcome**: three
   tiles only — **C / Python / HTML** — with no bottom tab bar.
2. **Tap C.** A "C Starter" project with `main.c` opens in the editor; **RUN ▶**
   compiles with the built-in TCC and prints `Hello, CodeC!` — **no Packages
   speech, no install dialog**.
3. **Second launch.** Kill and reopen the app — it opens the `main.c` you left
   in (last file), **no tiles**.
4. **Python gate.** Settings → About → "Show the welcome screen again" → tap
   **Python**. `main.py` opens; RUN ▶ shows the install sheet **only if
   `python` is not installed** (with python installed it just runs).
5. **Packages hub.** Open the **Packages** tab. It opens on a
   **Languages & IntelliSense** section (python, nodejs, clang, TCC, the
   `intellisense-*` cards); **Unix tools** is a collapsed header that expands
   on tap; INSTALL python still streams `pkg install -y python` in the
   Terminal.
6. **Identity.** Settings → About shows "CodeC — write and run C, Python,
   JavaScript, and HTML on your phone. C works offline with no setup."
   (not C-only). Delete every project so the Projects list is empty — the
   empty state shows the three starter tiles, and tapping one creates the
   project and opens its file.

**PASS:** steps 1–6 all hold. **FAIL:** the welcome does not show on a fresh
install, RUN ▶ on the C tile asks for packages, the second launch shows tiles
again, the Packages hub opens on Unix tools, or About/README still read
C-only.

**Result (2026-09-09):** CI `34346424311` ✅ GREEN first try (tip `5db9e33`;
assemble + unit tests + lint); **device round ✅ PASSED** (owner: "Device
test pass"). Merge HELD on the owner's command while the UX/UI phases 34–37
are queued.

## 25. Phase 35 editor typing feel — device round (owner runbook, 2026-09-09)

**Status: ✅ DEVICE-PASSED by owner report ("Device test pass").** The
implementation tip is `317b89a`, documentation follow-up `88839cd`, and Build
APK CI `34367008019` plus current-tip CI `34367770583` are GREEN. The owner did
not provide device/model/measurement details; this record intentionally does
not invent them. The checklist below remains the reproducible recipe for a
future regression round.

Install the CI APK from the Phase 35 build, then run this matrix on the
slowest available phone and at least one other Android device:

1. Settings → CodeC Keys → leave **Keep the code keyboard open while editing**
   ON. Open a long file, type a burst, switch to Output and back, and confirm
   CodeC Keys stays mounted without re-tapping. Collapse it from ⋮, confirm the
   explicit collapse wins, then leave and re-enter the editor and confirm the
   ON default returns. Turn the setting OFF and confirm the system IME is
   usable again.
2. Run an interactive program. While it waits for stdin, confirm the system
   IME appears; after the run ends, confirm CodeC Keys returns when the setting
   is ON.
3. Type a burst with the system IME and with CodeC Keys. The caret should stay
   solid and glide with the text, without a per-key jump; after about 0.5 s of
   idle it should resume its normal blink. Tap/drag to select text and confirm
   selection handles and editing still work.
4. Open a file without tapping the code area: confirm there is no insertion
   caret, no forced scroll-to-caret, and no `Ln 1, Col 1` status bar. Tap near
   the middle of a line and type; the caret must appear at that exact tap.
   Press a CodeC Keys cap before tapping and confirm it starts at the end of
   line one and the edit is retained.
5. Complete the measurement card in `docs/phases/03-editor/chat-phase35/MEASUREMENT_CARD.md`
   at small, 2,000-line and 10,000-line files with p50/p95/p99. Also verify
   undo/redo, `()` pairing, `{` + Enter splitting, ghost/chip acceptance,
   Gboard/Samsung/SwiftKey composing text, and tab switching.

Record Android version, OEM, keyboard, density/screen size, file sizes, the
numbers, and any failure here before changing the phase to DEVICE-PASSED.

## 26. Phase 36 terminal speed & feel — device round (owner runbook, 2026-09-09)

**Status: ✅ DEVICE-PASSED by owner report.** The original Phase 36
acceptance and the follow-up checks for the three reported terminal
regressions passed after fixes `da126cf` and `11fe8d7` on
`arena/01a086a0-codec`; Build APK CI `34374983032` and `34375710614` are GREEN.
The owner authorized merge; **PR #60 is MERGED to `main`** after its final
checks passed.

### 26.1 Cold-start measurement and state

1. Install the Phase 36 APK on the slowest available phone and one other
   Android device. Clear/force-stop CodeC, then open Terminal cold. Confirm the
   terminal immediately shows **starting shell…**, the first usable prompt is
   followed by **running**, and no blank/exited-looking gap is mistaken for a
   dead shell.
2. Open Logs and capture the startup card containing tap→userland-done,
   userland-done→prepare-done, prepare-done→prompt, and tap→prompt. Record
   device model, Android version, cold/warm result, and the numbers. Do not
   choose a latency optimization by intuition; identify the largest measured
   split.
3. Re-open Terminal warm several times. Confirm a marked valid userland is not
   re-extracted or release-probed on every open, compiler-setting changes cause
   a fresh preparation, and a forced userland reinstall invalidates the
   preparation and replaces the shell.

### 26.2 Session behavior and handoff

4. While a fresh shell is starting, dispatch at least three ordered commands
   from Packages/run handoff (for example install, `cd`, then a run command).
   Confirm each runs once, in order, only after the actual first prompt; there
   must be no fixed-delay race or dropped command. Repeat with two sessions and
   confirm each session keeps its own queue and interactive input.
5. Verify Ctrl+C, terminal rendering, resize, paste/typing, restart, close,
   session switching, and the session cap. A normal shell exit must display
   **exited (code)**; a live shell must display **running**.
6. Trigger the forced userland reinstall. Confirm every old shell is stopped,
   the replacement visibly says **userland was updated — session restarted**,
   and the new prompt remains usable. Confirm `cc` still compiles with the
   configured standard/warnings/optimization and package/run handoff still
   reaches the intended project.

The owner reports the original Phase 36 and follow-up device checks passed.
The exact device matrix and measurements were not supplied, so none are
invented here. Merge is authorized by the owner after the green PR checks.

### 26.3 Owner follow-up: streaming, background survival, and switching

The original Phase 36 device acceptance passed, and the owner then validated
these three follow-up regressions separately from the cold-start recipe:

7. **Progressive package output.** Install a package that is not already in the
   userland cache, or run a download large enough to last several seconds.
   Apt/dpkg download and install progress must visibly update while the command
   is running, including carriage-return progress rewrites; it must not appear
   as one final batch. The fix removes `friendly_apt()` command substitution,
   so the PTY and existing emulator/RenderPump remain the streaming path.
8. **Background survival.** Start a long-running download or command, lock the
   screen or background CodeC for longer than ten minutes, and return. The
   command must still be running and its output/history must be intact. An
   active session promotes `TerminalForegroundService` and uses the app's
   process-priority contract; the old ten-minute wake-lock timeout is gone.
   Close/stop every session and confirm the foreground notification and wake
   lock are released rather than leaving CodeC alive indefinitely.
9. **Session switching.** Open two sessions, produce distinct output in each,
   and switch repeatedly while each is idle at `codec $` and while one is
   running a command. There must be no injected blank lines, duplicate
   `codec $` prompts, lost history, or cross-session command delivery. Terminal
   geometry is propagated to every session and seeded before a new PTY starts,
   avoiding a switch-only `SIGWINCH`/readline redraw. Explicit restart and
   close behavior must still work.

**Result:** items 7–9 passed on the owner's device validation. The owner
reported device acceptance and authorized merge; the exact device matrix was
not supplied, so none is invented here.

## 27. Phase 38 — "Permission denied" when a build runs the downloaded compiler: the Output Panel now prints the Termux-fallback steps (2026-09-10)

**Symptom.** A C/C++ build fails and the Output Panel shows a line like
`sh: /data/.../bin/clang: Permission denied` (or
`compiler-wrapper.sh[11]: …clang: Permission denied`). This is Android
refusing to *execute* a downloaded toolchain binary — the W^X policy for
apps targeting API 29+, a `noexec` mount (some emulators / cloud phones),
or a broken toolchain.

**What changed in Phase 38.2.** The four setup steps used to live in
Settings → "Termux Engine" → "How to enable". That card is **gone** (the
engine was never user-selectable — Phase 21 removed the picker). The
steps now appear **in the Output Panel, on the failed build itself**, as
a `SYSTEM` line under the error — generated by the pure
`CompilerRemediation` helper, so the text has exactly one home in code.

**The steps (quoted verbatim from `CompilerRemediation.STEPS` — this doc
is the wording source; keep them in sync):**

1. Install Termux 0.109+ from F-Droid or GitHub (termux.dev).
2. In Termux run: `echo "allow-external-apps=true" >> ~/.termux/termux.properties && termux-reload-settings`
3. Grant CodeC the **"Run commands in Termux environment"** permission
   (Android Settings → Apps → CodeC IDE → Permissions → Additional
   permissions).
4. In Termux run: `pkg update && pkg install clang`

**Verification.** `CompilerRemediationTest` (host): the shell and wrapper
signatures yield the remedy; ordinary compile errors (`error: unknown
type name`), a compiler "cannot open output file … Permission denied"
diagnostic, and git's `Permission denied (publickey)` yield **nothing**
(the detector requires an exec marker and refuses `error:` lines).

**Notes.** The fallback engine itself (`TermuxCompiler`,
`CompilerService` AUTO chain), the `com.termux.permission.RUN_COMMAND`
permission and the `<queries>` entry are all **unchanged** — Phase 38.2
removed the *panel*, not the mechanism.

## 28. A red `Build APK` you cannot read → read its annotations (agent runbook; Phase 40.4, 2026-09-10)

**Symptom (what happened on `arena/01a08b68-codec`):** 16 consecutive red
`Build APK` runs, 2 hours, every one failing in the Kotlin front end in under
2.5 minutes, with the *same* errors repeating across runs — because nobody read
the output. The sandbox cannot open CI logs (`gh run view --log-failed` and
`gh api …/jobs/<id>/logs` both fail: the log blob host is unreachable), but the
errors are still readable — GitHub keeps them as check-run **annotations**.

**Read them (sandbox):**

```
python3 scripts/ci_annotations.py                 # latest run on this branch
python3 scripts/ci_annotations.py 34489229134     # a specific run
```

**Read them (owner's browser):** repo → **Actions** → the `Build APK` run →
the `Assemble debug APK` step → **Annotations** (the same `e: file:///…` lines).

**Rules that prevent the loop:**

1. Compile the pure Kotlin locally first (`rule.md` §9: jdk4py + kotlinc; the
   harness in the Phase 40.4 record compiles the real `ui/projects` files).
2. Never push a second time with the same error signature: read the annotation,
   fix *that line*, push once.
3. Fix in place. 11 "Rewrite X" commits in that loop moved the errors instead of
   removing them.
4. Only call APIs that exist in this repo; open the owning file first
   (`GitRedactor`, `GitErrors`, `GitManager` are all Android-free and testable).
5. Two red runs, same signature = wrong strategy. Stop, re-derive from the
   phase doc.

## 29. Text is hard to read / "it is violet 💜 but not very good to read" (owner report; Phase 40.5, 2026-09-10)

**What it was.** The accent was stored as a raw `#AARRGGBB` (default
`#FF6200EE`, the Android Studio template violet) and pushed straight into
`colorScheme.primary` for **both** themes. `#6200EE` is a light-theme colour:
on the dark surface it is **2.25:1**, where WCAG 2.2 AA (§1.4.3) wants 4.5:1
for body text — and white on it was 1.72:1, so accent buttons were as bad. In
the light theme the same value is a fine 7.44:1, which is why only dark mode
looked broken. Material 3 solves this with tonal roles (primary = tone 40 in
light, tone 80 in dark); the app never applied that to a user's accent.

**The fix (what to check if it ever regresses).**

1. `AccentPalette.rolesFor(seed, dark, surface)` (`ui/theme/CodecPalette.kt`)
   keeps the accent's hue and moves only its lightness until it clears 4.5:1 on
   the surface the theme actually draws; `onPrimary`/`onContainer` are measured
   (`Contrast.onColorFor`), never assumed. All twelve roles come from the
   accent (`secondary` = less chroma, `tertiary` = hue +60°).
2. Colours drawn on a **translucent** surface must be derived from that surface,
   not from the base surface: the editor status bar (`surfaceVariant` @0.5 over
   `surface`) and the key caps (`surface` @0.9, or the accent tint) compute the
   composited colour and correct their text against it (`Contrast.ensureReadable`).
   This is the rule that was missing in nine places.
3. Every token in `CodecPalette` carries its measured ratio in KDoc, and
   `AppContrastTest` (16 cases) + `ChromeContrastTest` (7) re-derive all of
   them — the chrome test reads the alphas **out of the UI sources**, so raising
   one fails the build. `:app:testDebugUnitTest` runs both in CI through the
   `gradle-bootstrap` bridge.

**"It is still violet" — read this before filing it.** The default accent is now
**CodeC green `#3DDC84`**, but a value already stored on the device is never
rewritten (a user's choice must survive an update). Settings → Appearance will
show the stored accent; tap **CodeC green** to switch. A clean install starts
green.

**Not covered on purpose (WCAG 2.2 §1.4.3 exceptions):** disabled controls
(they must read as disabled), and decorations with no information of their own
(the status bar's `·` separators, the bottom-sheet drag handle, the keyboard's
pressed-state tint — the pressed cap's *label* is still 6.01:1 dark / 6.45:1
light).

**Measured before → after highlights:** muted panel text 2.90:1 → 6.31:1 ·
output-header legend 4.44 → 5.80 · QR fallback 4.16 → 5.44 · terminal
"shell failed" 4.17 → 4.63 · project tiles 2.57/2.78/4.32/4.23 → 5.02/5.13/5.72/5.10 ·
hub rows 3.68/4.47 → 5.17/5.90 · editor comments (monokai/dracula/github)
3.95/3.03/3.05 → 4.99/5.47/4.77 · bottom-nav labels (light) 3.53 → 5.23 ·
status "LF" (light) 3.78 → 8.17 · key-cap tints and hints, badges (3.46) and
55 %-alpha borders (2.25, need 3:1) — all fixed and pinned. Full table:
[`phases/06-git-github/chat-phase40/PART_40_5_COLOUR_REPAIR.md`](../phases/06-git-github/chat-phase40/PART_40_5_COLOUR_REPAIR.md).

## 30. Sending feedback / where the WhatsApp button is (Phase 41, 2026-09-10; follow-up round same day)

**Settings → Feedback & Support → OPEN** (its own screen, also reachable
from the exit popup): type what happened, optionally tick *Include the
last 120 log lines* (redacted — no tokens, paths shortened) and *Include
the last crash* (prefilled after a crash), then CHAT ON WHATSAPP / COPY
REPORT / EMAIL / GITHUB ISSUE. The developer's number (+91 62967 46606)
and email are HARDCODED in the app (round 2, owner decision: feedback
always goes to the developer; there is nothing to configure and no
number/email field in the UI).

- **"A popup asks how it went when I close the app."** — that is the exit
  survey (owner-requested for the testing phase): rate with stars, SHARE
  EXPERIENCE opens the Feedback page with the rating in the report, GIVE A
  REVIEW opens the GitHub repo, and **tap back again (or EXIT) to close**.
  It is off-able: the Feedback page's *Ask for feedback on exit* switch.
- **"There is no CHAT ON WHATSAPP button."** — there is nothing to
  configure (the number is built into the app), so a missing row is a BUG:
  report it via GITHUB ISSUE. On a device without WhatsApp the button is
  still shown, but tapping it copies the report and names the number to
  write to instead of opening a dead link.
- **"CHAT is greyed out."** — write what happened first (non-empty text
  enables CHAT); COPY REPORT and GITHUB ISSUE always work.
- **"Tapping CHAT copied the report instead of opening WhatsApp."** —
  WhatsApp is not installed on the device (or could not open). The toast
  says so and the number to write to is shown under the button — the
  report is never lost.
- **"Nothing was sent, right?"** — right. CodeC only opens the target app
  with the message typed; you read it and press send yourself. The
  checkboxes reset to a fresh choice every visit — nothing is attached
  silently.
- **"The report is cut short."** — the WhatsApp draft is budgeted (1 800
  chars) so the URL survives OEM browsers; the report says
  `[log trimmed — use COPY FULL REPORT for the whole thing]`. COPY REPORT
  has no budget.

## 31. `UserlandInstallerTest` red on "Connection reset" — a loopback keep-alive race (2026-09-10)

**Symptom:** `Build APK` red on one test only —
`UserlandInstallerTest.missing shared library is diagnosed and phase 2 fallback works`:
`expected fallback Installed, got Failed(message=Connection reset)`.

**Cause (read from the code, not guessed):** the test serves the bootstrap
over an in-process loopback `HttpServer`; `DownloadManager` downloads with
`HttpURLConnection` + `Range` resume. The JVM keep-alive pool reuses a
connection the test server has just closed (idle timeout under CI load) →
the ranged GET goes down a stale socket → "Connection reset". Ranged
requests are not transparently retried, so it surfaces as `Failed`.
Timing-dependent: the same suite passed on the four previous runs of this
branch (`34525080153`, `34525817215`, `34529280630`, `34530054784`).

**Not a Phase 41 fault** — the diff touches feedback UI only; the download
path is Phase 2-era and unchanged.

**Disposition:** retrigger (docs-only commit / new run of the same code).
If it recurs, the for-cause fix is a bounded retry-on-reset around
`DownloadManager`'s connect (which would ALSO make real-device downloads
more robust on flaky mobile networks) — recorded here so the next
occurrence starts at the root cause, not at the symptom.

## 32. `pkg: not found` after you closed CodeC during the one-time install — and the setup bar that prevents it (Phase 44, 2026-09-12)

**Symptom (the owner's report, verbatim):** *"Userland is installing but the test
user don't know it's installing so they close app before it complete than letter
when they try to install any other pkg got errors"* → *"If it opens the terminal
1st and show a warning don't close the terminal while userland is installi[ng]"*.

**What was actually wrong — three separate things, all in the code:**

1. The download started at *process start* (`TerminalViewModel.init`) and its
   progress only ever reached the terminal emulator's buffer, so a user who
   never opened the **Term** tab never saw it happening.
2. No foreground service and no wake lock during the download (both were gated
   on "a session is alive", which is false while the install runs), so Android
   could doze or kill it mid-flight.
3. `UserlandInstaller.swapPrefix` had a kill window between its two renames:
   killed there, `usr` is **gone** and an orphan `usr.old-*` stays forever —
   next launch offline → the install is skipped → `pkg: not found`. That is the
   owner's exact symptom, and nothing ever cleaned the orphan.

**What you see now (any build containing Phase 44):**

| Surface | Text |
|---|---|
| Setup bar, **every tab** | `Setting up CodeC's Linux tools — 42 % · C works right now` (no ✕ until setup is finished and the tools really work) |
| Fresh install | the **Terminal tab opens first**; above the chip: `Don't close CodeC — it is finishing a one-time setup (42 %)`; the chip itself: `downloading userland 42 %` → `verifying download…` → `unpacking userland…` → `running` |
| Status bar | `Downloading CodeC's Linux tools — 42 %` with a progress bar, for the whole download (when notifications are allowed; nothing crashes when they are not) |
| Packages tab | one honest sentence — `CodeC is downloading its Linux tools (58 %). Don't close the app — this happens once.` — plus **VIEW SETUP**. Nothing is silently queued |
| Editor (non-C run / install) | the same sentence in the Output Panel, ending `C works offline right now.` |
| Offline | `CodeC needs the network once to finish setting up its Linux tools. C works offline right now.` — never "using built-in cc" |
| After a kill | on the next launch CodeC repairs itself and says so **once**: `Setup was interrupted; CodeC restored your Linux tools.` |

**C is never gated.** `RUN ▶` on a `.c` file and `cc hello.c -o hello` in the
terminal work at every percentage of the download (TCC lives in the APK).

**If you still get `pkg: not found`:** open the **Term** tab and tap **⬇**
(install / repair the Linux tools). If the bar claims the tools are ready but
`pkg` still fails, that is a Phase 44 bug worth reporting — the gate now checks
the **real** `$PREFIX/bin/pkg` (exists, executable, non-empty) instead of a
marker file, so a false "ready" means the check itself is wrong. Include the bar
text and Settings → **Logs**.

**Why the repair is safe:** the ledger records the attempt phase with
`commit()` (never `apply()`), the boot repair restores the newest `usr.old-*`
only when `usr` is missing, and the sweep touches **only** `usr.old-<digits>`
and `.userland-staging-<digits>` directories directly inside the app's files
directory — never `projects/`, never a live prefix, never anything newer than
the repair itself.

**Device round:** [`phases/09-onboarding-setup/chat-phase44/DEVICE_ROUND.md`](../phases/09-onboarding-setup/chat-phase44/DEVICE_ROUND.md)
— 12 rows including the three kill points (mid-download, mid-extract, mid-swap)
and the owner's `pkg install python` afterwards. **Not yet run** (no device in
the agent sandbox), so Phase 44 is 🚧 IMPLEMENTED, not tested on hardware.

## 33. Seven `Unresolved reference` errors from ONE missing constructor parameter (agent runbook; Phase 44, 2026-09-12)

**Symptom:** `Build APK` red with a burst of errors that all point at *member
accesses* in a single file — run `34692621773` (tip `e3d1e64`):

```text
TerminalViewModel.kt:88:28   None of the following candidates is applicable:
TerminalViewModel.kt:515:22  Unresolved reference 'installIfNeeded'.
TerminalViewModel.kt:521:17  Cannot infer type for this parameter. Specify it explicitly.
TerminalViewModel.kt:537:56  Unresolved reference 'releaseTag'.
TerminalViewModel.kt:549:60  Unresolved reference 'message'.
TerminalViewModel.kt:550:55  Unresolved reference 'message'.
TerminalViewModel.kt:672:32  Unresolved reference 'installedRelease'.
```

Every one of those members **exists**: `installIfNeeded` and `installedRelease`
are public in `UserlandInstaller`, `releaseTag` and `message` are `UserlandStatus`
properties that the same file had been using since Phase 2.

**Cause:** the error with the **smallest line number** was the only real one.
Line 88 was `UserlandInstaller(application, ledger = setupLedger)`; Phase 44.2
added `ledger` to the *primary* constructor but not to the secondary
`(Context)` constructor the ViewModel actually uses. The call did not resolve →
`userland`'s type was unknown → **every** member access on it reported
`Unresolved reference`. One missing parameter, seven errors, six of them noise.

**The rule (read before fixing any red run):**

1. **Sort by line number and fix the first error.** A receiver whose
   construction failed makes all of its members look missing; the member errors
   are consequences, not faults.
2. `None of the following candidates is applicable` / `Cannot infer type for
   this parameter` on a **construction** line is a *signature* fault, not a
   missing import and not a missing dependency.
3. When a parameter is added to a class the local harness cannot compile
   (anything needing `android.*` or Compose), add it to **every** constructor —
   secondary constructors are the ones that get forgotten, because the primary
   is where the new field lives.
4. **Pin the signature** with a source-scan case (`SetupGateWiringTest`'s *the
   installer's Context constructor accepts and forwards the ledger*) so the next
   refactor fails on the host instead of on CI.

**Why the local pre-validation did not catch it:** the `rule.md` §9 harness
compiles the pure policy files and the real test sources; `UserlandInstaller`
and `TerminalViewModel` need `android.content.Context`, so they are outside it.
A `kotlinc` pass over the Android files *without* `android.jar` does surface
these, but inside a flood of unresolved-type cascades — and the filter used
("show me syntax errors only") hid them. The durable pre-push check for this
class of fault is cheaper than a compiler: **when a change touches a
constructor signature, grep every call site of that constructor and read each
one.** For Phase 44 that is two sites (`TerminalViewModel.kt:88` and
`UserlandInstallerTest`, which uses the primary constructor and was unaffected).

## 34. `NewApi` lint errors in a "pure" Kotlin file — the host harness cannot see `minSdk` (agent runbook; Phase 44, 2026-09-12)

**Symptom:** `Build APK` gets **past** the Kotlin compile and the unit tests and
then dies in `:app:lintDebug` (run `34692963464`):

```text
Lint found 2 errors and 210 warnings. First failure:
LINT ERROR [NewApi] app/src/main/java/com/codeci/ide/ui/terminal/SetupRecovery.kt:248:
  Call requires API level 26, or core library desugaring (current min is 24):
  java.nio.file.Files#isSymbolicLink
  … java.io.File#toPath
```

**Cause:** the new "pure" policy file used `java.nio.file` for a symlink check.
It compiles and passes on the host JVM (where `java.nio.file` exists), and it
compiles fine under `kotlinc` in the `rule.md` §9 harness — **but lint checks
every file in `app/src/main` against `minSdk 24`, pure or not.** "No Android
imports" is not the same as "no Android rules".

**The law (already written in the codebase, now written here too):** in
`app/src/main`, **no `java.nio.file.*` and no `java.time.*`** — both are API 26.
`TarGzExtractor.kt:64` carries the comment `/** minSdk 24 — avoid java.nio.file
(API 26). */`, and `ShellEnvironment` reaches `java.nio.file.Files` **only
through reflection** (`Class.forName("java.nio.file.Files")`, with a comment
saying why). Test sources may use them (`CodecApiProtocolTest`, `CrashLogTest`,
`SwapRecoveryTest` do) — unit tests run on the host JVM and lint does not apply
`NewApi` there.

**API-1 replacements that came out of this fix:**

| Needed | Not allowed (26+) | Use instead |
|---|---|---|
| "is this a symlink?" | `Files.isSymbolicLink(f.toPath())` | `f.canonicalFile.name != f.name` (a link's canonical file is its target); treat an unresolvable path as a link |
| "delete this tree without following links" | `Files.walk` / `walkFileTree` | `f.delete()` **first** — it `unlink`s a symlink without following it — and only then `f.deleteRecursively()` (which DOES follow a link to a directory) |
| "copy/move a file" | `Files.copy` / `Files.move` | `FileInputStream`/`FileOutputStream`, `File.renameTo` |
| "now, as an instant" | `java.time.*` | `System.currentTimeMillis()`, `SystemClock.elapsedRealtime()` |

**Pre-push check that costs nothing** (a red CI round is ~6 minutes):

```bash
git diff --name-only <base> -- 'app/src/main/**.kt' |
  xargs grep -n "java\.nio\|java\.time\|List\.of(\|Map\.of(\|Set\.of(\|toPath()\|Files\."
```

Anything it prints in `app/src/main` is either a lint error or needs an
`SDK_INT` guard. Guarded calls (`if (Build.VERSION.SDK_INT >= O)`) are accepted
by lint; that is why `TerminalForegroundService`'s `createNotificationChannel`
and `startForegroundService` never trip it.

## 35. "The bar says open Terminal but the terminal doesn't open — the editor does" (owner device report; Phase 44 round 1, 2026-09-12)

**The owner's words:** *"It have bugs · I couldn't not open the terminal it's
opening the editor · The top a massage 'C works right now. The linux tool need
one install- open terminal and tap download' · But it's not closing or opening
terminal · Every package saying view setup but terminal not opening editor
opening."*

He had installed the Phase 44 build **over an existing install** (no first-run
welcome), on a phone whose userland had been killed mid-install during earlier
testing — the original bug, already baked into the data directory.

**What was actually wrong (three faults, in the order they bite):**

1. **The install marker lied.** `UserlandInstaller.installIfNeeded(force = false)`
   answers `AlreadyInstalled` from the **release marker alone** — the fast
   warm-open path, which must not touch the network or launch a probe. A pre-44
   build wrote that marker **before** the two-rename swap, so a kill between them
   left a valid marker over a prefix with no working `bin/pkg`. The setup stage
   therefore said `READY` while the disk said *not usable*, and the bar showed the
   only sentence it had for that: *"C works right now · the Linux tools still need
   one install — open Terminal and tap ⬇"*. Nothing ever re-decided it, so it
   stayed forever.
2. **That bar was a wall.** Its action button was rendered only while the setup
   was *in flight* or `FAILED` — not in this state — and its ✕ called the
   *note*-dismiss, which cleared a note that was not there. So: a sentence with no
   button and a close button that did nothing. Exactly *"it's not closing or
   opening terminal"*.
3. **"Go to the terminal" arrived at the editor.** Every such navigation used the
   bottom-nav idiom `popUpTo(startDestination) { saveState = true }` **plus
   `restoreState = true`**. `restoreState` does not mean "show that tab": it
   restores the *whole previously saved sub-stack* for that destination — and if
   the user had opened a file in the editor after using the terminal, the editor
   was the top of that saved stack. Hence *"terminal not opening editor opening"*.

**What to do now (build with the round-1 fixes):**

- Update to the new build. On launch CodeC checks the **disk**, not the marker:
  if `$PREFIX/bin/pkg` or a shell is missing, the app **opens the Terminal tab
  itself** and the bar says *"Setup didn't finish — the Linux tools aren't
  working. Open the Terminal tab and tap ⬇ to install them again."*
- Tap **anywhere on the bar** (or **VIEW SETUP**, now always present) → the
  terminal opens and stays open.
- Tap **⬇** in the terminal toolbar → the download runs with a visible
  percentage → afterwards `pkg --version` works and the bar disappears.
- The ✕ now really removes a settled bar; it returns as soon as the state
  changes (a new install, a repair).
- C keeps working the whole time (`RUN ▶` on a `.c` file, `cc` in the terminal) —
  that was never gated and still is not.

**Which build to install for round 2:** the fixes are in CI run
[`34695797493`](https://github.com/pabi277/CodeC/actions/runs/34695797493)
(commit `4bf3c4c`, green) → **Artifacts** → `CodeC-IDE-debug`
(or `CodeC-IDE-release`, signed, 6.65 MB, v1.3.17). Install it **over** the
current install and **do not clear app data first**: recognising the
marker-only prefix is the whole point of the fix, and wiping data would hide it.

**If it still misbehaves:** Settings → **Logs** → COPY (or the crash dialog →
COPY REPORT) and send it. The lines that matter are tagged `SetupRecovery`,
`TerminalViewModel` (`setup keep-alive …`, `post-repair setup refresh failed`)
and `TerminalFgs`.

**Law recorded for future work (nav):** *`restoreState = true` restores a
sub-stack, not a destination.* Any navigation whose meaning is "show me X now"
must not use it. Phase 49 (`BackRouter`) is where the whole navigation model gets
the systematic pass; until then the Terminal-tab navigations are pinned by
`SetupGateWiringTest`'s `every go-to-the-terminal navigation arrives at the
terminal`.

## 36. "The guide boxes felt random, half-missing, and one was cut in half" (owner device report; Phase 45 round 1 → round 2, 2026-09-12)

**The report:** *"Working but some problem the guided box are not consistent with
flow like / Not showing the full box guide at one and you didn't add all / remove
the next option only the guide will show click the option where showing the guide to
the next / make it like demo_flask is always present."*

**What was actually wrong (four things, all in the shipped code — not the phone):**

1. **A fresh install showed almost nothing.** Phase 44's download counts as
   "someone else owns the screen", and on a first run the download *is* most of the
   session. Correct rule, wrong net effect: the guide was silent exactly when the
   user was newest.
2. **Two boxes per screen, per visit.** `MAX_PER_ARRIVAL = 2` plus a surface filter
   meant the editor taught ☰ and RUN ▶ and then stopped; the *Show tabs* beat needs
   the keyboard up, and Packages/Terminal need you to walk there. Hence *"you didn't
   add all"* — five beats existed, but rarely in one sit.
3. **The card was placed using a guessed height (150dp).** A taller card fell into
   the "neither above nor below fits" branch and was clamped over its own hole —
   *"Not showing the full box guide at one"*.
4. **A box could be cut behind a dialog or a closed drawer.** The scrim is drawn in
   the activity window; an `AlertDialog` is a window of its own, and Material keeps a
   closed drawer's rows laid out (so they still report a position). Both produce a
   hole you cannot see — *"not consistent with flow"*.

**What it does now:** one **tour of ten beats** in the order you would use the app
(☰ → change project → `demo_flask` → `app.py` → RUN ▶ → the preview's Back → the
reveal-tabs handle → the Packages tab → its install card → the Terminal tab → its
status chip), each card labelled `Tour · n of 10`. **The highlighted control is the
only way forward** — there is no NEXT/GOT IT button, a tap outside does nothing at
all, and **SKIP TOUR** (or back) ends the whole tour in one tap. A beat whose control
is not on screen is either waited for (the four controls that are always there) or
passed over **without being spent**, so the tour can neither stall nor point at
nothing. No box is drawn while a dialog, the drawer, the exit survey, safe mode or a
moving download owns the screen. And **`demo_flask` is always present** — delete it
and it comes back on the next list refresh (your edits to it are never touched),
because beats 2-3 teach it by name.

**If you are re-testing on a phone that already ran round 1:** tap **Settings → About
→ Reset tips** and kill the app first. The five round-1 beat ids are unchanged, so an
upgraded install would otherwise show only the five NEW beats.

**Known limit (recorded, not hidden):** a box cannot point *into* a dialog — Compose
dialogs are their own window, so a hole cut from the activity window would land in the
wrong place. The two beats that live in dialogs (the "Open folder" project picker and
the *Install Python?* prompt) are therefore taught by the copy of the beat before them
(*"choose demo_flask"*, *"tap **Install**"*). Lifting the limit means publishing every
anchor in absolute screen coordinates; that is a deliberate follow-up, not an
oversight (`docs/phases/09-onboarding-setup/chat-phase45/PART_45_2_COACH_MARKS.md`, deviation 9).

**Rows:** `docs/phases/09-onboarding-setup/chat-phase45/DEVICE_ROUND.md` G1-G23 (G9-G23 are the tour).

## 37. "The tour had a skip on it, so it got cut" (owner device report; Phase 45 round 2 → round 3, 2026-09-12)

**The report:** *"You add the skip option and it's not a trough guide mean it got cut /
I want a full process 1st to last without skip anything in this / At the end option to
close and view again."*

**What was wrong (four things, all in round 2's shipped code):**

1. **SKIP TOUR was the most visible thing on the card.** Every one of the ten beats
   carried a button whose only job was to end the tour, and one tap on it wrote all ten
   beat ids as seen. The guide read as something to dismiss, not something to walk.
2. **Beats were passed over the moment their control was not laid out.** Round 2 split
   the tour into four "waiting" beats and six "pass over" beats so it could never
   stall. Passing over is instant and silent, so: tap RUN ▶, the Flask server takes a
   few seconds, and the tour had already walked on to the tab bar and the Packages tab.
   Boxes arrived out of the order the app was doing things in — a *full process* with
   the middle missing.
3. **Two beats had no target exactly when they were needed.** The project-name box was
   published only when switching projects would teach something, so a phone already in
   `demo_flask` (or in scratch mode) never saw it. The *tabs are here* box was anchored
   to the thin reveal handle, which exists only while the keyboard hides the bar.
4. **The project picker closes the drawer** (it always has), and the next beat is a row
   *inside* that drawer — so after choosing `demo_flask` the tour went silent and waited
   for the user to work out which button brings the files back.

**What it does now:** ten beats, in order, and **nothing is skipped**. A tour card has
no button at all: the highlighted control is the only way on, a tap outside does
nothing, and the back button navigates instead of ending anything (the same beat is
there when you come back, unspent). While a beat waits for its control, **nothing is
drawn** — no scrim, no card — so the app is never covered and never trapped. The card
at the end is the only one with buttons: **VIEW AGAIN** (all ten beats from the first,
and the app takes you to the editor where beat 1 lives) and **CLOSE**.

**The one thing that can still move the tour past a beat** is a 20-second *stall
guard*, and it is narrow on purpose: it fires only for a control that **could be on
this screen and is not** (the Packages card behind a collapsed section, the `app.py`
row after you picked some other project). It never fires for a beat you have to travel
to or wait an install out for — timing those out is what would cascade (the Flask
preview stalls during a Python install, then every beat behind it, and the tour
"finishes" on a screen the flow never reached). A stalled beat is **passed, not spent**:
it is never written to the seen set, so it comes back on the next launch or on VIEW
AGAIN.

**If you are re-testing on a phone that ran round 1 or 2:** Settings → About → **Reset
tips**, then kill the app. The beat ids are unchanged, so without a reset you would
only see the beats you never reached.

**Known limits (recorded, not hidden):** a box still cannot point *into* a dialog
(Compose dialogs are their own window), so the project picker and the *Install Python?*
prompt are taught by the copy of the beat before them; and a tour parked on a beat whose
control never appears — no Python and the install declined, so no Flask preview — waits
there silently, with the beats behind it, until it does. Both are deliberate: the
alternative is the skipping the owner just reported
(`docs/phases/09-onboarding-setup/chat-phase45/PART_45_2_COACH_MARKS.md`, deviations 9 and 13-16).

**Rows:** `docs/phases/09-onboarding-setup/chat-phase45/DEVICE_ROUND.md` G1-G28 (G9-G28 are the tour).

## 38. "The first tap only closed the box", and "an install should pause the rest" (owner device report; Phase 45 round 3 → round 4, 2026-09-12)

**The report:** *"It's good but i have 2 request- / 1. When the userland is installing
and unpacking the user can not access any other other option and it will show a sweet
massage of why can't access any other option / 2. Now the steps feel like an overlay on
the botton so 1st click disappear the massage and i have to click 2nd time to really
work but if someone don't click 2nd time it just cut off the flow of tutorial / So do
something"*

**What was wrong (request 2 — a bug in round 3's own mechanism):** the tour's box left
your tap **unconsumed** and advanced on the **press**, trusting the framework to hand
the rest of the gesture to the control underneath. But advancing writes state, the app
recomposes from it (the next box, the drawer plumbing), and a control rebuilt in the
middle of a gesture is **cancelled** — so the box went away, the beat was recorded as
taught, and nothing opened. The second tap was not the same lesson again: the tour had
already moved to a beat whose control was not on screen, and it then waits in silence.
One dead tap = one lost lesson and a parked tour.

**What it does now:** every control the tour spotlights **publishes its own click**, and
the box performs that click and swallows the gesture — so **one tap does both halves**
(the drawer opens, the file opens, RUN ▶ runs, the tab switches) and the tour moves on
in the same tap, with the click first and the advance after it. Nothing can fire twice.
Two honest exceptions: the terminal's status chip is a **label**, so its box advances
and performs nothing; and a Packages card whose language is **already installed**
publishes no click either, because its buttons are RUN / UNINSTALL / REINSTALL and none
of them is what the box is teaching — your tap behaves like an ordinary tap on the card.
A **drag** that starts inside the hole and lifts outside is not a tap: nothing is
performed and no beat is spent (that is a scroll, and answering a scroll with an
install would be worse than the bug). Beat 6's copy now says *"tap this handle"* instead
of *"swipe up"*, because while a box is up the tour only accepts a tap — the swipe still
works the moment the tour is over.

**What it does now (request 1 — the chrome lock):** while an install is really moving,
the options that cannot work are **paused**, and a paused option **says why** instead of
doing nothing.

- **The one-time Linux tools** (downloading / checking / unpacking, with no working
  prefix yet): the four tabs that are not **Terminal** are dimmed with a small 🔒, and
  a tap on one shows *"Hang tight — CodeC is downloading its Linux tools (NN %). Other
  options are paused for a moment so this one-time setup finishes cleanly. The Terminal
  tab shows every step."* and does not navigate. The Terminal tab is never paused — that
  is where the download, the percentage, the "don't close" line and the ⬇ retry live.
- **A language or tool you asked for** (RUN ▶ → **Install**, streaming into the Output
  Panel): the other four tabs pause — including Terminal — and **the Editor stays
  open**, because the Output Panel is where that install can be watched. Inside the
  editor, ☰ and RUN ▶ answer with the same sentence, and the drawer's edge swipe is
  closed (a lock you can swipe around is not a lock).
- The sentence appears **once when the pause begins** and again on every refused tap.
- **Nothing is paused** for: a run of your own program, a Flask server you started (a
  run is not an install), the startup probe, a setup that has already finished or
  failed, or an in-flight **upgrade** of a working tool set (its own line is
  *"everything still works"*). And the older guarantee stands: **typing and `cc` never
  wait for a download** — while the Linux tools are being built the editor keeps both.
- The guided tour pauses with the chrome: a box on a paused control could only be spent
  by a tap that merely shows the sentence.

**Known limits (recorded, not hidden):** the lock answers taps on **chrome** — the tabs,
☰, RUN ▶, the edge swipe. It is not a full-screen wall: the file you have open stays
open and editable, a `.c` file still compiles, and the setup bar's VIEW action still
works, because a pause with no way to watch the install is how an app looks bricked. If
you want the harder version (one "setting up" screen with nothing else tappable), that
is a small change to one pure function and it is worth knowing that a first launch
starts this download automatically.

**Rows:** `docs/phases/09-onboarding-setup/chat-phase45/DEVICE_ROUND.md` **G29-G38** (G29-G33 the one-tap rule,
G34-G38 the lock). Specification: `docs/phases/09-onboarding-setup/chat-phase45/PART_45_2_COACH_MARKS.md` §Round 4
and `docs/phases/09-onboarding-setup/chat-phase44/PART_44_1_VISIBLE_SETUP.md` §"Phase 45 round 4 — the chrome
lock" (deviations 17-20).

## 39. "The lock arrives a beat late — make it instant" (owner device report; Phase 45 round 4 → round 5, 2026-09-12)

**The report:** *"The lock option is good but still it late user can switch before the
start of userland download because is takes a little time to connect and user can switch
task between them / Make it instantly after 1st open and others are ok"*

**What was wrong:** round 4's lock waited for a stage that means *work is moving* —
downloading, checking the download, unpacking. Before the first byte there is a window
where the app is reading the disk, reaching the network and waiting for the server's
first answer, and in that window nothing was paused. On a cold phone with a cold radio
that window is seconds long, which is exactly how long it takes to tap **Packages** and
read *"not installed"* about tools that are already on their way — and then to be
looking at the wrong screen when the download starts.

**What it does now:** the pause is decided by **your prefix, not by the stage label**.
From the very first frame after the app opens, if the Linux tools are not usable yet and
the setup has not given up, the four other tabs are already dimmed with their 🔒 and
already answer a tap with *"Hang tight — CodeC is getting ready to set up its Linux
tools. Other options are paused for a moment so this one-time setup finishes cleanly.
The Terminal tab shows every step."* The **Terminal** tab is open from frame one, which
is also where the download, the percentage, the *don't close the app* line and the ⬇
retry live.

> **Round 6 tightened this paragraph's condition — read it with §40.** The pause applies
> while the setup is *still working*. "Has not given up" turned out to be too loose a test
> on a device: a finished setup whose disk reading was a moment stale stayed paused for
> the whole session. The stage label is now the boundary.

**Three things still pause nothing,** and each one protects a phone you can use:

- **A working tool set.** If your Linux tools are installed, nothing is paused at any
  stage — including while an **upgrade** of them downloads and unpacks (*"everything
  still works"*). This is read from the disk when the app starts, not guessed, so an
  installed phone never sees a pause flash on launch.
- **A setup that has stopped.** Failed (offline, out of disk, corrupt download) or
  unsupported (no bootstrap for this device) have their own sentence and their own ⬇
  retry, and **C still compiles offline** — so the app stays open.
- **Safe mode.** After three failed launches the app starts reduced so you can export
  your projects and report the crash, both of which live in Settings. A crash-loop phone
  is the last phone that should be funnelled to one tab, so the startup pause does not
  apply there. An install you asked for still pauses the rest, even in safe mode.

**Also covered by the same rule, without being asked for:** a boot-time **repair** of an
install a process kill interrupted (44.2's restore) now pauses the other tabs while it
puts the prefix back — same reason, same sentence, Terminal open.

**Rows:** `docs/phases/09-onboarding-setup/chat-phase45/DEVICE_ROUND.md` **G34** (amended: the pause is there before
the first percentage) and **G39** (the first-second window). Specification:
`docs/phases/09-onboarding-setup/chat-phase44/PART_44_1_VISIBLE_SETUP.md` §"Round 5 — *Make it instantly after 1st
open*".

## 40. "Even after unpacking the userland it still stay lock" (owner device report; Phase 45 round 5 → round 6, 2026-09-13)

**The report:** *"One problem even after unpacking the userland it still stay lock if i
refresh it it's the open the editor check the problem."*

**What was wrong:** the pause read two different kinds of thing as if they were the same
kind.

- The **stage** (checking / downloading / verifying / unpacking / ready / failed) is the
  installer's own *verdict*: the same code that finished the work sets it, so it is never
  out of date.
- The **facts** — "is `bin/pkg` there, non-empty and executable?" — are a *reading* of the
  disk, and a reading is only as fresh as the last time it was taken. Round 5 took it
  three times: when the app started, whenever a new stage was published, and at the end of
  an install.

Round 5's rule was "no usable tools and the setup has not given up ⇒ pause, whatever the
stage says", so a **stale reading** could hold the app shut *after* the verdict said the
work was done. Miss one of the three re-readings and the four tabs stay dimmed with their
🔒 for the rest of the session — with the Terminal the only open surface and nothing in it
that re-reads the disk on demand. Killing the app fixed it, which is exactly what the
owner found: relaunch, the reading taken again at construction, tools usable, app opens on
the Editor.

**What it does now — two independent guarantees:**

1. **A finished setup never keeps the app paused.** The boundary is the stage: while the
   setup is *in flight* (checking, downloading, verifying, unpacking) and the tools are
   not usable, the other tabs pause; the moment it is *settled* — ready, failed, or no
   bootstrap for this device — the app is open. A "ready" whose tools do not actually run
   is handled where it always was: the bar says *"Setup didn't finish"* with a ⬇ retry,
   and the acts that would fail are refused one by one with their own sentence. **C still
   compiles offline** in every one of those states.
2. **CodeC re-checks its tools the moment a shell comes alive.** A running bash *is* the
   proof the tool set works, so the disk is read a fourth time then — the reading that
   cannot be early, because nothing is alive until the prefix really runs. A stale "not
   usable" now heals inside the same session instead of at the next launch.

Either guarantee alone would have released the owner's phone; together, "locked while the
tools work" is not a state the app can reach.

**Unchanged by this fix:** the pause is still there **from the first frame** of a fresh
install (§39), the Terminal is still never paused, the sentences are the same, an install
*you* asked for still pauses the other tabs while it streams into the Output Panel (that
one is a live signal — it ends when the stream ends), a working tool set and an upgrade of
one still pause nothing, and safe mode is still exempt.

**Rows:** `docs/phases/09-onboarding-setup/chat-phase45/DEVICE_ROUND.md` **G34** and **G38** (amended: the pause must
release without a restart) and **G41** (new: release at the end of the unpack, on the
phone, without killing the app). Specification:
`docs/phases/09-onboarding-setup/chat-phase44/PART_44_1_VISIBLE_SETUP.md` §"Round 6 — *even after unpacking the
userland it still stay lock*".

## 41. "Open Folder is gone", "a file tap opens one file", "the keyboard changed" (Phases 46 + 47, 2026-09-12)

Three intentional behaviour changes landed together (owner: "Start phase 46 and
47"), recorded here so a future report of any of them reads this first:

- **The `+` sheet has three rows** — New Project / Clone Git Repository /
  Import ZIP. **"Open Folder" is gone completely** (the owner's own
  instruction: *"i want to remove it completely"*). Importing a folder's
  contents = zip it, then Import ZIP. Everything else that opens things
  (Import file, Export, "Open with CodeC" from another app) is untouched.
- **A file tap in Projects opens THAT file only** — one tab, the real path
  (`~proj/<project>/<file>`) in the status bar (long-press copies the full
  path), no file tree, no git badges. Edit + save + autosave all work on the
  real file. To open the WHOLE project (tree, git, run targets), use the
  card's **⋮ → Open in editor** — it opens the project's launch default, or
  the newest source file.
- **The system keyboard is the editor's default.** CodeC Keys (the in-app
  code keyboard) is now OFF by default — the owner's instruction — and turns
  on in Settings → CodeC Keys exactly as before. **Anyone who had turned it
  on keeps it** after the update: the stored choice always wins. Nothing
  about the keyboard itself changed.
- **The editor's ☰ drawer** now has a ✕ that just closes it, Back closes it,
  and the project switcher lives INSIDE the drawer (tap the project name or
  the PROJECTS row): Single files first, then every project, current one
  marked, ＋ New project… jumps to the Projects tab. The old "Open folder"
  dialog is gone — it could never open a folder.

**Rows:** the device checks are the exit conditions in
`docs/phases/04-projects-files/chat-phase46/` and `docs/phases/11-phone-ui-parity/chat-phase47/` (each part doc); the automated
halves run in CI (`FolderImportRemovedTest`, `EditorOpenModeTest`,
`ProjectEntryFileTest`, `SingleFileSaveTest`, `EditorRouteCompatTest`,
`DrawerPolicyTest`, `DrawerProjectListTest`, `DrawerWiringTest`,
`KeyboardDefaultTest`, `ImeLeverTest`).


## 42. "New project just closes the drawer" / "two projects opened together" (Phases 46+47 device round 1, 2026-09-13)

Two fixes from the owner's first device round on the 46+47 build:

- **☰ drawer → ＋ New project… closed the drawer and re-opened the editor.**
  The navigation restored a previously-saved tab state instead of opening the
  Projects tab fresh (`restoreState = true` restores a whole saved sub-stack,
  whose top can be an editor). It is now `restoreState = false`: the row
  always lands on a fresh Projects tab **with the `+` sheet already open**.
  Your editor session is saved and comes back when you tap the Editor tab.
- **Opening a second project could show both projects' files in one editor.**
  Two causes, both fixed: tapping a file/project no longer restores a stale
  editor session (`restoreState = false` on every open-a-file navigation — a
  tap means "open THAT file"), and the editor now enforces the owner's rule
  directly: **a tab list belongs to one project — opening a different project
  saves what is open and starts that project's own session.** Tabs from
  demo_flask and a starter project can never be on screen together. The
  bottom-bar tabs still restore normally (Editor tab = "where I left off").

**Rows:** the fixes are pinned by `SingleFileSaveTest` (tab law),
`EditorRouteCompatTest` + `DrawerWiringTest` (the navigations restore
nothing); fix build CI ✅ GREEN `34736668771` tip `ce4044d` — re-test the two
reports above on that build, plus a normal round of the five-tab switching.


## 43. "Picking a project in the guide's drawer closes the file list" (Phases 46+47 device round 2, 2026-09-13)

**Report:** in the guide's 2nd step, tapping **demo_flask** in the drawer's
project list *"closes the pop up of the file selection option"* — it should
drop down all the available projects (and stay).

**Fixed:** tapping a project in the ☰ drawer's PROJECTS list now switches the
project **without closing the drawer** — the list stays open with the new
project marked, and the file tree behind it refreshes to that project. (It
used to close the drawer unless the guide happened to be mid-tour; now it
never closes, tour or no tour.) Tapping a FILE row still closes the drawer —
that is the "open it and go" action.

**Rows:** re-run the guide from Settings → About → Reset tips: beat 2 (tap the
project header) → the list drops down → tap demo_flask → the drawer STAYS,
showing demo_flask's tree with demo_flask marked → beat 3 (tap app.py) closes
the drawer as before.
Fix build: CI ✅ GREEN `34737610972` — test on that build.

## 44. "When i use app dedicate keyboard and typing it's blinking the full code" (owner device report, 2026-09-13)

**Symptom.** With CodeC Keys up (the opt-in app keyboard — the SYSTEM
keyboard is the default since Phase 47.2), every keystroke makes the whole
code area flash: colors re-paint, and on a large file rows draw empty for a
moment. Worst exactly where Phase 48 was aimed — a very big file.

**Root cause (verified against the pinned sora 0.24.6 tag before changing a
line).** The VM→sora replay in `SoraEditorHost` used `CodeEditor.setText`
for EVERY programmatic edit — each CodeC Keys keystroke, keys-row tap,
snippet insert and ghost accept. `setText` (`CodeEditor.java:3951`, tag
`0.24.6`) is the nuclear option: it builds a brand-new `Content`, calls
`AnalyzeManager.reset(...)` (a FULL re-tokenize — the syntax colors flash),
`createLayout()` (async full re-measure via LineBreakLayout's TaskMonitor —
big files draw empty rows until it lands), `renderContext.reset(...)`,
`invalidateRenderNodes()`, `restartInput()` and `invalidate()`. Once per
keystroke = the whole code blinking. Normal typing never goes through it:
sora edits the `Content` in place and its layout/analyzer listeners process
a DELTA (`ACTION_INSERT`/`ACTION_DELETE`) — `LineBreakLayout` adjusts
measured rows incrementally.

**Fix.** Pure `ui/editor/IncrementalEdit.kt`: the minimal delta between the
text sora holds and the text the VM holds (maximal common prefix + suffix,
never overlapping), applied as ONE `Content.replace(start, end,
replacement)` — `deleteInternal` short-circuits zero-width ranges, so the
same call is safe for insert / delete / replace shapes. Budget:
`MAX_AFFECTED_CHARS = 2048` — keystrokes, auto-indent and snippets ride the
delta path; a formatter rewrite or replace-all is one visible event anyway
and keeps the atomic `setText` (whose 2026-09-06 crash story — wholesale
replacement to avoid the mid-async-measure `BlockIntList` crash — is
untouched and still the FALLBACK: the first replay (`known == null`) and
any `runCatching` failure go through it, because the VM text is the source
of truth and a wholesale `setText` is always a safe recovery).

**Pins.** `IncrementalEditTest` (13 pure cases — every keystroke shape,
the owner's 5000-char-file scene, the budget, the exactness round-trip) +
`ReplayPathWiringTest` (the attempt precedes the fallback; exactly ONE
`ed.setText(` in the host; the runCatching recovery; the listener
re-attach preserved).

**If it ever comes back:** check that `IncrementalEdit.between` is still
consulted BEFORE `ed.setText` in `SoraEditorHost` (ReplayPathWiringTest
fails first), and that no new caller introduced a second full-replace path
(`grep -n "ed.setText(" app/src/main` → 1 hit).

## 45. "you repeated a previous mistake — the guide should be single click to work but now one click close the guides box and again have click the option to work make it single click" + "one guide box if possible give the demo_flask also a guide box after opening projects" (owner device round 1 on the 48+49 build, 2026-09-13)

**Symptom.** Two rows in one report. (a) The round-4 single-click law — the
tap that dismisses a guide box must PERFORM the whole thing the box teaches —
read broken again: tapping a box closed it, and the thing it taught needed a
second, unguided tap. (b) Between the "change project" box and the "open
app.py" box there is a step with no box at all: picking `demo_flask` itself.
The owner asked for that box explicitly.

**Evidence (reads and greps only — no code until the mechanism was named).**
The overlay machinery is sound: a tap resolves its target at PRESS
(`GuideTapPolicy.targetFor` — smallest box wins, then beat order), consumes
the gesture, performs the anchor's published click on lift, then advances.
The two-click feel came from the PLAN, not the plumbing — three shapes:

1. **The pick had no box.** Beat 2 (the drawer header) teaches "change the
   project folder to `demo_flask`", but since Phase 47.1 its tap only DROPS
   the in-drawer PROJECTS list down. The pick itself — find `demo_flask` in
   the fresh list, tap it — stood between beats 2 and 3 completely unguided.
   That unguided tap IS the owner's "again have click the option to work".
2. **RUN ▶ could detour through the chooser.** Beat 5 published the button's
   whole click, and since Phase 33 that click may open the run-chooser
   dialog (`runChooserEntryOrNull`) when a differing launch default exists —
   the tour's dismissal could land on a second screen the tour never teaches.
3. **The header's guided tap was a toggle.** On a phone that already had the
   list down, the "lesson" tap would have folded it back up — teaching the
   opposite of its box.

**Fix (pure policy + thin wiring; the tour is now 11 beats).**

- `CoachMarkPlan`: new `GuideAnchors.DEMO_PICK` (`drawer_demo_pick`) + step 3
  **"Pick the demo"** — *"Tap demo_flask — the working demo CodeC ships
  with."* — `inDrawer = true`, between the header and the entry file (the
  owner's second row, verbatim). Beat 2's copy now teaches only the tap
  (*"Tap the project name to drop down the projects list."*). The pure gate
  `drawerDemoPickAnchor(contextName, demoProjectName)` puts the box on the
  demo's own PROJECTS row and no other (same law as `drawerFileAnchor`).
- `EditorProjectDrawer`: the demo row publishes its OWN tap beside its rect
  — dismissing the pick box IS the switch into the demo (round-4 law, one
  click end to end). The header's GUIDED tap is goal-directed:
  `{ if (!projectsExpanded) onSwitchProject() }` — it only ever drops the
  list; the header's own tap one line up stays a toggle.
- `EditorScreen`: the tour's RUN tap is `onGuideRunTap` = chrome-lock guard +
  `runOpenFile()` — it never opens the Phase 33 chooser. A normal tap on
  RUN ▶ keeps the chooser.

**Invariants kept.** Strict first-to-last order (the pick beat waits for the
dropped list exactly the way the file beat waits for its row); the dialog
blind spot (PART_45_2 deviation 9) respected — the pick is a real drawer row,
never a dialog row; the chooser still exists for real use; the drawer /
blocked-by-foreground gates and the no-BackHandler rule untouched.

**Tests.** `CoachMarkPlanTest`: 11-beat order, surfaces (five EDITORs before
PREVIEW), route map, in-drawer set (three beats), stalled-beats walk and the
`take()` prefixes, plus two new cases — the pick box lands only on the demo's
row, and after the list drops the very next box IS the demo row.
`GuideWiringTest`: publisher pins (goal-directed header, `onGuideRunTap`, the
pick row performs the row's own switch) and copy pins (the pick box names
`demo_flask`, the header box no longer does — each beat one job).

**CI.** Round 1 `34742573726` red for-cause — two pins were committed stale
(the surfaces list still 10 beats; the beat-3 pin demanding a literal the
row computes) — fixed in `c5e73ac`; then ✅ GREEN **`34742868395`** tip
`c5e73ac`, 8m35s, release APK **6,681,306 B** (+2,240 B over the blink-fix
build — the eleventh beat).

**Device round (2026-09-13, later).** ✅ **ALL PASSED** — owner, verbatim:
*"All device passed. Now merge it."* One pass covered this section's two
rows, §44's blink re-check, Phase 48's eight checks and Phase 49's ten +
49.2's eight. Merge commanded via
[PR #79](https://github.com/pabi277/CodeC/pull/79).

---

## 46. "the app doesn't buzz any more" / "RUN ▶ turned purple" / "the hub shows grey cards first" (Phase 51, 2026-09-21)

Three new behaviours people will notice, and where each is controlled:

**1. The app now answers your finger (eight moments), and "Haptics" turns it
off.** Settings → **Appearance → Haptics** (default **on**). The eight moments
are: RUN ▶ started, a program finished, a program failed, a file was saved, an
install finished, a tab was closed, a project was opened, and a long press on
the file tree. Two strengths only — a light tick for "it happened", a firm one
for the three moments that are an *end* (a failure, a close, a finished
install) — because a taxonomy of eight buzzes is unlearnable. If the switch is
on and nothing buzzes, check **Settings → System → Vibration & haptics** on the
phone first: a device with no vibrator (or system haptics off) gets nothing, by
design, and the app never logs or crashes about it. **The CodeC keyboard's own
"haptic tick per key" is a separate switch** (Settings → **CodeC Keys**,
`codec_keys_haptics`) — Phase 51 does not touch it.

**2. RUN ▶ is now a filled brand button, and it says RUNNING.** Phase 51.2 made
RUN ▶ the editor's primary action (a contained `primaryContainer` button, at
least 48 dp tall, with its label kept). That is deliberate: a bigger,
better-contained primary action is found far faster on a phone. **The green
"RUN ▶" text style you may remember is gone.** Two things did **not** change:
tapping RUN ▶ still opens the Phase 33 chooser when you have set a different
default file, and while an install is streaming the same tap still explains
itself instead of starting a second job (Phase 44/45's chrome lock — during the
lock the button is quiet-toned, and it always says why when tapped).

**3. The Projects tab shows grey placeholder cards for a moment before your
projects appear.** That is the new loading state: before it, "still reading the
disk" and "you have no projects" were the *same screen*, which is exactly the
moment you would think your work was gone. The placeholders copy your list's own
shape **and its row count**, so nothing jumps when the names arrive. If the
placeholders never resolve, it is a storage-permission or disk problem — see
§29 (projects location).

**Where each piece lives:** `.dp`-free token scale — `ui/theme/CodecTokens.kt`;
the splash — `res/values/themes.xml` + `ui/crash/LaunchReadiness.kt`; RUN ▶'s
role — `ui/editor/RunButtonStyle.kt`; the hub's branch — `ui/projects/HubListPolicy.kt`;
the install moment — `ui/modules/InstallMoment.kt`; the terminal's first frame —
`ui/terminal/TerminalIntro.kt`; haptics — `ui/components/Haptics.kt` +
`ui/components/CodecHaptics.kt`; the press state —
`ui/components/PressableSurface.kt`.

## 47. "I write p, it shows print(, I click it and it is on the screen — then I write the next letter and print( is gone, only p and the letters I typed" (owner device report, 2026-09-29)

**Symptom.** Python file, system keyboard (Gboard-class, suggestions on).
Type `p` → the strip/ghost offers `print(` → tap it → `print(` appears →
type the next letter → `print(` vanishes and the line reads `p` + the letters
typed since (`pr`, `pri`, …). The ghost accept (tap the dim text, TAB ▸) and
the chip tap both do it. Not on CodeC Keys, not on a hardware keyboard.

**Root cause (read against the pinned sora 0.24.6 tag, then reproduced in
`ComposingReplayTest` with the real `CodeEditor` and its own
`EditorInputConnection`).** A soft keyboard types a word as *composing* text
(`setComposingText("p")`), and sora keeps that word as a range
(`text/ComposingText.java`, 0..1). The accept runs through the VM →
`SoraEditorHost` replay, which since §44 applies the change as **one
`Content.replace` behind the input method's back** — here the delta `rint(`
inserted at index 1. sora's range grows over any insert that touches its end
(`ComposingText.shiftOnInsert`: `startIndex <= insertStart && endIndex >=
insertStart` → `endIndex += length`), so sora now believed the IME's word was
`print(` (0..6). The IME's own word was still `p`; its next letter arrived as
`setComposingText("pr")`, and sora replaced the *whole* range with it
(`EditorInputConnection.setComposingText` → `setComposingTextCompat`:
`print(` starts with `pr`, so it deleted the tail). The VM never held `pr` —
sora did, and the content listener pushed it up as the new truth. The old
wholesale `setText` never met this because it restarts the input method
(`CodeEditor.java:4020`), which drops both sora's range and the IME's word.
§44's incremental path did not — a regression of §44, invisible in its own
device round because CodeC Keys never compose.

**Fix.** sora's own discipline for a programmatic edit while composing —
`EditorAutoCompletion.select()` brackets `performCompletion` with
`restartInput()` before and after — applied to the host's incremental
replay: `restartInput()` **before** the delta (sora's range and the IME's
word are dropped, so the delta lands outside any composing text) and
**after** the selection replay (the restarted IME reads the post-edit text
and caret, so its next composing update starts a fresh word after `print(`).
Gated on `hasComposingText()`: CodeC Keys and hardware keyboards never
compose, so their one-replay-per-keystroke path pays nothing (`restartInput`
is an IPC to the input method manager — the TerminalKeyView Phase 19.2
lesson). The gate covers every VM-driven replay, not only completions: a
keys-row `(` after `foo`, a snippet or Emmet expansion, strip undo/redo, a
quick fix — all were exposed the same way while the IME was composing.

**Pins.** `ComposingReplayTest` ×4 (Robolectric, real sora: the mechanism —
`p` → replace → `setComposingText("pr")` → `pr`; the bracket keeps `print(`
and the next letter follows it; a stale `pr` after the restart yields
`print(pr`, never a lost completion; a committed — non-composing — edit needs
no restart), `ReplayPathWiringTest` +1 (gate read first, restart before the
delta, restart after the selection and before the synced snapshot, exactly
two gated `ed.restartInput()` sites). **CI:** `Build APK` `36467347590` on
`308441e` ✅ — the mechanism case reproduces the owner's `pr` under Robolectric
against the real sora classes, and the bracket cases pass beside it. **Device
pass ✅ — owner, 2026-09-29: *"Yes all test passed"*** (the row was: system keyboard,
`p`, tap `print(`, type `r` → `print(r`; the same via the ghost; a keys-row `(`
after a word — no device, OS or keyboard app named). Merged to `main` via
[PR #93](https://github.com/pabi277/CodeC/pull/93).

**If it ever comes back:** `grep -n "hasComposingText\|restartInput" app/src/main/java/com/codeci/ide/ui/editor/sora/SoraEditorHost.kt`
must show the gate and two restarts around `ed.text.replace(plan.start, …)`
(ReplayPathWiringTest fails first); if it holds and the symptom is still
there, check whether a new path edits `editor.text` directly without going
through the host's replay — every programmatic edit while the IME composes
needs the same bracket.

## 48. "Installing…" never ends / "I must run pkg update first" / "the terminal adds many blank lines after the keyboard" (owner device reports, 2026-09-29, Phase 71.1)

**Installing… never ends.** The Packages row used to look only for the binary on disk, so a failed
install (offline, no space) left a disabled INSTALLING button. Now `pkg` writes
`$PREFIX/var/lib/codec-pkg/last-result` and the row shows RETRY with a sentence pointing at the
Terminal; tapping INSTALLING opens the Terminal, where the progress and the reason are.

**"Run `pkg update` first".** `pkg install|upgrade|search` refreshes the index once by itself when
there are no lists; if the refresh fails the install stops and says so.

**Blank lines after the keyboard opens/closes.** Source-level cause: the terminal buffer's shrink
pushed rows to scrollback regardless of content and clamped the cursor, the grow restored it in
full. Fixed in `TerminalBuffer` (`blankRowsBelowCursor`, `ReflowTest` + `TerminalBufferTest`). Not
device-verified; if lines still appear, capture whether they come from bash redrawing its prompt
after SIGWINCH (each ime resize resizes the PTY) and reopen.

**Pinch zoom leaves a gap between two `codec $` prompts (owner screenshot, 2026-09-29).** Cause:
`Reflow` lost the cursor when it trimmed the blank after the prompt's `$` (mapped to the last row), and
kept the screen's empty tail so a shrinking zoom pushed the prompt into history. Fixed in `Reflow`
(`keepAtLeast`) and `TerminalBuffer.resize` (blank tail dropped); record in the 71.1 brief. Not
device-verified.

## 49. "`def` auto-indents but `for` does not" / "backspace at the indentation jumps back by the whole indent" (owner report, 2026-09-30, Phase 75.1)

**The `def`/`for` difference.** Pressing Enter is answered twice in CodeC, and until Phase 75.1
the two answers never met. The system keyboard's Enter belongs to the editor widget: it copies the
line's current indentation and asks the language for one more step. CodeC answered that question in
its C default, so for Python the extra step was always zero. The in-app keyboard's Enter belongs to
the editor's own typing rules — which do know Python — but those rules only run when the buffer grew
by a single character, which stops being true as soon as a copied indentation rides along. A `def`
at the left margin therefore indented; a `for` one level inside it did not. Now one rule decides it
for both keyboards: a Python line opens a block when it ends with `:` (after any `#` comment) and
starts with one of the block keywords — `def`, `class`, `for`, `while`, `if`, `elif`, `else`, `try`,
`except`, `finally`, `with`, `async`, `match`, `case`. A comment, a dict key, a stray colon or a
colon inside a string still invents nothing.

**Backspace taking the whole indent.** The editor widget ships a fast-delete for this: one press on
a line that holds nothing but indentation removes the indentation *and* joins the line above. Inside
a Python body that is exactly "it jumps back by the whole indent". CodeC now turns that fast path off
and, whatever the keyboard asks for, a Backspace inside leading indentation removes **one space** —
four presses walk one level down, a fifth joins the line as before. Normal typing is untouched: a
selection deletes the selection, backspace in code and prose deletes what it always did, `(|)` still
deletes both brackets, and the ⌫ flick-up on the in-app keyboard is still a word delete.

**If it still misbehaves on a phone, say which keyboard.** The device is the only place this can be
proved, and what a particular keyboard sends cannot be seen from the source. Useful details: the
keyboard's name, the exact line typed, what Enter produced, and what one Backspace press removed —
plus the editor transcript if the wrong thing happened mid-word (the completion ghost rides the same
two routes). Nothing in the Phase 75.1 record claims a device pass; the owner's round decides.

## 50. "`def` autocompletes `def fname(): pass`" / "`int main(){` and `{}` not auto-indenting" / "can't line up the space/indenting between lines" (owner device report, 2026-09-30, Phase 75.2)

**`def` inserting `def fname():\n    pass`.** The vendored Python snippet pack maps the prefix `def`
to `def fname():\n    pass` (and `for`, `if`, `while`, `class`, `try` to their own `pass` skeletons).
On a phone, once you have already typed `def` (or tapped the Python `def` quick key), accepting that
chip inserts placeholder names and `pass` that you then have to select and cut. `CodeCompletionEngine`
now treats the exact Python block keywords (`SmartTyping.typedBlockKeyword`, sharing the 14-keyword
table with `opensPythonBlock`) as a quiet moment: no snippet is offered while the word at the caret
is a completed Python block keyword, so you write your own header and let Enter indent the body.
Typing a partial prefix (`de`, `fo`) or an explicit snippet prefix (`deft`, `defm`, `ifmain`, `pr`)
still surfaces the snippets.

**`int main(){` and `{}` in C, C++, Java, JS/TS not auto-indenting.** Phase 75.1 left
`CodeCLanguage.indentAdvanceFor`'s `{` branch at its old `1`-space delta while fixing Python. At
16 sp on a phone, 1 space looks like no indent at all, and it disagreed with the VM Enter route (4
spaces). Both branches of `indentAdvanceFor` now return `indentStep.coerceIn(2, 8)` (4 spaces by
default), so Enter after any line ending with `{` indents by a full level on both keyboards —
including in `.java` files.

**Lining up spaces/indentation across lines.** Two fixes work together:
1. `SoraEditorHost` enables `CodeEditor.FLAG_DRAW_WHITESPACE_LEADING or CodeEditor.FLAG_DRAW_WHITESPACE_FOR_EMPTY_LINE`
   and sets `EditorColorScheme.NON_PRINTABLE_CHAR` to `CodecPalette.INDENT_MARK` (`0x80B0B0B0`) on
   every theme switch, so every leading space (including on empty auto-indented lines) paints a
   subtle alignment dot while inner and trailing spaces stay clean.
2. `SmartTyping.indentRun` makes Tab on both keyboards (system IME `\t` via `handleTabAsIndent` and
   CodeC Keys `EditorKey.Tab`) advance to the next multiple of `tabSize` in spaces (`step - (width % step)`
   inside leading indentation), so a line with 2 spaces + Tab lands on column 4 right under a
   4-space auto-indented line.

## 51. "When I type `if` and click on the suggestions it writes the full `if` condition" / "`int main()` then `{}` sends brackets inside `({})`" / "`#include <stdio.h>` then `int main()` erases `#include <stdio.h>`" (owner device report round 2, 2026-09-30, Phase 75.3)

**Clicking a suggestion inserting the full condition/body (`if (true) { … }`, `def fname(): pass`).**
Resolved in `CodeCompletionEngine.suggestionInsertText(item)` (called by both
`EditorViewModel.acceptCompletionItem` on the suggestion strip and
`CodeCLanguage.requireAutoComplete` in the `⌄ more` panel): code snippets insert only their leading
suggestion word (`if`, `def`, `for`, `while`, `switch`, `try`, `class`, `printf`, `print`, `return`,
`import`, `main` / `int main`, `else if`, `typedef struct`), while single-line `#include` directives
(`#include <stdio.h>\n`, `#include <>`), shebangs (`#!…`), HTML tags/DOCTYPE (`<…>`), Markdown/CSS,
and Emmet expansions keep their full `insertText`.

**`#include <stdio.h>` erased when followed by `int main()`, and `int main()` + `{}` producing `int main({})`.**
Three fixes work together:
1. `EditorKeyCap`, `RunKeyCap`, and `SuggestionStrip` wrap their `.pointerInput` callbacks in
   `rememberUpdatedState`, and `BottomStrip` (`EditorScreen.kt`) passes `commitEditorKey`
   (`viewModel.applyEditorKey(..., suppressAutoPair = true)`) to `EditorKeysRow`, so tapping quick
   keys always applies against the ViewModel's live `_codeText.value` instead of a stale
   `textFieldValue` captured when `EditorKeysRow` first mounted.
2. `SoraEditorHost` ignores `SelectionChangeEvent.CAUSE_TEXT_MODIFICATION` (which Sora's
   `CodeEditor.afterInsert` dispatches before our `ContentListener`, shifting `old.selection` ahead
   by 1 whenever a character follows the caret and breaking `SmartTyping.handleTypeOver` on
   `int main(|)` + `)`) and ignores `SelectionChangeEvent` whenever
   `syncedText != viewModel.codeText.value.text`, and checks `cursorDrifted` after `ed.text.replace`
   so `ed.setSelection` always restores Sora's cursor.
3. Both `EditorKeySet.apply(EditorKey.Pair("{", "}"), ...)` and `SmartTyping.handleAutoPair` +
   `handleBraceInEmptyParens` step `{` / `{}` past `)` when the caret sits inside empty `(|)`,
   turning `int main(|)` + `{}` / `{` into `int main(){|}`.

**Status (2026-09-30):** `Build APK` ✅ GREEN on `26dbf9e` (`36701799600`, 7m 48s); owner device pass ✅ (*"Ok device test passed … You can complete the docs part and merged"*); merged to `main` via [PR #98](https://github.com/pabi277/CodeC/pull/98).

## 52. AI helper: "the ✨ panel only says open a project" / "Google rejected this API key" / "my saved key can't be read anymore" (Phase 76)

- **"Open a project to use the AI helper"** — by design (owner decision D5) the helper works only in a project opened in the editor (Projects hub ⋮ → Open in editor), never in single-file mode or the scratch editor. Gate: `AiGate.availability(EditorOpenMode, …)`.
- **"Google rejected this API key"** — the key was mistyped, revoked, or has no Gemini access. Create a key at https://aistudio.google.com/apikey, then ✨ → ⚙ → Delete key → paste the new one. HTTP 401/403 and `API_KEY_INVALID` map here (`AiErrors.forHttp`).
- **"This model name was not found"** — ✨ → ⚙ → set the model back to `gemini-3-flash-preview` (the id proven on device in Phase 76) (or a current id from Google's model list) → Save model → Test connection.
- **"Gemini is not available for this key here"** — Google refused the region or billing state (`FAILED_PRECONDITION` / "location is not supported"). In the EEA, Switzerland and the UK only paid keys are permitted.
- **"Your saved key can't be read anymore"** — the Android Keystore entry was lost (OS update, restore to a new phone, OEM keystore reset). CodeC deleted the unreadable key on purpose (no plaintext fallback, decision D3). Enter the key again; the 18+ confirmation is asked again too.
- **The answer ends with "cut short"** — Gemini hit the output limit (`MAX_TOKENS`) or you tapped Stop. Ask a narrower question or select less code.
- **The answer vanished** — by design (D6): answers are never saved; New question, a project switch, or closing the app clears them. Copy what you need.

## 53. AI chat: "where did the AI button go?" / "the chat covers my Output" / "Back closed the chat but not the keyboard" (Phase 77)

- **No floating ✨ button** — it shows only when AI is ready (a project open in the editor, a key saved) **and** ✨ → "Show AI button" is on **and** the chat sheet is closed. Hiding it (long-press → Hide AI button) only flips that switch; turn it back on in ✨ home. Deleting the key hides the button but keeps its position and the switch.
- **The button sits somewhere odd** — drag it anywhere; it snaps to the nearest side and remembers (`bubble_pos` in `no_backup/ai/ai_settings.properties`). Long-press → Move to other side mirrors it. It lifts above the keyboard and never covers the tab strip, coding row or bottom bar.
- **Chat hides my Output panel** — your choice in ✨ home → "When the Output panel is open, AI chat" (saved as `sheet_with_output`): **Replaces the Output panel** (default; the half sheet takes its place) or **Opens full screen**. Either way the Output state is untouched and returns when the chat closes.
- **Back closes the chat one step at a time** — FULL → half → closed, through `BackRouter` (AI-sheet row above the drawer/output rows). With the keyboard up, Back is the platform's and hides the keyboard first, like every other panel.
- **"Explain with AI" is missing on Output** — by design it shows only when the last run failed **and** AI is ready.
- **No "Ask AI" in the text-selection menu** — skipped on purpose: Sora 0.24.6's `EditorTextActionWindow` has no add-item API (only a fork or runtime view injection would work). Select code, then tap the bubble: the chat opens with "Explain selection" ready to preview.

**Build lesson (Phase 77, CI run `36784200759`, red for cause):** `MotionWiringTest` bans `spring(` / `tween(` / `snap(` / `cubicBezier(` outside `CodecMotion.kt` (word-boundary scan of code). A pure bubble function named `snap(` tripped it, so it is `AiBubblePolicy.snapToEdge(`. Before naming a new helper, grep the `RepoFiles.mainKotlinSources()` scans (`MotionWiringTest`, `TypeAdoptionTest`, `TokenAdoptionTest`) for the word.

## 54. AI project questions: "it only read one file" / "why isn't my `.env` there?" / "it says the project is too large" (Phase 78)

| You see | What is actually happening |
|---|---|
| Only 2–3 files in the preview, though the project has more | By design. At most **5** files are sent, ranked by whether the question's words appear in the file name and body, with the file you are looking at first. The left-out line names how many were skipped and why. |
| A file line says `first 120 of 310 lines` | The file is longer than one request's slice (3 000 characters). It is cut on a **whole line** and the cut is stated, in the preview and inside the sent text. |
| `.env`, `.npmrc`, `id_rsa`, `*.pem` are missing from the list | **Correct and deliberate.** Credential-shaped files are never sent and there is no switch to send them. They are counted in the left-out line so you can see they were noticed, not missed. |
| *"This project has no code or text file to send"* | The project has no file with a recognised code/text extension. Images, PDFs, `.zip` and data files are not code. |
| *"This project is too large to fit one question"* | Files were found but none would fit a useful slice. Open the file you mean and use **Explain selection** instead. |
| *"Reading the project…"* seems slow on a huge project | The walk is capped at 4 000 directory entries and reads at most 12 files, and `node_modules`, `.git`, `build` and friends are never entered. **Cancel** stops it; nothing was sent. |
| A file's line says *includes unsaved edits* | That file is open and dirty, so the **buffer** was sent, not the disk copy — labelled so the model is not misled. Save or undo to change what is sent. |
| The same question gives a different file list than yesterday | It should not. Ranking is deterministic — no index, no randomness. If it differs, the project's files changed, or the open file changed (the open file always ranks first). |

| I typed a question and pressed **➤** and it said *"Select some code in the editor first"* | Fixed in the Phase 78 round-1 follow-up. The arrow used to mean *Explain selection* only; it now follows the question — with code selected it explains the selection, with nothing selected it asks about the whole project. If you still see this on an older build, tap the **Ask about the project** chip instead. |

**Nothing about a project question is saved.** There is no index and no cache: the file list is rebuilt
from disk on every tap (D6). Closing the app forgets the exchange.

**Build lesson (Phase 78, caught before CI on the local harness):** *never trust a source pin you have
not executed.* Two of this phase's `AiLevel2WiringTest` pins were false as written: one asserted the
manifest has no `READ_EXTERNAL_STORAGE`, which it **has** had for many phases (pre-existing — so the pin
could never pass, and its absence was never this phase's claim); the other searched for `"store":false`,
which in source is written escaped as `append("\"store\":false")`, so a plain substring could never
match. Both were caught by running the pins through the real `RepoFiles.codeOnly` locally (139/139 after
the fix). A wiring test that has never been executed is a wish, not a check.

**Build lesson 2 (Phase 78):** a *wrong test assertion* is as costly as a wrong pin. The first draft
asserted a whole-line slice "must not end with `padding padding`" — but a correct slice ends exactly at
a line boundary, so it legitimately ends with the line's last word. The assertion was rewritten to
require that every sent line be complete, which is the property actually wanted.


## 55. AI: “Api rate limit” / “why did the retry stop?” / NVIDIA pending or empty test (Phase 82 / 82B)

- A rate rejection before visible text gets **one automatic retry**, with “Limit hit; retrying in Ns” and **Stop**. Retry-After seconds/date and Google's RetryInfo set the minimum; otherwise CodeC waits 12s. A second rejection is final. Stop, project switch, New question/Clear or selected-key deletion cancel the old wait; no task resumes after app death.
- **Daily** is shown only with known daily markers. Without a reset hint, a short retry cannot fix it: check the provider account and retry after the quota resets. Unknown quota stays unknown. Server waits over the 120s automatic window are **not shortened**. Larger output budgets do not increase free-tier allowances.
- Once any new partial reply appears, CodeC will not replay it. An agent retry must fit inside the existing five-minute task clock; it does not add turns/tools/runs. Offline/5xx/key/region failures are not automatically retried.
- Each preview names the actual provider/model, exact instruction + user strings and effective token/reply caps. **48,000 chars + 16,000 remaining** is the full first-reply Continue case; total remains **64,000** and ≤8 taps. A cut agent/edit reply still does not offer Continue.
- Select NVIDIA **manually** in ✨ home, bring your own key, and accept the independent **API Trial Terms / internal evaluation-only, not production** checkbox. Google acceptance does not cover NVIDIA. Unknown capabilities are not a promise; Test connection is content-free and can be stopped. No fallback to Google, custom endpoint or shared key exists.
- **Pending HTTP 202 is not connected.** CodeC reports a fixed pending-request sentence and does not poll. An empty NVIDIA response is not “NVIDIA answered”; check the selected model/account and try a later explicit Test. No availability/quality claim until the phone's fixed-task comparison. Deleting NVIDIA's key preserves Gemini's credential/model, but clears the shared last-task undo journal as disclosed.
- Never paste an API key or provider error body into a screenshot/report. Feedback scrubs both stored literals and common AIza/nvapi- shapes. Quota failures display only fixed sentences and typed numeric metadata.

[Phase record](../phases/03-editor/chat-phase82/README.md) · [device rows R/B/P/S](../phases/03-editor/chat-phase82/DEVICE_ROUND.md). Local **462/462** prevalidation, **real code CI 36995145462 GREEN, device NOT RUN**; don't intentionally drain a daily allowance to test it.

**Phase 82 delivery gate:** GitHub reconnected; [code CI **36995145462**](https://github.com/pabi277/CodeC/actions/runs/36995145462) **✅ GREEN** on **7b2ecac** (real tests/screenshot/lint/debug/signed release checks). The first run's JUnit Unit-vs-connection fixture compile error was fixed with explicit AssertionError, not a weaker test. Local **462/462 + 13/13**; signed release **7,117,440 B**, debug **26,869,612 B**. Use the [device checklist/artifact links](../phases/03-editor/chat-phase82/DEVICE_ROUND.md); phone/vendor/model-quality rows remain **NOT RUN**. **STOP at merge gate**; no PR/merge command. A repo-scoped integration can reject /user with 403 while push/Actions work; never paste credentials.

## Owner follow-up — research, deferred device acceptance and merge authority

**“Last merge it”** authorizes the current Phase 82/82B delivery, while **“The device test is postponed, 1st i will make it optimized than device test”** defers formal acceptance. Do not treat the screenshot problems as fixed or a green build as a device pass. Raw CODEC_TOOL blocks are internal requests, not Markdown answers; “49 of 24 reads” mixes refused attempts with executions. Full-file/batch/context/progress/final-answer/presentation work is [research](../research/AI_AGENT_CORE_OPTIMIZATION_RESEARCH_20261002.md), not shipped. Select GLM-5.3 manually in the existing NVIDIA model field; do not send secrets or assume extra APIs fix missing context. Next: finish the authorized merge/main-CI record, then agree/start optimization, then the postponed device matrix.

## 56. AI agent: repeated prefixes, “49 of 24 reads,” or an unreachable file tail (Phase 83 / Level 6)

- **The answer keeps rereading the first lines.** Phase 83 measured the existing path; it did not fix it. The runner can produce up to 8,000 characters, but the next model request currently retains only a 1,200-character timeline detail. On the synthetic 300-line fixtures that delivered 19–22 lines (about 6.3–7.3% of those files). This is a deterministic baseline, not a prediction of every project or answer.
- **The counter says “49 of 24 reads.”** Do not read 49 as 49 successful file reads. In the scripted offline replay, 49 repeated requests become 24 executions plus 25 budget refusals; 48 are duplicate requests and 23 are duplicate executions. The phone screenshot's exact duplicate count is unknown.
- **A request for lines 1,900–2,000 says it read a much smaller range.** The current reader loads only the first 24,000 characters before the line-range tool runs, so the requested tail is unreachable in that baseline. Phase 83 records this; it does not add an offset reader or claim full-file coverage.
- **A malformed tool block or placeholder path appears.** The screenshot showed at least one malformed block and a refused `relative/path.ext`. Refusal is intentional fail-closed behavior. The fixture text is synthetic and offline; never paste a real API key, `.env`, private source, or provider error body into feedback.
- **Is the optimization already installed?** No. Level 6 is measurement-only; no production behavior, provider request, device run, or agent-quality improvement is claimed. Formal device acceptance remains **POSTPONED until after optimization**, not passed. Do not start Level 7 from this record; it needs a separate owner command.

The screenshot observations and deterministic replay are kept separate in the [Phase 83 baseline ledger](../phases/03-editor/chat-phase83/BASELINE.md). Its temporary host-shim **5/5** is prevalidation only; check the final Build APK CI result in the [Phase 83 ledger](../phases/03-editor/chat-phase83/README.md), not the shim, for real Gradle/JUnit/Android verification.

## 57. AI agent: the same lines again, “49 of 24 reads,” or a raw `<<<CODEC_TOOL` left as the answer — now fixed (Phase 84 / Level 7)

- **The answer kept rereading the first ~22 lines of a file.** Fixed. The next model request now carries the **full** tool result (up to the 8,000-char per-result cap) through a separate `modelResult` store; the 1,200-char timeline clip is a preview only and no longer feeds the model. The honest “result cut” marker survives the clip. Reaching an arbitrary line **tail** past the 8,000-char cap is Level 8, not fixed here.
- **The counter said “49 of 24 reads.”** Fixed. Executions and refusals are now separate, clamped counters: the read count never exceeds 24, and refusals show as “· N refused”. One mixed value can no longer render.
- **A raw `<<<CODEC_TOOL …>>>` block was left on screen as the answer.** Fixed. A budget stop now takes one reserved final turn with tools *masked* (not removed) to produce a prose answer; if that is unavailable (you pressed Stop, or the provider failed) the partial answer is stripped of tool blocks and falls back to a plain stop sentence. Every stop ends in prose.
- **One malformed tool block threw away the good reads beside it.** Fixed. The parser now keeps the blocks it parsed and runs them; only the broken block is refused (and counted as a refusal, not an execution).
- **Did this change what is sent, the key, or the model?** No. Still exactly three network call sites, the same two disclosed strings per request, the same provider/model you chose, `store:false`, and no new permission, dependency or saved setting. Nothing in your project is written without the diff review.
- **Is this device-accepted?** Not yet. Phase 84 is verified by automated tests (host pre-validation 337/337; CI is the executor of record). The formal phone round stays **POSTPONED** (Level 12). Do not start Level 8 from this record; it needs a separate owner command and the bounded-but-honest-read decision.

[Phase 84 record](../phases/03-editor/chat-phase84/README.md) · parts [84.1](../phases/03-editor/chat-phase84/PART_84_1_TWO_STORES_AND_CUT_MARKER.md)/[84.2](../phases/03-editor/chat-phase84/PART_84_2_BUDGET_AND_COUNTERS.md)/[84.3](../phases/03-editor/chat-phase84/PART_84_3_FINAL_ANSWER_AND_PARSER.md).

## 58. AI agent: "it still can't reach the end of a big file" / "it re-read the same file" / "it said 8 results were dropped" (Phase 85 / Level 8)

- **The agent could not reach the tail of a large file.** Fixed. `read_file` now streams the exact line range you ask for (`readLineRange`, `java.io` only), counting the file's true total, so the last line of a >24 000-char file is reachable — not just the first ~304 lines of the old 24 000-char prefix.
- **A delivered fragment looked like the whole file.** Fixed. Every read header now states the lines **actually delivered** and the file's true total, with an explicit `[complete]` / `[partial: reason]` / `[refused: …]` token. A partial read can no longer be mistaken for a complete one.
- **Reading several related files took several round trips.** Fixed. A new `read_files` batch reads up to 8 files in one action. Each path is checked on its own, so a credential-shaped path is refused **while its siblings still deliver**, and an escaping symlink contributes nothing. This is parallel read-only IO — the agent still cannot write your project or run commands.
- **"N earlier tool results were dropped to fit" with no way to get them back.** Fixed. Each dropped result now leaves a re-read pointer — `path — lines a-b — status` — so the agent can ask for exactly that range again instead of guessing.
- **The agent re-read the same file and the read count climbed.** Fixed. Within one task, an exact-duplicate read (same path, same range) is served from a loop-local working set at zero execution cost and counted separately as *reused*, never against the 24-call tool cap. If it repeats one call three times with no progress, the loop stops and still gives you a prose answer.
- **Did this change what is sent, the key, or the model?** No. Still exactly three network call sites, the same two disclosed strings per request (the tool instructions grew by one additive line naming `read_files`), the same provider/model you chose, `store:false`, and no new permission, dependency or saved setting. Nothing in your project is written without the diff review.
- **Is this device-accepted?** No device pass is claimed. Phases 84+85 are merged by PR #110 and the final-head Build APK is green; formal phone acceptance stays **POSTPONED** (Level 12). Level 9 shipped as Phase 86 and is now merged by PR #111; see the next section.

[Phase 85 record](../phases/03-editor/chat-phase85/README.md) · parts [85.1](../phases/03-editor/chat-phase85/PART_85_1_OFFSET_READER.md)/[85.2](../phases/03-editor/chat-phase85/PART_85_2_READ_FILES_BATCH.md)/[85.3](../phases/03-editor/chat-phase85/PART_85_3_RESTORABLE_EVICTION.md)/[85.4](../phases/03-editor/chat-phase85/PART_85_4_WORKING_SET_S11.md).

## 59. AI agent task memory: "why did it forget?" / "where is the memory file?" (Phase 86 / Level 9)

- **What is retained?** Only a bounded cache of admitted, non-secret project file snapshots plus structured findings, decisions and plan. Raw chat transcript, user prompts, answers, project maps, tool results and timeline are not saved.
- **Where is it stored?** In CodeC's app-private no-backup area at `no_backup/ai/task/<project>/task-memory.bin`, not in the project. Android Auto Backup excludes the no-backup directory.
- **Why did a cached read run again?** A dirty-buffer or disk change changes the content version; a path that is no longer admitted, canonical, contained, or safe is also discarded. Cache identities include canonical path, effective read range and content version. The runner rechecks before using stored content, and live dirty text always wins.
- **Why did the first Send ask me to Send again?** The preview showed a version-checked memory snapshot. If it changes between preview and Send, CodeC updates the disclosed preview and asks for a fresh Send rather than silently sending different memory.
- **Does deleting a project or key leave task memory behind?** Both deletion paths clear the task-memory area; deleting one provider key conservatively clears task memory for every project.
- **Can I turn persistence off in this version?** Not yet in the app. Level 9 supplies the internal persistent-off path while keeping the active task in memory. The user-facing on/off switch and a *Clear now* button are **Level 10 / Phase 87**, which is planned and **not built** — see section 60.
- **Is Level 9 device-accepted or fully validated?** No. Phase 86 was merged by the owner's explicit command in [PR #111](https://github.com/pabi277/CodeC/pull/111) to `main` @ `6838ea6cf72937766f4d92eb5e9729b71f86b9ee`, and post-merge Build APK run [`37109573383`](https://github.com/pabi277/CodeC/actions/runs/37109573383) is green on that commit. On the branch, local host pre-validation passed 72/72 selected methods across eight classes, and run [`37106545726`](https://github.com/pabi277/CodeC/actions/runs/37106545726) was green on fix commit `ddb75d3` after the red `37106180481` round caught refusal-copy and pointer-budget regressions. **CI green is build validation, not device acceptance.** Formal device acceptance remains POSTPONED to Level 12.

[Phase 86 ledger](../phases/03-editor/chat-phase86/README.md) · [Level 9 spec](../roadmaps/ai-integration/09_TASK_MEMORY_AND_PLANNING.md).

## 60. AI options: "where are the settings?" / "can the agent do more now?" (Phase 87 / Level 10)

> **Update 2026-10-03:** Phase 87 has since been ✅ **MERGED** ([PR #112](https://github.com/pabi277/CodeC/pull/112) → `main` @ `c3771c5`). The nine controls **are now in the ✨ AI panel**. The first and last bullets below were written when Phase 87 was only a brief, and are superseded: the controls exist, and device acceptance is still POSTPONED to Level 12 because the owner postponed it, not because no code exists. The read-window default stays **400** by the owner's decision.

- **Are the Level 10 controls in the app yet?** **No.** Phase 87 is **planned only** — a written brief, no production or test source, nothing run. If you cannot find an option, it does not exist yet.
- **What will the nine controls be?** Read window (lines per read) · working-set depth · task memory on/off with *Clear now* · answer detail (brief/normal/thorough) · tool activity collapsed/expanded · request inspection (always on, **cannot be turned off**) · backup provider · read-only reviewer · budget extension at the cap.
- **Where will they live?** In the **✨ AI panel** (`AiHome`), beside the existing *Show AI button* switch, provider picker and output row — **not** in the app Settings screen. That is the repository's existing home for non-secret AI options, and Phase 87 follows it rather than forking the pattern.
- **Can an option make the agent do more than it may today?** No — that is **S9**, the rule that governs the whole level. Every range has a hard ceiling asserted by a test, and no control can widen what the agent may read, write, run or reach. The turn cap (12), tool-call cap (24), batch cap (8), per-result cap (8 000 chars), read cap (24 000 chars) and run cap (2) do not move.
- **Will answers get longer automatically?** No. The owner chose `normal` as the default, which is today's exact wording, so an untouched install behaves the same after upgrading. Only choosing *thorough* changes it — and the changed instruction is shown in the preview before Send.
- **Will CodeC switch provider by itself when one fails?** No. The owner chose **manual offer only**: CodeC offers, you tap, and a fresh preview names the new recipient before anything is sent. Consent is never replayed across providers.
- **Is there a second AI working on my code?** Not in this level. The reviewer in 87.8 is off by default, read-only, separately triggered by you, and cannot edit, run or apply anything.
- **Is Phase 87 device-accepted?** It cannot be — no code exists. Formal device acceptance for the AI work remains POSTPONED to Level 12.

[Phase 87 brief](../phases/03-editor/chat-phase87/README.md) · [Level 10 spec](../roadmaps/ai-integration/10_AGENT_CONTROLS_AND_OPTIONS.md) · [security rules S1–S12](../roadmaps/ai-integration/00_AGENTIC_MAP_AND_SECURITY_RULES.md).

## 61. AI answers on the phone: "why is it plain text?" / "can I tap links?" / "where is the full result?" (Phase 88 / Level 11)

- **Update 2026-10-03 (later): Phase 88 is merged to `main`** via [PR #113](https://github.com/pabi277/CodeC/pull/113), on the owner's *"Ok merge to main"*. The answers below now describe `main`. Where one still says "until Phase 88 is merged" or "today", that change has landed.
- **Update 2026-10-03: Phase 88 is implemented** on the session branch `arena/01a101db-codec`, on the owner's *"Complete level 11"*. Its Build APK run (`37132310296`) is green, but it is **not merged to `main` yet**. The answers below describe that build.
- **Are formatted answers in the app yet?** **In the Phase 88 build, yes.** Headings, lists, quotes, code blocks and tables are drawn as such, and raw `#`, `**` and backticks no longer show for them. Until Phase 88 is merged, `main` still shows raw Markdown (defect 9). *(This entry first read "No — planned only", when Phase 88 was a brief.)*
- **Will links in an AI answer open?** Only `https` links, and only after you confirm. A tap shows a dialog with the site's name and the full address, and nothing opens until you press **Open**. `http`, `javascript:`, `data:` and every other kind never open; their address is shown as plain text, so you can still copy it.
- **Will CodeC download pictures from an answer?** No. An image shows as its description only; nothing is fetched.
- **Can I put a code block straight into my file?** No, on purpose. Each code block gets a **Copy** button and you paste it yourself. An *insert* button would be a new way for the AI to write to your project (S6).
- **Why do the activity numbers disagree?** Today two lines count different things with the same word: the activity card's "steps" are model turns, and the bottom bar's "steps done" are file reads. Phase 88 replaces both with **one** line that says what the agent is doing and counts turns as steps everywhere.
- **Where is the full result of a read?** Today a row shows a 12-line preview. With Phase 88, each row is one line until you tap it, and then it shows the full result **as it first went to the model**. The request rows still show exactly what was sent, one tap away.
- **Will a long explanation be cut off?** No. The renderer has no line limit, and long answers show in sections. Code and tables scroll sideways.
- **I tapped a link and nothing happened.** Then it was not a link CodeC will open: it used `http`, `javascript:`, `data:` or another scheme, or it hid characters or a user name in the address. Its address is shown in brackets right after the text, so you can select and copy it yourself.
- **The progress line says "Waiting for you to tap Run or Skip".** The AI asked to run your project, and nothing runs until you tap **Run** on the card above. **Skip** tells the AI to carry on without running.
- **Is any of this device-accepted?** Not yet. The code exists now, but formal device acceptance for the AI work remains POSTPONED to Level 12, where the eight visual checks from Phase 88.5 are listed.

[Phase 88 brief](../phases/03-editor/chat-phase88/README.md) · [Level 11 spec](../roadmaps/ai-integration/11_AGENT_PHONE_PRESENTATION.md) · [security rules S1–S12](../roadmaps/ai-integration/00_AGENTIC_MAP_AND_SECURITY_RULES.md).

## 62. Play Protect says "Unsafe app blocked — built for an older version of Android" (Phase 102)

- **Symptom.** Installing `CodeC-IDE-<version>-universal.apk` from Downloads —
  or accepting the in-app update — shows Google Play Protect's *Unsafe app
  blocked* dialog: *"This app was built for an older version of Android and
  doesn't include the latest privacy protections."*
- **Why it is expected, not a broken download.** CodeC targets API 28 on
  purpose: Android 10+ denies `execve()` inside an app's data directory for
  apps targeting 29+, and that is exactly where the downloaded Clang and the
  userland live (§1, §2). Termux ships the same compatibility mode and gets
  the same dialog. Play Protect on recent Android flags any `targetSdk` far
  below the current API, so every CodeC APK shows it, from every channel
  (file manager, browser, in-app updater). It is a warning, not the hard
  block: Android refuses installs outright only below API 23, and CodeC
  targets 28.
- **What to do.** (1) Check the file against the release page — name, size
  and the `sha256:` lines; the in-app updater does this for you before it
  ever hands an APK to the installer, and since Phase 102 it also verifies
  the APK's SIGNATURE against the pinned release key on the phone. (2) Tap
  **Install anyway** (recent Android confirms with fingerprint/PIN).
- **What Phase 102 changed in the app.** The update now asks consent in a
  dialog that names this notice before anything downloads; the handoff to
  the system installer prefers a `PackageInstaller` session (no URI grant
  leaves the app) and otherwise scopes the intent to the system package
  installer; the download URL must be a GitHub host; and an APK whose
  signature is neither the pinned release key nor the running install's own
  key is refused with a reason. Fingerprint of the release key:
  `docs/guides/UPLOAD_KEY_SETUP.md`.

## 63. Copy takes the whole screen, or a long wrapped URL copies cut in pieces (Phase 103.1 / 103.2)

- **Symptom.** Selecting part of a line and tapping Copy puts the whole terminal
  transcript on the clipboard. Or a URL that wrapped across two rows copies as two
  pieces, with a line break in the middle.
- **Why it happened.** The toolbar Copy fell back to the whole transcript when the
  selection produced no text, and the extractor kept a newline at every soft wrap.
- **What changed.** Copy writes the selection or is disabled; there is no transcript
  fallback. Rows that wrapped by themselves are joined with no separator, and hard line
  ends keep their newline. Select all, then Copy, writes the full buffer on purpose.
- **Check.** Long-press a word, drag the handles, tap Copy. The clipboard holds only the
  selected text, and a wrapped URL pastes as one unbroken string. If you see the whole
  screen, note the Phase and the build, then report it.

## 64. Terminal: a blank band when you first open it, or a fling that overshoots (Phase 103.2)

- **Symptom.** After the terminal first opens, scrolling up and lifting your finger
  leaves an empty strip above or below the text. Or a hard fling runs past the first or
  last line.
- **Why it happened.** The sub-row scroll remainder was never reset on finger-lift, so
  the view could rest up to one row out of place. Flings were not modelled.
- **What changed.** Lifting your finger discards the remainder and snaps to whole rows.
  A fling decays and stops at the true top or bottom with no overshoot. A touch stops a
  fling in progress. With animations turned off, a fling is an instant jump. The
  scrollbar thumb is drawn in proportion to the scrollback length while you scroll.
- **Check.** Open a fresh terminal and scroll up and down. There should be no blank band.
  Fling through a long scrollback and watch it stop at the first and last line.

## 65. `.bashrc` aliases do not work in the terminal on first open (Phase 104.1)

- **Symptom.** An alias from `~/.bashrc` (for example `ll`) is "command not found" right after
  install, and the prompt is Android's shell.
- **Why.** Until a real bash is installed, the terminal falls back to Android's own
  `/system/bin/sh`, which never reads `~/.bashrc`. Bash comes from the package bootstrap, not
  from the app's first run.
- **What changed (104.1).** When a real bash is installed, the terminal starts it as a login
  shell, and `~/.profile` now sources `~/.bashrc` when that file exists. The fallback shell is
  not changed.
- **Check.** Install the bootstrap (bash appears under `$PREFIX/bin`), open a new tab, and run
  `alias`. Your `~/.bashrc` aliases should be listed.

## 66. A long command wraps onto the prompt's own line (Phase 104.2 device round)

- **Symptom.** Type a command longer than the screen width. At the wrap, the text restarts at the
  start of the same row (`codec $ echo aaa…` is overwritten), and the rest appears on the next row.
  Pinch-zoom is not required.
- **Cause.** The prompt runs `printf` to emit the readiness marker `ESC ] 1337;CodeCShellReady BEL`
  (the terminal uses it to know the shell is ready). Bash counts those 23 bytes as visible width,
  because they were not wrapped in `\[ … \]`. So readline thinks the prompt is ~31 columns wide, not
  8, and its wrap redraw lands on the wrong row. Reproduced with bash 5.2 and a terminal emulator
  (`pyte`) at 20 columns: the app's prompt overwrites the row; the same prompt with `\[ \]` wraps
  correctly.
- **Fix.** The prompt is `\[$(printf "\033]1337;CodeCShellReady\007")\]codec $ `, in both places that
  set it: the profile (`ShellEnvironment.profileScript`) and the process environment
  (`ShellEnvironment.shellEnv`). The marker still works.
- **Corrected 2026-12-23.** `\[ \]` is bash's own notation; Android's sh printed it as text. Each
  shell now gets its own form of the prompt.
- **Not the cause.** The Phase 104.2 pixel-size change (SIGWINCH on pixel-only resize) was a real
  issue and is fixed, but it did not cause this symptom.
- **Check.** Type past the screen width at the prompt. The line should wrap onto the next row with
  the prompt intact.

## 67. The app crashes with OutOfMemoryError when a big file opens (issue #123)

- **Symptom.** After opening a file or a shared ZIP, CodeC closes. The report shows
  `java.lang.OutOfMemoryError` on a thread named `AsyncAnalyzer-N`.
- **Cause.** The editor loaded any file, whatever its size or type. The project in the report was a
  PagePulse report, whose `report.html` holds its screenshots as base64: up to 12 MB of text on very
  long lines. Sora's analyser copies every line several times and its renderer needs four bytes per
  character of a drawn line. The crash frames are obfuscated and were not decoded, so the exact
  allocation is inferred from the library source.
- **Fix.** The file opens; only what cannot be drawn is kept aside. In a line over 50,000 characters,
  each run of embedded data (base64 and the like) is shown as a short marker,
  `«CodeC_hidden_…_characters»`; a long line of real code shows its first 20,000 characters, and a file
  over 4,000,000 characters its beginning. Every save puts the exact text back, so the file on disk and
  the preview are always complete. Deleting a whole marker deletes that data. A marker that was
  *changed* cannot be put back, so the save stops with a message instead of writing a broken file.
  Find and replace do not look inside hidden data. The code is `HiddenText` and `completeText` in
  `EditorViewModel`; `android:largeHeap` and a preview server that streams files cover the rest.
- **Still not edited.** Text files over 32 MB, and files that are not text (a NUL byte in the first
  8,000, as git does). HTML and pictures of that kind open in the preview.
- **Tried first and rejected by the owner.** Refusing files over 4 MB or with a very long line. A long
  file must open and run.
- **Maybe related.** #122 ran out of memory while drawing, which fits one very long line, but that was
  not confirmed.

## 68. A shared ZIP is imported, but CodeC shows another folder

- **Symptom.** *Open with → CodeC* on a ZIP creates the project correctly, but the editor stays in the
  single-files folder or in the previous project.
- **Cause.** The editor switched project only when the chosen first file opened. If that file was
  refused, or the ZIP had no text file at all, nothing switched. The navigation itself was right:
  `OpenWithZipTest` passed on the old `MainActivity` for ZIPs whose first file did open.
- **Fix.** Opening a project always lands in it: on its main file, else another text file, else an empty
  buffer. An import now picks its main file (`index`, `main`, `app`, then any file that runs) instead of
  the first text file by name. An old *Open with* intent is not imported again when Android recreates
  the activity.

## 69. A package says "NOT VERIFIED", "INCOMPLETE" or "not checked yet"

- **Symptom.** A package that had a ✓ before the update has none now, or a card names one program that
  did not run.
- **Cause.** Since Phase 106 a ✓ means that CodeC has run the program and it answered. Before, a file on
  disk was enough. *Not checked yet*: installed before the update, or changed since the last check.
  *INCOMPLETE*: part of the set is missing (Node.js without `npm`). *NOT VERIFIED*: it is there but did
  not run.
- **Fix.** *Not checked yet*: tap refresh at the top of Packages. *INCOMPLETE*: INSTALL adds what is
  missing. *NOT VERIFIED*: RETRY downloads and installs only that package again. In the Terminal the same
  is `pkg install --reinstall <name>`; without the flag `pkg` answers "already the newest version" and
  changes nothing.
- **The CSS and JSON language servers** were NOT VERIFIED in builds before 1563: the npm package CodeC
  used has no files for them ("Cannot find module"). Newer builds use the original package. Tap RETRY on
  one of the two cards, with internet: it removes the old package, installs the original, and checks HTML,
  CSS and JSON. By hand, `npm install -g vscode-langservers-extracted` stops with `EEXIST` until
  `npm uninstall -g @zed-industries/vscode-langservers-extracted` has run.

## 70. `pip install pandas` (or numpy, pillow, lxml …) fails with pages of build errors

- **Symptom.** Pip downloads a `.tar.gz`, says *Installing build dependencies*, and ends with *Could not
  find a make program* or *Failed to build 'numpy'*.
- **Cause.** These packages contain compiled code, and their authors publish no ready-made file for
  Android with this Python version. Pip then tries to compile everything on the phone, including the build
  tools `cmake` and `ninja`, which CodeC does not have.
- **Not a fix.** Installing `make` and `clang` only moves the error: `cmake` itself would be compiled
  next, and compiling numpy on a phone with Python 3.14 is reported to fail in Termux too.
- **Do.** Add `--only-binary=:all:`. Pip then installs a ready-made file or says at once that there is
  none. Packages in pure Python (`requests`, `flask`) are not affected.
- **numpy works: `pip install numpy==2.6.0rc1`** (owner's phone, 2026-12-23, arm64: installed from the
  ready-made file, imported, `np.arange(5).sum()` gave 10). Plain `pip install numpy` still takes 2.5.5,
  which has no Android file, until a stable numpy with one is released.
- **pandas now installs from CodeC's own index** (section 72). Everything
  above still applies to pillow, lxml, scipy and the rest — no Android wheel
  exists for them.
- **`pip install --upgrade pip` is forbidden.** That is intended: `pkg upgrade` updates pip.

## 71. "App not installed" when a test build goes over CodeC

- **Symptom.** `CodeC-IDE-debug` downloads, but Android ends with *App not installed* and gives no reason
  (owner's phone, 2026-12-24, build 1563).
- **Cause.** The debug and the release builds have the same app name but are signed with different keys, and
  Android accepts an update only with the key of the version that is installed.
- **Fix.** Install the same kind as before: `CodeC-IDE-release` over a release version. Both are made from
  the same code in the same run.
- **Do not uninstall CodeC to get past it.** That deletes the projects, the Terminal and every installed
  package.
- **For whoever asks for a device test:** name `CodeC-IDE-release` for the owner's phone.

## 72. `pip install pandas` — CodeC's own wheel index and its pins

- **What CodeC sets for every terminal** (`ShellEnvironment.buildEnv`, approved
  by the owner 2026-12-23): `PIP_EXTRA_INDEX_URL` points at
  `https://pabi277.github.io/CodeC/pip/simple`, a PEP 503 index on the Pages
  site that carries the Android pandas wheel CodeC builds itself
  (`.github/workflows/pandas-android-wheel.yml`, green run `51790749461`,
  wheel `pandas-3.1.2` for `android_24_arm64_v8a`). PyPI stays the primary
  index for everything else.
- **The two pins are not decoration.** `PIP_CONSTRAINT` points at
  `files/CodeC/pip/constraints.txt` (`pandas==3.1.2`, `numpy==2.6.0rc1`) and
  `PIP_PRE=1` makes the numpy release candidate eligible. Without them pip
  resolves numpy to 2.5.5 — no Android file — and compiles from source, which
  fails (section 70). The constraint file is rewritten on every terminal
  start, so hand edits to it do not stick.
- **Expiry.** When numpy ships a final Android wheel, change the constraint
  line to that version (or drop it) and consider dropping `PIP_PRE`. When a
  newer pandas wheel is hosted, bump the `pandas==` line to match — a
  mismatch makes pip stop at the pinned version with a clear conflict error
  instead of silently compiling from source.
- **If pip still downloads `pandas-...tar.gz` instead of an Android wheel:**
  the public index is not deployed (or does not contain a compatible wheel).
  Check `https://pabi277.github.io/CodeC/pip/simple/pandas/` in a browser.
  The `website-pages.yml` upload/deploy steps run only on `main`; a green
  Pages run on an `arena/*` branch does **not** publish anything. Also check
  that the wheel filename ends in a tag pip accepts (for this phone,
  `cp314 ... android_24_arm64_v8a`). Do not respond to this symptom by
  installing `cmake` or `make`: that is only the next source-build failure.
- **`pip install --upgrade pip` stays forbidden** (section 70).

## 73. Python GUI — "This script uses tkinter. GUI mode needs the Xvnc display server…", or the display stays black

**Symptom.** RUN ▶ on a `tkinter`/`turtle` script shows that sentence in the Output panel and
the program runs headless (it then fails with `No module named tkinter`). Or: the GUI display
opens but the picture never appears.

**What it means.** CodeC's GUI mode (Phase 107) runs a real X display server, `Xvnc`, on the
phone's loopback and shows it in the app. Both `xvnc` and `python-tkinter` are Phase 108
chunk K13 packages; until they publish, GUI mode cannot start, so the offer is withheld and the
run is the ordinary one. Nothing is broken — install nothing from outside CodeC's package
repository for this.

**After K13:** the display opens only once the run reaches *Running* (the status pill says
`Connecting…` then `WxH · N×`). A pill that reads `Display ended: …` carries the reason — the
display server's own exit, or a port that never opened; the Output strip under the picture
shows the server's last lines. Stop and Back both end the run and reap the server; if a
`Xvnc` ever survives, `pkill Xvnc` from the terminal and report it with the Output strip.

## 74. A package installs from the terminal but there is no card in Packages (Phase 106 + 108)

**Symptom.** `pkg install zsh` works in the terminal, `zsh` runs — but the Packages tab shows no
`Zsh` card, even after the refresh button.

**What it means.** Cards are written by the **repository manifest**, and a card exists only for a
package that has display text in `codec-packages/catalog/codec-package-display.json` *and* is
published. Phase 106 made that the law on purpose (a card cannot promise a package that is not
there, and a package cannot appear without text), and `test_package_display.py` stops a root from
being published silently without a card or a stated reason. So a card missing after a refresh
means that package's chunk either has not published yet, or published without its card — the
second is a defect, not a setting.

**What to do.** Pull-to-refresh the Packages tab once (it re-reads the manifest). If the card
still does not appear and `pkg install <name>` works, report it with the package name — the fix is
in the catalog file, not in your phone. Two packages deliberately have no card: `bash-completion`
(ships completion files, no program of its own).

## 75. `zsh` (or a package that wants it) asks to install `termux-tools` — never allow it (Phase 108.1)

**Symptom.** `pkg install zsh` on an old build, or a package manager upgrade, tries to pull
`termux-tools`, `termux-am`, `termux-am-socket`, `termux-core` or `termux-exec`.

**What it means.** Those are the **official Termux** command set. `termux-tools` installs its own
`pkg` wrapper and points apt at the official Termux repositories, which ship `com.termux` packages
for a different prefix — installing it inside CodeC would either replace CodeC's `pkg` frontend or
repoint your package sources. CodeC's `zsh` recipe is built **without** that one dependency for
exactly this reason (Phase 108.1, `apply-recipe-overrides.sh`), and the bash recipe lost it in
Phase 3.

**What to do.** `pkg uninstall -y termux-tools` if it ever arrived from an old build, then
`pkg update && pkg install -y --reinstall zsh`. If `pkg` itself behaves strangely afterwards,
`pkg repair` (Packages tab → Quick actions). Report the exact command that pulled it in.

## 76. A package chunk "published" but its packages are missing (Phase 108)

**Symptom.** A Phase 108 chunk's run is green, the Pages deploy happened, but `pkg install cmake`
(or any chunk root) says the package does not exist.

**What it means.** The published repository is generated from the **whole merged pool of legs**,
not from one leg. A publish that is missing a group's artifacts would silently drop that chunk's
packages, so `publish-dev` now refuses to sign unless **every root of every group named in the
dispatch** has a `.deb` for both `aarch64` and `x86_64` (Phase 108 chunk coverage gate). A green
build that published nothing at all means the gate stopped it — read the *Merge, sign, and
validate repository* step, it names the group and the root.

**What to do.** Nothing on the phone. The chunk is re-dispatched with the missing groups (or with
`reuse_run_id` naming a run that has the complement legs). Do not "fix" it by installing from the
official Termux repository.

## 77. A package build dies in seconds with "NDK (…/android-ndk-r29) not pointing at a directory!" (Phase 108.1)

**Symptom.** A Phase 108 chunk dispatch fails on both architectures after ~4 minutes, in
*Build package closure and repository*, with that line in the leg's annotations (the workflow
now annotates its own failure because the raw job log needs a signed-in browser).

**What it means.** Not a recipe and not the chunk: the **builder image** moved.
`ghcr.io/termux/package-builder` is a *rolling* tag, and it stopped shipping the Android NDK
revision the pinned `termux-packages` commit insists on. CodeC pins the *recipes* and,
since this fix, also builds the **builder image from the pinned tree's own `scripts/Dockerfile`**
(NDK r29, SHA-256 pinned in `scripts/setup-android-sdk.sh`), so the toolchain belongs to the
pin. `CODEC_BUILD_BUILDER_IMAGE=0` restores the published image for a quick local run, and
`CODEC_BUILDER_IMAGE=<tag>` reuses an image someone already built.

**What to do.** Nothing on the phone. Re-dispatch the chunk; the first leg builds the image
once (≈10–15 min: SDK + NDK download), then the recipes. A first-dispatch cost of that size is
expected and is recorded in the chunk's part doc.

## 78. A package build dies on `Failed to download <upstream url>` / `curl: (22) … 404` (Phase 108.1)

**Symptom.** A leg gets past the image build, starts compiling, and a package's source
download returns 404 — e.g. zsh: `Failed to download https://www.zsh.org/pub/zsh-5.9.2.tar.xz`
(run `52715292778`).

**What it means.** Upstream moved the release. The recipe is fine; the *path* rotted — zsh.org
keeps only the newest release in `/pub` and moves the rest to `/pub/old`.

**The rule for fixing it.** Never point a recipe at a random mirror "that has the file". Fix it
in `codec-packages/scripts/apply-recipe-overrides.sh`, narrowly, and prove the artifact did not
change: read the project's own published checksum list and require that its hash for the file
equals the recipe's `TERMUX_PKG_SHA256`. For zsh that is `https://www.zsh.org/pub/old/SHA256SUM`
→ `36fa7343…` for `zsh-5.9.2.tar.xz`, identical to the pin, so the rewrite changes the path
only and the hash check stays meaningful. Fail loudly if the recipe shape drifts (the override
exits non-zero rather than building something unreviewed).

**Not a fix:** bumping the package version to the newest upstream release mid-phase — that is a
recipe change with its own review, not a chunk blocker.

## 79. A rust-based package dies with `failed to load source for dependency …` / `failed to fetch into: …/.cargo/git/db/…` (Phase 108.1)

**Symptom.** A leg compiles several packages and then a cargo build stops with

```
failed to load source for dependency `fluent-ftl-tools`
error: failed to get `fluent-ftl-tools` as a dependency of package `fish-fluent v0.0.0`
  failed to fetch into: /home/builder/.cargo/git/db/fluent-ftl-tools-6fc5099987984364
```

(run `52719197286`, fish 4.8.1, both arches).

**What it means.** A **git dependency** in the recipe's `Cargo.lock` points at a host the build
container cannot fetch from — here codeberg.org. Cargo resolves the whole workspace, so a
dev-dependency nobody builds still has to be fetched, and the failure lands in the rust step of
an otherwise unrelated package.

**The rule for fixing it.** Find the same **commit** somewhere the runner can reach, and change
only the host. Cargo verifies the revision SHA-1, so a fork/mirror that carries the identical
commit (here `github.com/danielrainer/fluent-ftl-tools`, commit `5917664c…`) is provably the
same code. Do it in `apply-recipe-overrides.sh` as a `termux_step_post_get_source` hook — the
source only exists inside the container, so the recipe tree cannot be edited from outside — and
make the hook *abort* if any reference to the old host survives (silent partial rewrite is worse
than a red build).

**Never** strip the dependency out of the manifest to make it build: that changes what compiles
and hides the problem for the next chunk.

## 80. `generate-repository: ERROR: <pkg>.deb: maintainer scripts are not allowed: postinst` (Phase 108.1)

**Symptom.** Every package builds — the log ends with `termux - build of '<last>' done` — and then
the leg dies in our own repository gate with
`mandoc_1.14.6-6_aarch64.deb: maintainer scripts are not allowed: postinst` (run `52734892816`).

**What it means.** CodeC forbids maintainer scripts (no `postinst`/`prerm`/triggers may run as
root on the owner's phone). `apply-recipe-overrides.sh` stubs
`termux_step_create_debscripts` repo-wide — but **a recipe that defines its own function wins**,
because the recipe is sourced after the step scripts. mandoc at this pin defines one
(`makewhatis -Q` plus a dpkg trigger on `share/man`).

**What to do.** Stub the function *in the recipe*, appended last so the last-definition rule
lands on the stub (`mandoc` block of `apply-recipe-overrides.sh`), and record the behavioural
cost in the part doc: `apropos`/`man -k` stay empty until someone runs `makewhatis -Q` once;
`man` itself needs no database.

**And beware the reading channel.** The failure runs before this one looked like a mandoc
*configure* failure for two dispatches. They were not: GitHub keeps about a dozen annotations
per check run and the old step spent them on pattern matches, where `@'REPLACE_STRERROR'@`
matches `ERROR`. The annotations now carry the packed tail of the log, which shows what actually
happened (here: the build had finished).

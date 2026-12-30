# pandas on the phone — the wheel route (approved, started 2026-12-24)

**Owner approval (2026-12-23):** *"Yes you do"* — build pandas right after the
105 + 106 merge, ahead of 107. The approval covers this package only.
**Merge it rode in on:** PR #126, `main` = `f008a40` (2026-12-24); post-merge
Build APK 1566 `51781581344` green, Pages `51781581380` green, package
repository `51781581431` green.

**Goal:** `pip install pandas` (or an equivalent) works on the owner's phone.
CodeC builds pandas itself; numpy already works from the official Android wheel
(`pip install numpy==2.6.0rc1` proven on the phone, 2026-12-23).

## Current correction status

- The Android linkage defect is fixed in the build workflow. Meson 1.13.1
  could emit an empty `-rpath` argument during the cross build; lld then
  consumed the following tokenizer archive as the runpath value, leaving the
  parser symbols undefined. The pinned build-tool package now suppresses only
  that empty argument, and the workflow verifies parser definitions and
  rejects archive/absolute runpaths on every build.
- Clean verification run `51803283128` passed. Artifact
  `pandas-android-wheel` ID `17854908789` contains
  `pandas-3.1.2-cp314-cp314-android_24_arm64_v8a.whl`, SHA-256
  `ccb772d259b715d9fce17cf169137496ed688cc72f8caeeaa044b42c3545c6a2`.
- PR #128 was merged into `main` at
  `e7a05b537a3ed64d36f02a613047ca88b20d3c27`; PR #129 recorded the checklist
  at `eb5912a5d178c3f41c46fe2e1b6734bde93b1973`.
- **Published (2026-12-30):** with the owner's explicit authorization,
  `website-pages.yml` was dispatched on `main` (run `52690904886`, both jobs
  green). The public PEP 503 index
  `https://pabi277.github.io/CodeC/pip/simple/pandas/index.html` now advertises
  `pandas-3.1.2-cp314-cp314-android_24_arm64_v8a.whl` with SHA-256
  `ccb772d259b715d9fce17cf169137496ed688cc72f8caeeaa044b42c3545c6a2`,
  replacing the old `2c8aa539…` wheel. No app release, tag, or email was
  created. The phone import is still unaccepted. The remaining phase 108 work
  is listed below.

## Remaining phase 108 work

- [x] Obtain the owner's explicit authorization for the normal main-only Pages
  deployment. No app release or tag was created under this approval.
- [x] Deploy and verify that the public PEP 503 index advertises the corrected
  wheel with SHA-256 `ccb772d259b715d9fce17cf169137496ed688cc72f8caeeaa044b42c3545c6a2`,
  rather than the old `2c8aa539…` wheel.
- [ ] On the owner's phone, install the corrected wheel with binary-only pip
  selection and run the pandas import plus CSV/groupby smoke test. Confirm no
  tokenizer runpath warnings or undefined `uint_state_init` symbol.
- [ ] Mark this phase 108 item complete only after the device test passes; CI
  success alone is not phone acceptance.

## Status (2026-12-24; historical record)

- **Step 1 DONE — the wheel builds green.** Run `51790749461` (artifact
  `pandas-android-wheel`, 14,755,545 bytes) on `d3ccd9f`. Eight CI rounds
  were needed: (1) build-requires numpy had no Android wheel → constraints +
  `PIP_PRE=1` in `${{ runner.temp }}/pandas-constraints.txt`; (2) xbuild
  passed, `python -m build` failed; (3) `ld.lld: undefined symbol Py*` —
  PEP 738 wants explicit libpython, but cibuildwheel's android env
  **overwrites `LDFLAGS`** so flag injection there is dead; (4–7) diagnosis
  rounds through annotation limits (~10/step cap — payload goes FIRST, `%`
  then `%0A` encoded); (8) fix: a **second meson cross file** written at run
  time by `CIBW_BEFORE_BUILD_ANDROID` (its `[built-in options]` carries
  `-L<sysconfig LIBDIR> -lpython3.14`, path known only inside the run) passed
  via `CIBW_CONFIG_SETTINGS_ANDROID`. meson's python-dependency probe alone
  resolved nothing usable — the explicit pair is what links.
- **Step 2 CODE DONE; DEPLOYMENT PENDING MERGE.** The hosting/app changes are
  committed on `arena/0d5bbd40-codec` (`d9ba4b6`). `website-pages.yml` folds
  the newest successful wheel artifact into `pip/simple/pandas/` +
  `pip/packages/` (PEP 503, sha256 in the link; the wheel never enters git);
  `ShellEnvironment.buildEnv` sets `PIP_EXTRA_INDEX_URL`, `PIP_PRE=1`, and
  `PIP_CONSTRAINT` → `CodeC/pip/constraints.txt` (`pandas==3.1.2`,
  `numpy==2.6.0rc1`). The branch Pages run `51792278307` executed locate →
  download → write index, but its upload and deploy steps were **skipped**,
  because this workflow publishes only when `github.ref == 'refs/heads/main'`.
  Thus the green branch run is not evidence that the public index exists.
  `web_docs/deploy/test_deploy.py` (14 tests) passes; no compose/verify script
  was bypassed.
- **Step 3 ATTEMPTED, NOT PASSED (owner device output, 2026-12-24).** The app
  did advertise the extra index, but pip downloaded `pandas-3.1.2.tar.gz`
  from PyPI, then failed while building the backend dependencies `ninja` and
  `cmake` (`ValueError: Could not find a make program`). The published site is
  still the old `main` site without the pip files; this attempt does **not**
  establish whether the built wheel works on the phone. After the owner
  commands a merge, the main-branch Pages run must deploy and verify the
  index, then the owner should retry:
  `pip install pandas` and `python3 -c "import pandas as pd; print(pd.__version__)"`.

## Why not the simple paths

- **PyPI has no Android wheel for pandas** (any version) or for numpy except
  `2.6.0rc1`. Plain `pip install pandas` therefore compiles from source and
  dies in cmake. Verified 2026-12-23 against the PyPI JSON API.
- **termux has no `python-pandas` recipe** at the pinned ref `1bbe6690`
  (census 2026-12-23), and a `.deb` alone would not make the *pip* command
  work — pip needs a wheel on an index.
- **Upstream will not carry Android** — `pandas-dev/pandas#63405` was closed
  unmerged (2026-05-12); the dev call leaned against maintaining it. We build
  it ourselves, as the owner asked.

## The route (decided 2026-12-24, research below)

**Build a `cp314-android_arm64_v8a` pandas wheel with `cibuildwheel` on GitHub
Actions, host it on the Pages site as a pip index, point CodeC's pip at that
index.** Three steps; step 1 is in motion.

1. **Build — `.github/workflows/pandas-android-wheel.yml`** (workflow_dispatch,
   artifact only). Research findings that make it short:
   - `cibuildwheel` 4.4.0 builds `cp314-android_arm64_v8a` and
     `cp314-android_x86_64` on a Linux x86_64 runner (docs read from the
     pypa/cibuildwheel repo, 2026-12-24). It uses the runner's preinstalled
     Android SDK via `ANDROID_HOME`, installs the NDK itself, needs `curl` and
     `java`. `ANDROID_API_LEVEL` defaults to **24** = CodeC's minSdk. The
     frontend must be `build`/`uv` (not pip) — cibuildwheel's default for
     Android handles that.
   - pandas 3.1.2 needs **no source patch**: its build requires are
     `meson-python>=0.19.0,<1` and `numpy>=2.0.0,!=2.5.0` (read from the
     sdist's `pyproject.toml`, 2026-12-24). `meson-python` gained Android
     support in PR #824 (merged 2026-03-02; present in 0.20.0 and 0.22.1,
     absent in 0.19.0 — verified by grepping the tags), so the resolver picks
     a capable 0.22.x. The old `is_platform_android` patch from #63405 is only
     used by a test conftest — not needed when tests are skipped.
   - Target numpy headers/libs: cibuildwheel's **default `xbuild-files`
     already maps numpy** (`_numpyconfig.h`, `numpyconfig.h`, `libnpymath.a`,
     `libnpyrandom.a`), so the target platform's numpy wheel (2.6.0rc1 from
     PyPI) is downloaded and overwrites the host copy during the cross build.
   - pandas' own `[tool.cibuildwheel]` sets a global `test-command`
     (`pd.test()`); env vars outrank pyproject (documented precedence:
     defaults < `[tool.cibuildwheel]` < platform section < overrides <
     `CIBW_*` < `CIBW_*_<PLATFORM>`), so `CIBW_TEST_SKIP=*` cleanly skips it.
     Round 1 ships untested-by-emulator; the phone is the test ground (the
     PR author skipped tests too — full suite needs 4 GB emulator RAM).
   - Version comes from git (versioneer): clean tag checkout `v3.1.2`, no
     tree edits, so the wheel is honestly `3.1.2`.
2. **Host (next):** put the wheel on the Pages site under a PEP 503 simple
   index (`website/pip/simple/…`, composed by `website-pages.yml`) and set
   `PIP_EXTRA_INDEX_URL` in `ShellEnvironment.buildEnv` next to the existing
   `PIP_DISABLE_PIP_VERSION_CHECK`. The index carries pandas only; PyPI stays
   the primary index for everything else.
3. **Device smoke (owner):** `pip install pandas` then
   `python3 -c "import pandas as pd; print(pd.__version__)"`.

## The numpy trap (must be solved in step 2, tested before shipping)

pandas 3.1.2 requires `numpy>=2.3.3` on Python 3.14. When the phone runs
`pip install pandas`, pip resolves numpy to **2.5.5 — which has no Android
wheel — and compiles from source, which fails**, even though 2.6.0rc1's
Android wheel exists (pip ignores pre-releases while any final version
satisfies the specifier). Candidate levers, to be decided by experiment
(`pip download --platform android_24_arm64_v8a --python-version 3.14
--implementation cp --abi cp314` against a local index in the sandbox):

- `PIP_CONSTRAINT` with a file pinning `numpy==2.6.0rc1` (surgical: only
  numpy; the pin moves to the stable release once 2.6.0 final ships an
  Android wheel — that expiry is written into TROUBLESHOOTING).
- `PIP_PRE=1` (lets pip pick the rc) — broader side effect: every install
  may consider pre-releases.
- `PIP_PREFER_BINARY=1` alone does **not** help: the pre-release filter runs
  before binary preference.

## Open risks (honest list)

- First CI run may need iterations (NDK/uv/meson quirks unknown until it runs).
- Hosting touches `website-pages.yml`'s compose/verify scripts, which have
  their own safety tests — extend them, don't bypass them.
- x86_64 wheel not built yet (arm64 only); an emulator smoke would want it.
- pandas 3.1.2 on Android is untried by anyone we know of; 2.3.x is the only
  line ever built (closed PR). If 3.1.2 misbehaves on device, fall back to
  building a 2.3.x tag — the route is version-agnostic.

#!/usr/bin/env python3
"""Tripwires replicating the static CI guardrails that other checks do not.

The "Validate CodeC overlay" step of the package-repository workflow fails
the ~104-minute build if ANY file under codec-packages/scripts contains the
literal forbidden build-flag pattern — including in comments (a Part A
repair script documented the rule with the exact literal string and failed
a dispatch after ~90 seconds; caught early, but preventable). Replicating
the scanner here keeps it honest before anything is pushed.
"""

from __future__ import annotations

import re
import unittest
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[2]
SCRIPTS_DIR = REPO_ROOT / "codec-packages" / "scripts"

# Exact ERE from .github/workflows/package-repository.yml "Validate CodeC
# overlay"; keep in sync with the workflow if it ever changes.
forbidden = re.compile(r"build-package\.sh.*-[ \t]*I|build-package\.sh.*--install")


class FailureAnnotationTest(unittest.TestCase):
    """The failure annotation is the only diagnostic this sandbox can read.

    Job logs and artifacts both resolve to a host the sandbox cannot reach, so
    `check-runs/annotations` is the channel — and GitHub keeps only a handful per
    check run. Two K2/K9 legs spent that budget on forty consecutive
    "Skip shebang fix" lines (run 52800534173) and named no error at all, which
    turns a one-line fix into a guessing game. These tests run the step's own
    shell against a synthetic log so the packing cannot silently regress.
    """

    @staticmethod
    def _script() -> str:
        import textwrap

        workflow = (REPO_ROOT / ".github" / "workflows" / "package-repository.yml").read_text()
        block = workflow.split("- name: Name the build failure")[1].split("- name: Keep the failing build log")[0]
        body = block.split("run: |", 1)[1]
        return textwrap.dedent(body)

    def _annotations(self, log: str) -> str:
        import subprocess
        import tempfile

        with tempfile.TemporaryDirectory() as tmp:
            (Path(tmp) / "build-package-repository.log").write_text(log)
            result = subprocess.run(
                ["bash", "-c", self._script()],
                cwd=tmp,
                env={"ARCH": "x86_64", "GROUP": "k2_files_text_search", "PATH": "/usr/bin:/bin"},
                capture_output=True,
                text=True,
                check=False,
            )
        return result.stdout

    def test_the_annotation_names_the_error_not_the_noise(self) -> None:
        log = "===== building perl for x86_64 =====\n"
        log += "".join(f"INFO: Skip shebang fix for './bin/tool{i}' as shebang already valid\n" for i in range(60))
        log += "ERROR: libperl.so has undefined symbols: Perl_foo\ntermux_error_exit: build of 'perl' failed\n"
        out = self._annotations(log)
        # The error is named twice: in the raw tail (where it really sits) and in
        # the filtered 'fatal:' view.
        fatal = [line for line in out.splitlines() if line.startswith("::error::fatal:")]
        self.assertTrue(fatal and "ERROR: libperl.so has undefined symbols" in fatal[0])
        self.assertIn("termux_error_exit", "\n".join(fatal))
        # Noise may appear in the raw tail — that is the point of a raw view —
        # but never in a filtered one.
        for line in out.splitlines():
            if line.startswith("::error::fatal:"):
                self.assertNotIn("Skip shebang fix", line, "noise must not spend a filtered annotation")
        self.assertLessEqual(out.count("::error::"), 6, "GitHub drops annotations past a dozen; stay well under")

    def test_a_curl_progress_table_does_not_crowd_out_the_failure(self) -> None:
        log = "===== building apr-util for aarch64 =====\n"
        log += "  % Total    % Received % Xferd  Average Speed   Time    Time     Time  Current\n"
        log += "                                 Dload  Upload   Total   Spent    Left  Speed\n"
        log += "curl: (22) The requested URL returned error: 404\n"
        out = self._annotations(log)
        self.assertIn("curl: (22) The requested URL returned error: 404", out)
        for line in out.splitlines():
            if line.startswith("::error::fatal:"):
                self.assertNotIn("Dload  Upload", line)

    def test_a_refused_preservation_says_why(self) -> None:
        """A step that answers "exit code 1" for four runs is not diagnosable.

        website-pages has failed on main and on the branch since the K8 publish
        (runs 53127845027, 53152419009) with nothing in the annotations while the
        script's reason sat in stderr. The step now folds that stderr into
        annotations before it fails.
        """
        workflow = (REPO_ROOT / ".github" / "workflows" / "website-pages.yml").read_text()
        step = workflow.split("Preserve the live signed repository", 1)[1].split("- name:", 1)[0]
        self.assertIn("preserve.err", step)
        self.assertIn("::error::preserve:", step)
        self.assertIn('exit "$rc"', step, "the step must still fail")

    def test_the_leg_annotation_carries_the_exit_status(self) -> None:
        """The one annotation that always survives must say how the leg ended.

        GitHub keeps about a dozen annotations per check run and drops the rest, and
        a silent death is exactly the case where the container's exit status is the
        only evidence (k14's ffmpeg link on aarch64, run 53244938319 — 180k log
        lines and no status in any annotation that survived).
        """
        script = (REPO_ROOT / "codec-packages" / "scripts" / "build-package-repository.sh").read_text()
        self.assertIn('> "$WORK/last-exit.txt"', script)
        workflow = (REPO_ROOT / ".github" / "workflows" / "package-repository.yml").read_text()
        leg_line = [line for line in workflow.splitlines() if "::error::leg ${ARCH}/${GROUP}" in line]
        self.assertTrue(leg_line, "the leg annotation exists")
        self.assertIn("${exit_note}", leg_line[0])
        self.assertIn("last-exit.txt", workflow)

    def test_a_refused_pool_is_not_retried(self) -> None:
        """The gate's verdict on a fully built pool costs hours to reproduce.

        k14's x86_64 leg built and installed all five roots, and the pool was then
        refused for texinfo's update-info-dir subpackage — a leg filed as a silent
        death, because the last line of its log was the post-mortem listing (run
        53174571226). A refusal is deterministic: it breaks out of the retry loop
        instead of rebuilding three hours of roots to be told the same thing.
        """
        workflow = (REPO_ROOT / ".github" / "workflows" / "package-repository.yml").read_text()
        retry = workflow.split("while (( status != 0 )) && (( attempt < 2 )); do", 1)[1].split("done", 1)[0]
        self.assertIn("generate-repository: ERROR:", retry)
        refusal = retry.split("generate-repository: ERROR:", 1)[1].split("fi", 1)[0]
        self.assertIn("break", refusal)

    def test_the_failure_annotation_reads_the_root_not_the_retry(self) -> None:
        """The leg log's tail is the last attempt's startup, not the build.

        k14's libwebp died on both arches with 325k-327k log lines and an
        annotation that showed the override stage of the last retry — the wrong
        end of the file (runs 53106266542, 53130586338, 53155358148). The script
        now keeps the last 200 lines of the failing root's own output in
        .work/repository-<arch>/build-last-root.txt, and the failure step emits it
        before anything else that could be crowded out.
        """
        script = (REPO_ROOT / "codec-packages" / "scripts" / "build-package-repository.sh").read_text()
        self.assertIn('local root_tail="$WORK/build-last-root.txt"', script)
        self.assertIn('tee >(tail -n 200 > "$root_tail")', script)
        workflow = (REPO_ROOT / ".github" / "workflows" / "package-repository.yml").read_text()
        step = workflow.split("- name: Name the build failure", 1)[1]
        self.assertIn("build-last-root.txt", step)
        self.assertLess(step.index("root tail:"), step.index("raw tail:"),
                        "the root's own last lines must come before the leg tail")

    def test_an_out_of_memory_death_halves_the_compiler_jobs(self) -> None:
        """A silent death is a memory death until the exit status says otherwise.

        The container's exit status is now the last line our script prints, so a
        137 is readable: k4's x86_64 stopped inside mc twice with no error and no
        OOM line from dmesg (run 53112560869), and k14's both arches stopped
        inside libwebp (53106266542). The retry narrows the build instead of
        repeating it at the same width, which is the only thing a killed compiler
        responds to.
        """
        workflow = (REPO_ROOT / ".github" / "workflows" / "package-repository.yml").read_text()
        retry = workflow.split("while (( status != 0 )) && (( attempt < 2 )); do", 1)[1].split("done", 1)[0]
        self.assertIn("exited 137", retry)
        self.assertIn("TERMUX_PKG_MAKE_PROCESSES=2", retry)
        script = (REPO_ROOT / "codec-packages" / "scripts" / "build-package-repository.sh").read_text()
        self.assertIn('echo "CodeC: $package for $ARCH exited $status"', script)
        self.assertIn('[[ "$status" == 137 ]]', script)

    def test_only_a_download_death_is_resumed(self) -> None:
        """`-c` after a silent death massages an empty tree.

        k15's aarch64 leg resumed twice into poppler and reported "No files in
        package." both times (run 53100578658): termux resumes from the step it
        recorded, and after a silent death that step can be the install — so the
        install is skipped and the massage finds nothing. Only the download case
        keeps `-c`; a silent death restarts the root, and the script's own resume
        marker still skips the roots that finished.
        """
        workflow = (REPO_ROOT / ".github" / "workflows" / "package-repository.yml").read_text()
        retry = workflow.split('why="a source host timed out"', 1)[1].split("done", 1)[0]
        self.assertIn("resume=continue", retry.split("elif silent_death", 1)[0])
        self.assertNotIn("resume=continue", retry.split("elif silent_death", 1)[1].split("else", 1)[0])
        self.assertIn("build_leg ${resume}", workflow)

    def test_a_download_timeout_earns_one_retry(self) -> None:
        """A source host timing out is not a recipe failure.

        K3's aarch64 leg built every root and then died because
        archive.hadrons.org timed out for libmd, and the next x86_64 attempt died
        on kerberos.org for krb5 (runs 52880434874, 52890321976); the same silence
        killed five K2 legs. Retries are conditional on that exact evidence and
        capped, so a host that is truly gone still fails the leg.
        """
        workflow = (REPO_ROOT / ".github" / "workflows" / "package-repository.yml").read_text()
        build = workflow.split("- name: Build package closure and repository")[1].split("- name: Name the build failure")[0]
        self.assertIn("Failed to download", build)
        self.assertIn("retry ${attempt}/2", build)
        self.assertIn("sleep 120", build)
        self.assertEqual(build.count("build_leg || status=$?"), 1, "the first pass")
        self.assertEqual(build.count("build_leg ${resume} || status=$?"), 1,
                         "one retry call site, resuming only when the pass died in a download")

    def test_a_retried_leg_resumes_instead_of_rebuilding(self) -> None:
        """A retry must cost minutes, not another hour.

        The workflow re-runs the leg in the same workspace after a download
        failure; the build script therefore records every root it finished and
        skips those on the next pass. Without the marker, ten built roots are
        rebuilt to reach the eleventh (that is what the first retry did).
        """
        script = (REPO_ROOT / "codec-packages" / "scripts" / "build-package-repository.sh").read_text()
        self.assertIn("built-$ARCH${GROUP:+-$GROUP}.txt", script)
        self.assertIn('grep -qxF "$package" "$BUILT_MARKER"', script)
        self.assertIn('printf \'%s\\n\' "$package" >> "$BUILT_MARKER"', script)
        # The marker lives in WORK, which is per job — never across dispatches.
        self.assertIn('BUILT_MARKER="$WORK/', script)

    def test_the_prefix_is_listed_after_every_root(self) -> None:
        """A missing .pc file must be a fact, not a theory.

        pulseaudio has found dbus-1 and glib-2.0 in our prefix on every JVM leg
        while missing sndfile.pc (runs 52865589618, 52874054609, 52923489347),
        even once libsndfile was built as a root. So the build script asks the
        container that built the root which .pc files the prefix holds, and the
        failure channel reports the last such line.
        """
        script = (REPO_ROOT / "codec-packages" / "scripts" / "build-package-repository.sh").read_text()
        self.assertIn("CODEC_PKGCONFIG", script)
        self.assertIn("/files/usr/lib/pkgconfig", script)
        workflow = (REPO_ROOT / ".github" / "workflows" / "package-repository.yml").read_text()
        self.assertIn('emit "end:"', workflow)
        self.assertIn("CODEC_PKGCONFIG", workflow)

    def test_the_listing_cannot_swallow_the_next_banner(self) -> None:
        """One missing newline cost a whole diagnosis.

        The container's `tr '\n' ' '` leaves the listing without a newline, so a
        streamed CODEC_PKGCONFIG line glued itself to the line after it — the
        banner of the package that was really building. Run 52941671786's
        aarch64 leg therefore reported "last banner: qpdf" while poppler was
        compiling pixman. The listing is captured and echoed instead.
        """
        script = (REPO_ROOT / "codec-packages" / "scripts" / "build-package-repository.sh").read_text()
        body = script.split("list_pkgconfig() {", 1)[1].split("\n}", 1)[0]
        self.assertIn("local label=\"$1\" listing", body)
        self.assertIn('listing="$(', body)
        self.assertIn('echo "CODEC_PKGCONFIG ${label}: ${listing}"', body)

    def test_a_failed_root_also_locates_the_pkgconfig_dirs(self) -> None:
        """The prefix alone did not answer it; the container has to be searched.

        Run 52947875952: after libsndfile was force-built, the prefix held 122
        .pc files — all of them abseil's, none from libopus/libvorbis/libsoxr/
        speexdsp, none sndfile — while pulseaudio's meson had found dbus-1 and
        glib-2.0 minutes earlier. So the deps' .pc files live elsewhere in the
        container, and the trap now says where, in one greppable line.
        """
        script = (REPO_ROOT / "codec-packages" / "scripts" / "build-package-repository.sh").read_text()
        self.assertIn("CODEC_PCWHERE", script)
        body = script.split("where_pc() {", 1)[1].split("\n}", 1)[0]
        self.assertIn("-type d -name pkgconfig", body)
        self.assertIn("sndfile.pc", body, "the file that started this must be named")
        self.assertIn("where_pc || true", script, "and it must run from the failure trap")

    def test_the_end_line_keeps_room_for_the_log_tail(self) -> None:
        """The listing grew until it ate the tail it was supposed to explain.

        k4's mc leaves 160 .pc names in the prefix — thousands of characters — and
        `end:` emits the listing first, so run 52945315709's x86_64 leg arrived
        with a CODEC_PKGCONFIG line and no log tail at all: the one message that
        says where the leg died had room for nothing else. Both halves are cut.
        """
        workflow = (REPO_ROOT / ".github" / "workflows" / "package-repository.yml").read_text()
        end = workflow.split('emit "end:"', 1)[1].split("\n", 1)[0]
        self.assertIn("cut -c1-900", end, "the listing must be shortened")
        self.assertIn("tail -n 18", end)
        self.assertIn("cut -c1-160", end, "and the tail lines too")

    def test_a_leg_that_stops_without_saying_anything_gets_a_resumed_retry(self) -> None:
        """Two classes of death, one retry path, and the retry must be cheap.

        Silent deaths cost the most and say the least: k4's both arches stopped
        inside mc's massage with "INFO: Skip shebang fix" as the last line, k15's
        inside libcairo's download with curl's progress header as the last line,
        and both arrived as a bare exit code. The old loop only retried when the
        log mentioned a download failure, so those legs were simply lost.

        The retry stays cheap through the script's own per-root marker, and only a
        pass that died inside a download gets termux's -c.
        """
        workflow = (REPO_ROOT / ".github" / "workflows" / "package-repository.yml").read_text()
        self.assertIn("silent_death()", workflow)
        silent = workflow.split("silent_death() {", 1)[1].split("\n          }", 1)[0]
        self.assertIn("grep -a . build-package-repository.log | tail -n 1", silent)
        self.assertIn("error|fail|cannot|not found", silent)
        retry = workflow.split("while (( status != 0 )) && (( attempt < 2 )); do", 1)[1].split("done", 1)[0]
        self.assertIn("silent_death", retry)
        # The retry path is shared, but `-c` is NOT: resuming after a silent death
        # skips the install step and massages an empty tree (k15 aarch64, run
        # 53100578658: "No files in package." for poppler, twice).
        self.assertIn("build_leg ${resume}", retry)
        self.assertIn("resume=continue", retry.split("elif silent_death", 1)[0])
        self.assertNotIn("resume=continue", retry.split("elif silent_death", 1)[1])
        script = (REPO_ROOT / "codec-packages" / "scripts" / "build-package-repository.sh").read_text()
        self.assertIn("CODEC_CONTINUE_BUILD", script)
        self.assertIn('CONTINUE_ARGS+=("-c")', script,
                      "and an empty array must not trip set -u — see the guard in the test below")

    def test_an_architecture_independent_root_satisfies_the_coverage_gate(self) -> None:
        """The first real publish was refused by our own gate, not by the chunk.

        Run 52960248001 (groups=k1_shell_core, source_run_id=52927496460,
        carry_forward=true) stopped at "root 'bash-completion' has no aarch64
        package in the merged pool" — but bash-completion is an
        architecture-independent package, so its deb is `_all` and
        generate-repository.py lists it in a binary-all index that both arches
        read. The gate now accepts the arch deb OR the _all deb, for the chunk
        roots and for the base/llvm/langs markers alike.
        """
        workflow = (REPO_ROOT / ".github" / "workflows" / "package-repository.yml").read_text()
        chunk = workflow.split("Phase 108: chunk coverage", 1)[1].split("chunk coverage: every requested group", 1)[0]
        self.assertIn('"input/debs/${root}_*_all.deb"', chunk)
        markers = workflow.split("Coverage gate: every group leg", 1)[1].split("Phase 108: chunk coverage", 1)[0]
        self.assertIn("(${arch}|all)", markers, "the same rule for nano/clang/nodejs")

    def test_a_refused_publish_says_which_gate_refused_it(self) -> None:
        """The publish chain is silent in the sandbox.

        Run 52957194966 — the first publish after the merge — failed in "Merge,
        sign, and validate repository" and arrived as nothing but "Process
        completed with exit code 1". That one step holds six gates (signing
        config, marker coverage, chunk coverage, generation, signing, validation)
        and its output is only in the job log, which this sandbox cannot read. It
        now tees to a file and the failure step turns the file into annotations.
        """
        workflow = (REPO_ROOT / ".github" / "workflows" / "package-repository.yml").read_text()
        merge = workflow.split("- name: Merge, sign, and validate repository", 1)[1].split("\n      - name:", 1)[0]
        self.assertIn("tee -a \"$RUNNER_TEMP/publish-merge.log\"", merge)
        say = workflow.split("- name: Say why the publish was refused", 1)[1].split("\n      - name:", 1)[0]
        self.assertIn("if: failure()", say, "it must only speak when the publish was refused")
        self.assertIn("::error::", say)
        self.assertIn("publish-merge.log", say)

    def test_a_silent_death_asks_the_kernel(self) -> None:
        """Legs that stop in the last stage saying nothing need a witness.

        k15's x86_64 inside termux-elf-cleaner's symbol check, k4's x86_64 inside
        the shebang-fix loop, k15's aarch64 inside pixman's install (runs
        52941671786, 52945315709, 52950173589) — every one post-mortem with 13-14
        GB free, which says nothing about the moment it died. The failure channel
        asks the kernel, and stays silent when there is nothing to say so it never
        spends an annotation slot it does not need.
        """
        workflow = (REPO_ROOT / ".github" / "workflows" / "package-repository.yml").read_text()
        self.assertIn('emit "kernel:"', workflow)
        kernel = workflow.split('emit "kernel:"', 1)[1].split("\n", 1)[0]
        self.assertIn("dmesg", kernel)
        self.assertIn("out of memory", kernel)

    def test_the_fatal_line_names_a_runner_death(self) -> None:
        """A leg can stop without saying anything: OOM kill, full disk.

        K15's aarch64 leg ended mid-install with 14 GB free at the time of the
        probe and a 'fatal:' annotation full of configure chatter, so the grep
        now also looks for the words a killed linker, an OOM kill and a full
        runner leave behind.
        """
        workflow = (REPO_ROOT / ".github" / "workflows" / "package-repository.yml").read_text()
        fatal = workflow.split('emit "fatal:"', 1)[1].split("\n", 1)[0]
        for needle in ("Killed", "out of memory", "No space left"):
            self.assertIn(needle, fatal)

    def test_a_retried_leg_starts_from_the_pin_not_a_patched_tree(self) -> None:
        """Patches apply ONCE; a retry runs in the same workspace.

        Run 53095693391: attempt 1 stopped for an unrelated reason, attempt 2 then
        died with 'recipe-overrides: failed to rewrite apt sources.list block
        (matches=0)' because that block had already been rewritten, and the leg
        failed with neither a recipe error nor a build. The tree is restored to
        its pin before patching again — tracked files only, so this workspace's
        own output survives — and the marker is written after the patches land.
        """
        script = (REPO_ROOT / "codec-packages" / "scripts" / "build-package-repository.sh").read_text()
        block = script.split('CODEC_PATCH_MARKER="$WORK/.tree-patched-once"', 1)[1].split("touch \"$CODEC_PATCH_MARKER\"", 1)[0]
        self.assertIn('git -C "$SRC" checkout -- .', block)
        self.assertIn("refusing to patch twice", block, "a failed restore must not continue")
        self.assertLess(block.index("checkout -- ."), block.index("apply-prefix.sh"),
                        "the restore has to happen before the patches")
        self.assertLess(block.index("apply-recipe-overrides.sh"), script.index("touch \"$CODEC_PATCH_MARKER\""),
                        "the marker may only be written once the patches landed")

    def test_the_prefix_is_listed_when_a_root_fails_too(self) -> None:
        """The listing after a finished root cannot explain a root that dies.

        Run 52941806397 failed inside libsndfile's own step and the annotation
        carried no CODEC_PKGCONFIG line at all, because that line is emitted
        after a root completes — which is precisely the root that did not. So the
        listing is a function, called after each root and again from an EXIT trap
        while the container still exists, labelled with the root that was being
        built.
        """
        script = (REPO_ROOT / "codec-packages" / "scripts" / "build-package-repository.sh").read_text()
        self.assertIn("list_pkgconfig() {", script)
        self.assertIn('list_pkgconfig "$package"', script, "the happy path still lists after every root")
        trap = script.split("trap 'rc=$?", 1)[1].split("\n", 1)[0]
        self.assertIn("rc != 0", trap)
        self.assertIn("(failed)", trap)
        self.assertIn("CODEC_CURRENT_ROOT", script)

    def test_the_wide_tail_keeps_the_end_of_the_log(self) -> None:
        """The wide tail must survive GitHub's 4096-character annotation limit.

        Two earlier variants were wrong in opposite directions. The first kept the
        first 120 lines of a window (120 lines of perl man pages, failure cut off,
        run 52840389396); the second kept 20 KB from the end into ONE annotation,
        which GitHub truncates at 4096 characters — every wide tail read tonight
        ended mid-line, losing the last lines that matter (run 52896401745 ended
        on a half-written python install line).
        """
        workflow = (REPO_ROOT / ".github" / "workflows" / "package-repository.yml").read_text()
        wide = workflow.split("emit_wide() {")[1].split("emit_wide \"raw tail:")[0]
        self.assertNotIn("cut -c1-20000", wide)
        # One piece, under the limit, cut from the end; the line view lives in
        # the "end:" annotation, which cannot be cut mid-row.
        self.assertIn("tail -c 3900", wide)

    def test_the_build_samples_disk_space(self) -> None:
        """A leg that dies silently looks like a full disk; sample it as it builds.

        K2 failed three times with curl's progress header as its last output and
        no error at all — the shape of a writer that stopped existing. The
        sampler turns that into a timestamp, and the banner annotation always
        carries the last sample because it is emitted first.
        """
        workflow = (REPO_ROOT / ".github" / "workflows" / "package-repository.yml").read_text()
        build = workflow.split("- name: Build package closure and repository")[1].split("- name: Name the build failure")[0]
        self.assertIn("build-disk.log", build)
        self.assertIn("sleep 30", build)
        self.assertIn("PIPESTATUS[0]", build, "the leg's own exit status must survive the tee pipeline")
        self.assertIn("disk ${disk}", workflow)

    def test_a_silent_log_still_says_something(self) -> None:
        out = self._annotations("")
        self.assertIn("failed before writing any output", out)


class PackageGroupSplitTest(unittest.TestCase):
    """The round-4 360-minute ceiling failures (dispatches 33506104710 and
    33547475854) forced the build job to fan out into group legs. The split
    introduces two seams that must never drift apart:
      1. CODEC_REPOSITORY_GROUPS (base/llvm/langs) must partition
         CODEC_REPOSITORY_PACKAGES exactly — any missed or duplicated root
         silently drops or double-builds a package;
      2. the workflow matrix group names, the per-leg artifact names, the
         publish-dev pattern download, and the publish-bootstrap-release
         download must all agree (a renamed artifact with a stale reference
         fails only at publish/bootstrap-release time — hours later).
    """

    @classmethod
    def _load_group_lists(cls) -> dict[str, list[str]]:
        text = (REPO_ROOT / "codec-packages" / "properties.codec.sh").read_text()
        lists: dict[str, list[str]] = {}
        for match in re.finditer(
            r'^(CODEC_REPOSITORY_PACKAGES|CODEC_REPOSITORY_GROUP_\w+)="([\s\S]*?)"',
            text,
            re.M,
        ):
            lists[match.group(1)] = match.group(2).split()
        return lists

    # Phase 108 adds one group per package chunk (k1_shell_core, k2_…,
    # k13_python_gui …). A chunk group is a dispatch unit, not a new catalog:
    # the three catalog groups stay exactly as Phase 20.1 left them.
    CHUNK_GROUP = re.compile(r"k\d+_[a-z0-9_]+")

    CATALOG_GROUPS = ("base", "llvm", "langs")

    # Phase 108 chunks whose packages are on the development channel, in the
    # order their builds went green. Publishing a chunk is a deliberate edit
    # here plus moving its roots into CODEC_REPOSITORY_PACKAGES: that pair is
    # what stops the website advertising a package the channel cannot install.
    PUBLISHED_CHUNKS = ("k1_shell_core",)

    def test_catalog_groups_partition_the_published_list(self) -> None:
        """`CODEC_REPOSITORY_PACKAGES` is the **published** promise (the public
        website's package table is checked for exact equality against it), so the
        three catalog groups must partition exactly that list — no more, no less."""
        lists = self._load_group_lists()
        full = set(lists["CODEC_REPOSITORY_PACKAGES"])
        groups = {
            key.removeprefix("CODEC_REPOSITORY_GROUP_").lower(): words
            for key, words in lists.items()
            if key.startswith("CODEC_REPOSITORY_GROUP_")
        }
        catalog = [pkg for name in self.CATALOG_GROUPS for pkg in groups[name]]
        # A chunk joins the published list only in the commit that publishes it
        # (PUBLISHED_CHUNKS below), and from then on its roots are part of the
        # same promise. All-or-nothing: a half-published chunk would advertise
        # roots the development channel does not carry.
        chunks = {name: words for name, words in groups.items() if name not in self.CATALOG_GROUPS}
        published_chunks = {name for name, words in chunks.items() if words and set(words) <= full}
        for name, words in chunks.items():
            if name not in published_chunks:
                self.assertEqual(
                    sorted(set(words) & full),
                    [],
                    f"chunk {name} is half published — move all of its roots into CODEC_REPOSITORY_PACKAGES or none",
                )
        union = catalog + [pkg for name in sorted(published_chunks) for pkg in chunks[name]]
        self.assertEqual(sorted(union), sorted(full), "catalog + published chunks != published list")
        self.assertEqual(len(union), len(set(union)), "a package appears in two groups")
        self.assertEqual(
            tuple(sorted(published_chunks)),
            self.PUBLISHED_CHUNKS,
            "the set of published chunks changed — publish a chunk by editing PUBLISHED_CHUNKS and the list together",
        )
        # The long pole gets its own leg — the whole point of the split.
        self.assertEqual(groups["llvm"], ["libllvm"])

    def test_chunk_groups_are_separate_until_they_publish(self) -> None:
        """Phase 108: a chunk group holds its roots until the commit that publishes
        the chunk moves them into the published list. Chunk groups therefore must be
        named `k<N>_<slug>`, must not overlap each other or the catalog, and must
        never be empty (an empty leg would build nothing and look green)."""
        lists = self._load_group_lists()
        groups = {
            key.removeprefix("CODEC_REPOSITORY_GROUP_").lower(): words
            for key, words in lists.items()
            if key.startswith("CODEC_REPOSITORY_GROUP_")
        }
        published = set(lists["CODEC_REPOSITORY_PACKAGES"])
        chunks = {name: words for name, words in groups.items() if name not in self.CATALOG_GROUPS}
        chunk_roots = [pkg for words in chunks.values() for pkg in words]
        self.assertEqual(len(chunk_roots), len(set(chunk_roots)), "a package appears in two chunk groups")
        for name, words in chunks.items():
            if name in self.PUBLISHED_CHUNKS:
                self.assertLessEqual(
                    set(words), published, f"published chunk {name} lost a root from the published list"
                )
            else:
                self.assertEqual(set(words) & published, set(), f"chunk {name} root is already published")
        for name, words in chunks.items():
            self.assertRegex(name, self.CHUNK_GROUP, f"unexpected group name: {name}")
            self.assertTrue(words, f"group {name} is empty")
        # K1 is the chunk this session implemented; its roots are its group's, exactly.
        self.assertEqual(
            chunks["k1_shell_core"],
            "zsh fish bash-completion starship util-linux findutils procps inetutils mandoc bc "
            "dialog dos2unix which time".split(),
        )
        # K16 is the owner's addition pass (2026-12-30): eight tools the census
        # left out plus three root promotions of packages already shipped as
        # dependencies. Pinned exactly so a later edit cannot quietly change
        # what the owner asked for.
        # The split is pinned too: the light half proves the three promotions and
        # the three small tools inside a normal leg, while the heavy half carries
        # the closures that would otherwise decide the chunk's duration.
        self.assertEqual(
            chunks["k16_additions"],
            "libcurl openssl libsqlite nnn screen lua-language-server".split(),
        )
        self.assertEqual(
            chunks["k16_heavy"],
            "imagemagick fastfetch pandoc zig".split(),
        )

    def test_the_whole_census_is_registered(self) -> None:
        """Phase 108's plan is 136 roots across 16 chunk groups (the census).

        Every chunk now has a dispatchable group, so the program can be run as
        one pool instead of one chunk at a time — which means the count is the
        thing to pin: a root lost while registering a chunk would silently
        shrink the program, and a root added twice would break the publish
        coverage gate at the worst possible moment.
        """
        chunks = {name: words for name, words in self._load_group_lists().items()
                  if name.startswith("CODEC_REPOSITORY_GROUP_")
                  and self.CHUNK_GROUP.fullmatch(name.removeprefix("CODEC_REPOSITORY_GROUP_").lower())}
        roots = [root for words in chunks.values() for root in words]
        # 140, not 136: libandroid-posix-semaphore, libandroid-utimes, aosp-libs
        # and libsndfile are infrastructure roots. The first three exist because
        # shellcheck's rts links stubs our fresh prefix lacks (runs 52853390474,
        # 52874054609); libsndfile exists because pulseaudio's DEPENDS names it
        # while termux's closure builder skips the library itself and builds only
        # its dependencies (runs 52865589618, 52874054609, 52913312998). None is
        # part of the census' 136 user-facing roots.
        self.assertEqual(len(roots), 140, f"census is 136 roots + 4 infrastructure roots, groups hold {len(roots)}")
        self.assertEqual(len(set(roots)), 140, "a root is registered in two chunks")
        # 16 census chunks dispatched as 23 groups: K16 splits into additions and
        # heavy (recipe evidence), K2 splits into archives and text/search after
        # five identical red legs that carried three toolchains at once, and K13
        # splits three ways — toolkit, desktop servers, and xorg-server alone —
        # because every wider grouping was cancelled at the six-hour ceiling
        # (aarch64 fit in 5h34m; x86_64 did not: runs 53106266542, 53145682810).
        self.assertEqual(len(chunks), 23, f"16 chunks as 23 dispatch groups, found {len(chunks)}")

    def test_dependencies_are_built_here_not_downloaded(self) -> None:
        """-F, never -f: a downloaded dependency lands at the wrong prefix.

        build-package.sh downloads dependency debs from the upstream repository
        when it can, and those debs are built for com.termux. Extracted into a
        com.codeci.ide build they sit at a path nothing looks at, which is how
        pulseaudio ended up unable to find sndfile although libsndfile leads its
        TERMUX_PKG_DEPENDS (runs 52865589618, 52874054609, 52775290006).
        """
        script = (REPO_ROOT / "codec-packages" / "scripts" / "build-package-repository.sh").read_text()
        # -C stays adjacent to -F on the command line; the resume flag (-c) is a
        # retry-only extra and sits in its own, empty-by-default array.
        self.assertIn('build-package.sh -a "$ARCH" -F -C ${CONTINUE_ARGS[@]+"${CONTINUE_ARGS[@]}"} "$package"', script)
        self.assertNotIn('build-package.sh -a "$ARCH" -f "$package"', script)
        self.assertNotIn('build-package.sh -a "$ARCH" -F "$package"', script,
                         "-F without -C fills the runner on a wide closure")
        self.assertIn("com.termux prefix", script, "the reason has to travel with the flag")

    def test_incremental_publish_is_wired_and_opt_in(self) -> None:
        """Carry-forward exists so a chunk can be published on its own.

        Publishing regenerates the whole repository from one pool, so without
        this every publish had to rebuild base/llvm/langs. Three things have to
        stay true for it to be safe: the input must default to off (a dispatch
        that forgets it must not silently publish a one-chunk repository), the
        step must call the hash-checking script rather than ad-hoc curl, and
        the pool it seeds must be the same directory the merge step reads.
        """
        workflow = (REPO_ROOT / ".github" / "workflows" / "package-repository.yml").read_text()
        self.assertIn("      carry_forward:\n", workflow)
        self.assertIn("default: false", workflow.split("carry_forward:")[1].split("max_parallel:")[0])
        self.assertIn("if: ${{ inputs.carry_forward == true }}", workflow)
        self.assertIn("codec-packages/scripts/carry-forward-pool.py", workflow)
        carry_step = workflow.split("Carry the published pool forward")[1].split("- name:")[0]
        self.assertIn("--output input/debs", carry_step, "carry-forward must seed the pool the merge step reads")
        base_step = workflow.split("id: base")[1].split("- name:")[0]
        self.assertIn("CODEC_PACKAGE_REPOSITORY_URL", base_step, "the channel URL must come from properties.codec.sh")
        self.assertIn("steps.base.outputs.url", carry_step,
                      "one step resolves the channel URL; the carry-forward must read it, not restate it")

    def test_the_carry_forward_dry_run_can_run_from_any_branch(self) -> None:
        """Publishing is main-only; exercising the fetch must not be.

        The publish job deploys through the `github-pages` environment, whose
        branch policy allows main only — dispatching it from an arena/* branch
        fails before a single step runs (run 52798247655). So the carry-forward
        fetch has its own job without an environment: it can prove the channel
        is readable and hash-verifiable from the branch that built the chunk,
        instead of discovering a broken fetch after a merge.
        """
        workflow = (REPO_ROOT / ".github" / "workflows" / "package-repository.yml").read_text()
        self.assertIn("  carry-check:\n", workflow)
        job = workflow.split("  carry-check:\n")[1].split("\n  publish-dev:\n")[0]
        self.assertNotIn("environment:", job, "the dry run must not sit behind the github-pages environment")
        self.assertIn("carry-forward-pool.py", job)
        self.assertIn("--output carry-dry-run", job)
        self.assertIn("      carry_check:\n", workflow)
        self.assertIn("inputs.carry_check == true", job)
        # ...and a dry run must not start a build: with publish false the build
        # job would otherwise fire and take hours to answer a one-minute question.
        build = workflow.split("\n  build:\n")[1].split("\n  carry-check:\n")[0]
        self.assertIn("inputs.carry_check != true", build)

    def test_a_many_group_dispatch_can_be_throttled(self) -> None:
        """A dispatch that carries a lot of chunks at once needs bounded legs.

        With every leg at once the artifact queue grows to gigabytes and a red
        leg disappears between its green neighbours; max_parallel turns that
        into readable waves inside the same run, which keeps the single pool
        that publishing needs.
        """
        workflow = (REPO_ROOT / ".github" / "workflows" / "package-repository.yml").read_text()
        self.assertIn("      max_parallel:\n", workflow)
        self.assertIn('default: "0"', workflow.split("max_parallel:")[1].split("push:")[0])
        build = workflow.split("\n  build:\n")[1].split("\n  publish-dev:\n")[0]
        self.assertIn("max-parallel: ${{ fromJSON(inputs.max_parallel || '0') || 250 }}", build)
        self.assertIn("fail-fast: false", build)

    def test_workflow_split_references_are_consistent(self) -> None:
        wf = (REPO_ROOT / ".github" / "workflows" / "package-repository.yml").read_text()
        # Matrix is fed by the plan job (the groups dispatch input filters
        # which legs rebuild); the known set must still be exactly the three
        # group names from properties.codec.sh.
        self.assertIn("group: ${{ fromJSON(needs.plan.outputs.groups) }}", wf)
        self.assertIn('default: "base,llvm,langs"', wf)
        # Phase 108: the dispatchable names are read from properties.codec.sh
        # instead of a hardcoded case list, so a chunk group appears the moment
        # it is written there (and a typo still fails in seconds).
        self.assertIn("compgen -v CODEC_REPOSITORY_GROUP_", wf)
        self.assertIn("source codec-packages/properties.codec.sh", wf)
        self.assertIn("unknown package group", wf)
        self.assertNotIn("base|llvm|langs)", wf)
        # Per-leg artifact names are group-suffixed.
        self.assertIn("codec-repository-${{ matrix.arch }}-${{ matrix.group }}", wf)
        # The time-heavy bootstrap steps run only in the base leg.
        self.assertRegex(
            wf,
            r"name: Build Phase 3 package-manager bootstrap\n\s+if: \$\{\{ matrix\.group == 'base' \}\}",
        )
        self.assertRegex(
            wf,
            r"name: Validate Phase 3 bootstrap archive\n\s+if: \$\{\{ matrix\.group == 'base' \}\}",
        )
        # publish-dev pattern-merges every leg's artifact per arch.
        self.assertIn("pattern: codec-repository-aarch64-*", wf)
        self.assertIn("pattern: codec-repository-x86_64-*", wf)
        self.assertIn("merge-multiple: true", wf)
        # Salvage wiring: green legs from a partial-failure run merge via
        # reuse_run_id — but ONLY the complement legs (a leg being rebuilt
        # must never be shadowed by its stale same-named artifact from the
        # reused run; the round-4 llvm/lua54 fixes share the version).
        self.assertIn("reuse_run_id:", wf)
        self.assertIn("reuse_names", wf)
        self.assertIn('gh run download "${{ inputs.reuse_run_id }}"', wf)
        self.assertIn("no complement legs to salvage", wf)
        # it conflicts with source_run_id and is gated by the per-arch
        # marker check before signing.
        self.assertIn("mutually exclusive", wf)
        self.assertIn("nano clang nodejs", wf)
        self.assertIn("missing marker package", wf)
        # Chunk publish coverage (Phase 108): every root of every requested
        # group must be in the merged pool before signing, and a salvaged leg
        # that is missing from the reused run is named instead of ignored.
        self.assertIn("chunk coverage", wf)
        self.assertIn("compgen -G \"input/debs/${root}_*_${arch}.deb\"", wf)
        self.assertIn("has no artifact", wf)
        # The old exact-name artifacts must be gone from this workflow.
        self.assertNotIn("name: codec-repository-aarch64\n", wf)
        self.assertNotIn("name: codec-repository-x86_64\n", wf)

    def test_bootstrap_release_consumes_base_leg_artifacts(self) -> None:
        wf = (REPO_ROOT / ".github" / "workflows" / "publish-bootstrap-release.yml").read_text()
        self.assertIn("name: codec-repository-aarch64-base\n", wf)
        self.assertIn("name: codec-repository-x86_64-base\n", wf)
        self.assertNotIn("name: codec-repository-aarch64\n", wf)
        self.assertNotIn("name: codec-repository-x86_64\n", wf)

    def test_build_script_resolves_each_group_exactly(self) -> None:
        """Dry-run the real script per group: the resolved root list must be
        exactly the group variable's content (resolution lives in the script,
        so test the script, not a copy of the mapping)."""
        import subprocess

        lists = self._load_group_lists()
        groups = sorted(
            key.removeprefix("CODEC_REPOSITORY_GROUP_").lower()
            for key in lists
            if key.startswith("CODEC_REPOSITORY_GROUP_")
        )
        script = REPO_ROOT / "codec-packages" / "scripts" / "build-package-repository.sh"
        for group in groups:
            proc = subprocess.run(
                ["bash", str(script), "aarch64", group],
                env={"CODEC_REPO_DRY_RUN": "1", "PATH": "/usr/bin:/bin"},
                capture_output=True,
                text=True,
            )
            self.assertEqual(proc.returncode, 0, proc.stderr)
            resolved = [
                line.strip()
                for line in proc.stdout.splitlines()
                if line.startswith("  ")
            ]
            expected = lists[f"CODEC_REPOSITORY_GROUP_{group.upper()}"]
            self.assertEqual(expected, resolved, f"group {group} resolution drifted")

    def test_build_script_rejects_unknown_group(self) -> None:
        import subprocess

        script = REPO_ROOT / "codec-packages" / "scripts" / "build-package-repository.sh"
        proc = subprocess.run(
            ["bash", str(script), "aarch64", "nonsense"],
            env={"CODEC_REPO_DRY_RUN": "1", "PATH": "/usr/bin:/bin"},
            capture_output=True,
            text=True,
        )
        self.assertNotEqual(proc.returncode, 0)
        self.assertIn("unknown package group", proc.stderr)


class FailureChannelTest(unittest.TestCase):
    """The only channel this sandbox can read back is check-runs annotations.

    Job logs and artifacts both resolve to a host the sandbox cannot reach, and
    GitHub silently drops all but a dozen annotations per check run. So the
    failure step must spend its annotations on the *tail* of the log — packed,
    several lines per message — and every package must announce itself first.
    """

    def test_failure_step_packs_the_log_tail(self) -> None:
        workflow = (
            REPO_ROOT / ".github" / "workflows" / "package-repository.yml"
        ).read_text()
        step = workflow[workflow.index("Name the build failure"):]
        self.assertIn("pack()", step)
        # %0A packing keeps a dozen annotations' worth of log reachable.
        self.assertIn("%0A", step)
        # Noise is filtered before anything is packed: a perl leg once spent all
        # forty-five tail lines on 'Skip shebang fix' and named no error at all.
        self.assertIn("noise=", step)
        self.assertIn("grep -avE", step)
        # Order matters because the cap is applied in emission order: the banner
        # says which package died, the raw tail says what it last printed (an
        # error can sit between curl progress lines, so it comes before any
        # filter), then the filtered fatal/tail/context views.
        order = ["disk ${disk}", "last banner:", 'emit_wide "raw tail:"', 'emit "sources:"', 'emit "built:"', 'emit "end:"', 'emit "fatal:"']
        positions = [step.index(marker) for marker in order]
        self.assertEqual(positions, sorted(positions), f"emission order must be {order}")

    def test_every_package_announces_itself(self) -> None:
        script = (
            REPO_ROOT / "codec-packages" / "scripts" / "build-package-repository.sh"
        ).read_text()
        self.assertIn('echo "===== building $package for $ARCH ====="', script)
        workflow = (
            REPO_ROOT / ".github" / "workflows" / "package-repository.yml"
        ).read_text()
        # The failure step greps the same banner the script prints.
        self.assertIn("^===== building ", workflow)


class PinnedBuilderImageTest(unittest.TestCase):
    """The builder image is part of the pin (Phase 108.1 fix, run 52711072348).

    `ghcr.io/termux/package-builder` is a rolling tag; it stopped shipping the
    NDK the pinned scripts insist on ("NDK (/home/builder/lib/android-ndk-r29)
    not pointing at a directory!") and both legs of the first K1 dispatch died
    before compiling anything. The build script must build the image from the
    pinned tree's Dockerfile, and must keep the escape hatch documented.
    """

    def test_build_script_builds_the_pinned_builder_image(self) -> None:
        script = (
            REPO_ROOT / "codec-packages" / "scripts" / "build-package-repository.sh"
        ).read_text()
        self.assertIn("CODEC_BUILD_BUILDER_IMAGE", script)
        self.assertIn("docker build --tag \"$builder_image\" \"$SRC/scripts\"", script)
        self.assertIn('export TERMUX_BUILDER_IMAGE_NAME="$builder_image"', script)
        # The image tag derives from the pinned ref, so a pin bump rebuilds it.
        self.assertIn("codec-package-builder:${TERMUX_PACKAGES_REF:0:12}", script)
        # And it happens only for docker builds, before any package is built.
        self.assertLess(script.index("docker build --tag"), script.index("build_one \"$package\""))


class NoForbiddenBuildFlagTest(unittest.TestCase):
    def test_no_forbidden_build_flag_literals_in_scripts(self) -> None:
        offenders = []
        for path in sorted(SCRIPTS_DIR.rglob("*")):
            if not path.is_file() or path.suffix == ".md" or path.name == "LICENSE":
                continue
            try:
                text = path.read_text(errors="replace")
            except OSError:
                continue
            for lineno, line in enumerate(text.splitlines(), 1):
                if forbidden.search(line):
                    offenders.append(f"{path.relative_to(SCRIPTS_DIR)}:{lineno}: {line.strip()}")
        self.assertEqual(offenders, [], "\n".join(offenders))


if __name__ == "__main__":
    unittest.main()

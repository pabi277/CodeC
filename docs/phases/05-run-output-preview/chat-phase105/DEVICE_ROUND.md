# Phases 105 + 106 — device round (owner)

> **Section 1 (105), rows 1–16: ✅ passed** (owner, 2026-12-23: *"105 all pass"*).
> **Section 2 (106), rows 17–29: ✅ passed** (owner; build 1561 was the one asked for:
> *"I tryed all worked but ison and css i don't understand"*). CSS and JSON are
> the known exception of row 28 — **fixed, and rows 30–32 passed** (owner, 2026-12-24: *"Yes it worked"*, build
> 1563). With the results came a `pip install pandas` that fails: not a row here, answered in
> [TROUBLESHOOTING §70](../../../guides/TROUBLESHOOTING.md).

**Build:** GitHub → Actions → newest green *Build APK* run on `arena/0d5bbd40-codec` →
Artifacts → `CodeC-IDE-release`: the owner's phone has the release version, and `CodeC-IDE-debug` cannot be
installed over it ([TROUBLESHOOTING §71](../../../guides/TROUBLESHOOTING.md)). Do not uninstall CodeC.

## 1. Editor and terminal (Phase 105)

Make a project with this `bug.py`:

```python
print("start")
x = 1
print(y)
```

| # | Do | Expect |
|---|---|---|
| 1 | Run `bug.py` in the editor. In the output, tap the line `File "…/bug.py", line 3`. | The editor shows `bug.py` with the cursor on line 3. |
| 2 | In the Terminal, in the project folder: `python3 bug.py`. Tap the same line there. | The editor opens on line 3. |
| 3 | Make a `bug.c` with a missing `;` and compile it: `cc bug.c`, and `clang bug.c` if you have it. Tap the error. | The editor opens `bug.c` on that line. |
| 4 | `grep -nH print bug.py`, then tap the second result. | The editor opens on line 3. |
| 5 | `echo 'gone.py:3: error: x'`, then tap that line. | Nothing opens. No crash, no empty editor. |
| 6 | Run `bug.py`, delete its last two lines, then tap the old error. | The cursor goes to the last line. |
| 7 | In the Terminal type `ls -l ` (with the space). In the editor: ⋮ → **Send path to terminal**. | The Terminal shows your text with the full path after it. Nothing runs until you press Enter; then `ls` lists the file. |
| 8 | The same with a file that has a space in its name. | It still lists the file. |
| 9 | Write `echo hello` in a file, select it, ⋮ → **Run selection in terminal**. | The Terminal prints `hello`. |
| 10 | Open ⋮ with nothing selected. | **Run selection in terminal** is grey. |
| 11 | Open a project, then open a new terminal tab. `pwd`. | The project's folder. |
| 12 | With a program running in a tab, open another project. | Nothing is typed into that tab. |
| 13 | `for i in $(seq 60); do echo "see https://example.com/$i."; done`, then ⋮ → **Select URL**. | All 60 links, without the closing dot, also those scrolled off the screen. |
| 14 | **Copy** one and paste it. **Open** one. | Exactly that link. The browser opens it. |
| 15 | Select one word, *More* → **Share selected text**. | Only that word is shared. |
| 16 | ⋮ → **Share transcript**. | Everything is shared. |

## 2. Packages (Phase 106)

| # | Do | Expect |
|---|---|---|
| 17 | Open Packages with internet. | No Binutils, CMake, GDB, GitHub CLI or Vim. New: PHP, Ruby, Perl, SQLite and others. No note about an old list. |
| 18 | Look at packages you had before this build. | *Installed, not checked yet*, without ✓. |
| 19 | Tap refresh at the top. | They are checked one after the other, and get their ✓. |
| 20 | Install **Node.js** (uninstall it first if you have it). | *Installing nodejs (1 of 2)*, then *npm (2 of 2)*, then the check. ✓ only at the end. |
| 21 | In the Terminal: `echo 'exit 1' > $PREFIX/bin/npm`. In Packages, tap refresh. | Node.js says **NOT VERIFIED** and names `npm`, not `nodejs`. |
| 22 | Tap **RETRY** on that card. | Only `npm` is installed again; then ✓. |
| 23 | `pkg uninstall -y npm`, then look at the Node.js card. | **INCOMPLETE**, `npm` is missing. INSTALL adds only `npm`. |
| 24 | Install **tree**, then **REINSTALL**, then **UNINSTALL**. | Each does what it says; at the end the card offers INSTALL again. |
| 25 | Expand **GNU Bash**. | No UNINSTALL. |
| 26 | Start an install, go to another screen, come back. | The card still knows where the install is. |
| 27 | Airplane mode, close CodeC fully, open Packages. | The same cards with a note: the list is from a date and may be out of date. |
| 28 | Install cards you do not have yet, as many as you like. | Each one installs and ends with ✓. **Then:** the CSS and JSON language servers ended NOT VERIFIED — fixed, rows 30–32 passed (2026-12-24). |
| 29 | The Git panel's own install button, if Git is not installed. | Works as before. |

### CSS and JSON helpers, after the fix ✅ passed (owner, 2026-12-24: *"Yes it worked"*, build 1563)

Ran on build 1563 with internet.

| # | Do | Expect |
|---|---|---|
| 30 | In Packages, tap **RETRY** on *IntelliSense: CSS*. | It ends with ✓. *IntelliSense: JSON* and *HTML* are checked by themselves and get ✓ too. |
| 31 | Open a `.css` file, type `a { mar` | Suggestions such as `margin`. |
| 32 | **UNINSTALL** on one of the three, then **INSTALL**. | All three go, then all three come back with ✓. |

*"Removing a package from the manifest removes its card"* cannot be tried on a phone without a publish.
Row 17 shows it for the five packages that are not published; the rule itself is a host test
(`ManifestCatalogTest`).

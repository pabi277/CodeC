# Phases 103 + 104 — device round (owner)

> **Accepted (owner, 2026-12-23, build 1546):** *"I check in device and its working no problem are settled"*.
> Rows 22–24 were the retest he was given with that build.
>
> **Reported row by row (build 1541):** ✅ long-press ×5 (1), handle drag (4), Copy and paste (6),
> long command wraps (13), `less` swipe (15), ZIP import (21). ❌ "Open with" on a PagePulse report
> ZIP crashed (#123), fixed in build 1546. The other rows were not reported one by one; the general
> acceptance above is the record for them. If one misbehaves later, name its row number.

**Build:** GitHub → Actions → newest green *Build APK* run on `main` →
Artifacts → `CodeC-IDE-debug`.

## 1. Select and copy

| # | Do | Expect |
|---|---|---|
| 1 | Long-press a word in the output. Do it five times on different words. | Every time: the word is highlighted, two handles appear, and the bar *Copy · Select all · Paste · More · ✕* appears. |
| 2 | Long-press a word and slide without lifting. | The highlight follows your finger. The bar appears when you lift. |
| 3 | Double-tap a word. | The word is selected. |
| 4 | Drag a handle, also past the other handle. | The end follows your finger and the bar comes back after the lift. |
| 5 | Drag a handle to the top edge and hold it there, with a long history. | The terminal scrolls and the selection grows. |
| 6 | Tap **Copy**, then paste somewhere. | Exactly the highlighted text; a line that wrapped on screen is one line. |
| 7 | Select, then tap the terminal once. Select again, then tap **✕**. | The selection goes away both times; the next long-press works. |
| 8 | Change Settings → Terminal theme and select again (four themes). | The highlight is clearly visible on all four. |
| 9 | With nothing selected, look at the copy icon in the top bar. | It is greyed out. It never copies the whole terminal. |

## 2. Scroll

| # | Do | Expect |
|---|---|---|
| 10 | Force-stop the app and open the terminal. | No empty band above the first line. |
| 11 | Flick up with a long output, then touch the screen while it moves. | It glides and stops at your touch. The keyboard does not open from that touch. |
| 12 | Pinch to zoom with a very long history (`seq 3000`), then scroll up a little. | The last numbers are still there, in order. |

## 3. Shell

| # | Do | Expect |
|---|---|---|
| 13 | Type a command longer than the screen is wide. | It wraps to the next row and does not overwrite itself. |
| 14 | On a fresh install, before the Linux tools are set up, open the terminal. | The prompt is `codec $`, with no `\[\]` in front. |
| 15 | `less` on a long file, then swipe. | It scrolls. `q` quits. |
| 16 | `cd` into a project folder, then open a new tab. `pwd`. | The new tab is in the same folder. |
| 17 | `exit`, then press Enter. | It says the session ended; Enter starts a new one. |
| 18 | Press Ctrl-S, then type. | Typing still works. |
| 19 | Top bar ⋮ → **Keep screen on**; start `sleep 100`, then ⋮ → **Kill process**. | The screen stays on; the session ends. |

## 4. Shared ZIP

| # | Do | Expect |
|---|---|---|
| 20 | From a file manager, open an **empty** ZIP with CodeC. | A message says it could not be imported. The app stays open and no empty project appears. |
| 21 | Open a normal ZIP of code with CodeC. | It opens as a project on its first code file. |

## 5. Large and non-text files (the #123 fix)

| # | Do | Expect |
|---|---|---|
| 22 | Close CodeC fully. Open the PagePulse report ZIP with CodeC. | CodeC opens straight in that project, on `report.html`. No crash. |
| 23 | Change a word in the page text, then Run. | The page opens complete, with its pictures and your change. Long image data shows as a short `«CodeC_hidden…»` marker in the editor. |
| 24 | With CodeC open on another project, open any other ZIP with CodeC. | It switches straight to the new project. |

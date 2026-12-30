# Phase 107 — GUI display: device round

**Status:** rows empty; nothing pre-ticked. **Build:** the CI run's debug APK from this branch.
**Owner decision (2026-12-30):** *"I will complete the phase 108 then test, this way the phases
stay correctly"* — **all twelve rows run after 108·K13**, in one sitting, with the K13 packages
installed; no row is attempted before that. Two groups, honestly split:

- **D1–D6 (viewer rows)** need only a *developer-supplied RFB server* reachable on the phone's
  loopback — no Phase 108 package. Any desktop VNC server with security type **None** works:
  `Xvnc :7 -localhost -nolisten tcp -securitytypes None -geometry 720x1333` (TigerVNC) or
  `vncserver :7 -SecurityTypes None`, then `adb reverse tcp:5907 tcp:5907` so the phone's
  `127.0.0.1:5907` reaches it. Open the display from the editor with a tiny script that
  reaches the GUI offer (needs `_tkinter` + `Xvnc` on the phone — not yet published), **or**
  for these rows alone use the developer entry: a one-line debug route is not provided, so
  run rows D1–D6 **when K13 lands** together with D7–D9, or on a developer build that starts
  `GuiRunViewModel` against the forwarded port. Until then they are **deferred rows**, like K13's.
- **D7–D12 (GUI rows)** need the 108·K13 packages (`xvnc`, `python-tkinter`). They are the
  phase's real acceptance and are executed in K13.

| # | Row | Expected | Result |
|---|---|---|---|
| D1 | Open the display with a server up | Status pill reads `WxH · N×`; the server's screen appears within a second | ☐ |
| D2 | Tap a button-sized target near each corner and the centre | The remote control under the finger is the one that fires, at every corner and at the centre | ☐ |
| D3 | Drag across the window and out past an edge | The remote pointer follows; leaving the window keeps it on the edge; releasing releases the button | ☐ |
| D4 | Rotate the phone while the display is open | The framebuffer re-fits (letterbox moves), the picture redraws completely, and D2 still lands | ☐ |
| D5 | Toggle the keyboard button, type `hello`, then a Bengali letter, then Backspace ×2 | Every character reaches the remote text widget once; Backspace deletes two; nothing doubles while a keyboard word is composing | ☐ |
| D6 | Toggle "sharp scaling" on a 2×-capable screen | Pixels turn crisp at 2× with bars; the pill shows `2×`; taps still land | ☐ |
| D7 | K13: RUN ▶ on `import tkinter; tkinter.Button(text="hi").pack(); tkinter.mainloop()` | The offer appears ("Run with GUI?"); **Run with GUI** opens the display and the button is visible and clickable | ☐ |
| D8 | K13: press Stop, then Back, then re-open the app | The script ends, the notification goes, and `ps` in the terminal shows no `Xvnc` left | ☐ |
| D9 | K13: kill `Xvnc` from the terminal while the GUI runs | Within a second the display says the server ended and the script is gone | ☐ |
| D10 | K13: RUN ▶ on the same file again | No second offer — the first answer is remembered; "Run without GUI" runs it headless | ☐ |
| D11 | K13: turtle demo (`python -m turtledemo`) or IDLE | The window opens; a turtle drawing or the IDLE shell is usable with the keyboard | ☐ |
| D12 | K13: close the Tk window from inside the app (the window's ✕) | The script exits, the display shows "Program finished (exit 0)", the server is reaped | ☐ |

**Rule:** never claim a row without the owner's transcript (`rule.md` §5).

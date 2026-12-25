# CodeC Phase 105.3 — Select URL + share

> **Status:** 🚧 IMPLEMENTED on `arena/0d5bbd40-codec` (2026-12-23), **device pass required**, not merged · **Cost:** `[client-only]` · **Effort:** S–M
> **Owner row (verbatim):** "a powerful terminal directly connected with editor just like i want"

## First move: evidence, not code

- The 103.1 floating toolbar (Copy / Select all / Paste / More / ✕) is on `main`; the long-press
  menu above it is the natural home for Select-URL. Grep: no URL extraction from the terminal
  buffer exists yet.
- Sharing primitives already exist for files (`IncomingImportBridge`, file-share intents);
  transcript sharing reuses the same intent path.

## Design

Pure URL policy over the buffer: scan visible buffer + scrollback for `http(s)://` spans,
dedupe in first-seen order, truncate display with the full URL kept for Copy/Open. The dialog
lists every URL; each row offers Open (browser intent) and Copy. Share actions: **Share
transcript** (full scrollback, plain text) and **Share selected text** (103.1 selection or
nothing — the transcript fallback stays deleted). All policy host-tested; Compose wiring is a
dialog + two menu entries.

## The Android edge

Browser intent uses the existing share/open plumbing; no new permission. URLs are never fetched
by the app (display + copy only).

## Exit condition

Device rows: a long `cat` of a page's links shows them all in Select-URL; Copy puts the exact
URL on the clipboard; Share selected text sends only the selection.

## Tests (plan)

- `UrlScanTest` (new): URLs with query strings, trailing punctuation, duplicates, no-URL buffer,
  scrollback growth.
- `SelectUrlWiringTest` (new, source pin): dialog reads from the buffer policy, not a regex
  duplicated in the UI.
- Existing 103 suites stay green untouched.

## Deferred / rejected with reasons

- **In-app URL preview** — rejected: WebPreviewScreen already covers preview; Select-URL is a
  picker, not a browser.

## As built (2026-12-23)

- `UrlScan` lists the links of the whole transcript once, in the order they first appeared, without
  repeats and without closing punctuation. A link that wrapped on screen is one link.
- **Select URL** is in the terminal's ⋮ menu and in the selection's *More* menu. Rows are shortened to 90
  characters for reading; Copy and Open always use the whole link.
- **Share selected text** sends only the selection. **Share transcript** is its own entry, so the two
  cannot be confused.

---
name: demonstrate-issues
description: 'Capture FMIS bug demos the user drives and narrates, before filing issues. Use for "demonstrate some bugs", "let me demonstrate the issue", "show you issues before filing them", /demonstrate-issues. Never fixes; ends at filing issues.'
allowed-tools: Read, Glob, Grep, Bash, PowerShell, mcp__claude-in-chrome__tabs_context_mcp,
  mcp__claude-in-chrome__tabs_create_mcp, mcp__claude-in-chrome__tabs_close_mcp,
  mcp__claude-in-chrome__navigate, mcp__claude-in-chrome__computer,
  mcp__claude-in-chrome__read_page, mcp__claude-in-chrome__find,
  mcp__claude-in-chrome__form_input, mcp__claude-in-chrome__get_page_text,
  mcp__claude-in-chrome__read_console_messages,
  mcp__claude-in-chrome__read_network_requests, mcp__claude-in-chrome__resize_window,
  mcp__playwright__browser_navigate, mcp__playwright__browser_snapshot,
  mcp__playwright__browser_take_screenshot, mcp__playwright__browser_click,
  mcp__playwright__browser_type, mcp__playwright__browser_wait_for,
  mcp__playwright__browser_console_messages, mcp__playwright__browser_network_requests,
  mcp__playwright__browser_handle_dialog, mcp__playwright__browser_tabs
---

# Demonstrate Issues (FMIS)

Adapted from the HMIS `demonstrate-issues` skill. Three phases with hard stops
between them: **demonstrate** → **investigate** → **file**. It exists to stop
anyone acting on a partial picture: jumping from "here's a bug" straight to
code before every bug the user wants to show is on the table and understood.

## Non-goals

- **No development or fixing happens inside this skill.** It ends at filed
  GitHub issue(s). Fixing is separate, later work.
- For the reverse (Claude drives, the user watches and decides), just drive
  the browser normally; this skill is for the user driving.

## Tools

- **Default: Claude in Chrome** (`mcp__claude-in-chrome__*`), because the user
  watches and drives in their own Chrome. Load the tools in one ToolSearch
  call, call `tabs_context_mcp` first, and open a **new tab** for the demo.
- Playwright MCP (`mcp__playwright__*`) only if the user asks for it or Chrome
  is unavailable; discuss before switching either way.
- **Native `confirm()`/`alert()`** blocks the Chrome extension. Never click
  something likely to raise one (Delete, Cancel order, etc.) yourself; if a
  demo step raises one, pause and ask the user to resolve it in the browser.

## 1. Environment (never hardcode)

- **Target URL:** ask the user, or use the one they gave this session (e.g.
  a test server like `http://<host>:8080/fmis/`). Do not assume
  `localhost`.
- **Deployed version:** the user builds and deploys the WAR themselves. Do
  **not** run `mvn` or `asadmin`. Record the current git branch + commit SHA
  (`git rev-parse --abbrev-ref HEAD`, `git rev-parse --short HEAD`) and, if
  the user knows it, which branch/commit the target server runs. If the
  server is clearly behind the code being discussed, say so and ask whether
  to continue.

## 2. Open login page, then ask how to handle login

- Navigate a new tab to the target URL.
- Ask whether the user will log in themselves or wants Claude to log in.
  Don't look up or enter credentials until they say Claude should.
- Wait until login is complete (the authenticated landing page / menu is
  visible, and institution selection done if the role needs it) before
  starting the loop.

## 3. Demonstration loop

- The user narrates each issue in chat while driving the browser ("see this,
  clicking X should do Y but does Z").
- On the user's cue, capture:
  - page text / accessibility tree (`get_page_text` or `read_page`)
  - a screenshot (`computer` screenshot action) saved, if possible, under
    `tmp/demos/<yyyy-mm-dd>/` (one subfolder per session). If it can't be
    saved to disk, note "screenshot shown in session" and ask the user to
    save one if it is needed for the issue.
  - console errors (`read_console_messages`, pattern `error|exception`) and,
    for failed saves, the relevant network request
  - the user's description, **verbatim**
  - context: URL path (sanitized), logged-in **role** and institution type as
    shown on the page (not the login name), git branch + SHA, timestamp
- **Pure capture only.** Confirm each ("Got it, recorded as demo #N") and wait
  for the next cue.

### Cues

- A cue with no description (just "capture") → ask for a one-line
  description; don't capture speculatively.
- "I'm about to show you X" or plain navigation ("go to fuel requests",
  "click Approve") is not a cue. Follow it, wait for the actual problem.
- If the user later says demo #N wasn't a bug, drop it: "Dropping demo #N —
  noted as context only."

### Running navigation breadcrumb

On each non-capture navigation turn, silently note the menu path / button
clicked and the resulting page title / URL if already visible. Don't spend an
extra tool call just for this. **Sanitize as you log**: vehicle numbers,
driver names, NICs, phone numbers, request/order reference numbers and
entity IDs in URLs → `[selected vehicle]`, `[selected request]`, etc. At
capture, that trail becomes the "Steps to reproduce" backbone; then clear it.

**HARD STOP** — no reading application code, no root-cause hypotheses, until
the end signal.

## 4. End signal

The user says "that's all" (or equivalent).

## 5. Investigation

For each demo: read the JSF page (`src/main/webapp/**.xhtml`), controller and
facade/entity code, `git log`/`git blame`, and the Payara server log if the
server is local. DB queries are **read-only** and select only the fields
needed (local DB credentials are in memory; production access per the
handover notes). Keep raw query results, personal data and production
identifiers out of the transcript and the drafts.

Default: investigate all demos quietly, then bring back the write-ups
together. Narrate live per issue only when that reads better.

## 6. Discuss before filing

Present the **complete sanitized issue body** for each draft (template in
step 7). Default is one issue per demonstrated bug; if demos share a root
cause, or one should split, ask. If the user wants one combined issue, use a
`## Part N` section per demo, each with the full template.

**HARD STOP** — file nothing until the user confirms the exact bodies.

## 7. File

Repo: `lk-gov-health-hiu/fmis` (**public**). Template:

- **Summary**
- **Environment** — branch/commit, user role, institution type, server
  (test/production; no hostnames or IPs)
- **Steps to reproduce** — minimal, by menu path
- **Expected** vs **Actual**
- **Root cause** — `file:line` pointer with a short explanation
- **Evidence** — screenshots after redaction

Public-content check before filing: no names of staff/drivers, NICs, phone
numbers, vehicle registration numbers, request/order/bill numbers, entity
IDs, amounts tied to a real institution, hostnames/IPs, credentials or
production schema details. Check screenshots, the verbatim descriptions and
the body text, not just images. Redact or ask.

`gh issue create --body-file` is text only. For screenshots, ask the user:
either they drag the sanitized images into the issue on GitHub, or publish
them through the repo wiki (`images/` in `fmis.wiki`) and embed the raw wiki
URL. Never commit screenshots to the main repo.

File with `gh issue create --repo lk-gov-health-hiu/fmis --title "<title>"
--body-file <file>`, verify the issue renders, then delete that session's
`tmp/demos/` files.

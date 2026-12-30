# Claudify

### A Claude client for Android, in the Pebble design language

**Claudify** is a free, open-source Claude client for Android. It signs in the same way
[PebbleTube](https://github.com/SwitchToWork/PebbleTube) signs in to YouTube — with the session your
browser already has — and wears PebbleTube's design language: sage pages, flat white cards, heavy
tight headings, pill controls and a floating tab bar with one travelling highlight.

It is an independent app, not a fork of Claude or of Anthropic's code. It is **unofficial** and not
affiliated with, endorsed by, or sponsored by Anthropic.

---

## Features

- **Two ways to sign in**
  - **claude.ai, inside the app** — claude.ai's own login page opens in a WebView; once you are
    signed in, Claudify reads the session cookie out of the page's cookie jar and asks before using
    it. Pasting a `sessionKey` cookie by hand is still there as a fallback.
  - **Anthropic API key** — paste a key from console.anthropic.com. Chats are then stored on the
    device, and the models come from the Models API.
- **Chats** — list, search, filter starred, rename, star, delete, grouped by day (Today, Yesterday,
  Previous 7 days…).
- **Streaming replies** with Markdown: headings, lists, quotes, inline code, tables-as-text, code
  blocks with a copy button.
- **Thinking** — Claude's reasoning shows as a collapsible "Thinking" panel.
- **Artifacts** — when a reply produces one, it appears as a card. Open it for a live preview of web
  pages and SVG in a sandboxed WebView, or the source with one-tap copy.
- **Attachments** — any file type: text and code files are sent inline, while images, PDFs, zips and
  other binaries are uploaded to claude.ai and sent by `file_uuid` so Claude gets the real bytes.
  Pick several files at once; files up to 25 MB each.
- **In-app file viewer** — tap a file card on your own message, on Claude's reply, or a row in the
  Files sheet to open it inside the app (your uploads included — text attachments carry their
  extracted text, so they open without a download):
  images, PDFs (PdfRenderer, page by page), text/code (monospace), Markdown, HTML/SVG (WebView),
  **docx / odt / rtf** (text extracted), **xlsx / ods / csv** (rows as a table), **pptx / odp**
  (slide text), **epub** (chapters), **zip / apk / jar** (entries listed, text entries readable),
  **tar / tar.gz / gz**, **fonts ttf/otf** (previewed in their own face), audio (play/pause) and
  video, **csv/tsv** (aligned table), **json** (pretty-printed), **srt/vtt** (cues), **ics**
  (events), **vcf** (contacts), **sqlite .db** (tables, row counts, preview), **apk** (app name,
  package, version, SDKs, permissions), **.torrent** (name + file list), **.eml** (subject, from,
  to, date, body), old binary **.doc / .xls / .ppt** (readable text runs pulled out), and anything
  else binary gets a hex dump plus Download, Share and "Open with another app". The viewer's top
  bar always has Download and Open-with.
- **Downloads** — files Claude produces appear as file cards under the reply and save to
  `Downloads/Claudify`: produced files, `file_deliveries`, tool-result images, and the files a
  `present_files` tool call hands over (their paths live in the conversation's outputs folder and
  are fetched through the sandbox download endpoint; the cards appear live as soon as that tool
  call ends, and the parser accepts the tool input as an object or as a JSON string, plus output
  paths mentioned in tool results). Uploaded files and text attachments show on
  your own message; artifacts have a Download button too.
- **Projects** — list, create, rename, delete; edit project instructions; knowledge as text
  documents **and uploaded files** (PDF, images — picked from the phone, uploaded to the project,
  listed and removable); see and start the chats that belong to a project. (claude.ai sign-in only.)
- **Live notification** — (see the Settings → Chat section for the toggle, a Test button and a
  shortcut to the system's live-update page; on Samsung there is also a shortcut to Developer
  options → "Live notifications for all apps", which One UI requires for third-party apps.)
  After the reply ends the notification stays as "Reply ready" for 15 minutes (that is the state
  the Now Bar shows once the app is in the background) and clears when the chat is opened.
  On Android 16+ the notification carries a ProgressStyle — what ColorOS/OxygenOS Live Alerts
  require — and on Android 15 and below it is a normal ongoing notification with a spinner.
  File downloads get their own live notification too: "Downloading report.pdf…" / "Downloading 1
  of 3 · name" with a bar that fills per file, then "Saved to Downloads/Claudify" for a minute
  (from a file card, Download all in the Files sheet, or the Download button in the viewer).
- **Live notification** — while a reply streams, a live notification follows it where the phone
  shows live activity: the status-bar chip and lock screen on Android 16 (Live Updates), Samsung's
  Now Bar (One UI 8.5+), OPPO / OnePlus / realme Live Alerts (ColorOS / OxygenOS 16), Xiaomi
  HyperIsland (HyperOS 3) and vivo's island. It shows the step ("Thinking…", "Searching the web…")
  and the thinking text; it goes up when the reply starts and comes down when it ends. Settings →
  Chat → Live notification turns it off. (Needs the notification permission on Android 13+.)
- **Live activity** — while a reply streams, a live line inside the reply says what Claude is
  doing right now: Thinking…, Searching the web…, Running code…, Reading a file…, Sharing
  files…, Building an artifact… — the chat stays pinned to the bottom so the line is in view,
  the Thinking panel opens itself while Claude thinks (the summary text streams in), and the
  tool chips land in the reply as each step finishes. With an API key the request asks for
  `thinking: {type: adaptive, display: summarized}` because newer models omit the thinking
  text by default.
- **Voice input** — the mic button opens the phone's speech recogniser and drops the words into the
  composer.
- **Voice mode** — the waveform button in the chat top bar turns the chat into a spoken
  conversation: what you say is sent straight away, and each finished reply is read aloud.
- **Settings → Capabilities** — **Memory** (on/off, the summary Claude keeps, or its topic list
  with tap-to-read), **Styles** (the chat styles on the account, default marked) and **Skills**
  (personal skills with on/off state) — all read-only mirrors of claude.ai.
- **Print** — the chat menu prints the whole transcript through Android's print dialog.
- **Incognito chats** — start a chat that is deleted from your Claude account when you leave it.
- **Model picker** — Sonnet 5.6, Opus 5, Sonnet 5, Opus 4.8, Opus 4.7, Sonnet 4.6, Haiku 4.5
  (cookie mode), or the models your API key can see.
- **What's New** — opens by itself the first time a new build runs (and from Settings → About →
  What's new): the app mark on top, "What's new in <version>", then one card per changelog line,
  read from `assets/changelog/v<version>.txt`. A new build needs its own changelog file.
- **Settings → About → Update** — checks `api.github.com/repos/SwitchToWork/Claudify/releases/latest`:
  "Update available" with fact chips (version change, APK size, date) and the release notes, or
  "You're up to date" with the current changelog. Download fetches the APK with DownloadManager,
  then Install opens Android's installer through a FileProvider (asks for "install unknown apps"
  when needed). "Not now" closes the page.
- **Settings → About Claudify** — app mark, name and version; the live Telegram channel and group cards
  (picture, name and member count read from t.me); the creator row (BonkerUnkil (Bonki), age 20 ·
  Prompt Engineering · Android Debugging · UI/UX Designer) opening the Developer page; contact,
  licence and device rows.
- **Developer page** — portrait hero, "Maintained by", name and role, owned by MockUpToAlive, the
  live channel card, bio, stack chips (Kotlin, Compose, Gradle, XML), Star / Follow / Join pills.
- **Multiple accounts** — connect as many Claude accounts as you like (claude.ai cookies and
  Anthropic API keys mix freely). Settings → Account lists them with the active one marked; **Add
  account** runs the same sign-in again, **Switch** swaps the live session (chats, projects, plan,
  connectors, memory all follow), a trash button removes a non-active one, and Sign out forgets
  only the active account — switching to the next connected one when there is one. Each account
  keeps its own cookie, org and (for API keys) key; a failed sign-in never touches the account
  already connected. The in-app login page wipes the WebView's own cookie jar first, so it always
  opens signed out and a different claude.ai account can be typed in.
- **Settings → Account** — who is signed in: name, email, organization, plan, sign-in method, sign out.
- **Settings → Plan & usage** — the subscription (status, renewal, billing interval) and the live
  usage windows from claude.ai's usage page: 5-hour window, weekly all-models, per-model weekly
  limits, extra usage — each with a bar and a "resets in…" line, refreshable.
- **Settings → Connectors** — the remote MCP servers on the account: status (Connected / Needs
  sign-in / Not connected), URL, tool count; add a custom connector by URL, remove one. OAuth
  sign-in for a connector is finished on claude.ai.
- **Chat menu** — Pin, Share, Rename, Conversation outline (searchable, tap to jump), Find in chat,
  Add to project, Files sheet (every file in the chat, "Download N files"), copy transcript, delete.
- **Under every reply** — copy, share, read aloud (Android text-to-speech) and try again.
- **Polish** — memoised chat filtering/bucketing (no re-walk per keystroke), the chat follows a
  streaming reply only while you're at the bottom (instant scroll while text pours in, animated
  when it ends), predictive back on Android 13+, an Android 12+ splash in the page colour.
- **Motion, from PebbleTube** — pages slide in with the same critically damped spring; the three
  tabs live in one home shell and are kept composed once opened, so a switch only fades the
  entering tab in over the old one (~180 ms) — no recomposition, no re-layout, no reload, scroll
  positions kept; the floating pill bar keeps its hugging shape and animates its tabs the PebbleGram way
  (MainTabsV2Helper): the chosen tab's pill width animates to fit icon + label, the label and the
  16% accent wash fade in on the same factor, the pill scales in from 90% width; round buttons,
  pills and primary buttons shrink on press;
  list items fade and slide as they enter, leave and move; pull-to-refresh on Chats and Projects;
  the send button pops when there is something to send; the live activity line pulses.
- **Appearance** — System / Light / Dark, pitch black for OLED, seven accents that tint the whole
  Pebble palette, OneGit Sans throughout.
- **Retry**, copy transcript, stop generating.

## Sign in to claude.ai

1. On the sign-in screen tap **Sign in to claude.ai**.
2. claude.ai's own login page opens inside the app — password, magic link, passkey and 2FA all work
   as they do in a browser.
3. When the page comes back to claude.ai, Claudify reads the session cookie out of the WebView's
   cookie jar and shows **Signed in to claude.ai — Use this session**. Tap it and you are in.

The cookie is stored in the app's private preferences on the device and is only ever sent to
`claude.ai`. Signing out forgets it.

**Prefer to paste it?** Tap **Paste a cookie instead** on the sign-in screen, copy the value of
`sessionKey` from the browser's developer tools (or the whole `Cookie:` header / Copy as cURL) and
paste it there. **Anthropic API key** is the second tab of the same sign-in screen.

## Install

Grab the latest APK from the [Actions](../../actions) run (**Claudify-debug-apk** artifact) or build
it yourself.

## Build

JDK 17 and the Android SDK (platform 35), then:

```sh
./gradlew :app:assembleDebug
```

The debug APK lands in `app/build/outputs/apk/debug/app-debug.apk`.

## Compared with the Claude app

| Claude app feature | Claudify |
|---|---|
| Chat, streaming, Markdown, code blocks | Yes |
| Thinking (extended reasoning) | Yes — collapsible panel |
| Artifacts with live preview | Yes — HTML/SVG in a WebView, Markdown, code, copy + download |
| File and photo uploads | Yes — text inline; images, PDFs, zips uploaded as files |
| Downloads of files Claude produces | Yes — file cards → `Downloads/Claudify` |
| Projects: instructions, knowledge docs, project chats | Yes |
| Projects: knowledge **file** upload (PDF, images) | Yes |
| Projects: memory, project-to-project messages, coordinator chat | No (web-only, beta) |
| Live activity while Claude works | Yes — thinking / searching / running code / reading a file |
| Voice input | Yes — via the phone's speech recogniser |
| Voice mode (spoken replies, hands-free) | No |
| Incognito chats | Yes |
| Model picker | Yes |
| Chat search, star, rename, delete | Yes |
| Connectors / MCP — list, add by URL, remove | Yes (Settings → Connectors); OAuth sign-in on claude.ai |
| Account page, plan and usage windows | Yes (Settings → Account, Plan & usage) |
| Update page (GitHub releases, download + install) and What's New page | Yes |
| Chat menu: pin, share, rename, outline, find in chat, add to project, files sheet | Yes |
| Read aloud (TTS), copy/share a reply, try again | Yes |
| Memory, styles, skills — list/read (read-only) | Yes (Settings → Capabilities); editing stays on claude.ai |
| Voice mode (spoken replies, hands-free) | Yes — waveform toggle in the chat top bar |
| Print a chat | Yes — Android print dialog |
| Interactive connector apps | No |
| Android app integrations (messages, calendar, alarms, maps…) | No |
| Multiple accounts, shared chats, monthly recap, widgets | No |
| Themes (system / light / dark, pitch black, accents) | Yes — Pebble design system |
| Sign-in | claude.ai login page in-app, or Anthropic API key |

## How it works

| Layer | What it does |
|---|---|
| `data/remote/ClaudeWebClient.kt` | claude.ai's private API: organizations, `chat_conversations_v2`, conversation detail (`rendering_mode=messages`), `completion` (SSE), `upload`, file downloads (`/files/{uuid}/contents` and the sandbox's `wiggle/download-file`), projects, project docs, project file uploads (`/projects/{uuid}/upload`, `/files`, `/files/delete_many`), account (`/api/account`), plan (`subscription_details`), usage (`/usage`, `overage_spend_limit`), connectors (`/mcp/v2/bootstrap`, `/mcp/remote_servers`). |
| `data/remote/AnthropicClient.kt` | Official Messages API with `x-api-key`: `/v1/models`, `/v1/messages` (SSE). |
| `data/remote/Sse.kt` | One SSE event parser for both streams (`content_block_start/delta/stop`, `message_start/stop`, `error`). |
| `data/repo/ChatRepository.kt` | Picks the back end from the sign-in; maps claude.ai message blocks to app blocks and extracts artifacts. |
| `data/repo/LocalChatStore.kt` | JSON file of API-key chats (the Messages API is stateless). |
| `ui/pebble/`, `ui/theme/` | The Pebble design system from PebbleTube: palette, type scale, 1,100+ glyph icon set, components. |
| `ui/screens/` | Sign-in (WebView login + paste + API key), Chats, Chat, Projects, Project, Artifact, Settings. |

The claude.ai interface is undocumented and reverse-engineered from the website's own traffic. The
request shapes follow the community notes listed in [NOTICE](NOTICE).

## Disclaimer

- **Unofficial.** Not affiliated with Anthropic. "Claude" and "Anthropic" are Anthropic's trademarks.
- **The cookie sign-in is not a public API.** It calls the same private endpoints claude.ai's
  website calls, with your session cookie. That is likely against Claude's terms of service, it can
  break without notice, and Anthropic may flag or rate-limit a session that behaves unusually. Use
  it on your own account, at your own risk.
- **The API-key sign-in** uses the public, documented Messages API and bills your own API account.
- **Nothing leaves the device** except the requests you would make on claude.ai or
  api.anthropic.com. There is no analytics, no telemetry, no crash reporting.

## Credits

**Claudify** — by **BonkerUnkil (Bonki)**, owned by **MockUpToAlive**. Telegram:
[@WorkFluentlySupport](https://t.me/WorkFluentlySupport).

**PebbleTube** — the YouTube client whose design language, palette, type scale, icon set and
components Claudify reuses ([SwitchToWork/PebbleTube](https://github.com/SwitchToWork/PebbleTube)).

**Auris** — the Pebble design language, by Convx Project
([SwitchToWork/Auris](https://github.com/SwitchToWork/Auris)).

**Material Symbols** — the icon set, by Google LLC
([material-design-icons](https://github.com/google/material-design-icons)).

**Claude** — by Anthropic ([claude.ai](https://claude.ai)). This app is not theirs.

Everything here is free software under the GPL-3.0. See [License](License) and [NOTICE](NOTICE).

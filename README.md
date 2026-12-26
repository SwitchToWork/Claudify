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
  - **claude.ai cookie** — paste the `sessionKey` cookie from your browser (or the whole `Cookie`
    header). Claudify checks it against claude.ai and remembers the organization that can chat.
  - **Anthropic API key** — paste a key from console.anthropic.com. Chats are then stored on the
    device, and the models come from the Models API.
- **Chats** — list, search, filter starred, rename, star, delete, grouped by day (Today, Yesterday,
  Previous 7 days…).
- **Streaming replies** with Markdown: headings, lists, quotes, inline code, tables-as-text, code
  blocks with a copy button.
- **Thinking** — Claude's reasoning shows as a collapsible "Thinking" panel.
- **Artifacts** — when a reply produces one, it appears as a card. Open it for a live preview of web
  pages and SVG in a sandboxed WebView, or the source with one-tap copy.
- **Attachments** — images are uploaded to claude.ai and sent with the message; text and code files
  are sent inline.
- **Projects** — list, create, rename, delete; edit project instructions; add and remove knowledge
  documents; see and start the chats that belong to a project. (claude.ai sign-in only.)
- **Incognito chats** — start a chat that is deleted from your Claude account when you leave it.
- **Model picker** — Sonnet 5.6, Opus 5, Sonnet 5, Opus 4.8, Opus 4.7, Sonnet 4.6, Haiku 4.5
  (cookie mode), or the models your API key can see.
- **Appearance** — System / Light / Dark, pitch black for OLED, seven accents that tint the whole
  Pebble palette, OneGit Sans throughout.
- **Retry**, copy transcript, stop generating.

## Sign in with a claude.ai cookie

1. Open [claude.ai](https://claude.ai) in a browser and sign in.
2. Open developer tools → **Application → Cookies → https://claude.ai**.
3. Copy the value of `sessionKey` — or right-click any request → **Copy → Copy as cURL** and paste
   the whole `Cookie:` header into the field. Claudify trims it to the cookie pairs.
4. Tap **Connect to Claude**.

The cookie is stored in the app's private preferences on the device and is only ever sent to
`claude.ai`. Signing out forgets it.

## Install

Grab the latest APK from the [Actions](../../actions) run (**Claudify-debug-apk** artifact) or build
it yourself.

## Build

JDK 17 and the Android SDK (platform 35), then:

```sh
./gradlew :app:assembleDebug
```

The debug APK lands in `app/build/outputs/apk/debug/app-debug.apk`.

## How it works

| Layer | What it does |
|---|---|
| `data/remote/ClaudeWebClient.kt` | claude.ai's private API: organizations, `chat_conversations_v2`, conversation detail (`rendering_mode=messages`), `completion` (SSE), upload, projects, project docs. |
| `data/remote/AnthropicClient.kt` | Official Messages API with `x-api-key`: `/v1/models`, `/v1/messages` (SSE). |
| `data/remote/Sse.kt` | One SSE event parser for both streams (`content_block_start/delta/stop`, `message_start/stop`, `error`). |
| `data/repo/ChatRepository.kt` | Picks the back end from the sign-in; maps claude.ai message blocks to app blocks and extracts artifacts. |
| `data/repo/LocalChatStore.kt` | JSON file of API-key chats (the Messages API is stateless). |
| `ui/pebble/`, `ui/theme/` | The Pebble design system from PebbleTube: palette, type scale, 1,100+ glyph icon set, components. |
| `ui/screens/` | Sign-in, Chats, Chat, Projects, Project, Artifact, Settings. |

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

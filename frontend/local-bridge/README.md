# ULTRON Local Bridge

A small Windows-only helper program, separate from the ULTRON web app,
that gives ULTRON real OS-level abilities a browser tab can never have
on its own: opening real desktop apps (Notepad, Calculator, the Camera
app), controlling system volume, and locking the screen.

This is **not** part of the Next.js app and doesn't run automatically —
you start it yourself, deliberately, whenever you want ULTRON to have
this access. Closing the window takes the access away instantly.

## Why this is safe (and what to check if you build on it)

Unlike some similar "AI assistant + local bridge" projects, this one:

1. **Only accepts requests from ULTRON's own origin** (`http://localhost:3000`)
   — checked via the `Origin` header, never a wildcard `*`. A random
   website open in another tab cannot talk to this bridge.
2. **Requires a secret token** on every request (`Authorization: Bearer <token>`),
   generated once by you and known only to your own `.env` files. No
   token, no response.
3. **Has a fixed, hardcoded allowlist of actions** — open one of a
   known set of apps, set volume, lock the screen. There is
   deliberately **no "type this text" or "press this key" capability**.
   That's the one thing you should never add to this file: a generic
   keystroke-injection primitive turns "app launcher" into unrestricted
   remote code execution the moment it's combined with opening a
   terminal. Keep every action here as a fixed, specific, hardcoded
   effect — never pass raw user/AI text through to something that
   executes it.

## Setup

1. Generate a token:
   ```
   node generate-token.js
   ```
2. Copy `.env.example` to `.env` and paste the token in:
   ```
   BRIDGE_TOKEN=<paste the generated token here>
   ```
3. Copy the **same token** into the main Ultron app's `.env.local` as:
   ```
   NEXT_PUBLIC_BRIDGE_TOKEN=<same token>
   ```
4. Double-click `Start Bridge.bat` (or run `node server.js` yourself).
   Keep that window open while you want ULTRON to have OS access.

## What it can do

- `open notepad` / `open calculator` / `open camera` / `open this pc` /
  `open downloads` / `open desktop` / `open documents` / `open explorer` /
  `open paint` / `open wordpad` / `open task manager` / `open control panel` /
  `open settings` / `open cmd` / `open powershell` / `open chrome` /
  `open edge` / `open sticky notes` / `open telegram` / `open vs code` /
  `open vlc` / `open spotify` / `open xbox` / `open whatsapp desktop`
- `play [song] on spotify` — opens the desktop app's search (falls back
  to the web player if the bridge isn't running or Spotify desktop
  isn't installed)
- `take a picture` — opens Camera and presses the shutter automatically
- Set system volume to a specific percentage ("set volume to 40")
- Lock the computer ("lock my computer")
- Put the computer to sleep ("go to sleep", "put the laptop to sleep") —
  also available as an opt-in toggle on the fist gesture in the app's
  Device Features panel (off by default, since camera gestures can
  misfire and a real, irreversible sleep from a false-positive is a
  bigger deal than the in-app STANDBY visual, which always still
  happens on fist regardless of this setting)

Say or type these to ULTRON directly (e.g. "open notepad", "lock my
computer", "set volume to 40") — no button needed. If the bridge isn't
running, ULTRON will tell you so instead of silently failing.

Anything you say starting with "open ..." that isn't one of the above
still gets sent to the bridge with whatever name you said — so it'll
correctly tell you "not allowlisted" for anything not in the list
below, rather than silently doing nothing.

## Adding your own apps and games

Claude can't see what's installed on your machine, so games and
less-common apps aren't included by default. Open `server.js`, find
the `OPEN_TARGETS` object, and add your own entry under the "ADD YOUR
OWN GAMES/LAUNCHERS HERE" comment — there are examples there for Steam
games, Epic Games Store titles, and plain `.exe` paths. Restart the
bridge (close and reopen `Start Bridge.bat`) after editing.

## Multi-device sync (mirror ULTRON across screens)

A separate, optional server (`sync-server.js`) lets you open ULTRON on
more than one device — a second monitor's browser, a laptop, your
phone — and have STANDBY/LOCKED state mirror live across all of them.

**This is the one deliberate exception to "everything stays on
127.0.0.1" in this whole project** — sync has to be reachable from
other devices to do its job, so it listens on your local network, not
just this machine. It's still token-gated, and it can only ever relay
two booleans (standby, locked) between connected screens — it has no
`execFile`, no OS access, no allowlist of actions of any kind. Worst
case if someone else on your network connects to it, your other
screen's cosmetic display looks wrong; nothing about your computer
itself is reachable through this server. Even so, don't run this on
shared/public Wi-Fi if you'd rather not have that exposure at all —
it's entirely optional and ULTRON works completely normally without
it.

**Setup:**
1. Same `.env` file/token as the command bridge — no extra token
   needed, `sync-server.js` reuses `BRIDGE_TOKEN`.
2. Double-click `Start Sync.bat` (installs its own small dependency,
   `ws`, on first run).
3. Make sure your main Next.js dev server (`npm run dev`) is
   reachable from your other device too — run it as usual, then on
   your other device, open `http://<this-computer's-LAN-IP>:3000`
   instead of `localhost:3000`. Find your LAN IP with `ipconfig` on
   Windows (look for "IPv4 Address").
4. On each device, open ULTRON's Device Features panel and turn on
   "🔗 MULTI-DEVICE SYNC" — once both say CONNECTED, closing your
   fist or snapping on one screen updates the other live.

## What it will never do

No arbitrary shell command execution, no keystroke/text injection into
whatever window happens to be focused, no file read/write outside what
the main app's own File System Access flow already does (which is
separately consent-gated per file via the browser's own picker).


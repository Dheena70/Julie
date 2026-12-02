#!/usr/bin/env node
"use strict";

/**
 * ULTRON Local Bridge
 * ====================
 * A small, separate Windows helper process that Ultron's browser tab
 * talks to over HTTP, so ULTRON can open real OS apps (Notepad, the
 * Camera app, etc.) and control real OS-level things (volume, lock
 * screen) that a browser sandbox can never touch on its own.
 *
 * This is the same architecture pattern other "desktop AI assistant"
 * projects use (a local companion helper) — but built with three
 * safeguards that are easy to get wrong (and were missing in at least
 * one similar project we looked at):
 *
 *   1. Origin-locked — only accepts requests whose Origin header is
 *      exactly Ultron's own dev server, never "*". A random webpage
 *      open in another tab cannot talk to this.
 *   2. Token-authed — every request must carry the secret token from
 *      .env (never checked into git, never the same as anyone else's).
 *   3. Allowlist-only, NO keystroke injection — this bridge can only
 *      do the fixed, specific things listed below (open one of a
 *      known set of apps, set volume, lock the screen). There is no
 *      "type this text" / "press this key" primitive of any kind,
 *      because that is what turns "app launcher" into "remote code
 *      execution." Don't add one.
 *
 * Run this with `node server.js` (or double-click start-bridge.bat).
 * Keep the window open while you want ULTRON to have OS access —
 * close it any time to take that access away instantly.
 */

const http = require("http");
const { execFile } = require("child_process");
const fs = require("fs");
const path = require("path");

// ——— Config ———

const PORT = 8765;
const ALLOWED_ORIGIN = "http://localhost:3000";

function loadToken() {
  const envPath = path.join(__dirname, ".env");

  if (!fs.existsSync(envPath)) {
    return null;
  }

  const content = fs.readFileSync(envPath, "utf8");
  const match = content.match(/^BRIDGE_TOKEN=(.+)$/m);

  return match ? match[1].trim() : null;
}

const TOKEN = loadToken();

if (!TOKEN) {
  console.error(
    "No BRIDGE_TOKEN found in local-bridge/.env — copy .env.example to " +
      ".env first and set a token (see README.md for how to generate one).",
  );
  process.exit(1);
}

// ——— Allowlisted actions only ———
// Every value here is a hardcoded string WE control. The incoming
// request only ever selects a key into this map — it never supplies
// the string that actually gets executed. That's what makes this safe
// from injection even though it shells out to real OS commands.

// For "open X in the browser" — both the site and the browser are
// looked up from these fixed maps, never taken as raw text from the
// request, same safety model as everything else in this file.
const SITE_URLS = {
  whatsapp: "https://web.whatsapp.com",
  instagram: "https://instagram.com",
  youtube: "https://youtube.com",
  spotify: "https://open.spotify.com",
};

const BROWSERS = {
  chrome: "chrome.exe",
  edge: "msedge.exe",
};

const OPEN_TARGETS = {
  notepad: "notepad.exe",
  calculator: "calc.exe",
  calc: "calc.exe",
  camera: "microsoft.windows.camera:",
  webcam: "microsoft.windows.camera:",
  thispc: "shell:MyComputerFolder",
  "this pc": "shell:MyComputerFolder",
  "my computer": "shell:MyComputerFolder",
  downloads: process.env.USERPROFILE
    ? `${process.env.USERPROFILE}\\Downloads`
    : null,
  desktop: process.env.USERPROFILE
    ? `${process.env.USERPROFILE}\\Desktop`
    : null,
  documents: process.env.USERPROFILE
    ? `${process.env.USERPROFILE}\\Documents`
    : null,
  explorer: "explorer.exe",
  "file explorer": "explorer.exe",
  paint: "mspaint.exe",
  wordpad: "write.exe",
  "task manager": "taskmgr.exe",
  "control panel": "control.exe",
  settings: "ms-settings:",
  cmd: "cmd.exe",
  "command prompt": "cmd.exe",
  powershell: "powershell.exe",
  chrome: "chrome.exe",
  edge: "msedge.exe",
  telegram: process.env.APPDATA
    ? `${process.env.APPDATA}\\Telegram Desktop\\Telegram.exe`
    : null,
  "whatsapp desktop": "whatsapp://",
  // Best-effort — only works if you've installed Instagram from the
  // Microsoft Store, which registers this URI scheme. Most people
  // don't have this installed, so it'll usually fail over to the web
  // version, which is expected.
  instagram: "instagram://",
  vscode: process.env.LOCALAPPDATA
    ? `${process.env.LOCALAPPDATA}\\Programs\\Microsoft VS Code\\Code.exe`
    : null,
  "vs code": process.env.LOCALAPPDATA
    ? `${process.env.LOCALAPPDATA}\\Programs\\Microsoft VS Code\\Code.exe`
    : null,
  vlc: "vlc.exe",
  spotify: "spotify:",
  xbox: "xbox:",
  "xbox app": "xbox:",

  // ——— ADD YOUR OWN GAMES/LAUNCHERS HERE ———
  // Claude can't know what's installed on your machine or where, so
  // this is left for you to fill in. Three common patterns:
  //
  //   1. Steam game (find the App ID on steamdb.info or in Steam's
  //      URL when viewing the game's store page):
  //        valorant: "steam://rungameid/1234567890",
  //
  //   2. Epic Games Store title:
  //        fortnite: "com.epicgames.launcher://apps/fortnite?action=launch",
  //
  //   3. A direct .exe path on disk:
  //        minecraft: "C:\\Users\\YourName\\AppData\\Roaming\\.minecraft\\MinecraftLauncher.exe",
  //
  // Whatever key you add here (e.g. "valorant") becomes something you
  // can say directly: "open valorant". Restart the bridge after
  // editing this file for changes to take effect.
};

// Sticky Notes doesn't have a simple public URI scheme like Camera
// does, so it needs its own launch path via the Apps folder rather
// than a plain Start-Process string.
const SPECIAL_OPEN_COMMANDS = {
  "sticky notes": [
    "shell:AppsFolder\\Microsoft.MicrosoftStickyNotes_8wekyb3d8bbwe!App",
  ],
  stickynotes: [
    "shell:AppsFolder\\Microsoft.MicrosoftStickyNotes_8wekyb3d8bbwe!App",
  ],
};

function openTarget(target, callback) {
  const key = String(target || "")
    .toLowerCase()
    .trim();

  const special = SPECIAL_OPEN_COMMANDS[key];

  if (special) {
    execFile("explorer.exe", special, () => {
      // explorer.exe often returns a non-zero exit code even on
      // success for shell: URIs — treat this path as fire-and-forget.
      callback(null);
    });
    return;
  }

  const resolved = OPEN_TARGETS[key];

  if (!resolved) {
    callback(new Error(`"${target}" is not an allowlisted app.`));
    return;
  }

  // `start` is a cmd.exe builtin (not its own .exe), so it has to be
  // invoked through cmd.exe — but `resolved` is always one of OUR
  // hardcoded values above, never the raw request body, so there's no
  // injection surface here regardless.
  execFile("cmd.exe", ["/c", "start", "", resolved], (err) => {
    callback(err || null);
  });
}

function setVolume(level, callback) {
  const safeLevel = Math.max(0, Math.min(100, Math.round(Number(level))));

  if (!Number.isFinite(safeLevel)) {
    callback(new Error("Invalid volume level."));
    return;
  }

  // safeLevel is clamped to a plain integer 0-100 above, so it's safe
  // to interpolate directly into the PowerShell script below.
  const psScript = `
$ErrorActionPreference = "Stop"
if (-not ("Audio" -as [type])) {
  Add-Type -TypeDefinition @"
using System;
using System.Runtime.InteropServices;
public class Audio {
  [DllImport("user32.dll")]
  private static extern IntPtr SendMessageW(IntPtr hWnd, int msg, IntPtr wParam, IntPtr lParam);
  public static void SetVolume(int level) {
    int value = (int)Math.Round(65535.0 * level / 100.0);
    IntPtr packed = new IntPtr((value & 0xffff) | (value << 16));
    SendMessageW(IntPtr.Zero, 0x319, IntPtr.Zero, packed);
  }
}
"@
}
[Audio]::SetVolume(${safeLevel})
`.trim();

  execFile(
    "powershell.exe",
    ["-NoProfile", "-NonInteractive", "-Command", psScript],
    (err) => callback(err || null),
  );
}

function lockComputer(callback) {
  execFile("rundll32.exe", ["user32.dll,LockWorkStation"], (err) => {
    callback(err || null);
  });
}

// Same pattern as lockComputer — one fixed, hardcoded command, no
// user-controllable content involved anywhere.
function sleepComputer(callback) {
  execFile("rundll32.exe", ["powrprof.dll,SetSuspendState", "0,1,0"], (err) => {
    callback(err || null);
  });
}

// For URIs that include DYNAMIC content (e.g. a spoken song name
// embedded in a spotify:search: URI), we deliberately do NOT go
// through `cmd.exe /c start` the way the static OPEN_TARGETS entries
// above do. cmd.exe re-parses whatever string you hand it for shell
// operators (&, |, >, etc.), and those entries are safe only because
// every value in OPEN_TARGETS is hardcoded by us, never derived from
// a request. The moment a URI can contain arbitrary request-supplied
// text, that safety assumption breaks — so this path uses
// rundll32.exe's URL handler instead, which opens a URI directly
// without a shell re-parsing it, plus we only allow a fixed,
// hardcoded set of URI *prefixes* (see the allowlist at the call
// site) so this can't be repurposed to launch an arbitrary protocol.
function openUri(uri, callback) {
  execFile("rundll32.exe", ["url.dll,FileProtocolHandler", uri], (err) => {
    callback(err || null);
  });
}

function openInBrowser(site, browser, callback) {
  const url = SITE_URLS[String(site || "").toLowerCase()];
  const browserExe = BROWSERS[String(browser || "").toLowerCase()];

  if (!url) {
    callback(new Error(`"${site}" is not a known site.`));
    return;
  }

  if (!browserExe) {
    callback(new Error(`"${browser}" is not a supported browser.`));
    return;
  }

  // Both url and browserExe come from OUR hardcoded maps above, never
  // from the request directly — safe from the same cmd.exe
  // re-parsing concern as the static OPEN_TARGETS entries.
  execFile("cmd.exe", ["/c", "start", "", browserExe, url], (err) => {
    callback(err || null);
  });
}

// Opens the Camera app and presses its shutter key after a fixed
// delay. This is deliberately narrow: the ONLY key ever sent is the
// hardcoded spacebar below, never anything derived from the request
// body. That's what keeps this different in kind from a generic
// "type this text" primitive — there is nothing here an attacker
// could use to inject arbitrary input, because the input is fixed
// and hardcoded, not passed through.
function takePicture(callback) {
  execFile(
    "cmd.exe",
    ["/c", "start", "", "microsoft.windows.camera:"],
    (err) => {
      if (err) {
        callback(err);
        return;
      }

      setTimeout(() => {
        const psScript =
          "Add-Type -AssemblyName System.Windows.Forms; " +
          "[System.Windows.Forms.SendKeys]::SendWait(' ')";

        execFile(
          "powershell.exe",
          ["-NoProfile", "-NonInteractive", "-Command", psScript],
          (err2) => callback(err2 || null),
        );
      }, 2500);
    },
  );
}

// ——— HTTP server ———

const server = http.createServer((req, res) => {
  const origin = req.headers.origin;

  // CORS: only Ultron's own dev-server origin is ever allowed —
  // deliberately never "*". This is the single most important line
  // in this file; do not relax it.
  if (origin === ALLOWED_ORIGIN) {
    res.setHeader("Access-Control-Allow-Origin", ALLOWED_ORIGIN);
  }

  res.setHeader("Access-Control-Allow-Methods", "POST, OPTIONS");
  res.setHeader("Access-Control-Allow-Headers", "Content-Type, Authorization");

  if (req.method === "OPTIONS") {
    res.writeHead(204);
    res.end();
    return;
  }

  if (origin !== ALLOWED_ORIGIN) {
    res.writeHead(403, { "Content-Type": "application/json" });
    res.end(JSON.stringify({ ok: false, error: "Origin not allowed." }));
    return;
  }

  const authHeader = req.headers.authorization || "";
  const providedToken = authHeader.startsWith("Bearer ")
    ? authHeader.slice(7)
    : "";

  if (providedToken !== TOKEN) {
    res.writeHead(401, { "Content-Type": "application/json" });
    res.end(JSON.stringify({ ok: false, error: "Invalid or missing token." }));
    return;
  }

  if (req.method === "GET" && req.url === "/ping") {
    res.writeHead(200, { "Content-Type": "application/json" });
    res.end(JSON.stringify({ ok: true, message: "Bridge is online." }));
    return;
  }

  if (req.method !== "POST" || req.url !== "/command") {
    res.writeHead(404, { "Content-Type": "application/json" });
    res.end(JSON.stringify({ ok: false, error: "Not found." }));
    return;
  }

  let body = "";

  req.on("data", (chunk) => {
    body += chunk;
    if (body.length > 10_000) {
      req.destroy(); // guard against absurd payloads
    }
  });

  req.on("end", () => {
    let parsed;

    try {
      parsed = JSON.parse(body || "{}");
    } catch {
      res.writeHead(400, { "Content-Type": "application/json" });
      res.end(JSON.stringify({ ok: false, error: "Invalid JSON." }));
      return;
    }

    const respond = (err, message) => {
      if (err) {
        res.writeHead(500, { "Content-Type": "application/json" });
        res.end(JSON.stringify({ ok: false, error: err.message }));
      } else {
        res.writeHead(200, { "Content-Type": "application/json" });
        res.end(JSON.stringify({ ok: true, message }));
      }
    };

    switch (parsed.action) {
      case "open":
        openTarget(parsed.target, (err) =>
          respond(err, `Opened ${parsed.target}.`),
        );
        break;

      case "setVolume":
        setVolume(parsed.level, (err) =>
          respond(err, `Volume set to ${parsed.level}%.`),
        );
        break;

      case "lock":
        lockComputer((err) => respond(err, "Locking the computer."));
        break;

      case "sleep":
        sleepComputer((err) => respond(err, "Putting the computer to sleep."));
        break;

      case "takePicture":
        takePicture((err) =>
          respond(err, "Opened the camera and took a picture."),
        );
        break;

      case "openUri": {
        // Hardcoded allowlist of URI *prefixes* — the request can
        // only ever append a search query after one of these, never
        // choose the protocol/scheme itself.
        const ALLOWED_URI_PREFIXES = ["spotify:search:", "spotify:"];

        const uri = String(parsed.uri || "");
        const allowed = ALLOWED_URI_PREFIXES.some((prefix) =>
          uri.startsWith(prefix),
        );

        if (!allowed) {
          res.writeHead(400, { "Content-Type": "application/json" });
          res.end(
            JSON.stringify({ ok: false, error: "URI prefix not allowlisted." }),
          );
          break;
        }

        openUri(uri, (err) => respond(err, "Opened."));
        break;
      }

      case "openInBrowser":
        openInBrowser(parsed.site, parsed.browser, (err) =>
          respond(err, `Opened ${parsed.site} in ${parsed.browser}.`),
        );
        break;

      default:
        res.writeHead(400, { "Content-Type": "application/json" });
        res.end(
          JSON.stringify({ ok: false, error: "Unknown or disallowed action." }),
        );
    }
  });
});

server.listen(PORT, "127.0.0.1", () => {
  console.log(`ULTRON Local Bridge listening on http://127.0.0.1:${PORT}`);
  console.log(`Only accepting requests from origin: ${ALLOWED_ORIGIN}`);
  console.log("Close this window at any time to revoke OS access.");
});

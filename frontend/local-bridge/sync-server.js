#!/usr/bin/env node
"use strict";

/**
 * ULTRON Multi-Device Sync
 * =========================
 * Lets ULTRON open on more than one screen (a desktop monitor and a
 * laptop, say — or your phone too) and keep their STANDBY/LOCKED
 * visual state mirrored live across all of them, the way you'd want
 * two monitors showing the same "system" state.
 *
 * This is DELIBERATELY a separate, much smaller server from
 * server.js (the command bridge) — not the same process, not the
 * same port. Two reasons:
 *
 *   1. This one has to be reachable from OTHER DEVICES on your local
 *      network (your laptop, your phone), not just 127.0.0.1. The
 *      command bridge never does that — it only ever listens on
 *      127.0.0.1, precisely so nothing else on your network can ask
 *      it to open apps or lock your PC. Keeping sync in its own
 *      process means loosening that constraint here can't accidentally
 *      also loosen it for the command bridge.
 *   2. This server can ONLY relay small state messages between
 *      connected clients (standby/locked booleans) — it has no
 *      execFile, no OS access, no allowlist of dangerous actions at
 *      all. Even in the worst case (someone else on your Wi-Fi
 *      connects and sends bogus messages), the blast radius is "your
 *      other tab's cosmetic display looks wrong," not "someone
 *      controls your computer."
 *
 * Still token-gated regardless, using the same BRIDGE_TOKEN as the
 * command bridge, so it's not wide open to your whole network by
 * default.
 *
 * Run with `node sync-server.js` (or Start Sync.bat). This is
 * OPTIONAL — only run it if you actually want multi-device sync;
 * ULTRON works completely normally without it.
 */

const fs = require("fs");
const path = require("path");
const http = require("http");
const { WebSocketServer } = require("ws");

const PORT = 8766;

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
    "No BRIDGE_TOKEN found in local-bridge/.env — set that up first " +
      "(see README.md), the sync server reuses the same token.",
  );
  process.exit(1);
}

const MAX_MESSAGE_BYTES = 2_000; // small state objects only

const server = http.createServer((req, res) => {
  res.writeHead(200, { "Content-Type": "text/plain" });
  res.end("ULTRON sync server is running.");
});

const wss = new WebSocketServer({ server, path: "/sync" });

wss.on("connection", (ws, req) => {
  const url = new URL(req.url, `http://${req.headers.host}`);
  const providedToken = url.searchParams.get("token");

  if (providedToken !== TOKEN) {
    ws.close(4001, "Invalid token");
    return;
  }

  ws.on("message", (data) => {
    if (data.length > MAX_MESSAGE_BYTES) {
      return; // silently drop oversized frames
    }

    let parsed;

    try {
      parsed = JSON.parse(data.toString());
    } catch {
      return; // not valid JSON, ignore
    }

    // Only relay a small, fixed shape of message — this is a state
    // mirror, not a general-purpose message bus.
    if (parsed.type !== "state") {
      return;
    }

    const payload = JSON.stringify({
      type: "state",
      standby: Boolean(parsed.standby),
      locked: Boolean(parsed.locked),
    });

    for (const client of wss.clients) {
      if (client !== ws && client.readyState === client.OPEN) {
        client.send(payload);
      }
    }
  });
});

// Bind to all interfaces (0.0.0.0) — the one deliberate exposure
// tradeoff in this whole project, and it's scoped to this
// state-relay-only server, never the command bridge.
server.listen(PORT, "0.0.0.0", () => {
  console.log(`ULTRON Sync server listening on port ${PORT}`);
  console.log(
    "Reachable from other devices on your local network — that's " +
      "intentional, so your phone/laptop can join the sync. Token-gated, " +
      "state-relay only (no OS access whatsoever from this process).",
  );
});

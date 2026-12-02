# JARVIS AI SYSTEM - ARCHITECTURE AND PROJECT GUIDE

This document provides a complete breakdown of the JARVIS AI system architecture, directory structure, data storage, and configuration. Use this guide to explain the system to peers, technical reviewers, or interviewers.

---

## 1. Directory Structure Overview

The entire project is consolidated in a single root directory: `JARVIS/`.

```
JARVIS/
|-- backend/                      Java AI Automation Core (Port 5000)
|   |-- src/main/java/chatbot/    Java Source Code (Engine, Tools, Security, Voice)
|   |   |-- ChatbotServer.java    HTTP Microserver handling REST API endpoints
|   |   |-- ChatEngine.java       Core NLP intent parser, workflow orchestrator
|   |   |-- AiClient.java         Gemini 2.5 Flash / Pro reasoning engine integration
|   |   |-- ToolRegistry.java     Registry of 34+ OS and system control tools
|   |   |-- SystemController.java Direct Windows API and PowerShell execution bridge
|   |   |-- SecurityGuard.java    Permission gatekeeper, token-based approval
|   |   |-- EmergencyManager.java WhatsApp SOS and emergency broadcast coordinator
|   |   |-- MemoryVault.java      Encrypted long-term persistent memory
|   |   |-- VoiceManager.java     Low-latency SAPI5 voice engine and process killer
|   |   |-- ContactBook.java      Contact resolution and search engine
|   |   |-- ReminderManager.java  Autonomous scheduled alerts and tasks
|   |   +-- TelegramBot.java      Telegram Bot API remote bridge
|   |-- data/                     Local Database and Flat-File Storage
|   |   |-- emergency_contacts.json Family emergency numbers and WhatsApp aliases
|   |   |-- all_contacts.json     Full indexed phonebook directory
|   |   |-- chat_log.csv          Persistent conversation audit log
|   |   +-- intents.csv           Pattern-matching classification training data
|   |-- out/                      Compiled Java Bytecode (.class files)
|   |-- voice/                    Windows Speech Synthesis scripts
|   |-- logs/                     Backend operational and diagnostic logs
|   |-- gemini_key.txt            Google Gemini API Key
|   |-- telegram_token.txt        Telegram Bot Token
|   |-- jarvis_vault.enc          AES-256-GCM Encrypted Long-Term Memory
|   +-- run.bat                   Standalone Java Backend runner
|
|-- frontend/                     Next.js 16 Cyber HUD Interface (Port 3030)
|   |-- app/                      Next.js App Router
|   |   |-- page.tsx              Main HUD Dashboard layout
|   |   |-- layout.tsx            Root React layout and cyber theme provider
|   |   +-- api/                  Frontend API Routes & Proxies
|   |       |-- chat/route.ts     Orchestrator connecting UI to Java backend & Gemini
|   |       |-- tts/route.ts      High-speed Speech Synthesis streaming route
|   |       +-- os/route.ts       Hardware status, volume, and battery bridge
|   |-- components/               React 19 & Three.js UI Components
|   |   |-- JarvisOrb.tsx         Interactive 3D glowing Voice Orb with audio reactive visualizer
|   |   |-- ArcReactor.tsx        Iron Man themed HUD power display
|   |   |-- ChatFeed.tsx          Real-time conversation history feed
|   |   +-- SystemMetrics.tsx     CPU, RAM, Battery, and Network live gauges
|   |-- public/                   Static assets, sound effects, generated media
|   |-- scripts/                  Background automation and speech sentinels
|   |   +-- jarvis_windows_sentinel.ps1 Continuous acoustic wake word detector
|   |-- .env.local                Frontend API keys and runtime tokens
|   |-- package.json              Node dependencies (Next.js 16, React 19, Three.js)
|   +-- tsconfig.json             TypeScript compiler configuration
|
|-- start_jarvis.bat              ONE-CLICK Unified Launcher (Starts Backend + Frontend + HUD)
|-- stop_jarvis.bat               ONE-CLICK Clean Shutdown Script
+-- README.md                     This documentation guide
```

---

## 2. Quick Answers to Common Questions

### Q1: Where is the Frontend?
- **Location:** `JARVIS/frontend/`
- **Framework:** Next.js 16 (App Router), React 19, TypeScript, Tailwind CSS, Three.js.
- **Port:** Runs locally at `http://localhost:3030`.
- **Purpose:** Renders the 3D Iron Man cyber HUD, handles microphone voice input, speech synthesis audio playback, dual-stream executive brief output, and reactive audio visualizer.

### Q2: Where is the Backend?
- **Location:** `JARVIS/backend/`
- **Language / Runtime:** Java 25 Hotspot (built on lightweight zero-dependency `com.sun.net.httpserver`).
- **Port:** Runs locally at `http://127.0.0.1:5000`.
- **Purpose:** Acts as the primary OS Automation Agent. Hosts 34+ native tools including volume control, media control, app launcher, window management, WiFi scanner, battery metrics, WhatsApp automation, and security sandboxing.

### Q3: Where is the Database / Storage?
- **Location:** `JARVIS/backend/data/`
- **Format:**
  - `emergency_contacts.json`: Strict family contact list for emergency SOS.
  - `all_contacts.json`: Synced phonebook contacts for WhatsApp messaging.
  - `chat_log.csv`: Complete timestamped record of user commands and assistant responses.
  - `jarvis_vault.enc`: Hardware-bound AES-256-GCM encrypted key-value store for private user memories and preferences.

### Q4: Where are the API Keys Stored?
- **Backend Keys:**
  - `JARVIS/backend/gemini_key.txt`: Google Gemini API Key used by Java backend.
  - `JARVIS/backend/telegram_token.txt`: Telegram Bot Token for mobile remote control.
- **Frontend Keys:**
  - `JARVIS/frontend/.env.local`: Contains `GEMINI_API_KEY`, `TAVILY_API_KEY`, and bridge tokens.

### Q5: How do the Frontend and Backend communicate?
- The Next.js frontend calls the Java backend via HTTP REST endpoints at `http://127.0.0.1:5000/api/chat`.
- The frontend sends user queries, receives structured JSON containing agent thought, execution tool outputs, speech text, and displays the response in the HUD.

### Q6: How do I start the entire system?
- Simply double-click `start_jarvis.bat` in the root `JARVIS/` directory.
- This script automatically:
  1. Starts the Java backend on port 5000 if not already running.
  2. Starts the Next.js frontend on port 3030 if not already running.
  3. Activates the background acoustic wake-word listener (`"Jarvis"`).
  4. Automatically opens the HUD in Google Chrome application mode (`http://localhost:3030`).

### Q7: How do I stop the system?
- Double-click `stop_jarvis.bat`.
- It cleanly releases port 5000, port 3030, and terminates background speech sentinels.

---

## 3. Key Capabilities

1. **Continuous Voice & Interruption:**
   - Always-on background wake-word detection for "Jarvis".
   - Instant barge-in / speech kill switch via Escape key, orb click, or natural stop words ("stop", "quiet", "pesatha").
   - Follow-up listening window allowing continuous multi-turn dialogue without re-saying the wake word.

2. **Dual-Stream Response Architecture:**
   - Spoken Response: Delivers a brief, natural, high-level summary to the user's ears.
   - Screen HUD: Displays full Markdown, code snippets, links, and detailed system telemetry.

3. **Autonomous OS Control (34+ Tools):**
   - Media playback, volume adjustments, battery checks, application launches, process inspections, file operations, web searches, and emergency WhatsApp messaging.

4. **Security & Sandboxing:**
   - Multi-tier risk gating with token-based authorization for sensitive OS modifications.
   - Machine-bound AES-256-GCM vault protecting private data.

# JARVIS / Julie AI Assistant

Local-first desktop voice and HUD assistant combining a Java HTTP/automation backend, a Next.js 3D orb web interface, and a Windows face/wake security sentinel.

## Architecture

- **Backend (`backend/`)**: Pure Java 25 HTTP server bound to `127.0.0.1:5000` (`ChatbotServer`), intent classifier + `ChatEngine`, zero-trust confirmation gate (`SecurityGuard`), AES-GCM encrypted memory vault (`MemoryVault`), Telegram bot remote control (`TelegramBot`), and 35 OS/productivity tools (`ToolRegistry`).
- **Frontend (`frontend/`)**: Next.js + TypeScript 3D orb HUD bound to `127.0.0.1:3030`, wake-word/voice interface, real-time streaming, and optional Tavily web search with untrusted-data prompt-injection isolation.
- **Security Sentinel (`backend/voice/`)**: C# Windows monitor (`JarvisSecuritySentinel.exe`) paired with OpenCV YuNet/SFace owner face verification (`face_auth.py`).

## Prerequisites

- **Java 25 SDK** (`javac`, `java`)
- **Node.js 20+** and **npm**
- **Python 3.11+** (optional, for webcam owner face recognition with `opencv-python` and `numpy`)
- **.NET Framework 4 `csc.exe`** (Windows, for recompiling `JarvisSecuritySentinel.cs`)

## Setup & Configuration

All API keys, tokens, and personal phone numbers live in git-ignored files. Copy the templates and fill in your own values:

### 1. Backend Credentials (`backend/`)

- Copy `backend/gemini_key.txt.example` -> `backend/gemini_key.txt` and paste your Gemini API key.
- Copy `backend/telegram_token.txt.example` -> `backend/telegram_token.txt` and paste your Telegram bot token (if using Telegram control).
- Copy `backend/telegram_owner.txt.example` -> `backend/telegram_owner.txt` and put your numeric Telegram chat ID.

### 2. Frontend Environment (`frontend/`)

- Copy `frontend/.env.example` -> `frontend/.env.local` and set:
  - `GEMINI_API_KEY`
  - `TAVILY_API_KEY` (optional, for live web search)
  - `USER_PHONE_NUMBER` (your E.164 cellular/WhatsApp fallback number, e.g. `+1...` or `+91...`)

### 3. Face Recognition Enrollment (Optional, Windows)

1. Install Python dependencies: `pip install opencv-python numpy`
2. Place YuNet and SFace ONNX models in `backend/voice/models/` (`face_detection_yunet_2023mar.onnx` and `face_recognition_sface_2021dec.onnx`).
3. Enroll owner face photos with:
   ```powershell
   python backend/voice/face_auth.py enroll <photo1.jpg> <photo2.jpg>
   ```
   Embeddings are saved locally to git-ignored `backend/data/private/owner_face_embeddings.json`.

## Build & Run

### 1. Compile & Run Backend

```powershell
cd backend
New-Item -ItemType Directory -Force -Path out | Out-Null
$sources = Get-ChildItem -Path src\main\java -Recurse -Filter *.java | ForEach-Object { $_.FullName }
javac -encoding UTF-8 -cp "lib/*" -d out $sources
java -cp "out;lib/*;src/main/resources" chatbot.ChatbotServer
```

### 2. Run Frontend HUD

```powershell
cd frontend
npm install
npm run dev
```

Open `http://localhost:3030` in your browser.

### 3. Recompile & Launch Security Sentinel (Optional, Windows)

```powershell
C:\Windows\Microsoft.NET\Framework64\v4.0.30319\csc.exe /nologo /optimize /out:backend\voice\JarvisSecuritySentinel.exe /reference:System.Drawing.dll,System.Windows.Forms.dll backend\voice\JarvisSecuritySentinel.cs
```

## Automated Verification

Run the full Java test suite (unit, security, architecture, golden behavior, and differential oracle checks) and TypeScript type-check:

```powershell
cd backend
$main = Get-ChildItem -Path src\main\java -Recurse -Filter *.java | ForEach-Object { $_.FullName }
$test = Get-ChildItem -Path src\test\java -Recurse -Filter *.java | ForEach-Object { $_.FullName }
javac -encoding UTF-8 -cp "lib/*" -d out ($main + $test)
java "-Djarvis.test=true" -cp "out;lib/*;src\test\resources" chatbot.AllTestsRunner

cd ..\frontend
npm run build
```

## Security Controls

- **Zero-Trust Execution (`SecurityGuard`)**: Destructive filesystem actions, unknown/mutating PowerShell, system power actions, closing all apps, workstation lock, and WhatsApp dispatches require explicit single-use confirmation tokens (`approve <token>`), bound to session ID and expiry.
- **Secret & PII Redaction (`SecretFilter`)**: API keys, passwords, cards, PINs, and raw secrets are masked before audit logging (`SecurityGuard`), `ToolRegistry` results, `MemoryHandler` responses, and Gemini function responses.
- **Prompt-Injection Defense**: Live Tavily web search snippets are wrapped in `<untrusted_web_search_data>` with bracket action tags (`[ACTION:...]`) sanitized before prompt assembly.
- **Loopback Isolation (`LocalOnlyFilter`)**: Backend binds to `127.0.0.1:5000`, Next.js binds to `127.0.0.1:3030`, and local API routes enforce `Host`, `Origin`, and `Sec-Fetch-Site` validation plus path-containment checks.
- **Dry-Run Mode**: Start the JVM with `-Djarvis.dryRun=true` (or call `ToolRegistry.getInstance().setDryRun(true)`) to log and inspect tool invocations without executing OS mutations.

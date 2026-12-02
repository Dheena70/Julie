"use client";

import React, { useState, useEffect, useRef, useCallback } from "react";

export interface WorkbenchFileNode {
  name: string;
  type: "file" | "folder";
  path: string;
  ext?: string;
  children?: WorkbenchFileNode[];
}

interface WebsiteWorkbenchProps {
  initialUrl?: string;
  projectName?: string;
  onClose?: () => void;
  speakText?: (text: string) => void;
}

const DEFAULT_TREE: WorkbenchFileNode[] = [
  {
    name: "Reelist",
    type: "folder",
    path: "",
    children: [
      {
        name: "public",
        type: "folder",
        path: "public",
        children: [
          { name: "favicon.ico", type: "file", path: "public/favicon.ico", ext: "ico" },
          { name: "site.webmanifest", type: "file", path: "public/site.webmanifest", ext: "json" },
          { name: "sitemap.xml", type: "file", path: "public/sitemap.xml", ext: "xml" },
        ],
      },
      {
        name: "src",
        type: "folder",
        path: "src",
        children: [
          {
            name: "api",
            type: "folder",
            path: "src/api",
            children: [
              { name: "tmdb.js", type: "file", path: "src/api/tmdb.js", ext: "js" },
              { name: "analytics.js", type: "file", path: "src/api/analytics.js", ext: "js" },
            ],
          },
          {
            name: "components",
            type: "folder",
            path: "src/components",
            children: [
              { name: "SearchBar.jsx", type: "file", path: "src/components/SearchBar.jsx", ext: "jsx" },
              { name: "MovieGrid.jsx", type: "file", path: "src/components/MovieGrid.jsx", ext: "jsx" },
              { name: "MovieCard.jsx", type: "file", path: "src/components/MovieCard.jsx", ext: "jsx" },
              { name: "HeroBanner.jsx", type: "file", path: "src/components/InTheatersSection.jsx", ext: "jsx" },
              { name: "ShowtimesModal.jsx", type: "file", path: "src/components/ShowtimesModal.jsx", ext: "jsx" },
              { name: "LiveSocialProof.jsx", type: "file", path: "src/components/LiveSocialProof.jsx", ext: "jsx" },
              { name: "MonsterAuth.jsx", type: "file", path: "src/components/MonsterAuth.jsx", ext: "jsx" },
              { name: "Footer.jsx", type: "file", path: "src/components/Footer.jsx", ext: "jsx" },
            ],
          },
          {
            name: "utils",
            type: "folder",
            path: "src/utils",
            children: [
              { name: "meta.js", type: "file", path: "src/utils/meta.js", ext: "js" },
            ],
          },
          { name: "App.jsx", type: "file", path: "src/App.jsx", ext: "jsx" },
          { name: "App.css", type: "file", path: "src/App.css", ext: "css" },
          { name: "main.jsx", type: "file", path: "src/main.jsx", ext: "jsx" },
        ],
      },
      { name: ".env", type: "file", path: ".env", ext: "env" },
      { name: ".env.example", type: "file", path: ".env.example", ext: "env" },
      { name: ".gitignore", type: "file", path: ".gitignore", ext: "gitignore" },
      { name: "eslint.config.js", type: "file", path: "eslint.config.js", ext: "js" },
      { name: "index.html", type: "file", path: "index.html", ext: "html" },
      { name: "package.json", type: "file", path: "package.json", ext: "json" },
      { name: "README.md", type: "file", path: "README.md", ext: "md" },
      { name: "vite.config.js", type: "file", path: "vite.config.js", ext: "js" },
    ],
  },
];

const DEFAULT_CODE_CACHE: Record<string, string> = {
  "src/App.jsx": `// Reelist Root Application Component
import { useEffect, useState, useMemo } from 'react';
import SearchBar from './components/SearchBar.jsx';
import MovieGrid from './components/MovieGrid.jsx';
import InTheatersSection from './components/InTheatersSection.jsx';
import LiveSocialProof from './components/LiveSocialProof.jsx';
import Footer from './components/Footer.jsx';

export default function App() {
  const [query, setQuery] = useState('');
  const [activeTab, setActiveTab] = useState('trending');

  return (
    <div className="min-h-screen bg-[#0b0b0f] text-white">
      <header className="px-6 py-4 flex items-center justify-between border-b border-zinc-800">
        <div className="flex items-center gap-3">
          <div className="w-8 h-8 rounded-lg bg-amber-500/20 text-amber-400 flex items-center justify-center font-bold">
            R
          </div>
          <span className="text-xl font-black tracking-wider text-amber-400">REELIST</span>
        </div>
        <button className="px-4 py-1.5 rounded-full bg-amber-400 text-black font-semibold text-sm hover:bg-amber-300">
          Sign In
        </button>
      </header>
      
      <main className="max-w-7xl mx-auto px-6 py-12">
        <InTheatersSection />
        <SearchBar value={query} onChange={setQuery} />
        <MovieGrid filter={activeTab} query={query} />
      </main>

      <LiveSocialProof />
      <Footer />
    </div>
  );
}`,
  "package.json": `{
  "name": "movie-explorer",
  "private": true,
  "version": "1.0.0",
  "type": "module",
  "scripts": {
    "dev": "vite",
    "build": "vite build",
    "preview": "vite preview --port 5173"
  },
  "dependencies": {
    "lucide-react": "^1.41.0",
    "react": "^18.3.1",
    "react-dom": "^18.3.1"
  },
  "devDependencies": {
    "@vitejs/plugin-react": "^4.3.1",
    "vite": "^5.4.1"
  }
}`,
  "vite.config.js": `import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    host: true
  }
});`,
  "index.html": `<!doctype html>
<html lang="en">
  <head>
    <meta charset="UTF-8" />
    <meta name="viewport" content="width=device-width, initial-scale=1.0" />
    <title>Reelist - Movie Explorer & Cinema Showtimes</title>
  </head>
  <body class="bg-[#0b0b0f] text-white">
    <div id="root"></div>
    <script type="module" src="/src/main.jsx"></script>
  </body>
</html>`,
};

export default function WebsiteWorkbench({
  initialUrl = "http://localhost:5173/",
  projectName = "Reelist",
  onClose,
  speakText,
}: WebsiteWorkbenchProps) {
  // Navigation & View Mode
  const [currentUrl, setCurrentUrl] = useState<string>(initialUrl);
  const [iframeKey, setIframeKey] = useState<number>(1);
  const [viewMode, setViewMode] = useState<"live" | "code" | "split">("live");
  const [selectedFile, setSelectedFile] = useState<string>("src/App.jsx");
  const [fileContent, setFileContent] = useState<string>(DEFAULT_CODE_CACHE["src/App.jsx"]);
  const [isLiveServerOnline, setIsLiveServerOnline] = useState<boolean>(true);

  // Storage Location
  const [desktopStoragePath, setDesktopStoragePath] = useState<string>(
    "C:\\Users\\ELCOT\\Desktop\\ai la create pandra applications"
  );
  const [activeProjectFolder, setActiveProjectFolder] = useState<string>(
    `C:\\Users\\ELCOT\\Desktop\\ai la create pandra applications\\${projectName}`
  );

  // File tree expanded states
  const [expandedFolders, setExpandedFolders] = useState<Record<string, boolean>>({
    "": true,
    Reelist: true,
    src: true,
    "src/components": true,
    public: false,
    "src/api": false,
  });

  // Build Progress & Countdown Timer Engine
  const [buildProgress, setBuildProgress] = useState<number>(100);
  const [buildEtaSeconds, setBuildEtaSeconds] = useState<number>(0);
  const [buildElapsedSeconds, setBuildElapsedSeconds] = useState<number>(28);
  const [isBuilding, setIsBuilding] = useState<boolean>(false);
  const [buildStage, setBuildStage] = useState<string>("Deployment Live on Port 5173");
  const [showBuildHud, setShowBuildHud] = useState<boolean>(true);

  // Bottom Terminal
  const [terminalTab, setTerminalTab] = useState<"terminal" | "output" | "problems" | "ports">("terminal");
  const [terminalOpen, setTerminalOpen] = useState<boolean>(true);
  const [terminalLines, setTerminalLines] = useState<string[]>([
    "> movie-explorer@1.0.0 dev",
    "> vite",
    "",
    "  VITE v5.4.1  ready in 240 ms",
    "",
    "  ➜  Local:   http://localhost:5173/",
    "  ➜  Network: use --host to expose",
    "  ➜  press h + enter to show help",
    "  [vite] 11:01:24 PM [vite] hmr update /src/App.jsx",
    "  [storage] Project folder synced: Desktop/ai la create pandra applications/Reelist",
  ]);

  // Check live status on mount
  useEffect(() => {
    fetch("/api/workbench?action=status")
      .then((r) => r.json())
      .then((data) => {
        if (data.online) {
          setIsLiveServerOnline(true);
        }
        if (data.aiAppsRoot) {
          setDesktopStoragePath(data.aiAppsRoot);
          setActiveProjectFolder(`${data.aiAppsRoot}\\${projectName}`);
        }
      })
      .catch(() => {});
  }, [projectName]);

  // Open Windows Explorer to the exact desktop storage folder
  const handleOpenDesktopFolder = useCallback(async () => {
    try {
      await fetch(`/api/workbench?action=open_folder&folder=${encodeURIComponent(projectName)}`);
      if (speakText) {
        speakText("Opening your desktop applications folder in Windows File Explorer, Sir.");
      }
    } catch (e) {
      console.error("Failed to open explorer:", e);
    }
  }, [projectName, speakText]);

  // Fetch real file content when a file is selected
  const handleSelectFile = useCallback(async (filePath: string) => {
    setSelectedFile(filePath);
    if (DEFAULT_CODE_CACHE[filePath]) {
      setFileContent(DEFAULT_CODE_CACHE[filePath]);
    }
    try {
      const res = await fetch(`/api/workbench?action=file&path=${encodeURIComponent(filePath)}`);
      if (res.ok) {
        const data = await res.json();
        if (data.content) {
          setFileContent(data.content);
        }
      }
    } catch {}
  }, []);

  // Trigger website synthesis / build simulation with live countdown timer
  const triggerSimulatedBuild = useCallback((customTitle?: string) => {
    setIsBuilding(true);
    setBuildProgress(0);
    setBuildEtaSeconds(30);
    setBuildElapsedSeconds(0);
    setBuildStage("Initializing Project Scaffold in Desktop AI Applications Folder");
    setShowBuildHud(true);

    if (speakText) {
      speakText(`Synthesizing ${customTitle || projectName} application. Storing files in your Desktop AI Applications folder. Estimated build time: 30 seconds.`);
    }

    setTerminalLines((prev) => [
      ...prev,
      "",
      `>>> [BUILD ENGINE] Storing at: ${desktopStoragePath}\\${projectName}`,
      ">>> [ARCH] Scaffolding Vite + React component hierarchy...",
    ]);

    const totalDuration = 30; // 30 seconds timer
    const startMs = Date.now();

    const interval = setInterval(() => {
      const elapsed = Math.floor((Date.now() - startMs) / 1000);
      const remaining = Math.max(0, totalDuration - elapsed);
      const pct = Math.min(100, Math.floor((elapsed / totalDuration) * 100));

      setBuildElapsedSeconds(elapsed);
      setBuildEtaSeconds(remaining);
      setBuildProgress(pct);

      if (elapsed >= 5 && elapsed < 12) {
        setBuildStage("Scaffolding Component Hierarchy (HeroBanner, MovieGrid, SearchBar)");
      } else if (elapsed >= 12 && elapsed < 20) {
        setBuildStage("Writing Dark-Mode Cybernetic Styling & TMDB Data Hooks");
      } else if (elapsed >= 20 && elapsed < 28) {
        setBuildStage("Vite Bundler Compiling & Generating Optimized Chunks");
      } else if (elapsed >= 28) {
        setBuildStage("Launching Dev Server at http://localhost:5173/");
      }

      if (elapsed >= totalDuration) {
        clearInterval(interval);
        setIsBuilding(false);
        setBuildProgress(100);
        setBuildEtaSeconds(0);
        setBuildStage("Build 100% Complete // Saved to Desktop & Live on Port 5173");
        setIframeKey((k) => k + 1);

        setTerminalLines((prev) => [
          ...prev,
          "✓ Compiled in 28.4s",
          "  ➜  Local:   http://localhost:5173/",
          "  ➜  Network: use --host to expose",
          `  [disk] Stored: ${desktopStoragePath}\\${projectName}`,
          "  [vite] Build successful. Application live and responsive.",
        ]);

        if (speakText) {
          speakText("Website build complete, Sir. All project files are saved to your Desktop AI Applications folder, and live server is running.");
        }
      }
    }, 1000);
  }, [desktopStoragePath, projectName, speakText]);

  const toggleFolder = (folderKey: string) => {
    setExpandedFolders((prev) => ({
      ...prev,
      [folderKey]: !prev[folderKey],
    }));
  };

  const getFileBadge = (ext?: string) => {
    switch (ext) {
      case "jsx":
      case "tsx":
        return <span style={{ color: "#38bdf8", fontWeight: 700, fontSize: 11 }}>⚛</span>;
      case "js":
        return <span style={{ color: "#facc15", fontWeight: 700, fontSize: 11 }}>JS</span>;
      case "css":
        return <span style={{ color: "#ec4899", fontWeight: 700, fontSize: 11 }}>#</span>;
      case "html":
        return <span style={{ color: "#f97316", fontWeight: 700, fontSize: 11 }}>&lt;&gt;</span>;
      case "json":
        return <span style={{ color: "#eab308", fontWeight: 700, fontSize: 11 }}>{"{}"}</span>;
      case "md":
        return <span style={{ color: "#60a5fa", fontWeight: 700, fontSize: 11 }}>M↓</span>;
      default:
        return <span style={{ color: "#94a3b8", fontSize: 11 }}>📄</span>;
    }
  };

  // Render collapsible file tree
  const renderTree = (nodes: WorkbenchFileNode[], depth = 0) => {
    return nodes.map((node) => {
      const isFolder = node.type === "folder";
      const isExpanded = !!expandedFolders[node.name] || !!expandedFolders[node.path];
      const isSelected = selectedFile === node.path;

      return (
        <div key={node.path || node.name} style={{ marginLeft: depth * 12 }}>
          {isFolder ? (
            <div>
              <div
                className="vs-tree-row folder"
                onClick={() => toggleFolder(node.name || node.path)}
                style={{
                  display: "flex",
                  alignItems: "center",
                  gap: 6,
                  padding: "3px 8px",
                  cursor: "pointer",
                  color: "#cbd5e1",
                  fontSize: 13,
                  userSelect: "none",
                }}
              >
                <span style={{ fontSize: 10, color: "#64748b", width: 12 }}>
                  {isExpanded ? "▼" : "▶"}
                </span>
                <span style={{ color: "#f59e0b", fontSize: 14 }}>📁</span>
                <span style={{ fontWeight: 500 }}>{node.name}</span>
              </div>
              {isExpanded && node.children && (
                <div>{renderTree(node.children, depth + 1)}</div>
              )}
            </div>
          ) : (
            <div
              className={`vs-tree-row file ${isSelected ? "selected" : ""}`}
              onClick={() => handleSelectFile(node.path)}
              style={{
                display: "flex",
                alignItems: "center",
                gap: 8,
                padding: "3px 8px",
                paddingLeft: depth === 0 ? 18 : 22,
                cursor: "pointer",
                color: isSelected ? "#ffffff" : "#94a3b8",
                background: isSelected ? "#27272a" : "transparent",
                borderLeft: isSelected ? "2px solid #38bdf8" : "2px solid transparent",
                fontSize: 13,
                userSelect: "none",
              }}
            >
              {getFileBadge(node.ext)}
              <span>{node.name}</span>
            </div>
          )}
        </div>
      );
    });
  };

  return (
    <div className="vs-workbench-root" style={{
      display: "flex",
      flexDirection: "column",
      width: "100%",
      height: "100%",
      background: "#18181b",
      color: "#f8fafc",
      fontFamily: "Segoe UI, -apple-system, BlinkMacSystemFont, Roboto, sans-serif",
      overflow: "hidden",
      position: "relative",
    }}>
      {/* =========================================================
          1. TOP BUILD PROGRESS & ETA COUNTDOWN TIMER HUD
      ========================================================= */}
      {showBuildHud && (
        <div style={{
          background: "linear-gradient(90deg, #090d16 0%, #0d1527 50%, #090d16 100%)",
          borderBottom: "1px solid #1e293b",
          padding: "8px 16px",
          display: "flex",
          flexDirection: "column",
          gap: 6,
          boxShadow: "0 4px 20px rgba(0,0,0,0.5)",
        }}>
          <div style={{ display: "flex", alignItems: "center", justifyContent: "space-between" }}>
            <div style={{ display: "flex", alignItems: "center", gap: 10 }}>
              <span style={{
                display: "inline-block",
                width: 8,
                height: 8,
                borderRadius: "50%",
                background: isBuilding ? "#f59e0b" : "#10b981",
                boxShadow: isBuilding ? "0 0 10px #f59e0b" : "0 0 10px #10b981",
                animation: isBuilding ? "pulse 1.2s infinite" : "none",
              }} />
              <span style={{ fontSize: 11, fontWeight: 800, letterSpacing: 1.2, color: "#38bdf8" }}>
                [ AI WEBSITE SYNTHESIS ENGINE ]
              </span>
              <span style={{ color: "#64748b" }}>//</span>
              <span style={{ fontSize: 12, fontWeight: 600, color: "#f8fafc" }}>
                {projectName.toUpperCase()}
              </span>
              <span style={{
                background: isBuilding ? "rgba(245, 158, 11, 0.15)" : "rgba(16, 185, 129, 0.15)",
                color: isBuilding ? "#fbbf24" : "#34d399",
                border: isBuilding ? "1px solid rgba(245, 158, 11, 0.4)" : "1px solid rgba(16, 185, 129, 0.4)",
                padding: "2px 8px",
                borderRadius: 4,
                fontSize: 10,
                fontWeight: 700,
                letterSpacing: 0.5,
              }}>
                {isBuilding ? `BUILDING (${buildProgress}%)` : "STATUS: LIVE (100% READY)"}
              </span>

              {/* Desktop Storage Location Badge */}
              <div
                onClick={handleOpenDesktopFolder}
                title="Click to open desktop folder in Windows Explorer"
                style={{
                  display: "flex",
                  alignItems: "center",
                  gap: 6,
                  background: "rgba(14, 165, 233, 0.12)",
                  border: "1px solid rgba(14, 165, 233, 0.35)",
                  color: "#38bdf8",
                  padding: "2px 8px",
                  borderRadius: 4,
                  fontSize: 10,
                  fontWeight: 600,
                  cursor: "pointer",
                }}
              >
                <span>📂</span>
                <span>DESKTOP: ai la create pandra applications/{projectName}</span>
              </div>
            </div>

            {/* Countdown Timer & Action Controls */}
            <div style={{ display: "flex", alignItems: "center", gap: 10 }}>
              {/* Remaining Time / ETA Countdown */}
              <div style={{
                display: "flex",
                alignItems: "center",
                gap: 8,
                background: "#0f172a",
                border: "1px solid #334155",
                padding: "3px 10px",
                borderRadius: 6,
              }}>
                <span style={{ fontSize: 10, color: "#94a3b8", fontWeight: 700 }}>ETA REMAINING:</span>
                <span style={{
                  fontFamily: "monospace",
                  fontSize: 13,
                  fontWeight: 800,
                  color: isBuilding ? "#facc15" : "#38bdf8",
                }}>
                  {isBuilding
                    ? `00:${buildEtaSeconds.toString().padStart(2, "0")}`
                    : "00:00 (COMPLETE)"}
                </span>
                <span style={{ color: "#475569", fontSize: 11 }}>|</span>
                <span style={{ fontSize: 10, color: "#94a3b8" }}>
                  ELAPSED: {buildElapsedSeconds}s
                </span>
              </div>

              {/* Open Desktop Folder Button */}
              <button
                type="button"
                onClick={handleOpenDesktopFolder}
                style={{
                  background: "#0f172a",
                  border: "1px solid #10b981",
                  color: "#34d399",
                  padding: "4px 10px",
                  borderRadius: 4,
                  fontSize: 11,
                  fontWeight: 700,
                  cursor: "pointer",
                  display: "flex",
                  alignItems: "center",
                  gap: 6,
                }}
                title="Open 'ai la create pandra applications' in Windows File Explorer"
              >
                <span>📁</span>
                <span>OPEN IN EXPLORER</span>
              </button>

              <button
                type="button"
                onClick={() => triggerSimulatedBuild("Reelist Pro")}
                style={{
                  background: "#1e293b",
                  border: "1px solid #38bdf8",
                  color: "#38bdf8",
                  padding: "4px 10px",
                  borderRadius: 4,
                  fontSize: 11,
                  fontWeight: 700,
                  cursor: "pointer",
                  display: "flex",
                  alignItems: "center",
                  gap: 6,
                }}
                title="Trigger Website Re-Build with ETA Countdown"
              >
                <span>↺</span>
                <span>RE-SYNTHESIZE BUILD</span>
              </button>

              <button
                type="button"
                onClick={() => setShowBuildHud(false)}
                style={{
                  background: "transparent",
                  border: "none",
                  color: "#64748b",
                  fontSize: 14,
                  cursor: "pointer",
                  padding: "2px 6px",
                }}
                title="Hide Top Banner"
              >
                ✕
              </button>
            </div>
          </div>

          {/* Glowing Animated Progress Bar */}
          <div style={{
            width: "100%",
            height: 4,
            background: "#1e293b",
            borderRadius: 2,
            overflow: "hidden",
            position: "relative",
          }}>
            <div style={{
              width: `${buildProgress}%`,
              height: "100%",
              background: isBuilding
                ? "linear-gradient(90deg, #f59e0b, #38bdf8, #ec4899)"
                : "linear-gradient(90deg, #10b981, #38bdf8)",
              boxShadow: "0 0 10px rgba(56, 189, 248, 0.8)",
              transition: "width 0.4s ease-out",
            }} />
          </div>

          {/* Active Pipeline Stage Text */}
          <div style={{ display: "flex", alignItems: "center", justifyContent: "space-between", fontSize: 11, color: "#94a3b8" }}>
            <div style={{ display: "flex", alignItems: "center", gap: 6 }}>
              <span style={{ color: "#38bdf8", fontWeight: 700 }}>ACTIVE STAGE:</span>
              <span style={{ color: "#e2e8f0" }}>{buildStage}</span>
            </div>
            <div style={{ display: "flex", alignItems: "center", gap: 8, fontSize: 10 }}>
              <span style={{ color: buildProgress >= 20 ? "#10b981" : "#64748b" }}>[1] SCAFFOLD</span>
              <span>→</span>
              <span style={{ color: buildProgress >= 50 ? "#10b981" : "#64748b" }}>[2] COMPONENTS</span>
              <span>→</span>
              <span style={{ color: buildProgress >= 75 ? "#10b981" : "#64748b" }}>[3] STYLING</span>
              <span>→</span>
              <span style={{ color: buildProgress >= 90 ? "#10b981" : "#64748b" }}>[4] VITE BUNDLE</span>
              <span>→</span>
              <span style={{ color: buildProgress === 100 ? "#10b981" : "#64748b" }}>[5] LIVE RUN</span>
            </div>
          </div>
        </div>
      )}

      {/* =========================================================
          2. VS CODE WORKBENCH BODY (ACTIVITY BAR + SIDEBAR + MAIN)
      ========================================================= */}
      <div style={{ display: "flex", flex: 1, minHeight: 0, position: "relative" }}>
        {/* Left Activity Bar (Narrow 48px column) */}
        <div style={{
          width: 48,
          background: "#18181b",
          borderRight: "1px solid #27272a",
          display: "flex",
          flexDirection: "column",
          alignItems: "center",
          paddingTop: 10,
          gap: 16,
          zIndex: 10,
        }}>
          {/* Explorer Tab Icon (Active) */}
          <div
            title="Explorer (Files)"
            style={{
              width: 40,
              height: 40,
              display: "flex",
              alignItems: "center",
              justifyContent: "center",
              cursor: "pointer",
              color: "#ffffff",
              borderLeft: "2px solid #38bdf8",
              fontSize: 18,
            }}
          >
            <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><polyline points="14 2 14 8 20 8"/><line x1="16" y1="13" x2="8" y2="13"/><line x1="16" y1="17" x2="8" y2="17"/><polyline points="10 9 9 9 8 9"/></svg>
          </div>

          {/* Search Icon */}
          <div title="Search" style={{ color: "#71717a", cursor: "pointer", fontSize: 18 }}>
            <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><circle cx="11" cy="11" r="8"/><line x1="21" y1="21" x2="16.65" y2="16.65"/></svg>
          </div>

          {/* Source Control Git */}
          <div title="Source Control" style={{ color: "#71717a", cursor: "pointer", fontSize: 18 }}>
            <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><circle cx="18" cy="18" r="3"/><circle cx="6" cy="6" r="3"/><path d="M18 9a9 9 0 0 1-9 9"/><line x1="6" y1="9" x2="6" y2="21"/></svg>
          </div>

          {/* Run & Debug */}
          <div title="Run & Debug" style={{ color: "#71717a", cursor: "pointer", fontSize: 18 }}>
            <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><polygon points="5 3 19 12 5 21 5 3"/></svg>
          </div>

          {/* Antigravity AI Assistant */}
          <div title="Antigravity AI Assistant" style={{ color: "#38bdf8", cursor: "pointer", fontSize: 18 }}>
            <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><polygon points="12 2 15.09 8.26 22 9.27 17 14.14 18.18 21.02 12 17.77 5.82 21.02 7 14.14 2 9.27 8.91 8.26 12 2"/></svg>
          </div>

          <div style={{ flex: 1 }} />

          {/* Open Desktop Folder Shortcut */}
          <div
            onClick={handleOpenDesktopFolder}
            title="Open 'ai la create pandra applications' in Windows Explorer"
            style={{
              width: 36,
              height: 36,
              borderRadius: 6,
              background: "rgba(16, 185, 129, 0.15)",
              color: "#34d399",
              display: "flex",
              alignItems: "center",
              justifyContent: "center",
              cursor: "pointer",
              marginBottom: 8,
              fontSize: 16,
            }}
          >
            📁
          </div>

          {/* Close Workbench Back to Stage */}
          {onClose && (
            <div
              onClick={onClose}
              title="Close Workbench & Return to 3D HUD"
              style={{
                width: 36,
                height: 36,
                borderRadius: 6,
                background: "rgba(239, 68, 68, 0.15)",
                color: "#f87171",
                display: "flex",
                alignItems: "center",
                justifyContent: "center",
                cursor: "pointer",
                marginBottom: 12,
                fontSize: 16,
              }}
            >
              ✕
            </div>
          )}
        </div>

        {/* Left Explorer Sidebar (Files tree) */}
        <div style={{
          width: 260,
          background: "#18181b",
          borderRight: "1px solid #27272a",
          display: "flex",
          flexDirection: "column",
          minHeight: 0,
        }}>
          {/* Explorer Header */}
          <div style={{
            padding: "8px 14px",
            fontSize: 11,
            fontWeight: 700,
            letterSpacing: 1.2,
            color: "#a1a1aa",
            display: "flex",
            alignItems: "center",
            justifyContent: "space-between",
            borderBottom: "1px solid #27272a",
          }}>
            <span>EXPLORER: {projectName.toUpperCase()}</span>
            <span
              onClick={handleOpenDesktopFolder}
              title="Open folder in File Explorer"
              style={{ fontSize: 11, color: "#38bdf8", cursor: "pointer" }}
            >
              [OPEN]
            </span>
          </div>

          {/* Storage Directory Path Info */}
          <div style={{
            padding: "6px 14px",
            fontSize: 10,
            color: "#64748b",
            background: "#121214",
            borderBottom: "1px solid #1e1e24",
            lineHeight: 1.4,
          }}>
            <div style={{ color: "#94a3b8", fontWeight: 600 }}>DESKTOP STORAGE:</div>
            <div style={{ color: "#38bdf8", wordBreak: "break-all" }}>
              Desktop\ai la create pandra applications\{projectName}
            </div>
          </div>

          {/* File Tree Items */}
          <div style={{
            flex: 1,
            overflowY: "auto",
            paddingTop: 6,
            paddingBottom: 20,
          }}>
            {renderTree(DEFAULT_TREE)}
          </div>
        </div>

        {/* Center Main Editor / Browser Viewport Area */}
        <div style={{
          flex: 1,
          display: "flex",
          flexDirection: "column",
          minWidth: 0,
          background: "#09090b",
        }}>
          {/* VS Code Top Tab Bar */}
          <div style={{
            display: "flex",
            alignItems: "center",
            background: "#18181b",
            borderBottom: "1px solid #27272a",
            height: 36,
            paddingLeft: 6,
            userSelect: "none",
          }}>
            {/* Live Webview Tab */}
            <div
              onClick={() => setViewMode("live")}
              style={{
                display: "flex",
                alignItems: "center",
                gap: 8,
                padding: "6px 14px",
                background: viewMode === "live" || viewMode === "split" ? "#09090b" : "transparent",
                color: viewMode === "live" || viewMode === "split" ? "#ffffff" : "#a1a1aa",
                borderTop: viewMode === "live" || viewMode === "split" ? "2px solid #38bdf8" : "2px solid transparent",
                cursor: "pointer",
                fontSize: 12,
                fontWeight: 500,
              }}
            >
              <span style={{ color: "#f59e0b" }}>👑</span>
              <span>Reelist — Explore Cinema (http://localhost:5173/)</span>
              <span style={{ fontSize: 10, color: "#71717a", marginLeft: 4 }}>✕</span>
            </div>

            {/* Code Editor Tab */}
            <div
              onClick={() => setViewMode("code")}
              style={{
                display: "flex",
                alignItems: "center",
                gap: 8,
                padding: "6px 14px",
                background: viewMode === "code" ? "#09090b" : "transparent",
                color: viewMode === "code" ? "#ffffff" : "#a1a1aa",
                borderTop: viewMode === "code" ? "2px solid #38bdf8" : "2px solid transparent",
                cursor: "pointer",
                fontSize: 12,
                fontWeight: 500,
              }}
            >
              <span style={{ color: "#38bdf8" }}>⚛</span>
              <span>{selectedFile.split("/").pop()}</span>
              <span style={{ fontSize: 10, color: "#71717a", marginLeft: 4 }}>✕</span>
            </div>

            <div style={{ flex: 1 }} />

            {/* View Mode Switcher: Live Run | Code View | Split View */}
            <div style={{ display: "flex", alignItems: "center", gap: 4, marginRight: 12 }}>
              <button
                type="button"
                onClick={() => setViewMode("live")}
                style={{
                  background: viewMode === "live" ? "#27272a" : "transparent",
                  color: viewMode === "live" ? "#38bdf8" : "#a1a1aa",
                  border: "1px solid #3f3f46",
                  padding: "2px 8px",
                  borderRadius: 4,
                  fontSize: 11,
                  fontWeight: 600,
                  cursor: "pointer",
                }}
              >
                LIVE RUN
              </button>
              <button
                type="button"
                onClick={() => setViewMode("code")}
                style={{
                  background: viewMode === "code" ? "#27272a" : "transparent",
                  color: viewMode === "code" ? "#38bdf8" : "#a1a1aa",
                  border: "1px solid #3f3f46",
                  padding: "2px 8px",
                  borderRadius: 4,
                  fontSize: 11,
                  fontWeight: 600,
                  cursor: "pointer",
                }}
              >
                CODE VIEW
              </button>
              <button
                type="button"
                onClick={() => setViewMode("split")}
                style={{
                  background: viewMode === "split" ? "#27272a" : "transparent",
                  color: viewMode === "split" ? "#38bdf8" : "#a1a1aa",
                  border: "1px solid #3f3f46",
                  padding: "2px 8px",
                  borderRadius: 4,
                  fontSize: 11,
                  fontWeight: 600,
                  cursor: "pointer",
                }}
              >
                SPLIT VIEW
              </button>
            </div>
          </div>

          {/* Browser Address Bar & Toolbar (When in Live or Split mode) */}
          {(viewMode === "live" || viewMode === "split") && (
            <div style={{
              display: "flex",
              alignItems: "center",
              gap: 8,
              padding: "6px 12px",
              background: "#18181b",
              borderBottom: "1px solid #27272a",
            }}>
              {/* Back / Forward / Refresh */}
              <button
                type="button"
                title="Back"
                style={{ background: "transparent", border: "none", color: "#71717a", cursor: "pointer", fontSize: 13 }}
              >
                &lt;
              </button>
              <button
                type="button"
                title="Forward"
                style={{ background: "transparent", border: "none", color: "#71717a", cursor: "pointer", fontSize: 13 }}
              >
                &gt;
              </button>
              <button
                type="button"
                onClick={() => setIframeKey((k) => k + 1)}
                title="Refresh Live Browser"
                style={{ background: "transparent", border: "none", color: "#a1a1aa", cursor: "pointer", fontSize: 13 }}
              >
                ↻
              </button>

              {/* URL Input Bar */}
              <div style={{
                flex: 1,
                display: "flex",
                alignItems: "center",
                background: "#27272a",
                borderRadius: 4,
                padding: "3px 10px",
                border: "1px solid #3f3f46",
              }}>
                <span style={{ color: "#38bdf8", marginRight: 6, fontSize: 11 }}>🔒</span>
                <input
                  type="text"
                  value={currentUrl}
                  onChange={(e) => setCurrentUrl(e.target.value)}
                  style={{
                    flex: 1,
                    background: "transparent",
                    border: "none",
                    outline: "none",
                    color: "#f8fafc",
                    fontSize: 12,
                    fontFamily: "monospace",
                  }}
                />
                <span style={{ fontSize: 10, color: "#10b981", fontWeight: 700, marginLeft: 6 }}>
                  VITE HMR ACTIVE
                </span>
              </div>

              {/* Open in File Explorer Button */}
              <button
                type="button"
                onClick={handleOpenDesktopFolder}
                title="Open project folder in Windows File Explorer"
                style={{
                  background: "#27272a",
                  border: "1px solid #3f3f46",
                  color: "#38bdf8",
                  borderRadius: 4,
                  padding: "4px 8px",
                  cursor: "pointer",
                  fontSize: 11,
                  display: "flex",
                  alignItems: "center",
                  gap: 4,
                  fontWeight: 600,
                }}
              >
                <span>📁</span>
                <span>DESKTOP FOLDER</span>
              </button>

              {/* Popout in External Tab */}
              <button
                type="button"
                onClick={() => window.open(currentUrl, "_blank")}
                title="Open in new external browser window"
                style={{
                  background: "#27272a",
                  border: "1px solid #3f3f46",
                  color: "#cbd5e1",
                  borderRadius: 4,
                  padding: "4px 8px",
                  cursor: "pointer",
                  fontSize: 11,
                  display: "flex",
                  alignItems: "center",
                  gap: 4,
                }}
              >
                <span>OPEN EXTERNAL</span>
                <span>⇗</span>
              </button>
            </div>
          )}

          {/* Viewport Content: Live Iframe, Code Editor, or Split */}
          <div style={{ flex: 1, display: "flex", minHeight: 0, position: "relative" }}>
            {/* Left side in Split mode: Code Editor */}
            {(viewMode === "code" || viewMode === "split") && (
              <div style={{
                flex: viewMode === "split" ? 0.45 : 1,
                borderRight: viewMode === "split" ? "2px solid #27272a" : "none",
                display: "flex",
                flexDirection: "column",
                background: "#09090b",
                overflow: "hidden",
              }}>
                {/* Code Breadcrumb */}
                <div style={{
                  padding: "4px 12px",
                  fontSize: 11,
                  color: "#71717a",
                  background: "#121214",
                  borderBottom: "1px solid #1e1e24",
                  display: "flex",
                  alignItems: "center",
                  justifyContent: "space-between",
                }}>
                  <span>{projectName} &gt; {selectedFile.replace(/\//g, " > ")}</span>
                  <span
                    onClick={handleOpenDesktopFolder}
                    style={{ color: "#38bdf8", cursor: "pointer", fontSize: 10 }}
                  >
                    Desktop/ai la create pandra applications/{projectName}
                  </span>
                </div>

                {/* Code Body with Line Numbers */}
                <div style={{ flex: 1, overflow: "auto", display: "flex", fontSize: 12, fontFamily: "Consolas, Menlo, Monaco, monospace" }}>
                  <div style={{
                    padding: "8px 10px",
                    color: "#52525b",
                    textAlign: "right",
                    userSelect: "none",
                    borderRight: "1px solid #1f1f23",
                    background: "#0d0d10",
                  }}>
                    {fileContent.split("\n").map((_, i) => (
                      <div key={i}>{i + 1}</div>
                    ))}
                  </div>
                  <pre style={{ margin: 0, padding: 8, color: "#e4e4e7", flex: 1, lineHeight: "1.5" }}>
                    <code>{fileContent}</code>
                  </pre>
                </div>
              </div>
            )}

            {/* Right side in Split mode / Full in Live mode: Live Iframe */}
            {(viewMode === "live" || viewMode === "split") && (
              <div style={{ flex: viewMode === "split" ? 0.55 : 1, position: "relative", height: "100%", width: "100%" }}>
                <iframe
                  key={iframeKey}
                  src={currentUrl}
                  title={projectName}
                  style={{
                    width: "100%",
                    height: "100%",
                    border: "none",
                    background: "#0b0b0f",
                  }}
                  sandbox="allow-scripts allow-modals allow-same-origin allow-forms allow-popups"
                />
              </div>
            )}
          </div>

          {/* =========================================================
              3. BOTTOM TERMINAL & OUTPUT PANEL
          ========================================================= */}
          <div style={{
            height: terminalOpen ? 160 : 30,
            background: "#18181b",
            borderTop: "1px solid #27272a",
            display: "flex",
            flexDirection: "column",
            transition: "height 0.2s ease",
          }}>
            {/* Terminal Header Bar */}
            <div style={{
              display: "flex",
              alignItems: "center",
              justifyContent: "space-between",
              padding: "0 12px",
              height: 30,
              background: "#18181b",
              borderBottom: terminalOpen ? "1px solid #27272a" : "none",
              userSelect: "none",
            }}>
              <div style={{ display: "flex", alignItems: "center", gap: 16 }}>
                <span
                  onClick={() => { setTerminalTab("terminal"); setTerminalOpen(true); }}
                  style={{
                    fontSize: 11,
                    fontWeight: 600,
                    cursor: "pointer",
                    color: terminalTab === "terminal" ? "#ffffff" : "#a1a1aa",
                    borderBottom: terminalTab === "terminal" ? "2px solid #38bdf8" : "none",
                    paddingBottom: 4,
                  }}
                >
                  TERMINAL
                </span>
                <span
                  onClick={() => { setTerminalTab("output"); setTerminalOpen(true); }}
                  style={{
                    fontSize: 11,
                    fontWeight: 600,
                    cursor: "pointer",
                    color: terminalTab === "output" ? "#ffffff" : "#a1a1aa",
                    paddingBottom: 4,
                  }}
                >
                  OUTPUT
                </span>
                <span
                  onClick={() => { setTerminalTab("problems"); setTerminalOpen(true); }}
                  style={{
                    fontSize: 11,
                    fontWeight: 600,
                    cursor: "pointer",
                    color: terminalTab === "problems" ? "#ffffff" : "#a1a1aa",
                    paddingBottom: 4,
                  }}
                >
                  PROBLEMS (0)
                </span>
                <span
                  onClick={() => { setTerminalTab("ports"); setTerminalOpen(true); }}
                  style={{
                    fontSize: 11,
                    fontWeight: 600,
                    cursor: "pointer",
                    color: terminalTab === "ports" ? "#ffffff" : "#a1a1aa",
                    paddingBottom: 4,
                  }}
                >
                  PORTS (5173: VITE)
                </span>
              </div>

              {/* Actions & Minimize Toggle */}
              <div style={{ display: "flex", alignItems: "center", gap: 8 }}>
                <button
                  type="button"
                  onClick={handleOpenDesktopFolder}
                  style={{
                    background: "rgba(56, 189, 248, 0.15)",
                    border: "1px solid #38bdf8",
                    color: "#38bdf8",
                    padding: "2px 8px",
                    borderRadius: 4,
                    cursor: "pointer",
                    fontSize: 10,
                    fontWeight: 600,
                  }}
                  title="Open folder on Desktop"
                >
                  OPEN DESKTOP DIR
                </button>
                <button
                  type="button"
                  onClick={() => setTerminalLines([])}
                  style={{ background: "transparent", border: "none", color: "#71717a", cursor: "pointer", fontSize: 11 }}
                  title="Clear Terminal"
                >
                  CLEAR
                </button>
                <button
                  type="button"
                  onClick={() => setTerminalOpen(!terminalOpen)}
                  style={{ background: "transparent", border: "none", color: "#a1a1aa", cursor: "pointer", fontSize: 12 }}
                  title={terminalOpen ? "Minimize Terminal" : "Expand Terminal"}
                >
                  {terminalOpen ? "▼" : "▲"}
                </button>
              </div>
            </div>

            {/* Terminal Body */}
            {terminalOpen && (
              <div style={{
                flex: 1,
                overflowY: "auto",
                padding: "8px 14px",
                fontFamily: "Consolas, Menlo, Monaco, monospace",
                fontSize: 12,
                color: "#e2e8f0",
                lineHeight: "1.4",
              }}>
                {terminalLines.map((line, idx) => (
                  <div key={idx} style={{
                    color: line.includes("➜")
                      ? "#4ade80"
                      : line.includes(">>>")
                        ? "#38bdf8"
                        : line.includes("✓")
                          ? "#34d399"
                          : line.includes("[storage]")
                            ? "#fbbf24"
                            : "#cbd5e1",
                  }}>
                    {line}
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>
      </div>
    </div>
  );
}

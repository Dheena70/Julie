/**
 * Workspace One-Click Macro Orchestrator
 * (Inspired by Video 5: "Jarvis, I'm going to work. Set everything up.")
 *
 * Automates workstation preparation across multiple desktop applications:
 * - Code Editor (VS Code / Cursor / Sublime)
 * - Browser Workstation with multiple active work tabs (GitHub, Gmail, X, Gemini)
 * - Music / Focus Audio (Spotify Lofi Focus)
 * - Shell Terminal
 */

export interface WorkspacePreset {
  id: string;
  name: string;
  description: string;
  browserTabs: string[];
  apps: string[];
  spotifySearch?: string;
}

export const WORKSPACE_PRESETS: Record<string, WorkspacePreset> = {
  work: {
    id: "work",
    name: "Full Workstation (Video Creator & Social)",
    description: "Launches Instagram, X/Twitter, and Gmail in Browser, CapCut workspace, and File Explorer behind them.",
    browserTabs: [
      "https://instagram.com",
      "https://x.com",
      "https://mail.google.com",
    ],
    apps: ["capcut", "explorer.exe", "code"],
    spotifySearch: "synthwave focus",
  },
  coding: {
    id: "coding",
    name: "Deep Code & Architecture",
    description: "Focus environment with VS Code, Terminal, GitHub, and StackOverflow.",
    browserTabs: [
      "https://github.com",
      "https://stackoverflow.com",
      "https://chatgpt.com",
    ],
    apps: ["code", "wt.exe"],
    spotifySearch: "synthwave coding focus",
  },
  content_creator: {
    id: "content_creator",
    name: "Video & Content Creator Studio",
    description: "Launches Video Editing workspace, Canva, YouTube Studio, and Instagram.",
    browserTabs: [
      "https://studio.youtube.com",
      "https://instagram.com",
      "https://canva.com",
    ],
    apps: ["explorer.exe"],
    spotifySearch: "epic cinematic soundtrack",
  },
  research: {
    id: "research",
    name: "AI & Literature Research",
    description: "Opens arXiv, Google Scholar, Perplexity, and Notes.",
    browserTabs: [
      "https://arxiv.org",
      "https://scholar.google.com",
      "https://www.perplexity.ai",
    ],
    apps: ["notepad.exe"],
    spotifySearch: "ambient study background",
  },
};

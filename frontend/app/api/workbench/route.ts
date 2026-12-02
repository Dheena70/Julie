import { NextResponse } from "next/server";
import fs from "fs";
import path from "path";
import { spawn } from "child_process";

export const dynamic = "force-dynamic";

// Dynamic resolvers to prevent Next.js / Turbopack build-time asset tracing
function getDesktopRoot(): string {
  const home = process.env.USERPROFILE || "C:\\Users\\ELCOT";
  return [home, "Desktop", "ai la create pandra applications"].join(path.sep);
}

function getReelistDir(): string {
  return [getDesktopRoot(), "Reelist"].join(path.sep);
}

function ensureDesktopRootExists(): string {
  const dir = getDesktopRoot();
  try {
    if (!fs.existsSync(dir)) {
      fs.mkdirSync(dir, { recursive: true });
    }
  } catch {}
  return dir;
}

let serverProcess: any = null;

async function checkPort5173(): Promise<boolean> {
  try {
    const controller = new AbortController();
    const id = setTimeout(() => controller.abort(), 1200);
    const res = await fetch("http://localhost:5173/", { signal: controller.signal });
    clearTimeout(id);
    return res.status === 200 || res.status === 304;
  } catch {
    return false;
  }
}

function ensureViteServerRunning(): void {
  if (serverProcess) return;
  try {
    const reelistDir = getReelistDir();
    const targetDir = fs.existsSync(reelistDir) ? reelistDir : "C:\\Users\\ELCOT\\Desktop\\COMPLETED\\Reelist";
    serverProcess = spawn("cmd.exe", ["/c", "npx vite preview --port 5173"], {
      cwd: targetDir,
      detached: true,
      stdio: "ignore",
    });
    serverProcess.unref();
  } catch (err) {
    console.error("[WORKBENCH] Failed to spawn vite preview:", err);
  }
}

export async function GET(request: Request) {
  const aiAppsDir = ensureDesktopRootExists();
  const reelistDir = getReelistDir();
  const { searchParams } = new URL(request.url);
  const action = searchParams.get("action") || "status";

  if (action === "status") {
    let online = await checkPort5173();
    if (!online) {
      ensureViteServerRunning();
      await new Promise((r) => setTimeout(r, 800));
      online = await checkPort5173();
    }
    return NextResponse.json({
      online,
      url: "http://localhost:5173/",
      port: 5173,
      projectName: "Reelist",
      projectPath: reelistDir,
      aiAppsRoot: aiAppsDir,
      framework: "Vite + React 18",
    });
  }

  if (action === "open_folder") {
    try {
      const folderToOpen = searchParams.get("folder")
        ? [aiAppsDir, searchParams.get("folder")!].join(path.sep)
        : aiAppsDir;
      spawn("explorer.exe", [folderToOpen], { detached: true, stdio: "ignore" }).unref();
      return NextResponse.json({ success: true, opened: folderToOpen });
    } catch (e: any) {
      return NextResponse.json({ error: e.message }, { status: 500 });
    }
  }

  if (action === "projects") {
    try {
      const items = fs.existsSync(aiAppsDir) ? fs.readdirSync(aiAppsDir) : [];
      const projects = items
        .filter((name) => {
          try {
            const fullItemPath = [aiAppsDir, name].join(path.sep);
            return fs.statSync(fullItemPath).isDirectory();
          } catch {
            return false;
          }
        })
        .map((name) => ({
          name,
          path: [aiAppsDir, name].join(path.sep),
          isReelist: name.toLowerCase() === "reelist",
          url: name.toLowerCase() === "reelist" ? "http://localhost:5173/" : undefined,
        }));
      return NextResponse.json({ aiAppsRoot: aiAppsDir, projects });
    } catch (e: any) {
      return NextResponse.json({ error: e.message }, { status: 500 });
    }
  }

  if (action === "file") {
    const relPath = searchParams.get("path") || "src/App.jsx";
    const safeRel = relPath.replace(/^(\.\.[\/\\])+/, "").replace(/^[\\\/]+/, "");
    const fullPath = [reelistDir, safeRel].join(path.sep);

    try {
      if (fs.existsSync(fullPath) && fs.statSync(fullPath).isFile()) {
        const content = fs.readFileSync(fullPath, "utf8");
        const lines = content.split("\n").length;
        const size = fs.statSync(fullPath).size;
        return NextResponse.json({
          path: safeRel,
          content,
          lines,
          size,
          extension: path.extname(safeRel),
        });
      }
    } catch (e: any) {
      return NextResponse.json({ error: "Failed to read file: " + e.message }, { status: 500 });
    }
    return NextResponse.json({ error: "File not found" }, { status: 404 });
  }

  if (action === "tree") {
    const tree = [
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

    return NextResponse.json({ tree, aiAppsRoot: aiAppsDir });
  }

  return NextResponse.json({ error: "Invalid action" }, { status: 400 });
}

export async function POST(request: Request) {
  try {
    const aiAppsDir = ensureDesktopRootExists();
    const body = await request.json();
    const { action, projectName, files } = body;

    if (action === "create_project" && projectName) {
      const sanitizedName = projectName.replace(/[^a-zA-Z0-9_-]/g, "_");
      const projectDir = [aiAppsDir, sanitizedName].join(path.sep);
      if (!fs.existsSync(projectDir)) {
        fs.mkdirSync(projectDir, { recursive: true });
      }

      // If custom files are provided, write them to the project directory
      if (files && typeof files === "object") {
        for (const [relPath, content] of Object.entries(files)) {
          const safeRel = (relPath as string).replace(/^(\.\.[\/\\])+/, "");
          const fullFilePath = [projectDir, safeRel].join(path.sep);
          const dir = path.dirname(fullFilePath);
          if (!fs.existsSync(dir)) fs.mkdirSync(dir, { recursive: true });
          fs.writeFileSync(fullFilePath, content as string, "utf8");
        }
      }

      return NextResponse.json({
        success: true,
        projectName: sanitizedName,
        projectPath: projectDir,
        aiAppsRoot: aiAppsDir,
      });
    }

    if (action === "open_folder") {
      const target = body.folder ? [aiAppsDir, body.folder].join(path.sep) : aiAppsDir;
      spawn("explorer.exe", [target], { detached: true, stdio: "ignore" }).unref();
      return NextResponse.json({ success: true, opened: target });
    }

    return NextResponse.json({ error: "Invalid POST action" }, { status: 400 });
  } catch (e: any) {
    return NextResponse.json({ error: e.message }, { status: 500 });
  }
}

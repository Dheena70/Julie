import { NextResponse } from "next/server";

function isAllowedLocalRequest(req: Request): boolean {
  const host = (req.headers.get("host") || "").trim().toLowerCase();
  if (host && !/^(localhost|127\.0\.0\.1)(:\d+)?$/.test(host)) {
    return false;
  }
  const origin = req.headers.get("origin");
  if (origin && !/^https?:\/\/(localhost|127\.0\.0\.1)(:\d+)?$/i.test(origin.trim())) {
    return false;
  }
  return true;
}

export async function POST(req: Request) {
  if (!isAllowedLocalRequest(req)) {
    return NextResponse.json({ error: "Forbidden: local requests only." }, { status: 403 });
  }
  try {
    let body = {};
    try {
      body = await req.json();
    } catch {}

    const res = await fetch("http://127.0.0.1:5000/api/emergency/broadcast", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
    });
    const data = await res.json().catch(() => ({ error: "Invalid backend response" }));
    return NextResponse.json(data, { status: res.status });
  } catch (e) {
    console.warn("Emergency broadcast failed:", e);
    return NextResponse.json(
      { error: "Emergency broadcast failed: local backend unavailable." },
      { status: 503 }
    );
  }
}

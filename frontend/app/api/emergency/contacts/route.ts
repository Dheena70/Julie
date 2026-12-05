import { NextResponse } from "next/server";

export async function GET() {
  try {
    const res = await fetch("http://127.0.0.1:5000/api/emergency/contacts", {
      cache: "no-store",
    });
    if (res.ok) {
      const data = await res.json();
      return NextResponse.json(data);
    }
  } catch (e) {
    console.warn("Emergency contacts fetch failed:", e);
  }

  // Fail-closed: never hardcode personal family contacts in source
  return NextResponse.json({ contacts: [] });
}

export async function POST(req: Request) {
  try {
    const body = await req.json();
    const res = await fetch("http://127.0.0.1:5000/api/emergency/contacts", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
    });
    if (res.ok) {
      const data = await res.json();
      return NextResponse.json(data);
    }
  } catch (e) {
    console.warn("Emergency contact update failed:", e);
  }

  return NextResponse.json({ status: "backend_unavailable" }, { status: 503 });
}

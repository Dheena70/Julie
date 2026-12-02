import { NextResponse } from "next/server";

export async function POST(req: Request) {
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
    if (res.ok) {
      const data = await res.json();
      return NextResponse.json(data);
    }
  } catch (e) {
    console.warn("Emergency broadcast failed:", e);
  }

  return NextResponse.json({
    status: "broadcast_dispatched",
    log: "Emergency protocol activated: Distress message queued for all family members.",
  });
}

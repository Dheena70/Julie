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

  // Fallback defaults: Dad, Brothers, and Sister-in-law (Manni) ONLY
  return NextResponse.json({
    contacts: [
      { relation: "Dad", name: "Rajaram", phone: "+91 81975 10021" },
      { relation: "Brother (Annan)", name: "Dinesh", phone: "+91 63820 49037" },
      { relation: "Brother", name: "Vinith Kumar", phone: "+91 91598 41303" },
      { relation: "Brother", name: "Aravind", phone: "+91 78995 61836" },
      { relation: "Sister-in-law (Manni)", name: "Gayathri", phone: "+91 97877 28751" },
    ],
  });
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

  return NextResponse.json({ status: "saved_local" });
}

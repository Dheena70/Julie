import { NextResponse } from "next/server";
import fs from "fs";
import path from "path";

export async function GET() {
  try {
    const filePath = path.join(process.cwd(), "public", "user_face_model.json");
    if (!fs.existsSync(filePath)) {
      return NextResponse.json({ error: "Face model not found" }, { status: 404 });
    }
    const data = fs.readFileSync(filePath, "utf-8");
    return new NextResponse(data, {
      status: 200,
      headers: {
        "Content-Type": "application/json",
        "Cache-Control": "public, max-age=3600",
      },
    });
  } catch (err) {
    return NextResponse.json({ error: "Failed to load model" }, { status: 500 });
  }
}

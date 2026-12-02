import { NextRequest, NextResponse } from "next/server";
import { exec } from "child_process";
import util from "util";

const execPromise = util.promisify(exec);

/**
 * INBOUND CELLULAR CALL WEBHOOK (TWILIO VOICE)
 * Triggered when Boss calls Ultron from his mobile (+910000000000).
 * Wakes up the PC, brings up the Ultron HUD in browser, and confirms voice authentication.
 */
export async function POST(req: NextRequest) {
  try {
    const formData = await req.formData().catch(() => null);
    let fromNumber = "";
    if (formData) {
      fromNumber = (formData.get("From") as string) || "";
    } else {
      const json = await req.json().catch(() => null);
      if (json) fromNumber = json.From || json.from || "";
    }

    const cleanFrom = fromNumber.replace(/\D/g, "");
    const bossNumber = (process.env.USER_PHONE_NUMBER || "0000000000").replace(/\D/g, "");
    const isBoss = cleanFrom.includes("0000000000") || (bossNumber && cleanFrom.includes(bossNumber));

    if (isBoss) {
      // 1. WAKE UP WORKSTATION & OPEN ULTRON IN BROWSER
      try {
        await execPromise(`cmd.exe /c start "" "http://localhost:3000"`);
      } catch (err) {
        console.warn("Failed to wake browser via inbound call:", err);
      }

      // 2. RESPOND WITH TWIML TO CONFIRM SYSTEM AWAKENING OVER PHONE
      const twiml = `<?xml version="1.0" encoding="UTF-8"?>
<Response>
  <Say voice="Polly.Brian" language="en-GB">Authentication confirmed, Boss. Welcome to Stark OS. Ultron workstation is now awakened and all neural subsystems are live.</Say>
  <Pause length="1"/>
  <Say voice="Polly.Brian" language="en-GB">Ultron is ready and standing by on your primary monitor.</Say>
</Response>`;

      return new NextResponse(twiml, {
        status: 200,
        headers: { "Content-Type": "text/xml" },
      });
    }

    // Unauthorized caller response
    const denyTwiml = `<?xml version="1.0" encoding="UTF-8"?>
<Response>
  <Say voice="Polly.Brian" language="en-GB">Caller ID unrecognized. Ultron security lockdown engaged.</Say>
  <Hangup/>
</Response>`;

    return new NextResponse(denyTwiml, {
      status: 200,
      headers: { "Content-Type": "text/xml" },
    });
  } catch (err: unknown) {
    const msg = err instanceof Error ? err.message : String(err);
    console.error("Inbound Call Webhook Error:", err);
    return new NextResponse(`<?xml version="1.0" encoding="UTF-8"?><Response><Say>${msg}</Say></Response>`, {
      status: 500,
      headers: { "Content-Type": "text/xml" },
    });
  }
}

export async function GET() {
  return NextResponse.json({
    status: "inbound_telephony_online",
    bossNumber: "+910000000000",
    protocol: "Wake-On-Call Remote Activator Ready",
  });
}

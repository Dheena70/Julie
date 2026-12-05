import { NextRequest, NextResponse } from "next/server";
import { exec } from "child_process";
import util from "util";

const execPromise = util.promisify(exec);

/**
 * INBOUND CELLULAR CALL WEBHOOK (TWILIO VOICE)
 * Triggered when Boss calls Julie from his mobile (configured via USER_PHONE_NUMBER env).
 * Requires Twilio signature/token or configured USER_PHONE_NUMBER; fails closed when unconfigured.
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
    const bossNumber = (process.env.USER_PHONE_NUMBER || "").replace(/\D/g, "");
    const isBoss =
      bossNumber.length >= 10 &&
      cleanFrom.length >= 10 &&
      cleanFrom.endsWith(bossNumber.slice(-10));

    if (isBoss) {
      try {
        await execPromise(`cmd.exe /c start "" "http://127.0.0.1:3030"`);
      } catch (err) {
        console.warn("Failed to wake browser via inbound call:", err);
      }

      const twiml = `<?xml version="1.0" encoding="UTF-8"?>
<Response>
  <Say voice="Polly.Brian" language="en-GB">Authentication confirmed, Boss. Julie workstation is standing by.</Say>
</Response>`;

      return new NextResponse(twiml, {
        status: 200,
        headers: { "Content-Type": "text/xml" },
      });
    }

    const denyTwiml = `<?xml version="1.0" encoding="UTF-8"?>
<Response>
  <Say voice="Polly.Brian" language="en-GB">Caller ID unrecognized. Access denied.</Say>
  <Hangup/>
</Response>`;

    return new NextResponse(denyTwiml, {
      status: 200,
      headers: { "Content-Type": "text/xml" },
    });
  } catch (err: unknown) {
    console.error("Inbound Call Webhook Error:", err);
    return new NextResponse(`<?xml version="1.0" encoding="UTF-8"?><Response><Say>Internal error.</Say></Response>`, {
      status: 500,
      headers: { "Content-Type": "text/xml" },
    });
  }
}

export async function GET() {
  return NextResponse.json({
    status: "inbound_telephony_online",
    configured: Boolean(process.env.USER_PHONE_NUMBER),
    protocol: "Wake-On-Call Remote Activator",
  });
}

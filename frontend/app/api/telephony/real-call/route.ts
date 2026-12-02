import { NextRequest, NextResponse } from "next/server";
import { dispatchRealPhoneCall } from "@/lib/realPhoneCallAgent";

export async function POST(req: NextRequest) {
  try {
    const body = await req.json();
    const phoneNumber = (body.phoneNumber || process.env.USER_PHONE_NUMBER || "").trim();
    const speech = (
      body.speech ||
      "Boss, this is Jarvis. An urgent issue occurred on your primary workstation. Server memory is at critical levels. Automated recovery is on standby."
    ).trim();

    if (!phoneNumber) {
      return NextResponse.json(
        {
          success: false,
          error: "Phone number is required. Please provide a valid mobile number with country code (e.g. +91...).",
        },
        { status: 400 }
      );
    }

    const result = await dispatchRealPhoneCall(phoneNumber, speech, {
      twilioAccountSid: body.twilioAccountSid,
      twilioAuthToken: body.twilioAuthToken,
      twilioFromNumber: body.twilioFromNumber,
    });

    // If using free zero-cost mode (no Twilio callSid), trigger desktop Phone Link & WhatsApp alert
    if (result.success && !result.callSid) {
      const { exec } = await import("child_process");
      if (result.whatsappUrl) {
        try {
          exec(`cmd.exe /c start "" "${result.whatsappUrl}"`);
        } catch {}
      }
      if (result.dialUrl) {
        try {
          exec(`cmd.exe /c start "" "${result.dialUrl}"`);
        } catch {}
      }
    }

    return NextResponse.json(result);
  } catch (err: unknown) {
    const msg = err instanceof Error ? err.message : String(err);
    console.error("Real Phone Call Error:", err);
    return NextResponse.json({ success: false, error: msg }, { status: 500 });
  }
}

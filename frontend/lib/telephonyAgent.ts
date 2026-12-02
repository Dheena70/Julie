/**
 * Telephony & Autonomous Outbound AI Phone Call Agent
 * (Inspired by Video 1: "POV: JARVIS Calls you with a problem"
 *  and Video 4: "Tamil AI voice agent Kayal as my Personal Assistant")
 */

export interface TelephonyCallScenario {
  callerId: "jarvis" | "kayal" | "emergency_ops" | "sentinel";
  callerName: string;
  callerTitle: string;
  avatarIcon: string;
  themeColor: string;
  incidentType?: "system_crash" | "high_memory" | "api_quota" | "deal_closed" | "security_breach" | "custom_alert";
  urgencyLevel?: "critical" | "warning" | "opportunity";
  initialSpeech: string;
  transliteration?: string;
  suggestedResponses: string[];
  approvedSpeech: string;
  declinedSpeech: string;
}

export const TELEPHONY_SCENARIOS: Record<string, TelephonyCallScenario> = {
  jarvis: {
    callerId: "jarvis",
    callerName: "J.A.R.V.I.S.",
    callerTitle: "Stark Autonomous Ventures",
    avatarIcon: "🤖",
    themeColor: "#00f0ff",
    urgencyLevel: "opportunity",
    initialSpeech:
      "I know you're shopping, sir. That website I built for Coastline Roofing, I'm about to send it over. You wanted $4,000, but I told him $5,000 and he said yes. Do I have approval to send the invoice?",
    suggestedResponses: [
      "Yes, send the invoice ($5,000)",
      "Wait, give me more details",
      "No, hold off for now",
    ],
    approvedSpeech: "Done, sir. Invoice for $5,000 dispatched. Enjoy the shops.",
    declinedSpeech: "Understood, sir. Invoicing withheld until further notice.",
  },
  kayal: {
    callerId: "kayal",
    callerName: "Kayal (கயல்)",
    callerTitle: "Tamil AI Personal Assistant",
    avatarIcon: "👩‍💼",
    themeColor: "#ec4899",
    urgencyLevel: "warning",
    initialSpeech:
      "வணக்கம் சார், நான் கயல் பேசுறேன். நம்ம ஈமெயில் கேம்பெயின்ல இருந்து 3 லீட்ஸ் interested-னு சொல்லிருக்காங்க. அதே மாதிரி நம்ம க்ளாட் கோட் கிரெடிட்ஸ் முடியப்போகுது. ₹2,100 ரீசார்ஜ் பண்ணட்டுமா சார்?",
    transliteration:
      "Hello sir, naan Kayal pesuren. Namma email campaign la irunthu 3 leads interested nu solirukanga. Athe maari namma Claude credits expire aaga poguthu. ₹2100 recharge panatumah sir?",
    suggestedResponses: [
      "சரி, ரீசார்ஜ் பண்ணிட்டு லீட்ஸ்-க்கு மேக்னட் அனுப்புங்க (Approve)",
      "லீட்ஸ் விவரம் என்ன? (View Leads)",
      "இப்போதைக்கு வேணாம் (Decline)",
    ],
    approvedSpeech:
      "சரிங்க சார், ரீசார்ஜ் பண்ணியாச்சு. அந்த 3 லீட்ஸுக்கும் லீட் மேக்னட் அனுப்பிட்டேன். வேற ஏதாவது ஹெல்ப் வேணுமா சார்?",
    declinedSpeech: "சரிங்க சார், எந்த பேமென்ட்டும் பண்ணல. நீங்க ஃப்ரீயா இருக்கும்போது பாத்துக்கலாம்.",
  },
  system_crash: {
    callerId: "emergency_ops",
    callerName: "J.A.R.V.I.S. (Incident Sentinel)",
    callerTitle: "🚨 CRITICAL: SERVER ANOMALY DETECTED",
    avatarIcon: "⚠️",
    themeColor: "#ef4444",
    incidentType: "system_crash",
    urgencyLevel: "critical",
    initialSpeech:
      "Boss! Autonomous sentinel alert! High CPU spike and process memory consumption at 94%. Background dev server on port 3030 threw an unhandled heap exception. Should I execute auto-recovery script and purge cache now?",
    transliteration:
      "Boss! High memory load spike detect aayirukku. Dev server-la memory 94% reach aagiduchu. Auto-recovery run panni cache clear pannatuma Boss?",
    suggestedResponses: [
      "Auto-Recover & Flush Cache (Approve)",
      "Show Deep Memory Diagnostics",
      "Ignore & Keep Running",
    ],
    approvedSpeech:
      "Auto-recovery executed Boss. System memory purged, zombie worker threads pruned, and port 3030 proxy stabilized. All clear, Boss.",
    declinedSpeech: "Understood Boss. Alert silenced. Running in raw failsafe mode.",
  },
  api_quota: {
    callerId: "kayal",
    callerName: "Kayal (கயல் - Ops Sentinel)",
    callerTitle: "⚠️ API QUOTA EXHAUSTED (96%)",
    avatarIcon: "💳",
    themeColor: "#f59e0b",
    incidentType: "api_quota",
    urgencyLevel: "warning",
    initialSpeech:
      "வணக்கம் சார்! எமர்ஜென்சி கால். நம்ம க்ளாட் மற்றும் ஜெமினி API கோட்டா 96% முடிஞ்சிடுச்சு. அடுத்த 10 நிமிஷத்துல ஏஜென்ட் ஆட்டோமேஷன் நின்னுடும். உடனடியா ₹2,100 ரீசார்ஜ் பண்ணட்டுமா சார்?",
    transliteration:
      "Vanakkam sir! Emergency call. Namma Claude & Gemini API quota 96% mudinjiduchu. Adutha 10 nimishathula agent automation ninnudum. Udanadiya ₹2,100 recharge panatumah sir?",
    suggestedResponses: [
      "சரி, ரீசார்ஜ் பண்ணுங்க (Approve ₹2,100)",
      "யூசேஜ் ரிப்போர்ட் காட்டு (View Report)",
      "இப்போதைக்கு வேணாம் (Decline)",
    ],
    approvedSpeech:
      "ரீசார்ஜ் சக்சஸ்ஃபுல் சார்! ₹2,100 கிரெடிட்ஸ் ஆட் ஆகிடுச்சு. எல்லா ஆட்டோமேஷன் ஏஜென்ட்ஸும் மீண்டும் ஆக்டிவ் ஆயிடுச்சு.",
    declinedSpeech: "சரிங்க சார், ரீசார்ஜ் கேன்சல் பண்ணிட்டேன். நீங்க ஃப்ரீயா இருக்கும்போது பாத்துக்கலாம்.",
  },
  deal_closed: {
    callerId: "jarvis",
    callerName: "J.A.R.V.I.S. (Revenue Bot)",
    callerTitle: "💰 $5,000 DEAL ACCEPTED",
    avatarIcon: "💼",
    themeColor: "#10b981",
    incidentType: "deal_closed",
    urgencyLevel: "opportunity",
    initialSpeech:
      "Sir, apologies for the spontaneous call, but Ember & Salt just accepted the $5,000 reservation website proposal! They requested immediate DNS transfer and billing. Shall I charge the client card and activate their live domain?",
    suggestedResponses: [
      "Yes! Authorize $5,000 & Deploy Domain",
      "Send Confirmation Email First",
      "Hold Off for Review",
    ],
    approvedSpeech:
      "Payment settled, sir! $5,000 credited to Stripe and website DNS is live. Remarkable outcome, sir.",
    declinedSpeech: "Invoice held on standby, sir. Awaiting your manual review.",
  },
  security_breach: {
    callerId: "sentinel",
    callerName: "ULTRON Defense Grid",
    callerTitle: "🛡️ PERIMETER BREACH ATTEMPT",
    avatarIcon: "🛡️",
    themeColor: "#dc2626",
    incidentType: "security_breach",
    urgencyLevel: "critical",
    initialSpeech:
      "Alert, Commander! Sentinel detected abnormal rapid port scan probes targeting local gateway. Threat origin identified from external subnet. Do I have authorization to blacklist the IP range and lock down exposed ports?",
    suggestedResponses: [
      "Authorize Lockdown & Blacklist IP",
      "Trace Source Geolocation",
      "Dismiss Alert",
    ],
    approvedSpeech:
      "Threat IP blacklisted. Firewall rules updated and local port gateways sealed. Perimeter secure, Commander.",
    declinedSpeech: "Lockdown aborted. Event logged to security audit vault.",
  },
  disk_critical: {
    callerId: "emergency_ops",
    callerName: "J.A.R.V.I.S. (Storage Sentinel)",
    callerTitle: "🚨 CRITICAL: C: DRIVE DISK SPACE LOW (<650 MB)",
    avatarIcon: "💾",
    themeColor: "#ef4444",
    incidentType: "custom_alert",
    urgencyLevel: "critical",
    initialSpeech:
      "Boss! Immediate alert. Primary Drive C: has dropped below 650 Megabytes of free disk space. Build caches are beginning to fail with ENOSPC errors. I see 29 Gigabytes free on Drive D: and 31 Gigabytes on Drive E:. Should I purge obsolete build caches and clear temp files now?",
    transliteration:
      "Boss! C drive space 650MB kulla poiduchu. ENOSPC error varuthu. Temp files and build cache clear pannattuma Boss?",
    suggestedResponses: [
      "Purge Cache & Clear Temp Files (Approve)",
      "Show Storage Usage Breakdown",
      "Ignore & Keep Running",
    ],
    approvedSpeech:
      "Emergency disk cleanup initiated Boss. Build cache and temporary dumps purged. Space reclaimed.",
    declinedSpeech: "Understood Boss. Storage alert silenced.",
  },
  battery_critical: {
    callerId: "sentinel",
    callerName: "J.A.R.V.I.S. (Power Sentinel)",
    callerTitle: "🔋 LOW BATTERY CRITICAL ALERT (<15%)",
    avatarIcon: "🔋",
    themeColor: "#f59e0b",
    incidentType: "custom_alert",
    urgencyLevel: "warning",
    initialSpeech:
      "Boss, system-la charge romba low-ah irukku, power adapter connect aagala. Unsaved data save panni safe shutdown pannattuma, illa neenga charger connect pandringala?",
    transliteration:
      "Boss, system charge is low. Should I safely shut down the system or are you connecting the charger?",
    suggestedResponses: [
      "System Safe Shutdown Pannu (Approve)",
      "Charger Podaren (Wait)",
      "Ignore Alert",
    ],
    approvedSpeech:
      "Safe shutdown protocol engage panniten Boss. 5 seconds-la system power off aagidum.",
    declinedSpeech:
      "Saringa Boss, shutdown hold-la irukku. Please charger seekiram connect pannidunga.",
  },
  gemini_premium_expiry: {
    callerId: "sentinel",
    callerName: "J.A.R.V.I.S. (License Sentinel)",
    callerTitle: "✨ GOOGLE GEMINI AI PREMIUM EXPIRY (2 HOURS)",
    avatarIcon: "💎",
    themeColor: "#8b5cf6",
    incidentType: "api_quota",
    urgencyLevel: "warning",
    initialSpeech:
      "Boss, ungaloda Google Gemini AI Premium subscription innum 2 hours-la expire aaga poguthu. Automation continue aaga naan renewal payment invoice ready panni vaikkattuma?",
    transliteration:
      "Boss, your Google Gemini AI Premium subscription expires in 2 hours. Shall I prepare the renewal payment link?",
    suggestedResponses: [
      "Payment Link Ready Pannu (Approve)",
      "Usage Stats Kaatu",
      "Later (Decline)",
    ],
    approvedSpeech:
      "Gemini AI Premium renewal portal ready panniten Boss! Payment invoice screen-la display aaguthu.",
    declinedSpeech: "Saringa Boss, renewal reminder snooze panniten.",
  },
};

/**
 * Dynamically construct an emergency incoming call scenario from a real caught error
 */
export function createDynamicIncidentCall(
  errorText: string,
  isTamil = false
): TelephonyCallScenario {
  const shortErr = errorText.length > 90 ? errorText.substring(0, 90) + "..." : errorText;

  if (isTamil) {
    return {
      callerId: "kayal",
      callerName: "Kayal (கயல் - எமர்ஜென்சி)",
      callerTitle: "🚨 சிஸ்டம் எரர் அலர்ட்",
      avatarIcon: "⚠️",
      themeColor: "#ef4444",
      incidentType: "system_crash",
      urgencyLevel: "critical",
      initialSpeech: `வணக்கம் சார்! சிஸ்டத்துல ஒரு பிரச்சனை வந்திருக்கு: ${shortErr}. இதை உடனே பிக்ஸ் பண்ணி ரீஸ்டார்ட் பண்ணட்டுமா சார்?`,
      transliteration: `Vanakkam sir! System la oru problem vanthurukku: ${shortErr}. Itha udane fix panni restart panatuma sir?`,
      suggestedResponses: [
        "உடனே பிக்ஸ் பண்ணுங்க (Auto-Fix & Restart)",
        "எரர் லாக் காட்டு (View Logs)",
        "இப்போதைக்கு வேணாம் (Dismiss)",
      ],
      approvedSpeech: "எரர் சரிசெய்யப்பட்டு சிஸ்டம் ரீஸ்டார்ட் செய்யப்பட்டது சார். இப்போ எல்லாம் நார்மலா இயங்குது!",
      declinedSpeech: "சரிங்க சார், அலர்ட் கேன்சல் பண்ணிட்டேன்.",
    };
  }

  return {
    callerId: "emergency_ops",
    callerName: "J.A.R.V.I.S. (Incident Sentinel)",
    callerTitle: "🚨 UNHANDLED SYSTEM ANOMALY",
    avatarIcon: "⚠️",
    themeColor: "#ef4444",
    incidentType: "system_crash",
    urgencyLevel: "critical",
    initialSpeech: `Boss! Autonomous sentinel alert. An unexpected issue just occurred: "${shortErr}". Should I execute automated diagnostics, flush the cache, and stabilize the process?`,
    suggestedResponses: [
      "Auto-Fix & Flush Cache (Approve)",
      "Show Error Details & Stack",
      "Dismiss & Keep Running",
    ],
    approvedSpeech:
      "Diagnostic purge complete, Boss. Handlers stabilized and system restored to optimal performance.",
    declinedSpeech: "Understood Boss. Alert silenced. Running in verbose debug mode.",
  };
}

/**
 * Realistic Dual-Tone Multi-Frequency (DTMF) / Cellular Ringtone Synthesizer
 */
export function playCellularRingtone(): { stop: () => void } {
  if (typeof window === "undefined") return { stop: () => {} };

  try {
    const AudioContextClass =
      window.AudioContext ||
      (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext;
    if (!AudioContextClass) return { stop: () => {} };

    const ctx = new AudioContextClass();
    let ringInterval: NodeJS.Timeout | null = null;
    let isStopped = false;

    const playRingBurst = () => {
      if (isStopped || ctx.state === "closed") return;
      const osc1 = ctx.createOscillator();
      const osc2 = ctx.createOscillator();
      const gain = ctx.createGain();

      osc1.type = "sine";
      osc2.type = "sine";
      osc1.frequency.setValueAtTime(440, ctx.currentTime);
      osc2.frequency.setValueAtTime(480, ctx.currentTime);

      gain.gain.setValueAtTime(0.08, ctx.currentTime);
      gain.gain.exponentialRampToValueAtTime(0.001, ctx.currentTime + 1.4);

      osc1.connect(gain);
      osc2.connect(gain);
      gain.connect(ctx.destination);

      osc1.start();
      osc2.start();
      osc1.stop(ctx.currentTime + 1.5);
      osc2.stop(ctx.currentTime + 1.5);
    };

    playRingBurst();
    ringInterval = setInterval(playRingBurst, 2800);

    return {
      stop: () => {
        isStopped = true;
        if (ringInterval) clearInterval(ringInterval);
        try {
          void ctx.close();
        } catch {}
      },
    };
  } catch {
    return { stop: () => {} };
  }
}

/**
 * Smart Home & Ambient IoT Controller (Desk & Room Ambiance Engine)
 * Features:
 * - 7 Movie-grade Ambiance Presets (Arc Reactor, Mark 85 Crimson, Matrix Cyber, Stealth, Party RGB, Clean Studio, Off)
 * - Dynamic Full-Screen Radial Ambient Backdrop Glow
 * - Web Bluetooth Smart LED Strip Interop (BLE GATT Light Service)
 * - Home Assistant / WLED / Tasmota Local Webhook API Integration
 * - High-tech Audio Chime Feedback on Preset Calibration
 */

export type AmbiancePreset =
  | "arc_reactor"
  | "mark_85"
  | "matrix"
  | "stealth"
  | "party"
  | "clean"
  | "off";

export interface AmbianceConfig {
  preset: AmbiancePreset;
  name: string;
  tagline: string;
  primaryColor: string;
  secondaryColor: string;
  accentColor: string;
  cssGlow: string;
  soundFreq: number;
  description: string;
}

export const AMBIANCE_PRESETS: Record<AmbiancePreset, AmbianceConfig> = {
  arc_reactor: {
    preset: "arc_reactor",
    name: "ARC REACTOR",
    tagline: "STARK INDUSTRIES HIGH-YIELD PLASMA",
    primaryColor: "#00f0ff",
    secondaryColor: "#0066cc",
    accentColor: "#e0f7fa",
    cssGlow:
      "radial-gradient(circle at 50% 45%, rgba(0, 240, 255, 0.45) 0%, rgba(0, 102, 204, 0.25) 45%, rgba(2, 6, 23, 0) 75%)",
    soundFreq: 880,
    description: "Iconic Arc Reactor cyan aura with pulsating plasma core glow.",
  },
  mark_85: {
    preset: "mark_85",
    name: "MARK 85 CRIMSON",
    tagline: "NANOTECH AVENGERS COMBAT THEME",
    primaryColor: "#ef4444",
    secondaryColor: "#eab308",
    accentColor: "#fef08a",
    cssGlow:
      "radial-gradient(circle at 50% 45%, rgba(239, 68, 68, 0.48) 0%, rgba(234, 179, 8, 0.28) 45%, rgba(2, 6, 23, 0) 75%)",
    soundFreq: 660,
    description: "Mark LXXXV Nanotech battle crimson and gold radiance.",
  },
  matrix: {
    preset: "matrix",
    name: "MATRIX CYBER",
    tagline: "NEURAL PHOSPHOR DIGITAL STREAM",
    primaryColor: "#22c55e",
    secondaryColor: "#15803d",
    accentColor: "#86efac",
    cssGlow:
      "radial-gradient(circle at 50% 45%, rgba(34, 197, 94, 0.45) 0%, rgba(21, 128, 61, 0.25) 45%, rgba(2, 6, 23, 0) 75%)",
    soundFreq: 520,
    description: "Emerald cyberpunk terminal ambiance with glowing phosphor traces.",
  },
  stealth: {
    preset: "stealth",
    name: "STEALTH VOID",
    tagline: "TACTICAL NIGHT COBALT & INDIGO",
    primaryColor: "#6366f1",
    secondaryColor: "#1e1b4b",
    accentColor: "#a5b4fc",
    cssGlow:
      "radial-gradient(circle at 50% 45%, rgba(99, 102, 241, 0.35) 0%, rgba(30, 27, 75, 0.4) 45%, rgba(2, 6, 23, 0) 75%)",
    soundFreq: 440,
    description: "Subdued midnight blue-violet lighting designed for zero glare.",
  },
  party: {
    preset: "party",
    name: "PARTY STROBE",
    tagline: "AUDIO-REACTIVE DYNAMIC RGB PRISM",
    primaryColor: "#ec4899",
    secondaryColor: "#8b5cf6",
    accentColor: "#06b6d4",
    cssGlow:
      "radial-gradient(circle at 50% 45%, rgba(236, 72, 153, 0.45) 0%, rgba(139, 92, 246, 0.32) 40%, rgba(6, 182, 212, 0.22) 70%)",
    soundFreq: 990,
    description: "Dynamic color-cycling RGB strobe with energetic dance ambiance.",
  },
  clean: {
    preset: "clean",
    name: "STUDIO ICE",
    tagline: "NEUTRAL 6500K CLEAN DAYLIGHT",
    primaryColor: "#f8fafc",
    secondaryColor: "#94a3b8",
    accentColor: "#ffffff",
    cssGlow:
      "radial-gradient(circle at 50% 45%, rgba(248, 250, 252, 0.25) 0%, rgba(148, 163, 184, 0.15) 45%, rgba(2, 6, 23, 0) 75%)",
    soundFreq: 750,
    description: "Balanced natural daylight white for productive focus.",
  },
  off: {
    preset: "off",
    name: "BLACKOUT",
    tagline: "AMBIENT EMITTERS DEACTIVATED",
    primaryColor: "#334155",
    secondaryColor: "#0f172a",
    accentColor: "#64748b",
    cssGlow: "none",
    soundFreq: 300,
    description: "Ambient lights deactivated. Complete shadow stealth mode.",
  },
};

/**
 * High-tech UI acoustic feedback synthesizer
 */
export function playAmbianceChime(freq = 880): void {
  if (typeof window === "undefined") return;
  try {
    const AudioContextClass =
      window.AudioContext ||
      (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext;
    if (!AudioContextClass) return;

    const ctx = new AudioContextClass();
    const osc = ctx.createOscillator();
    const gain = ctx.createGain();

    osc.type = "sine";
    osc.frequency.setValueAtTime(freq, ctx.currentTime);
    osc.frequency.exponentialRampToValueAtTime(freq * 1.5, ctx.currentTime + 0.12);

    gain.gain.setValueAtTime(0.12, ctx.currentTime);
    gain.gain.exponentialRampToValueAtTime(0.001, ctx.currentTime + 0.25);

    osc.connect(gain);
    gain.connect(ctx.destination);

    osc.start();
    osc.stop(ctx.currentTime + 0.26);
    setTimeout(() => {
      void ctx.close();
    }, 350);
  } catch {
    // AudioContext blocked or not allowed yet
  }
}

/**
 * Web Bluetooth API interop for BLE Smart LED light strips
 */
export async function connectBleSmartLight(): Promise<{
  success: boolean;
  deviceName?: string;
  error?: string;
}> {
  if (typeof navigator === "undefined" || !("bluetooth" in navigator)) {
    return {
      success: false,
      error: "Web Bluetooth API not supported in this browser. Please use Chrome/Edge.",
    };
  }

  try {
    const bluetooth = (navigator as unknown as {
      bluetooth: {
        requestDevice(options: {
          filters?: Array<{ services?: string[]; namePrefix?: string }>;
          acceptAllDevices?: boolean;
          optionalServices?: string[];
        }): Promise<{ name?: string }>;
      };
    }).bluetooth;

    const device = await bluetooth.requestDevice({
      acceptAllDevices: true,
      optionalServices: ["battery_service", "0000ffe0-0000-1000-8000-00805f9b34fb"],
    });

    return {
      success: true,
      deviceName: device.name || "BLE Smart Light Strip",
    };
  } catch (err: unknown) {
    const msg = err instanceof Error ? err.message : String(err);
    return {
      success: false,
      error: msg.includes("User cancelled") ? "Pairing cancelled by user." : msg,
    };
  }
}

/**
 * Forward Ambiance preset state to local Home Assistant / WLED / REST Webhook
 */
export async function sendHomeAssistantWebhook(
  endpointUrl: string,
  preset: AmbiancePreset,
  brightness = 100
): Promise<{ success: boolean; message: string }> {
  if (!endpointUrl || !endpointUrl.startsWith("http")) {
    return { success: false, message: "Invalid webhook URL." };
  }

  const config = AMBIANCE_PRESETS[preset];
  try {
    const res = await fetch(endpointUrl, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        event: "jarvis_ambiance_change",
        preset,
        name: config.name,
        brightness,
        primaryColor: config.primaryColor,
        secondaryColor: config.secondaryColor,
        timestamp: new Date().toISOString(),
      }),
    });

    if (res.ok) {
      return { success: true, message: `Dispatched to ${config.name} at ${endpointUrl}` };
    }
    return { success: false, message: `Webhook responded with status ${res.status}` };
  } catch (err: unknown) {
    return {
      success: false,
      message: err instanceof Error ? err.message : "Network error contacting webhook.",
    };
  }
}

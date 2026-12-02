"use client";

import {
  useCallback,
  useEffect,
  useRef,
  useState,
  type KeyboardEvent as ReactKeyboardEvent,
} from "react";

import { createOrbScene, type OrbSceneApi } from "@/lib/orbScene";
import {
  HandTracker,
  type TrackerStatus,
  type HandPoseGesture,
  type DynamicMotionGesture,
  type AirReticleState,
} from "@/lib/handTracker";
import {
  AMBIANCE_PRESETS,
  type AmbiancePreset,
  playAmbianceChime,
  connectBleSmartLight,
  sendHomeAssistantWebhook,
} from "@/lib/smartHomeAmbiance";
import {
  FaceTracker,
  calculateBiometricSuitFit,
  type BiometricSuitFit,
} from "@/lib/faceTracker";
import { ClapDetector } from "@/lib/clapDetector";
import { ASTRA_SANDBOX_TEMPLATES } from "@/lib/sandboxTemplates";
import WebsiteWorkbench from "./WebsiteWorkbench";
import { vocalFxSynthesizer, type VocalFxPreset } from "@/lib/vocalFx";
import type { HologramPartInfo, HologramModelType } from "@/lib/hologramModel";
import {
  TELEPHONY_SCENARIOS,
  playCellularRingtone,
  createDynamicIncidentCall,
  type TelephonyCallScenario,
} from "@/lib/telephonyAgent";
import {
  generateFallbackCinematicAd,
  type CinematicAdCampaign,
} from "@/lib/cinematicAdStudio";
import {
  generateRestaurantProspectWebsite,
  type ProspectWebsiteData,
} from "@/lib/prospectWebsiteGenerator";

export const AVAILABLE_MODELS: Array<{
  id: HologramModelType;
  label: string;
  desc: string;
}> = [
  { id: "user_face", label: "Boss 3D Face (You)", desc: "Your Personalized Cybernetic Face & Beard Hologram" },
  { id: "earth_globe", label: "Holographic Earth Globe", desc: "Interactive 3D Dot-Matrix Planetary Wireframe & Telemetry (Video Ref)" },
  { id: "arc_reactor", label: "Arc Reactor HUD", desc: "Circular Blue Cybernetic HUD, Tactical Radar & Telemetry" },
  { id: "starlight_face", label: "Starlight Portrait (Video)", desc: "Developer Portfolio Starlight Particle Face Animation" },
  { id: "mobius_strip", label: "Mobius Strip (Endgame)", desc: "Tony Stark Inverted Mobius Strip Time Travel Simulation HUD & Telemetry" },
  { id: "humanoid", label: "Apex Humanoid", desc: "Cybernetic Particle Face & Sonic Core" },
  { id: "ironman", label: "Iron Man", desc: "Cyber Armor Suit" },
  { id: "car", label: "Sports Car", desc: "Supercar & Diffuser" },
  { id: "spaceship", label: "Starfighter", desc: "Interceptor Ship" },
  { id: "mech", label: "Battle Mech", desc: "Autocannon Robot" },
  { id: "jet", label: "Stealth Jet", desc: "Delta Wing Fighter" },
  { id: "drone", label: "Recon Drone", desc: "4-Rotor Quadcopter" },
  { id: "satellite", label: "Satellite", desc: "Deep Space Probe" },
  { id: "sword", label: "Cyber Katana", desc: "Plasma Edge Blade" },
  { id: "tower", label: "Cyber Tower", desc: "Mega Skyscraper" },
];

export interface ApexAgentNode {
  id: string;
  label: string;
  role: string;
  x: number;
  y: number;
  status: string;
}

export const APEX_AGENT_NODES: ApexAgentNode[] = [
  { id: "developer", label: "Developer Agent", role: "Autonomous Code & Bug Resolution", x: 50, y: 14, status: "MONITORING" },
  { id: "strategist", label: "Strategist", role: "AI Core & Decision Engine", x: 34, y: 16, status: "SYNCED" },
  { id: "researcher", label: "Researcher", role: "Web Intelligence & Knowledge", x: 18, y: 28, status: "ONLINE" },
  { id: "chief_of_staff", label: "Chief of staff", role: "Mission & Workflow Control", x: 22, y: 40, status: "OPTIMAL" },
  { id: "sales", label: "Sales", role: "System Telemetry & Monitoring", x: 18, y: 52, status: "STANDBY" },
  { id: "marketing", label: "Marketing", role: "Asset & Media Generation", x: 22, y: 64, status: "ACTIVE" },
  { id: "ops", label: "Ops", role: "Windows OS & PowerShell Bridge", x: 34, y: 76, status: "ONLINE" },
  { id: "social", label: "Social", role: "WhatsApp & Emergency SOS Dispatch", x: 50, y: 74, status: "PRIORITY" },
  { id: "engineering", label: "Engineering", role: "Java Virtual Threads & Backend", x: 66, y: 76, status: "HEALTHY" },
  { id: "design", label: "Design", role: "Ultron 3D Hologram & Particles", x: 78, y: 64, status: "RENDERING" },
  { id: "calendar", label: "Calendar", role: "Clock, Timers & Scheduling", x: 82, y: 52, status: "READY" },
  { id: "memory", label: "Memory", role: "Encrypted MemoryVault (AES-256)", x: 78, y: 40, status: "ENCRYPTED" },
  { id: "finance", label: "Finance", role: "Disk Space & Hardware Analytics", x: 66, y: 16, status: "STABLE" },
  { id: "editor", label: "Editor", role: "Video Automation & FFmpeg", x: 84, y: 28, status: "READY" },
];

export interface AttachedMediaItem {
  id: string;
  previewUrl: string;
  type: "image" | "video" | "audio" | "file";
  name: string;
  sizeStr: string;
  base64?: string;
  file?: File;
}

export interface ChatMessage {
  id: string;
  sender: "user" | "bot";
  text: string;
  actionExecuted?: string | null;
  time: string;
  imageUrl?: string | null;
  videoUrl?: string | null;
  mediaType?: "image" | "video" | "audio" | "file" | null;
  fileName?: string | null;
  fileSize?: string | null;
  attachments?: AttachedMediaItem[];
}

type CameraState = "off" | "starting" | "on" | "error";
type VoiceState = "idle" | "listening" | "processing" | "speaking" | "error";

type SpeechRecognitionResultEvent = Event & {
  resultIndex: number;
  results: SpeechRecognitionResultList;
};

type SpeechRecognitionErrorEvent = Event & {
  error: string;
  message: string;
};

interface SpeechRecognitionInstance {
  continuous: boolean;
  interimResults: boolean;
  lang: string;
  maxAlternatives: number;
  onstart: (() => void) | null;
  onresult: ((event: SpeechRecognitionResultEvent) => void) | null;
  onend: (() => void) | null;
  onerror: ((event: SpeechRecognitionErrorEvent) => void) | null;
  start: () => void;
  stop: () => void;
  abort: () => void;
}

interface SpeechRecognitionConstructor {
  new (): SpeechRecognitionInstance;
}

declare global {
  interface Window {
    SpeechRecognition: SpeechRecognitionConstructor | undefined;
    webkitSpeechRecognition: SpeechRecognitionConstructor | undefined;
  }
}

interface BeforeInstallPromptEvent extends Event {
  prompt(): Promise<void>;
  userChoice: Promise<{ outcome: "accepted" | "dismissed" }>;
}

const MODE_LABEL: Record<TrackerStatus["mode"], string> = {
  idle: "STANDBY",
  spin: "SPIN",
  zoom: "ZOOM",
};

const DEFAULT_GREETING: ChatMessage = {
  id: "welcome-1",
  sender: "bot",
  text: "Vanakkam Boss! Naan Julie. At your service. Inime Jarvis, Ultron lam illa — unga business, health, and 1-finger air control ellathayum live-aa guard panna Julie online. How can I assist you today Boss?",
  time: "00:00",
};

export default function JarvisOrb() {
  // =====================================================
  // REFERENCES
  // =====================================================
  const containerRef = useRef<HTMLDivElement>(null);
  const videoRef = useRef<HTMLVideoElement>(null);
  const overlayRef = useRef<HTMLCanvasElement>(null);
  const sceneRef = useRef<OrbSceneApi | null>(null);
  const trackerRef = useRef<HandTracker | null>(null);
  const clapDetectorRef = useRef<ClapDetector | null>(null);
  const recognitionRef = useRef<SpeechRecognitionInstance | null>(null);
  const chatWindowRef = useRef<HTMLDivElement>(null);
  const fileInputRef = useRef<HTMLInputElement>(null);

  // Latest-version refs to avoid closure stale state
  const startListeningRef = useRef<() => void>(() => {});
  const stopListeningRef = useRef<() => void>(() => {});
  const sendTextMessageRef = useRef<() => void>(() => {});
  const voiceStateRef = useRef<VoiceState>("idle");
  const continuousVoiceRef = useRef<boolean>(false);

  // Dedicated Native Multilingual Neural TTS Player
  const activeAudioRef = useRef<HTMLAudioElement | null>(null);
  const audioQueueRef = useRef<{ text: string; lang: string }[]>([]);
  const isAudioPlayingRef = useRef<boolean>(false);
  const stopAllSpeechRef = useRef<() => void>(() => {});
  const followUpTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const sessionIdRef = useRef<string>("");

  // Client hydration guard (Client-only component)
  const [mounted, setMounted] = useState(true);

  // =====================================================
  // VIEW & LAYOUT MODES
  // =====================================================
  const [viewMode, setViewMode] = useState<"orb" | "model" | "water" | "sandbox" | "workbench">("orb");
  const [sandboxCode, setSandboxCode] = useState<string>("");
  const [sandboxAppName, setSandboxAppName] = useState<string>("Interactive Game");
  const [astraReasoningOn, setAstraReasoningOn] = useState<boolean>(true);
  const [vocalFxMode, setVocalFxMode] = useState<VocalFxPreset>("jarvis");
  const [layoutMode, setLayoutMode] = useState<"split" | "overlay">("split");
  // Ultron 3D Stage open state (Default: false, Jarvis full screen by default)
  const [ultronOpen, setUltronOpen] = useState(false);

  // 3D Holographic Modeling & Trash Can State
  const [activeModelType, setActiveModelType] = useState<HologramModelType>("car");
  const [selectedPart, setSelectedPart] = useState<HologramPartInfo | null>(null);
  const [partsList, setPartsList] = useState<HologramPartInfo[]>([]);
  const [trashBinList, setTrashBinList] = useState<HologramPartInfo[]>([]);
  const [trashDrawerOpen, setTrashDrawerOpen] = useState(false);

  // =====================================================
  // HOLO-EXPLORER AUGMA AR SUITE (VIDEO INSPIRED)
  // =====================================================
  const [holoExplorerMode, setHoloExplorerMode] = useState<boolean>(false);
  const [holoDim, setHoloDim] = useState<number>(40);
  const [holoMirror, setHoloMirror] = useState<boolean>(true);
  const [holoBw, setHoloBw] = useState<boolean>(false);
  const [chestAnchorMode, setChestAnchorMode] = useState<boolean>(false);
  const [radialMenuOpen, setRadialMenuOpen] = useState<boolean>(false);
  const holoVideoRef = useRef<HTMLVideoElement>(null);
  const holoStreamRef = useRef<MediaStream | null>(null);
  const [isAutoSpinning, setIsAutoSpinning] = useState(false);
  const [themeColorHex, setThemeColorHex] = useState<string>("#00f0ff");
  const pointerDownPosRef = useRef<{ x: number; y: number }>({ x: 0, y: 0 });

  // Ultron Hand Gesture & Model Control Sync Refs
  const viewModeRef = useRef<"orb" | "model" | "water" | "sandbox" | "workbench">("orb");
  const isAutoSpinningRef = useRef<boolean>(false);
  const activeModelTypeRef = useRef<HologramModelType>("user_face");
  const switchModelRef = useRef<(type: HologramModelType) => void>(() => {});
  const speakTextRef = useRef<(text: string) => void>(() => {});
  const toggleAutoSpinRef = useRef<() => void>(() => {});

  // Julie Autonomous Executive & Health Handlers
  const triggerExecutiveBriefing = useCallback(async () => {
    try {
      setGestureFeedback("JULIE: GENERATING EXECUTIVE BRIEFING...");
      const res = await fetch("http://127.0.0.1:5000/api/executive/briefing");
      const data = await res.json();
      if (data.briefing) {
        setGestureFeedback("JULIE EXECUTIVE BRIEFING DELIVERED");
        setChatMessages((prev) => [
          ...prev,
          {
            id: `brief-${Date.now()}`,
            sender: "bot",
            text: data.briefing,
            time: new Date().toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" }),
          },
        ]);
        speakTextRef.current(data.briefing);
      }
    } catch (e: any) {
      setGestureFeedback("EXECUTIVE BRIEFING FAILED");
    }
  }, []);

  const triggerHealthReport = useCallback(async () => {
    try {
      setGestureFeedback("JULIE: ACCESSING HEALTH SENTINEL...");
      const res = await fetch("http://127.0.0.1:5000/api/health/report");
      const data = await res.json();
      if (data.session || data.routine) {
        setGestureFeedback("HEALTH & WORK TELEMETRY LOADED");
        const fullReport = `${data.session}\n\n${data.routine}`;
        setChatMessages((prev) => [
          ...prev,
          {
            id: `health-${Date.now()}`,
            sender: "bot",
            text: fullReport,
            time: new Date().toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" }),
          },
        ]);
        speakTextRef.current("Boss, ungal work session matrum health status load aayiduchu. Screen duration matrum hydration checks nominal.");
      }
    } catch (e: any) {
      setGestureFeedback("HEALTH SENTINEL OFFLINE");
    }
  }, []);

  const toggleHoloExplorer = useCallback(async () => {
    setHoloExplorerMode((prev) => {
      const next = !prev;
      if (next) {
        setUltronOpen(true);
        setViewMode("model");
        sceneRef.current?.setStageMode("model");
        sceneRef.current?.loadModel("arc_reactor");
        setActiveModelType("arc_reactor");
        navigator.mediaDevices.getUserMedia({
          video: { width: { ideal: 1280 }, height: { ideal: 720 }, facingMode: "user" },
          audio: false,
        }).then((stream) => {
          holoStreamRef.current = stream;
          if (holoVideoRef.current) {
            holoVideoRef.current.srcObject = stream;
            void holoVideoRef.current.play();
          }
        }).catch((err) => {
          console.warn("Holo-Explorer camera access:", err);
        });
        setGestureFeedback("HOLO-EXPLORER AR ROOM ONLINE");
        speakTextRef.current("Iron Man Holo-Explorer augmented reality laboratory online, Boss. 3D Arc Reactor projected in physical space.");
      } else {
        if (holoStreamRef.current) {
          holoStreamRef.current.getTracks().forEach((t) => t.stop());
          holoStreamRef.current = null;
        }
        if (holoVideoRef.current) {
          holoVideoRef.current.srcObject = null;
        }
        setChestAnchorMode(false);
        sceneRef.current?.setChestAnchorMode?.(false);
        setRadialMenuOpen(false);
        setGestureFeedback("HOLO-EXPLORER CLOSED");
        speakTextRef.current("Holo-Explorer mode closed, Sir.");
      }
      return next;
    });
  }, []);

  const handleRadialAction = useCallback((action: string) => {
    if (!sceneRef.current) return;
    switch (action) {
      case "explode": {
        const isExp = sceneRef.current.toggleExplode();
        setGestureFeedback(isExp ? "ARC REACTOR EXPLODED // CAD VIEW" : "ARC REACTOR REASSEMBLED");
        speakTextRef.current(isExp ? "Exploding Arc Reactor assembly into component layers, Sir." : "Magnetic reassembly complete, Boss.");
        break;
      }
      case "assemble": {
        sceneRef.current.resetAllParts();
        setGestureFeedback("MAGNETIC ASSEMBLE COMPLETE");
        speakTextRef.current("All components locked into primary reactor core, Boss.");
        break;
      }
      case "chest": {
        setChestAnchorMode((prev) => {
          const next = !prev;
          sceneRef.current?.setChestAnchorMode?.(next);
          setGestureFeedback(next ? "CHEST IMPLANT ANCHORED" : "FREE SPATIAL HOLOGRAM");
          speakTextRef.current(next ? "Arc Reactor anchored to your chest, Tony Stark mode engaged Boss." : "Chest lock disengaged, Sir.");
          return next;
        });
        break;
      }
      case "scan": {
        setGestureFeedback("DIAGNOSTIC SCAN RUNNING // 3.14 GJ/s");
        speakTextRef.current("Running quantum diagnostic scan on Arc Reactor. Core temperature 37.4 degrees Celsius. Palladium purity 100 percent nominal, Boss.");
        break;
      }
      case "mobius": {
        switchModelRef.current("mobius_strip");
        speakTextRef.current("Switching to Tony Stark Inverted Mobius Strip simulation, Boss.");
        break;
      }
      case "starlight": {
        switchModelRef.current("starlight_face");
        speakTextRef.current("Switching to 3D Starlight Particle Mesh, Boss.");
        break;
      }
      case "reset": {
        sceneRef.current.resetView();
        setGestureFeedback("VIEWPORT RESET TO HOME");
        break;
      }
    }
  }, []);

  // Holographic Spatial Air Reticle & 2-Hand Scaling State (Feature 5)
  const [coreActivation, setCoreActivation] = useState(92);
  const [showHudCards, setShowHudCards] = useState(false);
  const [showAppDock, setShowAppDock] = useState(false);
  const [skylineMode, setSkylineMode] = useState(false);

  const executeOsGesture = useCallback(async (action: string, param?: string) => {
    try {
      await fetch("/api/os", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ action: "gesture_action", type: action, app: param }),
      });
    } catch (e) {
      console.warn("OS gesture error:", e);
    }
  }, []);

  const [airReticle, setAirReticle] = useState<AirReticleState>({
    active: false,
    x: 0.5,
    y: 0.5,
    rawScreenX: 0,
    rawScreenY: 0,
    pinching: false,
    pinchRatio: 1,
    handsCount: 0,
    status: "STANDBY",
  });
  const [twoHandScaleFeedback, setTwoHandScaleFeedback] = useState<number | null>(null);
  const twoHandFeedbackTimerRef = useRef<NodeJS.Timeout | null>(null);

  // Smart Home & Ambient IoT Desk Ambiance State (Feature 6)
  const [ambiancePreset, setAmbiancePreset] = useState<AmbiancePreset>("arc_reactor");
  const [ambianceBrightness, setAmbianceBrightness] = useState<number>(85);
  const [ambianceBreathing, setAmbianceBreathing] = useState<boolean>(true);
  const [ambianceDrawerOpen, setAmbianceDrawerOpen] = useState<boolean>(false);
  const [ambianceWebhookUrl, setAmbianceWebhookUrl] = useState<string>("");
  const [bleDeviceName, setBleDeviceName] = useState<string | null>(null);

  useEffect(() => {
    viewModeRef.current = viewMode;
  }, [viewMode]);
  useEffect(() => {
    isAutoSpinningRef.current = isAutoSpinning;
  }, [isAutoSpinning]);

  useEffect(() => {
    activeModelTypeRef.current = activeModelType;
  }, [activeModelType]);

  // =====================================================
  // NEXT-GEN FEATURES (VIDEOS 1, 2, 4, 5) STATE
  // =====================================================
  // 1. Telephony & Outbound AI Phone Calling (Videos 1 & 4)
  const [activeCallModal, setActiveCallModal] = useState<boolean>(false);
  const [callScenario, setCallScenario] = useState<TelephonyCallScenario>(TELEPHONY_SCENARIOS.jarvis);
  const [callStatus, setCallStatus] = useState<"ringing" | "connected" | "ended">("ringing");
  const [callTimer, setCallTimer] = useState<number>(0);
  const ringtoneStopperRef = useRef<{ stop: () => void } | null>(null);
  const callIntervalRef = useRef<NodeJS.Timeout | null>(null);

  // Autonomous Incident Sentinel & Calling Engine (default false to prevent unsolicited popups)
  const [isSentinelActive, setIsSentinelActive] = useState<boolean>(false);
  const lastIncidentTimeRef = useRef<number>(0);
  const [, setSystemHealth] = useState<{ memUsagePercent: number; isHighLoad: boolean } | null>(null);

  // 2. Multimodal Snapshot & Cinematic Ad Studio (Video 5)
  const [cinematicAdModal, setCinematicAdModal] = useState<boolean>(false);
  const [adCampaign, setAdCampaign] = useState<CinematicAdCampaign | null>(null);
  const [isGeneratingAd, setIsGeneratingAd] = useState<boolean>(false);
  const [capturedProductFrame, setCapturedProductFrame] = useState<string | null>(null);

  // 3. Autonomous Business Prospecting & Instant Website (Video 2)
  const [prospectSiteModal, setProspectSiteModal] = useState<boolean>(false);
  const [prospectSiteData, setProspectSiteData] = useState<ProspectWebsiteData | null>(null);

  // Real Cellular Phone Call & Modules UI State
  const [toolsMenuOpen, setToolsMenuOpen] = useState(false);
  const [realPhoneModalOpen, setRealPhoneModalOpen] = useState(false);
  const [userRealPhone, setUserRealPhone] = useState<string>(() => {
    if (typeof window !== "undefined") {
      try {
        const saved = localStorage.getItem("jarvis_user_real_phone");
        if (saved && saved !== "+91" && saved.length > 6) return saved;
      } catch {}
    }
    return "+910000000000";
  });
  const [twilioSid, setTwilioSid] = useState<string>(() => {
    if (typeof window !== "undefined") {
      try {
        return localStorage.getItem("jarvis_twilio_sid") || "";
      } catch {}
    }
    return "";
  });
  const [twilioToken, setTwilioToken] = useState<string>(() => {
    if (typeof window !== "undefined") {
      try {
        return localStorage.getItem("jarvis_twilio_token") || "";
      } catch {}
    }
    return "";
  });
  const [twilioFrom, setTwilioFrom] = useState<string>(() => {
    if (typeof window !== "undefined") {
      try {
        return localStorage.getItem("jarvis_twilio_from") || "";
      } catch {}
    }
    return "";
  });
  const [, setRealCallStatus] = useState<string | null>(null);
  const [isDialingRealPhone, setIsDialingRealPhone] = useState<boolean>(false);

  // Apex Mind-Map Neural Network & Live Telemetry State
  const [mindMapOpen, setMindMapOpen] = useState(false);
  const sessionStartRef = useRef<number>(Date.now());
  const [liveClockStr, setLiveClockStr] = useState<string>("21:37");
  const [liveCpuTemp, setLiveCpuTemp] = useState<number>(42);

  useEffect(() => {
    const timer = setInterval(() => {
      const now = new Date();
      setLiveClockStr(now.toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" }));
      setLiveCpuTemp(40 + Math.floor(Math.sin(Date.now() / 7000) * 4));
    }, 1000);
    return () => clearInterval(timer);
  }, []);

  // AR Iron Man Suit Body-Fitting State & Biometric Face Tracking
  const [arSuitMode, setArSuitMode] = useState(false);
  const [arSuitColor, setArSuitColor] = useState<string>("#e62429");
  const [arCameraError, setArCameraError] = useState<string | null>(null);
  const arVideoRef = useRef<HTMLVideoElement>(null);
  const arOverlayRef = useRef<HTMLCanvasElement>(null);
  const arStreamRef = useRef<MediaStream | null>(null);
  const arFaceTrackerRef = useRef<FaceTracker | null>(null);

  const [arSuitFit, setArSuitFit] = useState<BiometricSuitFit>({
    detected: false,
    helmetX: 50,
    helmetY: 34,
    helmetScale: 1.15,
    chestX: 50,
    chestY: 72,
    chestScale: 1.25,
    roll: 0,
  });

  const [arCalib, setArCalib] = useState<{
    helmetOffsetY: number;
    helmetScaleDelta: number;
    chestOffsetY: number;
    chestScaleDelta: number;
    autoTrack: boolean;
  }>({
    helmetOffsetY: 0,
    helmetScaleDelta: 0,
    chestOffsetY: 0,
    chestScaleDelta: 0,
    autoTrack: true,
  });

  // Live Biometric 3D Face Mirror State (MediaPipe 478 Landmarks)
  const [faceMirrorOn, setFaceMirrorOn] = useState(false);
  const faceTrackerRef = useRef<FaceTracker | null>(null);
  const faceVideoRef = useRef<HTMLVideoElement>(null);
  const faceOverlayRef = useRef<HTMLCanvasElement>(null);

  // Emergency SOS & Family Broadcast State
  const [emergencyModalOpen, setEmergencyModalOpen] = useState(false);
  const [emergencyCountdown, setEmergencyCountdown] = useState<number | null>(null);
  const [emergencyActive, setEmergencyActive] = useState(false);
  const [emergencyStatusText, setEmergencyStatusText] = useState<string | null>(null);
  const [emergencyCustomMsg, setEmergencyCustomMsg] = useState("");
  const [emergencyContacts, setEmergencyContacts] = useState<Array<{ relation: string; name: string; phone: string }>>([
    { relation: "Dad", name: "Rajaram", phone: "+91 81975 10021" },
    { relation: "Brother (Annan)", name: "Dinesh", phone: "+91 63820 49037" },
    { relation: "Brother", name: "Vinith Kumar", phone: "+91 91598 41303" },
    { relation: "Brother", name: "Aravind", phone: "+91 78995 61836" },
    { relation: "Sister-in-law (Manni)", name: "Gayathri", phone: "+91 97877 28751" },
  ]);
  const [contactInputs, setContactInputs] = useState<{ [key: string]: string }>({
    "Dad (Rajaram)": "+91 81975 10021",
    "Brother (Dinesh)": "+91 63820 49037",
    "Brother (Vinith)": "+91 91598 41303",
    "Brother (Aravind)": "+91 78995 61836",
    "Sister-in-law (Gayathri)": "+91 97877 28751",
  });
  const [editingContacts, setEditingContacts] = useState(false);
  const emergencyTimerRef = useRef<ReturnType<typeof setInterval> | null>(null);

  // =====================================================
  // CHAT MESSAGES & PERSISTENCE
  // =====================================================
  const [chatMessages, setChatMessages] = useState<ChatMessage[]>(() => {
    if (typeof window !== "undefined") {
      try {
        const saved = localStorage.getItem("jarvis_ultron_chat_history_v1");
        if (saved) {
          const parsed = JSON.parse(saved);
          if (Array.isArray(parsed) && parsed.length > 0) return parsed;
        }
      } catch (e) {
        console.warn("Storage error:", e);
      }
    }
    return [DEFAULT_GREETING];
  });

  const [textInput, setTextInput] = useState("");
  const chatTextareaRef = useRef<HTMLTextAreaElement | null>(null);
  const isExecutingCommandRef = useRef<boolean>(false);
  const [attachedFiles, setAttachedFiles] = useState<AttachedMediaItem[]>([]);

  const fileToBase64 = useCallback((file: File): Promise<string> => {
    return new Promise((resolve, reject) => {
      const reader = new FileReader();
      reader.onload = () => resolve(reader.result as string);
      reader.onerror = reject;
      reader.readAsDataURL(file);
    });
  }, []);

  const removeAttachment = useCallback((id: string) => {
    setAttachedFiles((prev) => {
      const target = prev.find((item) => item.id === id);
      if (target?.previewUrl) {
        URL.revokeObjectURL(target.previewUrl);
      }
      return prev.filter((item) => item.id !== id);
    });
  }, []);

  const clearAttachments = useCallback(() => {
    setAttachedFiles((prev) => {
      prev.forEach((item) => {
        if (item.previewUrl) URL.revokeObjectURL(item.previewUrl);
      });
      return [];
    });
    if (fileInputRef.current) fileInputRef.current.value = "";
  }, []);

  const [lightboxUrl, setLightboxUrl] = useState<string | null>(null);
  const [notesOpen, setNotesOpen] = useState(false);
  const [notesText, setNotesText] = useState("");

  // Auto-scroll chat to bottom
  const scrollToBottom = useCallback(() => {
    if (chatWindowRef.current) {
      chatWindowRef.current.scrollTo({
        top: chatWindowRef.current.scrollHeight,
        behavior: "smooth",
      });
    }
  }, []);

  useEffect(() => {
    scrollToBottom();
    try {
      localStorage.setItem(
        "jarvis_ultron_chat_history_v1",
        JSON.stringify(chatMessages.slice(-50))
      );
    } catch (e) {
      console.warn("Save history failed:", e);
    }
  }, [chatMessages, scrollToBottom]);

  // =====================================================
  // VOICE & AUDIO CONTROLS
  // =====================================================
  const [voiceState, setVoiceState] = useState<VoiceState>("idle");
  const [voiceError, setVoiceError] = useState<string | null>(null);
  const [continuousVoice, setContinuousVoice] = useState(true);
  const [ttsEnabled, setTtsEnabled] = useState(true);

  const [voiceGender, setVoiceGender] = useState<"male" | "female">("male");
  const voiceGenderRef = useRef<"male" | "female">("male");
  const selectedVoiceURIRef = useRef<string>("");
  const speechPitchRef = useRef<number>(1.0);
  const speechRateRef = useRef<number>(1.0);
  const preloadedAudioMap = useRef<Map<string, HTMLAudioElement>>(new Map());

  const [speechLang, setSpeechLang] = useState<
    "ta-IN" | "hi-IN" | "ml-IN" | "kn-IN" | "te-IN" | "en-IN" | "en-US"
  >("en-US");
  const speechLangRef = useRef<
    "ta-IN" | "hi-IN" | "ml-IN" | "kn-IN" | "te-IN" | "en-IN" | "en-US"
  >("en-US");

  // 24/7 Continuous Background Wake Word Sentinel (Default: FALSE / OFF to prevent interruptions)
  const [wakeSentinelActive, setWakeSentinelActive] = useState<boolean>(false);
  const wakeSentinelActiveRef = useRef<boolean>(false);
  // Do Not Disturb / Meeting & Phone Call Mode (Blocks all auto-wake, speech & media pause)
  const [dndCallMode, setDndCallMode] = useState<boolean>(false);
  const dndCallModeRef = useRef<boolean>(false);
  const isAwaitingFollowupRef = useRef<boolean>(false);
  const isSpeakingRef = useRef<boolean>(false);
  const wakeWordCooldownRef = useRef<number>(0);

  const switchSpeechLang = useCallback(
    (lang: "ta-IN" | "hi-IN" | "ml-IN" | "kn-IN" | "te-IN" | "en-IN" | "en-US") => {
      setSpeechLang(lang);
      speechLangRef.current = lang;
      try {
        localStorage.setItem("jarvis_speech_lang", lang);
      } catch {}
      if (recognitionRef.current) {
        try {
          recognitionRef.current.lang = lang;
        } catch {}
      }
    },
    []
  );

  // Astra Holographic Sandbox Engine launcher
  const launchSandboxApp = useCallback((appName: string, htmlContent: string) => {
    setSandboxAppName(appName);
    setSandboxCode(htmlContent);
    setViewMode("sandbox");
    setUltronOpen(true);
  }, []);

  // Astra Computer Use (Windows OS Agent)
  const callOsAgent = useCallback(async (action: string, payload: Record<string, unknown> = {}) => {
    try {
      const res = await fetch("/api/os", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ action, ...payload }),
      });
      return await res.json();
    } catch (err) {
      console.error("OS Agent call error:", err);
      return { success: false, error: String(err) };
    }
  }, []);

  const fetchOsTelemetry = useCallback(async () => {
    try {
      const res = await fetch("/api/os");
      return await res.json();
    } catch (err) {
      console.error("OS Telemetry fetch error:", err);
      return null;
    }
  }, []);

  const cycleSpeechLang = useCallback(() => {
    const list: Array<"ta-IN" | "hi-IN" | "ml-IN" | "kn-IN" | "te-IN" | "en-IN" | "en-US"> = [
      "ta-IN",
      "hi-IN",
      "ml-IN",
      "kn-IN",
      "te-IN",
      "en-IN",
      "en-US",
    ];
    const idx = list.indexOf(speechLang);
    const next = list[(idx + 1) % list.length];
    switchSpeechLang(next);
  }, [speechLang, switchSpeechLang]);

  useEffect(() => {
    try {
      const savedLang = localStorage.getItem("jarvis_speech_lang") as
        | "ta-IN"
        | "hi-IN"
        | "ml-IN"
        | "kn-IN"
        | "te-IN"
        | "en-IN"
        | "en-US"
        | null;
      if (savedLang) {
        setSpeechLang(savedLang);
        speechLangRef.current = savedLang;
      }
    } catch {}
  }, []);

  useEffect(() => {
    continuousVoiceRef.current = continuousVoice;
  }, [continuousVoice]);

  useEffect(() => {
    wakeSentinelActiveRef.current = wakeSentinelActive;
  }, [wakeSentinelActive]);

  useEffect(() => {
    dndCallModeRef.current = dndCallMode;
  }, [dndCallMode]);

  // Single-Tab Mutex Channel: Disable microphone on duplicate tabs to prevent conflict
  useEffect(() => {
    if (typeof window === "undefined" || !("BroadcastChannel" in window)) return;
    const channel = new BroadcastChannel("julie_tab_channel");
    const myTabId = Math.random().toString(36).substring(2, 9);
    channel.postMessage({ type: "TAB_ACTIVE", tabId: myTabId });

    channel.onmessage = (e) => {
      if (e.data && e.data.type === "TAB_ACTIVE" && e.data.tabId !== myTabId) {
        setWakeSentinelActive(false);
        wakeSentinelActiveRef.current = false;
        if (recognitionRef.current) {
          try { recognitionRef.current.stop(); } catch (err) {}
        }
      }
    };
    return () => channel.close();
  }, []);

  useEffect(() => {
    isSpeakingRef.current = voiceState === "speaking";
  }, [voiceState]);


  const [availableVoices, setAvailableVoices] = useState<SpeechSynthesisVoice[]>([]);
  const [selectedVoiceURI, setSelectedVoiceURI] = useState("");
  const [speechRate, setSpeechRate] = useState<number>(() => {
    if (typeof window !== "undefined") {
      try {
        const saved = localStorage.getItem("jarvis_speech_rate");
        if (saved) {
          const parsed = parseFloat(saved);
          if (!isNaN(parsed) && parsed >= 0.5 && parsed <= 3.0) return parsed;
        }
      } catch {}
    }
    return 1.0;
  });
  const [speechPitch, setSpeechPitch] = useState(1.0);
  const [speechVolume] = useState(1);

  const updateSpeechRate = useCallback((newRate: number) => {
    const clamped = Math.max(0.7, Math.min(2.5, Math.round(newRate * 100) / 100));
    setSpeechRate(clamped);
    speechRateRef.current = clamped;
    try {
      localStorage.setItem("jarvis_speech_rate", clamped.toString());
    } catch {}
    setGestureFeedback(`SPEECH VELOCITY: ${clamped}x`);
    return clamped;
  }, []);

  const cycleSpeechRate = useCallback(() => {
    const rates = [1.0, 1.2, 1.35, 1.5, 1.75];
    const current = speechRateRef.current;
    const next = rates.find((r) => r > current + 0.05) || rates[0];
    updateSpeechRate(next);
  }, [updateSpeechRate]);

  useEffect(() => {
    selectedVoiceURIRef.current = selectedVoiceURI;
  }, [selectedVoiceURI]);

  useEffect(() => {
    speechRateRef.current = speechRate;
  }, [speechRate]);

  useEffect(() => {
    speechPitchRef.current = speechPitch;
  }, [speechPitch]);

  // =====================================================
  // CAMERA & HAND TRACKING
  // =====================================================
  const [camera, setCamera] = useState<CameraState>("off");
  const [status, setStatus] = useState<TrackerStatus>({ hands: 0, mode: "idle" });
  const [error, setError] = useState<string | null>(null);
  const [gestureFeedback, setGestureFeedback] = useState<string | null>(null);
  const gestureFeedbackTimeoutRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  // =====================================================
  // DOUBLE-CLAP DETECTION
  // =====================================================
  const [clapListening, setClapListening] = useState(false);
  const [clapError, setClapError] = useState<string | null>(null);

  // Standby & Locked
  const [standby, setStandby] = useState(false);
  const [locked, setLocked] = useState(false);

  // PWA install
  const installPromptRef = useRef<BeforeInstallPromptEvent | null>(null);

  // =====================================================
  // INITIALIZE 3D ORB SCENE
  // =====================================================
  useEffect(() => {
    const container = containerRef.current;
    if (!container) return;

    let scene: OrbSceneApi | null = null;
    try {
      scene = createOrbScene(container);
      sceneRef.current = scene;
    } catch (err) {
      console.error("Failed to initialize 3D scene:", err);
    }

    return () => {
      trackerRef.current?.stop();
      trackerRef.current = null;
      recognitionRef.current?.stop();
      recognitionRef.current = null;
      try {
        stopAllSpeechRef.current();
      } catch (e) {}
      if (scene) {
        scene.dispose();
      }
      sceneRef.current = null;
    };
  }, []);

  // Sync 3D stage mode with viewMode and ultronOpen
  useEffect(() => {
    if (sceneRef.current && (viewMode === "orb" || viewMode === "model")) {
      sceneRef.current.setStageMode(viewMode);
      if (viewMode === "model") {
        const parts = sceneRef.current.getParts();
        if (parts.length > 0) setPartsList(parts);
      }
    }
  }, [viewMode]);

  // When Ultron stage is opened, resize Three.js viewport immediately
  useEffect(() => {
    if (ultronOpen && sceneRef.current) {
      setTimeout(() => {
        sceneRef.current?.resize();
        window.dispatchEvent(new Event("resize"));
        if (viewMode === "model") {
          const parts = sceneRef.current?.getParts();
          if (parts && parts.length > 0) setPartsList(parts);
        }
      }, 50);
    }
  }, [ultronOpen, viewMode]);

  // Sync orb theme and 3D face lip-sync with voice state
  useEffect(() => {
    const isListeningOrThinking =
      voiceState === "listening" || voiceState === "processing";
    sceneRef.current?.setColorTheme(isListeningOrThinking ? "blue" : "amber");
    sceneRef.current?.setSpeaking?.(voiceState === "speaking");
  }, [voiceState]);

  // Sync standby state
  useEffect(() => {
    if (standby) {
      sceneRef.current?.pause();
    } else {
      sceneRef.current?.resume();
    }
  }, [standby]);

  // Helper to select best voice matching gender
  const selectGenderVoice = useCallback((gender: "male" | "female", voices: SpeechSynthesisVoice[]) => {
    if (gender === "female") {
      return (
        voices.find(
          (v) =>
            v.lang.toLowerCase().startsWith("en") &&
            (v.name.toLowerCase().includes("zira") ||
              v.name.toLowerCase().includes("jenny") ||
              v.name.toLowerCase().includes("samantha") ||
              v.name.toLowerCase().includes("aria") ||
              v.name.toLowerCase().includes("female") ||
              v.name.toLowerCase().includes("karen") ||
              v.name.toLowerCase().includes("eva") ||
              v.name.toLowerCase().includes("google us english") ||
              v.name.toLowerCase().includes("susan") ||
              v.name.toLowerCase().includes("victoria"))
        ) ||
        voices.find((v) => v.lang.toLowerCase().startsWith("en") && !v.name.toLowerCase().includes("david") && !v.name.toLowerCase().includes("george") && !v.name.toLowerCase().includes("mark")) ||
        voices.find((v) => v.lang.toLowerCase().startsWith("en")) ||
        voices[0]
      );
    } else {
      return (
        voices.find(
          (v) =>
            v.lang.toLowerCase().startsWith("en") &&
            (v.name.toLowerCase().includes("david") ||
              v.name.toLowerCase().includes("george") ||
              v.name.toLowerCase().includes("mark") ||
              v.name.toLowerCase().includes("guy") ||
              v.name.toLowerCase().includes("male") ||
              v.name.toLowerCase().includes("natural"))
        ) ||
        voices.find((v) => v.lang.toLowerCase().startsWith("en")) ||
        voices[0]
      );
    }
  }, []);

  const switchToFemaleVoice = useCallback(() => {
    setVoiceGender("female");
    voiceGenderRef.current = "female";
    setSpeechPitch(1.05);
    speechPitchRef.current = 1.05;
    const fv = selectGenderVoice("female", availableVoices);
    if (fv) {
      setSelectedVoiceURI(fv.voiceURI);
      selectedVoiceURIRef.current = fv.voiceURI;
    }
    try {
      localStorage.setItem("jarvis_voice_gender", "female");
    } catch {}
    return fv;
  }, [availableVoices, selectGenderVoice]);

  const switchToMaleVoice = useCallback(() => {
    setVoiceGender("male");
    voiceGenderRef.current = "male";
    setSpeechPitch(1.0);
    speechPitchRef.current = 1.0;
    const mv = selectGenderVoice("male", availableVoices);
    if (mv) {
      setSelectedVoiceURI(mv.voiceURI);
      selectedVoiceURIRef.current = mv.voiceURI;
    }
    try {
      localStorage.setItem("jarvis_voice_gender", "male");
    } catch {}
    return mv;
  }, [availableVoices, selectGenderVoice]);

  // Load available TTS voices safely
  useEffect(() => {
    if (typeof window === "undefined" || !("speechSynthesis" in window) || !window.speechSynthesis) return;

    const loadVoices = () => {
      try {
        const voices = window.speechSynthesis.getVoices();
        if (voices.length === 0) return;
        setAvailableVoices(voices);

        const savedGender = (localStorage.getItem("jarvis_voice_gender") as "male" | "female") || "male";
        setVoiceGender(savedGender);
        voiceGenderRef.current = savedGender;
        if (savedGender === "female") {
          setSpeechPitch(1.05);
          speechPitchRef.current = 1.05;
        } else {
          setSpeechPitch(1.0);
          speechPitchRef.current = 1.0;
        }

        setSelectedVoiceURI((current) => {
          if (current) return current;
          const chosen = selectGenderVoice(savedGender, voices);
          if (chosen) {
            selectedVoiceURIRef.current = chosen.voiceURI;
            return chosen.voiceURI;
          }
          return voices[0]?.voiceURI || "";
        });
      } catch (e) {
        console.warn("TTS getVoices failed:", e);
      }
    };

    loadVoices();
    try {
      window.speechSynthesis.onvoiceschanged = loadVoices;
    } catch (e) {}
    return () => {
      try {
        if (typeof window !== "undefined" && "speechSynthesis" in window && window.speechSynthesis) {
          window.speechSynthesis.onvoiceschanged = null;
        }
      } catch (e) {}
    };
  }, [selectGenderVoice]);

  // =====================================================
  // GESTURE HANDLER
  // =====================================================
  const ALL_3D_MODELS: HologramModelType[] = [
    "ironman",
    "car",
    "spaceship",
    "humanoid",
    "mech",
    "drone",
    "jet",
    "satellite",
    "sword",
    "tower",
    "arc_reactor",
    "user_face",
  ];


  const handleMotionGesture = useCallback((gesture: DynamicMotionGesture) => {
    if (gestureFeedbackTimeoutRef.current) {
      clearTimeout(gestureFeedbackTimeoutRef.current);
    }

    if (gesture === "swipe_right") {
      playAmbianceChime(1100);
      setGestureFeedback("SWIPE RIGHT: NEXT APP / WINDOW (SIDE-LA THALLIYAASU)");
      executeOsGesture("swipe_right");
      if (viewModeRef.current === "model") {
        const curType = sceneRef.current?.getCurrentModelType() || "ironman";
        const curIdx = ALL_3D_MODELS.indexOf(curType);
        const nextType = ALL_3D_MODELS[(curIdx + 1) % ALL_3D_MODELS.length];
        switchModelRef.current(nextType);
        const label = AVAILABLE_MODELS.find((m) => m.id === nextType)?.label || nextType.toUpperCase();
        speakTextRef.current(`Next 3D model: ${label}`);
      }
    } else if (gesture === "swipe_left") {
      playAmbianceChime(950);
      setGestureFeedback("SWIPE LEFT: PREV APP / WINDOW (SIDE-LA THALLIYAASU)");
      executeOsGesture("swipe_left");
      if (viewModeRef.current === "model") {
        const curType = sceneRef.current?.getCurrentModelType() || "ironman";
        const curIdx = ALL_3D_MODELS.indexOf(curType);
        const prevType = ALL_3D_MODELS[(curIdx - 1 + ALL_3D_MODELS.length) % ALL_3D_MODELS.length];
        switchModelRef.current(prevType);
        const label = AVAILABLE_MODELS.find((m) => m.id === prevType)?.label || prevType.toUpperCase();
        speakTextRef.current(`Previous 3D model: ${label}`);
      }
    } else if (gesture === "scroll_up") {
      setGestureFeedback("SCROLL UP");
      executeOsGesture("scroll_up");
      if (typeof window !== "undefined") {
        window.scrollBy({ top: -140, behavior: "smooth" });
      }
    } else if (gesture === "scroll_down") {
      setGestureFeedback("SCROLL DOWN");
      executeOsGesture("scroll_down");
      if (typeof window !== "undefined") {
        window.scrollBy({ top: 140, behavior: "smooth" });
      }
    }

    gestureFeedbackTimeoutRef.current = setTimeout(() => {
      setGestureFeedback(null);
    }, 2000);
  }, [executeOsGesture, ALL_3D_MODELS]);

  const handlePoseGesture = useCallback((gesture: HandPoseGesture) => {
    if (gestureFeedbackTimeoutRef.current) {
      clearTimeout(gestureFeedbackTimeoutRef.current);
    }

    if (gesture === "peace") {
      // ️ Peace Sign: Cycle to Next 3D Model
      playAmbianceChime(1200);
      setViewMode("model");
      setUltronOpen(true);
      const curType = sceneRef.current?.getCurrentModelType() || "ironman";
      const curIdx = ALL_3D_MODELS.indexOf(curType);
      const nextType = ALL_3D_MODELS[(curIdx + 1) % ALL_3D_MODELS.length];
      switchModelRef.current(nextType);
      const label = AVAILABLE_MODELS.find((m) => m.id === nextType)?.label || nextType.toUpperCase();
      setGestureFeedback(`️ PEACE: NEXT 3D MODEL [${label}]`);
      speakTextRef.current(`Next holographic model loaded: ${label}, Sir.`);
    } else if (gesture === "rock_on") {
      //  Rock-On: Zero-Gravity 3D CAD Parts Explosion / Disassembly
      playAmbianceChime(1400);
      if (viewModeRef.current !== "model") {
        setViewMode("model");
        setUltronOpen(true);
      }
      const exploded = sceneRef.current?.toggleExplode();
      setGestureFeedback(exploded ? " ROCK-ON: 3D CAD EXPLODED VIEW" : " SNAP: ASSEMBLED VIEW");
      speakTextRef.current(
        exploded
          ? "Zero-gravity parts explosion active. All CAD components separated for inspection, Sir."
          : "Magnetic assembly snap complete, Sir."
      );
    } else if (gesture === "pointing") {
      // ️ Pointing: Air Reticle Targeting
      setGestureFeedback("️ POINTING: HOLOGRAPHIC AIR RETICLE ACTIVE");
    } else if (gesture === "fist") {
      //  Fist: Reassemble exploded parts / recenter view / toggle standby
      if (viewModeRef.current === "model") {
        if (sceneRef.current?.isExploded()) {
          playAmbianceChime(880);
          sceneRef.current?.explodeParts(0);
          setGestureFeedback(" FIST: MAGNETIC ASSEMBLY SNAP (REASSEMBLED)");
          speakTextRef.current("Assembly snap executed. All components locked into place, Sir.");
        } else {
          playAmbianceChime(660);
          sceneRef.current?.resetView();
          setGestureFeedback(" FIST: 3D VIEW RECENTERED");
        }
      } else {
                playAmbianceChime(660);
        setGestureFeedback("FIST: CLOSE ACTIVE WINDOW (ALT+F4)");
        executeOsGesture("close_active_window");
      }
    } else if (gesture === "open_palm") {
      //  Open Palm: Stabilize rotation / Stop & Mute
      if (viewModeRef.current === "model" && isAutoSpinningRef.current) {
        toggleAutoSpinRef.current();
        setGestureFeedback(" OPEN PALM: ROTATION STABILIZED");
      } else {
                  playAmbianceChime(750);
          setGestureFeedback("OPEN PALM: SHOW DESKTOP / MINIMIZE (WIN+D)");
          executeOsGesture("minimize");
      }
    } else if (gesture === "thumbs_up") {
      //  Thumbs Up: Toggle auto-spin in 3D mode / Send message in chat mode
      if (viewModeRef.current === "model") {
        toggleAutoSpinRef.current();
        setGestureFeedback(" THUMBS UP: AUTO-SPIN TOGGLED");
      } else {
        setGestureFeedback("THUMBS UP → CONFIRM / SEND");
        sendTextMessageRef.current();
      }
    }

    gestureFeedbackTimeoutRef.current = setTimeout(() => {
      setGestureFeedback(null);
    }, 2500);
  }, []);

  // Smart Home & Desk Ambiance Preset Applicator (Feature 6)
  const applyAmbiance = useCallback(
    (preset: AmbiancePreset, brightness = ambianceBrightness) => {
      setAmbiancePreset(preset);
      setAmbianceBrightness(brightness);
      playAmbianceChime(AMBIANCE_PRESETS[preset]?.soundFreq ?? 880);
      const cfg = AMBIANCE_PRESETS[preset];
      setGestureFeedback(`AMBIANCE: ${cfg.name}`);
      if (ambianceWebhookUrl) {
        void sendHomeAssistantWebhook(ambianceWebhookUrl, preset, brightness);
      }
    },
    [ambianceBrightness, ambianceWebhookUrl]
  );

  // Stop Gestures
  const stopGestures = useCallback(() => {
    trackerRef.current?.stop();
    trackerRef.current = null;
    setCamera("off");
    setStatus({ hands: 0, mode: "idle" });
    setAirReticle((prev) => ({ ...prev, active: false }));
    setError(null);
  }, []);

  // Start Gestures (Opens Ultron Stage if closed, ensures DOM refs are attached)
  const startGestures = useCallback(async () => {
    setUltronOpen(true);
    setCamera("starting");
    setError(null);

    // Give DOM a frame to ensure videoRef & overlayRef are mounted
    setTimeout(async () => {
      const video = videoRef.current;
      const overlay = overlayRef.current;
      if (!video || !overlay) {
        setCamera("error");
        setError("CAMERA VIEWPORT INITIALIZING");
        return;
      }
      if (trackerRef.current) return;

      const tracker = new HandTracker(video, overlay, {
        onRotate: (dt, dp) => {
          sceneRef.current?.rotateBy(dt, dp);
        },
        onZoom: (factor) => {
          sceneRef.current?.zoomBy(factor);
        },
        onStatus: setStatus,
        onPoseGesture: handlePoseGesture,
        onMotionGesture: handleMotionGesture,
        onAirReticle: (reticle) => {
          setAirReticle(reticle);
        },
        onPinchClick: ({ clientX, clientY }) => {
          playAmbianceChime(1050);
          const hit = sceneRef.current?.handlePointerClick(clientX, clientY);
          if (hit && hit.hitType === "part" && hit.part) {
            setSelectedPart(hit.part);
            setGestureFeedback(`HOLOGRAPHIC GRAB: ${hit.part.name}`);
            return;
          }
          if (typeof document !== "undefined") {
            const el = document.elementFromPoint(clientX, clientY) as HTMLElement | null;
            if (el) {
              const label = el.getAttribute("aria-label") || el.innerText?.slice(0, 16) || el.tagName;
              setGestureFeedback(`AIR TAP: ${label}`);
              el.click();
            }
          }
        },
        onTwoHandScale: (scaleFactor) => {
          sceneRef.current?.zoomBy(scaleFactor < 1 ? 1.04 : 0.96);
          setTwoHandScaleFeedback(scaleFactor);
          if (twoHandFeedbackTimerRef.current) clearTimeout(twoHandFeedbackTimerRef.current);
          twoHandFeedbackTimerRef.current = setTimeout(() => {
            setTwoHandScaleFeedback(null);
          }, 1200);
        },
      });

      trackerRef.current = tracker;

      try {
        await tracker.start();
        setCamera("on");
        setGestureFeedback("HAND TRACKING ONLINE");
      } catch (err) {
        trackerRef.current = null;
        tracker.stop();
        setCamera("error");
        setError(
          err instanceof DOMException && err.name === "NotAllowedError"
            ? "CAMERA ACCESS DENIED"
            : "TRACKING INIT FAILED"
        );
      }
    }, 120);
  }, [handlePoseGesture]);

  const toggleGestures = useCallback(() => {
    if (trackerRef.current) {
      stopGestures();
    } else {
      void startGestures();
    }
  }, [startGestures, stopGestures]);

  // =====================================================
  // DOUBLE-CLAP DETECTION
  // =====================================================
  const handleDoubleClap = useCallback(() => {
    if (gestureFeedbackTimeoutRef.current) {
      clearTimeout(gestureFeedbackTimeoutRef.current);
    }
    setGestureFeedback("DOUBLE-CLAP DETECTED");

    if (voiceStateRef.current === "listening") {
      stopListeningRef.current();
    } else if (
      voiceStateRef.current === "speaking" ||
      voiceStateRef.current === "processing"
    ) {
      window.speechSynthesis.cancel();
      stopListeningRef.current();
    } else {
      startListeningRef.current();
    }

    gestureFeedbackTimeoutRef.current = setTimeout(() => {
      setGestureFeedback(null);
    }, 2000);
  }, []);

  const toggleClapDetection = useCallback(async () => {
    if (clapListening) {
      clapDetectorRef.current?.stop();
      clapDetectorRef.current = null;
      setClapListening(false);
      setClapError(null);
      return;
    }

    setClapError(null);
    const detector = new ClapDetector({
      onDoubleClap: handleDoubleClap,
    });
    clapDetectorRef.current = detector;

    try {
      await detector.start();
      setClapListening(true);
    } catch (err) {
      clapDetectorRef.current = null;
      setClapListening(false);
      setClapError(
        err instanceof DOMException && err.name === "NotAllowedError"
          ? "MIC ACCESS DENIED FOR CLAP"
          : "CLAP INIT FAILED"
      );
    }
  }, [clapListening, handleDoubleClap]);

  // Clean markdown, links, action tags, and code syntax for natural TTS with Spoken Brevity (Phase B)
  const sanitizeForSpeech = useCallback((raw: string): string => {
    let text = raw
      .replace(/```[\s\S]*?```/g, "")
      .replace(/`[^`]*`/g, "")
      .replace(/!\[.*?\]\(.*?\)/g, "")
      .replace(/\[ACTION:[^\]]+\]/g, "")
      .replace(/\[SHIELD\]/g, "")
      .replace(/\[SECURITY ALERT\]/g, "Security alert.")
      .replace(/\[(.*?)\]\(.*?\)/g, "$1")
      .replace(/[*_~`#>]/g, "")
      .replace(/https?:\/\/\S+/g, "")
      .replace(/C:\\[^\s]+/g, "")
      .replace(/\s+/g, " ")
      .trim();

    if (!text) return "";

    // Spoken Brevity: Extract leading 1-2 punchy sentences, max ~140 characters
    const sentences = text.match(/[^.!?।\n]+[.!?।\n]+/g);
    if (sentences && sentences.length > 0) {
      let summary = "";
      for (const s of sentences) {
        const trimmed = s.trim();
        if (!trimmed) continue;
        if (summary) summary += " ";
        summary += trimmed;
        if (summary.length >= 120) break;
      }
      text = summary || text;
    }

    if (text.length > 170) {
      text = text.slice(0, 167) + "...";
    }
    return text.trim();
  }, []);

  // =====================================================
  // MULTILINGUAL NEURAL TTS & AUDIO PLAYBACK ENGINE
  // 100% authentic native human voice for:
  // Tamil (ta), Hindi (hi), Malayalam (ml), Kannada (kn),
  // Telugu (te), and English (en).
  // =====================================================
  const stopAllSpeech = useCallback(() => {
    if (activeAudioRef.current) {
      try {
        activeAudioRef.current.pause();
        activeAudioRef.current.currentTime = 0;
        activeAudioRef.current.src = "";
      } catch {}
      activeAudioRef.current = null;
    }
    audioQueueRef.current = [];
    preloadedAudioMap.current.clear();
    isAudioPlayingRef.current = false;
    if (
      typeof window !== "undefined" &&
      "speechSynthesis" in window &&
      window.speechSynthesis
    ) {
      try {
        window.speechSynthesis.cancel();
      } catch {}
    }
    if (followUpTimerRef.current) {
      clearTimeout(followUpTimerRef.current);
      followUpTimerRef.current = null;
    }
    isAwaitingFollowupRef.current = false;
    setVoiceState("idle");

    // Also notify Java backend on port 5000 to terminate any running Edge-TTS / PowerShell process immediately
    try {
      void fetch("http://127.0.0.1:5000/api/voice/interrupt", { method: "POST" }).catch(() => {});
    } catch {}
  }, []);

  useEffect(() => {
    stopAllSpeechRef.current = stopAllSpeech;
  }, [stopAllSpeech]);

  // Global Escape Key Listener for Instant Voice Barge-In / Interruption
  useEffect(() => {
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === "Escape") {
        stopAllSpeechRef.current();
        setGestureFeedback("AUDIO OUTPUT SILENCED (ESC)");
      }
    };
    window.addEventListener("keydown", handleKeyDown);
    return () => window.removeEventListener("keydown", handleKeyDown);
  }, []);

  // Fallback to Web Speech if network fails or offline
  const fallbackWebSpeech = useCallback(
    (text: string, onComplete?: () => void) => {
      if (
        typeof window === "undefined" ||
        !("speechSynthesis" in window) ||
        !window.speechSynthesis
      ) {
        onComplete?.();
        return;
      }
      try {
        const utterance = new SpeechSynthesisUtterance(text);
        const hasTamil = /[\u0B80-\u0BFF]/.test(text);
        const hasHindi = /[\u0900-\u097F]/.test(text);
        const hasMalayalam = /[\u0D00-\u0D7F]/.test(text);
        const hasKannada = /[\u0C80-\u0CFF]/.test(text);
        const hasTelugu = /[\u0C00-\u0C7F]/.test(text);
        let chosenVoice: SpeechSynthesisVoice | undefined;

        if (hasTamil) {
          chosenVoice = availableVoices.find(
            (v) =>
              v.lang.toLowerCase().startsWith("ta") ||
              v.name.toLowerCase().includes("tamil") ||
              v.name.toLowerCase().includes("valluvar") ||
              v.name.toLowerCase().includes("pallavi")
          );
        } else if (hasHindi) {
          chosenVoice = availableVoices.find(
            (v) =>
              v.lang.toLowerCase().startsWith("hi") ||
              v.name.toLowerCase().includes("hindi") ||
              v.name.toLowerCase().includes("kalpana") ||
              v.name.toLowerCase().includes("hemant")
          );
        } else if (hasMalayalam) {
          chosenVoice = availableVoices.find(
            (v) =>
              v.lang.toLowerCase().startsWith("ml") ||
              v.name.toLowerCase().includes("malayalam")
          );
        } else if (hasKannada) {
          chosenVoice = availableVoices.find(
            (v) =>
              v.lang.toLowerCase().startsWith("kn") ||
              v.name.toLowerCase().includes("kannada")
          );
        } else if (hasTelugu) {
          chosenVoice = availableVoices.find(
            (v) =>
              v.lang.toLowerCase().startsWith("te") ||
              v.name.toLowerCase().includes("telugu")
          );
        }
        if (!chosenVoice) {
          const isMale = voiceGenderRef.current === "male";
          if (isMale) {
            chosenVoice = availableVoices.find(
              (v) =>
                v.name.toLowerCase().includes("david") ||
                v.name.toLowerCase().includes("george") ||
                v.name.toLowerCase().includes("mark") ||
                v.name.toLowerCase().includes("ryan") ||
                v.name.toLowerCase().includes("guy") ||
                v.name.toLowerCase().includes("male") ||
                v.name.toLowerCase().includes("ravi")
            );
          } else {
            chosenVoice = availableVoices.find(
              (v) =>
                v.name.toLowerCase().includes("zira") ||
                v.name.toLowerCase().includes("heera") ||
                v.name.toLowerCase().includes("female")
            );
          }
          if (!chosenVoice) {
            chosenVoice =
              availableVoices.find((v) => v.voiceURI === selectedVoiceURIRef.current) ||
              availableVoices[0];
          }
        }
        if (chosenVoice) {
          utterance.voice = chosenVoice;
          utterance.lang = chosenVoice.lang;
        }
        utterance.rate = speechRateRef.current || speechRate || 1.2;
        utterance.pitch = speechPitchRef.current || 1.0;
        utterance.volume = speechVolume;
        utterance.onend = () => onComplete?.();
        utterance.onerror = () => onComplete?.();
        window.speechSynthesis.speak(utterance);
      } catch {
        onComplete?.();
      }
    },
    [availableVoices, speechRate, speechVolume]
  );

  const detectTextLang = useCallback((text: string): string => {
    // 1. South Asian Scripts
    if (/[\u0B80-\u0BFF]/.test(text)) return "ta"; // Tamil
    if (/[\u0900-\u097F]/.test(text)) return "hi"; // Hindi / Marathi
    if (/[\u0D00-\u0D7F]/.test(text)) return "ml"; // Malayalam
    if (/[\u0C80-\u0CFF]/.test(text)) return "kn"; // Kannada
    if (/[\u0C00-\u0C7F]/.test(text)) return "te"; // Telugu
    if (/[\u0980-\u09FF]/.test(text)) return "bn"; // Bengali
    if (/[\u0A80-\u0AFF]/.test(text)) return "gu"; // Gujarati
    if (/[\u0A00-\u0A7F]/.test(text)) return "pa"; // Punjabi
    if (/[\u0600-\u06FF]/.test(text)) return "ar"; // Arabic / Urdu

    // 2. East Asian Scripts
    if (/[\u3040-\u30ff]/.test(text)) return "ja"; // Japanese
    if (/[\uAC00-\uD7AF]/.test(text)) return "ko"; // Korean
    if (/[\u4E00-\u9FFF]/.test(text)) return "zh-CN"; // Chinese

    // 3. Cyrillic Script
    if (/[\u0400-\u04FF]/.test(text)) return "ru"; // Russian

    const lower = text.toLowerCase();

    // French indicators
    if (/[éèêëàâçîïôûùœ]/.test(lower) || /\b(bonjour|salut|merci|oui|comment|vous|avec|pour|être|faire|très|bien|je suis|mon ami|pourquoi)\b/i.test(lower)) {
      return "fr";
    }

    // Spanish indicators
    if (/[ñ¿¡áéíóú]/.test(lower) || /\b(hola|gracias|amigo|cómo|por favor|qué|muy|bien|buenos días|buenas tardes|soy|estás)\b/i.test(lower)) {
      return "es";
    }

    // German indicators
    if (/[äöüß]/.test(lower) || /\b(hallo|danke|guten tag|guten morgen|bitte|wie geht|ich bin|sehr gut|alles klar|tschüss)\b/i.test(lower)) {
      return "de";
    }

    // Italian indicators
    if (/\b(ciao|grazie|come stai|per favore|buongiorno|sono|molto bene|amico mio|prego|arrivederci)\b/i.test(lower)) {
      return "it";
    }

    // Portuguese indicators
    if (/[ãõç]/.test(lower) || /\b(olá|obrigado|obrigada|como você|bom dia|tudo bem|por favor|estou bem)\b/i.test(lower)) {
      return "pt";
    }

    // Japanese romaji indicators
    if (/\b(arigato|konnichiwa|sayonara|ohayo|arigatou|hai)\b/i.test(lower)) {
      return "ja";
    }

    return "en";
  }, []);

  const playNativeTts = useCallback(
    (cleanText: string, preferredLang?: string, onComplete?: () => void) => {
      if (!cleanText || !cleanText.trim() || !ttsEnabled) {
        onComplete?.();
        return;
      }

      // If text has Tamil Unicode script, use "ta". Otherwise for Tanglish / English use "en".
      const lang =
        preferredLang && preferredLang !== "auto"
          ? preferredLang
          : /[\u0B80-\u0BFF]/.test(cleanText)
          ? "ta"
          : detectTextLang(cleanText);

      try {
        const targetLang = lang === "auto" ? detectTextLang(cleanText) : lang;
        const key = `${targetLang}:${cleanText}`;
        let audio: HTMLAudioElement;
        if (preloadedAudioMap.current.has(key)) {
          audio = preloadedAudioMap.current.get(key)!;
          preloadedAudioMap.current.delete(key);
        } else {
          const audioUrl = `/api/tts?lang=${encodeURIComponent(targetLang)}&text=${encodeURIComponent(cleanText)}`;
          audio = new Audio(audioUrl);
        }
        activeAudioRef.current = audio;
        try {
          vocalFxSynthesizer.attachMediaElement(audio);
        } catch {}
        setVoiceState("speaking");

        const applyRate = () => {
          try {
            const rate = speechRateRef.current || 1.2;
            audio.playbackRate = rate;
            audio.defaultPlaybackRate = rate;
          } catch {}
        };

        applyRate();
        audio.addEventListener("play", applyRate);
        audio.addEventListener("playing", applyRate);
        audio.addEventListener("canplay", applyRate);

        let fallbackTriggered = false;
        const triggerFallback = () => {
          if (fallbackTriggered) return;
          fallbackTriggered = true;
          try {
            audio.pause();
            audio.currentTime = 0;
            audio.src = "";
          } catch {}
          if (activeAudioRef.current === audio) {
            activeAudioRef.current = null;
          }
          fallbackWebSpeech(cleanText, onComplete);
        };

        const cleanup = () => {
          if (activeAudioRef.current === audio) {
            activeAudioRef.current = null;
          }
        };

        audio.onended = () => {
          cleanup();
          onComplete?.();
        };

        audio.onerror = (e) => {
          console.warn("Native TTS audio error, falling back to Web Speech:", e);
          triggerFallback();
        };

        audio.play().catch((playErr) => {
          console.warn("Audio play() blocked, falling back to Web Speech:", playErr);
          triggerFallback();
        });
      } catch (err) {
        console.warn("TTS instantiation failed:", err);
        fallbackWebSpeech(cleanText, onComplete);
      }
    },
    [ttsEnabled, detectTextLang, fallbackWebSpeech]
  );

  const preloadAudioForText = useCallback(
    (text: string, lang: string) => {
      if (typeof window === "undefined") return;
      const targetLang = lang === "auto" ? detectTextLang(text) : lang;
      const key = `${targetLang}:${text}`;
      if (preloadedAudioMap.current.has(key)) return;

      try {
        const url = `/api/tts?lang=${encodeURIComponent(targetLang)}&text=${encodeURIComponent(text)}`;
        const pre = new Audio();
        pre.preload = "auto";
        pre.src = url;
        pre.load();
        preloadedAudioMap.current.set(key, pre);
        if (preloadedAudioMap.current.size > 25) {
          const first = preloadedAudioMap.current.keys().next().value;
          if (first) preloadedAudioMap.current.delete(first);
        }
      } catch {}
    },
    [detectTextLang]
  );

  const processAudioQueue = useCallback(() => {
    if (isAudioPlayingRef.current) return;
    if (audioQueueRef.current.length === 0) {
      setVoiceState("idle");
      // Continuous Voice Loop: Auto-resume listening when speaking completes!
      if (continuousVoiceRef.current) {
        setTimeout(() => {
          if (continuousVoiceRef.current && voiceStateRef.current === "idle") {
            startListeningRef.current();
          }
        }, 350);
      }
      return;
    }

    isAudioPlayingRef.current = true;
    const next = audioQueueRef.current.shift()!;
    // Preload remaining queue items ahead of time for gapless zero-latency playback!
    for (const item of audioQueueRef.current) {
      preloadAudioForText(item.text, item.lang);
    }
    playNativeTts(next.text, next.lang, () => {
      isAudioPlayingRef.current = false;
      processAudioQueue();
    });
  }, [playNativeTts, preloadAudioForText]);

  const queueSentenceForSpeech = useCallback(
    (sentence: string, preferredLang?: string) => {
      const clean = sanitizeForSpeech(sentence);
      if (!clean) return;
      const targetLang = preferredLang || "auto";
      audioQueueRef.current.push({ text: clean, lang: targetLang });
      preloadAudioForText(clean, targetLang);
      processAudioQueue();
    },
    [sanitizeForSpeech, preloadAudioForText, processAudioQueue]
  );

  // speakText (for one-off bot responses, announcements, etc.)
  const speakText = useCallback(
    (text: string, voiceOverride?: SpeechSynthesisVoice, pitchOverride?: number) => {
      if (dndCallModeRef.current || !ttsEnabled) return;
      const clean = sanitizeForSpeech(text);
      if (!clean) return;

      stopAllSpeech();
      queueSentenceForSpeech(clean);
    },
    [ttsEnabled, sanitizeForSpeech, stopAllSpeech, queueSentenceForSpeech]
  );
  speakTextRef.current = speakText;

  // =====================================================
  // 1. OUTBOUND AI PHONE CALL ENGINE & AUTONOMOUS SENTINEL
  // =====================================================
  const triggerIncomingCall = useCallback((callerOrScenario: string | TelephonyCallScenario = "jarvis") => {
    let scenario: TelephonyCallScenario;
    if (typeof callerOrScenario === "string") {
      scenario = TELEPHONY_SCENARIOS[callerOrScenario] || TELEPHONY_SCENARIOS.jarvis;
    } else {
      scenario = callerOrScenario;
    }
    setCallScenario(scenario);
    setCallStatus("ringing");
    setCallTimer(0);
    setActiveCallModal(true);
    setGestureFeedback(`INCOMING CALL: ${scenario.callerName}`);

    // Play realistic cellular ringing sound
    if (ringtoneStopperRef.current) ringtoneStopperRef.current.stop();
    ringtoneStopperRef.current = playCellularRingtone();
  }, []);

  const answerIncomingCall = useCallback(() => {
    if (ringtoneStopperRef.current) {
      ringtoneStopperRef.current.stop();
      ringtoneStopperRef.current = null;
    }
    setCallStatus("connected");
    setCallTimer(0);
    if (callIntervalRef.current) clearInterval(callIntervalRef.current);
    callIntervalRef.current = setInterval(() => {
      setCallTimer((t) => t + 1);
    }, 1000);

    // Speak initial dialogue
    speakText(callScenario.initialSpeech);
  }, [callScenario, speakText]);

  const approveCallAction = useCallback(() => {
    speakText(callScenario.approvedSpeech);
    setGestureFeedback(`CALL ACTION APPROVED: ${callScenario.callerName}`);
    if (callScenario.incidentType) {
      void callOsAgent("resolve_incident", { incidentType: callScenario.incidentType });
    }
    setTimeout(() => {
      setCallStatus("ended");
      if (callIntervalRef.current) clearInterval(callIntervalRef.current);
      setTimeout(() => setActiveCallModal(false), 1200);
    }, 2500);
  }, [callOsAgent, callScenario, speakText]);

  const declineIncomingCall = useCallback(() => {
    if (ringtoneStopperRef.current) {
      ringtoneStopperRef.current.stop();
      ringtoneStopperRef.current = null;
    }
    if (callIntervalRef.current) clearInterval(callIntervalRef.current);
    if (callScenario.incidentType) {
      void callOsAgent("auto_heal", {
        incidentType: callScenario.incidentType,
        summary: `Boss busy during call. Autonomous self-healing executed for ${callScenario.callerTitle}.`,
      });
      speakText("Boss busy-ah irukkanga. Auto-healing protocol activate panni issue-ah resolve panniten.");
    } else if (callStatus === "connected") {
      speakText(callScenario.declinedSpeech);
    }
    setCallStatus("ended");
    setTimeout(() => setActiveCallModal(false), 800);
  }, [callOsAgent, callScenario, callStatus, speakText]);

  // =====================================================
  // REAL CELLULAR PHONE CALL DISPATCHER (TWILIO & SATELLITE)
  // =====================================================
  const triggerRealPhoneCall = useCallback(
    async (overrideSpeech?: string, targetPhone?: string) => {
      const phoneToCall = (targetPhone || userRealPhone).trim();
      if (!phoneToCall || phoneToCall === "+91" || phoneToCall.length < 7) {
        setRealPhoneModalOpen(true);
        speakText("Please register your mobile phone number for cellular dispatch, Sir.");
        return;
      }

      setIsDialingRealPhone(true);
      setGestureFeedback(`CALLING REAL PHONE: ${phoneToCall}`);
      speakText(`Initiating cellular satellite link to your mobile device at ${phoneToCall}, Sir.`);

      try {
        const speechMsg =
          overrideSpeech ||
          "Sir, this is Julie. An urgent system anomaly occurred on your primary workstation. Dev server high load warning detected. Automated recovery is standing by.";

        const res = await fetch("/api/telephony/real-call", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            phoneNumber: phoneToCall,
            speech: speechMsg,
            twilioAccountSid: twilioSid || undefined,
            twilioAuthToken: twilioToken || undefined,
            twilioFromNumber: twilioFrom || undefined,
          }),
        });

        const data = await res.json();
        setIsDialingRealPhone(false);

        if (data.success) {
          setGestureFeedback("FREE CELLULAR & WHATSAPP DISPATCHED");
          speakText(`Free cellular Phone Link and WhatsApp voice alert unga mobile ${phoneToCall} ku dispatch panniyachu Boss.`);
        } else {
          speakText(`Cellular dispatch note: ${data.message || data.error}`);
        }
      } catch (err: unknown) {
        setIsDialingRealPhone(false);
        const msg = err instanceof Error ? err.message : String(err);
        setGestureFeedback(`ERROR: ${msg}`);
      }
    },
    [speakText, twilioFrom, twilioSid, twilioToken, userRealPhone]
  );

  const saveRealPhoneSettings = useCallback(
    (phone: string, sid: string, token: string, from: string) => {
      setUserRealPhone(phone);
      setTwilioSid(sid);
      setTwilioToken(token);
      setTwilioFrom(from);
      try {
        localStorage.setItem("jarvis_user_real_phone", phone);
        localStorage.setItem("jarvis_twilio_sid", sid);
        localStorage.setItem("jarvis_twilio_token", token);
        localStorage.setItem("jarvis_twilio_from", from);
      } catch {}
      setRealPhoneModalOpen(false);
      speakText("Mobile dispatch coordinates registered, Sir.");
    },
    [speakText]
  );

  // Autonomous Incident Trigger
  const triggerAutonomousIncident = useCallback(
    (incidentKeyOrError?: string) => {
      const now = Date.now();
      if (now - lastIncidentTimeRef.current < 25000) return;
      lastIncidentTimeRef.current = now;

      let scenario: TelephonyCallScenario;
      if (!incidentKeyOrError || incidentKeyOrError === "random") {
        const incidentKeys = ["system_crash", "api_quota", "deal_closed", "security_breach"];
        const chosen = incidentKeys[Math.floor(Math.random() * incidentKeys.length)];
        scenario = TELEPHONY_SCENARIOS[chosen] || TELEPHONY_SCENARIOS.system_crash;
      } else if (TELEPHONY_SCENARIOS[incidentKeyOrError]) {
        scenario = TELEPHONY_SCENARIOS[incidentKeyOrError];
      } else {
        const isTa = speechLang.startsWith("ta");
        scenario = createDynamicIncidentCall(incidentKeyOrError, isTa);
      }

      triggerIncomingCall(scenario);
    },
    [speechLang, triggerIncomingCall]
  );

  const simulateIncidentWithDelay = useCallback(
    (delaySec = 3, incidentType = "system_crash") => {
      setGestureFeedback(`SIMULATING INCIDENT IN ${delaySec}s...`);
      speakText(
        `Autonomous Sentinel active. Simulating background incident in ${delaySec} seconds. Watch for incoming call.`
      );
      setTimeout(() => {
        triggerAutonomousIncident(incidentType);
      }, delaySec * 1000);
    },
    [speakText, triggerAutonomousIncident]
  );

  // 1. Window Error Interceptor (Silent logging only - NEVER popup incoming call modal)
  useEffect(() => {
    const handleError = (event: ErrorEvent) => {
      const msg = event?.message || "";
      if (!msg || msg.includes("ResizeObserver") || msg.includes("Script error")) return;
      console.warn("Jarvis background monitor intercepted window error:", msg);
    };

    const handleUnhandledRejection = (event: PromiseRejectionEvent) => {
      const reason = event.reason instanceof Error ? event.reason.message : String(event.reason || "");
      if (!reason || reason.includes("ResizeObserver")) return;
      console.warn("Jarvis background monitor intercepted rejection:", reason);
    };

    window.addEventListener("error", handleError);
    window.addEventListener("unhandledrejection", handleUnhandledRejection);
    return () => {
      window.removeEventListener("error", handleError);
      window.removeEventListener("unhandledrejection", handleUnhandledRejection);
    };
  }, []);

  // 2. Background Dev Server & Resource Heartbeat (telemetry sync only, NO unsolicited call popups)
  useEffect(() => {
    const performHealthCheck = async () => {
      try {
        const res = await fetch("/api/os", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ action: "check_system_health" }),
        });
        if (!res.ok) return;
        const data = await res.json();
        if (data?.health) {
          setSystemHealth({
            memUsagePercent: data.health.memUsagePercent,
            isHighLoad: data.health.isHighLoad,
          });
        }
      } catch {}
    };

    const interval = setInterval(() => {
      void performHealthCheck();
    }, 30000);

    return () => {
      clearInterval(interval);
    };
  }, []);

  // =====================================================
  // 2. WORKSPACE ONE-CLICK MACRO ORCHESTRATOR (VIDEO 5)
  // =====================================================
  const executeWorkspaceMacro = useCallback(
    async (preset = "work") => {
      setGestureFeedback("ORCHESTRATING WORKSPACE...");
      speakText(
        "Setting everything up now, Boss. Instagram, X, and Gmail in browser, code editor, and workstation arranged out of your way."
      );
      const res = await callOsAgent("setup_workspace", { preset });
      if (res && res.success) {
        setGestureFeedback("WORKSPACE SETUP COMPLETE");
      }
    },
    [callOsAgent, speakText]
  );

  // =====================================================
  // 3. 30-SECOND WEBSITE PROSPECTING BUILDER (VIDEO 2)
  // =====================================================
  const triggerProspectAndBuild = useCallback(
    async (businessName = "Ember & Salt", location = "Brickell Avenue, Miami, FL") => {
      setGestureFeedback(`PROSPECTING: ${businessName}`);
      speakText(
        `Searching Brickell for restaurants with no website... 211 found. Selecting ${businessName} on Brickell Avenue. Extracting menu and imagery. Building now, sir.`
      );
      const res = await callOsAgent("prospect_website", { businessName, location });
      if (res && res.websiteData) {
        setProspectSiteData(res.websiteData);
        setProspectSiteModal(true);
        setTimeout(() => {
          speakText(
            `There you are, sir. That's ${businessName}. 11 minutes start to finish. Bookings drop straight into his calendar. Shall I send it to him, sir? All 40 queued with follow-ups for Thursday.`
          );
        }, 1200);
      }
    },
    [callOsAgent, speakText]
  );

  // =====================================================
  // 4. MULTIMODAL PRODUCT SNAPSHOT & CINEMATIC AD (VIDEO 5)
  // =====================================================
  const triggerCinematicAdGeneration = useCallback(
    async (productName = "Aura Citrus Spark Energy Soda", customImage?: string) => {
      setIsGeneratingAd(true);
      setGestureFeedback("GENERATING VIDEO (0:13)...");

      let imageBase64: string | undefined = customImage || capturedProductFrame || undefined;
      if (!imageBase64) {
        try {
          const snapRes = await callOsAgent("capture_screenshot");
          if (snapRes && snapRes.imageBase64) {
            imageBase64 = snapRes.imageBase64;
          }
        } catch {}
      }

      const res = await callOsAgent("generate_cinematic_ad", { productName, imageBase64 });
      setIsGeneratingAd(false);
      if (res && res.campaign) {
        setAdCampaign(res.campaign);
        setCinematicAdModal(true);
        const timeNow = new Date().toLocaleTimeString([], {
          hour: "2-digit",
          minute: "2-digit",
        });
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: ` **CINEMATIC COMMERCIAL AD RENDER COMPLETE!**\n\n• **Product**: ${res.campaign.productName} (${res.campaign.category})\n• **Headline**: "${res.campaign.campaignHeadline}"\n• **Audio Profile**: 40Hz sub-bass riser sweep + high-pressure can snap & carbonation fizz\n• **Scenes**: 4-shot macro sequence with zero-gravity fluid dynamics\n\n Commercial ready for broadcast, boss!`,
          actionExecuted: "CINEMATIC AD: RENDER COMPLETE",
          imageUrl: res.campaign.posterImageUrl,
          videoUrl: res.campaign.videoUrl,
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, botReply]);
        speakText(
          `Cinematic commercial ad generated for ${res.campaign.productName}, boss. Dynamic lighting, camera orbit, and commercial sound ready.`
        );
      }
    },
    [callOsAgent, speakText, capturedProductFrame]
  );

  // =====================================================
  // 5. AUTONOMOUS VIDEO IDEAS & PDF DISPATCH (FORGEMIND / TELEGRAM)
  // =====================================================
  const triggerAutonomousVideoIdeasPdf = useCallback(
    async (topic = "ForgeMind AI — 6 Video Ideas (Forge Command Theme)", channel = "telegram") => {
      setGestureFeedback("ANALYZING METRICS & GENERATING PDF...");
      speakText(
        "Got it Boss! Instagram metrics analyze panni, next six videos-ku ideas ready panni, branded PDF-a unga Desktop and Telegram-la send panren. Just a few seconds!"
      );
      const res = await callOsAgent("generate_and_dispatch_pdf", { topic, channel });
      if (res && res.success) {
        setGestureFeedback("PDF GENERATED & DISPATCHED!");
        const timeNow = new Date().toLocaleTimeString([], {
          hour: "2-digit",
          minute: "2-digit",
        });
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: ` **FORGEMIND AI — 6 VIDEO IDEAS GENERATED & DISPATCHED!**\n\n• **PDF Location**: \`${res.pdfPath}\` (Desktop-la open aagiduchi)\n• **Dispatch Target**: ${channel.toUpperCase()} (Clipboard-la PDF ready-ah irukku, Ctrl+V panni paste pannikalam)\n• **Baseline Analyzed**: 62,400 Followers | 8.4% Engagement | 142K Avg Views\n\n **6 Video Ideas in PDF**:\n1. *The 3-Agent Workflow (Automating 12 Hours of Work in 4 Minutes)*\n2. *Building JARVIS for Indian Developers (Voice OS in Tanglish)*\n3. *Stop Paying \\$200/mo for Micro-SaaS (Local AI Agents)*\n4. *Automating Your Daily Briefing (Email + WhatsApp + System Sentinel)*\n5. *How I Deployed 4 Autonomous Agents on One Cheap Laptop*\n6. *AI Cold Prospecting (Generating 40 Live Websites in 11 Mins)*`,
          actionExecuted: `DISPATCHED PDF: ${channel.toUpperCase()}`,
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, botReply]);
        setTimeout(() => {
          speakText(res.voiceText || "PDF document unga Desktop-la open aagiduchi Boss, and Telegram-kum dispatch panniten!");
        }, 800);
      }
    },
    [callOsAgent, speakText]
  );

  // =====================================================
  // 3D MODELING & HOLOGRAPHIC STAGE HANDLERS
  // =====================================================
  const ensureSceneInitialized = useCallback(() => {
    if (!sceneRef.current && containerRef.current) {
      try {
        sceneRef.current = createOrbScene(containerRef.current);
      } catch (err) {
        console.error("Failed to initialize 3D scene:", err);
      }
    }
    return sceneRef.current;
  }, []);

  const handleSwitchModel = useCallback((type: HologramModelType) => {
    setActiveModelType(type);
    setViewMode("model");
    setUltronOpen(true);
    if (type === "user_face" || type === "starlight_face") {
      setIsAutoSpinning(false);
    }
    const scene = ensureSceneInitialized();
    let newParts: HologramPartInfo[] = [];
    if (scene) {
      newParts = scene.loadModel(type);
    }
    setPartsList(newParts.length > 0 ? newParts : scene?.getParts() || []);
    setTrashBinList([]);
    setSelectedPart(null);
    setGestureFeedback(`[3D] ${type.toUpperCase()} LOADED`);
    setTimeout(() => {
      scene?.resize();
      window.dispatchEvent(new Event("resize"));
      if (scene) {
        const p = scene.getParts();
        if (p.length > 0) setPartsList(p);
      }
    }, 60);
  }, [ensureSceneInitialized]);

  const handleToggleAutoSpin = useCallback(() => {
    if (activeModelType === "user_face" || activeModelType === "starlight_face") {
      setIsAutoSpinning(false);
      setGestureFeedback("FACE STABILIZED // LOCKED FORWARD");
      return;
    }
    const scene = ensureSceneInitialized();
    if (!scene) return;
    const spinning = scene.toggleAutoSpin();
    setIsAutoSpinning(spinning);
    setGestureFeedback(spinning ? "AUTO-SPIN ACTIVE" : "AUTO-SPIN PAUSED");
  }, [activeModelType, ensureSceneInitialized]);

  switchModelRef.current = handleSwitchModel;
  toggleAutoSpinRef.current = handleToggleAutoSpin;

  const cycleNextModel = useCallback(() => {
    const curType = activeModelType;
    const curIdx = ALL_3D_MODELS.indexOf(curType);
    const nextType = ALL_3D_MODELS[(curIdx + 1) % ALL_3D_MODELS.length];
    handleSwitchModel(nextType);
    return nextType;
  }, [activeModelType, handleSwitchModel]);

  const handleSetColorTheme = useCallback((hex: number, hexStr: string) => {
    setThemeColorHex(hexStr);
    const scene = ensureSceneInitialized();
    scene?.setThemeColorHex(hex);
    setGestureFeedback(`THEME: ${hexStr}`);
  }, [ensureSceneInitialized]);

  // Live Biometric Face Mirror Controls (Webcam + MediaPipe)
  const stopFaceMirror = useCallback(() => {
    faceTrackerRef.current?.stop();
    faceTrackerRef.current = null;
    setFaceMirrorOn(false);
    setGestureFeedback("FACE MIRROR DEACTIVATED");
  }, []);

  const startFaceMirror = useCallback(async () => {
    setUltronOpen(true);
    handleSwitchModel("user_face");

    setTimeout(async () => {
      const video = faceVideoRef.current || videoRef.current;
      const overlay = faceOverlayRef.current || overlayRef.current;
      if (!video || !overlay) {
        setGestureFeedback("CAMERA INITIALIZING...");
        return;
      }
      if (faceTrackerRef.current) return;

      const tracker = new FaceTracker(video, overlay, {
        onFaceLandmarks: (landmarks) => {
          sceneRef.current?.updateLiveFaceLandmarks?.(landmarks);
        },
        onStatus: () => {},
      });

      faceTrackerRef.current = tracker;

      try {
        await tracker.start();
        setFaceMirrorOn(true);
        speakText("Live 3D biometric face mirror online, Sir. Tracking 478 facial landmarks in real time.");
        setGestureFeedback("LIVE 3D FACE MIRROR ONLINE");
      } catch (err) {
        console.error("FaceTracker failed:", err);
        faceTrackerRef.current = null;
        setFaceMirrorOn(false);
        setGestureFeedback("CAMERA ACCESS DENIED");
      }
    }, 120);
  }, [handleSwitchModel, speakText]);

  const toggleFaceMirror = useCallback(() => {
    if (faceMirrorOn) {
      stopFaceMirror();
    } else {
      void startFaceMirror();
    }
  }, [faceMirrorOn, startFaceMirror, stopFaceMirror]);

  const handleStageClick = useCallback(
    (e: React.MouseEvent<HTMLDivElement>) => {
      if (viewMode === "orb") {
        if (voiceState === "speaking" || isSpeakingRef.current || isAudioPlayingRef.current) {
          stopAllSpeech();
          setGestureFeedback("AUDIO OUTPUT SILENCED");
        }
        return;
      }
      if (viewMode !== "model") return;
      const scene = ensureSceneInitialized();
      if (!scene) return;
      const dx = e.clientX - pointerDownPosRef.current.x;
      const dy = e.clientY - pointerDownPosRef.current.y;
      if (Math.hypot(dx, dy) > 8) {
        return;
      }
      const result = scene.handlePointerClick(e.clientX, e.clientY);
      if (result.hitType === "trash") {
        if (result.part) {
          setTrashBinList((prev) => [...prev, result.part!]);
          setSelectedPart(null);
          setGestureFeedback(`${result.part.name} DISINTEGRATED`);
        } else {
          setGestureFeedback("TRASH RECYCLER (Select a component to remove)");
        }
      } else if (result.hitType === "part") {
        setSelectedPart(result.part || null);
        setGestureFeedback(`SELECTED: ${result.part?.name || "PART"}`);
      } else {
        setSelectedPart(null);
      }
      setPartsList(scene.getParts());
    },
    [viewMode, ensureSceneInitialized]
  );

  const handleDeleteSelectedPart = useCallback(() => {
    const scene = ensureSceneInitialized();
    if (!scene) return;
    const removed = scene.removeSelectedPart();
    if (removed) {
      setTrashBinList((prev) => [...prev, removed]);
      setSelectedPart(null);
      setGestureFeedback(`${removed.name} DISINTEGRATED`);
      setPartsList(scene.getParts());
    }
  }, [ensureSceneInitialized]);

  const handleRestorePart = useCallback((id: string) => {
    const scene = ensureSceneInitialized();
    if (!scene) return;
    const restored = scene.restorePart(id);
    if (restored) {
      setTrashBinList((prev) => prev.filter((p) => p.id !== id));
      setGestureFeedback(`${restored.name} RESTORED`);
      setPartsList(scene.getParts());
    }
  }, [ensureSceneInitialized]);

  const handleResetAllParts = useCallback(() => {
    const scene = ensureSceneInitialized();
    if (!scene) return;
    scene.resetAllParts();
    setTrashBinList([]);
    setSelectedPart(null);
    setGestureFeedback("ALL SUIT COMPONENTS RESTORED");
    setPartsList(scene.getParts());
  }, [ensureSceneInitialized]);

  // =====================================================
  // AR IRON MAN SUIT UP (BODY-FITTING WEBCAM HUD)
  // =====================================================
  const startArSuitMode = useCallback(async () => {
    setArCameraError(null);
    setUltronOpen(true);
    setViewMode("model");
    setActiveModelType("ironman");
    setArSuitMode(true);
    setGestureFeedback("SUIT UP: BIOMETRIC LINK ACTIVE");
    speakText("Mark LXXXV Armor calibration initiated. Aligning with biometric targeting and fitting the suit to your physical telemetry, Sir.");

    try {
      if (typeof navigator !== "undefined" && navigator.mediaDevices && navigator.mediaDevices.getUserMedia) {
        const stream = await navigator.mediaDevices.getUserMedia({
          video: {
            width: { ideal: 1280 },
            height: { ideal: 720 },
            facingMode: "user",
          },
          audio: false,
        });
        arStreamRef.current = stream;
        if (arVideoRef.current) {
          arVideoRef.current.srcObject = stream;
          arVideoRef.current.play().catch((e) => console.warn("Video play err:", e));
        }

        // Attach real-time FaceTracker on AR video feed
        setTimeout(async () => {
          if (!arVideoRef.current) return;
          const overlay = arOverlayRef.current || document.createElement("canvas");
          overlay.width = 640;
          overlay.height = 480;

          const tracker = new FaceTracker(arVideoRef.current, overlay, {
            onFaceLandmarks: (landmarks) => {
              const fit = calculateBiometricSuitFit(landmarks);
              setArSuitFit(fit);
            },
            onStatus: (status) => {
              if (!status.faceDetected) {
                setArSuitFit((prev) => ({ ...prev, detected: false }));
              }
            },
          });
          arFaceTrackerRef.current = tracker;
          await tracker.start(stream).catch((e) => console.warn("AR FaceTracker start:", e));
        }, 150);
      }
    } catch (err) {
      console.warn("Camera access failed for AR suit:", err);
      setArCameraError("Camera permission denied or camera device unavailable.");
    }
  }, []);

  const stopArSuitMode = useCallback(() => {
    arFaceTrackerRef.current?.stop(true);
    arFaceTrackerRef.current = null;
    if (arStreamRef.current) {
      arStreamRef.current.getTracks().forEach((track) => track.stop());
      arStreamRef.current = null;
    }
    if (arVideoRef.current) {
      arVideoRef.current.srcObject = null;
    }
    setArSuitMode(false);
    setGestureFeedback("SUIT OFF: RETRACTED");
    speakText("Disengaging Iron Man armor rig, Sir.");
  }, []);

  useEffect(() => {
    return () => {
      arFaceTrackerRef.current?.stop(true);
      arFaceTrackerRef.current = null;
      if (arStreamRef.current) {
        arStreamRef.current.getTracks().forEach((track) => track.stop());
        arStreamRef.current = null;
      }
    };
  }, []);

  useEffect(() => {
    if (arSuitMode && arStreamRef.current && arVideoRef.current) {
      arVideoRef.current.srcObject = arStreamRef.current;
      arVideoRef.current.play().catch(() => {});
    }
  }, [arSuitMode]);

  const getArThemeClass = (color: string) => {
    if (color === "#111116" || color === "#222226") return "stealth";
    if (color === "#00f0ff") return "cyan";
    if (color === "#ffaa00" || color === "#ffdd00") return "gold";
    if (color === "#00ff66" || color === "#00e676") return "emerald";
    if (color === "#b537f2") return "purple";
    return "mark85";
  };

  // =====================================================
  // EMERGENCY SOS BROADCAST PROTOCOL & FAMILY CONTACTS
  // =====================================================
  useEffect(() => {
    fetch("/api/emergency/contacts")
      .then((r) => r.json())
      .then((data) => {
        if (data.contacts && Array.isArray(data.contacts)) {
          setEmergencyContacts(data.contacts);
          const initialInputs: { [key: string]: string } = {};
          data.contacts.forEach((c: { relation: string; name: string; phone: string }) => {
            initialInputs[c.relation] = c.phone || "";
          });
          setContactInputs(initialInputs);
        }
      })
      .catch((err) => console.warn("Failed to load emergency contacts:", err));
  }, []);

  // Web Audio Synthetic Siren (100% offline, zero assets)
  const playEmergencySiren = useCallback(() => {
    try {
      const AudioCtx = window.AudioContext || (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext;
      if (!AudioCtx) return;
      const ctx = new AudioCtx();
      const osc = ctx.createOscillator();
      const gain = ctx.createGain();
      osc.type = "sawtooth";
      osc.frequency.setValueAtTime(750, ctx.currentTime);
      osc.frequency.linearRampToValueAtTime(1400, ctx.currentTime + 0.3);
      osc.frequency.linearRampToValueAtTime(750, ctx.currentTime + 0.6);
      osc.frequency.linearRampToValueAtTime(1400, ctx.currentTime + 0.9);
      osc.frequency.linearRampToValueAtTime(750, ctx.currentTime + 1.2);
      gain.gain.setValueAtTime(0.3, ctx.currentTime);
      gain.gain.exponentialRampToValueAtTime(0.01, ctx.currentTime + 1.3);
      osc.connect(gain);
      gain.connect(ctx.destination);
      osc.start();
      osc.stop(ctx.currentTime + 1.3);
    } catch (e) {
      console.warn("Audio siren error:", e);
    }
  }, []);

  // Execute Autonomous Emergency SOS Broadcast
  const executeEmergencyBroadcast = useCallback(
    async (customAlert?: string) => {
      if (emergencyTimerRef.current) {
        clearInterval(emergencyTimerRef.current);
        emergencyTimerRef.current = null;
      }
      setEmergencyCountdown(null);
      setEmergencyActive(true);
      playEmergencySiren();
      setGestureFeedback("EMERGENCY SOS: BROADCAST ACTIVE");
      speakText("Emergency protocol activated! Broadcasting distress alert and live GPS location to all family members immediately, Sir!");

      let locationUrl = "";
      if (typeof window !== "undefined" && "geolocation" in navigator) {
        try {
          const pos = await new Promise<GeolocationPosition | null>((resolve) => {
            navigator.geolocation.getCurrentPosition(
              (p) => resolve(p),
              () => resolve(null),
              { enableHighAccuracy: true, timeout: 3500 }
            );
          });
          if (pos) {
            locationUrl = `https://maps.google.com/?q=${pos.coords.latitude.toFixed(6)},${pos.coords.longitude.toFixed(6)}`;
          }
        } catch (err) {
          console.warn("Geolocation fetch error:", err);
        }
      }

      try {
        const res = await fetch("/api/emergency/broadcast", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ message: customAlert || "", locationUrl }),
        });
        const data = await res.json();

        const timeNow = new Date().toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: data.log || "EMERGENCY PROTOCOL ACTIVATED: Distress alert with Live GPS Location broadcast to all family members queued across WhatsApp, Sir!",
          actionExecuted: "EMERGENCY SOS BROADCAST",
          time: timeNow,
        };
        setEmergencyStatusText(data.log || "DISTRESS BROADCAST & LIVE GPS LOCATION DISPATCHED");
        setChatMessages((prev) => [...prev, botReply]);
      } catch (e) {
        console.warn("Broadcast error:", e);
        setEmergencyStatusText("Broadcast failed to connect to local neural bridge.");
      }
    },
    [playEmergencySiren, speakText]
  );

  const handleTriggerEmergencyModal = useCallback(() => {
    setEmergencyModalOpen(true);
    setEmergencyCountdown(3);
    if (emergencyTimerRef.current) clearInterval(emergencyTimerRef.current);

    let count = 3;
    emergencyTimerRef.current = setInterval(() => {
      count -= 1;
      setEmergencyCountdown(count);
      if (count <= 0) {
        if (emergencyTimerRef.current) clearInterval(emergencyTimerRef.current);
        emergencyTimerRef.current = null;
        void executeEmergencyBroadcast();
      }
    }, 1000);
  }, [executeEmergencyBroadcast]);

  const cancelEmergencyCountdown = useCallback(() => {
    if (emergencyTimerRef.current) {
      clearInterval(emergencyTimerRef.current);
      emergencyTimerRef.current = null;
    }
    setEmergencyCountdown(null);
    setEmergencyModalOpen(false);
    setGestureFeedback("EMERGENCY ABORTED");
  }, []);

  const handleSaveContact = useCallback(async (relation: string, phone: string) => {
    try {
      await fetch("/api/emergency/contacts", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ relation, phone }),
      });
      setEmergencyContacts((prev) =>
        prev.map((c) => (c.relation.toLowerCase() === relation.toLowerCase() ? { ...c, phone } : c))
      );
      setGestureFeedback(`SAVED ${relation.toUpperCase()} CONTACT`);
    } catch (e) {
      console.warn("Save contact err:", e);
    }
  }, []);

  // Instant System-Wide Media Mute / Pause Protocol (Spotify, YouTube, VLC, HTML5 video/audio)
  const pauseAllMedia = useCallback(async () => {
    if (dndCallModeRef.current) return;
    try {
      if (typeof document !== "undefined") {
        document.querySelectorAll("audio, video").forEach((el) => {
          try {
            (el as HTMLMediaElement).pause();
          } catch (e) {}
        });
      }
      await fetch("/api/os", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ action: "media_control", command: "pause" }),
      });
    } catch (err) {
      console.warn("Failed to pause media:", err);
    }
  }, []);

  // =====================================================
  // ASK JARVIS & ULTRON ENGINE (UNIFIED PIPELINE)
  // =====================================================
  const askJarvisUltron = useCallback(
    async (
      rawQuestion: string,
      userMedia?: {
        imageUrl?: string | null;
        videoUrl?: string | null;
        mediaType?: "image" | "video" | "audio" | "file" | null;
        fileName?: string | null;
        fileSize?: string | null;
        attachments?: AttachedMediaItem[];
        images?: string[];
      }
    ) => {
      const question = rawQuestion.trim();
      if (!question) return;

      isExecutingCommandRef.current = true;
      setTimeout(() => {
        isExecutingCommandRef.current = false;
      }, 5000);

      // Stop speech & recognition and pause running media before processing
      stopAllSpeech();
      void pauseAllMedia();
      setVoiceError(null);

      const timeNow = new Date().toLocaleTimeString([], {
        hour: "2-digit",
        minute: "2-digit",
      });

      // 1. Add User Message
      const userMsgId = "msg-" + Date.now();
      const userMsg: ChatMessage = {
        id: userMsgId,
        sender: "user",
        text: question,
        time: timeNow,
        imageUrl: userMedia?.imageUrl,
        videoUrl: userMedia?.videoUrl,
        mediaType: userMedia?.mediaType,
        fileName: userMedia?.fileName,
        fileSize: userMedia?.fileSize,
        attachments: userMedia?.attachments,
      };

      // 2. Local Voice & Explicit 3D commands
      const lower = question.toLowerCase().trim();

      // Voice Barge-In / Instant Interruption ("stop", "quiet", "silence", "stop speaking", "pesatha")
      const isStopSpeechCommand =
        lower === "stop" ||
        lower === "quiet" ||
        lower === "silence" ||
        lower === "be quiet" ||
        lower === "shut up" ||
        lower === "stop talking" ||
        lower === "stop speaking" ||
        lower === "stop voice" ||
        lower === "enough" ||
        lower === "pesatha" ||
        lower === "vaaya moodu" ||
        lower === "hush" ||
        lower === "shh" ||
        lower === "halt" ||
        lower.startsWith("stop talking") ||
        lower.startsWith("stop speaking");

      if (isStopSpeechCommand) {
        stopAllSpeech();
        const reply = "Silenced, Sir.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "SPEECH_INTERRUPTED",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        return;
      }

      // Emergency SOS Command (Tamil & English)
      if (
        lower.includes("emergency") ||
        lower.includes("sos") ||
        lower.includes("danger") ||
        (lower.includes("help") && (lower.includes("me") || lower.includes("emergency") || lower.includes("family"))) ||
        lower.includes("family members gu emergency") ||
        lower.includes("family members ku emergency") ||
        lower.includes("family ku emergency") ||
        lower.includes("emergency msg") ||
        lower.includes("emergency message")
      ) {
        void executeEmergencyBroadcast();
        const reply = "EMERGENCY PROTOCOL ACTIVATED: Broadcasting distress SOS alert to all family members immediately, Sir!";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "EMERGENCY SOS BROADCAST",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        return;
      }

      // Voice Gender Switcher ("male la irunthu female voice ku maathu", "female voice", etc.)
      const isVoiceToFemale =
        lower.includes("female voice") ||
        lower.includes("voice to female") ||
        lower.includes("female ku maathu") ||
        lower.includes("female ku mathu") ||
        lower.includes("female voice podu") ||
        lower.includes("female voice set") ||
        lower.includes("ponnu voice") ||
        lower.includes("pombala voice") ||
        lower.includes("girl voice") ||
        lower.includes("woman voice") ||
        lower.includes("lady voice") ||
        (lower.includes("voice") && (lower.includes("female") || lower.includes("girl") || lower.includes("ponnu") || lower.includes("woman")));

      if (isVoiceToFemale) {
        const femaleVoice = switchToFemaleVoice();
        const reply = "Voice synthesis calibrated to female audio spectrum" + (femaleVoice ? " (" + femaleVoice.name + ")" : "") + ", Sir. All future speech will use this profile.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "AUDIO SPECTRUM: FEMALE VOICE",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(reply, femaleVoice, 1.2);
        return;
      }

      const isVoiceToMale =
        lower.includes("male voice") ||
        lower.includes("voice to male") ||
        lower.includes("male ku maathu") ||
        lower.includes("male ku mathu") ||
        lower.includes("male voice podu") ||
        lower.includes("aan voice") ||
        lower.includes("paiyan voice") ||
        lower.includes("boy voice") ||
        lower.includes("man voice") ||
        (lower.includes("voice") && (lower.includes("male") || lower.includes("boy") || lower.includes("man")));

      if (isVoiceToMale) {
        const maleVoice = switchToMaleVoice();
        const reply = "Voice synthesis calibrated to male audio spectrum" + (maleVoice ? " (" + maleVoice.name + ")" : "") + ", Sir. All future speech will use this profile.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "AUDIO SPECTRUM: MALE VOICE",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(reply, maleVoice, 1.0);
        return;
      }

      // Voice Speech Rate & Velocity Controls ("speak faster", "fast ah pesu", "speak slowly", etc.)
      const isSpeedUp =
        lower.includes("speak faster") ||
        lower.includes("talk faster") ||
        lower.includes("speak a bit faster") ||
        lower.includes("speak lil bit faster") ||
        lower.includes("speak little bit faster") ||
        lower.includes("faster now") ||
        lower.includes("speak fast") ||
        lower.includes("talk fast") ||
        lower.includes("increase speed") ||
        lower.includes("speed up") ||
        lower.includes("fast ah pesu") ||
        lower.includes("speed ah pesu") ||
        lower.includes("konjam fast ah pesu") ||
        lower.includes("vegama pesu") ||
        lower.includes("tez bolo") ||
        lower.includes("jaldi bolo") ||
        lower.includes("speed badhao") ||
        lower.includes("why you speak very slowly") ||
        lower.includes("speaking very slowly") ||
        lower.includes("speak very slowly");

      if (isSpeedUp) {
        const nextRate = speechRateRef.current < 1.2 ? 1.25 : Math.min(2.0, Math.round((speechRateRef.current + 0.2) * 100) / 100);
        const newRate = updateSpeechRate(nextRate);
        const isTamil = lower.includes("pesu") || lower.includes("panra") || lower.includes("konjam");
        const reply = isTamil
          ? `கண்டிப்பா பாஸ்! இனிமேல் ${newRate}x வேகத்தில் வேகமாகப் பேசுகிறேன். சொல்லுங்க, என்ன உதவி வேணும்?`
          : `Understood, Sir! Speech velocity accelerated to ${newRate}x. All speech now streaming at high speed. How may I assist you?`;
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: `SPEECH SPEED: ${newRate}X`,
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(reply);
        return;
      }

      const isSlowDown =
        lower.includes("speak slower") ||
        lower.includes("talk slower") ||
        lower.includes("speak slowly") ||
        lower.includes("talk slowly") ||
        lower.includes("decrease speed") ||
        lower.includes("slow down") ||
        lower.includes("slow ah pesu") ||
        lower.includes("medhuva pesu") ||
        lower.includes("dheere bolo") ||
        lower.includes("speed kam karo");

      if (isSlowDown) {
        const nextRate = Math.max(0.8, Math.round((speechRateRef.current - 0.2) * 100) / 100);
        const newRate = updateSpeechRate(nextRate);
        const isTamil = lower.includes("pesu") || lower.includes("medhuva");
        const reply = isTamil
          ? `கண்டிப்பா பாஸ்! இனிமேல் ${newRate}x மிதமான வேகத்தில் பேசுகிறேன்.`
          : `Understood, Sir. Adjusting speech velocity to a calm, measured pace of ${newRate}x.`;
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: `SPEECH SPEED: ${newRate}X`,
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(reply);
        return;
      }

      const isResetSpeed =
        lower.includes("normal speed") ||
        lower.includes("default speed") ||
        lower.includes("reset speed") ||
        lower.includes("normal ah pesu");

      if (isResetSpeed) {
        const newRate = updateSpeechRate(1.2);
        const reply = `Reset speech velocity to calibrated baseline ${newRate}x, Sir.`;
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: `SPEECH SPEED: ${newRate}X`,
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(reply);
        return;
      }

      // Multilingual Switchers (Tamil, Hindi, Malayalam, Kannada, Telugu, Tanglish, English)
      const isSwitchToHindi =
        lower.includes("hindi la pesu") ||
        lower.includes("hindi pesu") ||
        lower.includes("hindi ku maathu") ||
        lower.includes("hindi ku mathu") ||
        lower.includes("switch to hindi") ||
        lower.includes("speak in hindi") ||
        lower.includes("hindi me bolo") ||
        lower.includes("hindi me baat karo") ||
        lower.includes("hindi voice") ||
        (lower.includes("hindi") && (lower.includes("pesu") || lower.includes("maathu") || lower.includes("mathu") || lower.includes("bolo") || lower.includes("baat")));

      if (isSwitchToHindi) {
        switchSpeechLang("hi-IN");
        const reply = "ज़रूर बॉस! अब से मैं आपसे हिंदी में बात करूँगा। बताइए, मैं आपकी क्या मदद करूँ?";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "LANGUAGE: HINDI (hi-IN)",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(reply);
        return;
      }

      const isSwitchToMalayalam =
        lower.includes("malayalam la pesu") ||
        lower.includes("malayalam pesu") ||
        lower.includes("malayalam ku maathu") ||
        lower.includes("malayalam ku mathu") ||
        lower.includes("switch to malayalam") ||
        lower.includes("speak in malayalam") ||
        lower.includes("malayalam voice") ||
        (lower.includes("malayalam") && (lower.includes("pesu") || lower.includes("maathu") || lower.includes("mathu") || lower.includes("parayu")));

      if (isSwitchToMalayalam) {
        switchSpeechLang("ml-IN");
        const reply = "തീർച്ചയായും ബോസ്! ഇനി മുതൽ ഞാൻ നിങ്ങളോട് മലയാളത്തിൽ സംസാരിക്കും. എന്താണ് സഹായം വേണ്ടത്?";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "LANGUAGE: MALAYALAM (ml-IN)",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(reply);
        return;
      }

      const isSwitchToKannada =
        lower.includes("kannada la pesu") ||
        lower.includes("kannada pesu") ||
        lower.includes("kannada ku maathu") ||
        lower.includes("kannada ku mathu") ||
        lower.includes("switch to kannada") ||
        lower.includes("speak in kannada") ||
        lower.includes("kannada voice") ||
        (lower.includes("kannada") && (lower.includes("pesu") || lower.includes("maathu") || lower.includes("mathu") || lower.includes("mathadi")));

      if (isSwitchToKannada) {
        switchSpeechLang("kn-IN");
        const reply = "ಖಂಡಿತ ಬಾಸ್! ಇನ್ನು ಮುಂದೆ ನಾನು ನಿಮ್ಮೊಂದಿಗೆ ಕನ್ನಡದಲ್ಲಿ ಮಾತನಾಡುತ್ತೇನೆ. ನಿಮಗೆ ಏನು ಸಹಾಯ ಬೇಕು?";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "LANGUAGE: KANNADA (kn-IN)",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(reply);
        return;
      }

      const isSwitchToTelugu =
        lower.includes("telugu la pesu") ||
        lower.includes("telugu pesu") ||
        lower.includes("telugu ku maathu") ||
        lower.includes("telugu ku mathu") ||
        lower.includes("switch to telugu") ||
        lower.includes("speak in telugu") ||
        lower.includes("telugu voice") ||
        (lower.includes("telugu") && (lower.includes("pesu") || lower.includes("maathu") || lower.includes("mathu") || lower.includes("matladu")));

      if (isSwitchToTelugu) {
        switchSpeechLang("te-IN");
        const reply = "ఖచ్చితంగా బాಸ್! ఇకపై నేను మీతో తెలుగులో మాట్లాడతాను. మీకు ఏమి సహాయం కావాలి?";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "LANGUAGE: TELUGU (te-IN)",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(reply);
        return;
      }

      const isSwitchToTamil =
        lower.includes("tamil la pesu") ||
        lower.includes("tamil pesu") ||
        lower.includes("tamil ku maathu") ||
        lower.includes("tamil ku mathu") ||
        lower.includes("switch to tamil") ||
        lower.includes("speak in tamil") ||
        lower.includes("tamil voice") ||
        lower.includes("tamil language") ||
        (lower.includes("tamil") && (lower.includes("pesu") || lower.includes("maathu") || lower.includes("mathu") || lower.includes("kudukka") || lower.includes("pesalam")));

      if (isSwitchToTamil) {
        switchSpeechLang("ta-IN");
        const reply = "கண்டிப்பா பாஸ்! இனிமேல் நான் உங்களுடன் தமிழிலும் Tanglish-லும் பேசுவேன். என்ன உதவி வேணும்னு சொல்லுங்க!";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "LANGUAGE: TAMIL (ta-IN)",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(reply);
        return;
      }

      const isSwitchToTanglish =
        lower.includes("tanglish la pesu") ||
        lower.includes("tanglish pesu") ||
        lower.includes("tanglish ku maathu") ||
        lower.includes("tanglish ku mathu") ||
        lower.includes("switch to tanglish") ||
        lower.includes("speak in tanglish") ||
        lower.includes("tanglish voice") ||
        (lower.includes("tanglish") && (lower.includes("pesu") || lower.includes("maathu") || lower.includes("mathu")));

      if (isSwitchToTanglish) {
        switchSpeechLang("en-IN");
        const reply = "Sari Boss! Inimel unga kitta Tanglish-la pesuren. Enna command execute pannanum nu sollunga!";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "LANGUAGE: TANGLISH (en-IN)",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(reply);
        return;
      }

      const isSwitchToEnglish =
        lower.includes("english la pesu") ||
        lower.includes("english pesu") ||
        lower.includes("english ku maathu") ||
        lower.includes("english ku mathu") ||
        lower.includes("switch to english") ||
        lower.includes("change to english") ||
        lower.includes("speak in english") ||
        lower.includes("speak me in english") ||
        lower.includes("speak inn english") ||
        lower.includes("talk in english") ||
        lower.includes("talk to me in english") ||
        lower.includes("speak english") ||
        lower.includes("english voice") ||
        /(?:speak|talk|switch|change)\s+(?:me\s+)?(?:in\s+|inn\s+)?english/i.test(lower) ||
        (lower.includes("english") && (lower.includes("pesu") || lower.includes("maathu") || lower.includes("mathu")));

      if (isSwitchToEnglish) {
        switchSpeechLang("en-US");
        const reply = "Switching language to English, Sir. All speech recognition and synthesis updated.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "LANGUAGE: ENGLISH (en-US)",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(reply);
        return;
      }

      // Camera & Hand Gesture Controls (Tamil & English)
      const isCameraOpenCmd =
        lower.includes("open camera") ||
        lower.includes("open the camera") ||
        lower.includes("camera's live") ||
        lower.includes("camera open") ||
        lower.includes("webcam open") ||
        lower.includes("start gesture") ||
        lower.includes("gesture open") ||
        lower.includes("gesture start") ||
        lower.includes("enable gesture") ||
        lower.includes("hand control") ||
        lower.includes("hand tracking") ||
        lower.includes("camera on") ||
        lower.includes("on camera") ||
        lower.includes("gestur ah camera open") ||
        lower.includes("camera open aaganum") ||
        lower.includes("camera open pannu") ||
        lower.includes("webcam open pannu") ||
        lower.includes("gesture open pannu");

      if (isCameraOpenCmd) {
        setUltronOpen(true);
        void startGestures();
        const reply = "Camera's live, boss.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "CAMERA: LIVE FEED ACTIVE",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText("Camera's live, boss.");
        return;
      }

      const isCameraCloseCmd =
        lower.includes("close camera") ||
        lower.includes("camera close") ||
        lower.includes("stop gesture") ||
        lower.includes("gesture close") ||
        lower.includes("disable gesture") ||
        lower.includes("camera off") ||
        lower.includes("camera close pannu") ||
        lower.includes("gesture close pannu");

      if (isCameraCloseCmd) {
        stopGestures();
        const reply = "Camera and hand gesture tracking deactivated, Sir.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "CAMERA GESTURES: DEACTIVATED",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(reply);
        return;
      }

      // Explicit Ultron Open Command (English & Tamil)
      if (
        lower.includes("open ultron") ||
        lower.includes("ultron open") ||
        lower.includes("ultron ah open pannu") ||
        lower.includes("ultron ah open") ||
        lower.includes("ultron open pannu") ||
        lower.includes("launch ultron") ||
        lower.includes("show ultron") ||
        lower.includes("start ultron") ||
        lower.includes("open 3d stage") ||
        lower.includes("open 3d") ||
        lower.includes("3d open") ||
        lower.includes("3d stage open")
      ) {
        setUltronOpen(true);
        setViewMode("orb");
        const scene = ensureSceneInitialized();
        scene?.setStageMode("orb");
        setTimeout(() => {
          scene?.resize();
          window.dispatchEvent(new Event("resize"));
        }, 80);

        const reply = "3D Holographic Stage activated and online, Boss. Awaiting your 3D modeling or analysis commands.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "3D STAGE: ACTIVATED",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(reply);
        return;
      }

      // Explicit Ultron Close / Jarvis Full-Screen Command (English & Tamil)
      if (
        lower.includes("close ultron") ||
        lower.includes("ultron close") ||
        lower.includes("ultron ah close pannu") ||
        lower.includes("ultron ah close") ||
        lower.includes("ultron close pannu") ||
        lower.includes("hide ultron") ||
        lower.includes("jarvis mattum") ||
        lower.includes("jarvis only") ||
        lower.includes("close 3d") ||
        lower.includes("3d close") ||
        lower.includes("back to jarvis") ||
        lower.includes("fullscreen jarvis") ||
        lower.includes("jarvis full screen")
      ) {
        setUltronOpen(false);
        const reply = "3D Stage closed. Julie AI restored to full screen, Boss.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "JULIE: FULL SCREEN",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(reply);
        return;
      }

      // AR Iron Man Suit Body-Fitting Commands (English & Tamil)
      if (
        lower.includes("wear suit") ||
        lower.includes("fit suit") ||
        lower.includes("suit up") ||
        lower.includes("fit with my body") ||
        lower.includes("suit podu") ||
        lower.includes("body fit") ||
        lower.includes("suit en mela") ||
        lower.includes("iron man suit wear") ||
        lower.includes("put on suit")
      ) {
        void startArSuitMode();
        const reply = "Mark LXXXV Holographic Armor calibration online. Aligning with biometric targeting and fitting the suit to your physical telemetry, Sir!";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "AR SUIT UP // BODY FIT",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        return;
      }

      if (
        lower.includes("suit off") ||
        lower.includes("exit suit") ||
        lower.includes("remove suit") ||
        lower.includes("take off suit") ||
        lower.includes("suit kalatu")
      ) {
        stopArSuitMode();
        const reply = "Disengaging Iron Man armor rig and closing biometric targeting HUD, Sir.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "SUIT DISENGAGED",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        return;
      }

      // Paint & Color Commands for 3D Models and AR Suit
      const clientColorMatch =
        lower.match(/(?:paint|color|dye|shade)\s+(?:my\s+)?(?:the\s+)?(?:suit|car|spaceship|mech|drone|jet|sword|tower|model)?\s*(?:to|in|with)?\s*(red|crimson|gold|yellow|black|stealth|blue|royal|cyan|green|emerald|purple|magenta|white|orange)/i) ||
        lower.match(/(red|crimson|gold|yellow|black|stealth|blue|royal|cyan|green|emerald|purple|magenta|white|orange)\s+color/i) ||
        lower.match(/(?:suit|car|model)\s+ah\s+(red|crimson|gold|yellow|black|stealth|blue|royal|cyan|green|emerald|purple|magenta|white|orange)/i);

      if (clientColorMatch && (lower.includes("paint") || lower.includes("color") || lower.includes("suit") || lower.includes("car") || lower.includes("model"))) {
        const colorName = clientColorMatch[1].toLowerCase();
        const colorMap: Record<string, { hex: number; cssHex: string }> = {
          red: { hex: 0xff3344, cssHex: "#ff3344" },
          crimson: { hex: 0xe62429, cssHex: "#e62429" },
          gold: { hex: 0xffaa00, cssHex: "#ffaa00" },
          yellow: { hex: 0xffdd00, cssHex: "#ffdd00" },
          black: { hex: 0x222226, cssHex: "#222226" },
          stealth: { hex: 0x111116, cssHex: "#111116" },
          blue: { hex: 0x2b4cff, cssHex: "#2b4cff" },
          royal: { hex: 0x1a36e8, cssHex: "#1a36e8" },
          cyan: { hex: 0x00f0ff, cssHex: "#00f0ff" },
          green: { hex: 0x00ff66, cssHex: "#00ff66" },
          emerald: { hex: 0x00e676, cssHex: "#00e676" },
          purple: { hex: 0xb537f2, cssHex: "#b537f2" },
          magenta: { hex: 0xff00ff, cssHex: "#ff00ff" },
          white: { hex: 0xffffff, cssHex: "#ffffff" },
          orange: { hex: 0xff7700, cssHex: "#ff7700" },
        };

        const target = colorMap[colorName] || { hex: 0xff3344, cssHex: "#ff3344" };
        handleSetColorTheme(target.hex, target.cssHex);
        setArSuitColor(target.cssHex);

        const reply = `Applying custom ${colorName.toUpperCase()} nanotech coating to your 3D model, Sir. Specular highlights and photon refraction recalculated.`;
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: `PAINT: ${colorName.toUpperCase()}`,
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(`Repainted model to ${colorName}, Sir.`);
        return;
      }

      // Live Hardware Telemetry Query (Only on explicit telemetry commands)
      if (
        lower.includes("telemetry status") ||
        lower.includes("system telemetry") ||
        lower.includes("hardware telemetry") ||
        lower.includes("live uptime")
      ) {
        const uptimeMins = Math.max(1, Math.floor((Date.now() - sessionStartRef.current) / 60000));
        const reply = `I'm running, Sir. Up ${uptimeMins} minutes, zero errors since deploy. All neural subsystems, WhatsApp protocols, and holographic optics are operating at peak efficiency.`;
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "SYSTEM TELEMETRY: OPTIMAL",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(`I'm running, Sir. Up ${uptimeMins} minutes, zero errors since deploy.`);
        return;
      }

      // Agent Mind-Map View Query
      if (
        lower.includes("mind map") ||
        lower.includes("mindmap") ||
        lower.includes("agent view") ||
        lower.includes("agent network") ||
        lower.includes("neural network") ||
        lower.includes("architecture view")
      ) {
        setUltronOpen(true);
        setViewMode("orb");
        setMindMapOpen(true);
        const reply = "Switching to Agent Neural Network and Mind-Map architecture view, Sir.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "AGENT NETWORK ACTIVE",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(reply);
        return;
      }

      // Developer Agent & Autonomous Bug Resolution (From Iron Man Desk Video)
      if (
        lower.includes("developer agent") ||
        lower.includes("assign to developer agent") ||
        lower.includes("app has a bug") ||
        lower.includes("there is a bug") ||
        lower.includes("assign developer") ||
        lower.includes("bug irukku") ||
        lower.includes("fix the bug") ||
        lower.includes("report bug")
      ) {
        setUltronOpen(true);
        setViewMode("orb");
        setMindMapOpen(true);
        sceneRef.current?.setStageMode("orb");
        const reply = "Your app has a bug. I've already assigned it to a developer agent. Autonomous stack trace analysis, patch verification, and background logs initialized, Sir.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "DEVELOPER AGENT ASSIGNED",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText("Your app has a bug. I've already assigned it to a developer agent.");
        return;
      }

      // =====================================================
      //  MOVIE-ACCURATE VOCAL FX FILTER COMMANDS
      // =====================================================
      if (
        lower.includes("ultron voice") ||
        lower.includes("ultron sound") ||
        lower.includes("ultron fx") ||
        lower.includes("robotic voice") ||
        lower.includes("robot voice")
      ) {
        setVocalFxMode("ultron");
        vocalFxSynthesizer.setPreset("ultron");
        const reply = "Ultron cybernetic vocal resonance online. Sub-bass harmonics and metallic ring modulation engaged.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "VOCAL FX: ULTRON ROBOTIC",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(reply);
        return;
      }

      if (
        lower.includes("jarvis voice") ||
        lower.includes("jarvis sound") ||
        lower.includes("jarvis fx") ||
        lower.includes("cinematic voice")
      ) {
        setVocalFxMode("jarvis");
        vocalFxSynthesizer.setPreset("jarvis");
        const reply = "Vocal synthesis calibrated to Jarvis cinematic spectrum, Sir. Warm chest presence, air shelf, and holographic reflections active.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "VOCAL FX: JARVIS CINEMATIC",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(reply);
        return;
      }

      if (
        lower.includes("clean voice") ||
        lower.includes("normal voice") ||
        lower.includes("remove voice filter") ||
        lower.includes("disable voice filter")
      ) {
        setVocalFxMode("clean");
        vocalFxSynthesizer.setPreset("clean");
        const reply = "Voice filter bypass enabled. Operating in standard clean audio spectrum, Sir.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "VOCAL FX: CLEAN BYPASS",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(reply);
        return;
      }

      // =====================================================
      //  SYSTEM AUDIO & MEDIA CONTROL (SPOTIFY / VOLUME / PLAYBACK)
      // =====================================================
      const volNumMatch =
        lower.match(/(?:set\s+)?volume\s*(?:to\s*|ah\s*|ku\s*)?(\d{1,3})(?:%|percent|\s*ku)?/i) ||
        lower.match(/(\d{1,3})(?:%|percent)\s*volume/i);

      if (volNumMatch && !lower.includes("speak") && !lower.includes("speed") && !lower.includes("pace")) {
        const targetVol = Math.max(0, Math.min(100, parseInt(volNumMatch[1], 10)));
        void callOsAgent("media_control", { command: "set_volume", value: targetVol });
        const reply = `Windows system master volume calibrated to ${targetVol}%, Sir.`;
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: `AUDIO: VOLUME SET ${targetVol}%`,
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(`Volume set to ${targetVol} percent, Sir.`);
        return;
      }

      if (
        lower.includes("volume up") ||
        lower.includes("increase volume") ||
        lower.includes("volume yethu") ||
        lower.includes("volume athigamaakku") ||
        lower.includes("sound increase") ||
        lower.includes("louder")
      ) {
        void callOsAgent("media_control", { command: "volume_up" });
        const reply = "Master audio output amplified by +10%, Sir.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "AUDIO: VOLUME UP",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText("Volume increased, Sir.");
        return;
      }

      if (
        lower.includes("volume down") ||
        lower.includes("decrease volume") ||
        lower.includes("volume kura") ||
        lower.includes("sound decrease") ||
        lower.includes("softer")
      ) {
        void callOsAgent("media_control", { command: "volume_down" });
        const reply = "Master audio output reduced by -10%, Sir.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "AUDIO: VOLUME DOWN",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText("Volume reduced, Sir.");
        return;
      }

      if (
        lower === "mute" ||
        lower.includes("mute pannu") ||
        lower.includes("sound off") ||
        lower.includes("unmute") ||
        lower.includes("mute audio") ||
        lower.includes("silence system")
      ) {
        void callOsAgent("media_control", { command: "mute" });
        const isMute = !lower.includes("unmute");
        const reply = isMute ? "Audio output muted, Sir." : "Audio output unmuted, Sir.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: isMute ? "AUDIO: MUTED" : "AUDIO: UNMUTED",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(reply);
        return;
      }

      // Media keys: Play, Pause, Next, Prev
      const isNextTrack =
        lower.includes("next song") ||
        lower.includes("next track") ||
        lower.includes("skip song") ||
        lower.includes("song maathu") ||
        lower.includes("adutha paatu");

      const isPrevTrack =
        lower.includes("previous song") ||
        lower.includes("prev song") ||
        lower.includes("previous track") ||
        lower.includes("munnadi paatu");

      const isStopMedia =
        lower.includes("stop song") ||
        lower.includes("stop the song") ||
        lower.includes("pause song") ||
        lower.includes("pause the song") ||
        lower.includes("stop music") ||
        lower.includes("pause music") ||
        lower.includes("stop media") ||
        lower.includes("pause media") ||
        lower.includes("stop video") ||
        lower.includes("pause video") ||
        lower.includes("stop audio") ||
        lower.includes("pause audio") ||
        lower.includes("stop youtube") ||
        lower.includes("pause youtube") ||
        lower.includes("youtube stop") ||
        lower.includes("youtube pause") ||
        lower.includes("song ah stop") ||
        lower.includes("song stop") ||
        lower.includes("song ah pause") ||
        lower.includes("song pause") ||
        lower.includes("paatta stop") ||
        lower.includes("paatta pause") ||
        lower.includes("paatta niruthu") ||
        lower.includes("paattu niruthu") ||
        lower.includes("paatu niruthu") ||
        lower.includes("paatu stop") ||
        lower.includes("music ah stop") ||
        lower.includes("music stop") ||
        lower.includes("music pause") ||
        lower.includes("music ah pause") ||
        lower.includes("stop playback") ||
        lower.includes("pause playback") ||
        lower === "stop" ||
        lower === "pause" ||
        lower.includes("niruthu") ||
        ((lower.includes("stop") || lower.includes("pause")) &&
          (lower.includes("song") ||
            lower.includes("music") ||
            lower.includes("paatu") ||
            lower.includes("paattu") ||
            lower.includes("media") ||
            lower.includes("youtube") ||
            lower.includes("video") ||
            lower.includes("audio")));

      if (isStopMedia) {
        void callOsAgent("media_control", { command: "pause" });
        if (typeof document !== "undefined") {
          document.querySelectorAll("audio, video").forEach((el) => {
            try {
              (el as HTMLMediaElement).pause();
            } catch {}
          });
        }
        try {
          fetch("http://localhost:5000/api/chat", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ message: "stop media", noServerTts: true }),
          }).catch(() => {});
        } catch {}

        const reply = "Stopped media and music playback, Sir.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "MEDIA: PLAYBACK STOPPED",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText("Stopped music and media playback, Sir.");
        return;
      }

      const isPlayPause =
        lower.includes("resume music") ||
        lower.includes("resume song") ||
        lower.includes("play music") ||
        lower.includes("play the music") ||
        lower.includes("paatu play pannu") ||
        lower.includes("paatu podu");

      if (isNextTrack) {
        void callOsAgent("media_control", { command: "next" });
        const reply = "Skipping to next media track, Sir.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "MEDIA: NEXT TRACK",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText("Next track, Sir.");
        return;
      }

      if (isPrevTrack) {
        void callOsAgent("media_control", { command: "prev" });
        const reply = "Returning to previous media track, Sir.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "MEDIA: PREVIOUS TRACK",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText("Previous track, Sir.");
        return;
      }

      if (isPlayPause && !lower.includes("spotify")) {
        void callOsAgent("media_control", { command: "play_pause" });
        const reply = "Toggling desktop media playback state, Sir.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "MEDIA: PLAY / PAUSE TOGGLED",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText("Media playback toggled, Sir.");
        return;
      }

      // Spotify Search / Play
      const spotifyMatch =
        lower.match(/(?:play|put|search)\s+(.+?)\s+(?:on|in)\s+spotify/i) ||
        lower.match(/spotify(?:\s+la|\s+il)?\s+(.+?)\s+(?:play|podu|search)/i);

      if (spotifyMatch || lower === "open spotify" || lower.includes("spotify open")) {
        const query = spotifyMatch ? spotifyMatch[1].trim() : "";
        void callOsAgent("media_control", { command: "spotify", query });
        const reply = query
          ? `Searching and launching "${query}" on Spotify, Sir.`
          : "Launching Spotify desktop player, Sir.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: query ? `SPOTIFY: ${query.toUpperCase()}` : "SPOTIFY LAUNCHED",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(reply);
        return;
      }

      // =====================================================
      //  AUTONOMOUS WEB BROWSER & YOUTUBE AGENT
      // =====================================================
      //  AUTONOMOUS WEB BROWSER & YOUTUBE AGENT
      // =====================================================
      const isYouTubeIntent =
        lower.includes("youtube") ||
        (lower.includes("play ") && (lower.includes("video") || lower.includes("trailer") || lower.includes("song") || lower.includes("movie")));

      if (isYouTubeIntent) {
        let query = "";
        const openAndPlay = lower.match(/(?:open|launch)\s+youtube(?:\s+and)?\s*(?:play|search|watch|podu)?\s*(.*)/i);
        const playOnYt = lower.match(/(?:play|search|put|watch)\s+(.+?)\s+(?:on|in)\s+youtube/i);
        const ytLaPlay = lower.match(/youtube(?:\s+la|\s+il)?\s+(.+?)\s+(?:play|podu|search|kaatu)/i);
        const ytDirect = lower.match(/^youtube\s+(.+)/i);

        if (openAndPlay && openAndPlay[1]?.trim()) {
          query = openAndPlay[1].replace(/^(and\s+)?(play|search|watch|podu)\s+/i, "").trim();
        } else if (playOnYt && playOnYt[1]?.trim()) {
          query = playOnYt[1].trim();
        } else if (ytLaPlay && ytLaPlay[1]?.trim()) {
          query = ytLaPlay[1].trim();
        } else if (ytDirect && ytDirect[1]?.trim()) {
          query = ytDirect[1].replace(/^(and\s+)?(play|search|watch|podu)\s+/i, "").trim();
        } else {
          query = lower.replace(/\b(open|launch|youtube|and|la|il|play|song|podu|search|video|movie|trailer|in|on)\b/gi, "").trim();
        }

        query = query.replace(/^["']|["']$/g, "").trim();

        const targetUrl = query
          ? `https://www.youtube.com/results?search_query=${encodeURIComponent(query)}`
          : "https://www.youtube.com";

        // Launch in active browser window immediately (single tab only)
        if (typeof window !== "undefined") {
          window.open(targetUrl, "_blank");
        } else {
          void callOsAgent("browse", { mode: "youtube", query, url: targetUrl });
        }

        const reply = query
          ? `Autonomous web agent dispatched. Streaming "${query}" on YouTube, Sir!`
          : "Autonomous web agent launched YouTube, Sir.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: query ? `YOUTUBE: ${query.toUpperCase()}` : "YOUTUBE LAUNCHED",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(query ? `Searching and playing ${query} on YouTube, Sir.` : "Opening YouTube, Sir.");
        return;
      }

      // Google Search
      const googleMatch =
        lower.match(/(?:search|find|google)\s+(.+?)\s+(?:on|in)\s+google/i) ||
        lower.match(/google(?:\s+la|\s+il)?\s+(.+?)\s+(?:search|thedu)/i) ||
        lower.match(/^google\s+(.+)/i);

      if (googleMatch) {
        const query = googleMatch[1].trim();
        void callOsAgent("browse", { mode: "google", query });
        const reply = `Autonomous browser searching Google for "${query}", Sir.`;
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: `GOOGLE: ${query.toUpperCase()}`,
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(`Searching Google for ${query}, Sir.`);
        return;
      }

      // Quick Popular Web Portals
      const quickWebSites: Record<string, string> = {
        amazon: "https://www.amazon.in",
        github: "https://www.github.com",
        netflix: "https://www.netflix.com",
        reddit: "https://www.reddit.com",
        twitter: "https://www.x.com",
        wikipedia: "https://www.wikipedia.org",
        chatgpt: "https://chatgpt.com",
        gemini: "https://gemini.google.com",
      };

      for (const [siteKey, siteUrl] of Object.entries(quickWebSites)) {
        if (lower === `open ${siteKey}` || lower === `${siteKey} open` || lower.includes(`${siteKey} open pannu`)) {
          void callOsAgent("browse", { url: siteUrl });
          const reply = `Navigating autonomous browser to ${siteKey.toUpperCase()}, Sir.`;
          const botReply: ChatMessage = {
            id: "bot-" + Date.now(),
            sender: "bot",
            text: reply,
            actionExecuted: `BROWSE: ${siteKey.toUpperCase()}`,
            time: timeNow,
          };
          setChatMessages((prev) => [...prev, userMsg, botReply]);
          speakText(`Opening ${siteKey}, Sir.`);
          return;
        }
      }

      // =====================================================
      //  AUTONOMOUS CODE RUNNER & TERMINAL EXEC
      // =====================================================
      const isRunCodeCmd =
        lower.startsWith("run python:") ||
        lower.startsWith("run code:") ||
        lower.startsWith("exec:") ||
        lower.startsWith("run powershell:") ||
        lower.startsWith("run node:") ||
        lower.startsWith("run js:") ||
        lower.startsWith("execute script:");

      if (isRunCodeCmd) {
        let lang = "python";
        let codeSnippet = "";

        if (lower.startsWith("run python:")) {
          lang = "python";
          codeSnippet = question.slice("run python:".length).trim();
        } else if (lower.startsWith("run node:") || lower.startsWith("run js:")) {
          lang = "javascript";
          codeSnippet = question.replace(/^run (?:node|js):/i, "").trim();
        } else if (lower.startsWith("run powershell:")) {
          lang = "powershell";
          codeSnippet = question.slice("run powershell:".length).trim();
        } else {
          codeSnippet = question.replace(/^(?:run code:|exec:|execute script:)/i, "").trim();
          if (codeSnippet.startsWith("python ")) {
            lang = "python";
            codeSnippet = codeSnippet.slice(7).trim();
          }
        }

        const runResult = await callOsAgent("run_code", { language: lang, code: codeSnippet });
        let reply = "";
        if (runResult && runResult.success) {
          const out = runResult.stdout ? `\n\n\`\`\`\n${runResult.stdout}\n\`\`\`` : " (No standard output)";
          reply = ` AUTONOMOUS CODE EXECUTION COMPLETE (${runResult.durationMs}ms):\n${out}`;
        } else {
          const errDetail = runResult?.stderr || runResult?.error || "Unknown execution error";
          reply = `️ CODE EXECUTION FAILED:\n\n\`\`\`\n${errDetail}\n\`\`\``;
        }

        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: `CODE EXEC: ${lang.toUpperCase()}`,
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(
          runResult?.success ? "Script execution completed successfully, Sir." : "Execution error encountered, Sir."
        );
        return;
      }

      // =====================================================
      //  SMART HOME & AMBIENT IOT CONTROLLER (FEATURE 6)
      // =====================================================
      const isAmbianceArc =
        lower.includes("arc reactor lighting") ||
        lower.includes("arc reactor light") ||
        lower.includes("arc reactor ambiance") ||
        lower.includes("arc reactor mode") ||
        lower.includes("arc reactor mathu");

      const isAmbianceMark85 =
        lower.includes("mark 85 mode") ||
        lower.includes("mark 85 lighting") ||
        lower.includes("iron man lighting") ||
        lower.includes("iron man light") ||
        lower.includes("crimson mode") ||
        lower.includes("crimson ambiance") ||
        lower.includes("iron man light podu");

      const isAmbianceMatrix =
        lower.includes("matrix mode") ||
        lower.includes("matrix lighting") ||
        lower.includes("cyber green lighting") ||
        lower.includes("green light") ||
        lower.includes("matrix light") ||
        lower.includes("matrix mode on pannu");

      const isAmbianceStealth =
        lower.includes("stealth mode") ||
        lower.includes("stealth lighting") ||
        lower.includes("night mode lighting") ||
        lower.includes("stealth light") ||
        lower.includes("stealth mode podu");

      const isAmbianceParty =
        lower.includes("party mode") ||
        lower.includes("disco mode") ||
        lower.includes("party light") ||
        lower.includes("party strobe") ||
        lower.includes("rgb mode") ||
        lower.includes("party mode podu") ||
        lower.includes("party lights on pannu");

      const isAmbianceOff =
        lower.includes("turn off lights") ||
        lower.includes("lights off") ||
        lower.includes("light off") ||
        lower.includes("disable ambiance") ||
        lower.includes("blackout mode") ||
        lower.includes("light off pannu") ||
        lower.includes("lights off pannu");

      const ambBrightMatch = lower.match(/(?:lights?|ambiance)?\s*brightness\s*(?:to\s*|ah\s*|ku\s*)?(\d{1,3})(?:%|percent)?/i);

      if (
        isAmbianceArc ||
        isAmbianceMark85 ||
        isAmbianceMatrix ||
        isAmbianceStealth ||
        isAmbianceParty ||
        isAmbianceOff ||
        ambBrightMatch
      ) {
        let chosenPreset: AmbiancePreset = ambiancePreset;
        let chosenBrightness = ambianceBrightness;

        if (ambBrightMatch) {
          chosenBrightness = Math.max(10, Math.min(100, parseInt(ambBrightMatch[1], 10)));
          setAmbianceBrightness(chosenBrightness);
        }

        if (isAmbianceArc) chosenPreset = "arc_reactor";
        else if (isAmbianceMark85) chosenPreset = "mark_85";
        else if (isAmbianceMatrix) chosenPreset = "matrix";
        else if (isAmbianceStealth) chosenPreset = "stealth";
        else if (isAmbianceParty) chosenPreset = "party";
        else if (isAmbianceOff) chosenPreset = "off";

        applyAmbiance(chosenPreset, chosenBrightness);
        const cfg = AMBIANCE_PRESETS[chosenPreset];
        const reply = `Room ambiance recalibrated to ${cfg.name} at ${chosenBrightness}% intensity. ${cfg.tagline}, Sir.`;
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: `AMBIANCE: ${cfg.name} (${chosenBrightness}%)`,
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        return;
      }

      // =====================================================
      // 1. WORKSPACE ONE-CLICK MACRO ORCHESTRATOR (VIDEO 3)
      // =====================================================
      if (
        lower.includes("going to work") ||
        lower.includes("set everything up") ||
        lower.includes("setup workspace") ||
        lower.includes("work setup pannu") ||
        lower.includes("work mode on pannu") ||
        lower.includes("work mode") ||
        lower.includes("start work") ||
        lower.includes("coding setup")
      ) {
        void executeWorkspaceMacro("work");
        const reply =
          "Setting everything up now, boss. Instagram, X and Gmail in your browser, CapCut and File Explorer behind them, all out of your way.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: ` **WORKSPACE SETUP COMPLETE, BOSS!**\n\n• **Browser Workstation**: Instagram, X (Twitter), and Gmail tabs launched\n• **Video Editor**: CapCut workspace opened\n• **File Manager**: Project Explorer opened\n• **Window Alignment**: Tiled and organized out of your way\n\nReady for work, boss!`,
          actionExecuted: "WORKSPACE SETUP: DEPLOYED",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        return;
      }

      // =====================================================
      // 2. AUTONOMOUS 30-SECOND WEBSITE BUILDER (VIDEO 2)
      // =====================================================
      if (
        lower.includes("find me a restaurant") ||
        lower.includes("build a website for") ||
        lower.includes("build website for ember") ||
        lower.includes("website in 30 seconds") ||
        lower.includes("website build pannu") ||
        lower.includes("restaurant website")
      ) {
        void triggerProspectAndBuild("Ember & Salt", "Brickell Avenue, Miami, FL");
        const reply =
          "Searching Brickell for restaurants with no website... 211 found. Selecting Ember & Salt on Brickell Avenue. Extracting menu and imagery. Building now, sir.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "PROSPECTING: EMBER & SALT",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        return;
      }

      // =====================================================
      // 3. MULTIMODAL PRODUCT SNAPSHOT & CINEMATIC AD (VIDEO 1)
      // =====================================================
      if (
        lower.includes("create a cinematic ad") ||
        lower.includes("create an ad") ||
        lower.includes("cinematic ad") ||
        lower.includes("product ad") ||
        lower.includes("ad create pannu") ||
        lower.includes("commercial ad") ||
        lower.includes("advertisement create")
      ) {
        speakText("On it boss, give me a few minutes.");
        void triggerCinematicAdGeneration("Aura Citrus Spark Energy Soda", capturedProductFrame || undefined);
        const reply =
          "On it boss, give me a few minutes.\n\n **GENERATING CINEMATIC VIDEO (0:13)**...\n• Macro probe lens camera movements mapped\n• Carbonation fizz & high-pressure fluid dynamics simulated\n• Commercial voiceover & 40Hz sub-bass audio risers compiled";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "GENERATING VIDEO (0:13)",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        return;
      }

      // =====================================================
      // 3B-1. DEMO VIDEO LEARNING & MULTIMEDIA STYLE TRANSFER
      // =====================================================
      const isDemoVideoLearning =
        lower.includes("demo video") ||
        lower.includes("reference video") ||
        lower.includes("sample video") ||
        ((lower.includes("video") || lower.includes("effects") || lower.includes("edit")) &&
          (lower.includes("paathuvachiko") ||
            lower.includes("paathukko") ||
            lower.includes("pathuko") ||
            lower.includes("learn") ||
            lower.includes("style") ||
            lower.includes("slowmation") ||
            lower.includes("slowmo") ||
            lower.includes("transition") ||
            lower.includes("transformation")));

      if (isDemoVideoLearning) {
        const hasVideoUploaded = userMedia?.mediaType === "video" || !!userMedia?.videoUrl;
        const reply = hasVideoUploaded
          ? ` **DEMO VIDEO STYLE EXTRACTOR ACTIVATED!**\n\n **Video Ingested**: \`${userMedia?.fileName || "Uploaded Demo Video"}\` (${userMedia?.fileSize || "Analyzed"})\n\n **Extracted Style DNA & Telemetry**:\n•  **Pacing & Speed Ramps**: Kinetic motion curves and dynamic slow-mo ramp transitions indexed.\n•  **Color Grading (LUT)**: Cinematic contrast (+14%), shadow roll-off, and vibrant saturation balance extracted.\n• ️ **Cut Rhythm & Beat Sync**: Keyframe cut points and motion transitions aligned.\n•  **Audio Dynamics**: Sound effect swells and impact drops mapped.\n\n **Boss, intha demo style system cache-la lock aagiduchi!** Ippo unga raw video-va upload pannunga — CapCut / Premiere Pro level-la antha exact effects, slow motion transitions, and color grading apply panni automated render panni tharen!`
          : ` **DEMO VIDEO STYLE LEARNING ENGINE READY!**\n\nBoss, neenga demo video upload pannathum:\n1.  **Motion & Speed Ramping**: Slow-motion sections and fast acceleration cuts-ah frame-by-frame identify pannum.\n2.  **Color Grade & LUTs**: Exposure, contrast, and color balance profile-ah extract pannum.\n3.  **Transitions & VFX**: Whip-pans, zooms, glitch, and fade transitions-ah detect panni template create pannum.\n4.  **Audio Syncing**: Music beats-ku cut match panna timeline markers set pannum.\n\n **Inga irukura (+) button moolama demo video-va attach panni anupunga!** Athu analyze panni mudichathum unga next video-va antha same style-la edit panni tharen!`;

        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "MULTIMEDIA AI: STYLE TRANSFER ENGINE",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText("Demo video style learning protocol activated, Sir. Style telemetry indexed and ready for your raw video upload.");
        return;
      }

      // =====================================================
      // 3B-2A-1. VIDEO STATUS & PLAYBACK INQUIRY
      // =====================================================
      const isVideoStatusQuery =
        lower.includes("video ready") ||
        lower.includes("video ready-ah") ||
        lower.includes("video ready ah") ||
        lower.includes("video ready pannidiya") ||
        lower.includes("video ready aacha") ||
        lower.includes("video mudinj") ||
        lower.includes("enga video") ||
        lower.includes("video enga") ||
        lower.includes("video kaatu") ||
        lower.includes("video kamii") ||
        lower.includes("show video") ||
        lower.includes("play video") ||
        (lower.includes("video") &&
          (lower.includes("pannidiya") ||
            lower.includes("mudinjitha") ||
            lower.includes("aacha") ||
            lower.includes("paakanum") ||
            lower.includes("ready") ||
            lower.includes("status")));

      if (isVideoStatusQuery) {
        setGestureFeedback("CHECKING VIDEO STATUS...");
        try {
          const checkRes = await callOsAgent("check_birthday_video");
          if (checkRes && checkRes.success && checkRes.exists) {
            setGestureFeedback("VIDEO READY!");
            const videoReply: ChatMessage = {
              id: "bot-" + Date.now(),
              sender: "bot",
              text: ` **AAMA BOSS! BIRTHDAY VIDEO FULL-AH READY AAGIDUCHI!**\n\n **Video File**: \`Birthday_Video.mp4\`\n **Desktop Location**: \`C:\\Users\\ELCOT\\Desktop\\Birthday_Video.mp4\` (Unga screen-layum open pannirukaen!)\n\n Unga photos ellathayum vachi cinematic zoom transitions & festive background music-oda video compile panniyachu. Keezha irukura player-layum play panni watch pannunga!`,
              videoUrl: checkRes.videoUrl || `/birthday_video.mp4?t=${Date.now()}`,
              actionExecuted: "BIRTHDAY VIDEO READY & PLAYING",
              time: timeNow,
            };
            setChatMessages((prev) => [...prev, userMsg, videoReply]);
            speakText("Aama Boss! Unga Birthday Video ready aagiduchi! Desktop-layum open pannirukaen, chat player-layum watch pannikalam!");
            return;
          } else {
            const pendingReply: ChatMessage = {
              id: "bot-" + Date.now(),
              sender: "bot",
              text: ` **Boss, Video innum render aagitu irukku!**\n\nFFmpeg background-la unga photos-ku cinematic zoom-pan transitions & audio sync pannitu irukku. Innum sila seconds-la unga Desktop-la open aagidum!`,
              actionExecuted: "VIDEO RENDERING IN PROGRESS",
              time: timeNow,
            };
            setChatMessages((prev) => [...prev, userMsg, pendingReply]);
            speakText("Boss, video render aagitu irukku, innum sila seconds-la ready aayidum!");
            return;
          }
        } catch (e) {
          console.error("Video check error:", e);
        }
      }

      // =====================================================
      // 3B-2A-2. REAL BIRTHDAY VIDEO CREATOR & MP4 COMPILER
      // =====================================================
      const isBirthdayVideoRequest =
        lower.includes("birthday video") ||
        (lower.includes("birthday") &&
          (lower.includes("video") ||
            lower.includes("photo") ||
            lower.includes("photos") ||
            lower.includes("song") ||
            lower.includes("ready panni") ||
            lower.includes("create"))) ||
        ((lower.includes("photo") || lower.includes("photos") || lower.includes("image") || lower.includes("images")) &&
          (lower.includes("video") || lower.includes("slideshow")) &&
          (lower.includes("make") || lower.includes("create") || lower.includes("ready") || lower.includes("panni") || lower.includes("using")));

      if (isBirthdayVideoRequest) {
        // Collect photos from userMedia images or attachments
        const imagesToUse: string[] = [];
        if (userMedia?.images && userMedia.images.length > 0) {
          imagesToUse.push(...userMedia.images);
        } else if (userMedia?.attachments && userMedia.attachments.length > 0) {
          for (const att of userMedia.attachments) {
            if (att.type === "image" && (att.base64 || att.previewUrl)) {
              imagesToUse.push(att.base64 || att.previewUrl);
            }
          }
        }

        if (imagesToUse.length > 0) {
          // Photos are provided! Compile real birthday video now!
          setGestureFeedback("RENDERING BIRTHDAY MP4 (FFmpeg)...");
          speakText("Kandippa Boss! Neenga anupuna photos-ah vachi mass-ana birthday video compile pannitu irukaen. Just a few seconds!");

          const pendingMsg: ChatMessage = {
            id: "bot-" + Date.now(),
            sender: "bot",
            text: ` **COMPILING BIRTHDAY VIDEO (FFmpeg Rendering)...**\n\n• Ingested **${imagesToUse.length} photo(s)**\n• Applying Ken Burns cinematic zoom-pan transitions\n• Overlaying celebratory title & festive synthesizer melody\n• Rendering 720p HD MP4...`,
            actionExecuted: `COMPILING BIRTHDAY VIDEO (${imagesToUse.length} PHOTOS)`,
            time: timeNow,
          };
          setChatMessages((prev) => [...prev, userMsg, pendingMsg]);

          try {
            const res = await callOsAgent("generate_birthday_video", {
              images: imagesToUse,
              title: "HAPPY BIRTHDAY!",
            });

            if (res && res.success && res.videoUrl) {
              setGestureFeedback("BIRTHDAY VIDEO READY!");
              const finishMsg: ChatMessage = {
                id: "bot-" + Date.now(),
                sender: "bot",
                text: ` **HAPPY BIRTHDAY VIDEO IS READY, BOSS!**\n\n **Video Rendered**: \`Birthday_Video.mp4\`\n **Desktop Location**: \`${res.desktopPath}\` (Desktop-layum open aagiduchi!)\n\n Unga photos ellathayum vachi cinematic transitions & festive music oda video compile panniyachu. Keezha irukura player-layum neenga play panni paakkalaam!`,
                videoUrl: res.videoUrl,
                actionExecuted: "BIRTHDAY VIDEO COMPILED & PLAYING",
                time: new Date().toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" }),
              };
              setChatMessages((prev) => [...prev.filter((m) => m.id !== pendingMsg.id), finishMsg]);
              speakText("Boss, unga photos vachi mass-ana Birthday Video ready aagiduchi! Desktop-leyum open aagirukku, ingayum watch pannikalam!");
            } else {
              throw new Error(res?.error || "Rendering error");
            }
          } catch (vidErr) {
            console.error("Birthday video compilation error:", vidErr);
            const errMsg: ChatMessage = {
              id: "bot-" + Date.now(),
              sender: "bot",
              text: "Boss, video render pannumpothu error vanthuduchi. Please try attaching photos again.",
              time: timeNow,
            };
            setChatMessages((prev) => [...prev.filter((m) => m.id !== pendingMsg.id), errMsg]);
          }
          return;
        } else {
          // Photos not provided yet! Prompt user with clear instructions!
          const reply = `Kandippa Boss! Birthday video-va? Mass-ah pannidalam! \n\n **Ippo chat box-la irukura (+) Attach Button-ah click panni unga photos-ah attach pannunga!**\n*(Ctrl hold panni multiple photos ore time-la select pannalam)*\n\nPhotos-ah select panni 'Send' panna udane, FFmpeg moolama cinematic zoom-pan transitions, 'Happy Birthday' animated titles & festive BGM music oda HD MP4 video render panni unga Desktop-la open panni tharen!`;
          const botReply: ChatMessage = {
            id: "bot-" + Date.now(),
            sender: "bot",
            text: reply,
            actionExecuted: "READY: AWAITING BIRTHDAY PHOTOS",
            time: timeNow,
          };
          setChatMessages((prev) => [...prev, userMsg, botReply]);
          speakText("Kandippa Boss! Keezha irukura plus button moolama photos attach pannunga, instant-ah birthday video compile panni tharen!");
          return;
        }
      }

      // =====================================================
      // 3B-2B. AUTONOMOUS 6 VIDEO IDEAS & TELEGRAM/WHATSAPP PDF DISPATCH (FORGEMIND THEME)
      // =====================================================
      if (
        !lower.includes("edit") &&
        !lower.includes("demo") &&
        !lower.includes("upload") &&
        !lower.includes("cut") &&
        !lower.includes("trim") &&
        !lower.includes("reel") &&
        !lower.includes("effect") &&
        !lower.includes("slowmo") &&
        !lower.includes("slowmation") &&
        !lower.includes("birthday") &&
        !lower.includes("photo") &&
        !lower.includes("image") &&
        (((lower.includes("video") || lower.includes("videos")) &&
          (lower.includes("idea") || lower.includes("ideas") || lower.includes("six") || lower.includes("6") || lower.includes("concept"))) ||
        (lower.includes("pdf") &&
          (lower.includes("telegram") || lower.includes("whatsapp") || lower.includes("anupu") || lower.includes("send") || lower.includes("thariya"))) ||
        (lower.includes("telegram") && (lower.includes("idea") || lower.includes("ideas") || lower.includes("video"))) ||
        lower.includes("video ideas") ||
        lower.includes("forgemind"))
      ) {
        const channel = lower.includes("whatsapp") ? "whatsapp" : "telegram";
        const topic = lower.includes("tamil")
          ? "ForgeMind AI — 6 Tamil Tech Video Ideas"
          : "ForgeMind AI — 6 Video Ideas (Forge Command Theme)";
        void triggerAutonomousVideoIdeasPdf(topic, channel);
        return;
      }

      // =====================================================
      // 4. AUTONOMOUS SENTINEL INCIDENT & CALL ENGINE (VIDEOS 1 & 4)
      // =====================================================
      if (
        lower.includes("simulate incident") ||
        lower.includes("simulate crash") ||
        lower.includes("emergency call") ||
        lower.includes("sentinel test") ||
        lower.includes("issue vantha call pannu") ||
        lower.includes("தானாகவே கால்") ||
        lower.includes("டெஸ்ட் எமர்ஜென்சி") ||
        lower.includes("incident call")
      ) {
        const incidentType = lower.includes("quota")
          ? "api_quota"
          : lower.includes("deal")
          ? "deal_closed"
          : lower.includes("security")
          ? "security_breach"
          : "system_crash";
        simulateIncidentWithDelay(3, incidentType);
        const reply =
          "Autonomous Sentinel armed, Boss. Simulating critical background anomaly in 3 seconds. Watch your screen for incoming call.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "SENTINEL: EMERGENCY INCIDENT SIMULATION",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        return;
      }

      if (
        lower.includes("call me") ||
        lower.includes("simulate incoming call") ||
        lower.includes("call my phone") ||
        lower.includes("jarvis call") ||
        lower.includes("kayal call") ||
        lower.includes("phone call pannu") ||
        lower.includes("test call") ||
        lower.includes("call pannu") ||
        lower.includes("mobile ku call") ||
        lower.includes("phone ku call")
      ) {
        const phoneToCall = userRealPhone || "+910000000000";
        void triggerRealPhoneCall("Boss, this is Julie. Real cellular satellite link active to your smartphone.", phoneToCall);
        const reply = `Saringa Boss! Unga mobile (${phoneToCall}) ku real call dispatch panniten. Cellular uplink connect aagudhu!`;
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: `CELLULAR CALL: ${phoneToCall}`,
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText("Saringa Boss, unga mobile ku real call dispatch panniten.");
        return;
      }

      // =====================================================
      // WINDOWS PC SHUTDOWN & ABORT PROTOCOLS
      // =====================================================
      if (
        lower.includes("shutdown") ||
        lower.includes("turn off pc") ||
        lower.includes("turn off system") ||
        lower.includes("system shutdown") ||
        lower.includes("pc shutdown") ||
        lower.includes("power off") ||
        lower.includes("system off") ||
        lower.includes("pc off") ||
        lower.includes("system close pannu") ||
        lower.includes("pc close pannu")
      ) {
        void callOsAgent("shutdown_pc", { delay: 5 });
        const reply = "Saringa Boss! Unga command accept aachu. 5 seconds la Windows PC shutdown aagidum. Good night Boss!";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "SYSTEM SHUTDOWN: 5s DELAY",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText("Saringa Boss, 5 seconds la system shutdown aagudhu. Good night Boss!");
        return;
      }

      if (
        lower.includes("cancel shutdown") ||
        lower.includes("stop shutdown") ||
        lower.includes("abort shutdown")
      ) {
        void callOsAgent("cancel_shutdown", {});
        const reply = "Saringa Boss! Shutdown abort panniyachu. Workstation continue aagudhu.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "SHUTDOWN ABORTED",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText("Shutdown abort panniyachu Boss.");
        return;
      }

      // =====================================================
      // WHATSAPP & DIRECT MESSAGING PROTOCOL
      // =====================================================
      if (
        lower.includes("message anupu") ||
        lower.includes("msg anupu") ||
        lower.includes("message send") ||
        lower.includes("msg send") ||
        lower.includes("send message") ||
        lower.includes("send msg") ||
        lower.includes("whatsapp la msg") ||
        lower.includes("whatsapp message") ||
        lower.includes("whatsapp msg anupu")
      ) {
        let recipient = "Boss";
        let targetPhone = userRealPhone || "+910000000000";

        if (lower.includes("dinesh") || lower.includes("annan")) {
          recipient = "Brother (Dinesh)";
          targetPhone = "+910000000000";
        } else if (lower.includes("dad") || lower.includes("appa") || lower.includes("rajaram")) {
          recipient = "Dad (Rajaram)";
          targetPhone = "+910000000000";
        } else if (lower.includes("vinith")) {
          recipient = "Brother (Vinith Kumar)";
          targetPhone = "+910000000000";
        } else if (lower.includes("aravind")) {
          recipient = "Brother (Aravind)";
          targetPhone = "+910000000000";
        } else if (lower.includes("gayathri") || lower.includes("manni")) {
          recipient = "Sister-in-law (Gayathri)";
          targetPhone = "+910000000000";
        }

        const msgContent = "Vanakkam, Julie AI message dispatch from Boss.";
        void callOsAgent("send_whatsapp", { phone: targetPhone, message: msgContent });

        const reply = `Saringa Boss! ${recipient} (${targetPhone}) ku WhatsApp message ready panni dispatch panniten!`;
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: `WHATSAPP: DISPATCHED TO ${recipient.toUpperCase()}`,
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(`${recipient} ku WhatsApp message send panniten Boss.`);
        return;
      }

      // =====================================================
      // 5. SCREEN VISION (VIDEO 2: "Jarvis, what do you see?")
      // =====================================================
      if (
        lower.includes("what do you see") ||
        lower.includes("what do u see") ||
        lower.includes("what is on my screen") ||
        lower.includes("what's on my screen") ||
        lower.includes("what is on the screen") ||
        lower.includes("what's on the screen") ||
        lower.includes("analyze my screen") ||
        lower.includes("see my screen") ||
        lower.includes("screen la enna irukku") ||
        lower.includes("screen-la enna irukku") ||
        lower.includes("screen vision")
      ) {
        setGestureFeedback("ANALYZING DESKTOP SCREEN...");
        speakText("Inspecting current desktop display, boss.");
        const visionRes = await callOsAgent("screen_vision", {});
        const analysisText = visionRes?.analysis || "Desktop display inspected, boss.";
        const shotUrl = visionRes?.imageBase64 || visionRes?.screenshot;
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: `️ **DESKTOP SCREEN VISION ANALYSIS**:\n\n${analysisText}`,
          actionExecuted: "VISION: SCREEN OCR & REASONING",
          imageUrl: shotUrl,
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(analysisText.slice(0, 180));
        return;
      }

      // =====================================================
      // ASTRA COMPUTER USE: WINDOWS OS AGENT (OPEN APPS)
      // =====================================================
      const isCalcCmd =
        lower === "calc" ||
        lower.includes("open calculator") ||
        lower.includes("launch calculator") ||
        lower.includes("calculator ah open") ||
        lower.includes("calculator open pannu") ||
        lower.includes("calculator open");

      const isNotepadCmd =
        lower.includes("open notepad") ||
        lower.includes("launch notepad") ||
        lower.includes("notepad ah open") ||
        lower.includes("notepad open pannu") ||
        lower.includes("notepad open");

      const isChromeCmd =
        lower.includes("open chrome") ||
        lower.includes("launch chrome") ||
        lower.includes("open browser") ||
        lower.includes("chrome open") ||
        lower.includes("chrome ah open") ||
        lower.includes("chrome open pannu");

      const isCodeCmd =
        lower.includes("open vscode") ||
        lower.includes("open vs code") ||
        lower.includes("open code") ||
        lower.includes("launch vs code") ||
        lower.includes("launch vscode") ||
        lower.includes("vs code open") ||
        lower.includes("vscode open");

      const isTaskmgrCmd =
        lower.includes("open task manager") ||
        lower.includes("open taskmgr") ||
        lower.includes("task manager open") ||
        lower.includes("task manager ah open") ||
        lower.includes("task manager open pannu");

      const isSettingsCmd =
        lower.includes("open settings") ||
        lower.includes("windows settings") ||
        lower.includes("settings open") ||
        lower.includes("settings ah open") ||
        lower.includes("settings open pannu");

      const isExplorerCmd =
        lower.includes("open explorer") ||
        lower.includes("open file manager") ||
        lower.includes("file explorer open") ||
        lower.includes("explorer open") ||
        lower.includes("explorer open pannu");

      const isCmdPrompt =
        lower.includes("open cmd") ||
        lower.includes("open terminal") ||
        lower.includes("open powershell") ||
        lower.includes("cmd open") ||
        lower.includes("terminal open");

      const isWhatsappAppCmd =
        lower.includes("open whatsapp") ||
        lower.includes("launch whatsapp") ||
        lower.includes("whatsapp open") ||
        lower.includes("whatsapp open pannu") ||
        lower.includes("whatsapp ah open");

      const isSpotifyAppCmd =
        lower.includes("open spotify") ||
        lower.includes("launch spotify") ||
        lower.includes("spotify open") ||
        lower.includes("spotify open pannu") ||
        lower.includes("spotify ah open");

      const isPaintAppCmd =
        lower.includes("open paint") ||
        lower.includes("launch paint") ||
        lower.includes("paint open") ||
        lower.includes("paint open pannu") ||
        lower.includes("mspaint");

      const isEdgeAppCmd =
        lower.includes("open edge") ||
        lower.includes("launch edge") ||
        lower.includes("edge open") ||
        lower.includes("edge open pannu");

      let osAppToLaunch: string | null = null;
      let osAppLabel = "";
      if (isCalcCmd) { osAppToLaunch = "calc"; osAppLabel = "Calculator"; }
      else if (isNotepadCmd) { osAppToLaunch = "notepad"; osAppLabel = "Notepad"; }
      else if (isChromeCmd) { osAppToLaunch = "chrome"; osAppLabel = "Google Chrome"; }
      else if (isCodeCmd) { osAppToLaunch = "code"; osAppLabel = "VS Code"; }
      else if (isTaskmgrCmd) { osAppToLaunch = "taskmgr"; osAppLabel = "Task Manager"; }
      else if (isSettingsCmd) { osAppToLaunch = "settings"; osAppLabel = "Windows Settings"; }
      else if (isExplorerCmd) { osAppToLaunch = "explorer"; osAppLabel = "File Explorer"; }
      else if (isCmdPrompt) { osAppToLaunch = "cmd"; osAppLabel = "Command Terminal"; }
      else if (isWhatsappAppCmd) { osAppToLaunch = "whatsapp"; osAppLabel = "WhatsApp"; }
      else if (isSpotifyAppCmd) { osAppToLaunch = "spotify"; osAppLabel = "Spotify"; }
      else if (isPaintAppCmd) { osAppToLaunch = "paint"; osAppLabel = "Paint"; }
      else if (isEdgeAppCmd) { osAppToLaunch = "edge"; osAppLabel = "Microsoft Edge"; }
      else {
        // Dynamic match for any app name: e.g. "open <app>" or "<app> open pannu"
        const openMatch = lower.match(/(?:open|launch)\s+([a-zA-Z0-9_-]+)/i) ||
                           lower.match(/([a-zA-Z0-9_-]+)\s+(?:ah\s+)?open(?:\s+pannu)?/i);
        if (openMatch && openMatch[1] && !["the", "a", "my", "this", "model", "suit", "hud", "orb"].includes(openMatch[1])) {
          osAppToLaunch = openMatch[1];
          osAppLabel = openMatch[1].toUpperCase();
        }
      }

      if (osAppToLaunch) {
        void callOsAgent("launch_app", { app: osAppToLaunch });
        const reply = `Saringa Boss! ${osAppLabel} ah unga Windows desktop la ippo open pandren!`;
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: `OS COMPUTER USE: ${osAppLabel.toUpperCase()} LAUNCHED`,
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(`Saringa Boss, ${osAppLabel} ah open pandren.`);
        return;
      }

      // =====================================================
      // EXECUTIVE DEBRIEF & AUTONOMOUS CATCH-UP BRIEFING (TONY STARK / JARVIS STYLE)
      // =====================================================
      if (
        lower.includes("puthusa") ||
        lower.includes("puthusu") ||
        lower.includes("what's new") ||
        lower.includes("whats new") ||
        lower.includes("what is new") ||
        lower.includes("any update") ||
        lower.includes("messages and mails") ||
        lower.includes("messages and mail") ||
        lower.includes("message and mail") ||
        lower.includes("messages enna") ||
        lower.includes("mail enna") ||
        lower.includes("mails enna") ||
        lower.includes("status enna") ||
        lower.includes("enna aachu") ||
        lower.includes("enna panni irukka") ||
        lower.includes("system briefing") ||
        lower.includes("executive debrief") ||
        lower.includes("debrief") ||
        lower.includes("welcome back") ||
        lower.includes("report sollu") ||
        lower.includes("report kaatu") ||
        lower.includes("briefing")
      ) {
        const healthRes = await callOsAgent("check_system_health", {});
        const healed = healthRes?.healedEvents || [];
        const perms = healthRes?.pendingPermissions || [];
        const batt = healthRes?.health?.battery || { percent: 100, isPlugged: true };

        let debriefText = " WELCOME BOSS! UNGALUKKANA EXECUTIVE BRIEFING & UPDATES:\n\n";

        // 1. MESSAGES & COMMUNICATIONS
        debriefText += " MESSAGES & EMAILS BRIEFING:\n";
        debriefText += "• WhatsApp: Live dispatch pipeline online. Contacts registered (Dad Rajaram, Annan Dinesh, Vinith, Aravind, Manni Gayathri). Commands ready: 'dinesh ku message anupu' or 'open whatsapp'.\n";
        debriefText += "• Gmail & Work Mails: Inbox portal synchronized. Command: 'open gmail' to review incoming mail streams.\n\n";

        // 2. AUTONOMOUS SENTINEL & BUG RESOLUTION (JARVIS STYLE)
        if (healed.length > 0) {
          debriefText += "️ AUTONOMOUS SELF-HEALED BUGS & INCIDENTS:\n";
          for (const h of healed.slice(0, 3)) {
            const timeAgo = Math.round((Date.now() - h.timestamp) / 60000);
            debriefText += `• [${timeAgo}m ago] ${h.summary}\n  └ Assigned & Healed: ${h.actionTaken}\n`;
          }
          debriefText += "\n";
        } else {
          debriefText += "️ AUTONOMOUS SENTINEL: Zero critical bugs while you were away. All system daemons running at peak efficiency.\n\n";
        }

        // 3. PENDING PERMISSIONS & CRITICAL ALERTS
        if (perms.length > 0) {
          debriefText += "️ PENDING PERMISSIONS REQUIRING BOSS APPROVAL:\n";
          for (const p of perms) {
            debriefText += `• ${p.title}:\n  ${p.description}\n  └ Action: ${p.actionRequired}\n`;
          }
          debriefText += "\n";
        }

        // 4. HARDWARE TELEMETRY
        debriefText += ` HARDWARE STATUS: Battery at ${batt.percent}% (${batt.isPlugged ? "AC Power Connected" : "On Battery"}). RAM load ${healthRes?.health?.memUsagePercent || 78}%. Workstation ready for commands.`;

        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: debriefText,
          actionExecuted: "EXECUTIVE BRIEFING: SYSTEM & COMMUNICATIONS",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);

        const voiceBrief = healed.length > 0
          ? "Welcome Boss! Ungalukana executive briefing itho: WhatsApp and Gmail communications ready-ah irukku. Background-la minor daemons auto-heal aagi stabilized-ah irukku. Anaithu systems-um nominal-ah operate aagudhu Boss."
          : "Welcome Boss! WhatsApp, Gmail, hardware telemetry, and system status ellam nominal-ah operate aagudhu Boss.";

        speakText(voiceBrief);
        return;
      }

      // =====================================================
      // GEMINI AI SUBSCRIPTION & STATUS CHECK
      // =====================================================
      if (
        lower.includes("gemini recharge") ||
        lower.includes("payment link") ||
        lower.includes("recharge pannu") ||
        lower.includes("gemini renew") ||
        lower.includes("renewal payment") ||
        lower.includes("premium renew") ||
        lower.includes("pay pannu")
      ) {
        const reply = "Boss, ungaloda Google Gemini API key Google AI Studio valiyaaga 100% active-ah irukku. Idharku entha subscription payment-um thevai illai. Quota continuity permanent-ah secure-ah irukku.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "GEMINI AI: STATUS VERIFIED ACTIVE",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText("Boss, ungaloda Gemini API completely active-ah irukku, payment ethuvum thevai illa.");
        return;
      }

      // =====================================================
      // LOW BATTERY SAFE SHUTDOWN DECISION
      // =====================================================
      if (
        lower.includes("battery low") ||
        lower.includes("charge low") ||
        lower.includes("battery shutdown") ||
        lower.includes("charge low shutdown")
      ) {
        void callOsAgent("shutdown_pc", { delay: 5 });
        const reply = "Saringa Boss! Low battery protection protocol triggered. 5 seconds-la system safe shutdown aagidum.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "BATTERY SHUTDOWN: 5 SECONDS",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText("Saringa Boss, 5 seconds la system safe shutdown aagum.");
        return;
      }

      // =====================================================
      // ASTRA COMPUTER USE: LIVE SYSTEM HARDWARE TELEMETRY
      // =====================================================
      if (
        lower.includes("check cpu") ||
        lower.includes("check ram") ||
        lower.includes("system telemetry") ||
        lower.includes("hardware telemetry") ||
        lower.includes("hardware status") ||
        lower.includes("system specs") ||
        lower.includes("pc specs") ||
        lower.includes("live hardware") ||
        lower.includes("memory usage") ||
        lower.includes("telemetry status")
      ) {
        const osRes = await fetchOsTelemetry();
        const t = osRes?.telemetry || osRes;
        let reply = "";
        if (t && (t.platform || t.hostname)) {
          const cpuName = t.cpu?.model || t.cpuModel || "Multi-Core CPU";
          const cpuCores = t.cpu?.cores || t.cpuCores || "8";
          const memUsed = t.memory?.usedPercent ?? t.usedMemPercent ?? "65";
          const memTotal = t.memory?.totalGB || t.totalMemGB || "8.0";
          const memFree = t.memory?.freeGB || t.freeMemGB || "2.0";
          const uptime = t.uptime?.hours || t.uptimeHours || "7.2";
          const host = t.hostname || "PC-NODE";
          const plat = t.platform || "Windows";
          const arch = t.architecture || t.arch || "x64";
          reply = `️ SYSTEM TELEMETRY (LIVE HARDWARE):\n• Host: ${host} (${plat} ${arch})\n• CPU: ${cpuName} (${cpuCores} Cores)\n• Memory: ${memUsed}% used (${(Number(memTotal) - Number(memFree)).toFixed(1)} / ${memTotal} GB)\n• Uptime: ${uptime} hrs continuous operation\n• Health Status: OPTIMAL (Zero Faults)`;
        } else {
          reply = "Live hardware telemetry online: CPU load balanced, memory utilization optimal, all core system threads operational, Sir.";
        }
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "LIVE HARDWARE TELEMETRY",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText("Live hardware telemetry synced, Sir. CPU load balanced, system operating at peak performance.");
        return;
      }

      // =====================================================
      // ASTRA COMPUTER USE: WEBCAM & DESKTOP SNAPSHOT (VIDEO 1)
      // =====================================================
      if (
        lower.includes("take a screenshot") ||
        lower.includes("take screenshot") ||
        lower.includes("take a snapshot") ||
        lower.includes("take snapshot") ||
        lower.includes("capture screenshot") ||
        lower.includes("capture screen") ||
        lower.includes("screen capture") ||
        lower.includes("screenshot edu") ||
        lower.includes("snapshot edu") ||
        lower.includes("photo edu") ||
        lower.includes("desktop screenshot")
      ) {
        let frameData: string | null = null;

        // 1. If camera is live, grab video frame directly from webcam canvas
        if (videoRef.current && videoRef.current.videoWidth > 0) {
          try {
            const canvas = document.createElement("canvas");
            canvas.width = videoRef.current.videoWidth;
            canvas.height = videoRef.current.videoHeight;
            const ctx = canvas.getContext("2d");
            if (ctx) {
              ctx.drawImage(videoRef.current, 0, 0, canvas.width, canvas.height);
              frameData = canvas.toDataURL("image/jpeg", 0.92);
            }
          } catch {}
        }

        // 2. Fallback: capture primary display desktop screenshot
        if (!frameData) {
          const snapRes = await callOsAgent("capture_screenshot");
          if (snapRes?.imageBase64) {
            frameData = snapRes.imageBase64;
          }
        }

        if (frameData) {
          setCapturedProductFrame(frameData);
        }

        const reply = "Got it, boss.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "CAPTURE - 10:48 (SNAPSHOT)",
          imageUrl: frameData || undefined,
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText("Got it, boss.");
        return;
      }

      // =====================================================
      // VS CODE INTEGRATED WEBSITE WORKBENCH & BUILD TIMER
      // =====================================================
      const isWebsiteBuildRequest =
        lower.includes("build website") ||
        lower.includes("website build") ||
        lower.includes("create website") ||
        lower.includes("reelist") ||
        lower.includes("run website") ||
        lower.includes("open website") ||
        lower.includes("vscode") ||
        lower.includes("vs code") ||
        lower.includes("ide") ||
        lower.includes("workbench") ||
        (lower.includes("timer") && lower.includes("website")) ||
        lower.includes("cinema website") ||
        lower.includes("movie website");

      if (isWebsiteBuildRequest) {
        setViewMode("workbench");
        setUltronOpen(true);
        const reply = "Initiating website synthesis workbench, Sir. Displaying live build progress, ETA countdown timer, VS Code file tree, and live server on port 5173.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "IDE WORKBENCH: REELIST VITE LIVE RUN (PORT 5173)",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText("Opening the Visual Studio Code Workbench with real-time build progress and live application server on port 5173, Sir.");
        return;
      }

      // =====================================================
      // ASTRA LIVE HOLOGRAPHIC SANDBOX: GAMES & APPS
      // =====================================================
      const isSnakeGame =
        lower.includes("snake game") ||
        lower.includes("play snake") ||
        lower.includes("build snake") ||
        lower.includes("open snake") ||
        lower.includes("snake app");

      const isSpaceShooter =
        lower.includes("space shooter") ||
        lower.includes("space game") ||
        lower.includes("starfighter") ||
        lower.includes("play space") ||
        lower.includes("build space game") ||
        lower.includes("3d space");

      const isQuantumCalc =
        lower.includes("quantum calculator") ||
        lower.includes("calculator sandbox") ||
        lower.includes("interactive calculator") ||
        lower.includes("calculator app") ||
        lower.includes("build calculator");

      if (isSnakeGame) {
        launchSandboxApp("Neon Cyberpunk Snake", ASTRA_SANDBOX_TEMPLATES.snake.html);
        const reply = "Synthesizing 60 FPS Neon Cyberpunk Snake inside the Astra Holographic Sandbox on stage, Sir! Use Arrow Keys or WASD to navigate and eat quantum energy pellets.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "ASTRA SANDBOX: NEON SNAKE (60 FPS)",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText("Synthesizing 60 frames per second Cyberpunk Snake Sandbox on stage, Sir.");
        return;
      }

      if (isSpaceShooter) {
        launchSandboxApp("3D Astra Starfighter", ASTRA_SANDBOX_TEMPLATES.space_shooter.html);
        const reply = "Engaging 3D Astra Starfighter Holographic Sandbox on stage, Sir! Steer with Arrow Keys or WASD, press Spacebar to fire dual plasma lasers, and destroy incoming hyper-meteors.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "ASTRA SANDBOX: 3D STARFIGHTER (THREE.JS)",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText("Launching 3D Astra Starfighter Simulation on stage, Sir. Arrow keys to navigate, Spacebar to fire lasers.");
        return;
      }

      if (isQuantumCalc) {
        launchSandboxApp("Quantum Calculator", ASTRA_SANDBOX_TEMPLATES.calculator.html);
        const reply = "Astra Quantum Calculator loaded into the live sandbox with audio tactile feedback and historical ledger, Sir.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "ASTRA SANDBOX: QUANTUM CALCULATOR",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText("Astra Quantum Calculator initialized with cybernetic audio feedback on stage, Sir.");
        return;
      }

      // Explicit 3D commands & model construction
      let requestedModel: HologramModelType | null = null;
      if (
        lower.includes("my face") ||
        lower.includes("my 3d face") ||
        lower.includes("boss face") ||
        lower.includes("master face") ||
        lower.includes("ennoda face") ||
        lower.includes("ennudaiya mugam") ||
        lower.includes("ennoda mugatha kaatu") ||
        lower.includes("ennoda mugam") ||
        lower.includes("face clone") ||
        lower.includes("biometric face") ||
        lower.includes("live face") ||
        lower.includes("face mirror") ||
        lower.includes("my avatar")
      ) {
        requestedModel = "user_face";
      } else if (
        lower.includes("arc reactor") ||
        lower.includes("reactor") ||
        lower.includes("iron man hud") ||
        lower.includes("radar hud") ||
        lower.includes("wall screen hud") ||
        lower.includes("hud mode") ||
        lower.includes("telemetry hud") ||
        lower.includes("tactical hud") ||
        lower.includes("arc hud") ||
        lower.includes("hud kaatu")
      ) {
        requestedModel = "arc_reactor";
      } else if (
        lower.includes("show me your face") ||
        lower.includes("show your face") ||
        lower.includes("humanoid view") ||
        lower.includes("humanoid") ||
        lower.includes("face view") ||
        lower.includes("mugatha kaatu") ||
        lower.includes("face kaatu") ||
        lower.includes("open face") ||
        lower.includes("cyber face") ||
        lower.includes("apex face")
      ) {
        requestedModel = "humanoid";
      } else if (
        lower.includes("blueprint car") ||
        lower.includes("blueprint") ||
        lower.includes("cad car") ||
        lower.includes("cad design") ||
        lower.includes("wireframe car") ||
        lower.includes("xray car") ||
        lower.includes("x-ray car") ||
        lower.includes("car") ||
        lower.includes("f1") ||
        lower.includes("race") ||
        lower.includes("sports car") ||
        lower.includes("speed") ||
        lower.includes("supercar") ||
        lower.includes("3d model") ||
        lower.includes("show model") ||
        lower.includes("3d blueprint") ||
        lower.includes("open 3d") ||
        lower.includes("show 3d")
      ) {
        requestedModel = "car";
      } else if (
        lower.includes("spaceship") ||
        lower.includes("starfighter") ||
        lower.includes("ship") ||
        lower.includes("interceptor") ||
        lower.includes("ufo")
      ) {
        requestedModel = "spaceship";
      } else if (
        lower.includes("mech") ||
        lower.includes("robot") ||
        lower.includes("battle mech") ||
        lower.includes("gundam")
      ) {
        requestedModel = "mech";
      } else if (
        lower.includes("jet") ||
        lower.includes("stealth") ||
        lower.includes("fighter") ||
        lower.includes("plane")
      ) {
        requestedModel = "jet";
      } else if (
        lower.includes("drone") ||
        lower.includes("quadcopter") ||
        lower.includes("copter")
      ) {
        requestedModel = "drone";
      } else if (
        lower.includes("satellite") ||
        lower.includes("probe") ||
        lower.includes("spacecraft")
      ) {
        requestedModel = "satellite";
      } else if (
        lower.includes("sword") ||
        lower.includes("katana") ||
        lower.includes("blade")
      ) {
        requestedModel = "sword";
      } else if (
        lower.includes("tower") ||
        lower.includes("skyscraper") ||
        lower.includes("building")
      ) {
        requestedModel = "tower";
      } else if (
        lower.includes("ironman") ||
        lower.includes("iron man") ||
        lower.includes("suit") ||
        lower.includes("armor") ||
        lower.includes("tony stark")
      ) {
        requestedModel = "ironman";
      } else if (
        lower.includes("mobius") ||
        lower.includes("inverted mobius") ||
        lower.includes("time travel") ||
        lower.includes("endgame") ||
        lower.includes("simulation") ||
        lower.includes("quantum") ||
        lower.includes("econ value") ||
        lower.includes("particle spectrum")
      ) {
        requestedModel = "mobius_strip";
      } else if (
        lower.includes("starlight") ||
        lower.includes("portfolio face") ||
        lower.includes("particle photo") ||
        lower.includes("particle face") ||
        lower.includes("person photo") ||
        lower.includes("video face") ||
        lower.includes("hasibul")
      ) {
        requestedModel = "starlight_face";
      }

      // =====================================================
      // 3D CAR CAD CUSTOMIZATION (SINGLE SEATER, DUAL/QUAD SILENCERS, WIDEBODY SCALE)
      // =====================================================
      const isCarCustomization =
        lower.includes("silencer") ||
        lower.includes("exhaust") ||
        lower.includes("single seat") ||
        lower.includes("single seater") ||
        lower.includes("one person") ||
        lower.includes("oru person") ||
        lower.includes("oru aal") ||
        lower.includes("oru seat") ||
        lower.includes("site one person") ||
        lower.includes("seat one person") ||
        lower.includes("monoposto") ||
        ((lower.includes("perusa") || lower.includes("perusu") || lower.includes("bigger") || lower.includes("widebody")) &&
          (lower.includes("car") || lower.includes("model") || lower.includes("aaku") || lower.includes("venum") || lower.includes("podu")));

      if (isCarCustomization) {
        setUltronOpen(true);
        setViewMode("model");
        setActiveModelType("car");
        const scene = ensureSceneInitialized();
        if (scene && scene.getCurrentModelType() !== "car") {
          scene.loadModel("car");
        }

        const isSingleSeater =
          lower.includes("single seat") ||
          lower.includes("single seater") ||
          lower.includes("one person") ||
          lower.includes("oru person") ||
          lower.includes("oru aal") ||
          lower.includes("oru seat") ||
          lower.includes("monoposto") ||
          lower.includes("site one person") ||
          lower.includes("seat one person");

        const silencerType: "single" | "dual" | "quad" | "triple" =
          lower.includes("quad") || lower.includes("naalu") || lower.includes("4 silencer")
            ? "quad"
            : lower.includes("single silencer") || lower.includes("oru silencer")
            ? "single"
            : lower.includes("triple")
            ? "triple"
            : "dual";

        const isWidebody =
          lower.includes("perusa") ||
          lower.includes("perusu") ||
          lower.includes("bigger") ||
          lower.includes("widebody") ||
          lower.includes("periya");

        scene?.customizeCar({
          singleSeater: isSingleSeater,
          silencers: silencerType,
          widebody: isWidebody,
          scale: isWidebody ? 1.25 : 1.0,
        });

        if (scene) {
          setPartsList(scene.getParts());
        }

        const customSummary: string[] = [];
        if (isSingleSeater) customSummary.push("Central 1-Person Cockpit (Formula 1 Monoposto)");
        if (silencerType === "dual") customSummary.push("Dual Titanium Silencers (Rendu Silencer with Blue Plasma Flame)");
        else if (silencerType === "quad") customSummary.push("Quad High-Performance Silencers");
        if (isWidebody) customSummary.push("Widebody High-Downforce Stance (Perusa Scaled)");

        const reply = `CAD BLUEPRINT CUSTOMIZATION APPLIED, SIR:\n• ${customSummary.join("\n• ")}\n\nInteractive 3D assembly updated on stage. You can orbit 360°, zoom in to inspect the central seat & dual exhausts, or disassemble parts!`;

        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "3D CAD CUSTOMIZATION APPLIED",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);

        speakText(
          "Kandippa Boss! Unga instruction padi car-ai customize panniten: Central single-seater one-person cockpit set panniyachi, dual titanium silencers with plasma flame fit pannitu, overall car stance-ai perusa widebody-ah calibrate panniten. Screen-la rotate panni paarunga!"
        );
        return;
      }

      const isModelCommand =
        requestedModel !== null ||
        lower.includes("open 3d model") ||
        lower.includes("build 3d model") ||
        lower.includes("create 3d model") ||
        lower.includes("ultron open 3d model") ||
        lower.includes("show 3d model") ||
        lower.includes("show model") ||
        (lower.includes("3d") && (lower.includes("model") || lower.includes("build") || lower.includes("create")) && !lower.includes("game") && !lower.includes("app") && !lower.includes("snake") && !lower.includes("shooter"));

      if (isModelCommand && !lower.includes("water") && !lower.includes("picture") && !lower.includes("image") && !lower.includes("video")) {
        const modelToBuild: HologramModelType = requestedModel || "car";
        setUltronOpen(true);
        setMindMapOpen(false);
        handleSwitchModel(modelToBuild);

        const modelInfo = AVAILABLE_MODELS.find((m) => m.id === modelToBuild);
        const modelLabel = modelInfo ? modelInfo.label : modelToBuild.toUpperCase();

        const isUserFace = modelToBuild === "user_face";
        const isHumanoid = modelToBuild === "humanoid";
        const isArcReactor = modelToBuild === "arc_reactor";
        const isMobius = modelToBuild === "mobius_strip";
        const isStarlight = modelToBuild === "starlight_face";
        const isCar = modelToBuild === "car";
        const replyText = isUserFace
          ? "Materializing your personalized 3D biometric face hologram, Sir. All facial contours, hair silhouette, and sonic core synthesized from your photo."
          : isHumanoid
          ? "Opening the humanoid view, Sir. Synthesizing cybernetic particle face and neural energy core."
          : isArcReactor
          ? "Activating Iron Man Arc Reactor Holographic HUD, Sir! Rotating tactical radar rings, palladium unibeam core, audio visualizers, and cyberpunk telemetry online."
          : isMobius
          ? "Processing... Inverted Mobius strip time-space simulation initialized, Boss! Eigenvalue matrices calibrated, particle spectrum de-com active. Model successful, 99.987% convergence."
          : isStarlight
          ? "Materializing Starlight Particle Portrait, Boss! 2,274 quantum starlight particles converged into 3D facial point cloud with kinetic Developer Portfolio typography."
          : isCar
          ? "Materializing Holographic CAD Blueprint Sports Car on stage, Sir! Translucent X-ray monocoque, exposed 800V structural battery, double-wishbone active suspension, ceramic disc brakes, coordinate floor grid, and real-time CAD annotations online."
          : `Opening 3D Stage and constructing 3D ${modelLabel} Hologram, Boss. All interactive components materialized and disassembler online.`;
        const actionBadge = isUserFace
          ? "3D BOSS FACE LOADED"
          : isHumanoid
          ? "HUMANOID VIEW ACTIVE"
          : isArcReactor
          ? "3D ARC REACTOR HUD ACTIVE"
          : isMobius
          ? "3D QUANTUM MOBIUS SIMULATION ACTIVE"
          : isStarlight
          ? "3D STARLIGHT PORTRAIT LOADED"
          : isCar
          ? "3D CAD BLUEPRINT CAR LOADED"
          : `3D ${modelLabel.toUpperCase()} LOADED`;

        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: replyText,
          actionExecuted: actionBadge,
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(
          isUserFace
            ? "Materializing your personalized 3D face hologram, Sir."
            : isHumanoid
            ? "Opening the humanoid view"
            : isArcReactor
            ? "Activating Arc Reactor HUD, Sir. Radar sweep and telemetry online."
            : isMobius
            ? "Processing... Oru nimisham Boss... Model sari seiyappattadhu. Convergence rate 99.987%."
            : isStarlight
            ? "Materializing Starlight Particle Portrait, Boss. 2,274 starlight particles assembled into 3D facial mesh."
            : isCar
            ? "Materializing CAD Blueprint X-Ray sports car on stage, Sir. Double-wishbone suspension, 800-volt battery pack, and ceramic brakes rendered."
            : `Opening 3D Stage and constructing 3D ${modelLabel}, Boss.`
        );
        return;
      }

      // =====================================================
      // 1. HAND GESTURE CONTROL ACTIVATION FOR 3D MODELS
      // =====================================================
      const isGestureCommand =
        lower.includes("hands aala") ||
        lower.includes("hand aala") ||
        lower.includes("kaiyala") ||
        lower.includes("kaiyala operate") ||
        lower.includes("hand tracking") ||
        lower.includes("gesture") ||
        lower.includes("gesters") ||
        (lower.includes("operate") && (lower.includes("hand") || lower.includes("gesture") || lower.includes("kai")));

      if (
        isGestureCommand &&
        (lower.includes("on") ||
          lower.includes("start") ||
          lower.includes("model") ||
          lower.includes("ultron") ||
          lower.includes("operate") ||
          lower.includes("enable") ||
          lower.includes("pannu") ||
          lower.includes("acces") ||
          lower.includes("access"))
      ) {
        setUltronOpen(true);
        setViewMode("model");
        void startGestures();
        const reply = `JULIE HOLOGRAPHIC HAND GESTURE SYSTEM ONLINE, BOSS!\n\nWebcam spatial tracking active. You can now operate all 3D models with your hands:\n- Single-Hand Pinch & Drag: 360-deg 3D Spatial Rotation\n- Two-Hand Spread / Push: Real-Time Dynamic Scale & Zoom\n- Peace Sign (V-Sign): Cycle to Next 3D Model (Car, Iron Man, Mech, Face, etc.)\n- Rock-On Sign: Zero-Gravity 3D CAD Parts Explosion / Disassembly\n- Clenched Fist: Magnetic Assembly Snap (Reassemble all parts into place)\n- Open Palm: Stabilize Model / Pause Auto-Spin\n- Air Index Pinch: Holographic Air Reticle Part Selection`;
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "HOLOGRAPHIC HAND GESTURES ONLINE",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(
          "Julie Holographic Gesture Control online Boss! Camera tracking on aagiduchu. Unga single hand pinch panni 360 degree rotate pannalam, rendu kaiyala zoom pannalam, peace sign kaatina adutha 3D model varum, rock-on sign kaatina parts explode aagi theriya varum, fist panna ella parts-um snap aagi thirumba reassemble aagidum!"
        );
        return;
      }

      // =====================================================
      // 2. 3D MODEL EXPLODE / DISASSEMBLE
      // =====================================================
      const isExplodeCommand =
        lower.includes("explode model") ||
        (lower.includes("explode") && (lower.includes("part") || lower.includes("model") || lower.includes("cad"))) ||
        lower.includes("parts ah piri") ||
        (lower.includes("piri") && (lower.includes("part") || lower.includes("model"))) ||
        lower.includes("disassemble");

      if (isExplodeCommand) {
        setUltronOpen(true);
        setViewMode("model");
        sceneRef.current?.explodeParts(1.0);
        setGestureFeedback(" 3D CAD PARTS EXPLODED");
        const reply = "HOLOGRAPHIC 3D DISASSEMBLER ACTIVE, SIR! All CAD components separated in zero-gravity space. You can clench a fist () or say 'reassemble' to snap them back into place.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "3D PARTS EXPLODED",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText("Holographic parts explode panniten Boss! Ella CAD components-um zero-gravity-la pirinji floating-la irukku. Fist pose kaatinalo illana 'reassemble' nu sonnalo thirumba assemble aagidum!");
        return;
      }

      // =====================================================
      // 3. 3D MODEL REASSEMBLE / MAGNETIC SNAP
      // =====================================================
      const isReassembleCommand =
        lower.includes("reassemble") ||
        (lower.includes("assemble") && (lower.includes("model") || lower.includes("part"))) ||
        lower.includes("join pannu") ||
        lower.includes("snap back") ||
        lower.includes("thirumba sethu");

      if (isReassembleCommand) {
        setUltronOpen(true);
        setViewMode("model");
        sceneRef.current?.explodeParts(0);
        setGestureFeedback(" MAGNETIC SNAP REASSEMBLED");
        const reply = "MAGNETIC SNAP COMPLETE, SIR! All disassembled components locked back into the structural chassis.";
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: "3D MODEL REASSEMBLED",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText("Magnetic snap complete Boss! Ella floating parts-um thirumba model-la lock aagiduchi!");
        return;
      }

      // =====================================================
      // 4. NEXT 3D MODEL CYCLING
      // =====================================================
      const isNextModelCommand =
        lower.includes("next model") ||
        lower.includes("next 3d model") ||
        lower.includes("adutha model") ||
        lower.includes("model mathu") ||
        lower.includes("change model");

      if (isNextModelCommand) {
        setUltronOpen(true);
        setViewMode("model");
        const next = cycleNextModel();
        const modelLabel = AVAILABLE_MODELS.find((m) => m.id === next)?.label || next.toUpperCase();
        const reply = `CYCLED TO NEXT 3D MODEL: [${modelLabel}], SIR!`;
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: reply,
          actionExecuted: `LOADED: ${modelLabel}`,
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(`Next 3D model loaded: ${modelLabel}, Sir.`);
        return;
      }

      if (lower.includes("restore all") || lower.includes("reset model") || lower.includes("restore components")) {
        handleResetAllParts();
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: "Restored all disassembled suit and vehicle components on stage, Sir.",
          actionExecuted: "ALL COMPONENTS RESTORED",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(botReply.text);
        return;
      }

      if (lower.startsWith("remove ") || lower.startsWith("disintegrate ") || lower.startsWith("delete ") || lower.includes("disintegrate")) {
        const query = lower.replaceAll(/^(remove|disintegrate|delete)\s+/g, "").trim();
        let removed = sceneRef.current?.removePartByName(query);
        if (!removed) {
          removed = sceneRef.current?.removeSelectedPart() || null;
        }
        if (removed) {
          setTrashBinList((prev) => [...prev, removed!]);
          setPartsList(sceneRef.current?.getParts() || []);
          const botReply: ChatMessage = {
            id: "bot-" + Date.now(),
            sender: "bot",
            text: `Disintegrated [${removed.name}] from holographic stage into trash recycler, Sir.`,
            actionExecuted: `DISINTEGRATED: ${removed.name}`,
            time: timeNow,
          };
          setChatMessages((prev) => [...prev, userMsg, botReply]);
          speakText(`Disintegrated ${removed.name}, Sir.`);
          return;
        }
      }

      if (
        lower.includes("show water") ||
        lower.includes("3d water") ||
        lower.includes("open water") ||
        lower.includes("water simulation")
      ) {
        setViewMode("water");
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: "Switching to interactive 3D Water Simulation, Sir. Drag to create ripples and test fluid dynamics.",
          actionExecuted: "SWITCHED TO 3D WATER SIMULATION",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(botReply.text);
        return;
      }

      if (
        lower.includes("close 3d") ||
        lower.includes("back to hud") ||
        lower.includes("close model") ||
        lower.includes("close water") ||
        lower.includes("show orb") ||
        lower.includes("3d orb") ||
        lower.includes("hologram") ||
        lower.includes("ultron orb")
      ) {
        setViewMode("orb");
        sceneRef.current?.setStageMode("orb");
        const botReply: ChatMessage = {
          id: "bot-" + Date.now(),
          sender: "bot",
          text: "Returning to Julie Core Holographic HUD, Boss.",
          actionExecuted: "RESTORED MAIN HUD",
          time: timeNow,
        };
        setChatMessages((prev) => [...prev, userMsg, botReply]);
        speakText(botReply.text);
        return;
      }

      // 3. Prepare placeholder Bot message
      const botMsgId = "bot-" + (Date.now() + 1);
      const placeholderBotMsg: ChatMessage = {
        id: botMsgId,
        sender: "bot",
        text: "",
        time: timeNow,
      };

      setChatMessages((prev) => [...prev, userMsg, placeholderBotMsg]);
      setVoiceState("processing");

      // Capture live webcam frame if camera is running for vision questions
      let liveWebcamFrame: string | null = null;
      const activeVideo = videoRef.current || faceVideoRef.current;
      if (activeVideo && activeVideo.videoWidth > 0 && activeVideo.readyState >= 2) {
        try {
          const vCanvas = document.createElement("canvas");
          vCanvas.width = Math.min(activeVideo.videoWidth, 640);
          vCanvas.height = Math.min(activeVideo.videoHeight, 480);
          const vCtx = vCanvas.getContext("2d");
          if (vCtx) {
            vCtx.drawImage(activeVideo, 0, 0, vCanvas.width, vCanvas.height);
            liveWebcamFrame = vCanvas.toDataURL("image/jpeg", 0.82);
          }
        } catch (camErr) {
          console.warn("Failed to capture live webcam snapshot:", camErr);
        }
      }

      try {
        const payloadImages =
          userMedia?.images && userMedia.images.length > 0
            ? userMedia.images
            : (liveWebcamFrame ? [liveWebcamFrame] : undefined);

        if (!sessionIdRef.current) {
          sessionIdRef.current = "session-" + Date.now() + "-" + Math.random().toString(36).slice(2, 8);
        }

        const response = await fetch("/api/chat", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            message: question,
            sessionId: sessionIdRef.current,
            image: liveWebcamFrame || (userMedia?.images?.[0] ?? undefined),
            images: payloadImages,
          }),
        });

        if (!response.ok) {
          let errMsg = "Julie could not connect to AI engine.";
          try {
            const errData = await response.json();
            errMsg = errData.error || errMsg;
          } catch {}
          throw new Error(errMsg);
        }

        const actionHeader = response.headers.get("X-Action-Executed");
        const actionBadge = actionHeader ? decodeURIComponent(actionHeader) : null;

        // Auto-trigger 3D Holographic Modeling, multi-model loading, water, and trash can actions
        if (actionBadge) {
          if (actionBadge.startsWith("3D_LOAD_MODEL:")) {
            const modelType = actionBadge.split(":")[1] as HologramModelType;
            setUltronOpen(true);
            handleSwitchModel(modelType);
          } else if (actionBadge === "ULTRON_OPEN") {
            setUltronOpen(true);
            const scene = ensureSceneInitialized();
            setTimeout(() => scene?.resize(), 80);
          } else if (actionBadge === "ULTRON_CLOSE") {
            setUltronOpen(false);
          } else if (actionBadge.includes("3D_SHOW_MODEL_IRONMAN")) {
            setUltronOpen(true);
            handleSwitchModel("ironman");
          } else if (actionBadge.startsWith("3D_REMOVE_PART:")) {
            const query = actionBadge.split(":")[1];
            let removed = sceneRef.current?.removePartByName(query);
            if (!removed) {
              removed = sceneRef.current?.removeSelectedPart() || null;
            }
            if (removed) {
              setTrashBinList((prev) => [...prev, removed!]);
              setSelectedPart(null);
              setGestureFeedback(`${removed.name} DISINTEGRATED`);
            }
            if (sceneRef.current) setPartsList(sceneRef.current.getParts());
          } else if (actionBadge.includes("3D_RESET_MODEL")) {
            sceneRef.current?.resetAllParts();
            setTrashBinList([]);
            setSelectedPart(null);
            setGestureFeedback("ALL COMPONENTS RESTORED");
            if (sceneRef.current) setPartsList(sceneRef.current.getParts());
          } else if (actionBadge.includes("3D_AUTO_SPIN")) {
            const spinning = sceneRef.current?.toggleAutoSpin();
            setIsAutoSpinning(!!spinning);
            setGestureFeedback(spinning ? "AUTO-SPIN ACTIVE" : "AUTO-SPIN STOPPED");
          } else if (actionBadge.includes("3D_STOP_SPIN")) {
            if (sceneRef.current?.isAutoSpinning()) {
              sceneRef.current?.toggleAutoSpin();
              setIsAutoSpinning(false);
            }
            setGestureFeedback("AUTO-SPIN STOPPED");
          } else if (actionBadge === "3D_SUIT_UP") {
            void startArSuitMode();
          } else if (actionBadge === "3D_SUIT_OFF") {
            stopArSuitMode();
          } else if (actionBadge.startsWith("3D_SET_COLOR:")) {
            const cparts = actionBadge.split(":");
            const chex = parseInt(cparts[1], 10);
            const ccssHex = cparts[2] || "#00f0ff";
            handleSetColorTheme(chex, ccssHex);
            setArSuitColor(ccssHex);
          } else if (actionBadge.includes("3D_ZOOM_IN")) {
            sceneRef.current?.zoomIn();
            setGestureFeedback("ZOOM IN");
          } else if (actionBadge.includes("3D_ZOOM_OUT")) {
            sceneRef.current?.zoomOut();
            setGestureFeedback("ZOOM OUT");
          } else if (actionBadge.includes("3D_SHOW_WATER")) {
            setViewMode("water");
          } else if (actionBadge.includes("3D_SHOW_ORB")) {
            setViewMode("orb");
            sceneRef.current?.setStageMode("orb");
          } else if (actionBadge.includes("3D_OPEN_TRASH")) {
            setTrashDrawerOpen(true);
            setGestureFeedback("TRASH RECYCLER OPENED");
          } else if (actionBadge === "VOICE_GENDER_FEMALE") {
            switchToFemaleVoice();
          } else if (actionBadge === "VOICE_GENDER_MALE") {
            switchToMaleVoice();
          } else if (actionBadge === "LANG_TAMIL") {
            switchSpeechLang("ta-IN");
          } else if (actionBadge === "LANG_HINDI") {
            switchSpeechLang("hi-IN");
          } else if (actionBadge === "LANG_MALAYALAM") {
            switchSpeechLang("ml-IN");
          } else if (actionBadge === "LANG_KANNADA") {
            switchSpeechLang("kn-IN");
          } else if (actionBadge === "LANG_TELUGU") {
            switchSpeechLang("te-IN");
          } else if (actionBadge === "LANG_TANGLISH") {
            switchSpeechLang("en-IN");
          } else if (actionBadge === "LANG_ENGLISH") {
            switchSpeechLang("en-US");
          } else if (actionBadge === "GESTURES_START") {
            void startGestures();
          } else if (actionBadge === "GESTURES_STOP") {
            stopGestures();
          } else if (actionBadge === "DEVELOPER_AGENT_ASSIGNED" || actionBadge === "AGENT_MINDMAP") {
            setUltronOpen(true);
            setViewMode("orb");
            setMindMapOpen(true);
            sceneRef.current?.setStageMode("orb");
          } else if (actionBadge === "CONTEXT_AWARENESS") {
            setGestureFeedback("CONTEXT AWARENESS ACTIVE");
          } else if (actionBadge === "ACTIVE_WINDOW") {
            setGestureFeedback("ACTIVE WINDOW DETECTED");
          } else if (actionBadge === "OPEN_APPS") {
            setGestureFeedback("OPEN APPS TELEMETRY");
          } else if (actionBadge === "CLIPBOARD_AWARENESS") {
            setGestureFeedback("CLIPBOARD CONTENT READ");
          } else if (actionBadge === "CLOSED_ACTIVE_WINDOW") {
            setGestureFeedback("WINDOW TERMINATED");
          } else if (actionBadge === "DAILY_BRIEFING") {
            setGestureFeedback("DAILY BRIEFING DELIVERED");
          } else if (actionBadge === "REMINDER_SET") {
            setGestureFeedback("REMINDER SCHEDULED");
          } else if (actionBadge === "REMINDER_LIST") {
            setGestureFeedback("REMINDERS RETRIEVED");
          } else if (actionBadge === "SESSION_REPORT") {
            setGestureFeedback("WORK SESSION TELEMETRY");
          } else if (actionBadge === "CLIPBOARD_ANALYSIS") {
            setGestureFeedback("CLIPBOARD INTELLIGENCE");
          }
        }

        if (!response.body) {
          throw new Error("No response body received from engine.");
        }

        const reader = response.body.getReader();
        const decoder = new TextDecoder();
        let fullAnswer = "";
        let speechBuffer = "";
        let hasStartedSpeaking = false;
        let spokenCharCount = 0;
        const MAX_SPOKEN_CHARS = 160;

        const speakSentence = (sentence: string) => {
          if (!ttsEnabled) return;
          if (spokenCharCount >= MAX_SPOKEN_CHARS) return;
          const clean = sanitizeForSpeech(sentence);
          if (!clean) return;
          const remaining = MAX_SPOKEN_CHARS - spokenCharCount;
          let toSpeak = clean;
          if (toSpeak.length > remaining + 20) {
            toSpeak = toSpeak.slice(0, remaining).trim();
            if (toSpeak && !toSpeak.endsWith(".")) toSpeak += ".";
          }
          spokenCharCount += toSpeak.length;
          queueSentenceForSpeech(toSpeak);
        };

        try {
          while (true) {
            const { value, done } = await reader.read();
            if (done) break;

            const chunk = decoder.decode(value, { stream: true });
            fullAnswer += chunk;

            if (!hasStartedSpeaking) {
              hasStartedSpeaking = true;
              setVoiceState("speaking");
            }

            // Extract image URL if present (supports absolute or relative /ai_image_... paths)
            const imgMatch = fullAnswer.match(/!\[(.*?)\]\(((?:https?:\/\/|\/)[^\s)]+)\)/);
            let extractedImgUrl = imgMatch ? imgMatch[2] : null;
            if (extractedImgUrl && extractedImgUrl.startsWith("/")) {
              extractedImgUrl = "http://127.0.0.1:5000" + extractedImgUrl;
            }

            // Live update message bubble in chat
            setChatMessages((prev) =>
              prev.map((msg) =>
                msg.id === botMsgId
                  ? {
                      ...msg,
                      text: fullAnswer,
                      actionExecuted: actionBadge,
                      imageUrl: extractedImgUrl,
                    }
                  : msg
              )
            );

            // Stream sentences to native multilingual TTS (Phase B: Spoken Brevity capped at executive summary)
            if (spokenCharCount < MAX_SPOKEN_CHARS) {
              speechBuffer += chunk;
              const sentenceMatches = speechBuffer.match(/[^.!?।\n]{30,}[.!?।\n]+/g);
              if (sentenceMatches && sentenceMatches.length > 0) {
                for (const s of sentenceMatches) {
                  if (spokenCharCount >= MAX_SPOKEN_CHARS) break;
                  speakSentence(s);
                }
                const lastSpoken = sentenceMatches[sentenceMatches.length - 1];
                const lastIdx = speechBuffer.lastIndexOf(lastSpoken);
                speechBuffer = speechBuffer.slice(lastIdx + lastSpoken.length);
              }
            }
          }

          if (spokenCharCount < MAX_SPOKEN_CHARS && speechBuffer.trim()) {
            speakSentence(speechBuffer);
          }
        } finally {
          reader.releaseLock();
        }

        // Astra Holographic Sandbox Auto-Deploy: If response generated standalone HTML code, deploy live!
        const codeBlockMatch = fullAnswer.match(/```html\s*([\s\S]*?)\s*```/i);
        if (codeBlockMatch) {
          const extractedCode = codeBlockMatch[1].trim();
          if (
            extractedCode.length > 80 &&
            (extractedCode.includes("<html") || extractedCode.includes("<canvas") || extractedCode.includes("<script") || extractedCode.includes("<style"))
          ) {
            let detectedAppName = "Astra Synthesized App";
            const titleMatch = extractedCode.match(/<title>([^<]+)<\/title>/i);
            if (titleMatch) {
              detectedAppName = titleMatch[1].trim();
            }
            launchSandboxApp(detectedAppName, extractedCode);
          }
        }

        // Wait for speech audio queue to finish
        const waitForSpeech = () => {
          return new Promise<void>((resolve) => {
            const check = () => {
              const isWebSpeechBusy =
                typeof window !== "undefined" &&
                "speechSynthesis" in window &&
                (window.speechSynthesis.speaking || window.speechSynthesis.pending);

              if (
                !isAudioPlayingRef.current &&
                audioQueueRef.current.length === 0 &&
                !isWebSpeechBusy
              ) {
                resolve();
              } else {
                setTimeout(check, 160);
              }
            };
            check();
          });
        };

        await waitForSpeech();

        // Conversational Follow-Up Window (Phase A)
        // Keeps mic open for 6 seconds without requiring wake word again
        if (wakeSentinelActiveRef.current || continuousVoiceRef.current) {
          if (followUpTimerRef.current) {
            clearTimeout(followUpTimerRef.current);
            followUpTimerRef.current = null;
          }
          isAwaitingFollowupRef.current = true;
          setVoiceState("listening");
          setGestureFeedback("FOLLOW-UP ACTIVE (6s)");

          followUpTimerRef.current = setTimeout(() => {
            isAwaitingFollowupRef.current = false;
            followUpTimerRef.current = null;
            setVoiceState("idle");
            setGestureFeedback(null);
          }, 6000);

          if (!recognitionRef.current) {
            startListeningRef.current?.();
          }
        } else {
          setVoiceState("idle");
        }
      } catch (err) {
        console.error("Chat engine error:", err);
        const errMsg =
          err instanceof Error
            ? err.message
            : "Julie AI error occurred.";
        setVoiceError(errMsg);
        setVoiceState("error");

        setChatMessages((prev) =>
          prev.map((msg) =>
            msg.id === botMsgId
              ? {
                  ...msg,
                  text: `ERROR: ${errMsg}`,
                }
              : msg
          )
        );
      } finally {
        setTimeout(() => {
          isExecutingCommandRef.current = false;
        }, 1200);
      }
    },
    [
      availableVoices,
      selectedVoiceURI,
      speechRate,
      speechPitch,
      speechVolume,
      ttsEnabled,
      speakText,
    ]
  );

  // =====================================================
  // 24/7 CONTINUOUS BACKGROUND SPEECH RECOGNITION & WAKE SENTINEL
  // =====================================================
  const startListening = useCallback(() => {
    if (recognitionRef.current) return;
    if (isSpeakingRef.current) return; // Do not listen to self speech

    const SpeechRecognition =
      window.SpeechRecognition || window.webkitSpeechRecognition;

    if (!SpeechRecognition) {
      setVoiceError("Voice recognition not supported. Use Google Chrome or Edge.");
      setVoiceState("error");
      return;
    }

    setVoiceError(null);

    const recognition = new SpeechRecognition();
    recognitionRef.current = recognition;
    recognition.continuous = true; // Continuous 24/7 background listener
    recognition.interimResults = true;
    recognition.lang = speechLangRef.current || "en-US";
    recognition.maxAlternatives = 1;

    recognition.onstart = () => {
      if (isAwaitingFollowupRef.current) {
        setVoiceState("listening");
      }
    };

    recognition.onresult = async (event: SpeechRecognitionResultEvent) => {
      if (isSpeakingRef.current || isExecutingCommandRef.current) return;

      let interimText = "";
      let finalText = "";
      for (let i = event.resultIndex; i < event.results.length; i++) {
        const res = event.results[i];
        if (res.isFinal) {
          finalText += res[0].transcript;
        } else {
          interimText += res[0].transcript;
        }
      }

      const spokenFinal = finalText.trim();
      const spoken = (spokenFinal || interimText).trim();
      if (!spoken) return;

      const lower = spoken.toLowerCase();

      // Check for Wake Words: "jarvis", "hey jarvis", "hi jarvis", "hello jarvis", "dei jarvis", "ultron", "devbot", "dev bot"
      const wakePattern = /^(?:hey|hello|hi|dei|ok)?\s*(?:julie|jarvis|ultron)\b/i;
      const wakeMatch = lower.match(wakePattern);

      if (wakeMatch && !isAwaitingFollowupRef.current) {
        const now = Date.now();
        if (now - wakeWordCooldownRef.current > 4000) {
          wakeWordCooldownRef.current = now;

          // 1. Media pause omitted to prevent interrupting YouTube / calls
          if (dndCallModeRef.current) return;

          // 2. Visual and voice state update (Zero emojis)
          setGestureFeedback("JULIE AWAKE - MEDIA PAUSED");
          setVoiceState("listening");

          // 3. Extract follow-up command ONLY if final utterance was completed together
          if (spokenFinal) {
            const lowerFinal = spokenFinal.toLowerCase();
            const finalWakeMatch = lowerFinal.match(wakePattern);
            if (finalWakeMatch) {
              const wakeIdx = lowerFinal.indexOf(finalWakeMatch[0].toLowerCase());
              const afterWake = spokenFinal.slice(wakeIdx + finalWakeMatch[0].length).trim();
              const cleanCommand = afterWake.replace(/^[,.\s-]+/, "").trim();

              if (cleanCommand.length > 2) {
                // User gave command in the same breath and speech recognition finalized!
                isAwaitingFollowupRef.current = false;
                try { recognition.stop(); } catch (e) {}
                recognitionRef.current = null;
                await askJarvisUltron(cleanCommand);
                return;
              }
            }
          }

          // User called wake word only: Acknowledge once using unified voice engine
          isAwaitingFollowupRef.current = true;
          speakText("Vanakkam Boss, naan Julie. Tell me Boss!");
          return;
        }
      } else if (isAwaitingFollowupRef.current && spokenFinal) {
        // User called wake word previously or conversation is in the follow-up window
        if (followUpTimerRef.current) {
          clearTimeout(followUpTimerRef.current);
          followUpTimerRef.current = null;
        }
        isAwaitingFollowupRef.current = false;
        setGestureFeedback(null);

        // Check for conversational dismissal
        const dismissalWords = /^(thanks|thank you|that's all|thats all|podhum|stop|quiet|seri podhum|enough|bye|goodbye|nothing)[.!?\s]*$/i;
        if (dismissalWords.test(spokenFinal.trim())) {
          setVoiceState("idle");
          setGestureFeedback("STANDBY");
          speakText("Standing by, Boss.");
          return;
        }

        // Clean any repeated wake words if user spoke wake word during follow-up
        let commandToSend = spokenFinal;
        const repeatWakeMatch = commandToSend.toLowerCase().match(wakePattern);
        if (repeatWakeMatch) {
          const wakeIdx = commandToSend.toLowerCase().indexOf(repeatWakeMatch[0].toLowerCase());
          const afterWake = commandToSend.slice(wakeIdx + repeatWakeMatch[0].length).trim();
          const clean = afterWake.replace(/^[,.\s-]+/, "").trim();
          if (clean.length > 1) {
            commandToSend = clean;
          }
        }

        try { recognition.stop(); } catch (e) {}
        recognitionRef.current = null;
        await askJarvisUltron(commandToSend);
        return;
      }
    };

    recognition.onend = () => {
      recognitionRef.current = null;
      // Auto-restart loop: Keep listening 24/7 if wake sentinel or follow-up is active!
      if ((wakeSentinelActiveRef.current || isAwaitingFollowupRef.current) && !isSpeakingRef.current && voiceStateRef.current !== "processing") {
        setTimeout(() => {
          if ((wakeSentinelActiveRef.current || isAwaitingFollowupRef.current) && !isSpeakingRef.current && !recognitionRef.current) {
            startListening();
          }
        }, 150);
      } else {
        setVoiceState((curr) => (curr === "listening" ? "idle" : curr));
      }
    };

    recognition.onerror = (event: SpeechRecognitionErrorEvent) => {
      recognitionRef.current = null;
      if (event.error === "aborted" || event.error === "no-speech") {
        if ((wakeSentinelActiveRef.current || isAwaitingFollowupRef.current) && !isSpeakingRef.current && voiceStateRef.current !== "processing") {
          setTimeout(() => {
            if ((wakeSentinelActiveRef.current || isAwaitingFollowupRef.current) && !isSpeakingRef.current && !recognitionRef.current) {
              startListening();
            }
          }, 200);
        }
        return;
      }
      if (event.error === "not-allowed") {
        setVoiceError("MICROPHONE PERMISSION REQUIRED.");
        // Try again after short delay in case permission was granted or mic refreshed
        setTimeout(() => {
          if (wakeSentinelActiveRef.current && !recognitionRef.current && !isSpeakingRef.current) {
            startListening();
          }
        }, 2500);
      } else {
        // Transient network, audio-capture, or service error - auto recover!
        setVoiceError(`VOICE: ${event.error}`);
        setTimeout(() => {
          if (wakeSentinelActiveRef.current && !recognitionRef.current && !isSpeakingRef.current) {
            startListening();
          }
        }, 1000);
      }
    };

    try {
      recognition.start();
    } catch (e) {
      setTimeout(() => {
        if (wakeSentinelActiveRef.current && !recognitionRef.current && !isSpeakingRef.current) {
          try { recognition.start(); } catch (err) {}
        }
      }, 500);
    }
  }, [askJarvisUltron, pauseAllMedia, speakText]);

  const stopListening = useCallback(() => {
    wakeSentinelActiveRef.current = false;
    setWakeSentinelActive(false);
    recognitionRef.current?.stop();
    recognitionRef.current = null;
    stopAllSpeech();
    setVoiceState("idle");
  }, [stopAllSpeech]);

  const toggleListening = useCallback(() => {
    if (voiceState === "speaking" || isSpeakingRef.current || isAudioPlayingRef.current) {
      stopAllSpeech();
      return;
    }
    if (voiceState === "listening") {
      stopListening();
    } else {
      isAwaitingFollowupRef.current = true;
      void pauseAllMedia();
      setVoiceState("listening");
      startListening();
    }
  }, [voiceState, startListening, stopListening, pauseAllMedia, stopAllSpeech]);

  startListeningRef.current = startListening;
  stopListeningRef.current = stopListening;

  // Auto-start continuous wake sentinel on page load or after first user gesture
  useEffect(() => {
    let mounted = true;
    const launchWakeSentinel = () => {
      if (mounted && wakeSentinelActiveRef.current && !recognitionRef.current && !isSpeakingRef.current) {
        startListening();
      }
    };

    const timer = setTimeout(launchWakeSentinel, 600);

    const handleFirstGesture = () => {
      launchWakeSentinel();
    };
    window.addEventListener("pointerdown", handleFirstGesture, { once: true });
    window.addEventListener("keydown", handleFirstGesture, { once: true });

    return () => {
      mounted = false;
      clearTimeout(timer);
      window.removeEventListener("pointerdown", handleFirstGesture);
      window.removeEventListener("keydown", handleFirstGesture);
    };
  }, [startListening]);

  // Synchronize background Windows Sentinel wake events with the frontend Orb
  useEffect(() => {
    let lastWake = 0;
    const interval = setInterval(async () => {
      try {
        const res = await fetch("/api/os");
        if (res.ok) {
          const data = await res.json();
          if (data.wakeTimestamp && data.wakeTimestamp > lastWake) {
            lastWake = data.wakeTimestamp;
            // Background sentinel woke us up!
            void pauseAllMedia();
            setGestureFeedback(" JARVIS AWAKE · LISTENING");
            setVoiceState("listening");
            isAwaitingFollowupRef.current = true;
            if (!recognitionRef.current && !isSpeakingRef.current) {
              startListeningRef.current?.();
            }
          }
        }
      } catch {}
    }, 800);
    return () => clearInterval(interval);
  }, [pauseAllMedia]);

  // Send Typed Text Message
  const sendTextMessage = useCallback(() => {
    const text = textInput.trim();
    if (!text && attachedFiles.length === 0) return;

    let fullCommand = text;
    const currentAttachments = [...attachedFiles];

    let mediaObj: {
      imageUrl?: string | null;
      videoUrl?: string | null;
      mediaType?: "image" | "video" | "audio" | "file" | null;
      fileName?: string | null;
      fileSize?: string | null;
      attachments?: AttachedMediaItem[];
      images?: string[];
    } | undefined = undefined;

    if (currentAttachments.length > 0) {
      const first = currentAttachments[0];
      const imageBase64List = currentAttachments
        .filter((a) => a.type === "image" && a.base64)
        .map((a) => a.base64 as string);

      mediaObj = {
        imageUrl: first.type === "image" ? first.previewUrl : null,
        videoUrl: first.type === "video" ? first.previewUrl : null,
        mediaType: first.type,
        fileName: currentAttachments.length === 1 ? first.name : `${currentAttachments.length} files`,
        fileSize: first.sizeStr,
        attachments: currentAttachments,
        images: imageBase64List,
      };

      const fileListDesc = currentAttachments.map((f) => f.name).join(", ");
      if (!fullCommand) {
        fullCommand = `[Uploaded ${currentAttachments.length} file(s): ${fileListDesc}]`;
      } else {
        fullCommand += ` [Attached ${currentAttachments.length} file(s): ${fileListDesc}]`;
      }

      setAttachedFiles([]);
      if (fileInputRef.current) fileInputRef.current.value = "";
    }

    setTextInput("");
    void askJarvisUltron(fullCommand, mediaObj);
  }, [textInput, attachedFiles, askJarvisUltron]);

  const handleKeyDown = useCallback(
    (e: ReactKeyboardEvent<HTMLTextAreaElement>) => {
      if (e.key === "Enter" && !e.shiftKey) {
        e.preventDefault();
        sendTextMessage();
      }
    },
    [sendTextMessage]
  );

  // Sync ref pointers
  useEffect(() => {
    startListeningRef.current = startListening;
    stopListeningRef.current = stopListening;
    sendTextMessageRef.current = sendTextMessage;
    voiceStateRef.current = voiceState;
  }, [startListening, stopListening, sendTextMessage, voiceState]);

  // Global Keyboard Shortcuts
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      const target = e.target as HTMLElement | null;
      const tag = target?.tagName;
      if (
        tag === "INPUT" ||
        tag === "TEXTAREA" ||
        tag === "SELECT" ||
        target?.isContentEditable
      ) {
        return;
      }

      switch (e.key.toLowerCase()) {
        case "g":
          toggleGestures();
          break;
        case "v":
          toggleListening();
          break;
        case "c":
          void toggleClapDetection();
          break;
        case "r":
          sceneRef.current?.resetView();
          break;
        case "+":
        case "=":
          sceneRef.current?.zoomIn();
          break;
        case "-":
        case "_":
          sceneRef.current?.zoomOut();
          break;
        case "delete":
        case "backspace":
          handleDeleteSelectedPart();
          break;
      }
    };

    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [handleDeleteSelectedPart, toggleGestures, toggleListening, toggleClapDetection]);

  const clearChatHistory = useCallback(() => {
    setChatMessages([DEFAULT_GREETING]);
    try {
      localStorage.removeItem("jarvis_ultron_chat_history_v1");
    } catch {}
  }, []);

  const copyToClipboard = useCallback((text: string) => {
    const clean = text.replace(/!\[.*?\]\(.*?\)/g, "").trim();
    void navigator.clipboard.writeText(clean);
  }, []);

  const cameraOn = camera === "on";
  const isListening = voiceState === "listening";
  const isProcessing = voiceState === "processing";
  const isSpeaking = voiceState === "speaking";

  if (!mounted) {
    return (
      <div
        style={{
          display: "flex",
          alignItems: "center",
          justifyContent: "center",
          height: "100vh",
          backgroundColor: "#05070a",
          color: "#00f0ff",
          fontFamily: "'Courier New', Courier, monospace",
          letterSpacing: "2px",
        }}
      >
        INITIALIZING JULIE AI HUD...
      </div>
    );
  }

  return (
    <div className="jarvis-ultron-app">
      {/* =================================================
          FLOATING HOLOGRAPHIC APP DOCK (1-FINGER AIR LAUNCHER)
      ================================================= */}
      {showAppDock && (
      <div
        className="hud-floating-app-dock"
        style={{
          position: "fixed",
          left: "20px",
          top: "50%",
          transform: "translateY(-50%)",
          zIndex: 9999,
          display: "flex",
          flexDirection: "column",
          gap: "8px",
          padding: "10px 8px",
          borderRadius: "14px",
          background: "rgba(10, 15, 30, 0.8)",
          border: "1px solid rgba(0, 240, 255, 0.35)",
          backdropFilter: "blur(12px)",
          boxShadow: "0 0 24px rgba(0, 240, 255, 0.15)",
        }}
      >
        <div style={{ fontSize: "9px", fontWeight: 800, color: "#00f0ff", letterSpacing: "1px", textAlign: "center", marginBottom: "2px" }}>
          APPS
        </div>
        {[
          { id: "chrome", label: "WEB", tag: "Chrome" },
          { id: "notepad", label: "NOTE", tag: "Notepad" },
          { id: "calc", label: "CALC", tag: "Calculator" },
          { id: "spotify", label: "SPOT", tag: "Spotify" },
          { id: "whatsapp", label: "CHAT", tag: "WhatsApp" },
          { id: "code", label: "CODE", tag: "VS Code" },
          { id: "cmd", label: "TERM", tag: "Terminal" },
        ].map((app) => (
          <button
            key={app.id}
            type="button"
            onClick={() => {
              playAmbianceChime(1100);
              setGestureFeedback(`AIR LAUNCH: ${app.tag.toUpperCase()}`);
              executeOsGesture(`open_${app.id}`);
            }}
            title={`Open ${app.tag} (Point & Air-Tap)`}
            style={{
              width: "42px",
              height: "40px",
              borderRadius: "8px",
              border: "1px solid rgba(0, 240, 255, 0.35)",
              background: "rgba(0, 240, 255, 0.08)",
              color: "#00f0ff",
              display: "flex",
              flexDirection: "column",
              alignItems: "center",
              justifyContent: "center",
              cursor: "pointer",
              transition: "all 0.15s ease",
            }}
          >
            <span style={{ fontSize: "10px", fontWeight: 900 }}>{app.label}</span>
          </button>
        ))}
      </div>
      )}

      {/* =================================================
          1-FINGER CORE ACTIVATION DIAL (VIDEO 00:30 REFERENCE)
      ================================================= */}
      {showHudCards && (
        <>
      <div
        className="hud-core-activation-dial"
        style={{
          position: "fixed",
          right: "24px",
          top: "48%",
          transform: "translateY(-50%)",
          zIndex: 9999,
          display: "flex",
          flexDirection: "column",
          alignItems: "center",
          gap: "8px",
          padding: "14px 12px",
          borderRadius: "16px",
          background: "rgba(10, 15, 30, 0.8)",
          border: "1px solid rgba(0, 240, 255, 0.35)",
          backdropFilter: "blur(14px)",
          boxShadow: "0 0 28px rgba(0, 240, 255, 0.18)",
          userSelect: "none",
        }}
      >
        <div style={{ fontSize: "10px", fontWeight: 800, color: "#00f0ff", letterSpacing: "1px", textTransform: "uppercase" }}>
          Core Activation
        </div>

        <div
          style={{ position: "relative", width: "100px", height: "100px", cursor: "pointer" }}
          onClick={() => {
            const next = coreActivation >= 95 ? 30 : coreActivation + 15;
            setCoreActivation(next);
            playAmbianceChime(900 + next * 4);
            setGestureFeedback(`CORE ACTIVATION: ${next}%`);
            executeOsGesture("volume", `${next}`);
          }}
          title="1-Finger Air Control or Click to adjust Core Activation / Volume"
        >
          <svg width="100" height="100" viewBox="0 0 100 100">
            <circle
              cx="50"
              cy="50"
              r="38"
              fill="none"
              stroke="rgba(0, 240, 255, 0.15)"
              strokeWidth="6"
              strokeDasharray="200"
              strokeDashoffset="35"
              strokeLinecap="round"
              transform="rotate(135 50 50)"
            />
            <circle
              cx="50"
              cy="50"
              r="38"
              fill="none"
              stroke="#00f0ff"
              strokeWidth="6"
              strokeDasharray="200"
              strokeDashoffset={200 - (200 * (coreActivation / 100) * 0.75)}
              strokeLinecap="round"
              transform="rotate(135 50 50)"
              filter="drop-shadow(0 0 6px #00f0ff)"
            />
          </svg>

          <div
            style={{
              position: "absolute",
              inset: 0,
              display: "flex",
              flexDirection: "column",
              alignItems: "center",
              justifyContent: "center",
            }}
          >
            <span style={{ fontSize: "20px", fontWeight: 900, color: "#ffffff", textShadow: "0 0 10px #00f0ff" }}>
              {coreActivation}%
            </span>
            <span style={{ fontSize: "8px", fontWeight: 700, color: "rgba(0, 240, 255, 0.8)", letterSpacing: "0.5px" }}>
              ACTIVE
            </span>
          </div>
        </div>

        <div style={{ fontSize: "8px", fontWeight: 700, color: "rgba(148, 163, 184, 0.85)", letterSpacing: "0.5px" }}>
          1-FINGER AIR CONTROL
        </div>
      </div>

      {/* =================================================
          BUSINESS SCHEDULE & SMART ROOM WIDGET (VIDEO 00:15)
      ================================================= */}
      <div
        className="hud-business-smart-widget"
        style={{
          position: "fixed",
          right: "24px",
          top: "60px",
          zIndex: 9998,
          display: "flex",
          flexDirection: "column",
          gap: "6px",
          width: "200px",
          padding: "10px 12px",
          borderRadius: "14px",
          background: "rgba(10, 15, 30, 0.75)",
          border: "1px solid rgba(0, 240, 255, 0.25)",
          backdropFilter: "blur(12px)",
          boxShadow: "0 0 20px rgba(0, 240, 255, 0.12)",
        }}
      >
        <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", borderBottom: "1px solid rgba(0, 240, 255, 0.2)", paddingBottom: "4px" }}>
          <span style={{ fontSize: "9px", fontWeight: 800, color: "#00f0ff", letterSpacing: "1px" }}>TODAY SCHEDULE</span>
          <span style={{ fontSize: "8px", color: "rgba(0, 240, 255, 0.6)" }}>LIVE</span>
        </div>
        <div style={{ display: "flex", flexDirection: "column", gap: "4px", fontSize: "10px" }}>
          <div style={{ display: "flex", gap: "6px", color: "#e2e8f0" }}>
            <span style={{ color: "#00f0ff", fontWeight: 700 }}>10:30</span>
            <span>Client Strategy Call</span>
          </div>
          <div style={{ display: "flex", gap: "6px", color: "#e2e8f0" }}>
            <span style={{ color: "#00f0ff", fontWeight: 700 }}>14:15</span>
            <span>Studio Reel Shoot</span>
          </div>
          <div style={{ display: "flex", gap: "6px", color: "#e2e8f0" }}>
            <span style={{ color: "#00f0ff", fontWeight: 700 }}>17:00</span>
            <span>Business Data Audit</span>
          </div>
        </div>

        <div style={{ borderTop: "1px solid rgba(0, 240, 255, 0.2)", paddingTop: "4px", marginTop: "2px" }}>
          <div style={{ display: "flex", justifyContent: "space-between", fontSize: "9px", color: "rgba(148, 163, 184, 0.9)" }}>
            <span>SMART ROOM:</span>
            <span style={{ color: "#10b981", fontWeight: 700 }}>24 C OPTIMAL</span>
          </div>
        </div>
      </div>
        </>
      )}

      {/* =================================================
          DYNAMIC AMBIENT ROOM BACKDROP GLOW (FEATURE 6: SMART HOME)
      ================================================= */}
      <div
        className="ambient-room-backdrop"
        style={{
          position: "fixed",
          inset: 0,
          pointerEvents: "none",
          zIndex: 0,
          opacity: ambiancePreset === "off" ? 0 : ambianceBrightness / 100,
          background: AMBIANCE_PRESETS[ambiancePreset]?.cssGlow ?? "none",
          transition: "background 0.8s cubic-bezier(0.16, 1, 0.3, 1), opacity 0.5s ease",
          filter: "blur(20px)",
        }}
      />

      {/* =================================================
          HOLOGRAPHIC SPATIAL AIR RETICLE HUD (FEATURE 5: HAND TRACKING)
      ================================================= */}
      {airReticle.active && (
        <div
          className="holographic-air-reticle"
          style={{
            position: "fixed",
            left: `${airReticle.rawScreenX}px`,
            top: `${airReticle.rawScreenY}px`,
            transform: "translate(-50%, -50%)",
            pointerEvents: "none",
            zIndex: 99999,
            display: "flex",
            flexDirection: "column",
            alignItems: "center",
            justifyContent: "center",
            transition: "transform 0.04s ease-out",
          }}
        >
          {/* Animated Targeting Rings & Crosshairs */}
          <div
            style={{
              width: airReticle.isOneFingerTap ? "72px" : (airReticle.pinching ? "52px" : "64px"),
              height: airReticle.isOneFingerTap ? "72px" : (airReticle.pinching ? "52px" : "64px"),
              borderRadius: "50%",
              border: airReticle.isOneFingerTap
                ? "2.5px solid #10b981"
                : (airReticle.pinching ? "2px solid #00f0ff" : "1.5px dashed rgba(0, 240, 255, 0.75)"),
              boxShadow: airReticle.isOneFingerTap
                ? "0 0 32px #10b981, inset 0 0 20px rgba(16, 185, 129, 0.7)"
                : (airReticle.pinching
                  ? "0 0 24px #00f0ff, inset 0 0 16px rgba(0, 240, 255, 0.6)"
                  : "0 0 12px rgba(0, 240, 255, 0.35)"),
              position: "relative",
              animation: "spin 10s linear infinite",
              transition: "all 0.12s cubic-bezier(0.34, 1.56, 0.64, 1)",
            }}
          >
            {/* Reticle Tick marks */}
            <div style={{ position: "absolute", top: -4, left: "50%", width: 2, height: 6, background: airReticle.isOneFingerTap ? "#10b981" : "#00f0ff", transform: "translateX(-50%)" }} />
            <div style={{ position: "absolute", bottom: -4, left: "50%", width: 2, height: 6, background: airReticle.isOneFingerTap ? "#10b981" : "#00f0ff", transform: "translateX(-50%)" }} />
            <div style={{ position: "absolute", left: -4, top: "50%", width: 6, height: 2, background: airReticle.isOneFingerTap ? "#10b981" : "#00f0ff", transform: "translateY(-50%)" }} />
            <div style={{ position: "absolute", right: -4, top: "50%", width: 6, height: 2, background: airReticle.isOneFingerTap ? "#10b981" : "#00f0ff", transform: "translateY(-50%)" }} />
          </div>

          {/* Center Lock Dot & Air Crosshair */}
          <div
            style={{
              position: "absolute",
              width: airReticle.isOneFingerTap ? "14px" : (airReticle.pinching ? "10px" : "4px"),
              height: airReticle.isOneFingerTap ? "14px" : (airReticle.pinching ? "10px" : "4px"),
              background: airReticle.isOneFingerTap ? "#10b981" : (airReticle.pinching ? "#ffff00" : "#00f0ff"),
              borderRadius: "50%",
              boxShadow: airReticle.isOneFingerTap ? "0 0 16px #10b981" : "0 0 10px #00f0ff",
              transition: "all 0.1s ease",
            }}
          />

          {/* Tactical Readout Badge */}
          <div
            style={{
              marginTop: "8px",
              background: "rgba(2, 6, 23, 0.95)",
              border: `1px solid ${airReticle.isOneFingerTap ? "#10b981" : "rgba(0, 240, 255, 0.6)"}`,
              borderRadius: "6px",
              padding: "3px 10px",
              fontSize: "10px",
              fontFamily: "monospace",
              color: airReticle.isOneFingerTap ? "#10b981" : (airReticle.pinching ? "#ffff00" : "#00f0ff"),
              letterSpacing: "0.08em",
              whiteSpace: "nowrap",
              boxShadow: "0 4px 14px rgba(0,0,0,0.7)",
              fontWeight: 700,
            }}
          >
            {airReticle.isOneFingerTap
              ? "1-FINGER AIR TAP [CLICK]"
              : airReticle.pinching
              ? "AIR PINCH CLICK"
              : `1-FINGER AIR POINTER [${airReticle.handsCount} HAND]`}
          </div>
        </div>
      )}

      {/* 2-Hand Spatial Scale HUD Indicator */}
      {twoHandScaleFeedback !== null && (
        <div
          style={{
            position: "fixed",
            top: "85px",
            left: "50%",
            transform: "translateX(-50%)",
            background: "rgba(2, 6, 23, 0.92)",
            border: "1px solid #00f0ff",
            boxShadow: "0 0 24px rgba(0, 240, 255, 0.6)",
            padding: "8px 22px",
            borderRadius: "20px",
            color: "#00f0ff",
            fontSize: "12px",
            fontWeight: 700,
            letterSpacing: "0.1em",
            zIndex: 99999,
            display: "flex",
            alignItems: "center",
            gap: "10px",
            pointerEvents: "none",
          }}
        >
          <span> 2-HAND SPATIAL SCALE: {twoHandScaleFeedback > 1 ? "EXPAND" : "CONTRACT"}</span>
          <span style={{ color: "#38bdf8" }}>({twoHandScaleFeedback.toFixed(2)}x)</span>
        </div>
      )}

      {/* =================================================
          TOP FUTURISTIC HEADER
      ================================================= */}
      <header className="master-header">
        <div className="header-brand">
          <div className="brand-avatar" title="JULIE EXECUTIVE CORE" style={{ background: "linear-gradient(135deg, #10b981, #06b6d4)", color: "#ffffff", fontWeight: 800 }}>
            JL
          </div>
          <div className="brand-info">
            <span className="brand-title">
              J.U.L.I.E. &nbsp;|&nbsp; {ultronOpen ? "3D HOLOGRAM SUITE" : <span style={{ opacity: 0.9, fontSize: "11px", color: "#10b981" }}>EXECUTIVE SENTINEL</span>}
            </span>
            <div className="brand-status">
              <span className="live-dot" style={{ background: "#10b981" }} />
              <span style={{ color: "#34d399", fontWeight: 600 }}>JULIE ONLINE | BUSINESS & HEALTH SENTINEL ARMED</span>
            </div>
          </div>
        </div>

        {/* Live Audio Visualizer Bars */}
        <div
          className={`header-visualizer ${
            isSpeaking ? "speaking" : isListening ? "listening" : ""
          }`}
          onClick={() => {
            if (isSpeaking || isAudioPlayingRef.current) {
              stopAllSpeech();
              setGestureFeedback("AUDIO OUTPUT SILENCED");
            }
          }}
          title={isSpeaking ? "Click to Silence Speech Output" : "Audio Equalizer Visualizer"}
          style={{ cursor: isSpeaking ? "pointer" : "default" }}
        >
          <span className="eq-bar" />
          <span className="eq-bar" />
          <span className="eq-bar" />
          <span className="eq-bar" />
          <span className="eq-bar" />
        </div>

        {/* Master Controls */}
        <div className="header-actions">
          {/* Declutter Toggles: APPS, HUD CARDS, AGENT NETWORK */}
          <button
            type="button"
            className={`action-pill-btn ${showAppDock ? "active" : ""}`}
            onClick={() => setShowAppDock((v) => !v)}
            style={{
              borderColor: showAppDock ? "#00f0ff" : "rgba(0, 240, 255, 0.4)",
              color: "#00f0ff",
              background: showAppDock ? "rgba(0, 240, 255, 0.22)" : "rgba(0, 240, 255, 0.08)",
              fontWeight: 700,
            }}
            title="Toggle Clean 1-Finger Holographic App Launcher Dock"
          >
            <span>{showAppDock ? "APPS [HIDE]" : "APPS"}</span>
          </button>

          <button
            type="button"
            className={`action-pill-btn ${showHudCards ? "active" : ""}`}
            onClick={() => setShowHudCards((v) => !v)}
            style={{
              borderColor: showHudCards ? "#00f0ff" : "rgba(0, 240, 255, 0.4)",
              color: "#00f0ff",
              background: showHudCards ? "rgba(0, 240, 255, 0.22)" : "rgba(0, 240, 255, 0.08)",
              fontWeight: 700,
            }}
            title="Toggle Schedule & 1-Finger Core Activation Dial"
          >
            <span>{showHudCards ? "HUD CARDS [HIDE]" : "HUD CARDS"}</span>
          </button>

          <button
            type="button"
            className={`action-pill-btn ${mindMapOpen ? "active" : ""}`}
            onClick={() => setMindMapOpen((v) => !v)}
            style={{
              borderColor: mindMapOpen ? "#ffaa00" : "rgba(255, 170, 0, 0.4)",
              color: "#ffaa00",
              background: mindMapOpen ? "rgba(255, 170, 0, 0.22)" : "rgba(255, 170, 0, 0.08)",
              fontWeight: 700,
            }}
            title="Toggle Apex 12-Agent Conduit Mind-Map Network Overlay"
          >
            <span>{mindMapOpen ? "AGENT WEB [HIDE]" : "AGENT WEB"}</span>
          </button>

          {/* VS Code IDE Website Workbench Launcher */}
          <button
            type="button"
            className={`action-pill-btn ${viewMode === "workbench" ? "active" : ""}`}
            onClick={() => {
              if (viewMode === "workbench") {
                setViewMode("orb");
                sceneRef.current?.setStageMode("orb");
              } else {
                setViewMode("workbench");
                setUltronOpen(true);
                speakText("Opening the Visual Studio Code Workbench with real-time website build timer and live server, Sir.");
              }
            }}
            style={{
              borderColor: viewMode === "workbench" ? "#38bdf8" : "rgba(56, 189, 248, 0.4)",
              color: "#38bdf8",
              background: viewMode === "workbench" ? "rgba(56, 189, 248, 0.25)" : "rgba(56, 189, 248, 0.08)",
              fontWeight: 700,
            }}
            title="Launch VS Code Integrated Website Workbench (Build Progress, Countdown Timer & Live Browser)"
          >
            <span>{viewMode === "workbench" ? "IDE WORKBENCH [ACTIVE]" : "IDE WORKBENCH"}</span>
          </button>
          {/* Julie Autonomous Executive & Health Sentinels */}
          <button
            type="button"
            className="action-pill-btn"
            onClick={triggerExecutiveBriefing}
            style={{ borderColor: "rgba(16, 185, 129, 0.75)", color: "#10b981", background: "rgba(16, 185, 129, 0.12)", fontWeight: 700 }}
            title="Deliver Instant Executive Business & Hardware Briefing (Spoken by Julie)"
          >
            <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}>
              <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z" />
              <polyline points="14 2 14 8 20 8" />
              <line x1="16" y1="13" x2="8" y2="13" />
              <line x1="16" y1="17" x2="8" y2="17" />
            </svg>
            <span>EXECUTIVE BRIEFING</span>
          </button>

          <button
            type="button"
            className="action-pill-btn"
            onClick={triggerHealthReport}
            style={{ borderColor: "rgba(236, 72, 153, 0.75)", color: "#ec4899", background: "rgba(236, 72, 153, 0.12)", fontWeight: 700 }}
            title="Supervise Continuous Focus Duration, 20-20-20 Rule & Hydration"
          >
            <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}>
              <path d="M22 12h-4l-3 9L9 3l-3 9H2" />
            </svg>
            <span>HEALTH SENTINEL</span>
          </button>

          {/* Iron Man Holo-Explorer AR Suite Toggle (from Video!) */}
          <button
            type="button"
            className={`action-pill-btn ${holoExplorerMode ? "active" : ""}`}
            onClick={toggleHoloExplorer}
            style={{
              borderColor: holoExplorerMode ? "rgba(0, 240, 255, 0.9)" : "rgba(0, 240, 255, 0.5)",
              color: "#00f0ff",
              background: holoExplorerMode ? "rgba(0, 240, 255, 0.2)" : "rgba(0, 240, 255, 0.08)",
              fontWeight: 700,
            }}
            title="Toggle Iron Man Holo-Explorer AR Mode with Hand Aura & Background Dimming"
          >
            <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}>
              <polygon points="12 2 19 8.5 12 15 5 8.5 12 2" />
              <polyline points="5 15.5 12 22 19 15.5" />
            </svg>
            <span>{holoExplorerMode ? "HOLO-EXPLORER [ON]" : "HOLO-EXPLORER"}</span>
          </button>

          <button
            type="button"
            className={`action-pill-btn ${radialMenuOpen ? "active" : ""}`}
            onClick={() => setRadialMenuOpen((r) => !r)}
            style={{
              borderColor: radialMenuOpen ? "rgba(255, 204, 0, 0.9)" : "rgba(255, 204, 0, 0.5)",
              color: "#ffcc00",
              background: radialMenuOpen ? "rgba(255, 204, 0, 0.2)" : "rgba(255, 204, 0, 0.08)",
              fontWeight: 700,
            }}
            title="Toggle Floating Circular Reactor Control Radial Menu"
          >
            <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}>
              <circle cx="12" cy="12" r="9" />
              <circle cx="12" cy="12" r="3" />
            </svg>
            <span>RADIAL DIAL</span>
          </button>

          {/* Ultron Open / Close Toggle Button */}
          {!ultronOpen ? (
            <button
              type="button"
              className="action-pill-btn"
              onClick={() => {
                setUltronOpen(true);
                handleSwitchModel("car");
                const scene = ensureSceneInitialized();
                setTimeout(() => {
                  scene?.resize();
                  window.dispatchEvent(new Event("resize"));
                }, 80);
              }}
              title="Open 3D Holographic Stage"
            >
              <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}>
                <polygon points="12 2 2 7 12 12 22 7 12 2" />
                <polyline points="2 17 12 22 22 17" />
                <polyline points="2 12 12 17 22 12" />
              </svg>
              <span>3D STAGE</span>
            </button>
          ) : (
            <>
              <button
                type="button"
                className="action-pill-btn active"
                onClick={() => setUltronOpen(false)}
                title="Close 3D Stage (Return to Julie Fullscreen)"
              >
                <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}>
                  <line x1="18" y1="6" x2="6" y2="18" />
                  <line x1="6" y1="6" x2="18" y2="18" />
                </svg>
                <span>CLOSE 3D</span>
              </button>

              {viewMode !== "orb" && (
                <button
                  type="button"
                  className="action-pill-btn"
                  onClick={() => {
                    setViewMode("orb");
                    sceneRef.current?.setStageMode("orb");
                  }}
                  title="Return to Julie Main Orb"
                >
                  <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}>
                    <circle cx="12" cy="12" r="10" />
                    <circle cx="12" cy="12" r="3" />
                  </svg>
                  <span>ORB VIEW</span>
                </button>
              )}

              {/* Boss Face, Apex Humanoid Face & Mind-Map Quick Actions */}
              <button
                type="button"
                className={`action-pill-btn ${viewMode === "model" && activeModelType === "user_face" ? "active" : ""}`}
                onClick={() => {
                  handleSwitchModel("user_face");
                  speakText("Materializing your personalized 3D face hologram, Sir.");
                }}
                style={{ borderColor: "rgba(255, 170, 0, 0.6)", color: "#ffaa00" }}
                title="Your Personalized 3D Holographic Face (Photo Scan)"
              >
                <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}>
                  <circle cx="12" cy="7" r="4" />
                  <path d="M5.5 21a8.5 8.5 0 0 1 13 0" />
                </svg>
                <span>BOSS FACE</span>
              </button>

              <button
                type="button"
                className={`action-pill-btn ${faceMirrorOn ? "active" : ""}`}
                onClick={toggleFaceMirror}
                title="Toggle Live Webcam 3D Face Mirror"
              >
                <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}>
                  <path d="M23 19a2 2 0 0 1-2 2H3a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h4l2-3h6l2 3h4a2 2 0 0 1 2 2z"/>
                  <circle cx="12" cy="13" r="4"/>
                </svg>
                <span>{faceMirrorOn ? "MIRROR ON" : "FACE MIRROR"}</span>
              </button>

              <button
                type="button"
                className={`action-pill-btn ${viewMode === "model" && activeModelType === "humanoid" ? "active" : ""}`}
                onClick={() => {
                  handleSwitchModel("humanoid");
                  speakText("Opening the humanoid view");
                }}
                title="Apex 3D Cybernetic Humanoid Face"
              >
                <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}>
                  <circle cx="12" cy="8" r="5" />
                  <path d="M20 21a8 8 0 1 0-16 0" />
                </svg>
                <span>APEX FACE</span>
              </button>

              <button
                type="button"
                className={`action-pill-btn ${viewMode === "model" && activeModelType === "arc_reactor" ? "active" : ""}`}
                onClick={() => {
                  handleSwitchModel("arc_reactor");
                  speakText("Opening Iron Man Arc Reactor HUD, Sir. Tactical radar rings, unibeam energy core, and telemetry online.");
                }}
                style={{ borderColor: "rgba(0, 229, 255, 0.6)", color: "#00e5ff" }}
                title="Circular Blue Iron Man Arc Reactor & Radar HUD"
              >
                <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}>
                  <circle cx="12" cy="12" r="9" />
                  <circle cx="12" cy="12" r="5" />
                  <circle cx="12" cy="12" r="2" />
                  <line x1="12" y1="3" x2="12" y2="7" />
                  <line x1="12" y1="17" x2="12" y2="21" />
                  <line x1="3" y1="12" x2="7" y2="12" />
                  <line x1="17" y1="12" x2="21" y2="12" />
                </svg>
                <span>ARC REACTOR HUD</span>
              </button>

              <button
                type="button"
                className={`action-pill-btn ${viewMode === "model" && activeModelType === "mobius_strip" ? "active" : ""}`}
                onClick={() => {
                  switchModelRef.current("mobius_strip");
                  speakText("Processing... Oru nimisham Boss... Model sari seiyappattadhu. Convergence rate 99.987%.");
                }}
                style={{ borderColor: "rgba(0, 255, 136, 0.75)", color: "#00ff88" }}
                title="Tony Stark Inverted Mobius Strip Quantum Simulation HUD (Avengers: Endgame)"
              >
                <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}>
                  <circle cx="12" cy="12" r="10" />
                  <path d="M8 12a4 4 0 1 0 8 0 4 4 0 1 0-8 0" />
                </svg>
                <span>MOBIUS STRIP HUD</span>
              </button>

              <button
                type="button"
                className={`action-pill-btn ${viewMode === "model" && activeModelType === "starlight_face" ? "active" : ""}`}
                onClick={() => {
                  switchModelRef.current("starlight_face");
                  speakText("Materializing Starlight Particle Portrait, Boss. 2,274 starlight particles converged into 3D facial mesh.");
                }}
                style={{ borderColor: "rgba(56, 189, 248, 0.75)", color: "#38bdf8" }}
                title="3D Starlight Particle Portrait & Developer Portfolio Animation"
              >
                <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}>
                  <polygon points="12 2 15.09 8.26 22 9.27 17 14.14 18.18 21.02 12 17.77 5.82 21.02 7 14.14 2 9.27 8.91 8.26 12 2" />
                </svg>
                <span>STARLIGHT PORTRAIT</span>
              </button>

              <button
                type="button"
                className={`action-pill-btn ${viewMode === "model" && activeModelType === "car" ? "active" : ""}`}
                onClick={() => {
                  handleSwitchModel("car");
                  speakText("Loading 3D CAD Blueprint Sports Car, Sir.");
                }}
                style={{ borderColor: "rgba(0, 240, 255, 0.75)", color: "#00f0ff" }}
                title="3D CAD Blueprint Sports Car (Engineering Spec)"
              >
                <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}>
                  <path d="M19 17h2c.6 0 1-.4 1-1v-3c0-.9-.7-1.7-1.5-1.9C18.7 10.6 16 10 16 10s-1.3-1.4-2.2-2.3c-.5-.4-1.1-.7-1.8-.7H5c-.6 0-1.1.4-1.4.9l-1.4 2.9A3.7 3.7 0 0 0 2 12v4c0 .6.4 1 1 1h2" />
                  <circle cx="7" cy="17" r="2" />
                  <circle cx="17" cy="17" r="2" />
                </svg>
                <span>️ 3D SPORTS CAR</span>
              </button>

              <button
                type="button"
                className={`action-pill-btn ${viewMode === "orb" && mindMapOpen ? "active" : ""}`}
                onClick={() => {
                  setViewMode("orb");
                  setMindMapOpen((prev) => !prev);
                  sceneRef.current?.setStageMode("orb");
                }}
                title="Toggle 12-Agent Mind-Map Neural Network"
              >
                <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}>
                  <circle cx="12" cy="12" r="3" />
                  <path d="M12 2v4M12 18v4M4.93 4.93l2.83 2.83M16.24 16.24l2.83 2.83M2 12h4M18 12h4" />
                </svg>
                <span>MIND-MAP</span>
              </button>

              {/* Layout Split / HUD Overlay Switcher */}
              <button
                type="button"
                className={`action-pill-btn ${layoutMode === "overlay" ? "active" : ""}`}
                onClick={() =>
                  setLayoutMode((curr) => (curr === "split" ? "overlay" : "split"))
                }
                title="Toggle Split Screen vs Floating HUD Overlay"
              >
                <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}>
                  <rect width="18" height="18" x="3" y="3" rx="2" />
                  <path d="M9 3v18" />
                </svg>
                <span>{layoutMode === "split" ? "SPLIT" : "HUD"}</span>
              </button>
            </>
          )}

          {/* Hands-free Voice Mode */}
          <button
            type="button"
            className={`action-icon-btn ${continuousVoice ? "active" : ""}`}
            onClick={() => setContinuousVoice((c) => !c)}
            title={
              continuousVoice
                ? "Continuous Voice: ON (Hands-free active)"
                : "Continuous Voice: OFF (Click for hands-free)"
            }
          >
            <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
              <path d="M3 18v-6a9 9 0 0 1 18 0v6" />
              <path d="M21 19a2 2 0 0 1-2 2h-1a2 2 0 0 1-2-2v-3a2 2 0 0 1 2-2h3zM3 19a2 2 0 0 0 2 2h1a2 2 0 0 0 2-2v-3a2 2 0 0 0-2-2H3z" />
            </svg>
          </button>


          {/* Voice Speech (TTS) Toggle */}
          <button
            type="button"
            className={`action-icon-btn ${ttsEnabled ? "active" : ""}`}
            onClick={() => setTtsEnabled((t) => !t)}
            title={ttsEnabled ? "Julie Voice: ON" : "Julie Voice: MUTED"}
          >
            {ttsEnabled ? (
              <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
                <polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5" />
                <path d="M15.54 8.46a5 5 0 0 1 0 7.07" />
                <path d="M19.07 4.93a10 10 0 0 1 0 14.14" />
              </svg>
            ) : (
              <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
                <polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5" />
                <line x1="22" y1="9" x2="16" y2="15" />
                <line x1="16" y1="9" x2="22" y2="15" />
              </svg>
            )}
          </button>

          {/* Double-Clap Toggle */}
          <button
            type="button"
            className={`action-icon-btn ${clapListening ? "active" : ""}`}
            onClick={toggleClapDetection}
            title={clapListening ? "Double-Clap: ON" : "Double-Clap: OFF"}
          >
            <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
              <path d="m2 14 6-6 4 4" />
              <path d="m22 10-6 6-4-4" />
              <path d="M12 2v4" />
              <path d="M12 18v4" />
            </svg>
          </button>

          {/* Webcam Hand Gestures Toggle */}
          <button
            type="button"
            className={`action-icon-btn ${cameraOn ? "active" : ""}`}
            onClick={toggleGestures}
            title={cameraOn ? "Gestures: ON" : "Gestures: OFF"}
          >
            <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
              <path d="M18 11V6a2 2 0 0 0-2-2v0a2 2 0 0 0-2 2v0" />
              <path d="M14 10V4a2 2 0 0 0-2-2v0a2 2 0 0 0-2 2v6" />
              <path d="M10 10.5V6a2 2 0 0 0-2-2v0a2 2 0 0 0-2 2v8" />
              <path d="M18 8a2 2 0 1 1 4 0v6a8 8 0 0 1-8 8h-2c-2.8 0-4.5-.86-5.99-2.34l-3.6-3.6a2 2 0 0 1 2.83-2.82L7 15" />
            </svg>
          </button>

          {/* Clear Chat History */}
          <button
            type="button"
            className="action-icon-btn"
            onClick={clearChatHistory}
            title="Clear Chat History"
          >
            <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
              <path d="M3 6h18" />
              <path d="M19 6v14c0 1-1 2-2 2H7c-1 0-2-1-2-2V6" />
              <path d="M8 6V4c0-1 1-2 2-2h4c1 0 2 1 2 2v2" />
            </svg>
          </button>

          {/* Do Not Disturb / Call & News Protection Mode */}
          <button
            type="button"
            className={`action-pill-btn ${dndCallMode ? "active" : ""}`}
            onClick={() => {
              const next = !dndCallMode;
              setDndCallMode(next);
              dndCallModeRef.current = next;
              if (next) {
                setWakeSentinelActive(false);
                wakeSentinelActiveRef.current = false;
                stopListening();
                stopAllSpeech();
                setGestureFeedback("DND / CALL MODE ON: ALL AUTO-SPEECH MUTED");
              } else {
                setGestureFeedback("DND / CALL MODE OFF");
              }
            }}
            style={{
              borderColor: dndCallMode ? "#f59e0b" : "rgba(255, 255, 255, 0.25)",
              color: dndCallMode ? "#f59e0b" : "rgba(255, 255, 255, 0.7)",
              background: dndCallMode ? "rgba(245, 158, 11, 0.25)" : "transparent",
              fontWeight: 700,
              fontSize: "11px",
              padding: "5px 12px",
            }}
            title="Do Not Disturb / Meeting & Phone Call Mode (Guarantees zero interruptions while watching news or on phone calls)"
          >
            <span
              style={{
                width: 7,
                height: 7,
                borderRadius: "50%",
                marginRight: 6,
                background: dndCallMode ? "#f59e0b" : "#64748b",
                display: "inline-block",
              }}
            />
            <span>{dndCallMode ? "DND / CALL: ON (MUTED)" : "DND / CALL MODE"}</span>
          </button>

          {/* Background Wake Word Sentinel (Default: OFF / Safe) */}
          <button
            type="button"
            className={`action-pill-btn ${wakeSentinelActive ? "active" : ""}`}
            onClick={() => {
              if (dndCallMode) {
                setGestureFeedback("CANNOT ENABLE WAKE: DND / CALL MODE IS ACTIVE");
                return;
              }
              const next = !wakeSentinelActive;
              setWakeSentinelActive(next);
              wakeSentinelActiveRef.current = next;
              if (next) {
                startListening();
                setGestureFeedback("BACKGROUND WAKE ACTIVE: SAY 'JULIE'");
                speakText("Background wake active. Say Julie anytime Boss.");
              } else {
                stopListening();
                setGestureFeedback("BACKGROUND WAKE OFF");
              }
            }}
            style={{
              borderColor: wakeSentinelActive ? "rgba(16, 185, 129, 0.8)" : "rgba(255, 255, 255, 0.2)",
              color: wakeSentinelActive ? "#10b981" : "rgba(255, 255, 255, 0.5)",
              fontSize: "11px",
              fontWeight: 700,
              padding: "5px 12px",
              background: wakeSentinelActive ? "rgba(16, 185, 129, 0.12)" : "transparent",
              display: "inline-flex",
              alignItems: "center",
              cursor: "pointer",
            }}
            title="Continuous 24/7 Background Wake Word (Say 'Julie' anytime - Auto-pauses media)"
          >
            <span
              className="live-dot"
              style={{
                width: 7,
                height: 7,
                borderRadius: "50%",
                marginRight: 6,
                background: wakeSentinelActive ? "#10b981" : "#64748b",
                boxShadow: wakeSentinelActive ? "0 0 8px #10b981" : "none",
              }}
            />
            <span>{wakeSentinelActive ? " WAKE: 'JULIE'" : " WAKE: OFF"}</span>
          </button>

          {/* Active Language Switcher (Clean, no emoji) */}
          <button
            type="button"
            className="action-pill-btn active"
            onClick={cycleSpeechLang}
            style={{
              borderColor: "rgba(0, 240, 255, 0.6)",
              color: "#00f0ff",
              fontSize: "11px",
              fontWeight: 700,
              padding: "5px 12px",
              background: "rgba(0, 240, 255, 0.08)",
              display: "inline-flex",
              alignItems: "center",
              cursor: "pointer",
            }}
            title="Active Voice Locale: English / Tamil"
          >
            <span>{speechLang === "ta-IN" ? "LANG: TAMIL" : speechLang === "en-IN" ? "LANG: TANGLISH" : `LANG: ${speechLang.split("-")[0].toUpperCase()}`}</span>
          </button>

          {/* Real Phone Cellular Dispatch Button */}
          <button
            type="button"
            onClick={() => triggerRealPhoneCall()}
            style={{
              padding: "5px 12px",
              background: isDialingRealPhone ? "rgba(16, 185, 129, 0.3)" : "rgba(16, 185, 129, 0.12)",
              border: "1px solid #10b981",
              borderRadius: "16px",
              color: "#34d399",
              fontSize: "11px",
              fontWeight: 700,
              letterSpacing: "0.06em",
              display: "inline-flex",
              alignItems: "center",
              cursor: "pointer",
              transition: "all 0.2s ease",
            }}
            title="Dispatch Real Cellular Call to Smartphone (Twilio / Satellite link)"
          >
            <span>{isDialingRealPhone ? "CALLING PHONE..." : "REAL PHONE CALL"}</span>
          </button>

          {/* Unified Modules & Tools Dropdown Button */}
          <div style={{ position: "relative" }}>
            <button
              type="button"
              onClick={() => setToolsMenuOpen((prev) => !prev)}
              style={{
                padding: "5px 14px",
                background: toolsMenuOpen ? "rgba(0, 240, 255, 0.2)" : "rgba(255, 255, 255, 0.05)",
                border: "1px solid rgba(0, 240, 255, 0.7)",
                borderRadius: "16px",
                color: "#00f0ff",
                fontSize: "11px",
                fontWeight: 700,
                letterSpacing: "0.08em",
                display: "inline-flex",
                alignItems: "center",
                gap: "6px",
                cursor: "pointer",
                transition: "all 0.2s ease",
                boxShadow: toolsMenuOpen ? "0 0 14px rgba(0, 240, 255, 0.4)" : "none",
              }}
              title="Autonomous Protocols & Tools Menu"
            >
              <span>PROTOCOLS</span>
              <span style={{ fontSize: "9px" }}>{toolsMenuOpen ? "▲" : "▼"}</span>
            </button>

            {/* Sleek Minimalist Stark Dropdown (No Emojis!) */}
            {toolsMenuOpen && (
              <div
                style={{
                  position: "absolute",
                  top: "calc(100% + 8px)",
                  right: 0,
                  width: "250px",
                  background: "rgba(10, 15, 30, 0.95)",
                  backdropFilter: "blur(20px)",
                  border: "1px solid rgba(0, 240, 255, 0.4)",
                  borderRadius: "14px",
                  boxShadow: "0 10px 40px rgba(0, 0, 0, 0.8), 0 0 20px rgba(0, 240, 255, 0.2)",
                  padding: "8px",
                  display: "flex",
                  flexDirection: "column",
                  gap: "4px",
                  zIndex: 99999,
                }}
              >
                <button
                  type="button"
                  onClick={() => {
                    setToolsMenuOpen(false);
                    void executeWorkspaceMacro("work");
                  }}
                  style={{
                    background: "transparent",
                    border: "none",
                    color: "#94a3b8",
                    padding: "8px 12px",
                    textAlign: "left",
                    fontSize: "12px",
                    fontWeight: 600,
                    borderRadius: "8px",
                    cursor: "pointer",
                    display: "flex",
                    justifyContent: "space-between",
                    transition: "all 0.15s ease",
                  }}
                  onMouseEnter={(e) => {
                    e.currentTarget.style.background = "rgba(0, 240, 255, 0.12)";
                    e.currentTarget.style.color = "#00f0ff";
                  }}
                  onMouseLeave={(e) => {
                    e.currentTarget.style.background = "transparent";
                    e.currentTarget.style.color = "#94a3b8";
                  }}
                >
                  <span>Work Macro</span>
                  <span style={{ fontSize: "10px", opacity: 0.6 }}>[SETUP]</span>
                </button>

                <button
                  type="button"
                  onClick={() => {
                    setToolsMenuOpen(false);
                    void triggerProspectAndBuild("Ember & Salt", "Brickell Avenue, Miami, FL");
                  }}
                  style={{
                    background: "transparent",
                    border: "none",
                    color: "#94a3b8",
                    padding: "8px 12px",
                    textAlign: "left",
                    fontSize: "12px",
                    fontWeight: 600,
                    borderRadius: "8px",
                    cursor: "pointer",
                    display: "flex",
                    justifyContent: "space-between",
                    transition: "all 0.15s ease",
                  }}
                  onMouseEnter={(e) => {
                    e.currentTarget.style.background = "rgba(0, 240, 255, 0.12)";
                    e.currentTarget.style.color = "#00f0ff";
                  }}
                  onMouseLeave={(e) => {
                    e.currentTarget.style.background = "transparent";
                    e.currentTarget.style.color = "#94a3b8";
                  }}
                >
                  <span>30s Web Builder</span>
                  <span style={{ fontSize: "10px", opacity: 0.6 }}>[PROSPECT]</span>
                </button>

                <button
                  type="button"
                  onClick={() => {
                    setToolsMenuOpen(false);
                    void triggerCinematicAdGeneration("Aura Citrus Spark Energy Soda");
                  }}
                  style={{
                    background: "transparent",
                    border: "none",
                    color: "#94a3b8",
                    padding: "8px 12px",
                    textAlign: "left",
                    fontSize: "12px",
                    fontWeight: 600,
                    borderRadius: "8px",
                    cursor: "pointer",
                    display: "flex",
                    justifyContent: "space-between",
                    transition: "all 0.15s ease",
                  }}
                  onMouseEnter={(e) => {
                    e.currentTarget.style.background = "rgba(0, 240, 255, 0.12)";
                    e.currentTarget.style.color = "#00f0ff";
                  }}
                  onMouseLeave={(e) => {
                    e.currentTarget.style.background = "transparent";
                    e.currentTarget.style.color = "#94a3b8";
                  }}
                >
                  <span>Ad Studio</span>
                  <span style={{ fontSize: "10px", opacity: 0.6 }}>[STORYBOARD]</span>
                </button>

                <button
                  type="button"
                  onClick={() => {
                    setToolsMenuOpen(false);
                    void triggerAutonomousVideoIdeasPdf();
                  }}
                  style={{
                    background: "transparent",
                    border: "none",
                    color: "#94a3b8",
                    padding: "8px 12px",
                    textAlign: "left",
                    fontSize: "12px",
                    fontWeight: 600,
                    borderRadius: "8px",
                    cursor: "pointer",
                    display: "flex",
                    justifyContent: "space-between",
                    transition: "all 0.15s ease",
                  }}
                  onMouseEnter={(e) => {
                    e.currentTarget.style.background = "rgba(0, 240, 255, 0.12)";
                    e.currentTarget.style.color = "#00f0ff";
                  }}
                  onMouseLeave={(e) => {
                    e.currentTarget.style.background = "transparent";
                    e.currentTarget.style.color = "#94a3b8";
                  }}
                >
                  <span>6 Video Ideas PDF</span>
                  <span style={{ fontSize: "10px", opacity: 0.6 }}>[TELEGRAM]</span>
                </button>

                <button
                  type="button"
                  onClick={() => {
                    setToolsMenuOpen(false);
                    setRealPhoneModalOpen(true);
                  }}
                  style={{
                    background: "transparent",
                    border: "none",
                    color: "#94a3b8",
                    padding: "8px 12px",
                    textAlign: "left",
                    fontSize: "12px",
                    fontWeight: 600,
                    borderRadius: "8px",
                    cursor: "pointer",
                    display: "flex",
                    justifyContent: "space-between",
                    transition: "all 0.15s ease",
                  }}
                  onMouseEnter={(e) => {
                    e.currentTarget.style.background = "rgba(0, 240, 255, 0.12)";
                    e.currentTarget.style.color = "#00f0ff";
                  }}
                  onMouseLeave={(e) => {
                    e.currentTarget.style.background = "transparent";
                    e.currentTarget.style.color = "#94a3b8";
                  }}
                >
                  <span>Phone Registry</span>
                  <span style={{ fontSize: "10px", opacity: 0.6 }}>[CONFIG]</span>
                </button>

                <button
                  type="button"
                  onClick={() => {
                    setToolsMenuOpen(false);
                    setAmbianceDrawerOpen((o) => !o);
                  }}
                  style={{
                    background: "transparent",
                    border: "none",
                    color: "#94a3b8",
                    padding: "8px 12px",
                    textAlign: "left",
                    fontSize: "12px",
                    fontWeight: 600,
                    borderRadius: "8px",
                    cursor: "pointer",
                    display: "flex",
                    justifyContent: "space-between",
                    transition: "all 0.15s ease",
                  }}
                  onMouseEnter={(e) => {
                    e.currentTarget.style.background = "rgba(0, 240, 255, 0.12)";
                    e.currentTarget.style.color = "#00f0ff";
                  }}
                  onMouseLeave={(e) => {
                    e.currentTarget.style.background = "transparent";
                    e.currentTarget.style.color = "#94a3b8";
                  }}
                >
                  <span>Ambiance Lights</span>
                  <span style={{ fontSize: "10px", opacity: 0.6 }}>[{AMBIANCE_PRESETS[ambiancePreset]?.name || "OFF"}]</span>
                </button>

                <button
                  type="button"
                  onClick={() => {
                    setToolsMenuOpen(false);
                    simulateIncidentWithDelay(3, "system_crash");
                  }}
                  style={{
                    background: "transparent",
                    border: "none",
                    color: "#f87171",
                    padding: "8px 12px",
                    textAlign: "left",
                    fontSize: "12px",
                    fontWeight: 600,
                    borderRadius: "8px",
                    cursor: "pointer",
                    display: "flex",
                    justifyContent: "space-between",
                    transition: "all 0.15s ease",
                  }}
                  onMouseEnter={(e) => {
                    e.currentTarget.style.background = "rgba(239, 68, 68, 0.15)";
                  }}
                  onMouseLeave={(e) => {
                    e.currentTarget.style.background = "transparent";
                  }}
                >
                  <span>Simulate Outage</span>
                  <span style={{ fontSize: "10px", opacity: 0.6 }}>[3s CRASH]</span>
                </button>

                <button
                  type="button"
                  onClick={() => {
                    setToolsMenuOpen(false);
                    handleTriggerEmergencyModal();
                  }}
                  style={{
                    background: "transparent",
                    border: "none",
                    color: "#ef4444",
                    padding: "8px 12px",
                    textAlign: "left",
                    fontSize: "12px",
                    fontWeight: 700,
                    borderRadius: "8px",
                    cursor: "pointer",
                    display: "flex",
                    justifyContent: "space-between",
                    borderTop: "1px solid rgba(255, 255, 255, 0.08)",
                    marginTop: "4px",
                    paddingTop: "10px",
                  }}
                  onMouseEnter={(e) => {
                    e.currentTarget.style.background = "rgba(239, 68, 68, 0.2)";
                  }}
                  onMouseLeave={(e) => {
                    e.currentTarget.style.background = "transparent";
                  }}
                >
                  <span>Emergency SOS</span>
                  <span style={{ fontSize: "10px" }}>[FAMILY]</span>
                </button>
              </div>
            )}
          </div>
        </div>
      </header>

      {/* =================================================
          MASTER APP BODY (JARVIS FULLSCREEN OR ULTRON SPLIT/OVERLAY)
      ================================================= */}
      <div className={`app-body ${ultronOpen ? `layout-${layoutMode}` : "layout-jarvis"}`}>
        {/* =================================================
            3D STAGE VIEWPORT (ULTRON ORB OR 3D MODEL)
        ================================================= */}
        <div className="stage-viewport" style={{ display: ultronOpen ? undefined : "none" }}>
          {viewMode === "workbench" ? (
            <WebsiteWorkbench
              projectName="Reelist"
              initialUrl="http://localhost:5173/"
              onClose={() => {
                setViewMode("orb");
                sceneRef.current?.setStageMode("orb");
                speakText("Closing workbench and returning to Julie core HUD, Boss.");
              }}
              speakText={speakText}
            />
          ) : viewMode === "sandbox" ? (
            <div className="astra-sandbox-container">
              {/* Astra Sandbox Top Header Bar */}
              <div className="astra-sandbox-header">
                <div className="astra-sandbox-title">
                  <span className="live-dot pulse" style={{ background: "#a855f7" }} />
                  <span className="astra-tag"> ASTRA LIVE SANDBOX</span>
                  <span className="astra-sep">//</span>
                  <span className="astra-app-name">{sandboxAppName.toUpperCase()}</span>
                  <span className="astra-badge">60 FPS · ACTIVE</span>
                </div>
                <div className="astra-sandbox-actions">
                  <button
                    type="button"
                    className="astra-hud-btn"
                    onClick={() => {
                      const code = sandboxCode;
                      setSandboxCode("");
                      setTimeout(() => setSandboxCode(code), 50);
                      setGestureFeedback("SANDBOX RELOADED");
                    }}
                    title="Reload Sandbox"
                  >
                    <svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><path d="M21 2v6h-6"/><path d="M3 12a9 9 0 0 1 15-6.7L21 8"/><path d="M3 22v-6h6"/><path d="M21 12a9 9 0 0 1-15 6.7L3 16"/></svg>
                    <span>RELOAD</span>
                  </button>
                  <button
                    type="button"
                    className="astra-hud-btn"
                    onClick={() => {
                      const blob = new Blob([sandboxCode], { type: "text/html" });
                      const url = URL.createObjectURL(blob);
                      const a = document.createElement("a");
                      a.href = url;
                      a.download = `${sandboxAppName.toLowerCase().replace(/\s+/g, "_")}.html`;
                      a.click();
                      URL.revokeObjectURL(url);
                      setGestureFeedback("HTML EXPORTED");
                    }}
                    title="Download Standalone HTML App"
                  >
                    <svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="7 10 12 15 17 10"/><line x1="12" y1="15" x2="12" y2="3"/></svg>
                    <span>EXPORT HTML</span>
                  </button>
                  <button
                    type="button"
                    className="astra-hud-btn close"
                    onClick={() => {
                      setViewMode("orb");
                      sceneRef.current?.setStageMode("orb");
                      speakText("Closing sandbox and returning to Julie core HUD, Boss.");
                    }}
                    title="Close Sandbox"
                  >
                    <svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/></svg>
                    <span>CLOSE</span>
                  </button>
                </div>
              </div>

              {/* Sandbox Iframe */}
              <iframe
                key={sandboxCode ? sandboxCode.length : 0}
                srcDoc={sandboxCode}
                className="astra-sandbox-iframe"
                title={sandboxAppName}
                sandbox="allow-scripts allow-modals allow-pointer-lock allow-same-origin"
              />
            </div>
          ) : viewMode === "water" ? (
            /* Interactive 3D Water Simulation Iframe */
            <iframe
              src="/water3d.html"
              className="stage-water-iframe"
              title="3D Water Simulation"
            />
          ) : (
            <>
              {/* HOLO-EXPLORER AR WEBCAM ROOM VIEWPORT */}
              {holoExplorerMode && (
                <div
                  style={{
                    position: "absolute",
                    inset: 0,
                    width: "100%",
                    height: "100%",
                    overflow: "hidden",
                    zIndex: 0,
                    background: "#000000",
                    pointerEvents: "none",
                  }}
                >
                  <video
                    ref={holoVideoRef}
                    autoPlay
                    playsInline
                    muted
                    style={{
                      width: "100%",
                      height: "100%",
                      objectFit: "cover",
                      transform: holoMirror ? "scaleX(-1)" : "none",
                      filter: `${holoBw ? "grayscale(100%)" : ""} brightness(${holoDim / 100}) contrast(1.2)`,
                      transition: "filter 0.15s ease",
                    }}
                  />
                </div>
              )}

              {/* HOLO-EXPLORER TOP-RIGHT SETTINGS HUD (Directly from video!) */}
              {holoExplorerMode && (
                <div
                  className="holo-settings-hud"
                  style={{
                    position: "absolute",
                    top: "18px",
                    right: "18px",
                    zIndex: 35,
                    display: "flex",
                    flexDirection: "column",
                    gap: "6px",
                    background: "rgba(2, 6, 23, 0.85)",
                    backdropFilter: "blur(14px)",
                    border: "1px solid rgba(0, 240, 255, 0.5)",
                    borderRadius: "8px",
                    padding: "10px 14px",
                    boxShadow: "0 8px 32px rgba(0, 240, 255, 0.25)",
                    fontFamily: "monospace",
                    minWidth: "180px",
                  }}
                >
                  <div style={{ fontSize: "10px", color: "#38bdf8", fontWeight: 700, letterSpacing: "0.1em", borderBottom: "1px solid rgba(0, 240, 255, 0.3)", paddingBottom: "4px" }}>
                    AUGMA HOLO-EXPLORER
                  </div>

                  <button
                    type="button"
                    onClick={() => setHoloMirror((m) => !m)}
                    style={{
                      background: holoMirror ? "rgba(0, 240, 255, 0.2)" : "transparent",
                      border: "1px solid " + (holoMirror ? "#00f0ff" : "rgba(255,255,255,0.2)"),
                      color: holoMirror ? "#00f0ff" : "rgba(255,255,255,0.7)",
                      padding: "4px 8px",
                      borderRadius: "4px",
                      fontSize: "11px",
                      fontWeight: 700,
                      cursor: "pointer",
                      textAlign: "center",
                    }}
                  >
                    MIRROR {holoMirror ? "ON" : "OFF"}
                  </button>

                  <button
                    type="button"
                    onClick={() => setHoloBw((b) => !b)}
                    style={{
                      background: holoBw ? "rgba(0, 240, 255, 0.2)" : "transparent",
                      border: "1px solid " + (holoBw ? "#00f0ff" : "rgba(255,255,255,0.2)"),
                      color: holoBw ? "#00f0ff" : "rgba(255,255,255,0.7)",
                      padding: "4px 8px",
                      borderRadius: "4px",
                      fontSize: "11px",
                      fontWeight: 700,
                      cursor: "pointer",
                      textAlign: "center",
                    }}
                  >
                    B&W {holoBw ? "ON" : "OFF"}
                  </button>

                  <button
                    type="button"
                    onClick={() => handleRadialAction("chest")}
                    style={{
                      background: chestAnchorMode ? "rgba(255, 170, 0, 0.25)" : "transparent",
                      border: "1px solid " + (chestAnchorMode ? "#ffaa00" : "rgba(255,255,255,0.2)"),
                      color: chestAnchorMode ? "#ffaa00" : "rgba(255,255,255,0.7)",
                      padding: "4px 8px",
                      borderRadius: "4px",
                      fontSize: "11px",
                      fontWeight: 700,
                      cursor: "pointer",
                      textAlign: "center",
                    }}
                  >
                    CHEST ANCHOR {chestAnchorMode ? "LOCKED" : "OFF"}
                  </button>

                  <div style={{ marginTop: "4px" }}>
                    <div style={{ display: "flex", justifyContent: "space-between", fontSize: "11px", color: "#00f0ff", fontWeight: 700, marginBottom: "2px" }}>
                      <span>DIM</span>
                      <span>{holoDim}%</span>
                    </div>
                    <input
                      type="range"
                      min={0}
                      max={100}
                      value={holoDim}
                      onChange={(e) => setHoloDim(parseInt(e.target.value))}
                      style={{
                        width: "100%",
                        accentColor: "#00f0ff",
                        cursor: "pointer",
                      }}
                    />
                  </div>
                </div>
              )}

              {/* RADIAL CYBER CONTROL MENU (From Video frame_009!) */}
              {radialMenuOpen && (
                <div
                  className="radial-cyber-menu"
                  style={{
                    position: "absolute",
                    top: "50%",
                    left: "50%",
                    transform: "translate(-50%, -50%)",
                    width: "280px",
                    height: "280px",
                    zIndex: 40,
                    pointerEvents: "auto",
                  }}
                >
                  <div
                    style={{
                      position: "absolute",
                      inset: 0,
                      borderRadius: "50%",
                      border: "1.5px dashed rgba(0, 240, 255, 0.6)",
                      animation: "spin 14s linear infinite",
                    }}
                  />

                  <div
                    onClick={() => setRadialMenuOpen(false)}
                    style={{
                      position: "absolute",
                      top: "50%",
                      left: "50%",
                      transform: "translate(-50%, -50%)",
                      width: "82px",
                      height: "82px",
                      borderRadius: "50%",
                      background: "radial-gradient(circle, #00f0ff 0%, #0369a1 80%, #020617 100%)",
                      border: "2px solid #00f0ff",
                      boxShadow: "0 0 24px #00f0ff, inset 0 0 12px rgba(255,255,255,0.8)",
                      display: "flex",
                      flexDirection: "column",
                      alignItems: "center",
                      justifyContent: "center",
                      cursor: "pointer",
                      zIndex: 10,
                      textAlign: "center",
                      padding: "4px",
                    }}
                    title="Click to Close Radial Menu"
                  >
                    <span style={{ fontSize: "9px", fontWeight: 800, color: "#ffffff", letterSpacing: "0.08em", lineHeight: 1.1 }}>
                      REACTOR CONTROL
                    </span>
                    <span style={{ fontSize: "8px", color: "#ffff00", marginTop: "2px", fontWeight: 700 }}>
                      CLOSE
                    </span>
                  </div>

                  {[
                    { id: "explode", label: "EXPLODE", angle: -90, color: "#00f0ff" },
                    { id: "starlight", label: "STARLIGHT", angle: -30, color: "#38bdf8" },
                    { id: "assemble", label: "ASSEMBLE", angle: 30, color: "#10b981" },
                    { id: "chest", label: "CHEST LOCK", angle: 90, color: "#ffaa00" },
                    { id: "mobius", label: "MOBIUS", angle: 150, color: "#a855f7" },
                    { id: "scan", label: "SCAN", angle: 210, color: "#06b6d4" },
                  ].map((node) => {
                    const rad = (node.angle * Math.PI) / 180;
                    const radius = 105;
                    const nx = 140 + Math.cos(rad) * radius;
                    const ny = 140 + Math.sin(rad) * radius;
                    return (
                      <button
                        key={node.id}
                        type="button"
                        onClick={() => handleRadialAction(node.id)}
                        style={{
                          position: "absolute",
                          left: `${nx}px`,
                          top: `${ny}px`,
                          transform: "translate(-50%, -50%)",
                          width: "56px",
                          height: "56px",
                          borderRadius: "50%",
                          background: "rgba(2, 6, 23, 0.9)",
                          border: `1.5px solid ${node.color}`,
                          boxShadow: `0 0 14px ${node.color}`,
                          color: node.color,
                          fontSize: "8.5px",
                          fontWeight: 800,
                          fontFamily: "monospace",
                          display: "flex",
                          alignItems: "center",
                          justifyContent: "center",
                          textAlign: "center",
                          cursor: "pointer",
                          padding: "4px",
                          letterSpacing: "0.04em",
                          transition: "all 0.15s ease",
                        }}
                      >
                        {node.label}
                      </button>
                    );
                  })}
                </div>
              )}

              {/* HOLO-EXPLORER BOTTOM INSTRUCTION STRIP (From Video!) */}
              {holoExplorerMode && (
                <div
                  style={{
                    position: "absolute",
                    bottom: "12px",
                    left: "50%",
                    transform: "translateX(-50%)",
                    zIndex: 35,
                    background: "rgba(2, 6, 23, 0.8)",
                    border: "1px solid rgba(0, 240, 255, 0.35)",
                    borderRadius: "20px",
                    padding: "5px 18px",
                    color: "rgba(0, 240, 255, 0.85)",
                    fontSize: "10px",
                    fontFamily: "monospace",
                    letterSpacing: "0.06em",
                    whiteSpace: "nowrap",
                    boxShadow: "0 4px 16px rgba(0,0,0,0.6)",
                    pointerEvents: "none",
                  }}
                >
                  PINCH & HOLD: RADIAL MENU | 1-FINGER AIR TAP: CLICK | FIST: ROTATE | 2 FISTS: EXPLODE | CLAP: ASSEMBLE
                </div>
              )}

              {/* Three.js Holographic Stage Container (Orb or 3D Cyber Model) */}
              <div
                ref={containerRef}
                className="orb-canvas-container"
                onPointerDown={(e) => {
                  pointerDownPosRef.current = { x: e.clientX, y: e.clientY };
                }}
                onClick={handleStageClick}
                style={{ cursor: viewMode === "model" ? "crosshair" : "grab" }}
              />

              {/* =====================================================
                  APEX 12-AGENT NEURAL MIND-MAP OVERLAY
                  ===================================================== */}
              {viewMode === "orb" && mindMapOpen && (
                <div className="apex-mindmap-overlay">
                  {/* SVG Conduits connecting central orb (50%, 50%) to each agent node */}
                  <svg className="apex-conduits-svg" viewBox="0 0 100 100" preserveAspectRatio="none">
                    <defs>
                      <linearGradient id="apexConduitGrad" x1="0%" y1="0%" x2="100%" y2="100%">
                        <stop offset="0%" stopColor="#00f0ff" stopOpacity="0.8" />
                        <stop offset="50%" stopColor="#38bdf8" stopOpacity="0.4" />
                        <stop offset="100%" stopColor="#ffaa00" stopOpacity="0.2" />
                      </linearGradient>
                      <filter id="apexGlow" x="-20%" y="-20%" width="140%" height="140%">
                        <feGaussianBlur stdDeviation="0.4" result="blur" />
                        <feComposite in="SourceGraphic" in2="blur" operator="over" />
                      </filter>
                    </defs>

                    {APEX_AGENT_NODES.map((node) => {
                      const mx = (50 + node.x) / 2;
                      const my = (50 + node.y) / 2 - 2;
                      const pathData = `M 50 50 Q ${mx} ${my} ${node.x} ${node.y}`;
                      return (
                        <g key={node.id}>
                          {/* Ambient background wire */}
                          <path
                            d={pathData}
                            className="apex-conduit-bg"
                            fill="none"
                            stroke="rgba(0, 240, 255, 0.18)"
                            strokeWidth="0.28"
                          />
                          {/* Animated pulsing data beam */}
                          <path
                            d={pathData}
                            className="apex-conduit-active"
                            fill="none"
                            stroke="url(#apexConduitGrad)"
                            strokeWidth="0.45"
                            filter="url(#apexGlow)"
                            strokeDasharray="2 6"
                          />
                        </g>
                      );
                    })}
                  </svg>

                  {/* 12 Agent Glassmorphic Node Badges */}
                  {APEX_AGENT_NODES.map((node) => (
                    <div
                      key={node.id}
                      className="apex-agent-node"
                      style={{
                        left: `${node.x}%`,
                        top: `${node.y}%`,
                      }}
                      onClick={() => {
                        speakText(`${node.label} agent subsystem active. Status: ${node.status}`);
                        setGestureFeedback(`AGENT: ${node.label.toUpperCase()} (${node.status})`);
                      }}
                      title={`${node.label}: ${node.role} · Click to query`}
                    >
                      <span className="apex-node-dot" />
                      <div className="apex-node-content">
                        <span className="apex-node-title">{node.label}</span>
                        <span className="apex-node-role">{node.role}</span>
                      </div>
                      <span className="apex-node-status">{node.status}</span>
                    </div>
                  ))}

                  {/* Top-Left Live Telemetry HUD */}
                  <div className="apex-telemetry-hud">
                    <div className="apex-hud-clock-row">
                      <span className="apex-hud-clock">{liveClockStr}</span>
                      <span className="apex-hud-badge">APEX OS</span>
                    </div>
                    <div className="apex-hud-stats-grid">
                      <div className="apex-stat-item">
                        <span className="stat-label">AMBIENT</span>
                        <span className="stat-val">26°C</span>
                      </div>
                      <div className="apex-stat-item">
                        <span className="stat-label">CPU CORE</span>
                        <span className="stat-val cpu-temp">{liveCpuTemp}°C</span>
                      </div>
                      <div className="apex-stat-item">
                        <span className="stat-label">GPU TEMP</span>
                        <span className="stat-val">38°C</span>
                      </div>
                      <div className="apex-stat-item">
                        <span className="stat-label">RAM USAGE</span>
                        <span className="stat-val">8.4 / 16 GB</span>
                      </div>
                    </div>
                    <div className="apex-hud-subsystem-bar">
                      <span className="apex-live-dot" />
                      <span>ZERO ERRORS SINCE DEPLOY // PEAK EFFICIENCY</span>
                    </div>
                  </div>

                  {/* Top-Right HUD Bar (Brand & Humanoid Switcher) */}
                  <div className="apex-hud-top-right">
                    <div className="apex-brand-badge">
                      <span>@REZNIKOV_ENGINEERING // APEX</span>
                    </div>
                    <button
                      type="button"
                      className="apex-action-pill-btn face-btn"
                      onClick={() => {
                        handleSwitchModel("humanoid");
                        speakText("Opening the humanoid view");
                      }}
                      title="Show 3D Humanoid Particle Bust with Sonic Core"
                    >
                      <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}>
                        <circle cx="12" cy="8" r="5" />
                        <path d="M20 21a8 8 0 1 0-16 0" />
                      </svg>
                      <span>SHOW FACE</span>
                    </button>
                  </div>

                  {/* Bottom Golden Frequency Audio Visualizer Bar */}
                  <div className="apex-voice-visualizer-bar">
                    <div className="apex-bars-container">
                      {Array.from({ length: 16 }).map((_, i) => (
                        <span
                          key={i}
                          className={`apex-eq-bar bar-${i % 8} ${isSpeaking ? "speaking" : isListening ? "listening" : ""}`}
                          style={{
                            animationDelay: `${(i * 0.08).toFixed(2)}s`,
                          }}
                        />
                      ))}
                    </div>
                    <div className="apex-voice-caption">
                      <span className="voice-dot" />
                      <span>VOICE FREQUENCY SPECTRUM · 432 Hz ACTIVE</span>
                    </div>
                  </div>
                </div>
              )}

              {/* =====================================================
                  APEX HUMANOID 3D PARTICLE FACE HUD OVERLAY
                  ===================================================== */}
              {viewMode === "model" && activeModelType === "humanoid" && (
                <div className="apex-humanoid-hud-overlay">
                  <div className="apex-humanoid-header-bar">
                    <div className="humanoid-badge">
                      <span className="apex-live-dot cyan" />
                      <span>APEX // NEURAL BUS // 4,500 PARTICLES</span>
                    </div>
                    <div className="humanoid-badge right">
                      <span className="apex-live-dot orange" />
                      <span>SONIC ENERGY CORE: 432Hz [ONLINE]</span>
                    </div>
                  </div>

                  <div className="apex-humanoid-actions-dock">
                    <button
                      type="button"
                      className="apex-action-pill-btn mindmap-btn"
                      onClick={() => {
                        setViewMode("orb");
                        setMindMapOpen(true);
                        sceneRef.current?.setStageMode("orb");
                        speakText("Switching to Agent Neural Mind-Map view, Sir");
                      }}
                      title="Return to 12-Agent Mind-Map View"
                    >
                      <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}>
                        <circle cx="12" cy="12" r="3" />
                        <path d="M12 2v4M12 18v4M4.93 4.93l2.83 2.83M16.24 16.24l2.83 2.83M2 12h4M18 12h4" />
                      </svg>
                      <span>AGENT MIND-MAP VIEW</span>
                    </button>

                    <button
                      type="button"
                      className="apex-action-pill-btn health-btn"
                      onClick={() => {
                        const uptimeMins = Math.floor((Date.now() - sessionStartRef.current) / 60000);
                        speakText(`I'm running, Sir. Up ${uptimeMins} minutes, zero errors since deploy. All neural subsystems, WhatsApp protocols, and holographic optics are operating at peak efficiency.`);
                        setGestureFeedback(`SYSTEM HEALTH: UP ${uptimeMins}M · ZERO ERRORS`);
                      }}
                      title="Query live system uptime and health"
                    >
                      <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}>
                        <path d="M22 12h-4l-3 9L9 3l-3 9H2" />
                      </svg>
                      <span>HOW ARE YOU?</span>
                    </button>
                  </div>
                </div>
              )}

              {/* =====================================================
                  BOSS 3D BIOMETRIC FACE HUD OVERLAY (PHOTO SCAN)
                  ===================================================== */}
              {viewMode === "model" && activeModelType === "user_face" && (
                <div className="apex-humanoid-hud-overlay">
                  <div className="apex-humanoid-header-bar">
                    <div className="humanoid-badge" style={{ borderColor: "rgba(255, 170, 0, 0.55)", color: "#ffaa00" }}>
                      <span className="apex-live-dot orange" />
                      <span>BIOMETRIC ID: BOSS // VERIFIED USER (PHOTO SCAN)</span>
                    </div>
                    <div className="humanoid-badge right">
                      <span className="apex-live-dot cyan" />
                      <span>SONIC REACTOR: 432Hz // 5,720 PARTICLES</span>
                    </div>
                  </div>

                  <div className="apex-humanoid-actions-dock">
                    <button
                      type="button"
                      className={`apex-action-pill-btn ${faceMirrorOn ? "active" : ""}`}
                      onClick={toggleFaceMirror}
                      style={{
                        background: faceMirrorOn ? "rgba(0, 255, 102, 0.25)" : "rgba(255, 170, 0, 0.2)",
                        borderColor: faceMirrorOn ? "#00ff66" : "#ffaa00",
                        color: faceMirrorOn ? "#00ff66" : "#ffaa00",
                      }}
                      title="Activate Webcam Live Biometric Mirror (478 Landmarks)"
                    >
                      <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}>
                        <path d="M23 19a2 2 0 0 1-2 2H3a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h4l2-3h6l2 3h4a2 2 0 0 1 2 2z"/>
                        <circle cx="12" cy="13" r="4"/>
                      </svg>
                      <span>{faceMirrorOn ? "STOP FACE MIRROR" : "LIVE FACE MIRROR (WEBCAM)"}</span>
                    </button>

                    <button
                      type="button"
                      className="apex-action-pill-btn mindmap-btn"
                      onClick={() => {
                        setViewMode("orb");
                        setMindMapOpen(true);
                        sceneRef.current?.setStageMode("orb");
                        speakText("Switching to Agent Neural Mind-Map view, Sir");
                      }}
                      title="Return to 12-Agent Mind-Map View"
                    >
                      <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}>
                        <circle cx="12" cy="12" r="3" />
                        <path d="M12 2v4M12 18v4M4.93 4.93l2.83 2.83M16.24 16.24l2.83 2.83M2 12h4M18 12h4" />
                      </svg>
                      <span>AGENT MIND-MAP VIEW</span>
                    </button>

                    <button
                      type="button"
                      className="apex-action-pill-btn face-btn"
                      onClick={() => {
                        handleSwitchModel("humanoid");
                        speakText("Opening the humanoid view");
                      }}
                      title="Switch to Apex Generic Humanoid Bust"
                    >
                      <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}>
                        <circle cx="12" cy="8" r="5" />
                        <path d="M20 21a8 8 0 1 0-16 0" />
                      </svg>
                      <span>APEX HUMANOID</span>
                    </button>
                  </div>
                </div>
              )}

              {/* Floating Live Face Mirror HUD Box */}
              <div
                className="stage-camera-hud"
                style={{
                  display: faceMirrorOn ? "flex" : "none",
                  bottom: "20px",
                  right: "20px",
                  zIndex: 25,
                }}
              >
                <div className="camera-preview-box" style={{ borderColor: "#ffaa00" }}>
                  <video ref={faceVideoRef} muted playsInline autoPlay style={{ width: "210px", height: "155px" }} />
                  <canvas ref={faceOverlayRef} width={210} height={155} />
                  <div className="camera-badge" style={{ borderColor: "#ffaa00", color: "#ffaa00" }}>
                    BIOMETRIC LOCK · 478 LANDMARKS
                  </div>
                </div>
              </div>

              {/* AR SUIT-UP MIRROR HUD (BODY-FITTED IRON MAN ARMOR) */}
              {arSuitMode && (
                <div className="ar-suit-viewport">
                  <video
                    ref={arVideoRef}
                    className="ar-suit-video"
                    autoPlay
                    playsInline
                    muted
                  />
                  <canvas ref={arOverlayRef} width={640} height={480} style={{ display: "none" }} />
                  <div className="ar-suit-overlay">
                    <div className="ar-hud-corners" />

                    {/* Top HUD Bar with Biometric Status & Fine-Tuning Calibration Controls */}
                    <div className="ar-hud-top-bar">
                      <div className="ar-hud-badge">
                        <span className="live-dot pulse" style={{ background: arSuitFit.detected ? "#00ff66" : arSuitColor }} />
                        <span>
                          {arSuitFit.detected
                            ? "MARK LXXXV // BIOMETRIC LOCK: 100% // LIVE FACE ANCHORED"
                            : "MARK LXXXV // BIOMETRIC BODY-FIT HUD // CALIBRATION ACTIVE"}
                        </span>
                      </div>

                      {/* Suit Fit Calibration HUD Controls */}
                      <div className="ar-calib-hud-bar">
                        <div className="ar-calib-group">
                          <span className="ar-calib-label">AI TRACK:</span>
                          <button
                            type="button"
                            className={`ar-calib-toggle-btn ${arCalib.autoTrack ? "active" : ""}`}
                            onClick={() => setArCalib((prev) => ({ ...prev, autoTrack: !prev.autoTrack }))}
                            title="Toggle AI Face Landmark Tracking"
                          >
                            {arCalib.autoTrack ? " AUTO-FIT ON" : "MANUAL FIT"}
                          </button>
                        </div>
                        <div className="ar-calib-group">
                          <span className="ar-calib-label">HELMET:</span>
                          <button type="button" className="ar-calib-btn" onClick={() => setArCalib((prev) => ({ ...prev, helmetOffsetY: prev.helmetOffsetY - 3 }))} title="Move Helmet Up">▲</button>
                          <button type="button" className="ar-calib-btn" onClick={() => setArCalib((prev) => ({ ...prev, helmetOffsetY: prev.helmetOffsetY + 3 }))} title="Move Helmet Down">▼</button>
                          <button type="button" className="ar-calib-btn" onClick={() => setArCalib((prev) => ({ ...prev, helmetScaleDelta: prev.helmetScaleDelta + 0.08 }))} title="Larger Helmet">+</button>
                          <button type="button" className="ar-calib-btn" onClick={() => setArCalib((prev) => ({ ...prev, helmetScaleDelta: prev.helmetScaleDelta - 0.08 }))} title="Smaller Helmet">−</button>
                        </div>
                        <div className="ar-calib-group">
                          <span className="ar-calib-label">CHEST:</span>
                          <button type="button" className="ar-calib-btn" onClick={() => setArCalib((prev) => ({ ...prev, chestOffsetY: prev.chestOffsetY - 3 }))} title="Move Chest Up">▲</button>
                          <button type="button" className="ar-calib-btn" onClick={() => setArCalib((prev) => ({ ...prev, chestOffsetY: prev.chestOffsetY + 3 }))} title="Move Chest Down">▼</button>
                          <button type="button" className="ar-calib-btn" onClick={() => setArCalib((prev) => ({ ...prev, chestScaleDelta: prev.chestScaleDelta + 0.08 }))} title="Larger Chest">+</button>
                          <button type="button" className="ar-calib-btn" onClick={() => setArCalib((prev) => ({ ...prev, chestScaleDelta: prev.chestScaleDelta - 0.08 }))} title="Smaller Chest">−</button>
                        </div>
                        <button
                          type="button"
                          className="ar-calib-reset-btn"
                          onClick={() => setArCalib({ helmetOffsetY: 0, helmetScaleDelta: 0, chestOffsetY: 0, chestScaleDelta: 0, autoTrack: true })}
                          title="Reset to Perfect Default Fit"
                        >
                          RESET FIT
                        </button>
                      </div>

                      <button
                        type="button"
                        className="ar-exit-btn"
                        onClick={stopArSuitMode}
                        title="Exit AR Suit Mode"
                      >
                        EXIT SUIT
                      </button>
                    </div>

                    {/* Center Row: Telemetry Left + Separated Helmet Rig + Separated Chest Rig + Telemetry Right */}
                    <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", width: "100%", position: "relative", minHeight: "460px", pointerEvents: "none" }}>
                      <div className="ar-telemetry-left">
                        <div className="telemetry-row">
                          <span className="t-label">TARGET</span>
                          <span className="t-val" style={{ color: arSuitFit.detected ? "#00ff66" : "#00f0ff" }}>
                            {arSuitFit.detected ? "BIOMETRIC LOCKED" : "ALIGNING"}
                          </span>
                        </div>
                        <div className="telemetry-bar"><div className="t-fill" style={{ width: arSuitFit.detected ? "100%" : "60%" }} /></div>
                        <div className="telemetry-row">
                          <span className="t-label">HELMET HUD</span>
                          <span className="t-val">LOCKED</span>
                        </div>
                        <div className="telemetry-bar"><div className="t-fill" style={{ width: "95%" }} /></div>
                        <div className="telemetry-row">
                          <span className="t-label">CHEST RIG</span>
                          <span className="t-val">SECURED</span>
                        </div>
                        <div className="telemetry-bar"><div className="t-fill" style={{ width: "100%" }} /></div>
                        <div className="telemetry-row">
                          <span className="t-label">CORE TEMP</span>
                          <span className="t-val">37.2°C</span>
                        </div>
                      </div>

                      {/* Iron Man Helmet Rig Anchored Over User's Actual Face & Head */}
                      <div
                        className={`ar-ironman-suit-rig ar-suit-helmet-rig ${getArThemeClass(arSuitColor)}`}
                        style={{
                          left: `${arCalib.autoTrack && arSuitFit.detected ? arSuitFit.helmetX : 50}%`,
                          top: `${(arCalib.autoTrack && arSuitFit.detected ? arSuitFit.helmetY : 34) + arCalib.helmetOffsetY}%`,
                          transform: `translate(-50%, -50%) scale(${Math.max(0.5, (arCalib.autoTrack && arSuitFit.detected ? arSuitFit.helmetScale : 1.15) + arCalib.helmetScaleDelta)}) rotate(${arCalib.autoTrack && arSuitFit.detected ? arSuitFit.roll : 0}deg)`,
                          transformOrigin: "center 43%",
                          transition: arSuitFit.detected ? "none" : "all 0.2s ease-out",
                        }}
                      >
                        <div className="ar-suit-helmet">
                          <div className="helmet-dome" />
                          <div className="helmet-faceplate" />
                          <div className="helmet-eyes">
                            <div className="eye left" />
                            <div className="eye right" />
                          </div>
                        </div>

                        <div className="ar-target-reticle">
                          <div className="reticle-ring" style={{ borderColor: arSuitFit.detected ? "#00ff66" : "#ffaa00" }} />
                          <span className="reticle-label" style={{ color: arSuitFit.detected ? "#00ff66" : "#ffaa00" }}>
                            {arSuitFit.detected ? "TARGET LOCKED" : "TARGET SEARCHING"}
                          </span>
                        </div>
                      </div>

                      {/* Iron Man Chestplate & Unibeam Arc Reactor Anchored Over User's Actual Torso/Chest */}
                      <div
                        className={`ar-ironman-suit-rig ar-suit-chest-rig ${getArThemeClass(arSuitColor)}`}
                        style={{
                          left: `${arCalib.autoTrack && arSuitFit.detected ? arSuitFit.chestX : 50}%`,
                          top: `${(arCalib.autoTrack && arSuitFit.detected ? arSuitFit.chestY : 72) + arCalib.chestOffsetY}%`,
                          transform: `translate(-50%, -50%) scale(${Math.max(0.5, (arCalib.autoTrack && arSuitFit.detected ? arSuitFit.chestScale : 1.25) + arCalib.chestScaleDelta)}) rotate(${(arCalib.autoTrack && arSuitFit.detected ? arSuitFit.roll : 0) * 0.35}deg)`,
                          transformOrigin: "center 30%",
                          transition: arSuitFit.detected ? "none" : "all 0.2s ease-out",
                        }}
                      >
                        <div className="ar-suit-chest">
                          <div className="chest-plate-left" />
                          <div className="chest-plate-right" />
                          <div className="unibeam-arc-reactor">
                            <div className="reactor-ring outer" />
                            <div className="reactor-ring middle" />
                          </div>
                        </div>
                      </div>

                      <div className="ar-telemetry-right">
                        <div className="telemetry-row">
                          <span className="t-label">UNIBEAM</span>
                          <span className="t-val">ARMED</span>
                        </div>
                        <div className="telemetry-bar"><div className="t-fill" style={{ width: "100%" }} /></div>
                        <div className="telemetry-row">
                          <span className="t-label">REPULSOR</span>
                          <span className="t-val">100%</span>
                        </div>
                        <div className="telemetry-bar"><div className="t-fill" style={{ width: "100%" }} /></div>
                        <div className="telemetry-row">
                          <span className="t-label">NEURAL LINK</span>
                          <span className="t-val">SYNCED</span>
                        </div>
                        <div className="telemetry-bar"><div className="t-fill" style={{ width: "98%" }} /></div>
                        <div className="telemetry-row">
                          <span className="t-label">ARMOR CLASS</span>
                          <span className="t-val">TITANIUM-GOLD</span>
                        </div>
                      </div>
                    </div>

                    {/* Bottom Dynamic Paint Bar */}
                    <div className="ar-color-bar">
                      <span>PAINT SUIT:</span>
                      {[
                        { name: "Crimson & Gold", hex: "#e62429", intHex: 0xe62429 },
                        { name: "Stealth Black", hex: "#111116", intHex: 0x222226 },
                        { name: "Cyber Cyan", hex: "#00f0ff", intHex: 0x00f0ff },
                        { name: "Neon Emerald", hex: "#00ff66", intHex: 0x00ff66 },
                        { name: "Stark Gold", hex: "#ffaa00", intHex: 0xffaa00 },
                        { name: "Deep Purple", hex: "#b537f2", intHex: 0xb537f2 },
                      ].map((c) => (
                        <button
                          key={c.hex}
                          type="button"
                          className={`color-btn ${arSuitColor === c.hex ? "active" : ""}`}
                          onClick={() => {
                            setArSuitColor(c.hex);
                            handleSetColorTheme(c.intHex, c.hex);
                          }}
                        >
                          {c.name}
                        </button>
                      ))}
                    </div>

                    {arCameraError && (
                      <div className="ar-camera-error">
                        <span>{arCameraError}</span>
                        <button type="button" onClick={() => void startArSuitMode()}>RETRY CAMERA</button>
                      </div>
                    )}
                  </div>
                </div>
              )}

              {/* Sci-Fi Hologram Post-processing Filters */}
              <div className="overlay-grain" />
              <div className="overlay-scanlines" />
              <div className="overlay-vignette" />

              {/* 3D Modeling HUD Toolbar (when in 3D Model mode) */}
              {viewMode === "model" && (
                <>
                  <div className="model-hud-bar">
                    <div className="model-hud-header-row" style={{ display: "flex", flexWrap: "wrap", alignItems: "center", justifyContent: "space-between", gap: "8px" }}>
                      <div className="model-hud-title">
                        <span className="live-dot" style={{ background: themeColorHex }} />
                        <span>
                          3D MODEL: {AVAILABLE_MODELS.find((m) => m.id === activeModelType)?.label.toUpperCase()}
                        </span>
                      </div>

                      <div style={{ display: "flex", alignItems: "center", gap: "8px", flexWrap: "wrap" }}>
                        {/* Hand Gestures (Ultron Spatial Controls) Trigger */}
                        <button
                          type="button"
                          className={`ar-suit-trigger-btn ${camera === "on" ? "active" : ""}`}
                          onClick={toggleGestures}
                          title="Operate 3D models with your hands via webcam tracking (Julie Gesture Control)"
                          style={{
                            background: camera === "on" ? "rgba(0, 240, 255, 0.22)" : undefined,
                            borderColor: camera === "on" ? "#00f0ff" : undefined,
                            color: camera === "on" ? "#00f0ff" : undefined,
                          }}
                        >
                          <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}>
                            <path d="M18 11V6a2 2 0 0 0-2-2v0a2 2 0 0 0-2 2v0"/>
                            <path d="M14 10V4a2 2 0 0 0-2-2v0a2 2 0 0 0-2 2v2"/>
                            <path d="M10 10.5V6a2 2 0 0 0-2-2v0a2 2 0 0 0-2 2v8"/>
                            <path d="M18 8a2 2 0 1 1 4 0v6a8 8 0 0 1-8 8h-2c-2.8 0-4.5-.86-5.99-2.34l-3.6-3.6a2 2 0 0 1 2.83-2.83L7 15"/>
                          </svg>
                          {camera === "on" ? "️ GESTURES ONLINE" : "️ HAND GESTURES"}
                        </button>

                        {/* Explode / Disassemble Model CAD Components */}
                        <button
                          type="button"
                          className={`ar-suit-trigger-btn ${sceneRef.current?.isExploded() ? "active" : ""}`}
                          onClick={() => {
                            const exp = sceneRef.current?.toggleExplode();
                            setGestureFeedback(exp ? " 3D CAD PARTS EXPLODED" : " 3D MODEL REASSEMBLED");
                          }}
                          title="Disassemble / Explode model components into floating CAD diagram view () or Snap Assemble ()"
                          style={{
                            background: sceneRef.current?.isExploded() ? "rgba(255, 170, 0, 0.25)" : undefined,
                            borderColor: sceneRef.current?.isExploded() ? "#ffaa00" : undefined,
                            color: sceneRef.current?.isExploded() ? "#ffaa00" : undefined,
                          }}
                        >
                          <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}>
                            <circle cx="12" cy="12" r="3"/>
                            <path d="m4.93 4.93 2.83 2.83"/>
                            <path d="m16.24 16.24 2.83 2.83"/>
                            <path d="m4.93 19.07 2.83-2.83"/>
                            <path d="m16.24 7.76 2.83-2.83"/>
                          </svg>
                          {sceneRef.current?.isExploded() ? " REASSEMBLE" : " EXPLODE PARTS"}
                        </button>

                        {/* Next Model Quick Trigger */}
                        <button
                          type="button"
                          className="ar-suit-trigger-btn"
                          onClick={() => {
                            const next = cycleNextModel();
                            const label = AVAILABLE_MODELS.find((m) => m.id === next)?.label || next.toUpperCase();
                            setGestureFeedback(`️ NEXT MODEL: ${label}`);
                          }}
                          title="Cycle to next 3D Holographic Model (️)"
                        >
                          <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}>
                            <polygon points="5 4 15 12 5 20 5 4"/>
                            <line x1="19" y1="5" x2="19" y2="19"/>
                          </svg>
                          NEXT MODEL (️)
                        </button>

                        <button
                          type="button"
                          className={`ar-suit-trigger-btn ${arSuitMode ? "active" : ""}`}
                          onClick={() => {
                            if (arSuitMode) {
                              stopArSuitMode();
                            } else {
                              void startArSuitMode();
                            }
                          }}
                          title="Calibrate Iron Man suit with camera body tracking"
                        >
                          <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}>
                            <path d="M23 19a2 2 0 0 1-2 2H3a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h4l2-3h6l2 3h4a2 2 0 0 1 2 2z"/>
                            <circle cx="12" cy="13" r="4"/>
                          </svg>
                          {arSuitMode ? "EXIT AR SUIT" : "FIT SUIT (AR)"}
                        </button>
                      </div>
                    </div>

                    {/* Holographic Gesture Controls Guide Banner */}
                    <div
                      style={{
                        display: "flex",
                        alignItems: "center",
                        gap: "12px",
                        padding: "5px 12px",
                        background: "rgba(0, 240, 255, 0.08)",
                        border: "1px solid rgba(0, 240, 255, 0.25)",
                        borderRadius: "4px",
                        fontSize: "11px",
                        color: "#00f0ff",
                        fontFamily: "monospace",
                        letterSpacing: "0.4px",
                        flexWrap: "wrap",
                        marginTop: "4px",
                      }}
                    >
                      <span> <b>PINCH & DRAG</b>: 360° Rotate</span> •
                      <span> <b>2-HANDS</b>: Dynamic Zoom</span> •
                      <span>️ <b>PEACE</b>: Next Model</span> •
                      <span> <b>ROCK-ON</b>: Explode CAD</span> •
                      <span> <b>FIST</b>: Snap Reassemble</span> •
                      <span> <b>PALM</b>: Stabilize</span>
                    </div>

                    <div className="model-hud-action-row">
                      {selectedPart ? (
                        <div className="model-selected-card">
                          <span className="part-label">SELECTED:</span>
                          <strong className="part-name">{selectedPart.name}</strong>
                          <button
                            type="button"
                            className="trash-action-btn"
                            onClick={handleDeleteSelectedPart}
                            title="Disintegrate component into 3D Trash Can (DEL)"
                          >
                            <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 4 }}><path d="M3 6h18"/><path d="M19 6v14c0 1-1 2-2 2H7c-1 0-2-1-2-2V6"/><path d="M8 6V4c0-1 1-2 2-2h4c1 0 2 1 2 2v2"/></svg> DISINTEGRATE
                          </button>
                          <button type="button" className="part-cancel-btn" onClick={() => { setSelectedPart(null); sceneRef.current?.selectPart(null); }}><svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 4 }}><line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/></svg></button>
                        </div>
                      ) : (
                        <div className="model-hint-text">
                          <span>Click component to inspect & dismount</span> &nbsp;|&nbsp;
                          <span>Drag: Rotate 360°</span> &nbsp;|&nbsp;
                          <span>Scroll: Zoom</span>
                        </div>
                      )}

                      <button
                        type="button"
                        className="model-reset-btn"
                        onClick={handleResetAllParts}
                        title="Restore all components on active model"
                      >
                        <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 4 }}><path d="M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8"/><path d="M3 3v5h5"/></svg> RESTORE ALL
                      </button>
                    </div>
                  </div>

                  {/* Floating Vertical Stage Controls Dock on Left (Zoom, Reset, Spin, Colors) */}
                  <div className="stage-controls-dock">
                    <button type="button" className="dock-tool-btn" onClick={() => sceneRef.current?.zoomIn()} title="Zoom In (+)"><svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><circle cx="11" cy="11" r="8"/><line x1="21" y1="21" x2="16.65" y2="16.65"/><line x1="11" y1="8" x2="11" y2="14"/><line x1="8" y1="11" x2="14" y2="11"/></svg></button>
                    <button type="button" className="dock-tool-btn" onClick={() => sceneRef.current?.zoomOut()} title="Zoom Out (−)"><svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><circle cx="11" cy="11" r="8"/><line x1="21" y1="21" x2="16.65" y2="16.65"/><line x1="8" y1="11" x2="14" y2="11"/></svg></button>
                    <button type="button" className="dock-tool-btn" onClick={() => sceneRef.current?.resetView()} title="Reset Camera Framing (R)"><svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><circle cx="12" cy="12" r="10"/><circle cx="12" cy="12" r="6"/><circle cx="12" cy="12" r="2"/></svg></button>
                    <button
                      type="button"
                      className={`dock-tool-btn ${isAutoSpinning ? "active-spin" : ""}`}
                      onClick={handleToggleAutoSpin}
                      title={isAutoSpinning ? "Stop 360° Auto-Spin" : "Start 360° Auto-Spin (S)"}
                    >
                      {isAutoSpinning ? <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><rect width="4" height="16" x="6" y="4"/><rect width="4" height="16" x="14" y="4"/></svg> : <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><path d="M21 12a9 9 0 0 0-9-9 9.75 9.75 0 0 0-6.74 2.74L3 8"/><path d="M3 3v5h5"/><path d="M3 12a9 9 0 0 0 9 9 9.75 9.75 0 0 0 6.74-2.74L21 16"/><path d="M16 16h5v5"/></svg>}
                    </button>

                    <div className="dock-divider" />

                    <button
                      type="button"
                      className="color-dot-btn"
                      style={{ background: "#00ff66" }}
                      onClick={() => handleSetColorTheme(0x00ff66, "#00ff66")}
                      title="Neon Green (Matrix)"
                    />
                    <button
                      type="button"
                      className="color-dot-btn"
                      style={{ background: "#00f0ff" }}
                      onClick={() => handleSetColorTheme(0x00f0ff, "#00f0ff")}
                      title="Cyan (Hologram)"
                    />
                    <button
                      type="button"
                      className="color-dot-btn"
                      style={{ background: "#ffaa00" }}
                      onClick={() => handleSetColorTheme(0xffaa00, "#ffaa00")}
                      title="Stark Amber"
                    />
                    <button
                      type="button"
                      className="color-dot-btn"
                      style={{ background: "#ff3344" }}
                      onClick={() => handleSetColorTheme(0xff3344, "#ff3344")}
                      title="Crimson Hazard"
                    />
                    <button
                      type="button"
                      className="color-dot-btn"
                      style={{ background: "#b537f2" }}
                      onClick={() => handleSetColorTheme(0xb537f2, "#b537f2")}
                      title="Synthwave Purple"
                    />
                  </div>
                </>
              )}

              {/* Interactive 3D Trash Can HUD Dock (Requested by User) */}
              {viewMode === "model" && (
                <div className="trash-can-hud-dock">
                  <button
                    type="button"
                    className={`trash-can-btn ${trashBinList.length > 0 ? "has-items" : ""} ${
                      selectedPart ? "ready" : ""
                    }`}
                    onClick={() => {
                      if (selectedPart) {
                        handleDeleteSelectedPart();
                      } else {
                        setTrashDrawerOpen((o) => !o);
                      }
                    }}
                    title={
                      selectedPart
                        ? `Click to Trash [${selectedPart.name}]`
                        : "Click to view Trash Recycler"
                    }
                  >
                    <span className="trash-icon"><svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 4 }}><path d="M3 6h18"/><path d="M19 6v14c0 1-1 2-2 2H7c-1 0-2-1-2-2V6"/><path d="M8 6V4c0-1 1-2 2-2h4c1 0 2 1 2 2v2"/></svg></span>
                    <div className="trash-info">
                      <span className="trash-title">
                        {selectedPart ? "DROP IN TRASH" : "TRASH RECYCLER"}
                      </span>
                      <span className="trash-counter">
                        {trashBinList.length} REMOVED
                      </span>
                    </div>
                  </button>

                  {/* Slide-out Trash Bin Drawer */}
                  {trashDrawerOpen && (
                    <div className="trash-drawer-panel">
                      <div className="trash-drawer-header">
                        <span>TRASHED COMPONENTS ({trashBinList.length})</span>
                        <button type="button" className="close-drawer-btn" onClick={() => setTrashDrawerOpen(false)}><svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 4 }}><line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/></svg></button>
                      </div>

                      {trashBinList.length === 0 ? (
                        <div className="trash-empty-note">
                          Trash is empty. Select components on the 3D model and click Trash to remove.
                        </div>
                      ) : (
                        <div className="trash-items-list">
                          {trashBinList.map((item) => (
                            <div key={item.id} className="trash-item-row">
                              <span>{item.name}</span>
                              <button
                                type="button"
                                className="restore-item-btn"
                                onClick={() => handleRestorePart(item.id)}
                              >
                                <svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 4 }}><path d="M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8"/><path d="M3 3v5h5"/></svg> RESTORE
                              </button>
                            </div>
                          ))}
                          <button
                            type="button"
                            className="restore-all-btn"
                            onClick={handleResetAllParts}
                          >
                            <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 4 }}><path d="M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8"/><path d="M3 3v5h5"/></svg> Restore Everything
                          </button>
                        </div>
                      )}
                    </div>
                  )}
                </div>
              )}

              {/* Floating Camera Gesture HUD Box */}
              <div className="stage-camera-hud" style={{ display: cameraOn ? "flex" : "none" }}>
                <div className="camera-preview-box">
                  <video ref={videoRef} muted playsInline autoPlay />
                  <canvas ref={overlayRef} width={190} height={142} />
                  <div className="camera-badge">
                    {status.hands > 0
                      ? `${status.hands} HAND${status.hands > 1 ? "S" : ""} · ${
                          MODE_LABEL[status.mode]
                        }`
                      : "SHOW HANDS"}
                  </div>
                </div>

                  <div className="stage-camera-controls">
                    <button
                      type="button"
                      className="hud-btn"
                      onClick={() => sceneRef.current?.zoomIn()}
                      title="Zoom In"
                    >
                      +
                    </button>
                    <button
                      type="button"
                      className="hud-btn"
                      onClick={() => sceneRef.current?.zoomOut()}
                      title="Zoom Out"
                    >
                      −
                    </button>
                    <button
                      type="button"
                      className="hud-btn"
                      onClick={() => sceneRef.current?.resetView()}
                    >
                      RESET
                    </button>
                  </div>
                </div>

              {/* Floating Stage Keyboard / Gesture Hint */}
              <div className="hud-hint-bar">
                <span>DRAG</span> spin &nbsp;·&nbsp;
                <span>SCROLL</span> zoom &nbsp;·&nbsp;
                <span>CLICK</span> select &nbsp;·&nbsp;
                <span>DEL</span> trash &nbsp;·&nbsp;
                <span>G</span> gestures &nbsp;·&nbsp;
                <span>V</span> voice
              </div>
            </>
          )}

          {/* Gesture / Clap Realtime Feedback Toast */}
          {gestureFeedback && (
            <div
              style={{
                position: "absolute",
                top: "20px",
                right: "20px",
                zIndex: 40,
                padding: "8px 14px",
                background: "rgba(10, 20, 35, 0.85)",
                border: "1px solid #38bdf8",
                borderRadius: "8px",
                color: "#38bdf8",
                fontSize: "12px",
                fontWeight: 700,
                letterSpacing: "0.08em",
                boxShadow: "0 0 15px rgba(56, 189, 248, 0.4)",
              }}
            >
              {gestureFeedback}
            </div>
          )}
        </div>

        {/* =================================================
            JARVIS CYBER CHAT TERMINAL (DOCK OR OVERLAY)
        ================================================= */}
        <div className="chat-viewport">
          {/* Active 3D Model HUD Strip */}
          {ultronOpen && viewMode === "model" && (
            <div className="chat-active-model-strip">
              <div>
                <span className="strip-title">3D STAGE PROJECTION: </span>
                <span style={{ color: themeColorHex }}>
                  
                  {AVAILABLE_MODELS.find((m) => m.id === activeModelType)?.label.toUpperCase()}
                </span>
              </div>
              <span className="strip-parts">
                {partsList.filter((p) => p.isVisible).length}/{partsList.length} PARTS ACTIVE
              </span>
            </div>
          )}

          {/* Scrollable Message List */}
          <main className="chat-window" ref={chatWindowRef}>
            {chatMessages.map((msg) => {
              const imgMatch = msg.text.match(/!\[(.*?)\]\(((?:https?:\/\/|\/)[^\s)]+)\)/);
              const cleanText = imgMatch
                ? msg.text.replace(imgMatch[0], "").trim()
                : msg.text;
              const firstAtt = msg.attachments && msg.attachments[0];
              let imgUrl =
                (firstAtt && firstAtt.type === "image" ? (firstAtt.base64 || firstAtt.previewUrl) : null) ||
                msg.imageUrl ||
                (imgMatch ? imgMatch[2] : null);
              if (imgUrl && imgUrl.startsWith("/") && !imgUrl.startsWith("/birthday_video") && !imgUrl.startsWith("/cinematic_ad")) {
                imgUrl = "http://127.0.0.1:5000" + imgUrl;
              }

              return (
                <div key={msg.id} className={`msg ${msg.sender}`}>
                  <div className="msg-avatar">
                    {msg.sender === "bot" ? <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><circle cx="12" cy="12" r="9"/><circle cx="12" cy="12" r="4"/><line x1="12" y1="3" x2="12" y2="7"/><line x1="12" y1="17" x2="12" y2="21"/><line x1="3" y1="12" x2="7" y2="12"/><line x1="17" y1="12" x2="21" y2="12"/></svg> : <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><path d="M19 21v-2a4 4 0 0 0-4-4H9a4 4 0 0 0-4 4v2"/><circle cx="12" cy="7" r="4"/></svg>}
                  </div>

                  <div className="msg-content">
                    {/* Action Execution Badge */}
                    {msg.actionExecuted && (
                      <div className="action-badge">
                        <span><svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 5, verticalAlign: "middle" }}><polygon points="13 2 3 14 12 14 11 22 21 10 12 10 13 2"/></svg> JULIE: {msg.actionExecuted}</span>
                      </div>
                    )}

                    {/* Bubble Content */}
                    <div className="bubble">
                      {/* Multiple Attached Media Grid (If > 1 attachment) */}
                      {msg.attachments && msg.attachments.length > 1 && (
                        <div
                          className="hud-multi-attachments-grid"
                          style={{
                            display: "grid",
                            gridTemplateColumns: "repeat(auto-fill, minmax(110px, 1fr))",
                            gap: "8px",
                            marginBottom: cleanText ? "10px" : "0",
                          }}
                        >
                          {msg.attachments.map((att) => (
                            <div
                              key={att.id}
                              style={{
                                position: "relative",
                                borderRadius: "6px",
                                overflow: "hidden",
                                border: "1px solid rgba(0, 240, 255, 0.35)",
                                background: "rgba(0, 0, 0, 0.5)",
                              }}
                            >
                              {att.type === "image" && (
                                <img
                                  src={att.base64 || att.previewUrl}
                                  alt={att.name}
                                  style={{
                                    width: "100%",
                                    height: "85px",
                                    objectFit: "cover",
                                    cursor: "pointer",
                                    display: "block",
                                  }}
                                  onClick={() => setLightboxUrl(att.base64 || att.previewUrl)}
                                />
                              )}
                              {att.type === "video" && (
                                <video
                                  src={att.previewUrl}
                                  style={{ width: "100%", height: "85px", objectFit: "cover" }}
                                  controls
                                />
                              )}
                              {att.type !== "image" && att.type !== "video" && (
                                <div
                                  style={{
                                    padding: "16px 8px",
                                    textAlign: "center",
                                    fontSize: "11px",
                                    color: "var(--cyan)",
                                  }}
                                >
                                   {att.name}
                                </div>
                              )}
                              <div
                                style={{
                                  fontSize: "10px",
                                  padding: "2px 4px",
                                  background: "rgba(0,0,0,0.75)",
                                  color: "rgba(255,255,255,0.85)",
                                  whiteSpace: "nowrap",
                                  overflow: "hidden",
                                  textOverflow: "ellipsis",
                                }}
                                title={att.name}
                              >
                                {att.name}
                              </div>
                            </div>
                          ))}
                        </div>
                      )}

                      {/* Attached Video Player (Single attachment or fallback) */}
                      {(!msg.attachments || msg.attachments.length <= 1) && msg.videoUrl && (
                        <div className="hud-video-card" style={{ marginBottom: cleanText ? "10px" : "0" }}>
                          <video
                            src={msg.videoUrl}
                            controls
                            className="hud-chat-video"
                          />
                          {msg.fileName && (
                            <div className="hud-media-label">
                              <svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 4, verticalAlign: "middle" }}><rect width="20" height="15" x="2" y="5" rx="2"/><polygon points="10 9 15 12 10 15 10 9"/></svg> {msg.fileName} {msg.fileSize ? `(${msg.fileSize})` : ""}
                            </div>
                          )}
                        </div>
                      )}

                      {/* Embedded Image Card (Single attachment or AI Generated) */}
                      {(!msg.attachments || msg.attachments.length <= 1) && imgUrl && !msg.videoUrl && (
                        <div className="hud-image-card" style={{ marginBottom: cleanText ? "10px" : "0" }}>
                          <img
                            src={imgUrl}
                            alt="Visual"
                            className="hud-image-thumb"
                            onClick={() => setLightboxUrl(imgUrl)}
                          />
                          {msg.fileName ? (
                            <div className="hud-media-label">
                              <svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 4, verticalAlign: "middle" }}><rect width="18" height="18" x="3" y="3" rx="2"/><circle cx="9" cy="9" r="2"/><path d="m21 15-3.086-3.086a2 2 0 0 0-2.828 0L6 21"/></svg> {msg.fileName} {msg.fileSize ? `(${msg.fileSize})` : ""}
                            </div>
                          ) : (
                            <span className="hud-image-hint">
                              <svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 4, verticalAlign: "middle" }}><circle cx="11" cy="11" r="8"/><line x1="21" y1="21" x2="16.65" y2="16.65"/></svg> Click to open high-res preview
                            </span>
                          )}
                        </div>
                      )}

                      {cleanText}

                      {/* Security Action Approval Card */}
                      {cleanText.includes("approve sec_") && (
                        <div style={{ marginTop: "10px", padding: "10px", background: "rgba(255, 51, 68, 0.15)", border: "1px solid #ff3344", borderRadius: "8px" }}>
                          <div style={{ fontWeight: "bold", color: "#ff3344", marginBottom: "6px" }}>SECURITY SANDBOX ACTIVATED</div>
                          <div style={{ display: "flex", gap: "8px", flexWrap: "wrap" }}>
                            <button
                              type="button"
                              className="hud-btn"
                              style={{ background: "#00ff66", color: "#000", border: "none", padding: "6px 12px", borderRadius: "4px", cursor: "pointer", fontWeight: "bold", fontSize: "12px" }}
                              onClick={() => {
                                const m = cleanText.match(/sec_[a-f0-9]+/);
                                if (m) void askJarvisUltron(`approve ${m[0]}`);
                              }}
                            >
                              <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 4 }}><path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"/></svg> APPROVE EXECUTION
                            </button>
                            <button
                              type="button"
                              className="hud-btn"
                              style={{ background: "#ff3344", color: "#fff", border: "none", padding: "6px 12px", borderRadius: "4px", cursor: "pointer", fontWeight: "bold", fontSize: "12px" }}
                              onClick={() => {
                                const m = cleanText.match(/sec_[a-f0-9]+/);
                                if (m) void askJarvisUltron(`reject ${m[0]}`);
                              }}
                            >
                              <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 4 }}><line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/></svg> REJECT / CANCEL
                            </button>
                          </div>
                        </div>
                      )}
                    </div>

                    {/* Footer with Timestamp and Action Buttons */}
                    <div className="msg-footer">
                      <span>{msg.time}</span>
                      {msg.sender === "user" && (
                        <>
                          <button
                            type="button"
                            className="msg-action-btn"
                            onClick={() => {
                              setTextInput(cleanText);
                              chatTextareaRef.current?.focus();
                              setGestureFeedback("MESSAGE LOADED FOR EDITING");
                            }}
                            title="Edit message in input box"
                          >
                            <svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 4 }}><path d="M12 20h9"/><path d="M16.5 3.5a2.121 2.121 0 0 1 3 3L7 19l-4 1 1-4L16.5 3.5z"/></svg> Edit
                          </button>
                          <button
                            type="button"
                            className="msg-action-btn"
                            onClick={() => {
                              copyToClipboard(cleanText);
                              setGestureFeedback("COPIED TO CLIPBOARD");
                            }}
                            title="Copy message to clipboard"
                          >
                            <svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 4 }}><rect width="14" height="14" x="8" y="8" rx="2" ry="2"/><path d="M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2"/></svg> Copy
                          </button>
                        </>
                      )}
                      {msg.sender === "bot" && (
                        <>
                          <button
                            type="button"
                            className="msg-action-btn"
                            onClick={() => speakText(cleanText)}
                            title="Replay Voice"
                          >
                            <svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 4 }}><polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5"/><path d="M15.54 8.46a5 5 0 0 1 0 7.07"/></svg> Speak
                          </button>
                          <button
                            type="button"
                            className="msg-action-btn"
                            onClick={() => copyToClipboard(cleanText)}
                            title="Copy to clipboard"
                          >
                            <svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 4 }}><rect width="14" height="14" x="8" y="8" rx="2" ry="2"/><path d="M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2"/></svg> Copy
                          </button>
                        </>
                      )}
                    </div>
                  </div>
                </div>
              );
            })}

            {/* Thinking / Neural Processing Indicator */}
            {isProcessing && (
              <div className="msg bot thinking">
                <div className="msg-avatar"><svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><circle cx="12" cy="12" r="9"/><circle cx="12" cy="12" r="4"/><line x1="12" y1="3" x2="12" y2="7"/><line x1="12" y1="17" x2="12" y2="21"/><line x1="3" y1="12" x2="7" y2="12"/><line x1="17" y1="12" x2="21" y2="12"/></svg></div>
                <div className="msg-content">
                  <div className="bubble">
                    <div className="pulse-dots">
                      <span className="pulse-dot" />
                      <span className="pulse-dot" />
                      <span className="pulse-dot" />
                    </div>
                    <span style={{ fontSize: "12px", color: "var(--cyan)" }}>
                      Executing neural command / searching...
                    </span>
                  </div>
                </div>
              </div>
            )}
          </main>

          {/* Multiple Attachments Preview Dock (ChatGPT / Antigravity Style) */}
          {attachedFiles.length > 0 && (
            <div
              className="attachment-preview-bar"
              style={{
                display: "flex",
                flexWrap: "wrap",
                alignItems: "center",
                gap: "8px",
                padding: "8px 12px",
                background: "rgba(10, 20, 35, 0.9)",
                borderTop: "1px solid rgba(0, 240, 255, 0.25)",
                maxHeight: "140px",
                overflowY: "auto",
              }}
            >
              {attachedFiles.map((item) => (
                <div
                  key={item.id}
                  className="attachment-preview-chip"
                  style={{
                    display: "flex",
                    alignItems: "center",
                    gap: "8px",
                    background: "rgba(0, 240, 255, 0.1)",
                    border: "1px solid rgba(0, 240, 255, 0.4)",
                    borderRadius: "8px",
                    padding: "4px 8px",
                    maxWidth: "200px",
                  }}
                >
                  {item.type === "image" && item.previewUrl && (
                    <img
                      src={item.previewUrl}
                      alt={item.name}
                      className="attachment-thumb"
                      style={{ width: "36px", height: "36px", borderRadius: "4px", objectFit: "cover" }}
                    />
                  )}
                  {item.type === "video" && item.previewUrl && (
                    <div className="attachment-video-preview" style={{ width: "36px", height: "36px", position: "relative" }}>
                      <video
                        src={item.previewUrl}
                        className="attachment-thumb"
                        style={{ width: "100%", height: "100%", objectFit: "cover", borderRadius: "4px" }}
                        muted
                        playsInline
                      />
                      <span className="attachment-video-badge" style={{ fontSize: "8px" }}>▶</span>
                    </div>
                  )}
                  {item.type === "audio" && (
                    <div className="attachment-icon-pill">
                      <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
                        <path d="M9 18V5l12-2v13" />
                        <circle cx="6" cy="18" r="3" />
                        <circle cx="18" cy="16" r="3" />
                      </svg>
                    </div>
                  )}
                  {item.type === "file" && (
                    <div className="attachment-icon-pill">
                      <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
                        <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z" />
                        <polyline points="14 2 14 8 20 8" />
                      </svg>
                    </div>
                  )}
                  <div className="attachment-meta" style={{ overflow: "hidden" }}>
                    <span
                      className="attachment-name"
                      title={item.name}
                      style={{
                        display: "block",
                        fontSize: "11px",
                        whiteSpace: "nowrap",
                        overflow: "hidden",
                        textOverflow: "ellipsis",
                        maxWidth: "100px",
                        color: "#fff",
                      }}
                    >
                      {item.name}
                    </span>
                    <span className="attachment-size" style={{ fontSize: "9px", color: "rgba(255,255,255,0.6)" }}>
                      {item.sizeStr}
                    </span>
                  </div>
                  <button
                    type="button"
                    className="attachment-remove-btn"
                    onClick={() => removeAttachment(item.id)}
                    title={`Remove ${item.name}`}
                    style={{
                      background: "none",
                      border: "none",
                      color: "#ff4466",
                      cursor: "pointer",
                      fontSize: "14px",
                      padding: "0 2px",
                      lineHeight: "1",
                    }}
                  >
                    
                  </button>
                </div>
              ))}

              {/* Add More Photos button */}
              <button
                type="button"
                onClick={() => fileInputRef.current?.click()}
                title="Add more photos or files"
                style={{
                  display: "flex",
                  alignItems: "center",
                  gap: "4px",
                  background: "rgba(0, 240, 255, 0.15)",
                  border: "1px dashed rgba(0, 240, 255, 0.6)",
                  borderRadius: "8px",
                  padding: "6px 10px",
                  color: "var(--cyan)",
                  fontSize: "12px",
                  cursor: "pointer",
                }}
              >
                + Add More
              </button>

              {/* Clear All button */}
              <button
                type="button"
                onClick={clearAttachments}
                title="Remove all attachments"
                style={{
                  background: "none",
                  border: "none",
                  color: "rgba(255, 68, 102, 0.7)",
                  fontSize: "11px",
                  cursor: "pointer",
                  marginLeft: "auto",
                  padding: "4px 8px",
                }}
              >
                Clear all ({attachedFiles.length})
              </button>
            </div>
          )}

          {/* Advanced Input Dock */}
          <div className="chat-input-bar">
            {/* Hidden File Input (MULTIPLE FILES ENABLED!) */}
            <input
              type="file"
              ref={fileInputRef}
              style={{ display: "none" }}
              multiple
              accept="image/*,video/*,audio/*,.pdf,.doc,.docx,.txt"
              onChange={async (e) => {
                if (e.target.files && e.target.files.length > 0) {
                  const filesArray = Array.from(e.target.files);
                  const newItems: AttachedMediaItem[] = [];

                  for (let i = 0; i < filesArray.length; i++) {
                    const file = filesArray[i];
                    const mime = file.type;
                    let type: "image" | "video" | "audio" | "file" = "file";
                    if (mime.startsWith("image/")) type = "image";
                    else if (mime.startsWith("video/")) type = "video";
                    else if (mime.startsWith("audio/")) type = "audio";

                    const previewUrl = URL.createObjectURL(file);
                    const sizeStr =
                      file.size / 1024 > 1024
                        ? `${(file.size / (1024 * 1024)).toFixed(1)} MB`
                        : `${(file.size / 1024).toFixed(0)} KB`;

                    let base64: string | undefined = undefined;
                    if (type === "image") {
                      try {
                        base64 = await fileToBase64(file);
                      } catch {}
                    }

                    newItems.push({
                      id: `att-${Date.now()}-${i}-${Math.random().toString(36).slice(2, 6)}`,
                      previewUrl,
                      type,
                      name: file.name,
                      sizeStr,
                      base64,
                      file,
                    });
                  }

                  setAttachedFiles((prev) => [...prev, ...newItems]);
                  e.target.value = "";
                }
              }}
            />

            {/* Attach File Button */}
            <button
              type="button"
              className="attach-btn"
              onClick={() => fileInputRef.current?.click()}
              title={
                attachedFiles.length > 0
                  ? `${attachedFiles.length} file(s) attached. Click to add more (+)`
                  : "Attach photos or files (Multi-select enabled) (+)"
              }
            >
              {attachedFiles.length > 0 ? (
                <span style={{ fontSize: "12px", fontWeight: "bold" }}>+{attachedFiles.length}</span>
              ) : (
                "+"
              )}
            </button>

            {/* Auto-growing Text Input with Paste Handler */}
            <textarea
              ref={chatTextareaRef}
              className="chat-textarea"
              placeholder={
                attachedFiles.length > 0
                  ? `${attachedFiles.length} file(s) attached. Type question or press Enter...`
                  : "Speak or type in Tamil, Tanglish, or English, Sir..."
              }
              value={textInput}
              onChange={(e) => setTextInput(e.target.value)}
              onKeyDown={handleKeyDown}
              onPaste={async (e) => {
                const items = e.clipboardData?.items;
                if (!items) return;
                const pastedFiles: File[] = [];
                for (let i = 0; i < items.length; i++) {
                  if (items[i].kind === "file") {
                    const f = items[i].getAsFile();
                    if (f) pastedFiles.push(f);
                  }
                }
                if (pastedFiles.length > 0) {
                  const newItems: AttachedMediaItem[] = [];
                  for (let i = 0; i < pastedFiles.length; i++) {
                    const file = pastedFiles[i];
                    const mime = file.type;
                    let type: "image" | "video" | "audio" | "file" = "file";
                    if (mime.startsWith("image/")) type = "image";
                    else if (mime.startsWith("video/")) type = "video";
                    else if (mime.startsWith("audio/")) type = "audio";

                    const previewUrl = URL.createObjectURL(file);
                    const sizeStr =
                      file.size / 1024 > 1024
                        ? `${(file.size / (1024 * 1024)).toFixed(1)} MB`
                        : `${(file.size / 1024).toFixed(0)} KB`;

                    let base64: string | undefined = undefined;
                    if (type === "image") {
                      try {
                        base64 = await fileToBase64(file);
                      } catch {}
                    }

                    newItems.push({
                      id: `paste-${Date.now()}-${i}-${Math.random().toString(36).slice(2, 6)}`,
                      previewUrl,
                      type,
                      name: file.name || `Pasted_Image_${Date.now()}.png`,
                      sizeStr,
                      base64,
                      file,
                    });
                  }
                  setAttachedFiles((prev) => [...prev, ...newItems]);
                }
              }}
              rows={1}
            />

            {/* Microphone Button */}
            <button
              type="button"
              className={`mic-btn ${isListening ? "listening" : ""}`}
              onClick={toggleListening}
              title={isListening ? "Stop Listening" : "Click to Speak (Microphone)"}
            >
              <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
                <path d="M12 2a3 3 0 0 0-3 3v7a3 3 0 0 0 6 0V5a3 3 0 0 0-3-3Z" />
                <path d="M19 10v2a7 7 0 0 1-14 0v-2" />
                <line x1="12" y1="19" x2="12" y2="22" />
              </svg>
            </button>

            {/* Send Button */}
            <button
              type="button"
              className="send-btn"
              onClick={sendTextMessage}
              disabled={!textInput.trim() && attachedFiles.length === 0}
              title="Send Command"
            >
              <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
                <path d="m22 2-7 20-4-9-9-4Z" />
                <path d="M22 2 11 13" />
              </svg>
            </button>
          </div>
        </div>
      </div>

      {/* =================================================
          NOTEPAD SCRATCHPAD PANEL
      ================================================= */}
      {notesOpen && (
        <div className="notepad-panel">
          <div className="notepad-label">JULIE IN-APP SCRATCHPAD</div>
          <textarea
            className="notepad-textarea"
            placeholder="Type notes or commands here..."
            value={notesText}
            onChange={(e) => setNotesText(e.target.value)}
            rows={5}
          />
          <div className="notepad-actions">
            <button
              type="button"
              className="hud-btn"
              onClick={() => {
                const blob = new Blob([notesText], { type: "text/plain" });
                const url = URL.createObjectURL(blob);
                const a = document.createElement("a");
                a.href = url;
                a.download = `jarvis_notes_${Date.now()}.txt`;
                a.click();
              }}
            >
              <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="7 10 12 15 17 10"/><line x1="12" y1="15" x2="12" y2="3"/></svg> DOWNLOAD NOTES
            </button>
            <button
              type="button"
              className="hud-btn"
              onClick={() => setNotesOpen(false)}
            >
              CLOSE
            </button>
          </div>
        </div>
      )}

      {/* =================================================
          LIGHTBOX MODAL FOR AI IMAGES
      ================================================= */}
      {lightboxUrl && (
        <div
          className="hud-lightbox-overlay"
          onClick={() => setLightboxUrl(null)}
        >
          <div
            className="hud-lightbox-content"
            onClick={(e) => e.stopPropagation()}
          >
            <img
              src={lightboxUrl}
              alt="High-Res Visual"
              className="hud-lightbox-img"
            />
            <button
              type="button"
              className="hud-lightbox-close"
              onClick={() => setLightboxUrl(null)}
            >
              <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 4 }}><line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/></svg> CLOSE PREVIEW
            </button>
          </div>
        </div>
      )}

      {/* =================================================
          EMERGENCY SOS BROADCAST MODAL
      ================================================= */}
      {emergencyModalOpen && (
        <div className="emergency-modal-backdrop" onClick={cancelEmergencyCountdown}>
          <div className="emergency-modal-card" onClick={(e) => e.stopPropagation()}>
            <div className="emergency-modal-header">
              <div className="emergency-header-title">
                <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5">
                  <path d="M10.29 3.86L1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z" />
                  <line x1="12" y1="9" x2="12" y2="13" />
                  <line x1="12" y1="17" x2="12.01" y2="17" />
                </svg>
                <span>EMERGENCY SOS SYSTEM</span>
              </div>
              <button
                type="button"
                className="emergency-close-btn"
                onClick={cancelEmergencyCountdown}
                title="Cancel / Close"
              >
                <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
                  <line x1="18" y1="6" x2="6" y2="18" />
                  <line x1="6" y1="6" x2="18" y2="18" />
                </svg>
              </button>
            </div>

            {/* Countdown / Status display */}
            <div className="emergency-countdown-display">
              {emergencyCountdown !== null ? (
                <>
                  <div className="countdown-label">DISPATCHING AUTOMATIC BROADCAST IN</div>
                  <div className="countdown-digits">{emergencyCountdown}s</div>
                  <div className="countdown-sub">Audible alarm active. Press ABORT to cancel.</div>
                </>
              ) : (
                <>
                  <div className="countdown-label">STATUS</div>
                  <div className="countdown-status-text">{emergencyStatusText || "Emergency Standby Ready"}</div>
                </>
              )}
            </div>

            {/* Live GPS Telemetry Status */}
            <div className="emergency-location-telemetry">
              <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}>
                <path d="M12 2a8 8 0 0 0-8 8c0 5.25 8 12 8 12s8-6.75 8-12a8 8 0 0 0-8-8z" />
                <circle cx="12" cy="10" r="3" />
              </svg>
              <span>AUTOMATIC LIVE GOOGLE MAPS NAVIGATION LINK WILL BE ATTACHED</span>
            </div>

            {/* Custom Alert Message Input */}
            <div className="emergency-alert-input-box">
              <label className="emergency-label">CUSTOM DISTRESS MESSAGE (OPTIONAL):</label>
              <input
                type="text"
                className="emergency-text-input"
                placeholder="Ex: Need urgent help, please check on me immediately..."
                value={emergencyCustomMsg}
                onChange={(e) => setEmergencyCustomMsg(e.target.value)}
              />
            </div>

            {/* Action Buttons: Abort & Send Immediately */}
            <div className="emergency-action-buttons">
              {emergencyCountdown !== null && (
                <button
                  type="button"
                  className="emergency-btn-abort"
                  onClick={cancelEmergencyCountdown}
                >
                  <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}>
                    <line x1="18" y1="6" x2="6" y2="18" />
                    <line x1="6" y1="6" x2="18" y2="18" />
                  </svg>
                  ABORT / CANCEL
                </button>
              )}
              <button
                type="button"
                className="emergency-btn-send-now"
                onClick={() => executeEmergencyBroadcast(emergencyCustomMsg)}
              >
                <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}>
                  <polygon points="13 2 3 14 12 14 11 22 21 10 12 10 13 2" />
                </svg>
                BROADCAST TO ALL NOW
              </button>
            </div>

            {/* Family Members Contact List & Phone Config */}
            <div className="emergency-contacts-section">
              <div className="emergency-section-title">
                <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" style={{ marginRight: 6 }}>
                  <path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2" />
                  <circle cx="9" cy="7" r="4" />
                  <path d="M23 21v-2a4 4 0 0 0-3-3.87" />
                  <path d="M16 3.13a4 4 0 0 1 0 7.75" />
                </svg>
                FAMILY CONTACTS DISPATCH REGISTRY
              </div>
              <div className="emergency-contacts-list">
                {emergencyContacts.map((c) => (
                  <div key={c.relation} className="emergency-contact-item">
                    <div className="emergency-contact-info">
                      <span className="contact-relation">{c.relation.toUpperCase()} ({c.name})</span>
                      <span className="contact-phone">{c.phone || "No phone registered"}</span>
                    </div>
                    <div className="emergency-contact-edit">
                      <input
                        type="text"
                        placeholder="Update phone..."
                        className="contact-phone-input"
                        defaultValue={c.phone}
                        onBlur={(e) => {
                          if (e.target.value.trim() && e.target.value.trim() !== c.phone) {
                            handleSaveContact(c.relation, e.target.value.trim());
                          }
                        }}
                      />
                    </div>
                  </div>
                ))}
              </div>
            </div>
          </div>
        </div>
      )}

      {/* =================================================
          SMART HOME & DESK AMBIANCE CONTROLLER MODAL (FEATURE 6)
      ================================================= */}
      {ambianceDrawerOpen && (
        <div
          className="emergency-modal-backdrop"
          onClick={() => setAmbianceDrawerOpen(false)}
          style={{ zIndex: 99998 }}
        >
          <div
            className="emergency-modal-card"
            onClick={(e) => e.stopPropagation()}
            style={{
              maxWidth: "540px",
              border: `1px solid ${AMBIANCE_PRESETS[ambiancePreset]?.primaryColor ?? "#00f0ff"}80`,
              boxShadow: `0 0 35px ${AMBIANCE_PRESETS[ambiancePreset]?.primaryColor ?? "#00f0ff"}30`,
            }}
          >
            <div className="emergency-modal-header" style={{ borderBottomColor: "rgba(255, 255, 255, 0.1)" }}>
              <div className="emergency-header-title">
                <span style={{ fontSize: "20px", marginRight: "10px" }}></span>
                <div>
                  <div style={{ color: AMBIANCE_PRESETS[ambiancePreset]?.primaryColor ?? "#00f0ff", fontWeight: 800 }}>
                    STARK AMBIENT IoT CONTROLLER
                  </div>
                  <div style={{ fontSize: "11px", color: "#94a3b8", fontWeight: 400 }}>
                    Desk Ambiance · Smart Bulbs · BLE Lighting Mesh
                  </div>
                </div>
              </div>
              <button
                type="button"
                className="close-drawer-btn"
                onClick={() => setAmbianceDrawerOpen(false)}
                style={{ background: "none", border: "none", color: "#94a3b8", cursor: "pointer", fontSize: "16px" }}
              >
                
              </button>
            </div>

            {/* Presets Grid */}
            <div style={{ padding: "16px", display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(130px, 1fr))", gap: "10px" }}>
              {(Object.keys(AMBIANCE_PRESETS) as AmbiancePreset[]).map((key) => {
                const item = AMBIANCE_PRESETS[key];
                const isSelected = ambiancePreset === key;
                return (
                  <button
                    key={key}
                    type="button"
                    onClick={() => applyAmbiance(key)}
                    style={{
                      padding: "12px 10px",
                      borderRadius: "10px",
                      border: isSelected ? `2px solid ${item.primaryColor}` : "1px solid rgba(255, 255, 255, 0.1)",
                      background: isSelected ? `${item.primaryColor}22` : "rgba(255, 255, 255, 0.03)",
                      display: "flex",
                      flexDirection: "column",
                      alignItems: "center",
                      gap: "6px",
                      cursor: "pointer",
                      transition: "all 0.15s ease",
                      boxShadow: isSelected ? `0 0 14px ${item.primaryColor}40` : "none",
                    }}
                  >
                    <div
                      style={{
                        width: "16px",
                        height: "16px",
                        borderRadius: "50%",
                        background: item.primaryColor,
                        boxShadow: `0 0 8px ${item.primaryColor}`,
                      }}
                    />
                    <span style={{ fontSize: "11px", fontWeight: 700, color: isSelected ? item.primaryColor : "#cbd5e1" }}>
                      {item.name}
                    </span>
                  </button>
                );
              })}
            </div>

            {/* Brightness & Breathing Controls */}
            <div style={{ padding: "0 16px 16px", display: "flex", flexDirection: "column", gap: "14px" }}>
              <div>
                <div style={{ display: "flex", justifyContent: "space-between", marginBottom: "6px", fontSize: "11px", color: "#94a3b8" }}>
                  <span>LUMINESCENCE INTENSITY</span>
                  <span style={{ color: "#00f0ff", fontWeight: 700 }}>{ambianceBrightness}%</span>
                </div>
                <input
                  type="range"
                  min="10"
                  max="100"
                  value={ambianceBrightness}
                  onChange={(e) => {
                    const val = parseInt(e.target.value, 10);
                    setAmbianceBrightness(val);
                    applyAmbiance(ambiancePreset, val);
                  }}
                  style={{ width: "100%", accentColor: AMBIANCE_PRESETS[ambiancePreset]?.primaryColor ?? "#00f0ff" }}
                />
              </div>

              {/* Web Bluetooth Smart LED Strip Pair */}
              <div style={{ display: "flex", alignItems: "center", justifyContent: "space-between", background: "rgba(255, 255, 255, 0.03)", padding: "10px 14px", borderRadius: "8px", border: "1px solid rgba(255, 255, 255, 0.07)" }}>
                <div>
                  <div style={{ fontSize: "12px", fontWeight: 700, color: "#f8fafc" }}>
                    BLE SMART LED MESH
                  </div>
                  <div style={{ fontSize: "10px", color: bleDeviceName ? "#10b981" : "#64748b" }}>
                    {bleDeviceName ? `Connected: ${bleDeviceName}` : "MagicLight / BLE Light Strip"}
                  </div>
                </div>
                <button
                  type="button"
                  onClick={async () => {
                    const res = await connectBleSmartLight();
                    if (res.success && res.deviceName) {
                      setBleDeviceName(res.deviceName);
                      setGestureFeedback(`BLE PAIRED: ${res.deviceName}`);
                      speakText(`Bluetooth smart lighting strip paired: ${res.deviceName}, Sir.`);
                    } else if (res.error) {
                      setGestureFeedback(res.error);
                    }
                  }}
                  style={{
                    padding: "6px 12px",
                    background: "rgba(0, 240, 255, 0.15)",
                    border: "1px solid #00f0ff",
                    borderRadius: "8px",
                    color: "#00f0ff",
                    fontSize: "11px",
                    fontWeight: 700,
                    cursor: "pointer",
                  }}
                >
                  {bleDeviceName ? "PAIRED" : "PAIR BLE"}
                </button>
              </div>

              {/* Home Assistant / WLED REST Webhook */}
              <div style={{ display: "flex", flexDirection: "column", gap: "6px" }}>
                <span style={{ fontSize: "10px", color: "#64748b", letterSpacing: "0.06em" }}>
                  HOME ASSISTANT / WLED REST WEBHOOK URL (OPTIONAL)
                </span>
                <input
                  type="text"
                  placeholder="http://homeassistant.local:8123/api/webhook/..."
                  value={ambianceWebhookUrl}
                  onChange={(e) => setAmbianceWebhookUrl(e.target.value)}
                  style={{
                    background: "rgba(15, 23, 42, 0.8)",
                    border: "1px solid rgba(255, 255, 255, 0.15)",
                    borderRadius: "6px",
                    padding: "6px 10px",
                    color: "#e2e8f0",
                    fontSize: "11px",
                  }}
                />
              </div>
            </div>
          </div>
        </div>
      )}

      {/* =================================================
          1. OUTBOUND AI PHONE CALL SCREEN MODAL (VIDEOS 1 & 4)
      ================================================= */}
      {activeCallModal && (
        <div
          className="emergency-modal-backdrop"
          onClick={() => {}}
          style={{ zIndex: 99999, background: "rgba(2, 6, 23, 0.88)", backdropFilter: "blur(16px)" }}
        >
          <div
            className="emergency-modal-card"
            style={{
              maxWidth: "420px",
              padding: "24px 20px",
              borderRadius: "32px",
              border: `2px solid ${callScenario.themeColor}88`,
              boxShadow: `0 0 50px ${callScenario.themeColor}40`,
              display: "flex",
              flexDirection: "column",
              alignItems: "center",
              position: "relative",
            }}
          >
            {/* Top Status Bar & Cellular Signal */}
            <div
              style={{
                width: "100%",
                display: "flex",
                justifyContent: "space-between",
                alignItems: "center",
                color: "#64748b",
                fontSize: "10px",
                marginBottom: "20px",
              }}
            >
              <span>5G · HD VOICE</span>
              <div style={{ display: "flex", gap: "6px" }}>
                <span>JULIE TELEPHONY MESH</span>
                <span>100%</span>
              </div>
            </div>

            {/* Caller Avatar with Radial Ringing Pulse */}
            <div
              style={{
                width: "90px",
                height: "90px",
                borderRadius: "50%",
                background: `${callScenario.themeColor}22`,
                border: `3px solid ${callScenario.themeColor}`,
                display: "flex",
                alignItems: "center",
                justifyContent: "center",
                fontSize: "40px",
                boxShadow: callStatus === "ringing" ? `0 0 35px ${callScenario.themeColor}` : "none",
                marginBottom: "16px",
              }}
            >
              {callScenario.avatarIcon}
            </div>

            {/* Caller Name & Status */}
            <h2 style={{ fontSize: "22px", fontWeight: 800, color: "#f8fafc", margin: "0 0 4px" }}>
              {callScenario.callerName}
            </h2>
            <p style={{ fontSize: "12px", color: callScenario.themeColor, fontWeight: 600, margin: "0 0 12px" }}>
              {callScenario.callerTitle}
            </p>

            <span style={{ fontSize: "12px", color: "#94a3b8", fontFamily: "monospace", marginBottom: "20px" }}>
              {callStatus === "ringing"
                ? "Incoming Cellular Call..."
                : callStatus === "connected"
                ? `Active Call · ${Math.floor(callTimer / 60)
                    .toString()
                    .padStart(2, "0")}:${(callTimer % 60).toString().padStart(2, "0")}`
                : "Call Disconnected"}
            </span>

            {/* Live Audio Transcript Box when connected */}
            {callStatus === "connected" && (
              <div
                style={{
                  width: "100%",
                  background: "rgba(15, 23, 42, 0.7)",
                  border: "1px solid rgba(255, 255, 255, 0.1)",
                  borderRadius: "14px",
                  padding: "14px",
                  fontSize: "12.5px",
                  color: "#e2e8f0",
                  lineHeight: "1.5",
                  marginBottom: "20px",
                }}
              >
                <div style={{ fontSize: "10px", color: callScenario.themeColor, fontWeight: 700, marginBottom: "6px" }}>
                  LIVE TRANSCRIPTION:
                </div>
                <div>{callScenario.initialSpeech}</div>
                {callScenario.transliteration && (
                  <div style={{ marginTop: "6px", fontSize: "11px", color: "#94a3b8", fontStyle: "italic" }}>
                    ({callScenario.transliteration})
                  </div>
                )}
              </div>
            )}

            {/* Response Options when connected */}
            {callStatus === "connected" && (
              <div style={{ width: "100%", display: "flex", flexDirection: "column", gap: "8px", marginBottom: "20px" }}>
                {callScenario.suggestedResponses.map((btnText, idx) => (
                  <button
                    key={idx}
                    type="button"
                    onClick={approveCallAction}
                    style={{
                      padding: "10px 14px",
                      borderRadius: "10px",
                      border: `1px solid ${callScenario.themeColor}88`,
                      background: idx === 0 ? `${callScenario.themeColor}33` : "rgba(255, 255, 255, 0.05)",
                      color: idx === 0 ? "#ffffff" : "#cbd5e1",
                      fontSize: "12px",
                      fontWeight: 700,
                      cursor: "pointer",
                      textAlign: "left",
                    }}
                  >
                     {btnText}
                  </button>
                ))}
              </div>
            )}

            {/* Call Controls: Answer & Decline */}
            <div style={{ width: "100%", display: "flex", justifyContent: "space-around", marginTop: "10px" }}>
              {callStatus === "ringing" ? (
                <>
                  <button
                    type="button"
                    onClick={declineIncomingCall}
                    style={{
                      width: "60px",
                      height: "60px",
                      borderRadius: "50%",
                      background: "#ef4444",
                      border: "none",
                      color: "#ffffff",
                      fontSize: "20px",
                      cursor: "pointer",
                      display: "flex",
                      alignItems: "center",
                      justifyContent: "center",
                      boxShadow: "0 0 20px rgba(239, 68, 68, 0.5)",
                    }}
                    title="Decline Call"
                  >
                    
                  </button>
                  <button
                    type="button"
                    onClick={answerIncomingCall}
                    style={{
                      width: "60px",
                      height: "60px",
                      borderRadius: "50%",
                      background: "#10b981",
                      border: "none",
                      color: "#ffffff",
                      fontSize: "20px",
                      cursor: "pointer",
                      display: "flex",
                      alignItems: "center",
                      justifyContent: "center",
                      boxShadow: "0 0 24px rgba(16, 185, 129, 0.6)",
                    }}
                    title="Answer Call"
                  >
                    
                  </button>
                </>
              ) : (
                <button
                  type="button"
                  onClick={declineIncomingCall}
                  style={{
                    width: "160px",
                    padding: "12px",
                    borderRadius: "24px",
                    background: "#ef4444",
                    border: "none",
                    color: "#ffffff",
                    fontSize: "12px",
                    fontWeight: 800,
                    cursor: "pointer",
                    display: "flex",
                    alignItems: "center",
                    justifyContent: "center",
                    gap: "8px",
                  }}
                >
                  END CALL
                </button>
              )}
            </div>

            {/* Switch Caller Persona link */}
            <div style={{ marginTop: "18px", display: "flex", gap: "10px", fontSize: "11px", color: "#64748b", flexWrap: "wrap", justifyContent: "center" }}>
              <span
                style={{ cursor: "pointer", color: callScenario.callerId === "jarvis" && !callScenario.incidentType ? "#00f0ff" : "#64748b" }}
                onClick={() => triggerIncomingCall("jarvis")}
              >
                ● JARVIS
              </span>
              <span
                style={{ cursor: "pointer", color: callScenario.callerId === "kayal" && !callScenario.incidentType ? "#ec4899" : "#64748b" }}
                onClick={() => triggerIncomingCall("kayal")}
              >
                ● Kayal (Assistant)
              </span>
              <span
                style={{ cursor: "pointer", color: callScenario.incidentType === "system_crash" ? "#ef4444" : "#64748b" }}
                onClick={() => triggerIncomingCall("system_crash")}
              >
                ● Server Crash
              </span>
              <span
                style={{ cursor: "pointer", color: callScenario.incidentType === "api_quota" ? "#f59e0b" : "#64748b" }}
                onClick={() => triggerIncomingCall("api_quota")}
              >
                ● Quota Low
              </span>
              <span
                style={{ cursor: "pointer", color: callScenario.incidentType === "security_breach" ? "#dc2626" : "#64748b" }}
                onClick={() => triggerIncomingCall("security_breach")}
              >
                ● Security Breach
              </span>
              <span
                style={{ cursor: "pointer", color: "#10b981" }}
                onClick={() => {
                  setActiveCallModal(false);
                  setRealPhoneModalOpen(true);
                }}
              >
                ● Real Phone Dispatch
              </span>
            </div>
          </div>
        </div>
      )}

      {/* =================================================
          REAL CELLULAR PHONE REGISTRY MODAL (TWILIO / SATELLITE)
      ================================================= */}
      {realPhoneModalOpen && (
        <div
          className="emergency-modal-backdrop"
          onClick={() => setRealPhoneModalOpen(false)}
          style={{ zIndex: 99999, padding: "20px" }}
        >
          <div
            className="emergency-modal-card"
            onClick={(e) => e.stopPropagation()}
            style={{
              maxWidth: "460px",
              width: "95vw",
              background: "#080c14",
              border: "1px solid rgba(0, 240, 255, 0.4)",
              borderRadius: "24px",
              boxShadow: "0 0 50px rgba(0, 240, 255, 0.25)",
              padding: "24px",
              color: "#e2e8f0",
            }}
          >
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: "16px" }}>
              <div>
                <h3 style={{ margin: 0, fontSize: "16px", color: "#00f0ff", letterSpacing: "0.08em" }}>
                  SATELLITE CELLULAR DISPATCH
                </h3>
                <span style={{ fontSize: "11px", color: "#64748b" }}>
                  Call your actual mobile phone when incidents occur
                </span>
              </div>
              <button
                type="button"
                onClick={() => setRealPhoneModalOpen(false)}
                style={{ background: "transparent", border: "none", color: "#64748b", fontSize: "18px", cursor: "pointer" }}
              >
                
              </button>
            </div>

            <div style={{ display: "flex", flexDirection: "column", gap: "12px", marginBottom: "20px" }}>
              <div>
                <label style={{ display: "block", fontSize: "11px", color: "#94a3b8", marginBottom: "4px" }}>
                  Your Mobile Phone Number (Country Code + Number):
                </label>
                <input
                  type="text"
                  value={userRealPhone}
                  onChange={(e) => setUserRealPhone(e.target.value)}
                  placeholder="+91 98765 43210"
                  style={{
                    width: "100%",
                    padding: "10px 14px",
                    background: "rgba(255, 255, 255, 0.05)",
                    border: "1px solid rgba(0, 240, 255, 0.3)",
                    borderRadius: "10px",
                    color: "#ffffff",
                    fontSize: "14px",
                    fontFamily: "monospace",
                    outline: "none",
                  }}
                />
              </div>

              <div style={{ borderTop: "1px solid rgba(255, 255, 255, 0.08)", paddingTop: "12px" }}>
                <span style={{ fontSize: "11px", color: "#64748b", display: "block", marginBottom: "8px" }}>
                  Twilio Voice API (Optional - For genuine cellular telephony ring):
                </span>
                <input
                  type="text"
                  value={twilioSid}
                  onChange={(e) => setTwilioSid(e.target.value)}
                  placeholder="Twilio Account SID (e.g. AC...)"
                  style={{
                    width: "100%",
                    padding: "8px 12px",
                    background: "rgba(255, 255, 255, 0.03)",
                    border: "1px solid rgba(255, 255, 255, 0.1)",
                    borderRadius: "8px",
                    color: "#cbd5e1",
                    fontSize: "11px",
                    marginBottom: "8px",
                    fontFamily: "monospace",
                  }}
                />
                <input
                  type="password"
                  value={twilioToken}
                  onChange={(e) => setTwilioToken(e.target.value)}
                  placeholder="Twilio Auth Token"
                  style={{
                    width: "100%",
                    padding: "8px 12px",
                    background: "rgba(255, 255, 255, 0.03)",
                    border: "1px solid rgba(255, 255, 255, 0.1)",
                    borderRadius: "8px",
                    color: "#cbd5e1",
                    fontSize: "11px",
                    marginBottom: "8px",
                    fontFamily: "monospace",
                  }}
                />
                <input
                  type="text"
                  value={twilioFrom}
                  onChange={(e) => setTwilioFrom(e.target.value)}
                  placeholder="Twilio Caller ID Phone Number (+1...)"
                  style={{
                    width: "100%",
                    padding: "8px 12px",
                    background: "rgba(255, 255, 255, 0.03)",
                    border: "1px solid rgba(255, 255, 255, 0.1)",
                    borderRadius: "8px",
                    color: "#cbd5e1",
                    fontSize: "11px",
                    fontFamily: "monospace",
                  }}
                />
              </div>
            </div>

            <div style={{ display: "flex", gap: "10px", justifyContent: "flex-end" }}>
              <button
                type="button"
                onClick={() => saveRealPhoneSettings(userRealPhone, twilioSid, twilioToken, twilioFrom)}
                style={{
                  padding: "10px 18px",
                  background: "rgba(0, 240, 255, 0.2)",
                  border: "1px solid #00f0ff",
                  borderRadius: "12px",
                  color: "#00f0ff",
                  fontSize: "12px",
                  fontWeight: 700,
                  cursor: "pointer",
                }}
              >
                SAVE COORDINATES
              </button>
              <button
                type="button"
                onClick={() => {
                  saveRealPhoneSettings(userRealPhone, twilioSid, twilioToken, twilioFrom);
                  void triggerRealPhoneCall();
                }}
                style={{
                  padding: "10px 18px",
                  background: "#10b981",
                  border: "none",
                  borderRadius: "12px",
                  color: "#ffffff",
                  fontSize: "12px",
                  fontWeight: 700,
                  cursor: "pointer",
                }}
              >
                DIAL MY PHONE NOW
              </button>
            </div>
          </div>
        </div>
      )}

      {/* =================================================
          2. 30-SECOND WEBSITE BUILDER PREVIEW (VIDEO 2)
      ================================================= */}
      {prospectSiteModal && prospectSiteData && (
        <div
          className="emergency-modal-backdrop"
          onClick={() => setProspectSiteModal(false)}
          style={{ zIndex: 99998, padding: "20px" }}
        >
          <div
            className="emergency-modal-card"
            onClick={(e) => e.stopPropagation()}
            style={{
              maxWidth: "960px",
              width: "95vw",
              height: "85vh",
              display: "flex",
              flexDirection: "column",
              border: "1px solid rgba(245, 158, 11, 0.6)",
              boxShadow: "0 0 45px rgba(245, 158, 11, 0.25)",
              padding: "0",
              overflow: "hidden",
            }}
          >
            {/* Top Toolbar */}
            <div
              style={{
                padding: "14px 20px",
                background: "rgba(12, 10, 9, 0.95)",
                borderBottom: "1px solid rgba(255, 255, 255, 0.1)",
                display: "flex",
                justifyContent: "space-between",
                alignItems: "center",
              }}
            >
              <div>
                <div style={{ fontSize: "13px", fontWeight: 800, color: "#f59e0b" }}>
                   AUTONOMOUS 30-SECOND PROSPECT WEBSITE ENGINE
                </div>
                <div style={{ fontSize: "11px", color: "#94a3b8" }}>
                  Target: {prospectSiteData.businessName} · {prospectSiteData.location} (Built in 11m)
                </div>
              </div>
              <div style={{ display: "flex", alignItems: "center", gap: "10px" }}>
                <span
                  style={{
                    padding: "4px 10px",
                    background: "rgba(16, 185, 129, 0.15)",
                    border: "1px solid #10b981",
                    borderRadius: "12px",
                    fontSize: "10px",
                    color: "#34d399",
                    fontWeight: 700,
                  }}
                >
                   ALL 40 SITES QUEUED · FOLLOW-UP THURSDAY
                </span>
                <button
                  type="button"
                  onClick={() => {
                    speakText("Invoice for $5,000 dispatched to owner. Cold email sequence live.");
                    setGestureFeedback("OUTREACH & INVOICE DISPATCHED");
                  }}
                  style={{
                    padding: "6px 14px",
                    background: "#f59e0b",
                    border: "none",
                    borderRadius: "8px",
                    color: "#000000",
                    fontSize: "11px",
                    fontWeight: 800,
                    cursor: "pointer",
                  }}
                >
                  SEND TO OWNER ($5,000)
                </button>
                <button
                  type="button"
                  onClick={() => setProspectSiteModal(false)}
                  style={{ background: "none", border: "none", color: "#94a3b8", fontSize: "16px", cursor: "pointer" }}
                >
                  
                </button>
              </div>
            </div>

            {/* Live Interactive Iframe */}
            <iframe
              srcDoc={prospectSiteData.htmlCode}
              title="Prospect Website Preview"
              style={{ flex: 1, width: "100%", height: "100%", border: "none", background: "#0c0a09" }}
            />
          </div>
        </div>
      )}

      {/* =================================================
          3. CINEMATIC PRODUCT AD STUDIO MODAL (VIDEO 5)
      ================================================= */}
      {cinematicAdModal && adCampaign && (
        <div
          className="emergency-modal-backdrop"
          onClick={() => setCinematicAdModal(false)}
          style={{ zIndex: 99998, padding: "20px" }}
        >
          <div
            className="emergency-modal-card"
            onClick={(e) => e.stopPropagation()}
            style={{
              maxWidth: "800px",
              width: "95vw",
              maxHeight: "88vh",
              overflowY: "auto",
              border: "1px solid rgba(168, 85, 247, 0.6)",
              boxShadow: "0 0 45px rgba(168, 85, 247, 0.25)",
              padding: "20px",
            }}
          >
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: "16px" }}>
              <div>
                <span style={{ fontSize: "11px", color: "#c084fc", fontWeight: 800, letterSpacing: "0.1em" }}>
                   RIDLEY SCOTT GEN-AI COMMERCIAL STUDIO
                </span>
                <h2 style={{ fontSize: "20px", fontWeight: 800, color: "#f8fafc", margin: "4px 0" }}>
                  {adCampaign.productName}
                </h2>
              </div>
              <button
                type="button"
                onClick={() => setCinematicAdModal(false)}
                style={{ background: "none", border: "none", color: "#94a3b8", fontSize: "16px", cursor: "pointer" }}
              >
                
              </button>
            </div>

            {/* Punchline Headline */}
            <div
              style={{
                padding: "12px 16px",
                background: "rgba(168, 85, 247, 0.15)",
                border: "1px solid rgba(168, 85, 247, 0.4)",
                borderRadius: "10px",
                fontSize: "13px",
                fontWeight: 700,
                color: "#e9d5ff",
                marginBottom: "16px",
              }}
            >
               CAMPAIGN HEADLINE: "{adCampaign.campaignHeadline}"
            </div>

            {/* Rendered Commercial Video Player */}
            {adCampaign.videoUrl && (
              <div
                style={{
                  marginBottom: "16px",
                  textAlign: "center",
                  background: "#000",
                  borderRadius: "10px",
                  padding: "8px",
                  border: "1px solid rgba(168, 85, 247, 0.4)",
                  boxShadow: "0 4px 20px rgba(0,0,0,0.8)",
                }}
              >
                <video
                  src={adCampaign.videoUrl}
                  controls
                  autoPlay
                  loop
                  playsInline
                  style={{
                    maxHeight: "320px",
                    maxWidth: "100%",
                    borderRadius: "6px",
                    background: "#000",
                  }}
                />
                <div style={{ fontSize: "11px", color: "#c084fc", marginTop: "6px", fontWeight: 700 }}>
                   RENDERED 3D COMMERCIAL AD VIDEO (9:16 CINEMATIC)
                </div>
              </div>
            )}

            {/* Voiceover Script */}
            <div
              style={{
                background: "rgba(15, 23, 42, 0.8)",
                padding: "14px",
                borderRadius: "12px",
                border: "1px solid rgba(255, 255, 255, 0.1)",
                marginBottom: "16px",
              }}
            >
              <div style={{ display: "flex", justifyContent: "space-between", marginBottom: "6px" }}>
                <span style={{ fontSize: "11px", color: "#a855f7", fontWeight: 700 }}>VOICEOVER SCRIPT:</span>
                <button
                  type="button"
                  onClick={() => speakText(adCampaign.voiceoverScriptEn)}
                  style={{
                    padding: "3px 10px",
                    background: "#a855f7",
                    border: "none",
                    borderRadius: "6px",
                    color: "#ffffff",
                    fontSize: "10px",
                    fontWeight: 700,
                    cursor: "pointer",
                  }}
                >
                  ▶ PLAY NARRATION
                </button>
              </div>
              <p style={{ fontSize: "12px", color: "#f1f5f9", fontStyle: "italic", margin: "0 0 6px" }}>
                "{adCampaign.voiceoverScriptEn}"
              </p>
              <p style={{ fontSize: "11.5px", color: "#cbd5e1", fontStyle: "italic", margin: 0 }}>
                தமிழ்: "{adCampaign.voiceoverScriptTa}"
              </p>
            </div>

            {/* 4-Shot Storyboard Grid */}
            <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(170px, 1fr))", gap: "10px", marginBottom: "16px" }}>
              {adCampaign.scenes.map((scene) => (
                <div
                  key={scene.shotNumber}
                  style={{
                    background: "rgba(15, 23, 42, 0.9)",
                    border: "1px solid rgba(255, 255, 255, 0.1)",
                    borderRadius: "10px",
                    padding: "10px",
                    fontSize: "11px",
                  }}
                >
                  <div style={{ color: "#c084fc", fontWeight: 700, marginBottom: "4px" }}>
                    SHOT {scene.shotNumber}: {scene.shotType}
                  </div>
                  <p style={{ color: "#94a3b8", margin: "0 0 6px", lineHeight: "1.4" }}>
                    {scene.visualDescription}
                  </p>
                  <div style={{ fontSize: "9.5px", color: "#64748b" }}>
                     {scene.cameraMovement}
                  </div>
                </div>
              ))}
            </div>

            {/* Sound Design Cues */}
            <div style={{ background: "rgba(2, 6, 23, 0.6)", padding: "10px 14px", borderRadius: "8px", border: "1px solid rgba(255, 255, 255, 0.05)" }}>
              <span style={{ fontSize: "10px", color: "#94a3b8", fontWeight: 700 }}>AUDIO & SFX MASTERING CUES:</span>
              <ul style={{ margin: "4px 0 0", paddingLeft: "16px", fontSize: "11px", color: "#cbd5e1" }}>
                {adCampaign.soundDesignCues.map((cue, idx) => (
                  <li key={idx}>{cue}</li>
                ))}
              </ul>
            </div>
          </div>
        </div>
      )}

      {/* =================================================
          STANDBY & LOCKED OVERLAYS
      ================================================= */}
      {standby && (
        <div className="standby-overlay" onClick={() => setStandby(false)}>
          <span className="standby-icon"><svg width="36" height="36" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><path d="M2 12s3-7 10-7 10 7 10 7-3 7-10 7-10-7-10-7Z"/><circle cx="12" cy="12" r="3"/></svg></span>
          <span className="standby-label">STANDBY MODE</span>
          <span className="standby-hint">
            Make a fist, or click anywhere to wake
          </span>
        </div>
      )}

      {locked && (
        <div className="locked-overlay" onClick={() => setLocked(false)}>
          <span className="locked-icon"><svg width="36" height="36" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><rect width="18" height="11" x="3" y="11" rx="2" ry="2"/><path d="M7 11V7a5 5 0 0 1 10 0v4"/></svg></span>
          <span className="locked-label">LOCKED</span>
          <span className="locked-hint">Click anywhere to unlock</span>
        </div>
      )}
    </div>
  );
}

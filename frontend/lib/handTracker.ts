import {
  FilesetResolver,
  HandLandmarker,
  type NormalizedLandmark,
} from "@mediapipe/tasks-vision";

const WASM_CDN =
  "https://cdn.jsdelivr.net/npm/@mediapipe/tasks-vision@0.10.35/wasm";
const MODEL_URL =
  "https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task";

// Landmark indices (MediaPipe hand model)
const WRIST = 0;
const THUMB_IP = 3;
const THUMB_TIP = 4;
const INDEX_MCP = 5;
const INDEX_PIP = 6;
const INDEX_TIP = 8;
const MIDDLE_MCP = 9;
const MIDDLE_PIP = 10;
const MIDDLE_TIP = 12;
const RING_PIP = 14;
const RING_TIP = 16;
const PINKY_PIP = 18;
const PINKY_TIP = 20;

// Pinch hysteresis: thumb–index distance relative to hand size
const PINCH_ON = 0.32;
const PINCH_OFF = 0.45;

// How strongly hand movement rotates the orb (radians per normalized unit)
const ROTATE_SPEED = 5.0;
// Smoothing factor for grab-point tracking (0..1, higher = snappier)
const SMOOTHING = 0.4;

// One-hand static-pose gestures (fist / open palm / thumbs up) — how
// long a pose must be held before it fires, and the minimum gap
// between two firings so a held pose doesn't spam repeatedly.
const POSE_HOLD_MS = 450;
const POSE_COOLDOWN_MS = 800;

export type GestureMode = "idle" | "spin" | "zoom";

/**
 * One-hand static poses used as control shortcuts. These are simple
 * heuristic shape detectors (finger-extended / finger-curled), not real
 * sign-language recognition — a small, deliberately limited vocabulary
 * of control gestures rather than full ASL.
 */
export type DynamicMotionGesture =
  | "swipe_left"
  | "swipe_right"
  | "scroll_up"
  | "scroll_down";

export type HandPoseGesture =
  | "fist"
  | "open_palm"
  | "thumbs_up"
  | "peace"
  | "rock_on"
  | "pointing"
  | "none";

export interface TrackerStatus {
  hands: number;
  mode: GestureMode;
}

export interface AirReticleState {
  active: boolean;
  x: number; // 0..1 (screen normalized, mirrored)
  y: number; // 0..1
  rawScreenX: number; // in pixels
  rawScreenY: number; // in pixels
  pinching: boolean;
  pinchRatio: number;
  handsCount: number;
  status: string; // "LOCKED" | "TRACKING" | "AIR_PINCH" | "STANDBY" | "AIR_TAP_1_FINGER"
  isOneFingerTap?: boolean;
}

export interface HandTrackerCallbacks {
  /** Called when a single pinched hand drags: deltas in mirrored normalized coords. */
  onRotate(deltaTheta: number, deltaPhi: number): void;
  /** Called when both hands pinch and spread/close: multiply camera distance by factor. */
  onZoom(factor: number): void;
  onStatus(status: TrackerStatus): void;
  /**
   * Fired once when a one-hand static pose is held for POSE_HOLD_MS.
   */
  onPoseGesture?(gesture: HandPoseGesture): void;
  /** Called every frame with smoothed holographic air reticle position and pinch status */
  onAirReticle?(reticle: AirReticleState): void;
  /** Called when a pinch-click occurs (air-tap on virtual UI / 3D model) */
  onPinchClick?(point: { x: number; y: number; clientX: number; clientY: number }): void;
  /** Called when two hands are detected to scale holographic models/scene */
  onTwoHandScale?(scaleFactor: number, distance: number): void;
  /** Dynamic motion gesture: swipe_left, swipe_right (side-la thallu), scroll_up, scroll_down */
  onMotionGesture?(gesture: DynamicMotionGesture): void;
}

interface Point {
  x: number;
  y: number;
}

interface HandState {
  pinching: boolean;
  grab: Point; // smoothed pinch midpoint, mirrored
}

export class HandTracker {
  private video: HTMLVideoElement;
  private overlay: HTMLCanvasElement;
  private callbacks: HandTrackerCallbacks;
  private landmarker: HandLandmarker | null = null;
  private stream: MediaStream | null = null;
  private rafId = 0;
  private running = false;
  private lastVideoTime = -1;

  // keyed by handedness label so state survives re-ordering between frames
  private handStates = new Map<string, HandState>();
  private prevMode: GestureMode = "idle";
  private prevSpinGrab: Point | null = null;
  private prevZoomDist: number | null = null;
  private lastStatus: TrackerStatus = { hands: 0, mode: "idle" };

  // One-hand static-pose gesture debounce state
  private poseHoldGesture: HandPoseGesture = "none";
  private poseHoldSince = 0;
  private poseArmed = true;
  private lastPoseFiredAt = 0;

  // Holographic Air Reticle & Pinch-Click state (Feature 5)
  private reticlePos: Point = { x: 0.5, y: 0.5 };
  private wasPinchingReticle = false;
  private prevTwoHandDistance: number | null = null;
  private lastPinchClickTime = 0;
  private prevIndexZ: number | null = null;
  private prevIndexY: number | null = null;
  private posHistory: Array<{ x: number; y: number; time: number }> = [];
  private lastMotionFiredAt = 0;
  private lastScrollFiredAt = 0;

  constructor(
    video: HTMLVideoElement,
    overlay: HTMLCanvasElement,
    callbacks: HandTrackerCallbacks,
  ) {
    this.video = video;
    this.overlay = overlay;
    this.callbacks = callbacks;
  }

  async start(): Promise<void> {
    this.stream = await navigator.mediaDevices.getUserMedia({
      video: { width: 640, height: 480, facingMode: "user" },
      audio: false,
    });
    this.video.srcObject = this.stream;
    await this.video.play();

    const fileset = await FilesetResolver.forVisionTasks(WASM_CDN);
    const options = {
      baseOptions: { modelAssetPath: MODEL_URL, delegate: "GPU" as const },
      runningMode: "VIDEO" as const,
      numHands: 2,
      minHandDetectionConfidence: 0.6,
      minHandPresenceConfidence: 0.6,
      minTrackingConfidence: 0.6,
    };
    try {
      this.landmarker = await HandLandmarker.createFromOptions(
        fileset,
        options,
      );
    } catch {
      // Some browsers/GPUs reject the GPU delegate — fall back to CPU
      this.landmarker = await HandLandmarker.createFromOptions(fileset, {
        ...options,
        baseOptions: { ...options.baseOptions, delegate: "CPU" as const },
      });
    }

    this.running = true;
    this.loop();
  }

  stop(): void {
    this.running = false;
    cancelAnimationFrame(this.rafId);
    this.landmarker?.close();
    this.landmarker = null;
    this.stream?.getTracks().forEach((t) => t.stop());
    this.stream = null;
    this.video.srcObject = null;
    this.handStates.clear();
    this.prevMode = "idle";
    this.prevSpinGrab = null;
    this.prevZoomDist = null;
    this.poseHoldGesture = "none";
    this.poseHoldSince = 0;
    this.poseArmed = true;
    this.lastPoseFiredAt = 0;
    this.reticlePos = { x: 0.5, y: 0.5 };
    this.wasPinchingReticle = false;
    this.prevTwoHandDistance = null;
    this.callbacks.onAirReticle?.({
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
    const ctx = this.overlay.getContext("2d");
    ctx?.clearRect(0, 0, this.overlay.width, this.overlay.height);
    this.emitStatus({ hands: 0, mode: "idle" });
  }

  private loop = () => {
    if (!this.running) return;
    this.rafId = requestAnimationFrame(this.loop);

    if (!this.landmarker || this.video.readyState < 2) return;
    if (this.video.currentTime === this.lastVideoTime) return;
    this.lastVideoTime = this.video.currentTime;

    const result = this.landmarker.detectForVideo(
      this.video,
      performance.now(),
    );
    this.processHands(
      result.landmarks,
      result.handedness.map((h) => h[0]?.categoryName ?? "?"),
    );
    this.drawOverlay(result.landmarks);
  };

  private processHands(
    landmarks: NormalizedLandmark[][],
    labels: string[],
  ): void {
    const pinchedGrabs: Point[] = [];
    const seen = new Set<string>();

    landmarks.forEach((lm, i) => {
      const label = labels[i];
      seen.add(label);

      const handScale = dist2d(lm[WRIST], lm[MIDDLE_MCP]);
      if (handScale < 1e-6) return;
      const pinchRatio = dist2d(lm[THUMB_TIP], lm[INDEX_TIP]) / handScale;

      // Mirrored so hand-right = screen-right from the user's perspective
      const raw: Point = {
        x: 1 - (lm[THUMB_TIP].x + lm[INDEX_TIP].x) / 2,
        y: (lm[THUMB_TIP].y + lm[INDEX_TIP].y) / 2,
      };

      let state = this.handStates.get(label);
      if (!state) {
        state = { pinching: false, grab: raw };
        this.handStates.set(label, state);
      }

      // Hysteresis so the pinch doesn't flicker on/off at the threshold
      if (state.pinching && pinchRatio > PINCH_OFF) state.pinching = false;
      else if (!state.pinching && pinchRatio < PINCH_ON) state.pinching = true;

      state.grab = {
        x: state.grab.x + (raw.x - state.grab.x) * SMOOTHING,
        y: state.grab.y + (raw.y - state.grab.y) * SMOOTHING,
      };

      if (state.pinching) pinchedGrabs.push(state.grab);
    });

    // Drop state for hands that left the frame
    for (const key of this.handStates.keys()) {
      if (!seen.has(key)) this.handStates.delete(key);
    }

    // Prevent accidental 3D spin when user is using 1-Finger mouse control or 2-Finger scroll
    let isFingerNavActive = false;
    if (landmarks.length > 0) {
      const pLm = landmarks[0];
      const idxExt = isFingerExtended(pLm, INDEX_TIP, INDEX_PIP);
      const midExt = isFingerExtended(pLm, MIDDLE_TIP, MIDDLE_PIP);
      if (idxExt || midExt) {
        isFingerNavActive = true;
      }
    }

    const mode: GestureMode =
      pinchedGrabs.length >= 2
        ? "zoom"
        : (pinchedGrabs.length === 1 && !isFingerNavActive)
          ? "spin"
          : "idle";

    // Reset reference points on any mode change to avoid jumps
    if (mode !== this.prevMode) {
      this.prevSpinGrab = null;
      this.prevZoomDist = null;
      this.prevMode = mode;
    }

    if (mode === "spin") {
      const grab = pinchedGrabs[0];
      if (this.prevSpinGrab) {
        const dx = grab.x - this.prevSpinGrab.x;
        const dy = grab.y - this.prevSpinGrab.y;
        if (Math.abs(dx) > 1e-4 || Math.abs(dy) > 1e-4) {
          this.callbacks.onRotate(dx * ROTATE_SPEED, dy * ROTATE_SPEED);
        }
      }
      this.prevSpinGrab = grab;
    } else if (mode === "zoom") {
      const d = Math.hypot(
        pinchedGrabs[0].x - pinchedGrabs[1].x,
        pinchedGrabs[0].y - pinchedGrabs[1].y,
      );
      if (this.prevZoomDist && d > 1e-4) {
        // Spread hands apart -> factor < 1 -> camera moves closer
        const factor = Math.min(1.18, Math.max(0.85, this.prevZoomDist / d));
        this.callbacks.onZoom(factor);
      }
      this.prevZoomDist = d;
    }

    this.emitStatus({ hands: landmarks.length, mode });

    // =================================================
    // DEDICATED 1-FINGER (MOUSE & CHOOSE) VS 2-FINGERS (SCROLL & SWIPE)
    // =================================================
    if (landmarks.length > 0) {
      const primaryLm = landmarks[0];
      const handScale = dist2d(primaryLm[WRIST], primaryLm[MIDDLE_MCP]);
      const indexExt = isFingerExtended(primaryLm, INDEX_TIP, INDEX_PIP);
      const middleExt = isFingerExtended(primaryLm, MIDDLE_TIP, MIDDLE_PIP);
      const ringExt = isFingerExtended(primaryLm, RING_TIP, RING_PIP);
      const pinkyExt = isFingerExtended(primaryLm, PINKY_TIP, PINKY_PIP);

      const isOneFinger = indexExt && !middleExt && !ringExt && !pinkyExt;
      const isTwoFingers = indexExt && middleExt && !ringExt && !pinkyExt;

      const screenW = typeof window !== "undefined" ? window.innerWidth : 1920;
      const screenH = typeof window !== "undefined" ? window.innerHeight : 1080;
      const nowMs = performance.now();

      if (isTwoFingers) {
        // =============================================================
        // 2 FINGERS: SCROLL UP/DOWN & SWIPE LEFT/RIGHT (SIDE-LA THALLU)
        // =============================================================
        const twoFingerX = 1 - (primaryLm[INDEX_TIP].x + primaryLm[MIDDLE_TIP].x) / 2;
        const twoFingerY = (primaryLm[INDEX_TIP].y + primaryLm[MIDDLE_TIP].y) / 2;

        this.reticlePos.x += (twoFingerX - this.reticlePos.x) * 0.45;
        this.reticlePos.y += (twoFingerY - this.reticlePos.y) * 0.45;
        const rawScreenX = Math.round(this.reticlePos.x * screenW);
        const rawScreenY = Math.round(this.reticlePos.y * screenH);

        this.posHistory.push({ x: twoFingerX, y: twoFingerY, time: nowMs });
        while (this.posHistory.length > 0 && nowMs - this.posHistory[0].time > 320) {
          this.posHistory.shift();
        }

        if (this.posHistory.length >= 3) {
          const oldest = this.posHistory[0];
          const dt = (nowMs - oldest.time) / 1000;
          const dx = twoFingerX - oldest.x;
          const dy = twoFingerY - oldest.y;
          const vx = dx / (dt || 0.1);

          // Horizontal 2-Finger Swipe (Side-la thalli vidrathu)
          if (nowMs - this.lastMotionFiredAt > 550) {
            if (dx > 0.14 && vx > 0.45) {
              this.lastMotionFiredAt = nowMs;
              this.posHistory = [];
              this.callbacks.onMotionGesture?.("swipe_right");
            } else if (dx < -0.14 && vx < -0.45) {
              this.lastMotionFiredAt = nowMs;
              this.posHistory = [];
              this.callbacks.onMotionGesture?.("swipe_left");
            }
          }

          // Vertical 2-Finger Scroll (Trackpad style)
          if (nowMs - this.lastScrollFiredAt > 130) {
            if (dy < -0.03) {
              this.lastScrollFiredAt = nowMs;
              this.callbacks.onMotionGesture?.("scroll_up");
            } else if (dy > 0.03) {
              this.lastScrollFiredAt = nowMs;
              this.callbacks.onMotionGesture?.("scroll_down");
            }
          }
        }

        // Two finger tip spread/pinch for zoom
        const tipDist = dist2d(primaryLm[INDEX_TIP], primaryLm[MIDDLE_TIP]);
        if (this.prevTwoHandDistance !== null && Math.abs(tipDist - this.prevTwoHandDistance) > 0.008) {
          const factor = tipDist > this.prevTwoHandDistance ? 0.96 : 1.04;
          this.callbacks.onZoom(factor);
        }
        this.prevTwoHandDistance = tipDist;

        // Disallow clicks in 2-finger scroll mode (Guarantees zero accidental clicks!)
        this.wasPinchingReticle = false;

        this.callbacks.onAirReticle?.({
          active: true,
          x: this.reticlePos.x,
          y: this.reticlePos.y,
          rawScreenX,
          rawScreenY,
          pinching: false,
          pinchRatio: 1,
          handsCount: landmarks.length,
          status: "2_FINGERS_SCROLL_SWIPE",
          isOneFingerTap: false,
        });

      } else {
        // =============================================================
        // 1 FINGER: MOUSE CONTROL & CHOOSE / AIR-TAP / CLICK
        // =============================================================
        const rawReticleX = 1 - primaryLm[INDEX_TIP].x;
        const rawReticleY = primaryLm[INDEX_TIP].y;

        this.reticlePos.x += (rawReticleX - this.reticlePos.x) * 0.55;
        this.reticlePos.y += (rawReticleY - this.reticlePos.y) * 0.55;
        const rawScreenX = Math.round(this.reticlePos.x * screenW);
        const rawScreenY = Math.round(this.reticlePos.y * screenH);

        const pinchDist = dist2d(primaryLm[THUMB_TIP], primaryLm[INDEX_TIP]);
        const pinchRatio = handScale > 1e-6 ? pinchDist / handScale : 1;
        const isPinching = pinchRatio < PINCH_ON;

        // 1-Finger Air-Tap Detection (Forward Z dip or tap dip)
        const indexZ = primaryLm[INDEX_TIP].z;
        const indexY = primaryLm[INDEX_TIP].y;
        const deltaZ = this.prevIndexZ !== null ? indexZ - this.prevIndexZ : 0;
        const deltaY = this.prevIndexY !== null ? indexY - this.prevIndexY : 0;
        const isOneFingerAirTap = isOneFinger && (deltaZ < -0.038 || deltaY > 0.05);

        this.prevIndexZ = indexZ;
        this.prevIndexY = indexY;
        this.prevTwoHandDistance = null;

        const isClicking = isOneFinger && (isPinching || isOneFingerAirTap);

        if (isClicking && !this.wasPinchingReticle && nowMs - this.lastPinchClickTime > 260) {
          this.lastPinchClickTime = nowMs;
          this.callbacks.onPinchClick?.({
            x: this.reticlePos.x,
            y: this.reticlePos.y,
            clientX: rawScreenX,
            clientY: rawScreenY,
          });
        }
        this.wasPinchingReticle = isClicking;

        this.callbacks.onAirReticle?.({
          active: true,
          x: this.reticlePos.x,
          y: this.reticlePos.y,
          rawScreenX,
          rawScreenY,
          pinching: isClicking,
          pinchRatio,
          handsCount: landmarks.length,
          status: isClicking ? "1_FINGER_CHOSEN" : (isOneFinger ? "1_FINGER_MOUSE" : "HAND_TRACKING"),
          isOneFingerTap: isOneFingerAirTap,
        });
      }

      // 2-Hand spatial scaling
      if (landmarks.length >= 2) {
        const h0 = landmarks[0][WRIST];
        const h1 = landmarks[1][WRIST];
        const currentDist = Math.hypot(h0.x - h1.x, h0.y - h1.y);
        if (this.prevTwoHandDistance !== null && Math.abs(currentDist - this.prevTwoHandDistance) > 0.005) {
          const factor = currentDist / this.prevTwoHandDistance;
          if (factor > 0.8 && factor < 1.3) {
            this.callbacks.onTwoHandScale?.(factor, currentDist);
          }
        }
        this.prevTwoHandDistance = currentDist;
      } else {
        this.prevTwoHandDistance = null;
      }
    } else {
      this.callbacks.onAirReticle?.({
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
      this.wasPinchingReticle = false;
      this.prevTwoHandDistance = null;
    }

    // =================================================
    // ONE-HAND POSE GESTURES (fist / open palm / thumbs up)
    // Only evaluated with exactly one hand in frame, and only
    // when that hand isn't currently pinching (pinch is
    // reserved for spin). Any other situation resets the
    // hold-timer so a pose can't "carry over" between contexts.
    // =================================================

    if (landmarks.length === 1 && mode !== "spin") {
      const pose = classifyPose(landmarks[0]);
      this.updatePoseGesture(pose);
    } else {
      this.updatePoseGesture("none");
    }
  }

  private updatePoseGesture(pose: HandPoseGesture): void {
    const now = performance.now();

    if (pose === "none") {
      this.poseHoldGesture = "none";
      this.poseHoldSince = 0;
      this.poseArmed = true;
      return;
    }

    if (pose !== this.poseHoldGesture) {
      this.poseHoldGesture = pose;
      this.poseHoldSince = now;
      return;
    }

    const held = now - this.poseHoldSince;
    const cooledDown = now - this.lastPoseFiredAt >= POSE_COOLDOWN_MS;

    if (held >= POSE_HOLD_MS && this.poseArmed && cooledDown) {
      this.poseArmed = false;
      this.lastPoseFiredAt = now;
      this.callbacks.onPoseGesture?.(pose);
    }
  }

  private emitStatus(status: TrackerStatus): void {
    if (
      status.hands !== this.lastStatus.hands ||
      status.mode !== this.lastStatus.mode
    ) {
      this.lastStatus = status;
      this.callbacks.onStatus(status);
    }
  }

  private drawOverlay(landmarks: NormalizedLandmark[][]): void {
    const ctx = this.overlay.getContext("2d");
    if (!ctx) return;
    const { width, height } = this.overlay;
    ctx.clearRect(0, 0, width, height);

    for (const lm of landmarks) {
      const thumb = lm[THUMB_TIP];
      const index = lm[INDEX_TIP];
      // Overlay canvas sits on the mirrored video preview, so mirror x here too
      const tx = (1 - thumb.x) * width;
      const ty = thumb.y * height;
      const ix = (1 - index.x) * width;
      const iy = index.y * height;

      const handScale = dist2d(lm[WRIST], lm[MIDDLE_MCP]);
      const pinched =
        handScale > 1e-6 && dist2d(thumb, index) / handScale < PINCH_ON;

      ctx.strokeStyle = pinched ? "#ffcc66" : "rgba(255,170,48,0.5)";
      ctx.lineWidth = pinched ? 2 : 1;
      ctx.beginPath();
      ctx.moveTo(tx, ty);
      ctx.lineTo(ix, iy);
      ctx.stroke();

      ctx.fillStyle = pinched ? "#ffcc66" : "rgba(255,170,48,0.7)";
      for (const [x, y] of [
        [tx, ty],
        [ix, iy],
      ]) {
        ctx.beginPath();
        ctx.arc(x, y, pinched ? 5 : 3, 0, Math.PI * 2);
        ctx.fill();
      }

      // =====================================================
      // WRIST & PALM HOLOGRAPHIC AURA PROJECTOR (AUGMA HOLO-EXPLORER)
      // =====================================================
      const wrist = lm[WRIST];
      const middleMcp = lm[MIDDLE_MCP];
      const wx = (1 - wrist.x) * width;
      const wy = wrist.y * height;
      const px = (1 - (wrist.x + middleMcp.x) * 0.5) * width;
      const py = (wrist.y + middleMcp.y) * 0.5 * height;

      const auraTime = performance.now() * 0.0025;
      const rWrist = Math.max(16, handScale * width * 0.28);
      const rPalm = Math.max(22, handScale * width * 0.38);

      // 1. Wrist Rotating Cyan Concentric Ring
      ctx.save();
      ctx.translate(wx, wy);
      ctx.rotate(auraTime);
      ctx.strokeStyle = "rgba(0, 240, 255, 0.85)";
      ctx.lineWidth = 1.5;
      ctx.setLineDash([6, 4]);
      ctx.beginPath();
      ctx.arc(0, 0, rWrist, 0, Math.PI * 2);
      ctx.stroke();

      // Wrist Inner Magenta Ring (from video)
      ctx.rotate(-auraTime * 1.8);
      ctx.strokeStyle = "rgba(236, 72, 153, 0.8)";
      ctx.lineWidth = 1.2;
      ctx.setLineDash([]);
      ctx.beginPath();
      ctx.arc(0, 0, rWrist * 0.65, 0, Math.PI * 2);
      ctx.stroke();

      // Wrist 4 Cardinal Dots
      ctx.fillStyle = "#00f0ff";
      for (let a = 0; a < 4; a++) {
        const dotAngle = (a * Math.PI) / 2;
        ctx.beginPath();
        ctx.arc(Math.cos(dotAngle) * rWrist, Math.sin(dotAngle) * rWrist, 2.5, 0, Math.PI * 2);
        ctx.fill();
      }
      ctx.restore();

      // 2. Palm Center Projector Aura (Concentric Double Ring & Cross Conduits)
      ctx.save();
      ctx.translate(px, py);
      ctx.rotate(-auraTime * 1.2);
      ctx.strokeStyle = "rgba(0, 240, 255, 0.75)";
      ctx.lineWidth = 1.5;
      ctx.setLineDash([8, 5]);
      ctx.beginPath();
      ctx.arc(0, 0, rPalm, 0, Math.PI * 2);
      ctx.stroke();

      ctx.strokeStyle = "rgba(56, 189, 248, 0.6)";
      ctx.lineWidth = 1.0;
      ctx.setLineDash([]);
      ctx.beginPath();
      ctx.arc(0, 0, rPalm * 0.5, 0, Math.PI * 2);
      ctx.stroke();

      // Palm Center Glow Dot
      ctx.fillStyle = "#ffffff";
      ctx.beginPath();
      ctx.arc(0, 0, 3.5, 0, Math.PI * 2);
      ctx.fill();
      ctx.restore();

      // 3. Radial Conduit line connecting Wrist to Palm
      ctx.save();
      ctx.strokeStyle = "rgba(0, 240, 255, 0.4)";
      ctx.lineWidth = 1;
      ctx.setLineDash([3, 3]);
      ctx.beginPath();
      ctx.moveTo(wx, wy);
      ctx.lineTo(px, py);
      ctx.stroke();
      ctx.restore();

      // Holographic cyber reticle overlay on index finger tip
      ctx.strokeStyle = pinched ? "#00f0ff" : "rgba(0, 240, 255, 0.7)";
      ctx.lineWidth = pinched ? 2 : 1;
      ctx.beginPath();
      ctx.arc(ix, iy, pinched ? 14 : 9, 0, Math.PI * 2);
      ctx.stroke();

      // Crosshair brackets
      ctx.beginPath();
      ctx.moveTo(ix - 12, iy);
      ctx.lineTo(ix + 12, iy);
      ctx.moveTo(ix, iy - 12);
      ctx.lineTo(ix, iy + 12);
      ctx.stroke();

      // Holographic gesture feedback tag in webcam preview
      if (this.poseHoldGesture !== "none") {
        ctx.save();
        ctx.fillStyle = "#00f0ff";
        ctx.font = "bold 13px monospace";
        ctx.shadowColor = "#00f0ff";
        ctx.shadowBlur = 6;
        const tag =
          this.poseHoldGesture === "peace"
            ? "PEACE [NEXT 3D MODEL]"
            : this.poseHoldGesture === "rock_on"
            ? "ROCK-ON [EXPLODE CAD]"
            : this.poseHoldGesture === "fist"
            ? "FIST [REASSEMBLE / RESET]"
            : this.poseHoldGesture === "open_palm"
            ? "PALM [STABILIZE]"
            : this.poseHoldGesture === "thumbs_up"
            ? "THUMBS UP"
            : this.poseHoldGesture === "pointing"
            ? "POINT [AIR RETICLE]"
            : "";
        ctx.fillText(tag, ix - 30, iy - 20);
        ctx.restore();
      }
    }
  }
}

function dist2d(a: NormalizedLandmark, b: NormalizedLandmark): number {
  return Math.hypot(a.x - b.x, a.y - b.y);
}

/**
 * Rotation-tolerant "is this finger extended" test: an extended finger's
 * tip sits noticeably farther from the wrist than its own PIP joint does;
 * a curled finger's tip folds back in toward the wrist. The 1.15 margin
 * absorbs landmark jitter without needing to know the hand's orientation.
 */
function isFingerExtended(
  lm: NormalizedLandmark[],
  tipIdx: number,
  pipIdx: number,
): boolean {
  return dist2d(lm[tipIdx], lm[WRIST]) > dist2d(lm[pipIdx], lm[WRIST]) * 1.15;
}

/**
 * Static-pose classifier for holographic 3D gestures:
 *   - peace (V-Sign): Index & Middle extended, Ring & Pinky curled -> Cycles 3D Model
 *   - rock_on (Horns): Index & Pinky extended, Middle & Ring curled -> Explodes / Disassembles Model Parts
 *   - pointing: Index extended only -> Holographic Air Reticle Targeting
 *   - fist: All fingers curled -> Reassembles / Magnetic Snap Back
 *   - open_palm: All fingers extended -> Stabilizes / Pauses Spin
 *   - thumbs_up: Thumb pointing upward -> Auto-spin toggle / Confirm
 */
function classifyPose(lm: NormalizedLandmark[]): HandPoseGesture {
  const handScale = dist2d(lm[WRIST], lm[MIDDLE_MCP]);
  if (handScale < 1e-6) return "none";

  const indexExt = isFingerExtended(lm, INDEX_TIP, INDEX_PIP);
  const middleExt = isFingerExtended(lm, MIDDLE_TIP, MIDDLE_PIP);
  const ringExt = isFingerExtended(lm, RING_TIP, RING_PIP);
  const pinkyExt = isFingerExtended(lm, PINKY_TIP, PINKY_PIP);
  const fourExtendedCount = [indexExt, middleExt, ringExt, pinkyExt].filter(
    Boolean,
  ).length;

  const thumbExtended =
    dist2d(lm[THUMB_TIP], lm[WRIST]) > dist2d(lm[THUMB_IP], lm[WRIST]) * 1.1;

  // Thumb tip well above the wrist on screen (image y grows downward)
  const thumbPointingUp = lm[WRIST].y - lm[THUMB_TIP].y > handScale * 0.5;

  // 1. Peace Sign / V-Sign: Index and Middle extended, Ring and Pinky curled
  if (indexExt && middleExt && !ringExt && !pinkyExt) {
    return "peace";
  }

  // 2. Rock-On / Horns: Index and Pinky extended, Middle and Ring curled
  if (indexExt && pinkyExt && !middleExt && !ringExt) {
    return "rock_on";
  }

  // 3. Pointing: Index finger extended only
  if (indexExt && !middleExt && !ringExt && !pinkyExt) {
    return "pointing";
  }

  // 4. Thumbs Up: Four fingers curled, thumb pointing upward
  if (fourExtendedCount === 0 && thumbExtended && thumbPointingUp) {
    return "thumbs_up";
  }

  // 5. Fist: All fingers and thumb curled
  if (fourExtendedCount === 0 && !thumbExtended) {
    return "fist";
  }

  // 6. Open Palm: All four fingers and thumb extended
  if (fourExtendedCount >= 3 && thumbExtended) {
    return "open_palm";
  }

  return "none";
}

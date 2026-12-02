import {
  FilesetResolver,
  FaceLandmarker,
  type NormalizedLandmark,
} from "@mediapipe/tasks-vision";

const WASM_CDN =
  "https://cdn.jsdelivr.net/npm/@mediapipe/tasks-vision@0.10.35/wasm";
const FACE_MODEL_URL =
  "https://storage.googleapis.com/mediapipe-models/face_landmarker/face_landmarker/float16/1/face_landmarker.task";

export interface FaceTrackerStatus {
  faceDetected: boolean;
  score: number;
  pitch: number;
  yaw: number;
  roll: number;
}

export interface FaceTrackerCallbacks {
  onFaceLandmarks?(landmarks: NormalizedLandmark[]): void;
  onStatus?(status: FaceTrackerStatus): void;
}

export class FaceTracker {
  private video: HTMLVideoElement;
  private overlay: HTMLCanvasElement;
  private callbacks: FaceTrackerCallbacks;
  private landmarker: FaceLandmarker | null = null;
  private stream: MediaStream | null = null;
  private rafId = 0;
  private running = false;
  private lastVideoTime = -1;

  constructor(
    video: HTMLVideoElement,
    overlay: HTMLCanvasElement,
    callbacks: FaceTrackerCallbacks,
  ) {
    this.video = video;
    this.overlay = overlay;
    this.callbacks = callbacks;
  }

  async start(existingStream?: MediaStream): Promise<void> {
    if (existingStream) {
      this.stream = existingStream;
      this.video.srcObject = existingStream;
      await this.video.play().catch(() => {});
    } else {
      this.stream = await navigator.mediaDevices.getUserMedia({
        video: { width: 640, height: 480, facingMode: "user" },
        audio: false,
      });
      this.video.srcObject = this.stream;
      await this.video.play();
    }

    const fileset = await FilesetResolver.forVisionTasks(WASM_CDN);
    const options = {
      baseOptions: { modelAssetPath: FACE_MODEL_URL, delegate: "GPU" as const },
      runningMode: "VIDEO" as const,
      numFaces: 1,
      minFaceDetectionConfidence: 0.5,
      minFacePresenceConfidence: 0.5,
      minTrackingConfidence: 0.5,
      outputFaceBlendshapes: true,
      outputFacialTransformationMatrixes: true,
    };

    try {
      this.landmarker = await FaceLandmarker.createFromOptions(fileset, options);
    } catch {
      // Fallback to CPU delegate if GPU not supported on device
      this.landmarker = await FaceLandmarker.createFromOptions(fileset, {
        ...options,
        baseOptions: { modelAssetPath: FACE_MODEL_URL, delegate: "CPU" as const },
      });
    }

    this.running = true;
    this.loop();
  }

  stop(keepStream = false): void {
    this.running = false;
    cancelAnimationFrame(this.rafId);

    if (this.stream && !keepStream) {
      this.stream.getTracks().forEach((track) => track.stop());
      this.stream = null;
    }
    if (this.video && !keepStream) {
      this.video.srcObject = null;
    }
    this.landmarker = null;
    this.lastVideoTime = -1;

    const ctx = this.overlay.getContext("2d");
    if (ctx) {
      ctx.clearRect(0, 0, this.overlay.width, this.overlay.height);
    }
  }

  private loop = (): void => {
    if (!this.running) return;

    if (
      this.landmarker &&
      this.video.readyState >= HTMLMediaElement.HAVE_CURRENT_DATA &&
      this.video.currentTime !== this.lastVideoTime
    ) {
      this.lastVideoTime = this.video.currentTime;
      try {
        const result = this.landmarker.detectForVideo(
          this.video,
          performance.now(),
        );

        const ctx = this.overlay.getContext("2d");
        if (ctx) {
          ctx.clearRect(0, 0, this.overlay.width, this.overlay.height);
        }

        if (result && result.faceLandmarks && result.faceLandmarks.length > 0) {
          const landmarks = result.faceLandmarks[0];

          if (ctx) {
            this.drawHolographicFaceMesh(ctx, landmarks);
          }

          const pLeft = landmarks[33];
          const pRight = landmarks[263];
          let rollDeg = 0;
          if (pLeft && pRight) {
            rollDeg = -Math.atan2(pRight.y - pLeft.y, pRight.x - pLeft.x) * (180 / Math.PI);
          }

          this.callbacks.onFaceLandmarks?.(landmarks);
          this.callbacks.onStatus?.({
            faceDetected: true,
            score: 0.98,
            pitch: 0,
            yaw: 0,
            roll: rollDeg,
          });
        } else {
          this.callbacks.onStatus?.({
            faceDetected: false,
            score: 0,
            pitch: 0,
            yaw: 0,
            roll: 0,
          });
        }
      } catch (err) {
        console.warn("FaceLandmarker detection error:", err);
      }
    }

    this.rafId = requestAnimationFrame(this.loop);
  };

  /**
   * Draw futuristic holographic cyan wireframe & reticle over detected face
   */
  private drawHolographicFaceMesh(
    ctx: CanvasRenderingContext2D,
    landmarks: NormalizedLandmark[],
  ): void {
    const w = this.overlay.width;
    const h = this.overlay.height;

    ctx.save();
    // Mirror horizontally so it feels like a natural mirror
    ctx.translate(w, 0);
    ctx.scale(-1, 1);

    // Contours list: Jawline, eyebrows, eyes, lips, nose
    // Face Oval: landmarks 10, 338, 297, 332, 284, 251, 389, 356, 454, 323, 361, 288, 397, 365, 379, 378, 400, 377, 152, 148, 176, 149, 150, 136, 172, 58, 132, 93, 234, 127, 162, 21, 54, 103, 67, 109
    ctx.strokeStyle = "rgba(0, 240, 255, 0.6)";
    ctx.lineWidth = 1.0;

    // Draw Face Oval
    const ovalIndices = [
      10, 338, 297, 332, 284, 251, 389, 356, 454, 323, 361, 288, 397, 365, 379,
      378, 400, 377, 152, 148, 176, 149, 150, 136, 172, 58, 132, 93, 234, 127,
      162, 21, 54, 103, 67, 109, 10,
    ];

    ctx.beginPath();
    for (let i = 0; i < ovalIndices.length; i++) {
      const idx = ovalIndices[i];
      const pt = landmarks[idx];
      if (!pt) continue;
      const x = pt.x * w;
      const y = pt.y * h;
      if (i === 0) ctx.moveTo(x, y);
      else ctx.lineTo(x, y);
    }
    ctx.stroke();

    // Draw Nose Bridge & Tip (168, 6, 197, 195, 5, 4, 1)
    const noseIndices = [168, 6, 197, 195, 5, 4, 1];
    ctx.strokeStyle = "rgba(255, 170, 0, 0.75)";
    ctx.beginPath();
    for (let i = 0; i < noseIndices.length; i++) {
      const pt = landmarks[noseIndices[i]];
      if (!pt) continue;
      const x = pt.x * w;
      const y = pt.y * h;
      if (i === 0) ctx.moveTo(x, y);
      else ctx.lineTo(x, y);
    }
    ctx.stroke();

    // Draw Lips Outer (61, 146, 91, 181, 84, 17, 314, 405, 321, 375, 291, 409, 270, 269, 267, 0, 37, 39, 40, 185, 61)
    const lipsIndices = [
      61, 146, 91, 181, 84, 17, 314, 405, 321, 375, 291, 409, 270, 269, 267,
      0, 37, 39, 40, 185, 61,
    ];
    ctx.strokeStyle = "rgba(0, 255, 102, 0.7)";
    ctx.beginPath();
    for (let i = 0; i < lipsIndices.length; i++) {
      const pt = landmarks[lipsIndices[i]];
      if (!pt) continue;
      const x = pt.x * w;
      const y = pt.y * h;
      if (i === 0) ctx.moveTo(x, y);
      else ctx.lineTo(x, y);
    }
    ctx.stroke();

    // Draw Left Eye (33, 160, 158, 133, 153, 144, 33) & Right Eye (362, 385, 387, 263, 373, 380, 362)
    const eyeL = [33, 160, 158, 133, 153, 144, 33];
    const eyeR = [362, 385, 387, 263, 373, 380, 362];
    ctx.strokeStyle = "rgba(0, 240, 255, 0.9)";
    [eyeL, eyeR].forEach((indices) => {
      ctx.beginPath();
      for (let i = 0; i < indices.length; i++) {
        const pt = landmarks[indices[i]];
        if (!pt) continue;
        const x = pt.x * w;
        const y = pt.y * h;
        if (i === 0) ctx.moveTo(x, y);
        else ctx.lineTo(x, y);
      }
      ctx.stroke();
    });

    // Draw glowing landmark dots at key points
    ctx.fillStyle = "#00f0ff";
    [1, 33, 263, 61, 291, 10, 152].forEach((idx) => {
      const pt = landmarks[idx];
      if (!pt) return;
      ctx.beginPath();
      ctx.arc(pt.x * w, pt.y * h, 2.5, 0, Math.PI * 2);
      ctx.fill();
    });

    // Draw Target Reticle over Nose Tip (pt 1)
    const noseTip = landmarks[1];
    if (noseTip) {
      const nx = noseTip.x * w;
      const ny = noseTip.y * h;
      ctx.strokeStyle = "rgba(255, 170, 0, 0.9)";
      ctx.lineWidth = 1.2;
      ctx.beginPath();
      ctx.arc(nx, ny, 12, 0, Math.PI * 2);
      ctx.moveTo(nx - 16, ny);
      ctx.lineTo(nx + 16, ny);
      ctx.moveTo(nx, ny - 16);
      ctx.lineTo(nx, ny + 16);
      ctx.stroke();
    }

    ctx.restore();
  }
}

export interface BiometricSuitFit {
  detected: boolean;
  helmetX: number; // 0..100 (%)
  helmetY: number; // 0..100 (%)
  helmetScale: number; // multiplier
  chestX: number; // 0..100 (%)
  chestY: number; // 0..100 (%)
  chestScale: number; // multiplier
  roll: number; // degrees
}

export function calculateBiometricSuitFit(
  landmarks: NormalizedLandmark[]
): BiometricSuitFit {
  if (!landmarks || landmarks.length < 468) {
    return {
      detected: false,
      helmetX: 50,
      helmetY: 36,
      helmetScale: 1.15,
      chestX: 50,
      chestY: 72,
      chestScale: 1.25,
      roll: 0,
    };
  }

  const nose = landmarks[1] || landmarks[4];
  const forehead = landmarks[10];
  const chin = landmarks[152];
  const leftEye = landmarks[33];
  const rightEye = landmarks[263];

  const eyeCenterX = (leftEye.x + rightEye.x) / 2;
  const eyeCenterY = (leftEye.y + rightEye.y) / 2;
  const eyeDist = Math.hypot(rightEye.x - leftEye.x, rightEye.y - leftEye.y);

  // Mirrored video (scaleX(-1)): x coordinate on screen is (1 - x)
  const mirroredX = (1 - eyeCenterX) * 100;
  const mirroredNoseX = (1 - nose.x) * 100;

  // Normalized base scale factor
  const baseScale = Math.max(0.75, Math.min(1.85, eyeDist / 0.165));

  // The helmet center should align with the bridge of nose / glabella (landmark 168)
  const glabella = landmarks[168] || nose;
  const helmetY = glabella.y * 100;

  // Face height between forehead and chin
  const faceHeight = Math.max(0.18, chin.y - forehead.y);

  // The Arc Reactor / Chest plate sits below the chin and neck
  const chestY = (chin.y + faceHeight * 0.75) * 100;

  // Head tilt / roll angle in degrees
  const roll = -Math.atan2(rightEye.y - leftEye.y, rightEye.x - leftEye.x) * (180 / Math.PI);

  return {
    detected: true,
    helmetX: Math.max(10, Math.min(90, mirroredX)),
    helmetY: Math.max(15, Math.min(65, helmetY)),
    helmetScale: baseScale * 1.15,
    chestX: Math.max(10, Math.min(90, mirroredNoseX)),
    chestY: Math.max(48, Math.min(95, chestY)),
    chestScale: baseScale * 1.28,
    roll: Math.max(-30, Math.min(30, roll)),
  };
}

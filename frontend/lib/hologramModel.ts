import * as THREE from "three";
import { USER_FACE_POINTS } from "./userFaceData";
import { STARLIGHT_FACE_POINTS } from "./starlightFaceData";

export type HologramModelType =
  | "arc_reactor"
  | "user_face"
  | "humanoid"
  | "ironman"
  | "car"
  | "spaceship"
  | "mech"
  | "drone"
  | "jet"
  | "satellite"
  | "sword"
  | "tower"
  | "mobius_strip"
  | "starlight_face"
  | "earth_globe";

export interface HologramPartInfo {
  id: string;
  name: string;
  category: "armor" | "vehicle" | "mech" | "hud" | "weapon" | "structure" | "avatar";
  isVisible: boolean;
}

export interface DisintegrationParticle {
  mesh: THREE.Points;
  velocities: THREE.Vector3[];
  life: number;
  maxLife: number;
}

export interface CarCustomizationOptions {
  singleSeater?: boolean;
  silencers?: "single" | "dual" | "quad" | "triple";
  scale?: number;
  widebody?: boolean;
}

export interface HologramModelApi {
  group: THREE.Group;
  update(delta: number, time: number): void;
  getParts(): HologramPartInfo[];
  getCurrentModelType(): HologramModelType;
  loadModel(modelType: HologramModelType): HologramPartInfo[];
  selectPart(id: string | null): HologramPartInfo | null;
  getSelectedPart(): HologramPartInfo | null;
  removePart(id: string): HologramPartInfo | null;
  removeSelectedPart(): HologramPartInfo | null;
  removePartByName(query: string): HologramPartInfo | null;
  restorePart(id: string): HologramPartInfo | null;
  resetAllParts(): void;
  explodeParts(factor: number): void;
  toggleExplode(): boolean;
  isExploded(): boolean;
  checkIntersection(raycaster: THREE.Raycaster): string | null;
  setThemeColor(colorHex: number): void;
  updateLiveFaceLandmarks(landmarks: any[]): void;
  setSpeaking(speaking: boolean, audioLevel?: number): void;
  customizeCar(options: CarCustomizationOptions): { success: boolean; message: string; config: CarCustomizationOptions };
  getCarConfig(): CarCustomizationOptions;
  dispose(): void;
}

// Sci-Fi Palette
export const COLOR_NEON_GREEN = 0x00ff66;
export const COLOR_CYAN = 0x00f0ff;
export const COLOR_AMBER = 0xffaa00;
export const COLOR_RED_HAZARD = 0xff3344;
export const COLOR_PURPLE = 0xb537f2;
export const COLOR_HOT_WHITE = 0xffffff;
export const COLOR_GOLD = 0xf2b705;
export const COLOR_DARK_METAL = 0x1f2329;
export const COLOR_CHROME = 0xd8e4ec;

export function createHologramModel(scene: THREE.Scene, camera: THREE.Camera): HologramModelApi {
  const rootGroup = new THREE.Group();
  rootGroup.name = "HologramModelRoot";

  let currentColor = COLOR_CYAN;
  let currentModelType: HologramModelType = "ironman";
  let selectedPartId: string | null = null;

  const carCustomOptions: CarCustomizationOptions = {
    singleSeater: false,
    silencers: "dual",
    scale: 1.0,
    widebody: false,
  };

  // Active disintegration particles
  const activeParticles: DisintegrationParticle[] = [];

  // Active model holder
  const modelHolder = new THREE.Group();
  modelHolder.name = "ActiveModelHolder";
  rootGroup.add(modelHolder);

  // Dynamic animation hooks (e.g. spinning drone rotors, radar dishes)
  const animCallbacks: Array<(delta: number, time: number) => void> = [];

  // ——— REALISTIC PHYSICAL MATERIAL CREATOR ———
  function makeSolidMesh(
    geometry: THREE.BufferGeometry,
    color: number,
    options?: {
      metalness?: number;
      roughness?: number;
      emissive?: number;
      emissiveIntensity?: number;
      opacity?: number;
      wireColor?: number;
      showWires?: boolean;
      isAccent?: boolean;
    }
  ): THREE.Group {
    const group = new THREE.Group();
    geometry.computeVertexNormals();

    const opacity = options?.opacity ?? 1.0;
    const isTranslucent = opacity < 0.98;

    const mat = new THREE.MeshStandardMaterial({
      color,
      metalness: options?.metalness ?? 0.85,
      roughness: options?.roughness ?? 0.22,
      emissive: options?.emissive ?? 0x000000,
      emissiveIntensity: options?.emissiveIntensity ?? 0.0,
      transparent: isTranslucent,
      opacity,
      side: THREE.DoubleSide,
      depthWrite: true,
    });

    const mesh = new THREE.Mesh(geometry, mat);
    mesh.castShadow = true;
    mesh.receiveShadow = true;
    if (options?.isAccent) {
      mesh.userData.isAccent = true;
    }
    group.add(mesh);

    // High-tech subtle edge accent lines for that CAD / cinematic armor definition
    if (options?.showWires !== false) {
      const edges = new THREE.EdgesGeometry(geometry, 28);
      const wireMat = new THREE.LineBasicMaterial({
        color: options?.wireColor ?? color,
        transparent: true,
        opacity: 0.5,
        blending: THREE.AdditiveBlending,
      });
      const wire = new THREE.LineSegments(edges, wireMat);
      if (options?.isAccent) {
        wire.userData.isAccent = true;
      }
      group.add(wire);
    }

    return group;
  }

  function makeGlowingMesh(
    geometry: THREE.BufferGeometry,
    color: number,
    intensity = 0.6
  ): THREE.Group {
    geometry.computeVertexNormals();
    const group = new THREE.Group();
    const safeIntensity = Math.min(0.85, Math.max(0.2, intensity * 0.25));
    const mat = new THREE.MeshStandardMaterial({
      color,
      emissive: color,
      emissiveIntensity: safeIntensity,
      roughness: 0.2,
      metalness: 0.85,
      side: THREE.DoubleSide,
    });
    const mesh = new THREE.Mesh(geometry, mat);
    mesh.userData.isAccent = true;
    group.add(mesh);
    return group;
  }

  // High-fidelity CAD Blueprint translucent mesh with sharp contour edges & fine wireframe grid
  function makeBlueprintMesh(
    geometry: THREE.BufferGeometry,
    fillColor = 0x02162b,
    wireColor = 0x00f0ff,
    options?: {
      opacity?: number;
      metalness?: number;
      roughness?: number;
      edgeThreshold?: number;
      showFineWire?: boolean;
      isAccent?: boolean;
    }
  ): THREE.Group {
    const group = new THREE.Group();
    geometry.computeVertexNormals();

    const opacity = options?.opacity ?? 0.22;
    const mat = new THREE.MeshStandardMaterial({
      color: fillColor,
      metalness: options?.metalness ?? 0.94,
      roughness: options?.roughness ?? 0.06,
      transparent: true,
      opacity,
      side: THREE.DoubleSide,
      depthWrite: false,
    });

    const mesh = new THREE.Mesh(geometry, mat);
    if (options?.isAccent) mesh.userData.isAccent = true;
    group.add(mesh);

    // Sharp contour outline edges
    const edges = new THREE.EdgesGeometry(geometry, options?.edgeThreshold ?? 20);
    const edgeMat = new THREE.LineBasicMaterial({
      color: wireColor,
      transparent: true,
      opacity: 0.85,
      blending: THREE.AdditiveBlending,
    });
    const edgeLines = new THREE.LineSegments(edges, edgeMat);
    if (options?.isAccent) edgeLines.userData.isAccent = true;
    group.add(edgeLines);

    // Fine mathematical CAD wireframe lattice
    if (options?.showFineWire !== false) {
      const fineWireMat = new THREE.MeshBasicMaterial({
        color: wireColor,
        wireframe: true,
        transparent: true,
        opacity: 0.16,
        blending: THREE.AdditiveBlending,
      });
      const fineWire = new THREE.Mesh(geometry, fineWireMat);
      if (options?.isAccent) fineWire.userData.isAccent = true;
      group.add(fineWire);
    }

    return group;
  }

  // Registry of modular parts for the current active model
  const partsMap = new Map<
    string,
    {
      info: HologramPartInfo;
      group: THREE.Group;
      baseColor: number;
      center: THREE.Vector3;
      basePos?: THREE.Vector3;
      explodeDir?: THREE.Vector3;
    }
  >();

  // Exploded CAD Disassembly Animation State
  let explodeFactor = 0;
  let targetExplodeFactor = 0;

  // =========================================================================
  // PERSISTENT 3D CYBER GRID (Floor & Back Wall)
  // =========================================================================
  const gridGroup = new THREE.Group();
  gridGroup.name = "CyberGrid";

  const floorGrid = new THREE.GridHelper(18, 28, COLOR_CYAN, 0x07222c);
  floorGrid.position.y = 0;
  (floorGrid.material as THREE.Material).transparent = true;
  (floorGrid.material as THREE.Material).opacity = 0.6;
  (floorGrid.material as THREE.Material).blending = THREE.AdditiveBlending;
  gridGroup.add(floorGrid);

  const backGrid = new THREE.GridHelper(18, 28, COLOR_CYAN, 0x051b23);
  backGrid.rotation.x = Math.PI / 2;
  backGrid.position.set(0, 4, -4.5);
  (backGrid.material as THREE.Material).transparent = true;
  (backGrid.material as THREE.Material).opacity = 0.35;
  (backGrid.material as THREE.Material).blending = THREE.AdditiveBlending;
  gridGroup.add(backGrid);

  // Concentric Stage Pedestal Projection Rings
  const ringGeom = new THREE.RingGeometry(2.1, 2.16, 64);
  const ringMat = new THREE.MeshBasicMaterial({
    color: COLOR_CYAN,
    side: THREE.DoubleSide,
    transparent: true,
    opacity: 0.65,
    blending: THREE.AdditiveBlending,
  });
  const targetRing = new THREE.Mesh(ringGeom, ringMat);
  targetRing.rotation.x = -Math.PI / 2;
  targetRing.position.y = 0.02;
  gridGroup.add(targetRing);

  const innerRing = new THREE.Mesh(
    new THREE.RingGeometry(0.8, 0.83, 48),
    new THREE.MeshBasicMaterial({
      color: COLOR_CYAN,
      side: THREE.DoubleSide,
      transparent: true,
      opacity: 0.45,
      blending: THREE.AdditiveBlending,
    })
  );
  innerRing.rotation.x = -Math.PI / 2;
  innerRing.position.y = 0.02;
  gridGroup.add(innerRing);

  rootGroup.add(gridGroup);

  // =========================================================================
  // DISINTEGRATION PARTICLES SPAWNER (Upward Holographic Sparks)
  // =========================================================================
  function spawnDisintegration(position: THREE.Vector3, color: number) {
    const count = 100;
    const pts: THREE.Vector3[] = [];
    const velocities: THREE.Vector3[] = [];

    for (let i = 0; i < count; i++) {
      pts.push(
        new THREE.Vector3(
          position.x + (Math.random() - 0.5) * 0.8,
          position.y + (Math.random() - 0.5) * 0.8,
          position.z + (Math.random() - 0.5) * 0.8
        )
      );
      velocities.push(
        new THREE.Vector3(
          (Math.random() - 0.5) * 2.2,
          Math.random() * 2.8 + 1.2,
          (Math.random() - 0.5) * 2.2
        )
      );
    }

    const geom = new THREE.BufferGeometry().setFromPoints(pts);
    const mat = new THREE.PointsMaterial({
      color,
      size: 0.08,
      transparent: true,
      opacity: 1.0,
      blending: THREE.AdditiveBlending,
    });
    const pointsMesh = new THREE.Points(geom, mat);
    scene.add(pointsMesh);

    activeParticles.push({
      mesh: pointsMesh,
      velocities,
      life: 0,
      maxLife: 0.85,
    });
  }

  // =========================================================================
  // 1. HIGH-DETAIL IRON MAN MARK 85/42 SUIT
  // =========================================================================
  function buildIronManModel() {
    const suitCrimson = currentColor === COLOR_CYAN ? 0xaa1122 : currentColor;
    const suitGold = COLOR_GOLD;

    // A. Helmet & Glowing Visor
    const helmet = new THREE.Group();
    helmet.name = "part_helmet";

    // Helmet dome (Crimson)
    const dome = makeSolidMesh(
      new THREE.SphereGeometry(0.38, 20, 16, 0, Math.PI * 2, 0, Math.PI * 0.72),
      suitCrimson,
      { metalness: 0.9, roughness: 0.18 }
    );
    helmet.add(dome);

    // Beveled Faceplate (Gold)
    const faceplate = makeSolidMesh(
      new THREE.CylinderGeometry(0.32, 0.26, 0.44, 12),
      suitGold,
      { metalness: 0.92, roughness: 0.16, isAccent: true }
    );
    faceplate.position.set(0, -0.14, 0.07);
    helmet.add(faceplate);

    // Glowing Eyes Slits (Cyan Emissive)
    const eyeL = makeGlowingMesh(new THREE.BoxGeometry(0.1, 0.024, 0.06), COLOR_CYAN, 3.5);
    eyeL.position.set(-0.11, -0.06, 0.28);
    eyeL.rotation.z = -0.1;
    helmet.add(eyeL);

    const eyeR = makeGlowingMesh(new THREE.BoxGeometry(0.1, 0.024, 0.06), COLOR_CYAN, 3.5);
    eyeR.position.set(0.11, -0.06, 0.28);
    eyeR.rotation.z = 0.1;
    helmet.add(eyeR);

    // Jawline Guard (Crimson)
    const jaw = makeSolidMesh(
      new THREE.BoxGeometry(0.32, 0.12, 0.28),
      suitCrimson,
      { metalness: 0.88, roughness: 0.2 }
    );
    jaw.position.set(0, -0.32, 0.04);
    helmet.add(jaw);

    helmet.position.set(0, 3.45, 0);
    modelHolder.add(helmet);
    partsMap.set("helmet", {
      info: { id: "helmet", name: "Cyber Helmet & Visor", category: "armor", isVisible: true },
      group: helmet,
      baseColor: suitCrimson,
      center: new THREE.Vector3(0, 3.45, 0),
    });

    // B. Chestplate & Unibeam Arc Reactor
    const chest = new THREE.Group();
    chest.name = "part_chest";

    // Pectoral Armor (Crimson)
    const chestPlate = makeSolidMesh(
      new THREE.CylinderGeometry(0.68, 0.48, 0.76, 8),
      suitCrimson,
      { metalness: 0.88, roughness: 0.2 }
    );
    chestPlate.position.set(0, 0.26, 0);
    chest.add(chestPlate);

    // Collar Pauldron Flaps (Gold)
    const collarL = makeSolidMesh(
      new THREE.BoxGeometry(0.24, 0.1, 0.4),
      suitGold,
      { metalness: 0.9, roughness: 0.16, isAccent: true }
    );
    collarL.position.set(-0.38, 0.58, 0.05);
    collarL.rotation.z = -0.2;
    chest.add(collarL);

    const collarR = makeSolidMesh(
      new THREE.BoxGeometry(0.24, 0.1, 0.4),
      suitGold,
      { metalness: 0.9, roughness: 0.16, isAccent: true }
    );
    collarR.position.set(0.38, 0.58, 0.05);
    collarR.rotation.z = 0.2;
    chest.add(collarR);

    // Unibeam Arc Reactor (Triangular / Circular with intense glow)
    const reactorHousing = makeSolidMesh(
      new THREE.CylinderGeometry(0.18, 0.18, 0.08, 16),
      suitGold,
      { metalness: 0.95, roughness: 0.15, isAccent: true }
    );
    reactorHousing.rotation.x = Math.PI / 2;
    reactorHousing.position.set(0, 0.3, 0.42);
    chest.add(reactorHousing);

    const reactorCore = makeGlowingMesh(
      new THREE.CylinderGeometry(0.12, 0.12, 0.09, 16),
      COLOR_CYAN,
      4.0
    );
    reactorCore.rotation.x = Math.PI / 2;
    reactorCore.position.set(0, 0.3, 0.44);
    chest.add(reactorCore);

    // Segmented Abdominal Armor (Gold & Crimson)
    const abs = makeSolidMesh(
      new THREE.CylinderGeometry(0.48, 0.42, 0.6, 8),
      suitGold,
      { metalness: 0.9, roughness: 0.2, isAccent: true }
    );
    abs.position.set(0, -0.4, 0);
    chest.add(abs);

    chest.position.set(0, 2.35, 0);
    modelHolder.add(chest);
    partsMap.set("chest", {
      info: { id: "chest", name: "Arc Reactor Chestplate", category: "armor", isVisible: true },
      group: chest,
      baseColor: suitCrimson,
      center: new THREE.Vector3(0, 2.35, 0),
    });

    // C. Left Arm & Repulsor Palm
    const armL = new THREE.Group();
    armL.name = "part_arm_left";

    // Shoulder Pauldron (Gold & Crimson)
    const shoulderL = makeSolidMesh(
      new THREE.SphereGeometry(0.28, 12, 10),
      suitCrimson,
      { metalness: 0.9, roughness: 0.2 }
    );
    shoulderL.position.set(-0.85, 0.08, 0);
    armL.add(shoulderL);

    const bicepL = makeSolidMesh(
      new THREE.CylinderGeometry(0.16, 0.13, 0.62, 10),
      suitGold,
      { metalness: 0.9, roughness: 0.18, isAccent: true }
    );
    bicepL.rotation.z = Math.PI / 2;
    bicepL.position.set(-1.26, 0, 0);
    armL.add(bicepL);

    const forearmL = makeSolidMesh(
      new THREE.BoxGeometry(0.66, 0.24, 0.24),
      suitCrimson,
      { metalness: 0.88, roughness: 0.22 }
    );
    forearmL.position.set(-1.88, 0, 0);
    armL.add(forearmL);

    const palmL = makeGlowingMesh(new THREE.BoxGeometry(0.22, 0.18, 0.18), COLOR_CYAN, 2.5);
    palmL.position.set(-2.34, 0, 0);
    armL.add(palmL);

    armL.position.set(0, 2.5, 0);
    modelHolder.add(armL);
    partsMap.set("arm_left", {
      info: { id: "arm_left", name: "Left Arm & Repulsor", category: "armor", isVisible: true },
      group: armL,
      baseColor: suitCrimson,
      center: new THREE.Vector3(-1.6, 2.5, 0),
    });

    // D. Right Arm & Repulsor Palm
    const armR = new THREE.Group();
    armR.name = "part_arm_right";

    const shoulderR = makeSolidMesh(
      new THREE.SphereGeometry(0.28, 12, 10),
      suitCrimson,
      { metalness: 0.9, roughness: 0.2 }
    );
    shoulderR.position.set(0.85, 0.08, 0);
    armR.add(shoulderR);

    const bicepR = makeSolidMesh(
      new THREE.CylinderGeometry(0.16, 0.13, 0.62, 10),
      suitGold,
      { metalness: 0.9, roughness: 0.18, isAccent: true }
    );
    bicepR.rotation.z = Math.PI / 2;
    bicepR.position.set(1.26, 0, 0);
    armR.add(bicepR);

    const forearmR = makeSolidMesh(
      new THREE.BoxGeometry(0.66, 0.24, 0.24),
      suitCrimson,
      { metalness: 0.88, roughness: 0.22 }
    );
    forearmR.position.set(1.88, 0, 0);
    armR.add(forearmR);

    const palmR = makeGlowingMesh(new THREE.BoxGeometry(0.22, 0.18, 0.18), COLOR_CYAN, 2.5);
    palmR.position.set(2.34, 0, 0);
    armR.add(palmR);

    armR.position.set(0, 2.5, 0);
    modelHolder.add(armR);
    partsMap.set("arm_right", {
      info: { id: "arm_right", name: "Right Arm & Repulsor", category: "armor", isVisible: true },
      group: armR,
      baseColor: suitCrimson,
      center: new THREE.Vector3(1.6, 2.5, 0),
    });

    // E. Left Leg & Thruster Boot
    const legL = new THREE.Group();
    legL.name = "part_leg_left";

    const thighL = makeSolidMesh(
      new THREE.CylinderGeometry(0.22, 0.17, 0.9, 10),
      suitGold,
      { metalness: 0.9, roughness: 0.18, isAccent: true }
    );
    thighL.position.set(-0.35, 0.95, 0);
    legL.add(thighL);

    const kneeL = makeSolidMesh(
      new THREE.BoxGeometry(0.24, 0.2, 0.26),
      suitCrimson,
      { metalness: 0.9, roughness: 0.2 }
    );
    kneeL.position.set(-0.35, 0.46, 0.08);
    legL.add(kneeL);

    const shinL = makeSolidMesh(
      new THREE.CylinderGeometry(0.18, 0.14, 0.85, 10),
      suitCrimson,
      { metalness: 0.88, roughness: 0.2 }
    );
    shinL.position.set(-0.35, -0.05, 0);
    legL.add(shinL);

    const bootL = makeSolidMesh(
      new THREE.BoxGeometry(0.24, 0.16, 0.44),
      suitGold,
      { metalness: 0.92, roughness: 0.18, isAccent: true }
    );
    bootL.position.set(-0.35, -0.52, 0.08);
    legL.add(bootL);

    const soleL = makeGlowingMesh(new THREE.BoxGeometry(0.2, 0.04, 0.36), COLOR_CYAN, 2.2);
    soleL.position.set(-0.35, -0.61, 0.08);
    legL.add(soleL);

    legL.position.set(0, 0.65, 0);
    modelHolder.add(legL);
    partsMap.set("leg_left", {
      info: { id: "leg_left", name: "Left Armored Leg", category: "armor", isVisible: true },
      group: legL,
      baseColor: suitCrimson,
      center: new THREE.Vector3(-0.35, 0.65, 0),
    });

    // F. Right Leg & Thruster Boot
    const legR = new THREE.Group();
    legR.name = "part_leg_right";

    const thighR = makeSolidMesh(
      new THREE.CylinderGeometry(0.22, 0.17, 0.9, 10),
      suitGold,
      { metalness: 0.9, roughness: 0.18, isAccent: true }
    );
    thighR.position.set(0.35, 0.95, 0);
    legR.add(thighR);

    const kneeR = makeSolidMesh(
      new THREE.BoxGeometry(0.24, 0.2, 0.26),
      suitCrimson,
      { metalness: 0.9, roughness: 0.2 }
    );
    kneeR.position.set(0.35, 0.46, 0.08);
    legR.add(kneeR);

    const shinR = makeSolidMesh(
      new THREE.CylinderGeometry(0.18, 0.14, 0.85, 10),
      suitCrimson,
      { metalness: 0.88, roughness: 0.2 }
    );
    shinR.position.set(0.35, -0.05, 0);
    legR.add(shinR);

    const bootR = makeSolidMesh(
      new THREE.BoxGeometry(0.24, 0.16, 0.44),
      suitGold,
      { metalness: 0.92, roughness: 0.18, isAccent: true }
    );
    bootR.position.set(0.35, -0.52, 0.08);
    legR.add(bootR);

    const soleR = makeGlowingMesh(new THREE.BoxGeometry(0.2, 0.04, 0.36), COLOR_CYAN, 2.2);
    soleR.position.set(0.35, -0.61, 0.08);
    legR.add(soleR);

    legR.position.set(0, 0.65, 0);
    modelHolder.add(legR);
    partsMap.set("leg_right", {
      info: { id: "leg_right", name: "Right Armored Leg", category: "armor", isVisible: true },
      group: legR,
      baseColor: suitCrimson,
      center: new THREE.Vector3(0.35, 0.65, 0),
    });

    // G. Dual Flight Thruster Pods (Back Flaps)
    const pods = new THREE.Group();
    pods.name = "part_thrusters";

    const podL = makeSolidMesh(
      new THREE.CylinderGeometry(0.12, 0.15, 0.8, 10),
      suitGold,
      { metalness: 0.9, roughness: 0.18, isAccent: true }
    );
    podL.position.set(-0.38, 0, -0.42);
    pods.add(podL);

    const thrusterGlowL = makeGlowingMesh(
      new THREE.CylinderGeometry(0.1, 0.08, 0.12, 10),
      COLOR_CYAN,
      3.5
    );
    thrusterGlowL.position.set(-0.38, -0.44, -0.42);
    pods.add(thrusterGlowL);

    const podR = makeSolidMesh(
      new THREE.CylinderGeometry(0.12, 0.15, 0.8, 10),
      suitGold,
      { metalness: 0.9, roughness: 0.18, isAccent: true }
    );
    podR.position.set(0.38, 0, -0.42);
    pods.add(podR);

    const thrusterGlowR = makeGlowingMesh(
      new THREE.CylinderGeometry(0.1, 0.08, 0.12, 10),
      COLOR_CYAN,
      3.5
    );
    thrusterGlowR.position.set(0.38, -0.44, -0.42);
    pods.add(thrusterGlowR);

    pods.position.set(0, 2.5, 0);
    modelHolder.add(pods);
    partsMap.set("thrusters", {
      info: { id: "thrusters", name: "Dual Flight Thruster Pods", category: "armor", isVisible: true },
      group: pods,
      baseColor: suitGold,
      center: new THREE.Vector3(0, 2.5, -0.42),
    });
  }

  // =========================================================================
  // 2. HIGH-DETAIL CAD BLUEPRINT X-RAY SPORTS CAR (HOLOGRAPHIC ENGINEERING SPEC)
  // =========================================================================
  function buildSportsCarModel() {
    const carColor = currentColor;

    // ——— A. BLUEPRINT TECHNICAL COORDINATE GROUND & 2D DRAFTING SCHEMATICS ———
    // (Added to modelHolder as static scenery — NOT registered in partsMap so clicking ground never selects it!)
    const gridScenery = new THREE.Group();
    gridScenery.name = "car_blueprint_scenery";

    // Primary CAD coordinate grid plane
    const gridHelper = new THREE.GridHelper(12, 24, 0x00f0ff, 0x002244);
    gridHelper.position.y = 0.02;
    gridScenery.add(gridHelper);

    // Fine subdivision millimeter grid plane
    const fineGrid = new THREE.GridHelper(12, 96, 0x004466, 0x00152b);
    fineGrid.position.y = 0.015;
    gridScenery.add(fineGrid);

    // Inner concentric radar circle
    const innerRingGeo = new THREE.RingGeometry(2.4, 2.44, 64);
    const ringMat = new THREE.MeshBasicMaterial({
      color: 0x00f0ff,
      side: THREE.DoubleSide,
      transparent: true,
      opacity: 0.55,
    });
    const innerRing = new THREE.Mesh(innerRingGeo, ringMat);
    innerRing.rotation.x = Math.PI / 2;
    innerRing.position.y = 0.03;
    gridScenery.add(innerRing);

    // Outer concentric radar circle
    const outerRingGeo = new THREE.RingGeometry(4.8, 4.84, 64);
    const outerRing = new THREE.Mesh(outerRingGeo, ringMat);
    outerRing.rotation.x = Math.PI / 2;
    outerRing.position.y = 0.03;
    gridScenery.add(outerRing);

    // Radial degree axis ticks (0, 45, 90, 135, 180, 225, 270, 315 deg)
    for (let deg = 0; deg < 360; deg += 45) {
      const rad = (deg * Math.PI) / 180;
      const pts = [
        new THREE.Vector3(Math.cos(rad) * 2.3, 0.03, Math.sin(rad) * 2.3),
        new THREE.Vector3(Math.cos(rad) * 4.9, 0.03, Math.sin(rad) * 4.9),
      ];
      const tickGeo = new THREE.BufferGeometry().setFromPoints(pts);
      const tickLine = new THREE.Line(
        tickGeo,
        new THREE.LineBasicMaterial({ color: 0x005577, transparent: true, opacity: 0.4 })
      );
      gridScenery.add(tickLine);
    }

    // Floor CAD Dimension reference lines with tick arrows (Length, Width, Wheelbase)
    function makeDimensionLine(p1: THREE.Vector3, p2: THREE.Vector3) {
      const lineGeo = new THREE.BufferGeometry().setFromPoints([p1, p2]);
      const line = new THREE.Line(
        lineGeo,
        new THREE.LineBasicMaterial({ color: 0x00f0ff, transparent: true, opacity: 0.75 })
      );
      gridScenery.add(line);

      // End tick marks
      const v = new THREE.Vector3().subVectors(p2, p1).normalize();
      const perp = new THREE.Vector3(-v.z, 0, v.x).multiplyScalar(0.12);
      const tick1 = new THREE.Line(
        new THREE.BufferGeometry().setFromPoints([p1.clone().add(perp), p1.clone().sub(perp)]),
        new THREE.LineBasicMaterial({ color: 0x00f0ff })
      );
      const tick2 = new THREE.Line(
        new THREE.BufferGeometry().setFromPoints([p2.clone().add(perp), p2.clone().sub(perp)]),
        new THREE.LineBasicMaterial({ color: 0x00f0ff })
      );
      gridScenery.add(tick1);
      gridScenery.add(tick2);
    }

    // Length dimension (Z-axis): 4,680 mm
    makeDimensionLine(new THREE.Vector3(-2.15, 0.03, -2.45), new THREE.Vector3(-2.15, 0.03, 2.55));
    // Width dimension (X-axis): 1,980 mm
    makeDimensionLine(new THREE.Vector3(-1.15, 0.03, 3.1), new THREE.Vector3(1.15, 0.03, 3.1));
    // Wheelbase dimension: 2,750 mm
    makeDimensionLine(new THREE.Vector3(2.15, 0.03, -1.45), new THREE.Vector3(2.15, 0.03, 1.45));

    // Corner drafting brackets
    [
      [-3.4, -3.4],
      [3.4, -3.4],
      [-3.4, 3.4],
      [3.4, 3.4],
    ].forEach(([cx, cz]) => {
      const sx = cx > 0 ? -1 : 1;
      const sz = cz > 0 ? -1 : 1;
      const bracketPts = [
        new THREE.Vector3(cx + sx * 0.45, 0.03, cz),
        new THREE.Vector3(cx, 0.03, cz),
        new THREE.Vector3(cx, 0.03, cz + sz * 0.45),
      ];
      const bracket = new THREE.Line(
        new THREE.BufferGeometry().setFromPoints(bracketPts),
        new THREE.LineBasicMaterial({ color: 0x00f0ff, transparent: true, opacity: 0.6 })
      );
      gridScenery.add(bracket);
    });

    // Technical Blueprint Engineering Title Block Plate on floor
    const titlePlate = new THREE.Mesh(
      new THREE.PlaneGeometry(2.4, 0.95),
      new THREE.MeshBasicMaterial({ color: 0x001428, transparent: true, opacity: 0.7, side: THREE.DoubleSide })
    );
    titlePlate.rotation.x = -Math.PI / 2;
    titlePlate.position.set(-2.0, 0.03, -2.55);
    const titleBorder = new THREE.LineSegments(
      new THREE.EdgesGeometry(new THREE.PlaneGeometry(2.4, 0.95)),
      new THREE.LineBasicMaterial({ color: 0x00f0ff })
    );
    titlePlate.add(titleBorder);
    gridScenery.add(titlePlate);

    // Schematics projected on floor (Camber angle diagram & dyno curve)
    const camberRing = new THREE.Mesh(
      new THREE.RingGeometry(0.35, 0.38, 32),
      new THREE.MeshBasicMaterial({ color: 0x00f0ff, side: THREE.DoubleSide, transparent: true, opacity: 0.5 })
    );
    camberRing.rotation.x = -Math.PI / 2;
    camberRing.position.set(-2.0, 0.03, 1.45);
    gridScenery.add(camberRing);

    modelHolder.add(gridScenery);

    // ——— B. TRANSLUCENT X-RAY AERODYNAMIC MONOCOQUE BODY & CARBON SPLITTER ———
    const chassis = new THREE.Group();
    chassis.name = "part_car_chassis";

    // 1. Lower Fuselage Aerodynamic Body Tub
    const bodyTub = makeBlueprintMesh(
      new THREE.BoxGeometry(1.92, 0.36, 4.35),
      0x02162b,
      0x00f0ff,
      { opacity: 0.22, metalness: 0.95, roughness: 0.08 }
    );
    bodyTub.position.set(0, 0.44, 0.05);
    chassis.add(bodyTub);

    // 2. Sculpted Front Nose Wedge & Radiator Air Duct
    const nose = makeBlueprintMesh(
      new THREE.CylinderGeometry(0.72, 1.22, 1.25, 4),
      0x02162b,
      0x00f0ff,
      { opacity: 0.24, metalness: 0.95 }
    );
    nose.rotation.y = Math.PI / 4;
    nose.position.set(0, 0.42, 2.45);
    chassis.add(nose);

    // 3. Raked Aerodynamic Front Hood (Bonnet)
    const hood = makeBlueprintMesh(
      new THREE.BoxGeometry(1.68, 0.06, 1.48),
      0x02162b,
      0x00f0ff,
      { opacity: 0.22, metalness: 0.95 }
    );
    hood.rotation.x = -0.09;
    hood.position.set(0, 0.54, 1.45);
    chassis.add(hood);

    // Dual Hood Heat Extractor Vents (Air exhaust ducts)
    [-0.46, 0.46].forEach((xVal) => {
      const hoodVent = makeSolidMesh(
        new THREE.BoxGeometry(0.32, 0.04, 0.44),
        0x0a1e30,
        { wireColor: 0x00f0ff, metalness: 0.92, roughness: 0.15 }
      );
      hoodVent.rotation.x = -0.09;
      hoodVent.position.set(xVal, 0.57, 1.38);
      chassis.add(hoodVent);
    });

    // 4. Muscular Front Blister Wheel Arches (Fenders)
    [-0.96, 0.96].forEach((xVal, idx) => {
      const arch = makeBlueprintMesh(
        new THREE.CylinderGeometry(0.56, 0.56, 0.36, 16, 1, false, 0, Math.PI),
        0x02162b,
        0x00f0ff,
        { opacity: 0.25 }
      );
      arch.rotation.z = Math.PI / 2;
      if (idx === 1) arch.rotation.y = Math.PI;
      arch.position.set(xVal, 0.48, 1.45);
      chassis.add(arch);
    });

    // 5. Muscular Rear Widebody Wheel Haunches (Aggressive Track Stance)
    [-0.98, 0.98].forEach((xVal, idx) => {
      const rearArch = makeBlueprintMesh(
        new THREE.CylinderGeometry(0.62, 0.62, 0.42, 16, 1, false, 0, Math.PI),
        0x02162b,
        0x00f0ff,
        { opacity: 0.25 }
      );
      rearArch.rotation.z = Math.PI / 2;
      if (idx === 1) rearArch.rotation.y = Math.PI;
      rearArch.position.set(xVal, 0.50, -1.45);
      chassis.add(rearArch);
    });

    // 6. Sculpted Side Rocker Panels & NACA Intercooler Air Intake Scoops
    [-0.97, 0.97].forEach((xVal) => {
      const sill = makeBlueprintMesh(
        new THREE.BoxGeometry(0.20, 0.26, 1.95),
        0x02162b,
        0x00f0ff,
        { opacity: 0.22 }
      );
      sill.position.set(xVal, 0.40, 0.0);
      chassis.add(sill);

      // NACA scoop intake chamber
      const nacaDuct = makeSolidMesh(
        new THREE.BoxGeometry(0.16, 0.22, 0.55),
        0x051624,
        { wireColor: 0x00f0ff, metalness: 0.95 }
      );
      nacaDuct.position.set(xVal, 0.46, -0.65);
      chassis.add(nacaDuct);
    });

    // 7. Carbon Front Ground-Effect Splitter & Corner Canards
    const frontSplitter = makeSolidMesh(
      new THREE.BoxGeometry(2.10, 0.04, 0.68),
      COLOR_DARK_METAL,
      { metalness: 0.94, roughness: 0.12, wireColor: 0x00f0ff }
    );
    frontSplitter.position.set(0, 0.22, 2.58);
    chassis.add(frontSplitter);

    // Front corner canards
    [-1.02, 1.02].forEach((xVal, idx) => {
      const canard = makeSolidMesh(
        new THREE.BoxGeometry(0.08, 0.18, 0.28),
        COLOR_DARK_METAL,
        { metalness: 0.94, wireColor: 0x00f0ff }
      );
      canard.rotation.y = (idx === 0 ? 1 : -1) * 0.25;
      canard.position.set(xVal, 0.32, 2.62);
      chassis.add(canard);
    });

    // 8. Rear Underbody Aerodynamic Diffuser with 4 Vertical Strakes
    const rearDiffuser = makeSolidMesh(
      new THREE.BoxGeometry(1.92, 0.16, 0.85),
      COLOR_DARK_METAL,
      { metalness: 0.94, roughness: 0.12, wireColor: 0x00f0ff }
    );
    rearDiffuser.position.set(0, 0.26, -2.18);
    chassis.add(rearDiffuser);

    [-0.65, -0.22, 0.22, 0.65].forEach((strakeX) => {
      const strake = makeSolidMesh(
        new THREE.BoxGeometry(0.04, 0.18, 0.74),
        COLOR_DARK_METAL,
        { wireColor: 0x00f0ff, metalness: 0.94 }
      );
      strake.position.set(strakeX, 0.25, -2.18);
      chassis.add(strake);
    });

    // 9. Rear Engine Decklid with 6 Aerodynamic Heat Ventilation Louvers
    for (let l = 0; l < 6; l++) {
      const louver = makeSolidMesh(
        new THREE.BoxGeometry(1.22, 0.02, 0.07),
        COLOR_DARK_METAL,
        { wireColor: 0x00f0ff, metalness: 0.92 }
      );
      louver.rotation.x = 0.28;
      louver.position.set(0, 0.65 + l * 0.02, -0.72 - l * 0.13);
      chassis.add(louver);
    }

    // 10. Dual Projector Matrix LED Headlights
    const lightL = makeGlowingMesh(new THREE.BoxGeometry(0.32, 0.06, 0.15), 0x00f0ff, 0.75);
    lightL.position.set(-0.72, 0.52, 2.66);
    chassis.add(lightL);

    const lightR = makeGlowingMesh(new THREE.BoxGeometry(0.32, 0.06, 0.15), 0x00f0ff, 0.75);
    lightR.position.set(0.72, 0.52, 2.66);
    chassis.add(lightR);

    // 11. Full-Width Holographic Taillight Lightbar
    const tailBar = makeGlowingMesh(new THREE.BoxGeometry(1.74, 0.06, 0.08), COLOR_RED_HAZARD, 0.75);
    tailBar.position.set(0, 0.58, -2.25);
    chassis.add(tailBar);

    modelHolder.add(chassis);
    partsMap.set("car_chassis", {
      info: { id: "car_chassis", name: "Aerodynamic Monocoque Body & Carbon Splitter", category: "vehicle", isVisible: true },
      group: chassis,
      baseColor: carColor,
      center: new THREE.Vector3(0, 0.52, 0.1),
    });

    // ——— C. PANORAMIC BLUEPRINT TINTED GLASS CANOPY & WINDSHIELD ———
    const cockpit = new THREE.Group();
    cockpit.name = "part_car_cockpit";

    // 1. Raked Front Windshield Glass
    const windshield = makeBlueprintMesh(
      new THREE.BoxGeometry(1.52, 0.04, 1.18),
      0x02162b,
      0x00f0ff,
      { opacity: 0.18, metalness: 0.96, roughness: 0.04 }
    );
    windshield.rotation.x = -0.56;
    windshield.position.set(0, 0.88, 0.62);
    cockpit.add(windshield);

    // 2. Aerodynamic Roof Canopy Crown
    const roofPanel = makeBlueprintMesh(
      new THREE.BoxGeometry(1.38, 0.04, 1.15),
      0x02162b,
      0x00f0ff,
      { opacity: 0.18, metalness: 0.96, roughness: 0.04 }
    );
    roofPanel.position.set(0, 1.10, -0.06);
    cockpit.add(roofPanel);

    // 3. Fastback Rear Glass Hatch
    const rearGlass = makeBlueprintMesh(
      new THREE.BoxGeometry(1.30, 0.04, 1.08),
      0x02162b,
      0x00f0ff,
      { opacity: 0.18, metalness: 0.96, roughness: 0.04 }
    );
    rearGlass.rotation.x = 0.52;
    rearGlass.position.set(0, 0.90, -0.84);
    cockpit.add(rearGlass);

    // 4. Frameless Side Quarter Windows
    [-0.72, 0.72].forEach((xVal) => {
      const sideGlass = makeBlueprintMesh(
        new THREE.BoxGeometry(0.04, 0.38, 1.12),
        0x02162b,
        0x00f0ff,
        { opacity: 0.18, metalness: 0.96 }
      );
      sideGlass.position.set(xVal, 0.88, -0.06);
      cockpit.add(sideGlass);
    });

    modelHolder.add(cockpit);
    partsMap.set("car_cockpit", {
      info: { id: "car_cockpit", name: "Blueprint Tinted Glass Canopy & Windshield", category: "vehicle", isVisible: true },
      group: cockpit,
      baseColor: 0x051a2e,
      center: new THREE.Vector3(0, 1.05, 0.0),
    });

    // ——— D. INTERNAL TUBULAR SPACEFRAME ROLL CAGE ———
    const frame = new THREE.Group();
    frame.name = "part_car_frame";

    // Main B-Pillar Roll Hoop
    const rollHoopTop = makeSolidMesh(
      new THREE.CylinderGeometry(0.04, 0.04, 1.34, 12),
      COLOR_CHROME,
      { metalness: 0.95, roughness: 0.12, wireColor: 0x00f0ff }
    );
    rollHoopTop.rotation.z = Math.PI / 2;
    rollHoopTop.position.set(0, 1.05, -0.32);
    frame.add(rollHoopTop);

    [-0.64, 0.64].forEach((xVal) => {
      const rollLeg = makeSolidMesh(
        new THREE.CylinderGeometry(0.04, 0.04, 0.62, 12),
        COLOR_CHROME,
        { metalness: 0.95, roughness: 0.12, wireColor: 0x00f0ff }
      );
      rollLeg.position.set(xVal, 0.74, -0.32);
      frame.add(rollLeg);

      // A-Pillar windshield structural bar
      const aPillar = makeSolidMesh(
        new THREE.CylinderGeometry(0.035, 0.035, 1.15, 12),
        COLOR_CHROME,
        { metalness: 0.95, roughness: 0.12, wireColor: 0x00f0ff }
      );
      aPillar.rotation.x = -0.56;
      aPillar.position.set(xVal, 0.82, 0.48);
      frame.add(aPillar);
    });

    // Engine bay triangulation cross-brace (X-Brace)
    const brace1 = makeSolidMesh(
      new THREE.CylinderGeometry(0.03, 0.03, 1.55, 12),
      COLOR_CHROME,
      { metalness: 0.95, roughness: 0.12, wireColor: 0x00f0ff }
    );
    brace1.rotation.y = 0.58;
    brace1.rotation.x = Math.PI / 2;
    brace1.position.set(0, 0.76, -1.15);
    frame.add(brace1);

    const brace2 = makeSolidMesh(
      new THREE.CylinderGeometry(0.03, 0.03, 1.55, 12),
      COLOR_CHROME,
      { metalness: 0.95, roughness: 0.12, wireColor: 0x00f0ff }
    );
    brace2.rotation.y = -0.58;
    brace2.rotation.x = Math.PI / 2;
    brace2.position.set(0, 0.76, -1.15);
    frame.add(brace2);

    // Front strut tower reinforcement bar
    const strutBar = makeSolidMesh(
      new THREE.CylinderGeometry(0.035, 0.035, 1.52, 12),
      COLOR_CHROME,
      { metalness: 0.95, roughness: 0.12, wireColor: 0x00f0ff }
    );
    strutBar.rotation.z = Math.PI / 2;
    strutBar.position.set(0, 0.65, 1.45);
    frame.add(strutBar);

    modelHolder.add(frame);
    partsMap.set("car_frame", {
      info: { id: "car_frame", name: "Tubular Monocoque Spaceframe & Roll Cage", category: "structure", isVisible: true },
      group: frame,
      baseColor: COLOR_CHROME,
      center: new THREE.Vector3(0, 0.75, -0.3),
    });

    // ——— E. MID-MOUNTED TWIN-TURBO V8 POWERTRAIN & DRIVETRAIN ———
    const powertrain = new THREE.Group();
    powertrain.name = "part_car_powertrain";

    // 1. V8 Engine Cylinder Block (90-deg V-Angle)
    const engineBlock = makeSolidMesh(
      new THREE.BoxGeometry(0.72, 0.44, 0.88),
      0x1e2d3d,
      { metalness: 0.92, roughness: 0.18, wireColor: 0x00f0ff }
    );
    engineBlock.position.set(0, 0.48, -1.15);
    powertrain.add(engineBlock);

    // 2. Twin Ribbed Cylinder Head Covers (Left & Right Banks)
    [-0.32, 0.32].forEach((xVal, idx) => {
      const headCover = makeSolidMesh(
        new THREE.BoxGeometry(0.28, 0.12, 0.82),
        0x14202c,
        { metalness: 0.95, roughness: 0.15, wireColor: 0x00f0ff }
      );
      headCover.rotation.z = (idx === 0 ? 1 : -1) * 0.35;
      headCover.position.set(xVal, 0.68, -1.15);
      powertrain.add(headCover);

      // Ribbed fins on valve cover
      for (let r = -3; r <= 3; r++) {
        const fin = makeGlowingMesh(
          new THREE.BoxGeometry(0.26, 0.02, 0.04),
          0x00f0ff,
          0.65
        );
        fin.rotation.z = (idx === 0 ? 1 : -1) * 0.35;
        fin.position.set(xVal, 0.74, -1.15 + r * 0.1);
        powertrain.add(fin);
      }
    });

    // 3. Central Intake Plenum & 8 Curved Induction Runners
    const intakePlenum = makeSolidMesh(
      new THREE.BoxGeometry(0.38, 0.14, 0.78),
      COLOR_CHROME,
      { metalness: 0.96, roughness: 0.08, wireColor: 0x00f0ff }
    );
    intakePlenum.position.set(0, 0.76, -1.15);
    powertrain.add(intakePlenum);

    for (let r = -3; r <= 3; r++) {
      [-0.18, 0.18].forEach((runnerX) => {
        const runner = makeSolidMesh(
          new THREE.CylinderGeometry(0.025, 0.025, 0.18, 8),
          COLOR_CHROME,
          { metalness: 0.98, roughness: 0.06 }
        );
        runner.rotation.z = runnerX < 0 ? 0.45 : -0.45;
        runner.position.set(runnerX, 0.70, -1.15 + r * 0.1);
        powertrain.add(runner);
      });
    }

    // 4. Twin Turbocharger Compressor Scroll Housings
    [-0.58, 0.58].forEach((turboX) => {
      const turboScroll = makeSolidMesh(
        new THREE.TorusGeometry(0.12, 0.05, 12, 16),
        COLOR_CHROME,
        { metalness: 0.96, roughness: 0.1, wireColor: 0x00f0ff }
      );
      turboScroll.rotation.y = Math.PI / 2;
      turboScroll.position.set(turboX, 0.46, -1.35);
      powertrain.add(turboScroll);

      // Conical High-Flow Air Filter
      const airFilter = makeSolidMesh(
        new THREE.CylinderGeometry(0.08, 0.13, 0.28, 12),
        0x0e243a,
        { wireColor: 0x00f0ff, metalness: 0.85 }
      );
      airFilter.rotation.x = Math.PI / 2;
      airFilter.position.set(turboX, 0.46, -0.85);
      powertrain.add(airFilter);

      // Charge pipe from filter to turbo
      const chargePipe = makeSolidMesh(
        new THREE.CylinderGeometry(0.045, 0.045, 0.42, 12),
        COLOR_CHROME,
        { metalness: 0.96, roughness: 0.08 }
      );
      chargePipe.rotation.x = Math.PI / 2;
      chargePipe.position.set(turboX, 0.46, -1.1);
      powertrain.add(chargePipe);
    });

    // 5. Transaxle Dual-Clutch Gearbox & Rear Axle
    const gearbox = makeSolidMesh(
      new THREE.BoxGeometry(0.48, 0.32, 0.65),
      0x14202c,
      { metalness: 0.92, roughness: 0.2, wireColor: 0x00f0ff }
    );
    gearbox.position.set(0, 0.42, -1.68);
    powertrain.add(gearbox);

    // Left and Right CV Drive Axles
    [-0.45, 0.45].forEach((axleX) => {
      const axle = makeSolidMesh(
        new THREE.CylinderGeometry(0.035, 0.035, 0.72, 12),
        COLOR_CHROME,
        { metalness: 0.96 }
      );
      axle.rotation.z = Math.PI / 2;
      axle.position.set(axleX, 0.42, -1.45);
      powertrain.add(axle);
    });

    // 6. Front Core Heat Exchanger Radiators (Twin Core with Cooling Fans)
    [-0.42, 0.42].forEach((radX) => {
      const radCore = makeSolidMesh(
        new THREE.BoxGeometry(0.38, 0.28, 0.08),
        0x0c1e30,
        { metalness: 0.92, roughness: 0.2, wireColor: 0x00f0ff }
      );
      radCore.position.set(radX, 0.42, 2.15);
      powertrain.add(radCore);

      const fanRing = makeGlowingMesh(
        new THREE.TorusGeometry(0.11, 0.02, 8, 16),
        0x00f0ff,
        0.65
      );
      fanRing.position.set(radX, 0.42, 2.2);
      powertrain.add(fanRing);
    });

    modelHolder.add(powertrain);
    partsMap.set("car_powertrain", {
      info: { id: "car_powertrain", name: "Mid-Mounted Twin-Turbo V8 Powertrain", category: "vehicle", isVisible: true },
      group: powertrain,
      baseColor: 0x1e2d3d,
      center: new THREE.Vector3(0, 0.52, -1.15),
    });

    // ——— F. DOUBLE-WISHBONE ACTIVE SUSPENSION & STEERING RACK ———
    const suspension = new THREE.Group();
    suspension.name = "part_car_suspension";

    function addWishboneAssembly(x: number, y: number, z: number, isRight: boolean) {
      // Upper A-Arm Wishbone
      const armUpper = makeSolidMesh(
        new THREE.BoxGeometry(0.44, 0.035, 0.12),
        COLOR_CHROME,
        { metalness: 0.96, roughness: 0.08 }
      );
      armUpper.position.set(isRight ? x - 0.22 : x + 0.22, y + 0.12, z);
      suspension.add(armUpper);

      // Lower A-Arm Wishbone
      const armLower = makeSolidMesh(
        new THREE.BoxGeometry(0.46, 0.035, 0.12),
        COLOR_CHROME,
        { metalness: 0.96, roughness: 0.08 }
      );
      armLower.position.set(isRight ? x - 0.22 : x + 0.22, y - 0.09, z);
      suspension.add(armLower);

      // Damper Piston Shaft
      const damperShaft = makeSolidMesh(
        new THREE.CylinderGeometry(0.03, 0.03, 0.36, 12),
        COLOR_CHROME,
        { metalness: 0.98 }
      );
      damperShaft.position.set(isRight ? x - 0.18 : x + 0.18, y + 0.02, z);
      suspension.add(damperShaft);

      // Concentric Coilover Spring (Ribbed Coils)
      for (let c = -2; c <= 2; c++) {
        const coil = makeGlowingMesh(
          new THREE.TorusGeometry(0.055, 0.015, 8, 16),
          0x00f0ff,
          0.7
        );
        coil.rotation.x = Math.PI / 2;
        coil.position.set(isRight ? x - 0.18 : x + 0.18, y + 0.02 + c * 0.06, z);
        suspension.add(coil);
      }
    }

    addWishboneAssembly(-0.85, 0.42, 1.45, false); // Front Left
    addWishboneAssembly(0.85, 0.42, 1.45, true);   // Front Right
    addWishboneAssembly(-0.85, 0.42, -1.45, false); // Rear Left
    addWishboneAssembly(0.85, 0.42, -1.45, true);   // Rear Right

    // Front Steering Rack & Pinion with Tie-Rods
    const steeringRack = makeSolidMesh(
      new THREE.CylinderGeometry(0.04, 0.04, 1.68, 12),
      COLOR_CHROME,
      { metalness: 0.95, roughness: 0.1 }
    );
    steeringRack.rotation.z = Math.PI / 2;
    steeringRack.position.set(0, 0.38, 1.45);
    suspension.add(steeringRack);

    [-0.75, 0.75].forEach((tieX) => {
      const tieRod = makeSolidMesh(
        new THREE.CylinderGeometry(0.025, 0.025, 0.28, 8),
        COLOR_CHROME
      );
      tieRod.rotation.z = Math.PI / 2;
      tieRod.position.set(tieX, 0.38, 1.45);
      suspension.add(tieRod);
    });

    modelHolder.add(suspension);
    partsMap.set("car_suspension", {
      info: { id: "car_suspension", name: "Double-Wishbone Active Suspension", category: "vehicle", isVisible: true },
      group: suspension,
      baseColor: COLOR_CHROME,
      center: new THREE.Vector3(0, 0.42, 0),
    });

    // ——— G. COCKPIT INTERIOR & FORMULA 1 STEERING ———
    const interior = new THREE.Group();
    interior.name = "part_car_interior";

    if (carCustomOptions.singleSeater) {
      // SOLO MONOPOSTO (Central 1-Person Racing Cockpit)
      const seatBase = makeSolidMesh(
        new THREE.BoxGeometry(0.50, 0.14, 0.56),
        0x0c141d,
        { metalness: 0.6, roughness: 0.5, wireColor: 0x00f0ff }
      );
      seatBase.position.set(0, 0.46, -0.1);
      interior.add(seatBase);

      const seatBack = makeSolidMesh(
        new THREE.BoxGeometry(0.48, 0.62, 0.12),
        0x0c141d,
        { metalness: 0.6, roughness: 0.5, wireColor: 0x00f0ff }
      );
      seatBack.rotation.x = -0.22;
      seatBack.position.set(0, 0.74, -0.32);
      interior.add(seatBack);

      // Headrest & Harness slots
      const headrest = makeSolidMesh(new THREE.BoxGeometry(0.24, 0.18, 0.10), 0x0c141d);
      headrest.position.set(0, 1.05, -0.38);
      interior.add(headrest);

      // Central Steering Column & F1 Yoke
      const column = makeSolidMesh(new THREE.CylinderGeometry(0.035, 0.035, 0.38, 12), COLOR_CHROME);
      column.rotation.x = 0.6;
      column.position.set(0, 0.62, 0.35);
      interior.add(column);

      const wheel = makeGlowingMesh(new THREE.TorusGeometry(0.14, 0.026, 8, 20), 0x00f0ff, 0.8);
      wheel.rotation.x = 0.6;
      wheel.position.set(0, 0.74, 0.48);
      interior.add(wheel);

      // Central Dashboard Holographic Instrument Display
      const dashHud = makeGlowingMesh(new THREE.BoxGeometry(0.38, 0.12, 0.03), 0x00f0ff, 0.75);
      dashHud.position.set(0, 0.78, 0.62);
      interior.add(dashHud);
    } else {
      // DUAL-SEAT GT RACING COCKPIT
      function makeBucketSeat(x: number) {
        const seatBase = makeSolidMesh(
          new THREE.BoxGeometry(0.46, 0.14, 0.54),
          0x0c141d,
          { metalness: 0.6, roughness: 0.5, wireColor: 0x00f0ff }
        );
        seatBase.position.set(x, 0.46, -0.1);
        interior.add(seatBase);

        const seatBack = makeSolidMesh(
          new THREE.BoxGeometry(0.44, 0.58, 0.12),
          0x0c141d,
          { metalness: 0.6, roughness: 0.5, wireColor: 0x00f0ff }
        );
        seatBack.rotation.x = -0.22;
        seatBack.position.set(x, 0.73, -0.32);
        interior.add(seatBack);

        const headrest = makeSolidMesh(new THREE.BoxGeometry(0.22, 0.16, 0.10), 0x0c141d);
        headrest.position.set(x, 1.02, -0.38);
        interior.add(headrest);
      }

      makeBucketSeat(-0.38); // Driver Seat
      makeBucketSeat(0.38);  // Passenger Seat

      // Center Transmission Tunnel
      const tunnel = makeSolidMesh(
        new THREE.BoxGeometry(0.24, 0.22, 1.15),
        0x0c141d,
        { metalness: 0.7, wireColor: 0x00f0ff }
      );
      tunnel.position.set(0, 0.48, 0.12);
      interior.add(tunnel);

      // Driver Steering Column & F1 Yoke
      const column = makeSolidMesh(new THREE.CylinderGeometry(0.03, 0.03, 0.36, 12), COLOR_CHROME);
      column.rotation.x = 0.6;
      column.position.set(-0.38, 0.62, 0.35);
      interior.add(column);

      const wheel = makeGlowingMesh(new THREE.TorusGeometry(0.13, 0.024, 8, 20), 0x00f0ff, 0.8);
      wheel.rotation.x = 0.6;
      wheel.position.set(-0.38, 0.74, 0.48);
      interior.add(wheel);

      // Digital Dashboard Gauge Cluster
      const dashHud = makeGlowingMesh(new THREE.BoxGeometry(0.34, 0.10, 0.03), 0x00f0ff, 0.75);
      dashHud.position.set(-0.38, 0.76, 0.60);
      interior.add(dashHud);
    }

    modelHolder.add(interior);
    partsMap.set("car_interior", {
      info: {
        id: "car_interior",
        name: carCustomOptions.singleSeater ? "Solo Monoposto 1-Person Racing Cockpit" : "Dual-Seat GT Racing Cockpit",
        category: "vehicle",
        isVisible: true,
      },
      group: interior,
      baseColor: 0x0c141d,
      center: new THREE.Vector3(0, 0.62, 0.1),
    });

    // ——— H. HIGH-PERFORMANCE FORGED ALLOY WHEELS & CARBON-CERAMIC BRAKES ———
    function makeRealisticWheel(id: string, name: string, pos: THREE.Vector3, isRight: boolean) {
      const wheelGroup = new THREE.Group();
      wheelGroup.name = "part_" + id;

      // 1. Carbon-Ceramic Ventilated Brake Rotor
      const rotor = makeSolidMesh(
        new THREE.CylinderGeometry(0.32, 0.32, 0.04, 24),
        0x45525d,
        { metalness: 0.95, roughness: 0.15, wireColor: 0x00f0ff }
      );
      rotor.rotation.z = Math.PI / 2;
      rotor.position.x = isRight ? -0.1 : 0.1;
      wheelGroup.add(rotor);

      // Rotor cross-drilled cooling holes ring
      const rotorHoles = makeGlowingMesh(
        new THREE.RingGeometry(0.18, 0.22, 24),
        0x00f0ff,
        0.5
      );
      rotorHoles.rotation.y = Math.PI / 2;
      rotorHoles.position.x = isRight ? -0.11 : 0.11;
      wheelGroup.add(rotorHoles);

      // 2. High-Performance Multi-Piston Brake Caliper
      const caliper = makeGlowingMesh(
        new THREE.BoxGeometry(0.09, 0.20, 0.14),
        0x00f0ff,
        0.85
      );
      caliper.position.set(isRight ? -0.1 : 0.1, 0.22, 0.0);
      wheelGroup.add(caliper);

      // 3. Low-Profile Performance Rubber Tire with Directional Tread
      const tire = makeBlueprintMesh(
        new THREE.CylinderGeometry(0.44, 0.44, 0.38, 28),
        0x0c121a,
        0x0088cc,
        { opacity: 0.45, metalness: 0.35, roughness: 0.75 }
      );
      tire.rotation.z = Math.PI / 2;
      wheelGroup.add(tire);

      // 4. 5-Split-Spoke Chrome Alloy Wheel Rim
      const rimBarrel = makeSolidMesh(
        new THREE.CylinderGeometry(0.31, 0.31, 0.40, 20),
        COLOR_CHROME,
        { metalness: 0.98, roughness: 0.05, wireColor: 0x00f0ff }
      );
      rimBarrel.rotation.z = Math.PI / 2;
      wheelGroup.add(rimBarrel);

      // 5 Rim Spokes
      for (let s = 0; s < 5; s++) {
        const spoke = makeSolidMesh(
          new THREE.BoxGeometry(0.05, 0.27, 0.035),
          COLOR_CHROME,
          { metalness: 0.98, roughness: 0.05 }
        );
        spoke.rotation.x = (s * Math.PI * 2) / 5;
        spoke.position.set(isRight ? 0.12 : -0.12, Math.cos((s * Math.PI * 2) / 5) * 0.12, Math.sin((s * Math.PI * 2) / 5) * 0.12);
        wheelGroup.add(spoke);
      }

      // 5. Glowing Center Lock Hub Nut
      const cap = makeGlowingMesh(
        new THREE.CylinderGeometry(0.08, 0.08, 0.42, 12),
        0x00f0ff,
        0.8
      );
      cap.rotation.z = Math.PI / 2;
      wheelGroup.add(cap);

      wheelGroup.position.copy(pos);
      modelHolder.add(wheelGroup);
      partsMap.set(id, {
        info: { id, name, category: "vehicle", isVisible: true },
        group: wheelGroup,
        baseColor: 0x101317,
        center: pos.clone(),
      });
    }

    makeRealisticWheel("car_wheel_fl", "Front Left Forged Wheel & Ceramic Brake", new THREE.Vector3(-1.08, 0.42, 1.45), false);
    makeRealisticWheel("car_wheel_fr", "Front Right Forged Wheel & Ceramic Brake", new THREE.Vector3(1.08, 0.42, 1.45), true);
    makeRealisticWheel("car_wheel_rl", "Rear Left Forged Wheel & Ceramic Brake", new THREE.Vector3(-1.08, 0.42, -1.45), false);
    makeRealisticWheel("car_wheel_rr", "Rear Right Forged Wheel & Ceramic Brake", new THREE.Vector3(1.08, 0.42, -1.45), true);

    // ——— I. ACTIVE CARBON GT DOWNFORCE WING ———
    const spoiler = new THREE.Group();
    spoiler.name = "part_car_spoiler";

    // Main Swept-Back Carbon Aerofoil Blade
    const wing = makeSolidMesh(
      new THREE.BoxGeometry(1.98, 0.05, 0.42),
      COLOR_DARK_METAL,
      { metalness: 0.94, roughness: 0.15, isAccent: true, wireColor: 0x00f0ff }
    );
    wing.position.set(0, 1.28, -2.12);
    spoiler.add(wing);

    // Vertical Endplates
    [-1.0, 1.0].forEach((endX) => {
      const endplate = makeSolidMesh(
        new THREE.BoxGeometry(0.03, 0.22, 0.46),
        COLOR_DARK_METAL,
        { isAccent: true, wireColor: 0x00f0ff }
      );
      endplate.position.set(endX, 1.28, -2.12);
      spoiler.add(endplate);
    });

    // Twin Swan-Neck Aerodynamic Pylons
    const postL = makeSolidMesh(new THREE.BoxGeometry(0.05, 0.48, 0.14), COLOR_DARK_METAL, { isAccent: true });
    postL.position.set(-0.62, 1.02, -2.12);
    spoiler.add(postL);

    const postR = makeSolidMesh(new THREE.BoxGeometry(0.05, 0.48, 0.14), COLOR_DARK_METAL, { isAccent: true });
    postR.position.set(0.62, 1.02, -2.12);
    spoiler.add(postR);

    modelHolder.add(spoiler);
    partsMap.set("car_spoiler", {
      info: { id: "car_spoiler", name: "Active Carbon GT Downforce Wing", category: "vehicle", isVisible: true },
      group: spoiler,
      baseColor: COLOR_DARK_METAL,
      center: new THREE.Vector3(0, 1.28, -2.12),
    });

    // ——— J. DUAL OVERSIZED TITANIUM SILENCERS & EXHAUST SYSTEM ———
    // (Specifically enlarged & refined matching user requirement: "rendu silencer venum and konjam perusa venum")
    const exhaust = new THREE.Group();
    exhaust.name = "part_car_exhaust";

    const silencers = carCustomOptions.silencers || "dual";
    const exhaustOffsets =
      silencers === "quad"
        ? [-0.62, -0.42, 0.42, 0.62]
        : silencers === "single"
        ? [0]
        : silencers === "triple"
        ? [-0.30, 0, 0.30]
        : [-0.48, 0.48]; // default dual oversized titanium silencers

    exhaustOffsets.forEach((xPos) => {
      // Large Titanium Cylindrical Silencer Canister
      const canister = makeSolidMesh(
        new THREE.CylinderGeometry(0.18, 0.18, 0.64, 20),
        0x384858,
        { metalness: 0.96, roughness: 0.12, isAccent: true, wireColor: 0x00f0ff }
      );
      canister.rotation.x = Math.PI / 2;
      canister.position.set(xPos, 0.38, -2.05);
      exhaust.add(canister);

      // Stainless / Titanium Heat-Shield Clamp Straps
      [-0.18, 0.18].forEach((clampOffset) => {
        const clamp = makeGlowingMesh(
          new THREE.TorusGeometry(0.185, 0.015, 8, 20),
          0x00f0ff,
          0.65
        );
        clamp.position.set(xPos, 0.38, -2.05 + clampOffset);
        exhaust.add(clamp);
      });

      // Polished Exhaust Tailpipe Tip (Exiting through diffuser)
      const tip = makeSolidMesh(
        new THREE.CylinderGeometry(0.13, 0.13, 0.28, 16),
        COLOR_CHROME,
        { metalness: 0.98, roughness: 0.06, wireColor: 0x00f0ff }
      );
      tip.rotation.x = Math.PI / 2;
      tip.position.set(xPos, 0.38, -2.42);
      exhaust.add(tip);

      // Subtle Glowing Plasma Heat Core
      const flame = makeGlowingMesh(
        new THREE.CylinderGeometry(0.09, 0.05, 0.24, 12),
        0x00f0ff,
        0.8
      );
      flame.rotation.x = Math.PI / 2;
      flame.position.set(xPos, 0.38, -2.54);
      exhaust.add(flame);
    });

    modelHolder.add(exhaust);
    partsMap.set("car_exhaust", {
      info: {
        id: "car_exhaust",
        name: `${silencers.toUpperCase()} Oversized Titanium Silencers & Exhaust`,
        category: "vehicle",
        isVisible: true,
      },
      group: exhaust,
      baseColor: COLOR_DARK_METAL,
      center: new THREE.Vector3(0, 0.38, -2.2),
    });

    // ——— K. FLOATING HOLOGRAPHIC CAD BLUEPRINT CALLOUT HUD ———
    const cadHud = new THREE.Group();
    cadHud.name = "part_car_blueprint_hud";

    function makeHudAnnotation(from: THREE.Vector3, to: THREE.Vector3, labelWidth: number, labelHeight: number) {
      // Leader guide line
      const lineGeo = new THREE.BufferGeometry().setFromPoints([from, to]);
      const lineMat = new THREE.LineBasicMaterial({
        color: 0x00f0ff,
        transparent: true,
        opacity: 0.75,
      });
      const line = new THREE.Line(lineGeo, lineMat);
      cadHud.add(line);

      // Floating CAD Spec Plate
      const plateGeo = new THREE.PlaneGeometry(labelWidth, labelHeight);
      const plateMat = new THREE.MeshBasicMaterial({
        color: 0x001428,
        transparent: true,
        opacity: 0.70,
        side: THREE.DoubleSide,
      });
      const plate = new THREE.Mesh(plateGeo, plateMat);
      plate.position.copy(to);

      // Cyan Wireframe border
      const edges = new THREE.EdgesGeometry(plateGeo);
      const border = new THREE.LineSegments(edges, new THREE.LineBasicMaterial({ color: 0x00f0ff }));
      plate.add(border);

      cadHud.add(plate);
    }

    makeHudAnnotation(new THREE.Vector3(-0.95, 0.45, 1.45), new THREE.Vector3(-1.85, 1.35, 1.8), 0.9, 0.35); // Front Suspension
    makeHudAnnotation(new THREE.Vector3(0, 0.52, -1.15), new THREE.Vector3(1.85, 1.45, -1.1), 1.0, 0.38);    // V8 Engine Powertrain
    makeHudAnnotation(new THREE.Vector3(0, 0.38, -2.2), new THREE.Vector3(1.85, 1.25, -2.2), 0.95, 0.35);    // Titanium Exhaust
    makeHudAnnotation(new THREE.Vector3(0, 0.3, 2.6), new THREE.Vector3(-1.85, 1.1, 2.7), 0.85, 0.32);      // Front Splitter

    modelHolder.add(cadHud);
    partsMap.set("car_blueprint_hud", {
      info: { id: "car_blueprint_hud", name: "Holographic CAD Spec Annotations", category: "hud", isVisible: true },
      group: cadHud,
      baseColor: 0x00f0ff,
      center: new THREE.Vector3(0, 1.2, 0),
    });

    // ——— L. SCALE & WIDEBODY STANCE CALIBRATION ———
    if (carCustomOptions.widebody) {
      modelHolder.scale.set(1.24, 1.06, 1.16);
    } else if (carCustomOptions.scale && carCustomOptions.scale !== 1.0) {
      const s = carCustomOptions.scale;
      modelHolder.scale.set(s, s, s);
    } else {
      modelHolder.scale.set(1.0, 1.0, 1.0);
    }
  }

  // =========================================================================
  // 3. HIGH-DETAIL CYBER KATANA
  // =========================================================================
  function buildKatanaModel() {
    const bladeSteel = COLOR_CHROME;
    const plasmaColor = currentColor;

    // A. Mirror Polished Blade
    const blade = new THREE.Group();
    blade.name = "part_katana_blade";

    // Main steel blade body (Mirror finish)
    const bladeBody = makeSolidMesh(
      new THREE.BoxGeometry(0.06, 3.4, 0.24),
      bladeSteel,
      { metalness: 0.98, roughness: 0.06, isAccent: true }
    );
    bladeBody.position.set(0, 2.5, 0);
    blade.add(bladeBody);

    // Beveled cutting edge
    const tip = makeSolidMesh(
      new THREE.CylinderGeometry(0.01, 0.24, 0.6, 3),
      bladeSteel,
      { metalness: 0.98, roughness: 0.06, isAccent: true }
    );
    tip.position.set(0, 4.35, -0.04);
    tip.rotation.y = Math.PI / 2;
    blade.add(tip);

    modelHolder.add(blade);
    partsMap.set("katana_blade", {
      info: { id: "katana_blade", name: "Polished High-Frequency Blade", category: "weapon", isVisible: true },
      group: blade,
      baseColor: bladeSteel,
      center: new THREE.Vector3(0, 2.8, 0),
    });

    // B. Glowing Plasma Hamon Edge
    const hamon = new THREE.Group();
    hamon.name = "part_katana_edge";

    const plasmaStrip = makeGlowingMesh(
      new THREE.BoxGeometry(0.02, 3.5, 0.06),
      plasmaColor,
      3.8
    );
    plasmaStrip.position.set(0, 2.55, 0.14);
    hamon.add(plasmaStrip);

    modelHolder.add(hamon);
    partsMap.set("katana_edge", {
      info: { id: "katana_edge", name: "Plasma Cutting Edge (Hamon)", category: "weapon", isVisible: true },
      group: hamon,
      baseColor: plasmaColor,
      center: new THREE.Vector3(0, 2.55, 0.14),
    });

    // C. Ornate Stark Gold Tsuba Crossguard
    const tsuba = new THREE.Group();
    tsuba.name = "part_katana_tsuba";

    const guard = makeSolidMesh(
      new THREE.CylinderGeometry(0.55, 0.55, 0.08, 24),
      COLOR_GOLD,
      { metalness: 0.92, roughness: 0.18, isAccent: true }
    );
    guard.position.set(0, 0.78, 0);
    tsuba.add(guard);

    // Cyan circuit inlay
    const inlay = makeGlowingMesh(
      new THREE.TorusGeometry(0.38, 0.02, 8, 24),
      COLOR_CYAN,
      2.5
    );
    inlay.rotation.x = Math.PI / 2;
    inlay.position.set(0, 0.83, 0);
    tsuba.add(inlay);

    modelHolder.add(tsuba);
    partsMap.set("katana_tsuba", {
      info: { id: "katana_tsuba", name: "Gold Energy Tsuba Guard", category: "weapon", isVisible: true },
      group: tsuba,
      baseColor: COLOR_GOLD,
      center: new THREE.Vector3(0, 0.78, 0),
    });

    // D. Braided Tsuka Handle & Pommel
    const hilt = new THREE.Group();
    hilt.name = "part_katana_hilt";

    const grip = makeSolidMesh(
      new THREE.CylinderGeometry(0.14, 0.13, 1.1, 12),
      COLOR_DARK_METAL,
      { metalness: 0.4, roughness: 0.7, isAccent: true }
    );
    grip.position.set(0, 0.18, 0);
    hilt.add(grip);

    const pommel = makeSolidMesh(
      new THREE.SphereGeometry(0.18, 12, 10),
      COLOR_GOLD,
      { metalness: 0.9, roughness: 0.2, isAccent: true }
    );
    pommel.position.set(0, -0.42, 0);
    hilt.add(pommel);

    modelHolder.add(hilt);
    partsMap.set("katana_hilt", {
      info: { id: "katana_hilt", name: "Braided Tsuka Grip & Pommel", category: "weapon", isVisible: true },
      group: hilt,
      baseColor: COLOR_DARK_METAL,
      center: new THREE.Vector3(0, 0.18, 0),
    });
  }

  // =========================================================================
  // 4. HIGH-DETAIL DEEP SPACE STARFIGHTER
  // =========================================================================
  function buildStarfighterModel() {
    const shipColor = currentColor;

    // Fuselage
    const hull = new THREE.Group();
    hull.name = "part_ship_hull";
    const dart = makeSolidMesh(
      new THREE.CylinderGeometry(0.1, 0.8, 5.0, 8),
      shipColor,
      { metalness: 0.9, roughness: 0.2 }
    );
    dart.rotation.x = Math.PI / 2;
    dart.position.set(0, 1.0, 0);
    hull.add(dart);

    const canopy = makeSolidMesh(
      new THREE.SphereGeometry(0.45, 16, 12),
      0x05131d,
      { metalness: 0.95, roughness: 0.05, opacity: 0.75, isAccent: true }
    );
    canopy.scale.set(0.7, 0.5, 1.8);
    canopy.position.set(0, 1.35, 0.4);
    hull.add(canopy);

    modelHolder.add(hull);
    partsMap.set("ship_hull", {
      info: { id: "ship_hull", name: "Titanium Fuselage & Canopy", category: "vehicle", isVisible: true },
      group: hull,
      baseColor: shipColor,
      center: new THREE.Vector3(0, 1.0, 0),
    });

    // Swept Delta Wings
    const wings = new THREE.Group();
    wings.name = "part_ship_wings";
    const wingL = makeSolidMesh(new THREE.BoxGeometry(2.4, 0.08, 1.8), shipColor, { metalness: 0.9, roughness: 0.2 });
    wingL.position.set(-1.8, 1.0, -0.6);
    wingL.rotation.y = 0.3;
    wings.add(wingL);

    const wingR = makeSolidMesh(new THREE.BoxGeometry(2.4, 0.08, 1.8), shipColor, { metalness: 0.9, roughness: 0.2 });
    wingR.position.set(1.8, 1.0, -0.6);
    wingR.rotation.y = -0.3;
    wings.add(wingR);

    modelHolder.add(wings);
    partsMap.set("ship_wings", {
      info: { id: "ship_wings", name: "Swept Delta Wings", category: "vehicle", isVisible: true },
      group: wings,
      baseColor: shipColor,
      center: new THREE.Vector3(0, 1.0, -0.6),
    });

    // Twin Ion Engines
    const engines = new THREE.Group();
    engines.name = "part_ship_engines";
    const engL = makeSolidMesh(new THREE.CylinderGeometry(0.38, 0.46, 1.1, 16), COLOR_DARK_METAL, { isAccent: true });
    engL.rotation.x = Math.PI / 2;
    engL.position.set(-0.85, 1.0, -2.4);
    engines.add(engL);

    const plumeL = makeGlowingMesh(new THREE.CylinderGeometry(0.28, 0.12, 0.8, 12), COLOR_CYAN, 3.5);
    plumeL.rotation.x = Math.PI / 2;
    plumeL.position.set(-0.85, 1.0, -2.9);
    engines.add(plumeL);

    const engR = makeSolidMesh(new THREE.CylinderGeometry(0.38, 0.46, 1.1, 16), COLOR_DARK_METAL, { isAccent: true });
    engR.rotation.x = Math.PI / 2;
    engR.position.set(0.85, 1.0, -2.4);
    engines.add(engR);

    const plumeR = makeGlowingMesh(new THREE.CylinderGeometry(0.28, 0.12, 0.8, 12), COLOR_CYAN, 3.5);
    plumeR.rotation.x = Math.PI / 2;
    plumeR.position.set(0.85, 1.0, -2.9);
    engines.add(plumeR);

    modelHolder.add(engines);
    partsMap.set("ship_engines", {
      info: { id: "ship_engines", name: "Twin Ion Propulsion Drives", category: "vehicle", isVisible: true },
      group: engines,
      baseColor: COLOR_DARK_METAL,
      center: new THREE.Vector3(0, 1.0, -2.6),
    });
  }

  // =========================================================================
  // 5. HIGH-DETAIL BATTLE MECH
  // =========================================================================
  function buildBattleMechModel() {
    const mechColor = currentColor;

    const torso = new THREE.Group();
    torso.name = "part_mech_torso";
    const cabin = makeSolidMesh(new THREE.BoxGeometry(1.8, 1.4, 1.6), mechColor, { metalness: 0.9, roughness: 0.25 });
    cabin.position.set(0, 3.2, 0);
    torso.add(cabin);

    const reactor = makeGlowingMesh(new THREE.SphereGeometry(0.32, 16, 12), COLOR_CYAN, 3.5);
    reactor.position.set(0, 3.2, 0.85);
    torso.add(reactor);

    modelHolder.add(torso);
    partsMap.set("mech_torso", {
      info: { id: "mech_torso", name: "Heavy Armored Cabin & Core", category: "mech", isVisible: true },
      group: torso,
      baseColor: mechColor,
      center: new THREE.Vector3(0, 3.2, 0),
    });

    const cannonArm = new THREE.Group();
    cannonArm.name = "part_mech_cannon";
    const barrel = makeSolidMesh(new THREE.CylinderGeometry(0.18, 0.18, 2.2, 12), COLOR_DARK_METAL, { isAccent: true });
    barrel.rotation.x = Math.PI / 2;
    barrel.position.set(1.4, 3.1, 0.6);
    cannonArm.add(barrel);
    modelHolder.add(cannonArm);
    partsMap.set("mech_cannon", {
      info: { id: "mech_cannon", name: "Rotary Autocannon Array", category: "mech", isVisible: true },
      group: cannonArm,
      baseColor: COLOR_DARK_METAL,
      center: new THREE.Vector3(1.4, 3.1, 0.6),
    });

    const legs = new THREE.Group();
    legs.name = "part_mech_legs";
    const legL = makeSolidMesh(new THREE.CylinderGeometry(0.24, 0.2, 1.8, 10), mechColor, { metalness: 0.88, roughness: 0.25 });
    legL.position.set(-0.75, 1.2, 0);
    legs.add(legL);

    const footL = makeSolidMesh(new THREE.BoxGeometry(0.65, 0.22, 1.0), COLOR_DARK_METAL, { isAccent: true });
    footL.position.set(-0.75, 0.15, 0.1);
    legs.add(footL);

    const legR = makeSolidMesh(new THREE.CylinderGeometry(0.24, 0.2, 1.8, 10), mechColor, { metalness: 0.88, roughness: 0.25 });
    legR.position.set(0.75, 1.2, 0);
    legs.add(legR);

    const footR = makeSolidMesh(new THREE.BoxGeometry(0.65, 0.22, 1.0), COLOR_DARK_METAL, { isAccent: true });
    footR.position.set(0.75, 0.15, 0.1);
    legs.add(footR);

    modelHolder.add(legs);
    partsMap.set("mech_legs", {
      info: { id: "mech_legs", name: "Hydraulic Stomper Legs", category: "mech", isVisible: true },
      group: legs,
      baseColor: mechColor,
      center: new THREE.Vector3(0, 1.0, 0),
    });
  }

  // =========================================================================
  // 6. HIGH-DETAIL RECON DRONE
  // =========================================================================
  function buildDroneModel() {
    const droneColor = currentColor;

    const frame = new THREE.Group();
    frame.name = "part_drone_frame";
    const hub = makeSolidMesh(new THREE.CylinderGeometry(0.5, 0.45, 0.35, 12), droneColor, { metalness: 0.9, roughness: 0.2 });
    hub.position.set(0, 1.8, 0);
    frame.add(hub);

    const cameraGimbal = makeGlowingMesh(new THREE.SphereGeometry(0.18, 16, 12), COLOR_CYAN, 3.0);
    cameraGimbal.position.set(0, 1.55, 0.35);
    frame.add(cameraGimbal);

    modelHolder.add(frame);
    partsMap.set("drone_frame", {
      info: { id: "drone_frame", name: "Quadcopter X-Chassis & Gimbal", category: "vehicle", isVisible: true },
      group: frame,
      baseColor: droneColor,
      center: new THREE.Vector3(0, 1.8, 0),
    });

    const rotors = new THREE.Group();
    rotors.name = "part_drone_rotors";
    const rotorOffsets = [
      [-1.2, 2.0, 1.2],
      [1.2, 2.0, 1.2],
      [-1.2, 2.0, -1.2],
      [1.2, 2.0, -1.2],
    ];
    rotorOffsets.forEach(([x, y, z]) => {
      const blade = makeSolidMesh(new THREE.BoxGeometry(1.1, 0.02, 0.12), COLOR_DARK_METAL, { isAccent: true });
      blade.position.set(x, y, z);
      rotors.add(blade);
      animCallbacks.push((delta) => {
        blade.rotation.y += delta * 18;
      });
    });

    modelHolder.add(rotors);
    partsMap.set("drone_rotors", {
      info: { id: "drone_rotors", name: "Carbon Lift Rotors", category: "vehicle", isVisible: true },
      group: rotors,
      baseColor: COLOR_DARK_METAL,
      center: new THREE.Vector3(0, 2.0, 0),
    });
  }

  // =========================================================================
  // 7. HIGH-DETAIL STEALTH FIGHTER JET
  // =========================================================================
  function buildJetModel() {
    const jetColor = currentColor;

    const airframe = new THREE.Group();
    airframe.name = "part_jet_airframe";
    const fuselage = makeSolidMesh(new THREE.ConeGeometry(0.7, 5.0, 4), jetColor, { metalness: 0.95, roughness: 0.15 });
    fuselage.rotation.x = Math.PI / 2;
    fuselage.position.set(0, 1.6, 0);
    airframe.add(fuselage);

    const canopy = makeSolidMesh(
      new THREE.SphereGeometry(0.38, 16, 12),
      0x05131d,
      { metalness: 0.98, roughness: 0.04, opacity: 0.75, isAccent: true }
    );
    canopy.scale.set(0.65, 0.45, 1.5);
    canopy.position.set(0, 1.95, 0.4);
    airframe.add(canopy);

    modelHolder.add(airframe);
    partsMap.set("jet_airframe", {
      info: { id: "jet_airframe", name: "Diamond Stealth Airframe", category: "vehicle", isVisible: true },
      group: airframe,
      baseColor: jetColor,
      center: new THREE.Vector3(0, 1.6, 0),
    });

    const wings = new THREE.Group();
    wings.name = "part_jet_wings";
    const wingL = makeSolidMesh(new THREE.BoxGeometry(2.0, 0.06, 2.4), jetColor, { metalness: 0.95, roughness: 0.15 });
    wingL.position.set(-1.6, 1.6, -0.6);
    wings.add(wingL);

    const wingR = makeSolidMesh(new THREE.BoxGeometry(2.0, 0.06, 2.4), jetColor, { metalness: 0.95, roughness: 0.15 });
    wingR.position.set(1.6, 1.6, -0.6);
    wings.add(wingR);

    modelHolder.add(wings);
    partsMap.set("jet_wings", {
      info: { id: "jet_wings", name: "Supersonic Delta Wings", category: "vehicle", isVisible: true },
      group: wings,
      baseColor: jetColor,
      center: new THREE.Vector3(0, 1.6, -0.6),
    });
  }

  // =========================================================================
  // 8. HIGH-DETAIL DEEP SPACE SATELLITE
  // =========================================================================
  function buildSatelliteModel() {
    const satColor = currentColor;

    const bus = new THREE.Group();
    bus.name = "part_sat_bus";
    const core = makeSolidMesh(new THREE.BoxGeometry(1.2, 1.6, 1.2), COLOR_GOLD, { metalness: 0.95, roughness: 0.15, isAccent: true });
    core.position.set(0, 2.2, 0);
    bus.add(core);

    const dish = makeSolidMesh(new THREE.CylinderGeometry(0.9, 0.1, 0.35, 20), COLOR_CHROME, { metalness: 0.98, roughness: 0.08, isAccent: true });
    dish.rotation.x = Math.PI / 4;
    dish.position.set(0, 3.4, 0.3);
    bus.add(dish);

    modelHolder.add(bus);
    partsMap.set("sat_bus", {
      info: { id: "sat_bus", name: "Avionics Bus & Parabolic Dish", category: "structure", isVisible: true },
      group: bus,
      baseColor: COLOR_GOLD,
      center: new THREE.Vector3(0, 2.2, 0),
    });

    const panels = new THREE.Group();
    panels.name = "part_sat_panels";
    const panelL = makeSolidMesh(new THREE.BoxGeometry(2.8, 1.2, 0.04), 0x0a3254, { metalness: 0.9, roughness: 0.12, isAccent: true });
    panelL.position.set(-2.2, 2.2, 0);
    panels.add(panelL);

    const panelR = makeSolidMesh(new THREE.BoxGeometry(2.8, 1.2, 0.04), 0x0a3254, { metalness: 0.9, roughness: 0.12, isAccent: true });
    panelR.position.set(2.2, 2.2, 0);
    panels.add(panelR);

    modelHolder.add(panels);
    partsMap.set("sat_panels", {
      info: { id: "sat_panels", name: "Photovoltaic Solar Arrays", category: "structure", isVisible: true },
      group: panels,
      baseColor: 0x0a3254,
      center: new THREE.Vector3(0, 2.2, 0),
    });
  }

  // =========================================================================
  // 9. HIGH-DETAIL CYBER MEGATOWER
  // =========================================================================
  function buildTowerModel() {
    const towerColor = currentColor;

    const base = new THREE.Group();
    base.name = "part_tower_base";
    const tier1 = makeSolidMesh(new THREE.CylinderGeometry(1.6, 2.2, 2.4, 8), towerColor, { metalness: 0.9, roughness: 0.25 });
    tier1.position.set(0, 1.2, 0);
    base.add(tier1);
    modelHolder.add(base);
    partsMap.set("tower_base", {
      info: { id: "tower_base", name: "Megastructure Foundation", category: "structure", isVisible: true },
      group: base,
      baseColor: towerColor,
      center: new THREE.Vector3(0, 1.2, 0),
    });

    const spire = new THREE.Group();
    spire.name = "part_tower_spire";
    const tier2 = makeSolidMesh(new THREE.CylinderGeometry(0.8, 1.5, 2.8, 8), towerColor, { metalness: 0.9, roughness: 0.25 });
    tier2.position.set(0, 3.8, 0);
    spire.add(tier2);

    const mast = makeGlowingMesh(new THREE.CylinderGeometry(0.04, 0.08, 2.0, 6), COLOR_CYAN, 3.5);
    mast.position.set(0, 6.2, 0);
    spire.add(mast);

    modelHolder.add(spire);
    partsMap.set("tower_spire", {
      info: { id: "tower_spire", name: "Apex Observation Deck & Spire", category: "structure", isVisible: true },
      group: spire,
      baseColor: towerColor,
      center: new THREE.Vector3(0, 4.5, 0),
    });
  }

  // =========================================================================
  // 10. APEX CYBERNETIC HUMANOID 3D PARTICLE FACE & SONIC ENERGY CORE
  // =========================================================================
  function buildHumanoidModel() {
    const cyanColor = COLOR_CYAN;
    const coreOrange = 0xff6600;
    const coreGold = 0xffaa00;

    // --- PART 1: NEURAL ENERGY CORE (SONIC REACTOR) ---
    const coreGroup = new THREE.Group();
    coreGroup.name = "part_face_core";

    // Radiant Glowing Inner Sphere
    const coreSphereGeom = new THREE.SphereGeometry(0.36, 32, 32);
    const coreMat = new THREE.MeshStandardMaterial({
      color: coreGold,
      emissive: coreOrange,
      emissiveIntensity: 4.5,
      roughness: 0.1,
      metalness: 0.2,
      transparent: true,
      opacity: 0.95,
      blending: THREE.AdditiveBlending,
    });
    const coreSphere = new THREE.Mesh(coreSphereGeom, coreMat);
    coreSphere.position.set(0, 2.35, 0.1);
    coreGroup.add(coreSphere);

    // Inner bright white singularity
    const innerSingularity = makeGlowingMesh(new THREE.SphereGeometry(0.18, 16, 16), COLOR_HOT_WHITE, 5.0);
    innerSingularity.position.set(0, 2.35, 0.1);
    coreGroup.add(innerSingularity);

    // Dynamic Concentric Sonic Wave Ripple Rings
    const rippleRings: THREE.Mesh[] = [];
    const numRings = 4;
    for (let i = 0; i < numRings; i++) {
      const ringGeom = new THREE.RingGeometry(0.38, 0.42, 64);
      const ringMat = new THREE.MeshBasicMaterial({
        color: coreOrange,
        transparent: true,
        opacity: 0.75,
        blending: THREE.AdditiveBlending,
        side: THREE.DoubleSide,
      });
      const ring = new THREE.Mesh(ringGeom, ringMat);
      ring.position.set(0, 2.35, 0.12);
      coreGroup.add(ring);
      rippleRings.push(ring);
    }

    modelHolder.add(coreGroup);
    partsMap.set("face_core", {
      info: { id: "face_core", name: "Neural Energy Core (Sonic Pulse)", category: "avatar", isVisible: true },
      group: coreGroup,
      baseColor: coreOrange,
      center: new THREE.Vector3(0, 2.35, 0.1),
    });

    // --- PART 2: CYBERNETIC PARTICLE FACE MESH ---
    const faceGroup = new THREE.Group();
    faceGroup.name = "part_face_mesh";

    const facePoints: THREE.Vector3[] = [];
    // Upper face & temples (y = 2.3 to 3.0)
    for (let lat = 0; lat <= 18; lat++) {
      const v = lat / 18;
      const y = 2.3 + v * 0.7;
      const rBase = Math.sqrt(Math.max(0, 1 - Math.pow((v - 0.4) / 0.7, 2))) * 0.85;
      const numPts = Math.floor(24 + rBase * 24);
      for (let lon = 0; lon < numPts; lon++) {
        const u = lon / numPts;
        const angle = u * Math.PI * 2;
        let rx = rBase * Math.cos(angle) * 0.85;
        let rz = rBase * Math.sin(angle);
        if (rz > 0) rz *= 0.95;
        facePoints.push(new THREE.Vector3(rx, y, rz));
      }
    }

    // Mid face: Eyes, nose, cheekbones, lips (y = 1.8 to 2.3)
    for (let lat = 0; lat <= 20; lat++) {
      const v = lat / 20;
      const y = 1.8 + v * 0.5;
      const numPts = 36;
      for (let lon = 0; lon < numPts; lon++) {
        const u = lon / numPts;
        const angle = u * Math.PI * 2;
        let rx = 0.75 * Math.cos(angle) * 0.82;
        let rz = 0.75 * Math.sin(angle);
        if (rz > 0) {
          if (y > 2.0 && y < 2.25) {
            if (Math.abs(rx) > 0.35 && Math.abs(rx) < 0.65) rz += 0.15;
          }
          if (y > 2.25 && y < 2.38 && Math.abs(rx) > 0.15 && Math.abs(rx) < 0.45) {
            rz -= 0.12;
          }
          if (Math.abs(rx) < 0.15 && y > 1.95 && y < 2.3) {
            const noseProtrusion = Math.sin(((y - 1.95) / 0.35) * Math.PI) * 0.28;
            rz += noseProtrusion;
          }
          if (Math.abs(rx) < 0.22 && y > 1.85 && y < 1.95) {
            rz += 0.08 * (1 - Math.abs(rx) / 0.22);
          }
        }
        facePoints.push(new THREE.Vector3(rx, y, rz));
      }
    }

    // Lower face: Jawline and Chin (y = 1.45 to 1.8)
    for (let lat = 0; lat <= 16; lat++) {
      const v = lat / 16;
      const y = 1.45 + v * 0.35;
      const taper = (y - 1.45) / 0.35;
      const numPts = 28;
      for (let lon = 0; lon < numPts; lon++) {
        const u = lon / numPts;
        const angle = u * Math.PI * 2;
        let rx = (0.3 + taper * 0.4) * Math.cos(angle);
        let rz = (0.35 + taper * 0.35) * Math.sin(angle);
        if (rz > 0 && Math.abs(rx) < 0.18 && y < 1.6) {
          rz += 0.12;
        }
        facePoints.push(new THREE.Vector3(rx, y, rz));
      }
    }

    const faceGeom = new THREE.BufferGeometry().setFromPoints(facePoints);
    const faceParticlesMat = new THREE.PointsMaterial({
      color: cyanColor,
      size: 0.045,
      transparent: true,
      opacity: 0.9,
      blending: THREE.AdditiveBlending,
    });
    const facePointsMesh = new THREE.Points(faceGeom, faceParticlesMat);
    faceGroup.add(facePointsMesh);

    // Subtle edge contours defining facial features
    const jawlineCurve = new THREE.CatmullRomCurve3([
      new THREE.Vector3(-0.62, 2.05, 0.1),
      new THREE.Vector3(-0.48, 1.7, 0.35),
      new THREE.Vector3(0, 1.48, 0.58),
      new THREE.Vector3(0.48, 1.7, 0.35),
      new THREE.Vector3(0.62, 2.05, 0.1),
    ]);
    const jawlineGeom = new THREE.TubeGeometry(jawlineCurve, 32, 0.015, 6, false);
    const jawlineMesh = new THREE.Mesh(jawlineGeom, new THREE.MeshBasicMaterial({ color: cyanColor, transparent: true, opacity: 0.7, blending: THREE.AdditiveBlending }));
    faceGroup.add(jawlineMesh);

    modelHolder.add(faceGroup);
    partsMap.set("face_mesh", {
      info: { id: "face_mesh", name: "Cybernetic Facial Particle Mesh", category: "avatar", isVisible: true },
      group: faceGroup,
      baseColor: cyanColor,
      center: new THREE.Vector3(0, 2.1, 0.3),
    });

    // --- PART 3: QUANTUM SYNAPSE CRANIUM & ORBITAL RINGS ---
    const craniumGroup = new THREE.Group();
    craniumGroup.name = "part_face_cranium";

    const craniumPoints: THREE.Vector3[] = [];
    for (let i = 0; i < 450; i++) {
      const u = Math.random();
      const v = Math.random();
      const theta = u * 2.0 * Math.PI;
      const phi = Math.acos(2.0 * v - 1.0);
      const r = 0.88 + (Math.random() - 0.5) * 0.1;
      const sinPhi = Math.sin(phi);
      if (Math.cos(phi) > -0.2) {
        craniumPoints.push(new THREE.Vector3(r * sinPhi * Math.cos(theta) * 0.88, 2.45 + r * Math.cos(phi) * 0.95, r * sinPhi * Math.sin(theta)));
      }
    }
    const craniumGeom = new THREE.BufferGeometry().setFromPoints(craniumPoints);
    const craniumPointsMesh = new THREE.Points(craniumGeom, new THREE.PointsMaterial({
      color: 0x38bdf8,
      size: 0.038,
      transparent: true,
      opacity: 0.75,
      blending: THREE.AdditiveBlending,
    }));
    craniumGroup.add(craniumPointsMesh);

    // Orbital Halo Ring around the head (tilted halo)
    const haloRing = new THREE.Mesh(
      new THREE.TorusGeometry(1.05, 0.012, 12, 64),
      new THREE.MeshBasicMaterial({ color: cyanColor, transparent: true, opacity: 0.6, blending: THREE.AdditiveBlending })
    );
    haloRing.rotation.x = Math.PI / 4;
    haloRing.position.set(0, 2.5, 0);
    craniumGroup.add(haloRing);

    modelHolder.add(craniumGroup);
    partsMap.set("face_cranium", {
      info: { id: "face_cranium", name: "Quantum Synapse Cranium & Halo", category: "avatar", isVisible: true },
      group: craniumGroup,
      baseColor: 0x38bdf8,
      center: new THREE.Vector3(0, 2.65, 0),
    });

    // --- PART 4: CERVICAL FIBER OPTIC BUS (NECK) ---
    const neckGroup = new THREE.Group();
    neckGroup.name = "part_face_neck";

    const neckPoints: THREE.Vector3[] = [];
    for (let lat = 0; lat <= 14; lat++) {
      const y = 0.85 + (lat / 14) * 0.6;
      const numPts = 24;
      for (let lon = 0; lon < numPts; lon++) {
        const angle = (lon / numPts) * Math.PI * 2;
        const rx = 0.32 * Math.cos(angle);
        const rz = 0.36 * Math.sin(angle);
        neckPoints.push(new THREE.Vector3(rx, y, rz));
      }
    }
    const neckGeom = new THREE.BufferGeometry().setFromPoints(neckPoints);
    const neckPointsMesh = new THREE.Points(neckGeom, new THREE.PointsMaterial({
      color: cyanColor,
      size: 0.042,
      transparent: true,
      opacity: 0.8,
      blending: THREE.AdditiveBlending,
    }));
    neckGroup.add(neckPointsMesh);

    // Spine Column Conduit (Rear)
    const spineColumn = makeGlowingMesh(new THREE.CylinderGeometry(0.04, 0.05, 0.7, 8), COLOR_CYAN, 2.5);
    spineColumn.position.set(0, 1.15, -0.32);
    neckGroup.add(spineColumn);

    modelHolder.add(neckGroup);
    partsMap.set("face_neck", {
      info: { id: "face_neck", name: "Cervical Fiber Optic Bus (Neck)", category: "avatar", isVisible: true },
      group: neckGroup,
      baseColor: cyanColor,
      center: new THREE.Vector3(0, 1.15, 0),
    });

    // --- PART 5: BIOMETRIC COLLAR & SHOULDERS ---
    const shoulderGroup = new THREE.Group();
    shoulderGroup.name = "part_face_shoulders";

    const shoulderPoints: THREE.Vector3[] = [];
    for (let row = 0; row < 14; row++) {
      const y = 0.45 + (row / 14) * 0.4;
      const widthSpread = 0.55 + (1 - (y - 0.45) / 0.4) * 1.35;
      const numPts = 36;
      for (let col = 0; col < numPts; col++) {
        const t = (col / (numPts - 1)) * 2 - 1;
        const x = t * widthSpread;
        const z = (1 - Math.abs(t) * 0.4) * 0.38 * Math.cos(t * Math.PI * 0.5);
        shoulderPoints.push(new THREE.Vector3(x, y, z));
      }
    }
    const shoulderGeom = new THREE.BufferGeometry().setFromPoints(shoulderPoints);
    const shoulderPointsMesh = new THREE.Points(shoulderGeom, new THREE.PointsMaterial({
      color: cyanColor,
      size: 0.042,
      transparent: true,
      opacity: 0.75,
      blending: THREE.AdditiveBlending,
    }));
    shoulderGroup.add(shoulderPointsMesh);

    modelHolder.add(shoulderGroup);
    partsMap.set("face_shoulders", {
      info: { id: "face_shoulders", name: "Biometric Collar Frame (Shoulders)", category: "avatar", isVisible: true },
      group: shoulderGroup,
      baseColor: cyanColor,
      center: new THREE.Vector3(0, 0.65, 0),
    });

    // --- PART 6: HOLOGRAPHIC DIAGNOSTICS HUD ---
    const hudGroup = new THREE.Group();
    hudGroup.name = "part_face_hud";

    // Side HUD bracket left
    const bracketL = makeGlowingMesh(new THREE.BoxGeometry(0.04, 1.2, 0.02), cyanColor, 2.0);
    bracketL.position.set(-1.45, 2.35, 0);
    hudGroup.add(bracketL);

    // Side HUD bracket right
    const bracketR = makeGlowingMesh(new THREE.BoxGeometry(0.04, 1.2, 0.02), cyanColor, 2.0);
    bracketR.position.set(1.45, 2.35, 0);
    hudGroup.add(bracketR);

    modelHolder.add(hudGroup);
    partsMap.set("face_hud", {
      info: { id: "face_hud", name: "Holographic Neural HUD Brackets", category: "hud", isVisible: true },
      group: hudGroup,
      baseColor: cyanColor,
      center: new THREE.Vector3(0, 2.35, 0),
    });

    // --- ANIMATION LOOP CALLBACK (Sonic ripples & organic pulse) ---
    animCallbacks.push((delta, time) => {
      // Sonic wave ripple animation
      for (let i = 0; i < numRings; i++) {
        const ring = rippleRings[i];
        const phase = ((time * 0.85 + i * (1.0 / numRings)) % 1.0);
        const scale = 1.0 + phase * 3.8;
        const opacity = Math.max(0, Math.sin(phase * Math.PI) * 0.8);
        ring.scale.set(scale, scale, 1.0);
        (ring.material as THREE.MeshBasicMaterial).opacity = opacity;
      }

      // Core pulsating breathing
      const corePulse = 1.0 + Math.sin(time * 5.0) * 0.06;
      coreSphere.scale.set(corePulse, corePulse, corePulse);

      // Subtle organic head micro-sway
      faceGroup.rotation.y = Math.sin(time * 0.8) * 0.035;
      faceGroup.rotation.x = Math.sin(time * 0.5) * 0.02;
      craniumGroup.rotation.y = faceGroup.rotation.y;
      haloRing.rotation.z = time * 0.3;
    });
  }

  // =========================================================================
  // MODEL: USER FACE (PERSONALIZED 3D BIOMETRIC HOLOGRAM + SONIC CORE)
  // =========================================================================
  let userFaceLivePose = { yaw: 0, pitch: 0, roll: 0 };
  let isSpeakingActive = false;
  let speechAudioLevel = 0;
  let cachedUserFaceData: { points: Array<{ x: number; y: number; z: number; r: number; g: number; b: number; tag: string }> } | null = null;

  function setSpeaking(speaking: boolean, audioLevel?: number): void {
    isSpeakingActive = speaking;
    speechAudioLevel = audioLevel ?? (speaking ? 1.0 : 0);
  }

  function buildUserFaceModel(): void {
    const userFaceRoot = new THREE.Group();
    userFaceRoot.name = "user_face_root";
    modelHolder.add(userFaceRoot);

    const cyanColor = currentColor || 0x00f0ff;
    const hairColor = 0x38bdf8;
    const beardColor = 0x0ea5e9;
    const amberColor = 0xffaa00;
    const orangeColor = 0xff6600;

    // Groups for interactive disassembler
    const skinGroup = new THREE.Group();
    const hairGroup = new THREE.Group();
    const beardGroup = new THREE.Group();
    const eyesGroup = new THREE.Group();
    const coreGroup = new THREE.Group();
    const hudGroup = new THREE.Group();

    userFaceRoot.add(skinGroup);
    userFaceRoot.add(hairGroup);
    userFaceRoot.add(beardGroup);
    userFaceRoot.add(eyesGroup);
    userFaceRoot.add(coreGroup);
    userFaceRoot.add(hudGroup);

    const skinPos: number[] = [];
    const hairPos: number[] = [];
    const beardPos: number[] = [];
    const eyesPos: number[] = [];
    const upperLipPos: number[] = [];
    const lowerLipPos: number[] = [];
    const jawBeardPos: number[] = [];

    const LIP_MID_Y = 1.91105;

    for (const pt of USER_FACE_POINTS) {
      const x = pt.x;
      const y = pt.y + 2.3;
      const z = pt.z;

      if (pt.tag === "hair") {
        hairPos.push(x, y, z);
      } else if (pt.tag === "lip") {
        if (y > LIP_MID_Y) {
          upperLipPos.push(x, y, z);
        } else {
          lowerLipPos.push(x, y, z);
        }
      } else if (pt.tag === "beard") {
        if (y <= LIP_MID_Y && y >= 1.35 && Math.abs(x) < 0.35) {
          jawBeardPos.push(x, y, z);
        } else {
          beardPos.push(x, y, z);
        }
      } else if (pt.tag === "eye" || pt.tag === "nose") {
        eyesPos.push(x, y, z);
      } else {
        skinPos.push(x, y, z);
      }
    }

    function createPointsMesh(posArray: number[], color: number, size = 0.036): THREE.Points {
      const geom = new THREE.BufferGeometry();
      geom.setAttribute("position", new THREE.Float32BufferAttribute(posArray, 3));
      const mat = new THREE.PointsMaterial({
        size,
        color,
        transparent: true,
        opacity: 0.88,
        blending: THREE.AdditiveBlending,
        depthWrite: false,
      });
      return new THREE.Points(geom, mat);
    }

    const skinPointsMesh = createPointsMesh(skinPos, cyanColor, 0.038);
    skinGroup.add(skinPointsMesh);

    const hairPointsMesh = createPointsMesh(hairPos, hairColor, 0.046);
    hairGroup.add(hairPointsMesh);

    const beardPointsMesh = createPointsMesh(beardPos, beardColor, 0.036);
    beardGroup.add(beardPointsMesh);

    const eyesPointsMesh = createPointsMesh(eyesPos, amberColor, 0.048);
    eyesGroup.add(eyesPointsMesh);

    // DEDICATED ARTICULATED MOUTH & VOCAL MATRIX GROUP
    const mouthGroup = new THREE.Group();
    mouthGroup.name = "part_user_mouth";
    userFaceRoot.add(mouthGroup);

    const lipMat = new THREE.PointsMaterial({
      size: 0.048,
      color: 0xff3b82,
      transparent: true,
      opacity: 0.98,
      blending: THREE.AdditiveBlending,
      depthWrite: false,
    });

    const lowerLipBase = new Float32Array(lowerLipPos);
    const lowerLipGeom = new THREE.BufferGeometry();
    const lowerLipAttr = new THREE.BufferAttribute(new Float32Array(lowerLipPos), 3);
    lowerLipGeom.setAttribute("position", lowerLipAttr);
    const lowerLipMesh = new THREE.Points(lowerLipGeom, lipMat);
    mouthGroup.add(lowerLipMesh);

    const upperLipBase = new Float32Array(upperLipPos);
    const upperLipGeom = new THREE.BufferGeometry();
    const upperLipAttr = new THREE.BufferAttribute(new Float32Array(upperLipPos), 3);
    upperLipGeom.setAttribute("position", upperLipAttr);
    const upperLipMesh = new THREE.Points(upperLipGeom, lipMat);
    mouthGroup.add(upperLipMesh);

    const jawBase = new Float32Array(jawBeardPos);
    const jawGeom = new THREE.BufferGeometry();
    const jawAttr = new THREE.BufferAttribute(new Float32Array(jawBeardPos), 3);
    jawGeom.setAttribute("position", jawAttr);
    const jawMat = new THREE.PointsMaterial({
      size: 0.038,
      color: beardColor,
      transparent: true,
      opacity: 0.92,
      blending: THREE.AdditiveBlending,
      depthWrite: false,
    });
    const jawMesh = new THREE.Points(jawGeom, jawMat);
    mouthGroup.add(jawMesh);

    // Volumetric Oral Resonance Vocal Glow
    const innerVocalGlow = new THREE.PointLight(0xff3b82, 0.0, 1.4);
    innerVocalGlow.position.set(0, 1.91, 0.72);
    mouthGroup.add(innerVocalGlow);

    partsMap.set("user_mouth", {
      info: { id: "user_mouth", name: "Articulated Cyber Lips & Vocal Matrix", category: "avatar", isVisible: true },
      group: mouthGroup,
      baseColor: 0xff3b82,
      center: new THREE.Vector3(0, 1.91, 0.9),
    });

    // Register parts for Trash Can Disassembler & Interaction
    partsMap.set("user_skin", {
      info: { id: "user_skin", name: "Face Contours & Cheekbones", category: "avatar", isVisible: true },
      group: skinGroup,
      baseColor: cyanColor,
      center: new THREE.Vector3(0, 2.3, 0.4),
    });

    partsMap.set("user_hair", {
      info: { id: "user_hair", name: "Wavy Hair Volume Cloud", category: "avatar", isVisible: true },
      group: hairGroup,
      baseColor: hairColor,
      center: new THREE.Vector3(0, 3.1, 0.2),
    });

    partsMap.set("user_beard", {
      info: { id: "user_beard", name: "Mustache & Trim Beard", category: "avatar", isVisible: true },
      group: beardGroup,
      baseColor: beardColor,
      center: new THREE.Vector3(0, 1.8, 0.35),
    });

    partsMap.set("user_eyes", {
      info: { id: "user_eyes", name: "Cybernetic Eyes & Nasal Ridge", category: "avatar", isVisible: true },
      group: eyesGroup,
      baseColor: amberColor,
      center: new THREE.Vector3(0, 2.4, 0.5),
    });

    // --- SONIC ENERGY REACTOR CORE ---
    const coreSphere = new THREE.Mesh(
      new THREE.SphereGeometry(0.24, 24, 24),
      new THREE.MeshBasicMaterial({
        color: orangeColor,
        wireframe: true,
        transparent: true,
        opacity: 0.9,
        blending: THREE.AdditiveBlending,
      })
    );
    coreSphere.position.set(0, 2.3, -0.05);
    coreGroup.add(coreSphere);

    // 4 expanding sonic concentric ripple rings
    const numRings = 4;
    const rippleRings: THREE.Mesh[] = [];
    for (let i = 0; i < numRings; i++) {
      const ringGeom = new THREE.RingGeometry(0.18, 0.22, 48);
      const ringMat = new THREE.MeshBasicMaterial({
        color: amberColor,
        side: THREE.DoubleSide,
        transparent: true,
        opacity: 0.75,
        blending: THREE.AdditiveBlending,
      });
      const ringMesh = new THREE.Mesh(ringGeom, ringMat);
      ringMesh.position.set(0, 2.3, 0.05);
      coreGroup.add(ringMesh);
      rippleRings.push(ringMesh);
    }

    partsMap.set("user_core", {
      info: { id: "user_core", name: "Sonic Energy Reactor Core (432Hz)", category: "avatar", isVisible: true },
      group: coreGroup,
      baseColor: orangeColor,
      center: new THREE.Vector3(0, 2.3, 0),
    });

    // --- HUD BRACKETS ---
    const bracketGeom = new THREE.BufferGeometry().setFromPoints([
      new THREE.Vector3(-0.35, 0.45, 0),
      new THREE.Vector3(-0.45, 0.45, 0),
      new THREE.Vector3(-0.45, -0.45, 0),
      new THREE.Vector3(-0.35, -0.45, 0),
    ]);
    const bracketMat = new THREE.LineBasicMaterial({
      color: cyanColor,
      transparent: true,
      opacity: 0.75,
      blending: THREE.AdditiveBlending,
    });
    const bracketL = new THREE.Line(bracketGeom, bracketMat);
    bracketL.position.set(-1.45, 2.3, 0);
    hudGroup.add(bracketL);

    const bracketR = new THREE.Line(bracketGeom.clone(), bracketMat);
    bracketR.rotation.y = Math.PI;
    bracketR.position.set(1.45, 2.3, 0);
    hudGroup.add(bracketR);

    partsMap.set("user_hud", {
      info: { id: "user_hud", name: "Biometric Targeting Lock Frame", category: "hud", isVisible: true },
      group: hudGroup,
      baseColor: cyanColor,
      center: new THREE.Vector3(0, 2.3, 0),
    });

    // --- ANIMATION LOOP ---
    let currentMouthOpen = 0;
    animCallbacks.push((delta, time) => {
      // Sonic wave ripples
      for (let i = 0; i < numRings; i++) {
        const ring = rippleRings[i];
        const phase = (time * 0.85 + i * (1.0 / numRings)) % 1.0;
        const scale = 1.0 + phase * 4.0;
        const opacity = Math.max(0, Math.sin(phase * Math.PI) * 0.85);
        ring.scale.set(scale, scale, 1.0);
        (ring.material as THREE.MeshBasicMaterial).opacity = opacity;
      }

      // Breathing core pulse with speech surge
      const speechCoreSurge = isSpeakingActive ? 0.32 : 0;
      const corePulse = 1.0 + Math.sin(time * 5.0) * 0.08 + speechCoreSurge;
      coreSphere.scale.set(corePulse, corePulse, corePulse);

      // REAL-TIME LIP-SYNC / MOUTH MOVEMENT ANIMATION ("VAI ASAYANUM")
      let targetMouthOpen = 0;
      if (isSpeakingActive) {
        const s1 = Math.sin(time * 18.0);
        const s2 = Math.sin(time * 11.5 + 0.7);
        const s3 = Math.sin(time * 27.0);
        const speechCadence = Math.max(0, s1 * 0.52 + s2 * 0.36 + s3 * 0.12);
        const amp = speechAudioLevel > 0 ? THREE.MathUtils.clamp(speechAudioLevel * 1.5, 0.5, 1.3) : 1.0;
        targetMouthOpen = speechCadence * 0.088 * amp;
      }
      currentMouthOpen = THREE.MathUtils.lerp(currentMouthOpen, targetMouthOpen, delta * 24.0);

      // Articulate Lower Lip (mouth opening down)
      const lowerArr = lowerLipAttr.array as Float32Array;
      for (let i = 0; i < lowerLipBase.length / 3; i++) {
        lowerArr[i * 3] = lowerLipBase[i * 3];
        lowerArr[i * 3 + 1] = lowerLipBase[i * 3 + 1] - currentMouthOpen;
        lowerArr[i * 3 + 2] = lowerLipBase[i * 3 + 2] + currentMouthOpen * 0.16;
      }
      lowerLipAttr.needsUpdate = true;

      // Articulate Upper Lip (slight upward expansion)
      const upperArr = upperLipAttr.array as Float32Array;
      for (let i = 0; i < upperLipBase.length / 3; i++) {
        upperArr[i * 3] = upperLipBase[i * 3];
        upperArr[i * 3 + 1] = upperLipBase[i * 3 + 1] + currentMouthOpen * 0.22;
        upperArr[i * 3 + 2] = upperLipBase[i * 3 + 2];
      }
      upperLipAttr.needsUpdate = true;

      // Articulate Lower Jaw and Chin Beard (drops in sync with mouth)
      const jawArr = jawAttr.array as Float32Array;
      for (let i = 0; i < jawBase.length / 3; i++) {
        const baseY = jawBase[i * 3 + 1];
        const distFromMouth = Math.abs(baseY - LIP_MID_Y);
        const falloff = Math.max(0, 1.0 - distFromMouth / 0.55);
        jawArr[i * 3] = jawBase[i * 3];
        jawArr[i * 3 + 1] = baseY - currentMouthOpen * 0.72 * falloff;
        jawArr[i * 3 + 2] = jawBase[i * 3 + 2];
      }
      jawAttr.needsUpdate = true;

      // Oral Resonance Vocal Glow
      if (innerVocalGlow) {
        innerVocalGlow.intensity = isSpeakingActive ? (currentMouthOpen * 50.0 + Math.sin(time * 20.0) * 0.6) : 0;
      }

      // STABLE FACE: Lock face completely stationary facing forward with ZERO auto-spin
      userFaceRoot.rotation.set(0, 0, 0);
    });
  }

  // =========================================================================
  // 12. CIRCULAR BLUE IRON MAN ARC REACTOR & TACTICAL RADAR HUD
  // =========================================================================
function createCyberHUDCard(title: string, lines: string[], accentHex: string): THREE.Group {
  const cardGroup = new THREE.Group();
  if (typeof document === "undefined") return cardGroup;

  const canvas = document.createElement("canvas");
  canvas.width = 512;
  canvas.height = 360;
  const ctx = canvas.getContext("2d");
  if (!ctx) return cardGroup;

  ctx.fillStyle = "rgba(5, 18, 30, 0.82)";
  ctx.fillRect(0, 0, 512, 360);

  ctx.strokeStyle = accentHex;
  ctx.lineWidth = 4;
  ctx.strokeRect(8, 8, 496, 344);

  ctx.fillStyle = accentHex;
  ctx.fillRect(8, 8, 32, 8);
  ctx.fillRect(8, 8, 8, 32);
  ctx.fillRect(472, 8, 32, 8);
  ctx.fillRect(496, 8, 8, 32);
  ctx.fillRect(8, 344, 32, 8);
  ctx.fillRect(8, 320, 8, 32);
  ctx.fillRect(472, 344, 32, 8);
  ctx.fillRect(496, 320, 8, 32);

  ctx.fillStyle = "rgba(0, 240, 255, 0.22)";
  ctx.fillRect(16, 16, 480, 50);

  ctx.fillStyle = "#ffffff";
  ctx.font = "bold 24px monospace";
  ctx.fillText(title, 28, 50);

  ctx.font = "18px monospace";
  ctx.fillStyle = "#00f0ff";
  lines.forEach((line, idx) => {
    ctx.fillText(line, 28, 105 + idx * 42);
  });

  const texture = new THREE.CanvasTexture(canvas);
  texture.minFilter = THREE.LinearFilter;
  const mat = new THREE.MeshBasicMaterial({
    map: texture,
    transparent: true,
    opacity: 0.95,
    side: THREE.DoubleSide,
    blending: THREE.AdditiveBlending,
  });
  const mesh = new THREE.Mesh(new THREE.PlaneGeometry(2.4, 1.7), mat);
  cardGroup.add(mesh);
  return cardGroup;
}

  function buildArcReactorModel() {
    const cyanColor = COLOR_CYAN;
    const goldColor = COLOR_GOLD;
    const whiteColor = COLOR_HOT_WHITE;
    const darkMetal = COLOR_DARK_METAL;

    const reactorCenter = new THREE.Vector3(0, 2.5, 0);

    // Master group for Arc Reactor HUD
    const arcHolder = new THREE.Group();
    arcHolder.position.copy(reactorCenter);
    modelHolder.add(arcHolder);

    // -----------------------------------------------------------------------
    // PART 1: CORE UNIBEAM / ARC REACTOR PALLADIUM CORE
    // -----------------------------------------------------------------------
    const coreGroup = new THREE.Group();
    coreGroup.name = "part_arc_core";

    // Inner Glowing Core Sphere
    const coreMat = new THREE.MeshStandardMaterial({
      color: 0x00ffff,
      emissive: 0x00f0ff,
      emissiveIntensity: 3.5,
      roughness: 0.1,
      metalness: 0.9,
    });
    const coreSphere = new THREE.Mesh(new THREE.SphereGeometry(0.5, 32, 32), coreMat);
    coreGroup.add(coreSphere);

    // Geometric Triangular / Octahedral Core Cage
    const octaGeom = new THREE.OctahedronGeometry(0.68, 1);
    const octaWire = new THREE.LineSegments(
      new THREE.WireframeGeometry(octaGeom),
      new THREE.LineBasicMaterial({
        color: whiteColor,
        transparent: true,
        opacity: 0.85,
        blending: THREE.AdditiveBlending,
      })
    );
    coreGroup.add(octaWire);

    // Central Point Light for realistic volumetric illumination
    const coreLight = new THREE.PointLight(0x00f0ff, 4.0, 14);
    coreGroup.add(coreLight);

    arcHolder.add(coreGroup);
    partsMap.set("arc_core", {
      info: { id: "arc_core", name: "Arc Reactor Palladium Core", category: "armor", isVisible: true },
      group: coreGroup,
      baseColor: cyanColor,
      center: reactorCenter.clone(),
    });

    // -----------------------------------------------------------------------
    // PART 2: 10 ELECTROMAGNETIC INDUCTION COILS (Radial Transformers)
    // -----------------------------------------------------------------------
    const coilsGroup = new THREE.Group();
    coilsGroup.name = "part_arc_coils";

    const numCoils = 10;
    const coilRadius = 1.15;
    for (let i = 0; i < numCoils; i++) {
      const angle = (i / numCoils) * Math.PI * 2;
      const coilUnit = new THREE.Group();
      coilUnit.position.set(Math.cos(angle) * coilRadius, Math.sin(angle) * coilRadius, 0);
      coilUnit.rotation.z = angle + Math.PI / 2;

      // Titanium base bracket
      const bracket = makeSolidMesh(
        new THREE.BoxGeometry(0.24, 0.44, 0.2),
        darkMetal,
        { metalness: 0.9, roughness: 0.2 }
      );
      coilUnit.add(bracket);

      // Copper / Gold Wound Coils
      const coilTorus = makeSolidMesh(
        new THREE.TorusGeometry(0.14, 0.05, 12, 24),
        goldColor,
        { metalness: 0.95, roughness: 0.15, isAccent: true }
      );
      coilTorus.position.z = 0.08;
      coilUnit.add(coilTorus);

      // Cyan Glowing Flux Rod
      const fluxRod = makeGlowingMesh(new THREE.CylinderGeometry(0.025, 0.025, 0.38, 8), cyanColor, 3.0);
      fluxRod.position.z = 0.08;
      coilUnit.add(fluxRod);

      coilsGroup.add(coilUnit);
    }

    arcHolder.add(coilsGroup);
    partsMap.set("arc_coils", {
      info: { id: "arc_coils", name: "Electromagnetic Induction Coils (x10)", category: "armor", isVisible: true },
      group: coilsGroup,
      baseColor: goldColor,
      center: reactorCenter.clone(),
    });

    // -----------------------------------------------------------------------
    // PART 3: MECHANICAL STATOR & TOOTHED CYBER GEAR RINGS
    // -----------------------------------------------------------------------
    const statorGroup = new THREE.Group();
    statorGroup.name = "part_arc_stator";

    // Toothed Gear Rim
    const gearBase = makeSolidMesh(
      new THREE.RingGeometry(1.55, 1.75, 48),
      darkMetal,
      { metalness: 0.85, roughness: 0.25 }
    );
    statorGroup.add(gearBase);

    // 24 Gear Cogs around stator
    const numTeeth = 24;
    for (let i = 0; i < numTeeth; i++) {
      const toothAngle = (i / numTeeth) * Math.PI * 2;
      const tooth = makeGlowingMesh(new THREE.BoxGeometry(0.08, 0.12, 0.14), cyanColor, 1.5);
      tooth.position.set(Math.cos(toothAngle) * 1.82, Math.sin(toothAngle) * 1.82, 0);
      tooth.rotation.z = toothAngle;
      statorGroup.add(tooth);
    }

    arcHolder.add(statorGroup);
    partsMap.set("arc_stator", {
      info: { id: "arc_stator", name: "Rotating Cyber Gear & Stator", category: "mech", isVisible: true },
      group: statorGroup,
      baseColor: darkMetal,
      center: reactorCenter.clone(),
    });

    // -----------------------------------------------------------------------
    // PART 4: 360° TACTICAL RADAR SCANNER & SWEEP ARM
    // -----------------------------------------------------------------------
    const radarGroup = new THREE.Group();
    radarGroup.name = "part_arc_radar";

    // Sweeping radar fan/sector (60 degree arc)
    const radarFanGeom = new THREE.CircleGeometry(2.35, 32, 0, Math.PI / 3);
    const radarFanMat = new THREE.MeshBasicMaterial({
      color: 0x00f0ff,
      transparent: true,
      opacity: 0.35,
      side: THREE.DoubleSide,
      blending: THREE.AdditiveBlending,
    });
    const radarFan = new THREE.Mesh(radarFanGeom, radarFanMat);
    radarGroup.add(radarFan);

    // Glowing Lead Radar Beam Line
    const radarLineGeom = new THREE.BufferGeometry().setFromPoints([
      new THREE.Vector3(0, 0, 0.02),
      new THREE.Vector3(2.35, 0, 0.02),
    ]);
    const radarLine = new THREE.Line(
      radarLineGeom,
      new THREE.LineBasicMaterial({
        color: whiteColor,
        linewidth: 3,
        blending: THREE.AdditiveBlending,
      })
    );
    radarGroup.add(radarLine);

    arcHolder.add(radarGroup);
    partsMap.set("arc_radar", {
      info: { id: "arc_radar", name: "360° Tactical Radar Scanner", category: "hud", isVisible: true },
      group: radarGroup,
      baseColor: cyanColor,
      center: reactorCenter.clone(),
    });

    // -----------------------------------------------------------------------
    // PART 5: CONCENTRIC HOLOGRAPHIC HUD COMPASS & DEGREE RINGS
    // -----------------------------------------------------------------------
    const hudRingsGroup = new THREE.Group();
    hudRingsGroup.name = "part_arc_hud_rings";

    // Outer Calibrated Compass Ring (Ticks)
    const compassGeom = new THREE.RingGeometry(2.38, 2.44, 96);
    const compassMat = new THREE.MeshBasicMaterial({
      color: cyanColor,
      transparent: true,
      opacity: 0.75,
      side: THREE.DoubleSide,
      blending: THREE.AdditiveBlending,
    });
    hudRingsGroup.add(new THREE.Mesh(compassGeom, compassMat));

    // Outer Dashed Concentric Track
    const outerDashedGeom = new THREE.RingGeometry(2.7, 2.72, 64);
    hudRingsGroup.add(new THREE.Mesh(outerDashedGeom, compassMat.clone()));

    // 8 Cardinal Node Markers (0, 45, 90, 135, 180, 225, 270, 315 deg)
    for (let i = 0; i < 8; i++) {
      const a = (i / 8) * Math.PI * 2;
      const marker = makeGlowingMesh(new THREE.BoxGeometry(0.12, 0.04, 0.06), i % 2 === 0 ? whiteColor : cyanColor, 2.0);
      marker.position.set(Math.cos(a) * 2.55, Math.sin(a) * 2.55, 0.02);
      marker.rotation.z = a;
      hudRingsGroup.add(marker);
    }

    arcHolder.add(hudRingsGroup);
    partsMap.set("arc_hud_rings", {
      info: { id: "arc_hud_rings", name: "Concentric Holographic HUD Rings", category: "hud", isVisible: true },
      group: hudRingsGroup,
      baseColor: cyanColor,
      center: reactorCenter.clone(),
    });

    // -----------------------------------------------------------------------
    // PART 6: 4 CORNER HUD TARGETING BRACKETS & RETICLES
    // -----------------------------------------------------------------------
    const reticlesGroup = new THREE.Group();
    reticlesGroup.name = "part_arc_reticles";

    const bracketRadius = 3.25;
    const bracketAngles = [Math.PI / 4, (3 * Math.PI) / 4, (5 * Math.PI) / 4, (7 * Math.PI) / 4];
    bracketAngles.forEach((angle) => {
      const bracketUnit = new THREE.Group();
      bracketUnit.position.set(Math.cos(angle) * bracketRadius, Math.sin(angle) * bracketRadius, 0);
      bracketUnit.rotation.z = angle + Math.PI / 4;

      // L-bracket lines
      const bGeom = new THREE.BufferGeometry().setFromPoints([
        new THREE.Vector3(-0.4, 0, 0),
        new THREE.Vector3(0, 0, 0),
        new THREE.Vector3(0, -0.4, 0),
      ]);
      const bLine = new THREE.Line(
        bGeom,
        new THREE.LineBasicMaterial({ color: cyanColor, linewidth: 2, blending: THREE.AdditiveBlending })
      );
      bracketUnit.add(bLine);

      // Target pip
      const pip = makeGlowingMesh(new THREE.SphereGeometry(0.04, 8, 8), whiteColor, 3.0);
      bracketUnit.add(pip);

      reticlesGroup.add(bracketUnit);
    });

    arcHolder.add(reticlesGroup);
    partsMap.set("arc_reticles", {
      info: { id: "arc_reticles", name: "Targeting Crosshairs & Reticles", category: "hud", isVisible: true },
      group: reticlesGroup,
      baseColor: cyanColor,
      center: reactorCenter.clone(),
    });

    // -----------------------------------------------------------------------
    // PART 7: AUDIO WAVEFORM & DYNAMIC FREQUENCY RINGS
    // -----------------------------------------------------------------------
    const waveformsGroup = new THREE.Group();
    waveformsGroup.name = "part_arc_waveforms";

    const numWaveBars = 48;
    const waveRadius = 2.05;
    const waveMeshes: THREE.Mesh[] = [];

    for (let i = 0; i < numWaveBars; i++) {
      const theta = (i / numWaveBars) * Math.PI * 2;
      const barGeom = new THREE.BoxGeometry(0.04, 0.25, 0.04);
      const barMat = new THREE.MeshBasicMaterial({
        color: cyanColor,
        transparent: true,
        opacity: 0.8,
        blending: THREE.AdditiveBlending,
      });
      const barMesh = new THREE.Mesh(barGeom, barMat);
      barMesh.position.set(Math.cos(theta) * waveRadius, Math.sin(theta) * waveRadius, 0.02);
      barMesh.rotation.z = theta;
      waveformsGroup.add(barMesh);
      waveMeshes.push(barMesh);
    }

    arcHolder.add(waveformsGroup);
    partsMap.set("arc_waveforms", {
      info: { id: "arc_waveforms", name: "Audio Waveform & Frequency Ring", category: "hud", isVisible: true },
      group: waveformsGroup,
      baseColor: cyanColor,
      center: reactorCenter.clone(),
    });

    // -----------------------------------------------------------------------
    // PART 8: FLOATING CYBER HUD TELEMETRY CARDS (Directly from video!)
    // -----------------------------------------------------------------------
// (createCyberHUDCard moved to module scope)

    // Left Telemetry Card (System Diagnostics & Energy)
    const leftCard = createCyberHUDCard(
      "[ SYSTEM DIAGNOSTICS ]",
      [
        "CORE TEMP: 37.4°C // NOMINAL",
        "POWER OUTPUT: 3.14 GJ/s",
        "PALLADIUM CORE: 100% PURITY",
        "STARK MARK VII: READY",
        "TELEMETRY: CHENNAI PRIME",
      ],
      "#00f0ff"
    );
    leftCard.position.set(-3.7, 0.2, 0.6);
    leftCard.rotation.y = 0.35;
    arcHolder.add(leftCard);

    partsMap.set("arc_telemetry_left", {
      info: { id: "arc_telemetry_left", name: "System Diagnostics & Energy Feed", category: "hud", isVisible: true },
      group: leftCard,
      baseColor: cyanColor,
      center: new THREE.Vector3(-3.7, 2.7, 0.6),
    });

    // Right Telemetry Card (Developer Agent & Radar Telemetry)
    const rightCard = createCyberHUDCard(
      "[ AUTONOMOUS RADAR ]",
      [
        "DEVELOPER AGENT: ENGAGED",
        "AI TASKING: AUTONOMOUS",
        "BUG MONITORING: ACTIVE",
        "TARGET LOCK: 360° SPHERE",
        "DEFENSE MATRIX: ONLINE",
      ],
      "#00f0ff"
    );
    rightCard.position.set(3.7, 0.2, 0.6);
    rightCard.rotation.y = -0.35;
    arcHolder.add(rightCard);

    partsMap.set("arc_telemetry_right", {
      info: { id: "arc_telemetry_right", name: "Developer Agent & Radar Telemetry", category: "hud", isVisible: true },
      group: rightCard,
      baseColor: cyanColor,
      center: new THREE.Vector3(3.7, 2.7, 0.6),
    });

    // -----------------------------------------------------------------------
    // DYNAMIC ANIMATIONS (Rotating Rings, Sweeping Radar, Pulsing Core)
    // -----------------------------------------------------------------------
    animCallbacks.push((delta, time) => {
      // 1. Core pulsing
      const corePulse = 1.0 + Math.sin(time * 3.8) * 0.06;
      coreSphere.scale.set(corePulse, corePulse, corePulse);
      octaWire.rotation.x = time * 0.4;
      octaWire.rotation.y = time * 0.6;

      // 2. Coils subtle clockwise rotation
      coilsGroup.rotation.z = time * 0.15;

      // 3. Stator mechanical gear counterclockwise rotation
      statorGroup.rotation.z = -time * 0.45;

      // 4. Tactical Radar continuous high-speed sweep
      radarGroup.rotation.z = time * 2.2;

      // 5. Outer HUD Compass Rings subtle oscillation
      hudRingsGroup.rotation.z = Math.sin(time * 0.5) * 0.12;

      // 6. Audio Waveform Bar Modulation
      for (let i = 0; i < waveMeshes.length; i++) {
        const mesh = waveMeshes[i];
        const barScaleY = 0.6 + Math.sin(time * 8 + i * 0.8) * 0.5;
        mesh.scale.set(1.0, Math.max(0.2, barScaleY), 1.0);
      }

      // 7. Subtle floating hover on telemetry cards
      leftCard.position.y = 0.2 + Math.sin(time * 1.5) * 0.08;
      rightCard.position.y = 0.2 + Math.cos(time * 1.5) * 0.08;
    });
  }

  // =========================================================================
  // 13. TONY STARK INVERTED MOBIUS STRIP QUANTUM SIMULATION (Avengers: Endgame)
  // =========================================================================
  function buildMobiusStripModel() {
    const cyanColor = COLOR_CYAN;
    const goldColor = COLOR_GOLD;
    const whiteColor = COLOR_HOT_WHITE;
    const emeraldColor = 0x00ff88;

    const simCenter = new THREE.Vector3(0, 2.5, 0);

    const mobiusHolder = new THREE.Group();
    mobiusHolder.position.copy(simCenter);
    modelHolder.add(mobiusHolder);

    // -----------------------------------------------------------------------
    // PART 1: INVERTED MOBIUS STRIP PARAMETRIC RIBBON
    // -----------------------------------------------------------------------
    const mobiusGroup = new THREE.Group();
    mobiusGroup.name = "part_mobius_ribbon";

    const uSegments = 160;
    const vSegments = 18;
    const radius = 2.1;
    const width = 0.95;

    const vertices: number[] = [];
    const indices: number[] = [];
    const uvs: number[] = [];

    // Parametric coordinates generation for Inverted Mobius Strip
    for (let i = 0; i <= uSegments; i++) {
      const u = (i / uSegments) * Math.PI * 2;
      for (let j = 0; j <= vSegments; j++) {
        const v = -width / 2 + (j / vSegments) * width;

        // Inverted Mobius Strip equation (Inverted coordinate phase for time dilation simulation)
        const x = (radius + v * Math.cos(u / 2)) * Math.cos(u);
        const y = (radius + v * Math.cos(u / 2)) * Math.sin(u);
        const z = -v * Math.sin(u / 2); // Inverted phase

        vertices.push(x, y, z);
        uvs.push(i / uSegments, j / vSegments);
      }
    }

    for (let i = 0; i < uSegments; i++) {
      for (let j = 0; j < vSegments; j++) {
        const a = i * (vSegments + 1) + j;
        const b = (i + 1) * (vSegments + 1) + j;
        const c = (i + 1) * (vSegments + 1) + (j + 1);
        const d = i * (vSegments + 1) + (j + 1);

        indices.push(a, b, d);
        indices.push(b, c, d);
      }
    }

    const mobiusGeom = new THREE.BufferGeometry();
    mobiusGeom.setAttribute("position", new THREE.Float32BufferAttribute(vertices, 3));
    mobiusGeom.setAttribute("uv", new THREE.Float32BufferAttribute(uvs, 2));
    mobiusGeom.setIndex(indices);
    mobiusGeom.computeVertexNormals();

    // Translucent Sci-Fi Quantum Glass Mesh
    const glassMesh = makeBlueprintMesh(mobiusGeom, 0x02162b, cyanColor, {
      opacity: 0.32,
      metalness: 0.92,
      roughness: 0.08,
      edgeThreshold: 14,
      showFineWire: true,
      isAccent: true,
    });
    mobiusGroup.add(glassMesh);

    mobiusHolder.add(mobiusGroup);
    partsMap.set("mobius_ribbon", {
      info: { id: "mobius_ribbon", name: "Inverted Mobius Strip Ribbon", category: "hud", isVisible: true },
      group: mobiusGroup,
      baseColor: cyanColor,
      center: simCenter.clone(),
    });

    // -----------------------------------------------------------------------
    // PART 2: QUANTUM SINGULARITY CORE & EIGENVALUE ANCHOR
    // -----------------------------------------------------------------------
    const coreGroup = new THREE.Group();
    coreGroup.name = "part_mobius_core";

    const singularityMat = new THREE.MeshStandardMaterial({
      color: 0x00f0ff,
      emissive: 0x00f0ff,
      emissiveIntensity: 4.0,
      roughness: 0.1,
      metalness: 0.95,
    });
    const singularitySphere = new THREE.Mesh(new THREE.SphereGeometry(0.35, 32, 32), singularityMat);
    coreGroup.add(singularitySphere);

    // Quantum Field Rings around Core
    const coreOctaGeom = new THREE.IcosahedronGeometry(0.55, 1);
    const coreOctaWire = new THREE.LineSegments(
      new THREE.WireframeGeometry(coreOctaGeom),
      new THREE.LineBasicMaterial({
        color: emeraldColor,
        transparent: true,
        opacity: 0.85,
        blending: THREE.AdditiveBlending,
      })
    );
    coreGroup.add(coreOctaWire);

    // Glowing core volumetric light
    const coreLight = new THREE.PointLight(0x00f0ff, 4.5, 16);
    coreGroup.add(coreLight);

    mobiusHolder.add(coreGroup);
    partsMap.set("mobius_core", {
      info: { id: "mobius_core", name: "Quantum Singularity Core", category: "armor", isVisible: true },
      group: coreGroup,
      baseColor: cyanColor,
      center: simCenter.clone(),
    });

    // -----------------------------------------------------------------------
    // PART 3: ORBITING PARTICLE SPECTRUM DE-COM STREAM
    // -----------------------------------------------------------------------
    const particleGroup = new THREE.Group();
    particleGroup.name = "part_mobius_particles";

    const particleCount = 280;
    const particleU = new Float32Array(particleCount);
    const particleV = new Float32Array(particleCount);
    const particleSpeed = new Float32Array(particleCount);
    const particlePositions = new Float32Array(particleCount * 3);
    const particleColors = new Float32Array(particleCount * 3);

    for (let i = 0; i < particleCount; i++) {
      particleU[i] = Math.random() * Math.PI * 2;
      particleV[i] = (Math.random() - 0.5) * width * 0.85;
      particleSpeed[i] = 0.6 + Math.random() * 0.9;

      const u = particleU[i];
      const v = particleV[i];
      particlePositions[i * 3] = (radius + v * Math.cos(u / 2)) * Math.cos(u);
      particlePositions[i * 3 + 1] = (radius + v * Math.cos(u / 2)) * Math.sin(u);
      particlePositions[i * 3 + 2] = -v * Math.sin(u / 2);

      // Alternate between Stark Cyan and Quantum Gold
      if (Math.random() > 0.3) {
        particleColors[i * 3] = 0.0;
        particleColors[i * 3 + 1] = 0.95;
        particleColors[i * 3 + 2] = 1.0;
      } else {
        particleColors[i * 3] = 1.0;
        particleColors[i * 3 + 1] = 0.85;
        particleColors[i * 3 + 2] = 0.1;
      }
    }

    const particleGeom = new THREE.BufferGeometry();
    particleGeom.setAttribute("position", new THREE.BufferAttribute(particlePositions, 3));
    particleGeom.setAttribute("color", new THREE.BufferAttribute(particleColors, 3));

    const particleMat = new THREE.PointsMaterial({
      size: 0.065,
      vertexColors: true,
      transparent: true,
      opacity: 0.95,
      blending: THREE.AdditiveBlending,
    });
    const particlePoints = new THREE.Points(particleGeom, particleMat);
    particleGroup.add(particlePoints);

    mobiusHolder.add(particleGroup);
    partsMap.set("mobius_particles", {
      info: { id: "mobius_particles", name: "Particle Spectrum De-Com Stream", category: "hud", isVisible: true },
      group: particleGroup,
      baseColor: emeraldColor,
      center: simCenter.clone(),
    });

    // -----------------------------------------------------------------------
    // PART 4: APPLE VISION PRO SPATIAL HUD TELEMETRY CARDS (Direct from scene!)
    // -----------------------------------------------------------------------
    // Left Telemetry Card (Physics & Math Model)
    const leftCard = createCyberHUDCard(
      "[ TIME TRAVEL SIMULATION ]",
      [
        "TOPOLOGY: INVERTED MOBIUS STRIP",
        "EIGENVALUES: [-0.732, +1.414, 0.998]",
        "SPECTRAL DE-COM: STABLE (4.88 THz)",
        "QUANTUM FLUCTUATION: 0.0013%",
        "TEMPORAL DRIFT: ZERO ERROR",
      ],
      "#00f0ff"
    );
    leftCard.position.set(-3.6, 0.2, 0.5);
    leftCard.rotation.y = 0.38;
    mobiusHolder.add(leftCard);

    partsMap.set("mobius_telemetry_left", {
      info: { id: "mobius_telemetry_left", name: "Simulation Equations & Eigenvalues", category: "hud", isVisible: true },
      group: leftCard,
      baseColor: cyanColor,
      center: new THREE.Vector3(-3.6, 2.7, 0.5),
    });

    // Right Telemetry Card (Tony Stark "MODEL SUCCESSFUL" Display)
    const rightCard = createCyberHUDCard(
      "[ SIMULATION CONVERGENCE ]",
      [
        "STATUS: MODEL SUCCESSFUL",
        "CONVERGENCE RATE: 99.987%",
        "GPS MATRIX: SYNCHRONIZED",
        "QUANTUM TUNNEL: UNLOCKED",
        "STARK TIME ENGINE: READY",
      ],
      "#00ff88"
    );
    rightCard.position.set(3.6, 0.2, 0.5);
    rightCard.rotation.y = -0.38;
    mobiusHolder.add(rightCard);

    partsMap.set("mobius_telemetry_right", {
      info: { id: "mobius_telemetry_right", name: "Convergence & Model Success Card", category: "hud", isVisible: true },
      group: rightCard,
      baseColor: emeraldColor,
      center: new THREE.Vector3(3.6, 2.7, 0.5),
    });

    // -----------------------------------------------------------------------
    // PART 5: DYNAMIC ANIMATIONS (Twisting Mobius Precession, Flowing Particles, Pulsing Singularity)
    // -----------------------------------------------------------------------
    animCallbacks.push((delta, time) => {
      // 1. Mobius Strip Ribbon smooth precession & multi-axis rotation
      mobiusGroup.rotation.y = time * 0.45;
      mobiusGroup.rotation.x = Math.sin(time * 0.6) * 0.15;
      mobiusGroup.rotation.z = Math.cos(time * 0.4) * 0.12;

      // 2. Singularity Core breathing pulse
      const coreScale = 1.0 + Math.sin(time * 4.5) * 0.08;
      singularitySphere.scale.set(coreScale, coreScale, coreScale);
      coreOctaWire.rotation.x = time * 0.8;
      coreOctaWire.rotation.y = time * 1.2;

      // 3. Streaming Quantum Particles along the Inverted Mobius Strip
      const posAttr = particleGeom.attributes.position;
      const posArray = posAttr.array as Float32Array;

      for (let i = 0; i < particleCount; i++) {
        particleU[i] = (particleU[i] + delta * particleSpeed[i]) % (Math.PI * 2);
        const u = particleU[i];
        const v = particleV[i];

        // Apply Mobius parametric equation
        const px = (radius + v * Math.cos(u / 2)) * Math.cos(u);
        const py = (radius + v * Math.cos(u / 2)) * Math.sin(u);
        const pz = -v * Math.sin(u / 2);

        posArray[i * 3] = px;
        posArray[i * 3 + 1] = py;
        posArray[i * 3 + 2] = pz;
      }
      posAttr.needsUpdate = true;
      particleGroup.rotation.copy(mobiusGroup.rotation);

      // 4. Subtle spatial float on telemetry cards
      leftCard.position.y = 0.2 + Math.sin(time * 1.4) * 0.08;
      rightCard.position.y = 0.2 + Math.cos(time * 1.4) * 0.08;
    });
  }

  // =========================================================================
  // 14. STARLIGHT PARTICLE PORTRAIT & DEVELOPER PORTFOLIO (From WhatsApp Video)
  // =========================================================================
  function buildStarlightFaceModel() {
    const starlightRoot = new THREE.Group();
    starlightRoot.name = "starlight_face_root";
    modelHolder.add(starlightRoot);

    const cyanColor = COLOR_CYAN;
    const silverColor = 0xe2e8f0;
    const starlightBlue = 0x38bdf8;
    const pureWhite = 0xffffff;

    // Groups for interactive disassembler
    const facePointsGroup = new THREE.Group();
    const starfieldGroup = new THREE.Group();
    const bannerGroup = new THREE.Group();

    starlightRoot.add(starfieldGroup);
    starlightRoot.add(facePointsGroup);
    starlightRoot.add(bannerGroup);

    // 1. EXTRACTED 3D PARTICLES FROM VIDEO
    const count = STARLIGHT_FACE_POINTS.length;
    const targetPositions = new Float32Array(count * 3);
    const currentPositions = new Float32Array(count * 3);
    const colors = new Float32Array(count * 3);
    const startOffsets = new Float32Array(count * 3);

    for (let i = 0; i < count; i++) {
      const pt = STARLIGHT_FACE_POINTS[i];
      targetPositions[i * 3] = pt.x;
      targetPositions[i * 3 + 1] = pt.y;
      targetPositions[i * 3 + 2] = pt.z;

      // Dispersed start positions (stars in space)
      const disperseDist = 4.0 + Math.random() * 5.0;
      const angle = Math.random() * Math.PI * 2;
      const phi = (Math.random() - 0.5) * Math.PI;
      startOffsets[i * 3] = Math.cos(phi) * Math.cos(angle) * disperseDist;
      startOffsets[i * 3 + 1] = 2.4 + Math.sin(phi) * disperseDist;
      startOffsets[i * 3 + 2] = Math.cos(phi) * Math.sin(angle) * disperseDist;

      // Start initially at dispersed positions
      currentPositions[i * 3] = startOffsets[i * 3];
      currentPositions[i * 3 + 1] = startOffsets[i * 3 + 1];
      currentPositions[i * 3 + 2] = startOffsets[i * 3 + 2];

      // Particle colors matching video's glistening starlight
      const normR = pt.r / 255.0;
      const normG = pt.g / 255.0;
      const normB = pt.b / 255.0;
      colors[i * 3] = Math.min(1.0, normR * 0.4 + 0.6);
      colors[i * 3 + 1] = Math.min(1.0, normG * 0.4 + 0.75);
      colors[i * 3 + 2] = Math.min(1.0, normB * 0.4 + 0.95);
    }

    const faceGeom = new THREE.BufferGeometry();
    faceGeom.setAttribute("position", new THREE.BufferAttribute(currentPositions, 3));
    faceGeom.setAttribute("color", new THREE.BufferAttribute(colors, 3));

    const faceMat = new THREE.PointsMaterial({
      size: 0.052,
      vertexColors: true,
      transparent: true,
      opacity: 0.96,
      blending: THREE.AdditiveBlending,
      depthWrite: false,
    });
    const facePointsMesh = new THREE.Points(faceGeom, faceMat);
    facePointsGroup.add(facePointsMesh);

    partsMap.set("starlight_portrait", {
      info: { id: "starlight_portrait", name: "Starlight Particle Portrait (Video Face)", category: "avatar", isVisible: true },
      group: facePointsGroup,
      baseColor: starlightBlue,
      center: new THREE.Vector3(0, 2.3, 0.2),
    });

    // 2. SURROUNDING DEEP SPACE STARFIELD GALAXY
    const starCount = 450;
    const starPositions = new Float32Array(starCount * 3);
    const starColors = new Float32Array(starCount * 3);
    for (let i = 0; i < starCount; i++) {
      starPositions[i * 3] = (Math.random() - 0.5) * 14.0;
      starPositions[i * 3 + 1] = 0.5 + Math.random() * 5.0;
      starPositions[i * 3 + 2] = (Math.random() - 0.5) * 10.0;

      const starBrightness = 0.4 + Math.random() * 0.6;
      starColors[i * 3] = starBrightness * 0.8;
      starColors[i * 3 + 1] = starBrightness * 0.9;
      starColors[i * 3 + 2] = starBrightness;
    }
    const starGeom = new THREE.BufferGeometry();
    starGeom.setAttribute("position", new THREE.BufferAttribute(starPositions, 3));
    starGeom.setAttribute("color", new THREE.BufferAttribute(starColors, 3));
    const starMat = new THREE.PointsMaterial({
      size: 0.038,
      vertexColors: true,
      transparent: true,
      opacity: 0.8,
      blending: THREE.AdditiveBlending,
      depthWrite: false,
    });
    const starMesh = new THREE.Points(starGeom, starMat);
    starfieldGroup.add(starMesh);

    partsMap.set("starlight_galaxy", {
      info: { id: "starlight_galaxy", name: "Deep Space Ambient Starfield", category: "hud", isVisible: true },
      group: starfieldGroup,
      baseColor: pureWhite,
      center: new THREE.Vector3(0, 2.5, 0),
    });

    // 3. FLOATING KINETIC 3D TYPOGRAPHY / HUD CARDS
    const bannerCard = createCyberHUDCard(
      "[ DEVELOPER PORTFOLIO ANIMATION ]",
      [
        "PORTFOLIO // HASIBUL HASAN",
        "STACK: REACT NATIVE & ADVANCED AI",
        "SYSTEM: JULIE PERSONAL AI CORE",
        "PARTICLE FORMATION: ASSEMBLED (2,274 PTS)",
        "TELEMETRY: QUANTUM STARLIGHT OK",
      ],
      "#38bdf8"
    );
    bannerCard.position.set(0, 0.9, 0.45);
    bannerCard.scale.set(0.95, 0.95, 0.95);
    bannerGroup.add(bannerCard);

    partsMap.set("starlight_banner", {
      info: { id: "starlight_banner", name: "Kinetic Developer Portfolio HUD Banner", category: "hud", isVisible: true },
      group: bannerGroup,
      baseColor: cyanColor,
      center: new THREE.Vector3(0, 0.9, 0.45),
    });

    // Central volumetric glow light
    const starlightLight = new THREE.PointLight(0x38bdf8, 3.5, 12);
    starlightLight.position.set(0, 2.3, 0.6);
    starlightRoot.add(starlightLight);

    // 4. ANIMATION LOOP (Particles Assembly, Breathing, Starfield Precession)
    let assembleProgress = 0;
    animCallbacks.push((delta, time) => {
      // Smooth particle convergence / assembly animation
      if (assembleProgress < 1.0) {
        assembleProgress = Math.min(1.0, assembleProgress + delta * 0.85);
      }
      const ease = 1 - Math.pow(1 - assembleProgress, 3);

      const posAttr = faceGeom.attributes.position;
      const posArr = posAttr.array as Float32Array;
      for (let i = 0; i < count; i++) {
        const tx = targetPositions[i * 3];
        const ty = targetPositions[i * 3 + 1];
        const tz = targetPositions[i * 3 + 2];

        const sx = startOffsets[i * 3];
        const sy = startOffsets[i * 3 + 1];
        const sz = startOffsets[i * 3 + 2];

        // Subtle breathing & twinkle wobble
        const wobble = Math.sin(time * 3.0 + i * 0.1) * 0.015;

        posArr[i * 3] = sx + (tx - sx) * ease;
        posArr[i * 3 + 1] = sy + (ty - sy) * ease + wobble;
        posArr[i * 3 + 2] = sz + (tz - sz) * ease + wobble;
      }
      posAttr.needsUpdate = true;

      // Slow organic starfield rotation
      starfieldGroup.rotation.y = time * 0.06;

      // Face locked completely stable facing forward
      facePointsGroup.rotation.set(0, 0, 0);

      // Real-time starlight face mouth animation when speaking
      if (isSpeakingActive) {
        const sMouth = (Math.sin(time * 18.0) * 0.5 + 0.5) * 0.062;
        for (let i = 0; i < count; i++) {
          const ty = targetPositions[i * 3 + 1];
          const tx = targetPositions[i * 3];
          if (ty >= 1.68 && ty <= 2.15 && Math.abs(tx) < 0.28) {
            const falloff = Math.max(0, 1.0 - Math.abs(ty - 1.9) / 0.25);
            posArr[i * 3 + 1] -= sMouth * falloff;
          }
        }
      }

      // Banner hover
      bannerCard.position.y = 0.9 + Math.sin(time * 1.5) * 0.05;
    });
  }

  // =========================================================================
  // LOAD & SWITCH MODEL
  // =========================================================================
  function clearActiveModel(): void {
    while (modelHolder.children.length > 0) {
      const child = modelHolder.children[0];
      modelHolder.remove(child);
      child.traverse((c) => {
        if (c instanceof THREE.Mesh) {
          c.geometry.dispose();
          if (Array.isArray(c.material)) {
            c.material.forEach((m) => m.dispose());
          } else {
            c.material.dispose();
          }
        }
      });
    }
    partsMap.clear();
    animCallbacks.length = 0;
    selectedPartId = null;
  }


  // =======================================================================
  // MODEL: HOLOGRAPHIC 3D EARTH GLOBE (Interactive Dot-Matrix Coordinate Globe)
  // =======================================================================
  function buildHologramGlobeModel() {
    const cyanColor = COLOR_CYAN;
    const neonPurple = 0x8a2be2;
    const hotWhite = COLOR_HOT_WHITE;
    const globeCenter = new THREE.Vector3(0, 2.5, 0);

    const globeHolder = new THREE.Group();
    globeHolder.position.copy(globeCenter);
    modelHolder.add(globeHolder);

    // 1. Earth Wireframe Sphere
    const sphereGroup = new THREE.Group();
    const sphereGeo = new THREE.SphereGeometry(1.65, 32, 24);
    const sphereMat = new THREE.MeshBasicMaterial({
      color: cyanColor,
      wireframe: true,
      transparent: true,
      opacity: 0.35,
    });
    const globeMesh = new THREE.Mesh(sphereGeo, sphereMat);
    sphereGroup.add(globeMesh);
    globeHolder.add(sphereGroup);

    partsMap.set("globe_wireframe", {
      info: { id: "globe_wireframe", name: "Holographic Earth Coordinate Mesh", category: "hud", isVisible: true },
      group: sphereGroup,
      baseColor: cyanColor,
      center: globeCenter.clone(),
    });

    // 2. Continental Cluster Points
    const pointsGroup = new THREE.Group();
    const pointsCount = 800;
    const posArray = new Float32Array(pointsCount * 3);
    for (let i = 0; i < pointsCount; i++) {
      const u = Math.random();
      const v = Math.random();
      const theta = u * 2.0 * Math.PI;
      const phi = Math.acos(2.0 * v - 1.0);
      const r = 1.67;
      posArray[i * 3] = r * Math.sin(phi) * Math.cos(theta);
      posArray[i * 3 + 1] = r * Math.sin(phi) * Math.sin(theta);
      posArray[i * 3 + 2] = r * Math.cos(phi);
    }
    const pointsGeo = new THREE.BufferGeometry();
    pointsGeo.setAttribute("position", new THREE.BufferAttribute(posArray, 3));
    const pointsMat = new THREE.PointsMaterial({
      color: cyanColor,
      size: 0.045,
      transparent: true,
      opacity: 0.9,
    });
    const landPoints = new THREE.Points(pointsGeo, pointsMat);
    pointsGroup.add(landPoints);
    globeHolder.add(pointsGroup);

    partsMap.set("globe_nodes", {
      info: { id: "globe_nodes", name: "Orbital Telemetry Ground Stations", category: "hud", isVisible: true },
      group: pointsGroup,
      baseColor: cyanColor,
      center: globeCenter.clone(),
    });

    // 3. Central Energy Core
    const coreGroup = new THREE.Group();
    const coreGeo = new THREE.IcosahedronGeometry(0.75, 2);
    const coreMat = new THREE.MeshBasicMaterial({
      color: hotWhite,
      wireframe: true,
      transparent: true,
      opacity: 0.75,
    });
    const coreMesh = new THREE.Mesh(coreGeo, coreMat);
    coreGroup.add(coreMesh);
    globeHolder.add(coreGroup);

    partsMap.set("globe_core", {
      info: { id: "globe_core", name: "Zero-Point Gravitational Core", category: "hud", isVisible: true },
      group: coreGroup,
      baseColor: hotWhite,
      center: globeCenter.clone(),
    });

    // 4. Primary Orbital Track (Equatorial Ring)
    const ringGroup1 = new THREE.Group();
    const ringGeo1 = new THREE.TorusGeometry(2.35, 0.02, 16, 72);
    const ringMat1 = new THREE.MeshBasicMaterial({
      color: cyanColor,
      transparent: true,
      opacity: 0.8,
    });
    const ring1 = new THREE.Mesh(ringGeo1, ringMat1);
    ring1.rotation.x = Math.PI / 3;
    ring1.rotation.y = Math.PI / 6;
    ringGroup1.add(ring1);
    globeHolder.add(ringGroup1);

    partsMap.set("globe_equator", {
      info: { id: "globe_equator", name: "Geostationary Telemetry Ring", category: "hud", isVisible: true },
      group: ringGroup1,
      baseColor: cyanColor,
      center: globeCenter.clone(),
    });

    // 5. Polar Inclined Ring
    const ringGroup2 = new THREE.Group();
    const ringGeo2 = new THREE.TorusGeometry(2.55, 0.015, 16, 72);
    const ringMat2 = new THREE.MeshBasicMaterial({
      color: neonPurple,
      transparent: true,
      opacity: 0.7,
    });
    const ring2 = new THREE.Mesh(ringGeo2, ringMat2);
    ring2.rotation.x = -Math.PI / 4;
    ring2.rotation.z = Math.PI / 4;
    ringGroup2.add(ring2);
    globeHolder.add(ringGroup2);

    partsMap.set("globe_polar", {
      info: { id: "globe_polar", name: "Polar Deep-Space Sensor Orbit", category: "hud", isVisible: true },
      group: ringGroup2,
      baseColor: neonPurple,
      center: globeCenter.clone(),
    });
  }

  function loadModel(modelType: HologramModelType): HologramPartInfo[] {
    clearActiveModel();
    currentModelType = modelType;

    switch (modelType) {
      case "starlight_face":
        buildStarlightFaceModel();
        break;
      case "earth_globe":
        buildHologramGlobeModel();
        break;
      case "mobius_strip":
        buildMobiusStripModel();
        break;
      case "arc_reactor":
        buildArcReactorModel();
        break;
      case "user_face":
        buildUserFaceModel();
        break;
      case "humanoid":
        buildHumanoidModel();
        break;
      case "ironman":
        buildIronManModel();
        break;
      case "car":
        buildSportsCarModel();
        break;
      case "sword":
        buildKatanaModel();
        break;
      case "spaceship":
        buildStarfighterModel();
        break;
      case "mech":
        buildBattleMechModel();
        break;
      case "drone":
        buildDroneModel();
        break;
      case "jet":
        buildJetModel();
        break;
      case "satellite":
        buildSatelliteModel();
        break;
      case "tower":
        buildTowerModel();
        break;
      default:
        buildHumanoidModel();
        break;
    }

    setThemeColor(currentColor);
    initPartBaseTransforms();
    explodeFactor = 0;
    targetExplodeFactor = 0;
    return getParts();
  }

  function initPartBaseTransforms() {
    const modelCenter = new THREE.Vector3();
    let partCount = 0;
    partsMap.forEach((entry) => {
      modelCenter.add(entry.center);
      partCount++;
    });
    if (partCount > 0) modelCenter.divideScalar(partCount);

    partsMap.forEach((entry) => {
      entry.basePos = entry.group.position.clone();
      const dir = entry.center.clone().sub(modelCenter);
      if (dir.lengthSq() < 0.001) {
        dir.set(0, 0.5, 0.5);
      }
      dir.normalize();
      entry.explodeDir = dir;
    });
  }

  function explodeParts(factor: number): void {
    targetExplodeFactor = Math.max(0, Math.min(2.5, factor));
  }

  function toggleExplode(): boolean {
    if (targetExplodeFactor > 0.05) {
      targetExplodeFactor = 0;
      return false;
    } else {
      targetExplodeFactor = 1.0;
      return true;
    }
  }

  function isExploded(): boolean {
    return targetExplodeFactor > 0.05 || explodeFactor > 0.05;
  }

  // Initial load
  loadModel("car");

  // =========================================================================
  // API IMPLEMENTATION
  // =========================================================================
  function getParts(): HologramPartInfo[] {
    return Array.from(partsMap.values()).map((p) => ({ ...p.info }));
  }

  function getCurrentModelType(): HologramModelType {
    return currentModelType;
  }

  function highlightPart(id: string | null) {
    partsMap.forEach((entry, partId) => {
      const isSel = partId === id;
      entry.group.traverse((child) => {
        if (child instanceof THREE.LineSegments) {
          const mat = child.material as THREE.LineBasicMaterial;
          mat.color.setHex(isSel ? COLOR_HOT_WHITE : entry.baseColor);
          mat.opacity = isSel ? 1.0 : 0.5;
        } else if (child instanceof THREE.Mesh) {
          if (child.material instanceof THREE.MeshStandardMaterial) {
            if (isSel) {
              child.material.emissive.setHex(COLOR_CYAN);
              child.material.emissiveIntensity = 0.8;
            } else if (!child.userData.isAccent) {
              child.material.emissive.setHex(0x000000);
              child.material.emissiveIntensity = 0.0;
            }
          }
        }
      });
    });
  }

  function selectPart(id: string | null): HologramPartInfo | null {
    if (!id || !partsMap.has(id)) {
      selectedPartId = null;
      highlightPart(null);
      return null;
    }
    selectedPartId = id;
    highlightPart(id);
    return partsMap.get(id)!.info;
  }

  function getSelectedPart(): HologramPartInfo | null {
    if (!selectedPartId || !partsMap.has(selectedPartId)) return null;
    return partsMap.get(selectedPartId)!.info;
  }

  function removePart(id: string): HologramPartInfo | null {
    const entry = partsMap.get(id);
    if (!entry || !entry.info.isVisible) return null;

    entry.info.isVisible = false;
    entry.group.visible = false;
    spawnDisintegration(entry.center, entry.baseColor);

    if (selectedPartId === id) {
      selectedPartId = null;
      highlightPart(null);
    }
    return entry.info;
  }

  function removeSelectedPart(): HologramPartInfo | null {
    if (!selectedPartId) return null;
    return removePart(selectedPartId);
  }

  function removePartByName(query: string): HologramPartInfo | null {
    const q = query.toLowerCase().trim();
    for (const [id, entry] of partsMap.entries()) {
      if (
        id.toLowerCase().includes(q) ||
        entry.info.name.toLowerCase().includes(q)
      ) {
        if (entry.info.isVisible) {
          return removePart(id);
        }
      }
    }
    // Common aliases
    for (const [id, entry] of partsMap.entries()) {
      if (
        (q.includes("wheel") && id.includes("wheel")) ||
        (q.includes("wing") && id.includes("wing")) ||
        (q.includes("engine") && (id.includes("engine") || id.includes("exhaust"))) ||
        (q.includes("cockpit") && id.includes("cockpit")) ||
        (q.includes("head") && (id.includes("head") || id.includes("helmet"))) ||
        (q.includes("arm") && id.includes("arm")) ||
        (q.includes("leg") && id.includes("leg")) ||
        (q.includes("blade") && id.includes("blade")) ||
        (q.includes("chassis") && id.includes("chassis"))
      ) {
        if (entry.info.isVisible) {
          return removePart(id);
        }
      }
    }
    return null;
  }

  function restorePart(id: string): HologramPartInfo | null {
    const entry = partsMap.get(id);
    if (!entry) return null;
    entry.info.isVisible = true;
    entry.group.visible = true;
    spawnDisintegration(entry.center, COLOR_CYAN);
    return entry.info;
  }

  function resetAllParts(): void {
    targetExplodeFactor = 0;
    explodeFactor = 0;
    partsMap.forEach((entry) => {
      entry.info.isVisible = true;
      entry.group.visible = true;
      if (entry.basePos) {
        entry.group.position.copy(entry.basePos);
      }
    });
    selectedPartId = null;
    highlightPart(null);
  }

  function checkIntersection(raycaster: THREE.Raycaster): string | null {
    for (const [id, entry] of partsMap.entries()) {
      if (!entry.info.isVisible) continue;
      const hits = raycaster.intersectObjects(entry.group.children, true);
      if (hits.length > 0) {
        return id;
      }
    }
    return null;
  }

  function setThemeColor(colorHex: number): void {
    currentColor = colorHex;
    partsMap.forEach((entry) => {
      if (entry.info.category !== "hud") {
        entry.baseColor = colorHex;
        entry.group.traverse((c) => {
          if (c instanceof THREE.Mesh && c.material instanceof THREE.MeshStandardMaterial) {
            if (!c.userData.isAccent) {
              c.material.color.setHex(colorHex);
            }
          } else if (c instanceof THREE.LineSegments && c.material instanceof THREE.LineBasicMaterial) {
            if (!c.userData.isAccent) {
              c.material.color.setHex(colorHex);
            }
          }
        });
      }
    });
    highlightPart(selectedPartId);
  }

  function update(delta: number, time: number): void {
    // Smooth exploded CAD parts lerp
    if (Math.abs(explodeFactor - targetExplodeFactor) > 0.001) {
      explodeFactor += (targetExplodeFactor - explodeFactor) * Math.min(1, delta * 6.5);
      partsMap.forEach((entry) => {
        if (!entry.basePos || !entry.explodeDir) return;
        const offset = entry.explodeDir.clone().multiplyScalar(explodeFactor * 1.8);
        entry.group.position.copy(entry.basePos).add(offset);
      });
    }

    // Execute active animation callbacks (e.g. spinning rotors)
    animCallbacks.forEach((cb) => cb(delta, time));

    // Pulse selected part
    if (selectedPartId && partsMap.has(selectedPartId)) {
      const entry = partsMap.get(selectedPartId)!;
      const pulse = 0.5 + Math.sin(time * 6) * 0.4;
      entry.group.traverse((c) => {
        if (c instanceof THREE.LineSegments) {
          (c.material as THREE.LineBasicMaterial).opacity = pulse;
        }
      });
    }

    // Upward holographic disintegration sparks
    for (let i = activeParticles.length - 1; i >= 0; i--) {
      const p = activeParticles[i];
      p.life += delta;
      const progress = p.life / p.maxLife;

      if (progress >= 1) {
        scene.remove(p.mesh);
        p.mesh.geometry.dispose();
        (p.mesh.material as THREE.Material).dispose();
        activeParticles.splice(i, 1);
        continue;
      }

      const posAttr = p.mesh.geometry.getAttribute("position") as THREE.BufferAttribute;
      const positions = posAttr.array as Float32Array;

      for (let j = 0; j < p.velocities.length; j++) {
        positions[j * 3] += p.velocities[j].x * delta;
        positions[j * 3 + 1] += p.velocities[j].y * delta;
        positions[j * 3 + 2] += p.velocities[j].z * delta;
      }
      posAttr.needsUpdate = true;
      (p.mesh.material as THREE.PointsMaterial).opacity = 1 - progress;
    }
  }

  function updateLiveFaceLandmarks(landmarks: any[]): void {
    if (!landmarks || landmarks.length === 0) return;
    const nose = landmarks[1];
    const leftEye = landmarks[33];
    const rightEye = landmarks[263];
    const forehead = landmarks[10];
    const chin = landmarks[152];

    if (nose && leftEye && rightEye && forehead && chin) {
      const eyeMidX = (leftEye.x + rightEye.x) / 2;
      const yaw = -(nose.x - eyeMidX) * 4.2;

      const faceMidY = (forehead.y + chin.y) / 2;
      const pitch = (nose.y - faceMidY) * 3.4;

      const roll = (rightEye.y - leftEye.y) * 2.2;

      userFaceLivePose.yaw = yaw;
      userFaceLivePose.pitch = pitch;
      userFaceLivePose.roll = roll;
    }
  }

  function dispose(): void {
    clearActiveModel();
    scene.remove(rootGroup);
    activeParticles.forEach((p) => {
      scene.remove(p.mesh);
      p.mesh.geometry.dispose();
      (p.mesh.material as THREE.Material).dispose();
    });
    activeParticles.length = 0;
  }

  function customizeCar(options: CarCustomizationOptions) {
    if (options.singleSeater !== undefined) {
      carCustomOptions.singleSeater = options.singleSeater;
    }
    if (options.silencers !== undefined) {
      carCustomOptions.silencers = options.silencers;
    }
    if (options.scale !== undefined) {
      carCustomOptions.scale = options.scale;
    }
    if (options.widebody !== undefined) {
      carCustomOptions.widebody = options.widebody;
    }

    if (currentModelType === "car") {
      loadModel("car");
    }

    const tags: string[] = [];
    if (carCustomOptions.singleSeater) tags.push("Single-Seater Monoposto Cockpit");
    if (carCustomOptions.silencers) tags.push(`${carCustomOptions.silencers.toUpperCase()} Silencers`);
    if (carCustomOptions.widebody) tags.push("Widebody High-Downforce Stance");
    else if (carCustomOptions.scale && carCustomOptions.scale > 1.0) tags.push(`Scaled ${carCustomOptions.scale}x Larger`);

    return {
      success: true,
      message: `CAD Customization Applied: ${tags.join(" + ")}`,
      config: { ...carCustomOptions },
    };
  }

  function getCarConfig(): CarCustomizationOptions {
    return { ...carCustomOptions };
  }

  scene.add(rootGroup);

  return {
    group: rootGroup,
    update,
    getParts,
    getCurrentModelType,
    loadModel,
    selectPart,
    getSelectedPart,
    removePart,
    removeSelectedPart,
    removePartByName,
    restorePart,
    resetAllParts,
    explodeParts,
    toggleExplode,
    isExploded,
    checkIntersection,
    setThemeColor,
    updateLiveFaceLandmarks,
    setSpeaking,
    customizeCar,
    getCarConfig,
    dispose,
  };
}

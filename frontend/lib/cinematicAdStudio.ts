/**
 * Cinematic Ad Studio & Generative Vision Commercial Engine
 * (Inspired by Video 5: "Jarvis, take a screenshot... create a cinematic ad.")
 */

export interface CinematicAdScene {
  shotNumber: number;
  shotType: string;
  visualDescription: string;
  cameraMovement: string;
  lightingAndVFX: string;
}

export interface CinematicAdCampaign {
  productName: string;
  category: string;
  campaignHeadline: string;
  voiceoverScriptEn: string;
  voiceoverScriptTa: string;
  soundDesignCues: string[];
  scenes: CinematicAdScene[];
  posterImageUrl?: string;
  videoUrl?: string;
}

export function generateFallbackCinematicAd(
  productName = "Aura Citrus Spark Energy Soda"
): CinematicAdCampaign {
  return {
    productName,
    category: "Beverage / High-End Refreshment",
    campaignHeadline: "UNLEASH THE SPARKLING THRILL. STAY AHEAD.",
    voiceoverScriptEn:
      "Some thirst for ordinary. Others ignite the surge. Pure botanical citrus, pressurized to perfection. Drink the future. Drink Aura.",
    voiceoverScriptTa:
      "சிலர் தாகத்திற்கு குடிக்கிறார்கள். ஆனால் வெற்றியாளர்கள் தீயை மூட்டுகிறார்கள். புதிய எலுமிச்சை எனர்ஜி, துல்லியமான சுவை. எதிர்காலத்தை சுவையுங்கள்.",
    soundDesignCues: [
      "0.0s: Deep sub-bass 40Hz riser sweep",
      "0.8s: High-pressure aluminum can tab snap & carbonation fizz",
      "1.5s: Reverse crystal chime riser into bass drop",
      "2.8s: Cinematic brass horn crescendo & ambient water droplet splash",
    ],
    scenes: [
      {
        shotNumber: 1,
        shotType: "Ultra-Macro Probe Lens (1000 FPS)",
        visualDescription:
          "Chilled condensation droplets beads shimmering along the golden-yellow aluminum rim.",
        cameraMovement: "Slow orbital push-in tracking a singular rolling water droplet.",
        lightingAndVFX: "Subtle cyan-orange volumetric rim backlight with prism flares.",
      },
      {
        shotNumber: 2,
        shotType: "Explosive Fluid Dynamics",
        visualDescription:
          "High-pressure amber citrus liquid geyser bursting in zero gravity around the floating can.",
        cameraMovement: "Rapid speed ramp from extreme slow-mo into snap-zoom.",
        lightingAndVFX: "Bright spotlight highlights on sparkling carbonated bubbles.",
      },
      {
        shotNumber: 3,
        shotType: "Dynamic Perspective Hero Shot",
        visualDescription:
          "The beverage can slams down onto wet black obsidian glass with frost mist radiating outward.",
        cameraMovement: "Low-angle tilted Dutch angle whip-pan.",
        lightingAndVFX: "Dramatic cybernetic fog, Stark industrial neon reflections.",
      },
      {
        shotNumber: 4,
        shotType: "Title Card & Packshot Lockup",
        visualDescription:
          "Full product centered in glorious golden glow with glowing neon logo typography.",
        cameraMovement: "Smooth cinematic dolly out with golden sparkle particulates.",
        lightingAndVFX: "High-contrast rim glow with radiant bloom highlights.",
      },
    ],
  };
}

"use client";

import dynamic from "next/dynamic";

const JarvisOrb = dynamic(() => import("@/components/JarvisOrb"), {
  ssr: false,
  loading: () => (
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
  ),
});

export default function Home() {
  return <JarvisOrb />;
}

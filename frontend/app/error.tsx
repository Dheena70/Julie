"use client";

import { useEffect } from "react";

export default function Error({
  error,
  reset,
}: {
  error: Error & { digest?: string };
  reset: () => void;
}) {
  useEffect(() => {
    console.error("Ultron Client Runtime Error:", error);
  }, [error]);

  return (
    <div
      style={{
        display: "flex",
        flexDirection: "column",
        alignItems: "center",
        justifyContent: "center",
        height: "100vh",
        backgroundColor: "#05070a",
        color: "#00f0ff",
        fontFamily: "'Courier New', Courier, monospace",
        textAlign: "center",
        padding: "24px",
      }}
    >
      <div
        style={{
          width: "64px",
          height: "64px",
          borderRadius: "50%",
          border: "2px solid #ff3366",
          display: "flex",
          alignItems: "center",
          justifyContent: "center",
          color: "#ff3366",
          marginBottom: "20px",
          boxShadow: "0 0 20px rgba(255, 51, 102, 0.4)",
        }}
      >
        <svg width="30" height="30" viewBox="0 0 24 24" fill="none" stroke="#ff3366" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
          <path d="m21.73 18-8-14a2 2 0 0 0-3.48 0l-8 14A2 2 0 0 0 4 21h16a2 2 0 0 0 1.73-3Z" />
          <line x1="12" y1="9" x2="12" y2="13" />
          <line x1="12" y1="17" x2="12.01" y2="17" />
        </svg>
      </div>
      <h2 style={{ fontSize: "22px", letterSpacing: "2px", marginBottom: "10px", color: "#ffffff" }}>
        SYSTEM SUBSYSTEM REBOOT REQUIRED
      </h2>
      <p style={{ color: "#8a99ad", maxWidth: "480px", marginBottom: "24px", fontSize: "14px" }}>
        An interface glitch was caught safely: {error.message || "Unknown error"}
      </p>
      <button
        onClick={() => reset()}
        style={{
          padding: "10px 24px",
          backgroundColor: "#00f0ff",
          color: "#05070a",
          border: "none",
          borderRadius: "6px",
          fontWeight: "bold",
          fontSize: "14px",
          cursor: "pointer",
          letterSpacing: "1px",
          boxShadow: "0 0 15px rgba(0, 240, 255, 0.4)",
        }}
      >
        RE-INITIALIZE INTERFACE
      </button>
    </div>
  );
}

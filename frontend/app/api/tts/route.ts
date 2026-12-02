import { NextRequest, NextResponse } from "next/server";
import { execFile } from "node:child_process";
import { promisify } from "node:util";
import fs from "node:fs/promises";
import path from "node:path";
import os from "node:os";

const execFileAsync = promisify(execFile);

// =====================================================
// NATIVE MULTILINGUAL NEURAL TTS ENDPOINT
// Provides 100% human native pronunciation for:
// - Tamil (ta) - Native Unicode + Tanglish Phonetic Transliteration
// - Hindi (hi) - Devanagari + Hinglish Phonetic Transliteration
// - Malayalam (ml)
// - Kannada (kn)
// - Telugu (te)
// - English (en)
// =====================================================

export const dynamic = "force-dynamic";

// In-memory cache for audio buffers so repeat phrases are instant (<5ms)
const audioCache = new Map<string, Buffer>();

// High-frequency Tanglish -> Tamil Phonetic dictionary
const TANGLISH_TO_TAMIL: Record<string, string> = {
  naan: "நான்",
  nan: "நான்",
  nalla: "நல்லா",
  nallaa: "நல்லா",
  irukken: "இருக்கேன்",
  irukkiren: "இருக்கிறேன்",
  irukirean: "இருக்கிறேன்",
  irukka: "இருக்க",
  irukkiya: "இருக்கியா",
  irukiya: "இருக்கியா",
  irukkinga: "இருக்கீங்க",
  irukkeenga: "இருக்கீங்க",
  irukkeengala: "இருக்கீங்களா",
  irukangala: "இருக்காங்களா",
  boss: "பாஸ்",
  baas: "பாஸ்",
  sir: "சார்",
  vanakkam: "வணக்கம்",
  vannakam: "வணக்கம்",
  eppadi: "எப்படி",
  epdi: "எப்படி",
  enna: "என்ன",
  ethu: "எது",
  enga: "எங்க",
  enge: "எங்கே",
  pannu: "பண்ணு",
  panna: "பண்ண",
  panra: "பண்ற",
  pandra: "பண்ற",
  panniduvom: "பண்ணிடுவோம்",
  pannunga: "பண்ணுங்க",
  sollu: "சொல்லு",
  sollunga: "சொல்லுங்க",
  sonna: "சொன்னா",
  solren: "சொல்றேன்",
  kandippa: "கண்டிப்பா",
  kandippaga: "கண்டிப்பாக",
  sari: "சரி",
  seri: "சரி",
  romba: "ரொம்ப",
  enakku: "எனக்கு",
  ungalukku: "உங்களுக்கு",
  unakku: "உனக்கு",
  venum: "வேணும்",
  vendaam: "வேண்டாம்",
  vendam: "வேண்டாம்",
  udhavi: "உதவி",
  senjidalam: "செஞ்சிடலாம்",
  senjidalaam: "செஞ்சிடலாம்",
  mudiyum: "முடியும்",
  mudiyathu: "முடியாது",
  illai: "இல்லை",
  illa: "இல்ல",
  aama: "ஆமா",
  aamam: "ஆமாம்",
  aachu: "ஆச்சு",
  aayiduchu: "ஆயிடுச்சு",
  thalaiva: "தலைவா",
  machi: "மச்சி",
  nanba: "நண்பா",
  pesu: "பேசு",
  pesuren: "பேசுகிறேன்",
  pesunga: "பேசுங்க",
  vaanga: "வாங்க",
  ponga: "போங்க",
  podu: "போடு",
  saapda: "சாப்பிட",
  saaptiya: "சாப்டியா",
  saaptingala: "சாப்டீங்களா",
  puriyum: "புரியும்",
  puriyala: "புரியல",
  theriyum: "தெரியும்",
  theriyala: "தெரியல",
  ippo: "இப்போ",
  iniku: "இன்னிக்கு",
  naalaiki: "நாளைக்கு",
  kedu: "கேளு",
  kelu: "கேளு",
  anupu: "அனுப்பு",
  anupunga: "அனுப்புங்க",
  message: "மெசேஜ்",
  msg: "மெசேஜ்",
  dinesh: "தினேஷ்",
  rajaram: "ராஜாராம்",
  gayathri: "காயத்ரி",
  aravind: "அரவிந்த்",
  vinith: "வினித்",
  jarvis: "ஜார்விஸ்",
  ultron: "அல்ட்ரான்",
};

// High-frequency Hinglish -> Hindi Devanagari dictionary
const HINGLISH_TO_HINDI: Record<string, string> = {
  namaste: "नमस्ते",
  namaskar: "नमस्कार",
  kaise: "कैसे",
  kaisa: "कैसा",
  kaisi: "कैसी",
  ho: "हो",
  hain: "हैं",
  hai: "है",
  hoon: "हूँ",
  hu: "हूँ",
  theek: "ठीक",
  thik: "ठीक",
  aap: "आप",
  tum: "तुम",
  main: "मैं",
  hum: "हम",
  kya: "क्या",
  kyu: "क्यों",
  kab: "कब",
  kahan: "कहाँ",
  batao: "बताओ",
  bolo: "बोलो",
  boliye: "बोलिए",
  madad: "मदद",
  sahayata: "सहायता",
  karunga: "करूँगा",
  karungi: "करूँगी",
  karenge: "करेंगे",
  karo: "करो",
  karna: "करना",
  achha: "अच्छा",
  badhiya: "बढ़िया",
  shukriya: "शुक्रिया",
  dhanyawad: "धन्यवाद",
  bhai: "भाई",
  dost: "दोस्त",
  boss: "बॉस",
  bilkul: "बिल्कुल",
  zaroor: "ज़रूर",
  zarur: "ज़रूर",
  jarvis: "जार्विस",
  ultron: "अल्ट्रॉन",
};

// Transliterate Tanglish words to Tamil Unicode so Google TTS produces 100% native Tamil pronunciation
function transliterateTanglishToTamil(text: string): string {
  // If already pure Tamil Unicode, return as is
  if (/[\u0B80-\u0BFF]/.test(text) && !/[a-zA-Z]/.test(text)) {
    return text;
  }
  return text.replace(/\b([a-zA-Z]+)\b/g, (match) => {
    const lower = match.toLowerCase();
    return TANGLISH_TO_TAMIL[lower] || match;
  });
}

// Transliterate Hinglish words to Hindi Devanagari
function transliterateHinglishToHindi(text: string): string {
  if (/[\u0900-\u097F]/.test(text) && !/[a-zA-Z]/.test(text)) {
    return text;
  }
  return text.replace(/\b([a-zA-Z]+)\b/g, (match) => {
    const lower = match.toLowerCase();
    return HINGLISH_TO_HINDI[lower] || match;
  });
}

// Comprehensive Omnilingual Language Detection from Unicode scripts and characteristic vocabulary
function detectLanguage(text: string, fallbackLang: string = "ta"): string {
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
  if (/[\u3040-\u30ff]/.test(text)) return "ja"; // Japanese (Hiragana / Katakana)
  if (/[\uAC00-\uD7AF]/.test(text)) return "ko"; // Korean (Hangul)
  if (/[\u4E00-\u9FFF]/.test(text)) return "zh-CN"; // Chinese (Hanzi)

  // 3. Cyrillic Script
  if (/[\u0400-\u04FF]/.test(text)) return "ru"; // Russian

  // 4. Thai Script
  if (/[\u0E00-\u0E7F]/.test(text)) return "th"; // Thai

  // 5. Greek Script
  if (/[\u0370-\u03FF]/.test(text)) return "el"; // Greek

  // 6. Latin-based European & Colloquial Language Detection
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

  return fallbackLang || "en";
}

// Clean text for speech synthesis
function cleanTextForTTS(raw: string): string {
  return raw
    .replace(/!\[.*?\]\(.*?\)/g, "")
    .replace(/\[ACTION:[^\]]+\]/g, "")
    .replace(/\[(.*?)\]\(.*?\)/g, "$1")
    .replace(/[*_~`#>]/g, "")
    .replace(/https?:\/\/\S+/g, "")
    .replace(/C:\\[^\s]+/g, "")
    .replace(/[{}\[\]()"]/g, "")
    .replace(/\s+/g, " ")
    .trim();
}

// Split into sentences / natural phrases up to 180 characters for Google TTS
// DO NOT split on commas, colons, or semicolons so sentences flow with 100% natural prosody!
function chunkText(text: string, maxLen: number = 180): string[] {
  const chunks: string[] = [];
  // Split on sentence boundaries: period, question mark, exclamation, newline, danda
  const sentences = text.split(/(?<=[.!?\n।])/g);

  for (const s of sentences) {
    const trimmed = s.trim();
    if (!trimmed) continue;

    if (trimmed.length <= maxLen) {
      chunks.push(trimmed);
    } else {
      // If a single sentence exceeds maxLen, split on word boundaries
      const words = trimmed.split(" ");
      let current = "";
      for (const w of words) {
        if ((current + " " + w).trim().length <= maxLen) {
          current = (current + " " + w).trim();
        } else {
          if (current) chunks.push(current);
          current = w;
        }
      }
      if (current) chunks.push(current);
    }
  }

  return chunks.length > 0 ? chunks : [text.slice(0, maxLen)];
}

async function fetchEdgeTTSChunk(chunk: string, lang: string): Promise<Buffer | null> {
  const tmpFile = path.join(os.tmpdir(), `tts_${Date.now()}_${Math.random().toString(36).slice(2, 6)}.mp3`);
  try {
    let voice = "en-GB-RyanNeural";
    if (lang === "ta") {
      voice = "ta-IN-ValluvarNeural";
    } else if (lang === "hi") {
      voice = "hi-IN-MadhurNeural";
    } else if (lang === "ml") {
      voice = "ml-IN-MidhunNeural";
    } else if (lang === "kn") {
      voice = "kn-IN-GaganNeural";
    } else if (lang === "te") {
      voice = "te-IN-MohanNeural";
    }

    await execFileAsync("edge-tts", ["--voice", voice, "--text", chunk, "--write-media", tmpFile], {
      timeout: 8000,
    });

    const buf = await fs.readFile(tmpFile);
    try { await fs.unlink(tmpFile); } catch {}
    if (buf && buf.length > 200) {
      return buf;
    }
  } catch (err) {
    try { await fs.unlink(tmpFile); } catch {}
  }
  return null;
}

// Fetch single chunk using high-quality neural TTS (Edge RyanNeural) with fallback
async function fetchTTSChunk(chunk: string, lang: string): Promise<Buffer> {
  const targetLang = (lang || "en").trim().toLowerCase();

  // 1. Try neural Edge-TTS (British RyanNeural Jarvis voice)
  try {
    const edgeBuf = await fetchEdgeTTSChunk(chunk, targetLang);
    if (edgeBuf) return edgeBuf;
  } catch {}

  // 2. Fallback to Google TTS
  const url = `https://translate.google.com/translate_tts?ie=UTF-8&q=${encodeURIComponent(chunk)}&tl=${targetLang}&client=tw-ob`;
  const res = await fetch(url, {
    headers: {
      "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36",
      "Referer": "https://translate.google.com/",
    },
    signal: AbortSignal.timeout(6000),
  });

  if (!res.ok) {
    throw new Error(`Google TTS returned ${res.status} for lang ${targetLang}`);
  }

  const arrayBuf = await res.arrayBuffer();
  return Buffer.from(arrayBuf);
}

export async function GET(req: NextRequest) {
  try {
    const { searchParams } = new URL(req.url);
    const rawText = searchParams.get("text") || "";
    let lang = searchParams.get("lang") || "";

    let clean = cleanTextForTTS(rawText);
    if (!clean) {
      return new NextResponse("Empty text provided", { status: 400 });
    }

    // Auto-detect language if not explicitly provided
    if (!lang || lang === "auto") {
      lang = detectLanguage(clean, "en");
    } else {
      lang = lang.split("-")[0].toLowerCase();
      // If requested lang is "ta" but text has NO Tamil script characters (pure Tanglish/English),
      // route to "en" so Google TTS doesn't mangle Latin characters into stuttered Tamil phonetics!
      if (lang === "ta" && !/[\u0B80-\u0BFF]/.test(clean)) {
        lang = "en";
      }
    }

    // If pure Tamil Unicode is detected in text, ensure lang is "ta"
    if (/[\u0B80-\u0BFF]/.test(clean)) {
      lang = "ta";
    }

    const cacheKey = `${lang}:${clean}`;
    if (audioCache.has(cacheKey)) {
      const cached = audioCache.get(cacheKey)!;
      return new Response(new Uint8Array(cached), {
        status: 200,
        headers: {
          "Content-Type": "audio/mpeg",
          "Content-Length": cached.length.toString(),
          "Cache-Control": "public, max-age=86400, immutable",
          "X-TTS-Lang": lang,
        },
      });
    }

    const chunks = chunkText(clean);
    const audioBuffers: Buffer[] = [];

    for (const chunk of chunks) {
      try {
        const buf = await fetchTTSChunk(chunk, lang);
        audioBuffers.push(buf);
      } catch (err) {
        console.warn(`TTS chunk failed for [${chunk}]:`, err);
      }
    }

    if (audioBuffers.length === 0) {
      return new Response("TTS generation failed", { status: 502 });
    }

    const fullAudio = Buffer.concat(audioBuffers);

    // Cache if under 2MB
    if (fullAudio.length < 2 * 1024 * 1024) {
      audioCache.set(cacheKey, fullAudio);
      if (audioCache.size > 200) {
        const firstKey = audioCache.keys().next().value;
        if (firstKey) audioCache.delete(firstKey);
      }
    }

    return new Response(new Uint8Array(fullAudio), {
      status: 200,
      headers: {
        "Content-Type": "audio/mpeg",
        "Content-Length": fullAudio.length.toString(),
        "Cache-Control": "public, max-age=86400, immutable",
        "X-TTS-Lang": lang,
      },
    });
  } catch (error) {
    console.error("TTS Route Error:", error);
    return new NextResponse("Internal TTS error", { status: 500 });
  }
}

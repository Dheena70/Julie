const chatWindow = document.getElementById('chatWindow');
const chatForm = document.getElementById('chatForm');
const messageInput = document.getElementById('messageInput');
const botStatus = document.getElementById('botStatus');
const themeToggle = document.getElementById('themeToggle');
const clearBtn = document.getElementById('clearBtn');
const welcomeTime = document.getElementById('welcomeTime');
const voiceIndicator = document.getElementById('voiceIndicator');
const autoListenToggle = document.getElementById('autoListenToggle');
const startVoiceChatBtn = document.getElementById('startVoiceChatBtn');
const voiceToggle = document.getElementById('voiceToggle');
const voiceIcon = document.getElementById('voiceIcon');
const micBtn = document.getElementById('micBtn');
const queuePanel = document.getElementById('queuePanel');
const queueList = document.getElementById('queueList');
const queueCount = document.getElementById('queueCount');
const clearQueueBtn = document.getElementById('clearQueueBtn');

// --- Attachment Elements & State ---
const attachBtn = document.getElementById('attachBtn');
const attachMenu = document.getElementById('attachMenu');
const fileInput = document.getElementById('fileInput');
const attachmentPreviewBar = document.getElementById('attachmentPreviewBar');
const attachmentChipsList = document.getElementById('attachmentChipsList');
const lightboxModal = document.getElementById('lightboxModal');
const lightboxImg = document.getElementById('lightboxImg');
const lightboxCaption = document.getElementById('lightboxCaption');
const lightboxClose = document.getElementById('lightboxClose');
const lightboxBackdrop = document.getElementById('lightboxBackdrop');
let pendingAttachments = []; // Array of { id, name, size, type, isImage, isPdf, isText, dataUrl, base64, textContent }

// --- Command Execution & Queue State ---
let isExecuting = false;
const taskQueue = []; // Array of { id, text, isVoice, attachments }
function getSessionId() {
  let id = localStorage.getItem('chatbot_session_id');
  if (!id) {
    id = (crypto.randomUUID ? crypto.randomUUID() : 'session-' + Date.now() + '-' + Math.random());
    localStorage.setItem('chatbot_session_id', id);
  }
  return id;
}
let sessionId = getSessionId();

// --- Time formatting helper ---
function getTimeString() {
  const d = new Date();
  return d.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
}

// --- Theme (dark/light) ---
function applyTheme(theme) {
  document.body.classList.toggle('light', theme === 'light');
}
function initTheme() {
  const saved = localStorage.getItem('chatbot_theme') || 'dark';
  applyTheme(saved);
}
themeToggle.addEventListener('click', () => {
  const isLight = document.body.classList.contains('light');
  const next = isLight ? 'dark' : 'light';
  applyTheme(next);
  localStorage.setItem('chatbot_theme', next);
});
initTheme();

// --- API endpoint base ---
const API_BASE = window.location.protocol === 'file:' ? 'http://localhost:5000' : '';

// --- Health check: reflect status & auto-reconnect ---
let isServerOnline = false;
async function checkHealth() {
  try {
    const res = await fetch(API_BASE + '/api/health', { cache: 'no-store' });
    if (!res.ok) throw new Error('Status ' + res.status);
    const data = await res.json();
    isServerOnline = true;
    if (data.aiEnabled) {
      botStatus.innerHTML = '<span class="dot"></span>Online — Laptop Control Active';
    } else {
      botStatus.innerHTML = '<span class="dot"></span>Online — Rule-based Demo';
    }
  } catch (err) {
    isServerOnline = false;
    botStatus.innerHTML = '<span class="dot offline"></span>Offline — server unreachable';
  }
}
checkHealth();
setInterval(checkHealth, 3000);

// --- Message persistence (localStorage) ---
const HISTORY_KEY = 'jarvis_chat_history_v2';
let chatHistory = [];

function loadHistory() {
  try {
    const data = localStorage.getItem(HISTORY_KEY);
    return data ? JSON.parse(data) : [];
  } catch (e) {
    return [];
  }
}

function saveHistory() {
  try {
    localStorage.setItem(HISTORY_KEY, JSON.stringify(chatHistory));
  } catch (e) {
    console.warn("Storage error:", e);
  }
}

function appendHistory(text, sender, actionExecuted, time, attachments) {
  chatHistory.push({
    text,
    sender,
    actionExecuted: actionExecuted || null,
    time: time || getTimeString(),
    attachments: (attachments && attachments.length > 0) ? attachments.map(a => ({
      name: a.name,
      size: a.size,
      type: a.type,
      isImage: !!a.isImage,
      isPdf: !!a.isPdf,
      thumb: a.isImage && a.dataUrl && a.dataUrl.length < 60000 ? a.dataUrl : null
    })) : null
  });
  // Cap history to 100 messages to prevent excessive storage
  if (chatHistory.length > 100) chatHistory.shift();
  saveHistory();
}

// --- Voice settings & state ---
let voiceEnabled = localStorage.getItem('jarvis_voice') !== 'false';
let continuousVoiceMode = localStorage.getItem('jarvis_continuous_voice') === 'true';

function updateVoiceIcon() {
  if (!voiceIcon || !voiceToggle) return;
  if (voiceEnabled) {
    voiceIcon.innerHTML = '<polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5"></polygon><path d="M19.07 4.93a10 10 0 0 1 0 14.14M15.54 8.46a5 5 0 0 1 0 7.07"></path>';
    voiceToggle.title = "Jarvis Voice: ON (Click to mute)";
  } else {
    voiceIcon.innerHTML = '<polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5"></polygon><line x1="23" y1="9" x2="17" y2="15"></line><line x1="17" y1="9" x2="23" y2="15"></line>';
    voiceToggle.title = "Jarvis Voice: OFF (Click to unmute)";
  }
}
updateVoiceIcon();

if (voiceToggle) {
  voiceToggle.addEventListener('click', () => {
    voiceEnabled = !voiceEnabled;
    localStorage.setItem('jarvis_voice', voiceEnabled);
    updateVoiceIcon();
    if (!voiceEnabled && window.speechSynthesis) {
      window.speechSynthesis.cancel();
      setVisualizer('idle');
    }
  });
}

function updateAutoListenUI() {
  if (!autoListenToggle) return;
  if (continuousVoiceMode || serverVoiceActive) {
    autoListenToggle.classList.add('active');
    autoListenToggle.title = "Jarvis Continuous Voice: ACTIVE. Click to stop.";
    if (startVoiceChatBtn) {
      startVoiceChatBtn.innerHTML = '<svg class="chip-svg" width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><circle cx="12" cy="12" r="10"/><rect x="9" y="9" width="6" height="6" fill="currentColor"/></svg><span>Stop Voice Mode</span>';
      startVoiceChatBtn.classList.add('chip-highlight');
    }
  } else {
    autoListenToggle.classList.remove('active');
    autoListenToggle.title = "Start Jarvis Continuous Voice Mode";
    if (startVoiceChatBtn) {
      startVoiceChatBtn.innerHTML = '<svg class="chip-svg" width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M12 2a3 3 0 0 0-3 3v7a3 3 0 0 0 6 0V5a3 3 0 0 0-3-3Z"/><path d="M19 10v2a7 7 0 0 1-14 0v-2"/><line x1="12" y1="19" x2="12" y2="22"/></svg><span>Hands-free Voice Mode</span>';
      startVoiceChatBtn.classList.remove('chip-highlight');
    }
  }
}

// ========== SERVER-SIDE CONTINUOUS VOICE (Real Jarvis) ==========
let serverVoiceActive = false;
let voiceStatusPoller = null;

async function startServerVoice() {
  try {
    const res = await fetch('/api/voice/start', { method: 'POST' });
    const data = await res.json();
    console.log('[Voice] Server started:', data);
    serverVoiceActive = true;
    continuousVoiceMode = true;
    localStorage.setItem('jarvis_continuous_voice', 'true');
    updateAutoListenUI();
    startVoiceStatusPolling();
    showHudToast('Voice Systems', 'Online — Say "Jarvis"', '');
  } catch (err) {
    console.error('Failed to start server voice:', err);
    showHudToast('Error', 'Could not start voice system', '');
  }
}

async function stopServerVoice() {
  try {
    await fetch('/api/voice/stop', { method: 'POST' });
    serverVoiceActive = false;
    continuousVoiceMode = false;
    localStorage.setItem('jarvis_continuous_voice', 'false');
    updateAutoListenUI();
    stopVoiceStatusPolling();
    updateHudState('idle', 'STANDBY');
    setVisualizer('idle');
    showHudToast('Voice Systems', 'Offline / Sleeping', '');
  } catch (err) {
    console.error('Failed to stop server voice:', err);
  }
}

function startVoiceStatusPolling() {
  if (voiceStatusPoller) clearInterval(voiceStatusPoller);
  voiceStatusPoller = setInterval(async () => {
    try {
      const res = await fetch('/api/voice/status');
      const data = await res.json();
      const state = data.state; // SLEEPING or ACTIVE

      if (state === 'ACTIVE') {
        updateHudState('awake', 'AWAKE & LISTENING');
        setVisualizer('listening');
        if (messageInput) messageInput.placeholder = 'Jarvis is listening, Boss...';
      } else {
        updateHudState('idle', 'STANDBY — Say "Jarvis"');
        setVisualizer('idle');
        if (messageInput) messageInput.placeholder = 'Listening for "Jarvis"...';
      }
    } catch (e) {
      // ignore network blips
    }
  }, 1500);
}

function stopVoiceStatusPolling() {
  if (voiceStatusPoller) {
    clearInterval(voiceStatusPoller);
    voiceStatusPoller = null;
  }
}

// Update the two button listeners
if (autoListenToggle) {
  autoListenToggle.addEventListener('click', () => {
    if (serverVoiceActive || continuousVoiceMode) {
      stopServerVoice();
    } else {
      startServerVoice();
    }
  });
}

if (startVoiceChatBtn) {
  startVoiceChatBtn.addEventListener('click', () => {
    if (serverVoiceActive || continuousVoiceMode) {
      stopServerVoice();
    } else {
      startServerVoice();
    }
  });
}

updateAutoListenUI();

// --- Visualizer & Arc Reactor HUD Helper ---
const hudStatusBadge = document.getElementById('hudStatusBadge');
const hudStatusText = document.getElementById('hudStatusText');
const arcReactor = document.getElementById('arcReactor');
const hudToastContainer = document.getElementById('hudToastContainer');

function updateHudState(state, label) {
  if (hudStatusBadge && hudStatusText) {
    hudStatusBadge.className = 'hud-pill state-' + state;
    hudStatusText.textContent = label || state.toUpperCase();
  }
  if (arcReactor) {
    arcReactor.className = 'arc-reactor state-' + state;
  }
}

/**
 * Displays a holographic Iron Man HUD toast alert when actions/tools execute
 */
function showHudToast(title, desc, icon = '', duration = 3800) {
  if (!hudToastContainer) return;
  const toast = document.createElement('div');
  toast.className = 'hud-toast';
  toast.innerHTML = `
    <div class="hud-toast-icon">${icon}</div>
    <div class="hud-toast-body">
      <div class="hud-toast-title">${escapeHtml(title)}</div>
      <div class="hud-toast-desc">${escapeHtml(desc)}</div>
    </div>
  `;
  hudToastContainer.appendChild(toast);

  setTimeout(() => {
    toast.classList.add('fade-out');
    setTimeout(() => toast.remove(), 320);
  }, duration);
}

function setVisualizer(state) {
  if (state === 'speaking') {
    if (voiceIndicator) voiceIndicator.className = 'voice-indicator active speaking';
    updateHudState('speaking', 'JARVIS SPEAKING');
  } else if (state === 'listening') {
    if (voiceIndicator) voiceIndicator.className = 'voice-indicator active listening';
    updateHudState('listening', isAwake ? 'AWAKE — LISTENING' : 'LISTENING (SAY "JARVIS")');
  } else if (state === 'executing') {
    if (voiceIndicator) voiceIndicator.className = 'voice-indicator active';
    updateHudState('executing', 'EXECUTING TOOL');
  } else {
    if (voiceIndicator) voiceIndicator.className = 'voice-indicator';
    if (isAwake) {
      updateHudState('awake', 'AWAKE & READY');
    } else {
      updateHudState('idle', 'STANDBY');
    }
  }
}

// --- Best human voice selector ---
function getBestVoice() {
  if (!('speechSynthesis' in window)) return null;
  const voices = window.speechSynthesis.getVoices();
  if (!voices || voices.length === 0) return null;

  // Prioritize Microsoft Natural, Google English Male, or UK/US clear voices
  const preferred = [
    'natural', 'ryan', 'christopher', 'george', 'guy', 'david', 'google uk english male', 'uk english male', 'en-gb', 'en-us'
  ];
  for (const p of preferred) {
    const match = voices.find(v => v.name.toLowerCase().includes(p) || (p.startsWith('en-') && v.lang.toLowerCase().startsWith(p)));
    if (match) return match;
  }
  return voices.find(v => v.lang.startsWith('en')) || voices[0];
}

// --- Global Voice & Speech State ---
const SpeechRecognition = window.SpeechRecognition || window.webkitSpeechRecognition;
let recognition = null;
let isListening = false;
let isAwake = false;
let awakeTimer = null;
let isSpeakingNow = false;
let micStream = null;

async function enableHardwareEchoCancellation() {
  if (micStream) return;
  try {
    if (navigator.mediaDevices && navigator.mediaDevices.getUserMedia) {
      micStream = await navigator.mediaDevices.getUserMedia({
        audio: {
          echoCancellation: true,
          noiseSuppression: true,
          autoGainControl: true
        }
      });
      console.log('[Audio] Hardware Echo Cancellation and Noise Suppression active!');
    }
  } catch (err) {
    console.warn('[Audio] getUserMedia constraints fallback:', err);
  }
}

function setAwake(active, timeoutMs = 12000) {
  isAwake = active;
  if (awakeTimer) clearTimeout(awakeTimer);
  if (active) {
    if (micBtn) micBtn.classList.add('recording');
    setVisualizer('listening');
    updateHudState('awake', 'AWAKE & READY');
    messageInput.placeholder = 'Jarvis is listening, Boss... Speak your command.';
    awakeTimer = setTimeout(() => {
      isAwake = false;
      console.log('[Voice] Awake window timed out. Listening for "Jarvis"...');
      setVisualizer('idle');
      if (continuousVoiceMode) {
        messageInput.placeholder = 'Listening for "Jarvis" or "Hey Jarvis"...';
      } else {
        stopListening();
      }
    }, timeoutMs);
  } else {
    setVisualizer('idle');
    if (continuousVoiceMode) {
      messageInput.placeholder = 'Listening for "Jarvis" or "Hey Jarvis"...';
    }
  }
}

// --- Jarvis Text-to-Speech (ChatGPT Voice Style) ---
function speakJarvis(text, onComplete) {
  if (!voiceEnabled || !('speechSynthesis' in window)) {
    if (onComplete) onComplete();
    return;
  }

  try {
    isSpeakingNow = true;
    if (recognition && isListening) {
      try { recognition.stop(); } catch (e) {}
    }

    window.speechSynthesis.cancel();
    if (window.speechSynthesis.paused) {
      window.speechSynthesis.resume();
    }

    // Clean text: strip code blocks, markdown symbols, action tags, and URLs
    let speechText = text
      .replace(/```[\s\S]*?```/g, 'Code block executed.')
      .replace(/`([^`]+)`/g, '$1')
      .replace(/https?:\/\/\S+/g, '')
      .replace(/[*#_~>]/g, '')
      .replace(/.*?Action:.*?\n/gi, '')
      .trim();

    if (!speechText) {
      isSpeakingNow = false;
      if (onComplete) onComplete();
      return;
    }

    // Limit length to avoid browser timeout on huge text
    if (speechText.length > 280) {
      const firstLine = speechText.split('\n')[0];
      speechText = firstLine.length > 30 ? firstLine : speechText.substring(0, 240);
    }

    const utterance = new SpeechSynthesisUtterance(speechText);
    utterance.rate = 1.05;
    utterance.pitch = 0.96;

    const voice = getBestVoice();
    if (voice) utterance.voice = voice;

    setVisualizer('speaking');

    utterance.onend = () => {
      isSpeakingNow = false;
      setVisualizer('idle');
      if (onComplete) onComplete();
      if (continuousVoiceMode) {
        setTimeout(() => {
          if (continuousVoiceMode && !isListening) {
            startListening();
          }
        }, 400);
      }
    };

    utterance.onerror = (e) => {
      console.warn("TTS error:", e);
      isSpeakingNow = false;
      setVisualizer('idle');
      if (onComplete) onComplete();
      if (continuousVoiceMode) {
        setTimeout(() => {
          if (continuousVoiceMode && !isListening) {
            startListening();
          }
        }, 400);
      }
    };

    window.speechSynthesis.speak(utterance);
  } catch (e) {
    console.warn("TTS exception:", e);
    isSpeakingNow = false;
    setVisualizer('idle');
    if (onComplete) onComplete();
  }
}

if ('speechSynthesis' in window) {
  window.speechSynthesis.onvoiceschanged = () => {
    window.speechSynthesis.getVoices();
  };
}

// --- Wake Word Matching & Processing ---
function matchWakeWord(text) {
  if (!text) return null;
  const t = text.toLowerCase().trim();
  const wakeList = [
    'hey jarvis', 'hi jarvis', 'ok jarvis', 'okay jarvis', 'hello jarvis',
    'dei jarvis', 'jarvis bro', 'jarvis ji', 'jarvis sollu',
    'jarvis', 'javis', 'jervis', 'service', 'services', 'sarvis', 'charvis', 'travis', 'chavez', 'darvis'
  ];
  for (const w of wakeList) {
    if (t === w || t.startsWith(w + ' ') || t.endsWith(' ' + w) || t.includes(' ' + w + ' ')) {
      return w;
    }
  }
  return null;
}

function extractCommandAfterWakeWord(transcript, wakeWord) {
  if (!transcript) return '';
  let command = transcript.trim();
  if (wakeWord) {
    const regex = new RegExp(`\\b${wakeWord.replace(/[.*+?^${}()|[\\]\\]/g, '\\$&')}\\b`, 'gi');
    command = command.replace(regex, '').trim();
  }
  command = command.replace(/^(please|can you|could you|enna|sollu|solra|,)+/i, '').trim();
  return command;
}

/**
 * Handles recognized speech text from either browser Webkit Speech or backend STT
 */
async function handleRecognizedSpeech(rawText) {
  if (!rawText || !rawText.trim()) return;
  if (isSpeakingNow) {
    console.log('[Voice] Ignored speech while Jarvis is speaking:', rawText);
    return;
  }

  const cleanText = rawText.trim();
  console.log('[Voice] Heard:', cleanText);

  const detectedWake = matchWakeWord(cleanText);

  if (detectedWake) {
    console.log('[Wake Word] Activated:', detectedWake, 'in text:', cleanText);

    // 1. Immediately auto-pause media (YouTube, Spotify, etc.)
    try {
      fetch(API_BASE + '/api/pause-media', { method: 'GET' });
      showHudToast('Media Autopause', 'Playback halted for voice input', '', 2200);
    } catch (e) {
      console.warn('Auto-pause media failed:', e);
    }

    // 2. Open active conversation window for follow-up (12s)
    setAwake(true, 12000);
    showHudToast('J.A.R.V.I.S. Awakened', 'Ready for your command, Boss', '', 2400);

    // 3. Extract command if user spoke command together with wake word
    const command = extractCommandAfterWakeWord(cleanText, detectedWake);

    if (command && command.length > 0) {
      // User said wake word + command: e.g. "Hey Jarvis, battery status sollu"
      messageInput.value = '';
      enqueueTask(command, true);
    } else {
      // User said ONLY "Jarvis" or "Hey Jarvis"
      messageInput.placeholder = 'Listening for your command, Boss...';
      setAwake(true, 10000);
    }
  } else if (isAwake) {
    // Jarvis is already awake from previous turn!
    // This is the follow-up command: e.g. "battery status sollu"
    console.log('[Wake Word] Follow-up command received while awake:', cleanText);
    setAwake(true, 10000); // refresh awake window
    messageInput.value = '';
    enqueueTask(cleanText, true);
  } else if (!continuousVoiceMode) {
    // In manual mic click mode (push to talk):
    messageInput.value = '';
    enqueueTask(cleanText, true);
  } else {
    console.log('[Voice] Ignored (no wake word and not in awake window):', cleanText);
  }
}

// --- Browser Speech Recognition Initialization ---
if (SpeechRecognition) {
  try {
    recognition = new SpeechRecognition();
    recognition.continuous = false; // Short bursts with immediate restart for maximum reliability
    recognition.interimResults = false;
    recognition.lang = 'en-IN'; // Indian English: handles English, Indian accents, and Tamil loan words cleanly

    recognition.onstart = () => {
      isListening = true;
      if (micBtn) micBtn.classList.add('recording');
      setVisualizer('listening');
      messageInput.placeholder = isAwake 
        ? 'Jarvis is listening, Boss... Speak your command.' 
        : (continuousVoiceMode ? 'Listening for "Jarvis" or "Hey Jarvis"...' : 'Listening, Sir... Speak now.');
    };

    recognition.onresult = (event) => {
      if (!event.results || event.results.length === 0) return;
      const lastResult = event.results[event.results.length - 1];
      if (lastResult.isFinal || lastResult[0]) {
        const transcript = lastResult[0].transcript;
        if (transcript && transcript.trim()) {
          handleRecognizedSpeech(transcript);
        }
      }
    };

    recognition.onerror = (event) => {
      console.warn('[SpeechRecognition] error:', event.error);
      isListening = false;
    };

    recognition.onend = () => {
      isListening = false;
      if (continuousVoiceMode && !isSpeakingNow) {
        setTimeout(() => {
          if (continuousVoiceMode && !isListening && !isSpeakingNow) {
            try {
              recognition.start();
            } catch (e) {}
          }
        }, 250);
      } else if (!continuousVoiceMode && !isAwake) {
        if (micBtn) micBtn.classList.remove('recording');
        setVisualizer('idle');
        messageInput.placeholder = 'Speak or type a command for Jarvis, Sir...';
      }
    };
  } catch (e) {
    console.warn('SpeechRecognition initialization error:', e);
    recognition = null;
  }
}

/**
 * Starts listening using Browser SpeechRecognition (primary) or backend /api/listen (fallback)
 */
function startListening() {
  enableHardwareEchoCancellation();
  if (recognition) {
    if (isListening) return;
    try {
      recognition.start();
    } catch (e) {
      console.warn("Recognition start failed, will retry:", e);
    }
  } else {
    startBackendListening();
  }
}

/**
 * Push-to-Talk fallback using the backend Windows Speech Recognition (/api/listen)
 */
async function startBackendListening() {
  if (isListening) return;

  isListening = true;
  if (micBtn) micBtn.classList.add('recording');
  setVisualizer('listening');
  messageInput.placeholder = isAwake 
    ? 'Jarvis is listening, Boss... Speak your command.' 
    : (continuousVoiceMode ? 'Listening for "Jarvis" or "Hey Jarvis"...' : 'Listening, Sir... Speak now.');

  try {
    const res = await fetch(API_BASE + '/api/listen', { method: 'GET' });
    const data = await res.json();

    if (data.success && data.text && data.text.trim()) {
      handleRecognizedSpeech(data.text.trim());
    } else {
      if (continuousVoiceMode && !isSpeakingNow) {
        setTimeout(() => {
          if (continuousVoiceMode && !isListening && !isSpeakingNow) {
            startBackendListening();
          }
        }, 1200);
      }
    }
  } catch (err) {
    console.error('Listen API error:', err);
  } finally {
    isListening = false;
    if (!continuousVoiceMode && !isAwake) {
      if (micBtn) micBtn.classList.remove('recording');
      setVisualizer('idle');
      messageInput.placeholder = 'Speak or type a command for Jarvis, Sir...';
    }
  }
}

function stopListening() {
  isListening = false;
  isAwake = false;
  if (awakeTimer) clearTimeout(awakeTimer);
  if (recognition) {
    try { recognition.stop(); } catch (e) {}
  }
  if (micStream) {
    try {
      micStream.getTracks().forEach(track => track.stop());
      micStream = null;
    } catch (e) {}
  }
  if (micBtn) micBtn.classList.remove('recording');
  setVisualizer('idle');
  messageInput.placeholder = 'Speak or type a command for Jarvis, Sir...';
}

// Wire the microphone button
if (micBtn) {
  micBtn.addEventListener('click', () => {
    if (!isListening) {
      startListening();
    } else {
      stopListening();
    }
  });
}

// --- Message formatting with safe escaping ---
function escapeHtml(str) {
  return str
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#039;");
}

// --- Format message with interactive Code Preview cards & Side Panel links ---
window.__julieCodeBlocks = window.__julieCodeBlocks || [];

function openSidePanelWithHtml(title, htmlCode, sourceUrl) {
  const panel = document.getElementById('previewSidePanel');
  const toggleBtn = document.getElementById('sidePanelToggle');
  const titleEl = document.getElementById('previewPanelTitle');
  const iframe = document.getElementById('previewIframe');
  const codePre = document.getElementById('previewCodePre');
  const codeEl = document.getElementById('previewCodeEl');
  const emptyEl = document.getElementById('previewEmptyState');
  const openTabLink = document.getElementById('previewOpenTabLink');
  const tabDemo = document.getElementById('previewTabDemo');
  const tabCode = document.getElementById('previewTabCode');
  if (!panel || !iframe) return;

  panel.style.display = 'flex';
  if (toggleBtn) toggleBtn.classList.add('active');
  if (titleEl) titleEl.textContent = title || 'Live Demo';

  panel.dataset.lastCode = htmlCode || '';
  panel.dataset.lastUrl = sourceUrl || '';

  if (codeEl) codeEl.textContent = htmlCode || (sourceUrl ? 'Preview URL: ' + sourceUrl : '');
  if (emptyEl) emptyEl.style.display = 'none';

  if (sourceUrl) {
    iframe.removeAttribute('srcdoc');
    iframe.src = sourceUrl;
    if (openTabLink) {
      openTabLink.href = sourceUrl;
      openTabLink.style.display = 'inline-block';
    }
  } else if (htmlCode) {
    iframe.removeAttribute('src');
    iframe.srcdoc = htmlCode;
    if (openTabLink) openTabLink.style.display = 'none';
  }

  iframe.style.display = 'block';
  if (codePre) codePre.style.display = 'none';
  if (tabDemo) tabDemo.classList.add('active');
  if (tabCode) tabCode.classList.remove('active');
}

function previewCodeBlockByIndex(idx) {
  const item = window.__julieCodeBlocks[idx];
  if (!item) return;
  openSidePanelWithHtml((item.lang || 'code').toUpperCase() + ' Live Demo', item.code, null);
}

function copyCodeBlockByIndex(idx, btn) {
  const item = window.__julieCodeBlocks[idx];
  if (!item) return;
  navigator.clipboard.writeText(item.code);
  if (btn) {
    const old = btn.textContent;
    btn.textContent = 'Copied';
    setTimeout(() => { btn.textContent = old; }, 1400);
  }
}

function openUrlInSidePanel(url) {
  if (!url) return;
  openSidePanelWithHtml(url.split('/').pop() || 'Link Preview', '', url);
  if (url.startsWith('/previews/')) {
    fetch(url).then(r => r.ok ? r.text() : '').then(src => {
      if (src) {
        const panel = document.getElementById('previewSidePanel');
        const codeEl = document.getElementById('previewCodeEl');
        if (panel) panel.dataset.lastCode = src;
        if (codeEl) codeEl.textContent = src;
      }
    }).catch(() => {});
  }
}

function formatMessage(text) {
  const placeholders = [];
  let working = text.replace(/```([a-zA-Z0-9_-]*)\n?([\s\S]*?)```/g, function(m, lang, rawCode) {
    const idx = window.__julieCodeBlocks.length;
    const cleanLang = (lang || 'code').toLowerCase();
    window.__julieCodeBlocks.push({ lang: cleanLang, code: rawCode });
    const card = '<div class="code-card">'
      + '<div class="code-card-bar"><span>' + escapeHtml(cleanLang) + '</span>'
      + '<div class="code-card-actions">'
      + (cleanLang === 'html' || cleanLang === 'htm' || cleanLang === 'svg'
          ? '<button type="button" class="code-card-btn" onclick="previewCodeBlockByIndex(' + idx + ')">Preview in Side Panel</button>'
          : '')
      + '<button type="button" class="code-card-btn" onclick="copyCodeBlockByIndex(' + idx + ', this)">Copy</button>'
      + '</div></div>'
      + '<pre><code>' + escapeHtml(rawCode) + '</code></pre></div>';
    const token = '@@CODE_CARD_' + placeholders.length + '@@';
    placeholders.push({ token, html: card, autoPreviewIdx: (cleanLang === 'html' || cleanLang === 'htm') ? idx : -1 });
    return token;
  });

  let escaped = escapeHtml(working);
  // Markdown images: ![alt](url)
  escaped = escaped.replace(/!\[(.*?)\]\((.*?)\)/g, function(match, alt, url) {
    return '<div class="generated-image-card"><img src="' + url + '" alt="' + alt + '" class="generated-ai-img" onclick="openLightbox(\'' + url + '\', \'' + alt + '\')"/><span class="img-caption">' + alt + '</span></div>';
  });
  // URLs -> clickable link + Open in Side Panel pill
  escaped = escaped.replace(/(https?:\/\/[^\s<"]+|\/previews\/[^\s<"]+)/g, function(url) {
    const clean = url.replace(/[.,;)]+$/, '');
    const suffix = url.slice(clean.length);
    const localHref = clean.startsWith('http://localhost:5000/?preview=')
      ? decodeURIComponent(clean.split('?preview=')[1])
      : clean;
    const targetUrl = localHref.startsWith('/previews/') ? localHref : clean;
    const safeInlineUrl = targetUrl.replace(/['"\\()<>]/g, '');
    return '<a class="inline-preview-link" href="' + clean + '" target="_blank" rel="noopener noreferrer">' + clean + '</a>'
      + '<button type="button" class="side-pill-btn" onclick="openUrlInSidePanel(\'' + safeInlineUrl + '\')">Side Panel</button>' + suffix;
  });
  escaped = escaped.replace(/\*\*(.*?)\*\*/g, '<strong>$1</strong>');
  escaped = escaped.replace(/\*(.*?)\*/g, '<em>$1</em>');
  escaped = escaped.replace(/`([^`]+)`/g, '<code>$1</code>');
  escaped = escaped.replace(/\n/g, '<br>');

  for (const ph of placeholders) {
    escaped = escaped.replace(ph.token, ph.html);
  }
  return escaped;
}

// --- Command Queue UI Management ---
function renderQueueUI() {
  if (!queuePanel || !queueList || !queueCount) return;
  if (taskQueue.length === 0) {
    queuePanel.style.display = 'none';
    return;
  }
  queuePanel.style.display = 'block';
  queueCount.textContent = taskQueue.length;
  queueList.innerHTML = '';
  taskQueue.forEach((item, index) => {
    const div = document.createElement('div');
    div.className = 'queue-item';
    let attBadge = '';
    if (item.attachments && item.attachments.length > 0) {
      const hasImg = item.attachments.some(a => a.isImage);
      const attSvg = hasImg
        ? '<svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" style="margin-right:2px;"><rect x="3" y="3" width="18" height="18" rx="2"/><circle cx="8.5" cy="8.5" r="1.5"/><polyline points="21 15 16 10 5 21"/></svg>'
        : '<svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" style="margin-right:2px;"><path d="m21.44 11.05-9.19 9.19a6 6 0 0 1-8.49-8.49l8.57-8.57A4 4 0 1 1 18 8.84l-8.59 8.57a2 2 0 0 1-2.83-2.83l8.49-8.48"/></svg>';
      attBadge = ` <span style="opacity:0.85; font-size:11px; margin-left:6px; display:inline-flex; align-items:center;">${attSvg}${item.attachments.length}</span>`;
    }
    div.innerHTML = `
      <div class="queue-item-left">
        <span class="queue-item-idx">#${index + 1}</span>
        <span class="queue-item-text" title="${escapeHtml(item.text)}">${escapeHtml(item.text)}${attBadge}</span>
      </div>
      <div class="queue-item-actions">
        <button type="button" class="queue-action-btn btn-edit" title="Edit this queued command">
          <svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M12 20h9"/><path d="M16.5 3.5a2.121 2.121 0 0 1 3 3L7 19l-4 1 1-4L16.5 3.5z"/></svg>
        </button>
        <button type="button" class="queue-action-btn btn-remove" title="Remove from queue">
          <svg width="11" height="11" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5"><line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/></svg>
        </button>
      </div>
    `;
    div.querySelector('.btn-edit').addEventListener('click', () => {
      taskQueue.splice(index, 1);
      renderQueueUI();
      messageInput.value = item.text;
      if (item.attachments && item.attachments.length > 0) {
        pendingAttachments = [...item.attachments];
        renderAttachmentPreviews();
      }
      messageInput.focus();
    });
    div.querySelector('.btn-remove').addEventListener('click', () => {
      taskQueue.splice(index, 1);
      renderQueueUI();
    });
    queueList.appendChild(div);
  });
}

if (clearQueueBtn) {
  clearQueueBtn.addEventListener('click', () => {
    taskQueue.length = 0;
    renderQueueUI();
  });
}

function startInlineEdit(bubble, oldText) {
  const origHtml = bubble.innerHTML;
  bubble.innerHTML = '';

  const editBox = document.createElement('div');
  editBox.className = 'bubble-edit-box';

  const textarea = document.createElement('textarea');
  textarea.className = 'bubble-edit-input';
  textarea.value = oldText;
  textarea.rows = 2;

  const actions = document.createElement('div');
  actions.className = 'bubble-edit-actions';

  const cancelBtn = document.createElement('button');
  cancelBtn.className = 'btn-cancel-edit';
  cancelBtn.type = 'button';
  cancelBtn.textContent = 'Cancel';
  cancelBtn.addEventListener('click', () => {
    bubble.innerHTML = origHtml;
  });

  const saveBtn = document.createElement('button');
  saveBtn.className = 'btn-save-edit';
  saveBtn.type = 'button';
  saveBtn.textContent = 'Save & Run';
  saveBtn.addEventListener('click', () => {
    const newText = textarea.value.trim();
    if (newText) {
      bubble.textContent = newText;
      const found = chatHistory.find(h => h.sender === 'user' && h.text === oldText);
      if (found) {
        found.text = newText;
        saveHistory();
      }
      enqueueTask(newText, false);
    } else {
      bubble.innerHTML = origHtml;
    }
  });

  textarea.addEventListener('keydown', (e) => {
    if (e.key === 'Enter' && !e.shiftKey) {
      e.preventDefault();
      saveBtn.click();
    } else if (e.key === 'Escape') {
      cancelBtn.click();
    }
  });

  actions.appendChild(cancelBtn);
  actions.appendChild(saveBtn);
  editBox.appendChild(textarea);
  editBox.appendChild(actions);
  bubble.appendChild(editBox);
  textarea.focus();
}

// --- Attachment Helper Functions ---
function getFileIcon(name) {
  if (!name) return '<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M13 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V9z"/><polyline points="13 2 13 9 20 9"/></svg>';
  const ext = name.toLowerCase().split('.').pop();
  switch (ext) {
    case 'pdf':
      return '<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><polyline points="14 2 14 8 20 8"/><path d="M9 13h6"/><path d="M9 17h4"/></svg>';
    case 'doc': case 'docx': case 'txt': case 'md': case 'log': case 'rtf':
      return '<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><polyline points="14 2 14 8 20 8"/><line x1="16" y1="13" x2="8" y2="13"/><line x1="16" y1="17" x2="8" y2="17"/></svg>';
    case 'xls': case 'xlsx': case 'csv':
      return '<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><rect x="3" y="3" width="18" height="18" rx="2"/><line x1="3" y1="9" x2="21" y2="9"/><line x1="3" y1="15" x2="21" y2="15"/><line x1="9" y1="3" x2="9" y2="21"/><line x1="15" y1="3" x2="15" y2="21"/></svg>';
    case 'ppt': case 'pptx':
      return '<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><rect x="2" y="3" width="20" height="14" rx="2"/><line x1="8" y1="21" x2="16" y2="21"/><line x1="12" y1="17" x2="12" y2="21"/></svg>';
    case 'zip': case 'rar': case '7z': case 'tar': case 'gz':
      return '<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><polyline points="21 8 21 21 3 21 3 8"/><rect x="1" y="3" width="22" height="5"/><line x1="10" y1="12" x2="14" y2="12"/></svg>';
    case 'java': case 'py': case 'js': case 'ts': case 'html': case 'css':
    case 'json': case 'cpp': case 'c': case 'sql': case 'sh': case 'bat':
    case 'xml': case 'yaml': case 'yml':
      return '<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><polyline points="16 18 22 12 16 6"/><polyline points="8 6 2 12 8 18"/></svg>';
    case 'png': case 'jpg': case 'jpeg': case 'webp': case 'gif': case 'svg': case 'bmp':
      return '<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><rect x="3" y="3" width="18" height="18" rx="2"/><circle cx="8.5" cy="8.5" r="1.5"/><polyline points="21 15 16 10 5 21"/></svg>';
    default:
      return '<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M13 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V9z"/><polyline points="13 2 13 9 20 9"/></svg>';
  }
}

function formatBytes(bytes) {
  if (!bytes || bytes === 0) return '0 B';
  if (bytes < 1024) return bytes + ' B';
  if (bytes < 1024 * 1024) return (bytes / 1024).toFixed(1) + ' KB';
  return (bytes / (1024 * 1024)).toFixed(1) + ' MB';
}

function isTextFileName(name) {
  if (!name) return false;
  return /\.(txt|java|py|js|ts|html|css|json|md|csv|xml|sql|log|yaml|yml|bat|sh|c|cpp|h|ini|conf)$/i.test(name);
}

function readFileAsDataURL(file) {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(reader.result);
    reader.onerror = reject;
    reader.readAsDataURL(file);
  });
}

function readFileAsText(file) {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(reader.result);
    reader.onerror = reject;
    reader.readAsText(file, 'UTF-8');
  });
}

async function processFiles(fileList) {
  if (!fileList || fileList.length === 0) return;
  const files = Array.from(fileList);

  for (const file of files) {
    if (file.size > 25 * 1024 * 1024) {
      alert(`File "${file.name}" exceeds the 25MB limit.`);
      continue;
    }

    const isImage = file.type.startsWith('image/') || /\.(png|jpg|jpeg|webp|gif|bmp|svg)$/i.test(file.name);
    const isPdf = file.type === 'application/pdf' || /\.pdf$/i.test(file.name);
    const isText = isTextFileName(file.name) || file.type.startsWith('text/');

    const item = {
      id: 'att_' + Date.now() + '_' + Math.random().toString(36).substr(2, 6),
      name: file.name,
      size: file.size,
      type: file.type || (isImage ? 'image/jpeg' : (isPdf ? 'application/pdf' : 'text/plain')),
      isImage,
      isPdf,
      isText,
      dataUrl: null,
      base64: null,
      textContent: null
    };

    if (isImage || isPdf) {
      const dataUrl = await readFileAsDataURL(file);
      item.dataUrl = dataUrl;
      const comma = dataUrl.indexOf(',');
      item.base64 = comma !== -1 ? dataUrl.substring(comma + 1) : dataUrl;
    } else if (isText) {
      const text = await readFileAsText(file);
      item.textContent = text;
    } else {
      const dataUrl = await readFileAsDataURL(file);
      item.dataUrl = dataUrl;
      const comma = dataUrl.indexOf(',');
      item.base64 = comma !== -1 ? dataUrl.substring(comma + 1) : dataUrl;
    }

    pendingAttachments.push(item);
  }

  renderAttachmentPreviews();
}

function renderAttachmentPreviews() {
  if (!attachmentPreviewBar || !attachmentChipsList) return;
  if (pendingAttachments.length === 0) {
    attachmentPreviewBar.style.display = 'none';
    attachmentChipsList.innerHTML = '';
    return;
  }

  attachmentPreviewBar.style.display = 'block';
  attachmentChipsList.innerHTML = '';

  pendingAttachments.forEach((att, idx) => {
    const chip = document.createElement('div');
    chip.className = 'attachment-chip';

    if (att.isImage && att.dataUrl) {
      const img = document.createElement('img');
      img.className = 'attachment-thumb';
      img.src = att.dataUrl;
      img.alt = att.name;
      chip.appendChild(img);
    } else {
      const badge = document.createElement('div');
      badge.className = 'attachment-icon-badge';
      badge.innerHTML = getFileIcon(att.name);
      chip.appendChild(badge);
    }

    const info = document.createElement('div');
    info.className = 'attachment-info';
    info.innerHTML = `
      <span class="attachment-name" title="${escapeHtml(att.name)}">${escapeHtml(att.name)}</span>
      <span class="attachment-size">${formatBytes(att.size)}</span>
    `;
    chip.appendChild(info);

    const removeBtn = document.createElement('button');
    removeBtn.type = 'button';
    removeBtn.className = 'attachment-remove';
    removeBtn.title = 'Remove attachment';
    removeBtn.innerHTML = '<svg width="9" height="9" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5"><line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/></svg>';
    removeBtn.addEventListener('click', () => {
      pendingAttachments.splice(idx, 1);
      renderAttachmentPreviews();
    });
    chip.appendChild(removeBtn);

    attachmentChipsList.appendChild(chip);
  });
}

function clearAttachments() {
  pendingAttachments = [];
  renderAttachmentPreviews();
  if (fileInput) fileInput.value = '';
}

// --- Lightbox Modal Controls ---
function openLightbox(imgSrc, caption) {
  if (!lightboxModal || !lightboxImg) return;
  lightboxImg.src = imgSrc;
  if (lightboxCaption) lightboxCaption.textContent = caption || 'Photo Preview';
  lightboxModal.style.display = 'flex';
}

function closeLightbox() {
  if (!lightboxModal) return;
  lightboxModal.style.display = 'none';
  if (lightboxImg) lightboxImg.src = '';
}

if (lightboxClose) lightboxClose.addEventListener('click', closeLightbox);
if (lightboxBackdrop) lightboxBackdrop.addEventListener('click', closeLightbox);
document.addEventListener('keydown', (e) => {
  if (e.key === 'Escape') closeLightbox();
});

// --- Attach Button & Menu Handlers ---
if (attachBtn && attachMenu) {
  attachBtn.addEventListener('click', (e) => {
    e.stopPropagation();
    const isShowing = attachMenu.style.display === 'flex';
    attachMenu.style.display = isShowing ? 'none' : 'flex';
    attachBtn.classList.toggle('active', !isShowing);
  });

  document.addEventListener('click', (e) => {
    if (!attachMenu.contains(e.target) && e.target !== attachBtn && !attachBtn.contains(e.target)) {
      attachMenu.style.display = 'none';
      attachBtn.classList.remove('active');
    }
  });

  document.querySelectorAll('.attach-menu-item').forEach(item => {
    item.addEventListener('click', (e) => {
      e.stopPropagation();
      const type = item.getAttribute('data-type');
      if (fileInput) {
        if (type === 'image') {
          fileInput.accept = 'image/*';
        } else if (type === 'document') {
          fileInput.accept = '.pdf,.doc,.docx,.txt,.csv,.rtf,.odt';
        } else if (type === 'code') {
          fileInput.accept = '.java,.py,.js,.ts,.html,.css,.json,.md,.sql,.sh,.bat,.xml,.yaml,.yml';
        } else {
          fileInput.accept = '*/*';
        }
        fileInput.click();
      }
      attachMenu.style.display = 'none';
      attachBtn.classList.remove('active');
    });
  });
}

if (fileInput) {
  fileInput.addEventListener('change', (e) => {
    processFiles(e.target.files);
  });
}

// --- Drag & Drop onto Chat Window ---
window.addEventListener('dragover', (e) => {
  e.preventDefault();
  document.body.classList.add('drag-active');
});
window.addEventListener('dragleave', (e) => {
  if (!e.relatedTarget) {
    document.body.classList.remove('drag-active');
  }
});
window.addEventListener('drop', (e) => {
  e.preventDefault();
  document.body.classList.remove('drag-active');
  if (e.dataTransfer && e.dataTransfer.files && e.dataTransfer.files.length > 0) {
    processFiles(e.dataTransfer.files);
  }
});

// --- Clipboard Paste (e.g. Win+Shift+S screenshot or copied file) ---
document.addEventListener('paste', (e) => {
  if (e.clipboardData && e.clipboardData.files && e.clipboardData.files.length > 0) {
    const files = Array.from(e.clipboardData.files);
    const hasImage = files.some(f => f.type.startsWith('image/'));
    if (hasImage) {
      e.preventDefault();
    }
    processFiles(files);
  }
});

function renderMessage(text, sender, actionExecuted, time, attachments) {
  const msg = document.createElement('div');
  msg.className = 'msg ' + sender;

  const content = document.createElement('div');
  content.className = 'msg-content';

  if (sender === 'bot' && actionExecuted) {
    const badge = document.createElement('div');
    badge.className = 'action-badge';
    badge.innerHTML = '<svg width="12" height="12" viewBox="0 0 24 24" fill="currentColor" stroke="none"><polygon points="13 2 3 14 12 14 11 22 21 10 12 10 13 2"/></svg> <span>Jarvis Action:</span> ' + escapeHtml(actionExecuted);
    content.appendChild(badge);
  }

  // Render attached images or file cards
  if (attachments && attachments.length > 0) {
    const attContainer = document.createElement('div');
    attContainer.className = 'msg-attachments';
    attachments.forEach(att => {
      if (att.isImage) {
        const img = document.createElement('img');
        img.className = 'msg-attachment-img';
        img.src = att.dataUrl || att.thumb || '';
        img.alt = escapeHtml(att.name);
        img.title = 'Click to enlarge: ' + escapeHtml(att.name);
        img.addEventListener('click', () => {
          openLightbox(att.dataUrl || att.thumb || '', att.name);
        });
        attContainer.appendChild(img);
      } else {
        const fileCard = document.createElement('div');
        fileCard.className = 'msg-attachment-file';
        fileCard.innerHTML = `
          <span class="msg-attachment-file-icon">${getFileIcon(att.name)}</span>
          <span class="msg-attachment-file-name">${escapeHtml(att.name)}</span>
          <span class="msg-attachment-file-size">${formatBytes(att.size)}</span>
        `;
        attContainer.appendChild(fileCard);
      }
    });
    content.appendChild(attContainer);
  }

  const bubble = document.createElement('div');
  bubble.className = 'bubble';
  if (sender === 'bot') {
    const prevBlockCount = window.__julieCodeBlocks ? window.__julieCodeBlocks.length : 0;
    bubble.innerHTML = formatMessage(text);
    const previewMatch = text.match(/(\/previews\/[A-Za-z0-9_.-]+)/);
    if (previewMatch) {
      openUrlInSidePanel(previewMatch[1]);
    } else if (window.__julieCodeBlocks && window.__julieCodeBlocks.length > prevBlockCount) {
      for (let bi = window.__julieCodeBlocks.length - 1; bi >= prevBlockCount; bi--) {
        const blk = window.__julieCodeBlocks[bi];
        if (blk && (blk.lang === 'html' || blk.lang === 'htm')) {
          openSidePanelWithHtml('Live HTML Demo', blk.code, null);
          break;
        }
      }
    }
  } else {
    bubble.textContent = text;
  }
  content.appendChild(bubble);

  // Message metadata & action buttons (Edit & Copy)
  const meta = document.createElement('div');
  meta.className = 'msg-meta';

  const timeEl = document.createElement('span');
  timeEl.className = 'msg-time';
  timeEl.textContent = time || getTimeString();
  meta.appendChild(timeEl);

  if (sender === 'user') {
    const editBtn = document.createElement('button');
    editBtn.type = 'button';
    editBtn.className = 'msg-action-btn edit-msg-btn';
    editBtn.title = 'Edit and re-run this command';
    editBtn.innerHTML = '<svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M12 20h9"/><path d="M16.5 3.5a2.121 2.121 0 0 1 3 3L7 19l-4 1 1-4L16.5 3.5z"/></svg> Edit';
    editBtn.addEventListener('click', () => {
      startInlineEdit(bubble, text);
    });
    meta.appendChild(editBtn);

    const copyBtn = document.createElement('button');
    copyBtn.type = 'button';
    copyBtn.className = 'msg-action-btn copy-msg-btn';
    copyBtn.title = 'Copy command text';
    copyBtn.innerHTML = '<svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><rect x="9" y="9" width="13" height="13" rx="2" ry="2"/><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"/></svg> Copy';
    copyBtn.addEventListener('click', () => {
      navigator.clipboard.writeText(text);
      copyBtn.innerHTML = '<svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5"><polyline points="20 6 9 17 4 12"/></svg> Copied';
      setTimeout(() => {
        copyBtn.innerHTML = '<svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><rect x="9" y="9" width="13" height="13" rx="2" ry="2"/><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"/></svg> Copy';
      }, 1500);
    });
    meta.appendChild(copyBtn);
  }

  content.appendChild(meta);
  msg.appendChild(content);

  chatWindow.appendChild(msg);
  chatWindow.scrollTop = chatWindow.scrollHeight;
  return msg;
}

function addTypingIndicator() {
  const msg = document.createElement('div');
  msg.className = 'msg bot typing';
  msg.innerHTML = '<div class="msg-content"><div class="bubble"><span class="typing-dot"></span><span class="typing-dot"></span><span class="typing-dot"></span></div></div>';
  chatWindow.appendChild(msg);
  chatWindow.scrollTop = chatWindow.scrollHeight;
  return msg;
}

function enqueueTask(text, isVoice = false, attachments = []) {
  if ((!text || !text.trim()) && (!attachments || attachments.length === 0)) return;
  const clean = text ? text.trim() : (attachments[0].isImage ? "Please analyze this attached photo/image, Sir." : "Please inspect this attached file, Sir.");
  if (isExecuting) {
    taskQueue.push({
      id: 'task-' + Date.now() + '-' + Math.random().toString(36).substr(2, 4),
      text: clean,
      isVoice,
      attachments: attachments || []
    });
    renderQueueUI();
  } else {
    runTask(clean, isVoice, attachments);
  }
}

async function runTask(text, isVoice = false, attachments = []) {
  isExecuting = true;
  const timeNow = getTimeString();
  renderMessage(text, 'user', null, timeNow, attachments);
  appendHistory(text, 'user', null, timeNow, attachments);

  const typingEl = addTypingIndicator();

  try {
    const payload = {
      message: text,
      sessionId,
      attachments: (attachments || []).map(a => ({
        name: a.name,
        type: a.type,
        size: a.size,
        base64: a.base64 || '',
        textContent: a.textContent || ''
      }))
    };

    const res = await fetch(API_BASE + '/api/chat', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload)
    });
    const data = await res.json();
    typingEl.remove();

    const botTime = getTimeString();
    if (res.ok) {
      renderMessage(data.reply, 'bot', data.actionExecuted, botTime);
      appendHistory(data.reply, 'bot', data.actionExecuted, botTime);

      if (data.actionExecuted) {
        let icon = '';
        const act = data.actionExecuted.toLowerCase();
        if (act.includes('battery')) icon = '';
        else if (act.includes('music') || act.includes('song') || act.includes('spotify') || act.includes('video')) icon = '';
        else if (act.includes('screenshot')) icon = '';
        else if (act.includes('whatsapp')) icon = '';
        else if (act.includes('timer') || act.includes('alarm')) icon = '⏱';
        else if (act.includes('dark')) icon = '';
        else if (act.includes('wifi') || act.includes('radio')) icon = '';
        else if (act.includes('app') || act.includes('notepad')) icon = '';
        else if (act.includes('pause') || act.includes('stop')) icon = '';

        showHudToast('System Action Executed', data.actionExecuted, icon);
        updateHudState('executing', 'TOOL: ' + data.actionExecuted);
        setTimeout(() => {
          if (!isSpeakingNow) updateHudState(isAwake ? 'awake' : 'idle');
        }, 3200);
      }

      if (isVoice && !data.serverSpoken) {
        await new Promise(resolve => speakJarvis(data.reply, resolve));
      }

      // Continuous Voice Mode: Restart listening after Jarvis finishes speaking
      if (continuousVoiceMode) {
        const replyText = data.reply || "";
        const speakTimeMs = Math.min(Math.max(replyText.length * 70, 2000), 12000);
        isSpeakingNow = true;
        if (recognition && isListening) {
          try { recognition.stop(); } catch (e) {}
        }
        setTimeout(() => {
          isSpeakingNow = false;
          if (continuousVoiceMode && !isListening) {
            console.log('[Continuous] Restarting listening...');
            setAwake(true, 10000);
            startListening();
          }
        }, speakTimeMs + 500);
      }
    } else {
      const err = data.error || "Something went wrong.";
      renderMessage(err, 'bot', null, botTime);
      appendHistory(err, 'bot', null, botTime);
      if (isVoice && !data.serverSpoken) {
        await new Promise(resolve => speakJarvis(err, resolve));
      }
    }
  } catch (err) {
    typingEl.remove();
    const errMsg = "Could not reach the server. Please check if DevBot backend is active.";
    const botTime = getTimeString();
    renderMessage(errMsg, 'bot', null, botTime);
    appendHistory(errMsg, 'bot', null, botTime);
    if (isVoice) {
      await new Promise(resolve => speakJarvis(errMsg, resolve));
    }
  } finally {
    isExecuting = false;
    if (taskQueue.length > 0) {
      const nextTask = taskQueue.shift();
      renderQueueUI();
      runTask(nextTask.text, nextTask.isVoice, nextTask.attachments);
    } else {
      renderQueueUI();
    }
  }
}

// Keep sendMessage as alias to enqueueTask
function sendMessage(text, isVoice = false) {
  enqueueTask(text, isVoice);
}

chatForm.addEventListener('submit', (e) => {
  e.preventDefault();
  const text = messageInput.value.trim();
  if (!text && pendingAttachments.length === 0) return;

  const taskText = text || (pendingAttachments[0].isImage ? "Please analyze this attached photo/image, Sir." : "Please inspect this attached file, Sir.");
  const attachmentsToSend = [...pendingAttachments];

  messageInput.value = '';
  clearAttachments();
  messageInput.focus();

  enqueueTask(taskText, false, attachmentsToSend);
});

// --- Quick suggestion chips ---
document.querySelectorAll('.chip').forEach(chip => {
  if (chip.id === 'startVoiceChatBtn') return;
  chip.addEventListener('click', () => {
    const msg = chip.getAttribute('data-msg');
    if (msg) {
      enqueueTask(msg, false);
    }
  });
});

// --- Initialize / Restore chat from storage on load ---
function initChatHistory() {
  chatHistory = loadHistory();
  if (chatHistory.length > 0) {
    chatWindow.innerHTML = '';
    for (const item of chatHistory) {
      renderMessage(item.text, item.sender, item.actionExecuted, item.time, item.attachments);
    }
  } else {
    // If no previous history, show the welcoming message
    chatWindow.innerHTML = '';
    const welcome = "At your service, Sir. I am JARVIS, your personal AI assistant. I have full control over your Windows laptop. Speak using the microphone button or type any command to get started!";
    const timeNow = getTimeString();
    renderMessage(welcome, 'bot', null, timeNow);
    appendHistory(welcome, 'bot', null, timeNow);
  }
}
initChatHistory();

// --- Clear Chat / Reset Session ---
if (clearBtn) {
  clearBtn.addEventListener('click', async () => {
    try {
      await fetch(API_BASE + '/api/reset', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ sessionId })
      });
    } catch (e) {
      // Best effort
    }
    localStorage.removeItem('chatbot_session_id');
    localStorage.removeItem(HISTORY_KEY);
    chatHistory = [];
    sessionId = getSessionId();

    chatWindow.innerHTML = '';
    const resetMsg = "At your service, Sir. I am JARVIS, your personal AI assistant. I have full control over your Windows laptop. Speak using the microphone button or type any command to get started!";
    const timeNow = getTimeString();
    renderMessage(resetMsg, 'bot', null, timeNow);
    appendHistory(resetMsg, 'bot', null, timeNow);
  });
}

// --- Side Panel Toggle & Tab Wiring + ?preview= Deep Link ---
(function initSidePanel() {
  const panel = document.getElementById('previewSidePanel');
  const toggleBtn = document.getElementById('sidePanelToggle');
  const closeBtn = document.getElementById('previewCloseBtn');
  const tabDemo = document.getElementById('previewTabDemo');
  const tabCode = document.getElementById('previewTabCode');
  const iframe = document.getElementById('previewIframe');
  const codePre = document.getElementById('previewCodePre');
  const emptyEl = document.getElementById('previewEmptyState');
  const copyBtn = document.getElementById('previewCopyBtn');
  if (!panel) return;

  if (toggleBtn) {
    toggleBtn.addEventListener('click', () => {
      const hidden = panel.style.display === 'none' || !panel.style.display;
      panel.style.display = hidden ? 'flex' : 'none';
      toggleBtn.classList.toggle('active', hidden);
      if (hidden && !panel.dataset.lastCode && !panel.dataset.lastUrl && emptyEl && iframe) {
        iframe.style.display = 'none';
        if (codePre) codePre.style.display = 'none';
        emptyEl.style.display = 'block';
      }
    });
  }
  if (closeBtn) {
    closeBtn.addEventListener('click', () => {
      panel.style.display = 'none';
      if (toggleBtn) toggleBtn.classList.remove('active');
    });
  }
  if (tabDemo) {
    tabDemo.addEventListener('click', () => {
      tabDemo.classList.add('active');
      if (tabCode) tabCode.classList.remove('active');
      if (iframe) iframe.style.display = 'block';
      if (codePre) codePre.style.display = 'none';
      if (emptyEl) emptyEl.style.display = 'none';
    });
  }
  if (tabCode) {
    tabCode.addEventListener('click', () => {
      tabCode.classList.add('active');
      if (tabDemo) tabDemo.classList.remove('active');
      if (iframe) iframe.style.display = 'none';
      if (codePre) codePre.style.display = 'block';
      if (emptyEl) emptyEl.style.display = 'none';
    });
  }
  if (copyBtn) {
    copyBtn.addEventListener('click', () => {
      const val = panel.dataset.lastCode || panel.dataset.lastUrl || '';
      if (!val) return;
      navigator.clipboard.writeText(val);
      copyBtn.textContent = 'Copied';
      setTimeout(() => { copyBtn.textContent = 'Copy'; }, 1400);
    });
  }

  const params = new URLSearchParams(window.location.search);
  const previewParam = params.get('preview');
  if (previewParam && previewParam.startsWith('/previews/')) {
    openUrlInSidePanel(previewParam);
  }
})();

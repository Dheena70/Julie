# ChatEngine getResponse Execution & Block Map
This map documents every distinct sequential block in `ChatEngine.java`'s `getResponse` method in exact execution order (top-down / first-match-wins).

| # | Lines | Block Name / Description | Labels it can return | Side effects without return | Locals it reads / changes |
|---|-------|--------------------------|----------------------|------------------------------|---------------------------|
| 1 | L383-L390 | Exception Wrapper / Pre-validation | `fallback` | None | message, sessionId, isVoiceOrigin |
| 2 | PendingEmergencyHandler.java | Section 0: Active Pending Emergency Check | `jarvis_emergency`, `jarvis_emergency_cancelled`, `jarvis_emergency_pending` | Calls EmergencyManager.broadcastEmergency, resets pendingEmergency | rawTrimLower, state.pendingEmergency |
| 3 | L423-L426 | Null / Blank Message Guard | `fallback` | None | message |
| 4 | EmergencyDistressHandler.java | Section 0B: Emergency Distress & Explicit SOS Precedence (Overrides ALL pending) | `jarvis_emergency_pending`, `jarvis_emergency_ask`, `fallback` | Schedules EMERGENCY_SCHEDULER 10s auto-fire, clears all non-emergency pending, sets pendingEmergency | rawTrimLower, state |
| 5 | PendingContactChoiceHandler.java | Section 0A: Pending Contact Choice Disambiguation | `jarvis_whatsapp_expired`, `jarvis_whatsapp_cancelled`, `jarvis_whatsapp_awaiting_content`, `jarvis_whatsapp_confirm`, `jarvis_whatsapp_choice` | Mutates state.pendingContactChoice, state.pendingAwaitingContent, state.pendingWhatsApp | rawTrimLower, state.pendingContactChoice |
| 6 | PendingAwaitingContentHandler.java | Section 0A: Pending WhatsApp Awaiting Content | `jarvis_whatsapp_expired`, `jarvis_whatsapp_cancelled`, `jarvis_whatsapp_family_broadcast_confirm`, `jarvis_whatsapp_confirm` | Mutates state.pendingAwaitingContent, state.pendingWhatsApp | rawTrimLower, message, state.pendingAwaitingContent |
| 7 | PendingWhatsAppConfirmHandler.java | Section 0A: Pending WhatsApp Final Confirmation | `jarvis_whatsapp_expired`, `jarvis_whatsapp_cancelled`, `jarvis_whatsapp_locked`, `jarvis_whatsapp_family_broadcast`, `jarvis_whatsapp` | Dispatches actions.sendWhatsApp, clears pendingWhatsApp | rawTrimLower, state.pendingWhatsApp |
| 8 | L430-L445 | Section 0A: Pending Name Confirmation | `jarvis_memory` | MemoryVault.learnFact, clears pendingNameCandidate | rawTrimLower, state.pendingNameCandidate |
| 9 | L446-L458 | Section 0A: Pending Forget All Confirmation | `jarvis_memory` | MemoryVault.forgetAll, clears pendingForgetAllConfirmation | rawTrimLower, state.pendingForgetAllConfirmation |
| 10 | L459-L479 | Section 0A: Pending Contact Save Confirmation | `fallback`, `jarvis_contact_saved` | ContactBook.addContact, ContactBook.save, clears pendingSaveContact | rawTrimLower, state.pendingSaveContact |
| 11 | L480-L499 | Section 0A: Pending Contact Remove Confirmation | `fallback`, `jarvis_contact_removed` | ContactBook.removeContact, ContactBook.save, clears pendingRemoveContact | rawTrimLower, state.pendingRemoveContact |
| 12 | L500-L503 | Section 0A: Stray Confirmation Guard (Nothing Pending) | `jarvis_nothing_pending` | None | rawTrimLower, state |
| 13 | L504-L575 | Section 0C: Screen Wake & PIN Step-Up Authentication | `jarvis_unlock`, `jarvis_pin_challenge`, `jarvis_pin_voice_refused`, `jarvis_pin_wrong`, `jarvis_pin_ok`, `jarvis_pin_not_set`, `jarvis_pin_locked`, `jarvis_authorize_access` | PinLockoutTracker recordAttempt/recordSuccess, actions.authorizeAccess, actions.wakeScreen | rawTrimLower, pinCandidate, isVoiceOrigin, state.pendingPinAction |
| 14 | L576-L618 | Section 0E: Natural Language Memory Learning Preprocessor & Secret Guard | `jarvis_memory`, `jarvis_memory_refused`, `jarvis_memory_confirm` | MemoryVault.processNaturalLanguageMemory side-effect learning; returns jarvis_memory on fact learned, or null/empty to continue chain | rawTrimLower, message |
| 15 | L619-L628 | Section 0A: Pending Slot Disambiguation (Timer Slot) | `jarvis_timer` | DurationParser.parse, actions.setTimer, clears pendingSlot | rawTrimLower, message, state.pendingSlot |
| 16 | L629-L641 | Cancel Commands (Timer, Alarm, Reminder) | `jarvis_timer_cancel`, `jarvis_alarm_cancel`, `jarvis_reminder_cancel` | actions.cancelTimer, actions.cancelAlarm, actions.cancelReminder | rawTrimLower |
| 17 | L642-L661 | Bare Commands (Timer, Alarm, Reminder Query / Defaults) | `jarvis_speech_stop`, `jarvis_timer_ask`, `jarvis_reminder_invalid`, `fallback` | Sets state.pendingSlot = 'timer' or sets default alarm/reminder | rawTrimLower, state |
| 18 | L662-L689 | Timer Fast-Path Handling (Set, List) | `jarvis_timer`, `jarvis_timer_invalid`, `fallback` | actions.setTimer, actions.listTimers | rawTrimLower, message |
| 19 | L690-L707 | Alarm Fast-Path Handling (Set) | `jarvis_alarm`, `jarvis_alarm_invalid`, `fallback` | actions.setAlarm | rawTrimLower, message |
| 20 | L708-L723 | Screenshot Fast-Path Handling | `jarvis_screenshot_refused` | actions.takeScreenshot, SecurityGuard logging | rawTrimLower, message |
| 21 | L724-L734 | Clipboard Handling & Secret Masking | `jarvis_clipboard` | actions.readClipboardText, SecretFilter.mask | rawTrimLower |
| 22 | L735-L767 | Voice Barge-In / Interruption & Close All Apps | `jarvis_speech_stop`, `jarvis_close_all` | actions.stopSpeech, actions.closeAllApps, sets pendingCloseAllTimestamp | rawTrimLower, state |
| 23 | L768-L789 | Security Action Approval Handler | `jarvis_security_approved`, `jarvis_security` | SecurityGuard approveAction, actions execution | rawTrimLower |
| 24 | L790-L814 | Security Action Rejection Handler | `jarvis_security_rejected`, `jarvis_security`, `jarvis_nothing_pending` | SecurityGuard rejectAction | rawTrimLower |
| 25 | L815-L823 | Security Audit Log Viewer | `jarvis_security_audit` | SecurityGuard readAuditLog | rawTrimLower |
| 26 | L824-L885 | Legacy Contact Choice Block (Dead / Fallback) | `jarvis_whatsapp`, `jarvis_whatsapp_cancelled`, `jarvis_whatsapp_choice` | Legacy contact choice fallback | rawTrimLower, state.pendingContactChoice |
| 27 | L886-L893 | Contacts FAQ / Duplicate Name Query | `jarvis_contacts_faq` | None | rawTrimLower |
| 28 | L894-L909 | Ultron Stage Open & Close | `jarvis_ultron_open`, `jarvis_ultron_close` | actions.openUltronStage, actions.closeUltronStage | rawTrimLower |
| 29 | L910-L929 | Voice Gender Switching | `jarvis_voice_female`, `jarvis_voice_male` | actions.setVoiceGender | rawTrimLower |
| 30 | L930-L1000 | Language Switching (Tamil, Hindi, Kannada, etc.) | `jarvis_lang_tamil`, `jarvis_lang_hindi`, `jarvis_lang_kannada`, `jarvis_lang_malayalam`, `jarvis_lang_tanglish`, `jarvis_lang_english`, `jarvis_lang_unsupported` | Sets state.preferredLanguage per session | rawTrimLower, state |
| 31 | L1001-L1020 | Camera & Hand Gesture Controls | `jarvis_gesture_start`, `jarvis_gesture_stop` | actions.startGestureControl, actions.stopGestureControl | rawTrimLower |
| 32 | L1021-L1072 | 3D Hologram Models (Apex Style, User Face, Humanoid) | `jarvis_3d_model_user_face`, `jarvis_3d_model_humanoid`, `jarvis_3d_model_arc_reactor`, `jarvis_agent_mindmap`, `jarvis_system_health`, `jarvis_developer_agent` | None | rawTrimLower |
| 33 | L1073-L1145 | Context Awareness / Active Window / System Usage Inspection | `jarvis_active_window`, `jarvis_context_summary`, `jarvis_clipboard_analysis`, `jarvis_open_apps`, `jarvis_close_this` | actions.getActiveWindowTitle, actions.analyzeClipboard | rawTrimLower |
| 34 | L1146-L1191 | Deep Proactive & Smart Reminders Fast-Paths | `jarvis_session_report`, `jarvis_reminder_set`, `jarvis_reminder_list`, `jarvis_daily_briefing` | actions.setReminder, actions.listReminders, actions.cancelReminder | rawTrimLower |
| 35 | L1192-L1211 | 3D Holographic Model Building | *None (routes to CSV / fallback)* | None | rawTrimLower |
| 36 | L1212-L1246 | Emergency SOS Targeted Contact Alert | `jarvis_whatsapp` | actions.sendWhatsApp targeted emergency | rawTrimLower |
| 37 | L1247-L1314 | Contact Management: Show, Save, Remove, Import | `jarvis_contacts_show`, `jarvis_contact_exists`, `jarvis_contact_invalid`, `jarvis_contact_confirm`, `jarvis_contact_protected`, `jarvis_contact_confirm_remove`, `jarvis_whatsapp_unknown_contact`, `jarvis_contacts_import` | ContactBook show/save/remove/import | rawTrimLower, message, state |
| 38 | L1315-L1359 | Contact Knowledge: Family Members Query & Count | `jarvis_contacts_list`, `jarvis_contacts_count`, `jarvis_contacts_import` | EmergencyManager.getContacts, ContactBook.getContacts | rawTrimLower |
| 39 | L1360-L1487 | WhatsApp / Direct Messaging Dispatch & Recipient Disambiguation | `jarvis_whatsapp_confirm`, `jarvis_whatsapp_awaiting_content`, `jarvis_whatsapp_choice`, `jarvis_whatsapp_unknown_contact`, `jarvis_whatsapp_locked` | Sets state.pendingWhatsApp / pendingContactChoice, actions.sendWhatsApp | rawTrimLower, message, state |
| 40 | L1488-L1511 | Media Controls (Pause / Stop Media & Songs) | `jarvis_media_stop` | actions.pauseMedia, actions.stopMedia | rawTrimLower |
| 41 | L1512-L1533 | Screen Recording Management (Start, Stop) | `jarvis_screen_record_start`, `jarvis_screen_record_stop` | actions.startScreenRecording, actions.stopScreenRecording | rawTrimLower |
| 42 | L1534-L1581 | Workstation Power & Lock (Lock, Wake, Sleep, Standby) | `screen_wake`, `jarvis_unlock`, `jarvis_lock`, `jarvis_screen_off`, `system_sleep` | actions.lockWindows, actions.wakeScreen | rawTrimLower |
| 43 | L1582-L1603 | System Shutdown & Restart Commands | `jarvis_cancel_shutdown`, `jarvis_shutdown`, `jarvis_restart` | actions.shutdown, actions.restart, actions.cancelShutdown | rawTrimLower |
| 44 | L1604-L1655 | System Intruder & Security Surveillance Check | `jarvis_check_usage`, `jarvis_authorize_access`, `jarvis_resume_surveillance` | actions.checkSystemUsageStatus, actions.authorizeAccess | rawTrimLower |
| 45 | L1656-L1706 | Proactive Healthcare & Greeting Intent Check | `jarvis_health_care`, `fallback` | ProactiveManager checks, health care routine | rawTrimLower, state.preferredLanguage |
| 46 | L1707-L1754 | App Launch Directly via AppResolver | `jarvis_ultron_open`, `jarvis_app` | actions.launchApp | rawTrimLower |
| 47 | L1755-L1786 | Music & Song Playback (YouTube & Spotify) | `jarvis_play`, `jarvis_spotify` | actions.playMedia, actions.launchSpotify | rawTrimLower |
| 48 | L1787-L1868 | App Close Directly via AppResolver | `jarvis_close`, `jarvis_close_tab`, `jarvis_close_all`, `jarvis_ultron_close`, `jarvis_close_antigravity` | actions.closeApp, actions.closeTab | rawTrimLower |
| 49 | L1869-L1873 | Hardware, Battery & Telemetry Telemetry | `jarvis_battery` | actions.getBatteryStatus | rawTrimLower |
| 50 | L1874-L1891 | Image Generation Intent Fast-Path | `jarvis_generate_image`, `jarvis_generate_image_refused` | actions.generateImage | rawTrimLower |
| 51 | L1892-L1898 | 3D Water Simulation Fast-Path | `jarvis_3d_water` | actions.openWaterSimulation | rawTrimLower |
| 52 | L1899-L1967 | Video Editing Planning Fast-Path & Language Greeting | `jarvis_video_edit`, `jarvis_video_edit_refused`, `greeting`, `fallback` | VideoEditPlanner.plan, multi-lingual greeting postprocessor | rawTrimLower, state.preferredLanguage |
| 53 | L1968-L2217 | Dynamic Placeholder Replacements, Actions & Fallback Dispatch | `<csv_intents>`, `fallback` | Executes actions for CSV placeholders, logs chat, AI dispatch | message, currentSessionId, state |

## Key Architectural Invariants

1. **Top-Down Sequential Ordering (First-Match-Wins)**:
   Every block executes strictly in order. When extracting handlers into `List<IntentHandler>`, the list MUST maintain this exact sequence.

2. **Emergency SOS Priority Rule**:
   Emergency distress detection (Block 4) precedes all pending confirmation states (Blocks 5-12) and memory processing (Block 14). Any SOS distress phrase instantly clears all pending states via `state.clearNonEmergencyPending()` and initiates emergency escalation.

3. **Preprocessors as IntentHandlers**:
   Preprocessors (such as natural language memory learning in Block 14) are simply `IntentHandler` implementations that perform side effects and return `Optional.empty()` to allow subsequent handlers to inspect the message.

4. **Intent Label Partitioning**:
   - Total expected intent labels: **157**
   - Directly returned by Java code blocks (Blocks 1-52): **110**
   - Matched via CSV intent patterns in Block 53: **47**
   - Sum: 110 + 47 = 157 (100% mechanically covered with 0 unmapped).

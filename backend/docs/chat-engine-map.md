# ChatEngine getResponse Execution & Block Map
This map documents every distinct sequential block in `ChatEngine.java`'s `getResponse` method in exact execution order (top-down / first-match-wins).

| # | Lines | Block Name / Description | Labels it can return | Side effects without return | Locals it reads / changes |
|---|-------|--------------------------|----------------------|------------------------------|---------------------------|
| 1 | L389-L396 | Exception Wrapper / Pre-validation | `fallback` | None | message, sessionId, isVoiceOrigin |
| 2 | PendingEmergencyHandler.java | Section 0: Active Pending Emergency Check | `jarvis_emergency`, `jarvis_emergency_cancelled`, `jarvis_emergency_pending` | Calls EmergencyManager.broadcastEmergency, resets pendingEmergency | rawTrimLower, state.pendingEmergency |
| 3 | L429-L432 | Null / Blank Message Guard | `fallback` | None | message |
| 4 | EmergencyDistressHandler.java | Section 0B: Emergency Distress & Explicit SOS Precedence (Overrides ALL pending) | `jarvis_emergency_pending`, `jarvis_emergency_ask`, `fallback` | Schedules EMERGENCY_SCHEDULER 10s auto-fire, clears all non-emergency pending, sets pendingEmergency | rawTrimLower, state |
| 5 | PendingContactChoiceHandler.java | Section 0A: Pending Contact Choice Disambiguation | `jarvis_whatsapp_expired`, `jarvis_whatsapp_cancelled`, `jarvis_whatsapp_awaiting_content`, `jarvis_whatsapp_confirm`, `jarvis_whatsapp_choice` | Mutates state.pendingContactChoice, state.pendingAwaitingContent, state.pendingWhatsApp | rawTrimLower, state.pendingContactChoice |
| 6 | PendingAwaitingContentHandler.java | Section 0A: Pending WhatsApp Awaiting Content | `jarvis_whatsapp_expired`, `jarvis_whatsapp_cancelled`, `jarvis_whatsapp_family_broadcast_confirm`, `jarvis_whatsapp_confirm` | Mutates state.pendingAwaitingContent, state.pendingWhatsApp | rawTrimLower, message, state.pendingAwaitingContent |
| 7 | PendingWhatsAppConfirmHandler.java | Section 0A: Pending WhatsApp Final Confirmation | `jarvis_whatsapp_expired`, `jarvis_whatsapp_cancelled`, `jarvis_whatsapp_locked`, `jarvis_whatsapp_family_broadcast`, `jarvis_whatsapp` | Dispatches actions.sendWhatsApp, clears pendingWhatsApp | rawTrimLower, state.pendingWhatsApp |
| 8 | PendingNameConfirmHandler.java | Section 0A: Pending Name Confirmation | `jarvis_memory` | MemoryVault.learnFact, clears pendingNameCandidate | rawTrimLower, state.pendingNameCandidate |
| 9 | PendingForgetAllConfirmHandler.java | Section 0A: Pending Forget All Confirmation | `jarvis_memory` | MemoryVault.forgetAll, clears pendingForgetAllConfirmation | rawTrimLower, state.pendingForgetAllConfirmation |
| 10 | PendingContactSaveHandler.java | Section 0A: Pending Contact Save Confirmation | `fallback`, `jarvis_contact_saved` | ContactBook.addContact, ContactBook.save, clears pendingSaveContact | rawTrimLower, state.pendingSaveContact |
| 11 | PendingContactRemoveHandler.java | Section 0A: Pending Contact Remove Confirmation | `fallback`, `jarvis_contact_removed` | ContactBook.removeContact, ContactBook.save, clears pendingRemoveContact | rawTrimLower, state.pendingRemoveContact |
| 12 | PendingSlotHandler.java | Section 0A: Pending Slot Disambiguation (Timer Slot) | `jarvis_timer` | DurationParser.parse, actions.setTimer, clears pendingSlot | rawTrimLower, message, state.pendingSlot |
| 13 | StrayConfirmationHandler.java | Section 0A: Stray Confirmation Guard (Nothing Pending) | `jarvis_nothing_pending` | None | rawTrimLower, state |
| 14 | PinStepUpHandler.java | Section 0C: Screen Wake & PIN Step-Up Authentication | `jarvis_unlock`, `jarvis_pin_challenge`, `jarvis_pin_voice_refused`, `jarvis_pin_wrong`, `jarvis_pin_ok`, `jarvis_pin_not_set`, `jarvis_pin_locked`, `jarvis_authorize_access` | PinLockoutTracker recordAttempt/recordSuccess, actions.authorizeAccess, actions.wakeScreen | rawTrimLower, pinCandidate, isVoiceOrigin, state.pendingPinAction |
| 15 | L436-L477 | Section 0E: Natural Language Memory Learning Preprocessor & Secret Guard | `jarvis_memory`, `jarvis_memory_refused`, `jarvis_memory_confirm` | MemoryVault.processNaturalLanguageMemory side-effect learning; returns jarvis_memory on fact learned, or null/empty to continue chain | rawTrimLower, message |
| 16 | L478-L490 | Cancel Commands (Timer, Alarm, Reminder) | `jarvis_timer_cancel`, `jarvis_alarm_cancel`, `jarvis_reminder_cancel` | actions.cancelTimer, actions.cancelAlarm, actions.cancelReminder | rawTrimLower |
| 17 | L491-L510 | Bare Commands (Timer, Alarm, Reminder Query / Defaults) | `jarvis_speech_stop`, `jarvis_timer_ask`, `jarvis_reminder_invalid`, `fallback` | Sets state.pendingSlot = 'timer' or sets default alarm/reminder | rawTrimLower, state |
| 18 | L511-L538 | Timer Fast-Path Handling (Set, List) | `jarvis_timer`, `jarvis_timer_invalid`, `fallback` | actions.setTimer, actions.listTimers | rawTrimLower, message |
| 19 | L539-L556 | Alarm Fast-Path Handling (Set) | `jarvis_alarm`, `jarvis_alarm_invalid`, `fallback` | actions.setAlarm | rawTrimLower, message |
| 20 | L557-L572 | Screenshot Fast-Path Handling | `jarvis_screenshot_refused` | actions.takeScreenshot, SecurityGuard logging | rawTrimLower, message |
| 21 | L573-L583 | Clipboard Handling & Secret Masking | `jarvis_clipboard` | actions.readClipboardText, SecretFilter.mask | rawTrimLower |
| 22 | L584-L618 | Voice Barge-In / Interruption & Close All Apps | `jarvis_speech_stop`, `jarvis_close_all` | actions.stopSpeech, actions.closeAllApps, sets pendingCloseAllTimestamp | rawTrimLower, state |
| 23 | L619-L640 | Security Action Approval Handler | `jarvis_security_approved`, `jarvis_security` | SecurityGuard approveAction, actions execution | rawTrimLower |
| 24 | L641-L667 | Security Action Rejection Handler | `jarvis_security_rejected`, `jarvis_security`, `jarvis_nothing_pending` | SecurityGuard rejectAction | rawTrimLower |
| 25 | L668-L676 | Security Audit Log Viewer | `jarvis_security_audit` | SecurityGuard readAuditLog | rawTrimLower |
| 26 | L677-L736 | Secondary Contact Disambiguation Choice Resolution | `jarvis_whatsapp_cancelled`, `jarvis_whatsapp_choice`, `jarvis_whatsapp` | Legacy second check for state.pendingContactChoice | message, state.pendingContactChoice |
| 27 | L737-L746 | Multiple Contacts with Same Name FAQ | `jarvis_contacts_faq` | None | rawTrimLower |
| 28 | L747-L762 | Ultron Stage Open & Close Commands | `jarvis_ultron_open`, `jarvis_ultron_close` | UI 3D stage toggle | rawTrimLower |
| 29 | L763-L782 | Voice Gender Switching (Male/Female) | `jarvis_voice_female`, `jarvis_voice_male` | actions.switchVoiceGender | rawTrimLower |
| 30 | L783-L853 | Language Switching (Tamil, Hindi, Kannada, etc.) | `jarvis_lang_tamil`, `jarvis_lang_hindi`, `jarvis_lang_kannada`, `jarvis_lang_malayalam`, `jarvis_lang_tanglish`, `jarvis_lang_english`, `jarvis_lang_unsupported` | Sets state.preferredLanguage per session | rawTrimLower, state |
| 31 | L854-L873 | Camera & Hand Gesture Controls | `jarvis_gesture_start`, `jarvis_gesture_stop` | actions.startGestureControl, actions.stopGestureControl | rawTrimLower |
| 32 | L874-L925 | 3D Hologram Models (Apex Style, User Face, Humanoid) | `jarvis_3d_model_user_face`, `jarvis_3d_model_humanoid`, `jarvis_3d_model_arc_reactor`, `jarvis_agent_mindmap`, `jarvis_system_health`, `jarvis_developer_agent` | None | rawTrimLower |
| 33 | L926-L998 | Context Awareness / Active Window / System Usage Inspection | `jarvis_active_window`, `jarvis_context_summary`, `jarvis_clipboard_analysis`, `jarvis_open_apps`, `jarvis_close_this` | actions.getActiveWindowTitle, actions.analyzeClipboard | rawTrimLower |
| 34 | L999-L1044 | Deep Proactive & Smart Reminders Fast-Paths | `jarvis_session_report`, `jarvis_reminder_set`, `jarvis_reminder_list`, `jarvis_daily_briefing` | actions.setReminder, actions.listReminders, actions.cancelReminder | rawTrimLower |
| 35 | L1045-L1064 | 3D Holographic Model Building | *None (routes to CSV / fallback)* | None | rawTrimLower |
| 36 | L1065-L1099 | Emergency SOS Targeted Contact Alert | `jarvis_whatsapp` | actions.sendWhatsApp targeted emergency | rawTrimLower |
| 37 | L1100-L1167 | Contact Management: Show, Save, Remove, Import | `jarvis_contacts_show`, `jarvis_contact_exists`, `jarvis_contact_invalid`, `jarvis_contact_confirm`, `jarvis_contact_protected`, `jarvis_contact_confirm_remove`, `jarvis_whatsapp_unknown_contact`, `jarvis_contacts_import` | ContactBook show/save/remove/import | rawTrimLower, message, state |
| 38 | L1168-L1212 | Contact Knowledge: Family Members Query & Count | `jarvis_contacts_list`, `jarvis_contacts_count`, `jarvis_contacts_import` | EmergencyManager.getContacts, ContactBook.getContacts | rawTrimLower |
| 39 | L1213-L1340 | WhatsApp / Direct Messaging Dispatch & Recipient Disambiguation | `jarvis_whatsapp_confirm`, `jarvis_whatsapp_awaiting_content`, `jarvis_whatsapp_choice`, `jarvis_whatsapp_unknown_contact`, `jarvis_whatsapp_locked` | Sets state.pendingWhatsApp / pendingContactChoice, actions.sendWhatsApp | rawTrimLower, message, state |
| 40 | L1341-L1364 | Media Controls (Pause / Stop Media & Songs) | `jarvis_media_stop` | actions.pauseMedia, actions.stopMedia | rawTrimLower |
| 41 | L1365-L1386 | Screen Recording Management (Start, Stop) | `jarvis_screen_record_start`, `jarvis_screen_record_stop` | actions.startScreenRecording, actions.stopScreenRecording | rawTrimLower |
| 42 | L1387-L1434 | Workstation Power & Lock (Lock, Wake, Sleep, Standby) | `screen_wake`, `jarvis_unlock`, `jarvis_lock`, `jarvis_screen_off`, `system_sleep` | actions.lockWindows, actions.wakeScreen | rawTrimLower |
| 43 | L1435-L1456 | System Shutdown & Restart Commands | `jarvis_cancel_shutdown`, `jarvis_shutdown`, `jarvis_restart` | actions.shutdown, actions.restart, actions.cancelShutdown | rawTrimLower |
| 44 | L1457-L1515 | System Intruder & Security Surveillance Check | `jarvis_check_usage`, `jarvis_authorize_access`, `jarvis_resume_surveillance` | actions.checkSystemUsageStatus, actions.authorizeAccess | rawTrimLower |
| 45 | L1516-L1566 | Proactive Healthcare & Greeting Intent Check | `jarvis_health_care`, `fallback` | ProactiveManager checks, health care routine | rawTrimLower, state.preferredLanguage |
| 46 | L1567-L1614 | App Launch Directly via AppResolver | `jarvis_ultron_open`, `jarvis_app` | actions.launchApp | rawTrimLower |
| 47 | L1615-L1646 | Music & Song Playback (YouTube & Spotify) | `jarvis_play`, `jarvis_spotify` | actions.playMedia, actions.launchSpotify | rawTrimLower |
| 48 | L1647-L1718 | App Close Directly via AppResolver | `jarvis_close`, `jarvis_close_tab`, `jarvis_close_all`, `jarvis_ultron_close`, `jarvis_close_antigravity` | actions.closeApp, actions.closeTab | rawTrimLower |
| 49 | L1719-L1723 | Hardware, Battery & Telemetry Telemetry | `jarvis_battery` | actions.getBatteryStatus | rawTrimLower |
| 50 | L1724-L1741 | Image Generation Intent Fast-Path | `jarvis_generate_image`, `jarvis_generate_image_refused` | actions.generateImage | rawTrimLower |
| 51 | L1742-L1748 | 3D Water Simulation Fast-Path | `jarvis_3d_water` | actions.openWaterSimulation | rawTrimLower |
| 52 | L1749-L1817 | Video Editing Planning Fast-Path & Language Greeting | `jarvis_video_edit`, `jarvis_video_edit_refused`, `greeting`, `fallback` | VideoEditPlanner.plan, multi-lingual greeting postprocessor | rawTrimLower, state.preferredLanguage |
| 53 | L1818-L2069 | Dynamic Placeholder Replacements, Actions & Fallback Dispatch | `<csv_intents>`, `fallback` | Executes actions for CSV placeholders, logs chat, AI dispatch | message, currentSessionId, state |

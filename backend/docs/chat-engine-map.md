# ChatEngine getResponse Execution & Block Map

This map documents every distinct sequential block in `ChatEngine.java`'s `getResponse` method in exact execution order (top-down / first-match-wins).

| # | Lines | Block Name / Description | Labels it can return | Side effects without return | Locals it reads / changes |
|---|-------|--------------------------|----------------------|------------------------------|---------------------------|
| 1 | L368-L375 | Exception Wrapper / Pre-validation | `fallback` | None | message, sessionId, isVoiceOrigin |
| 2 | L376-L438 | Section 0: Active Pending Emergency Check | `jarvis_emergency`, `jarvis_emergency_cancelled`, `jarvis_emergency_pending` | Calls EmergencyManager.broadcastEmergency, resets pendingEmergency | rawTrimLower, state.pendingEmergency |
| 3 | L439-L443 | Null / Blank Message Guard | `fallback` | None | message |
| 4 | L444-L478 | Section 0A: Pending Contact Choice Disambiguation | `jarvis_whatsapp_expired`, `jarvis_whatsapp_cancelled`, `jarvis_whatsapp_awaiting_content`, `jarvis_whatsapp_confirm`, `jarvis_whatsapp_choice` | Mutates state.pendingContactChoice, state.pendingAwaitingContent, state.pendingWhatsApp | rawTrimLower, state.pendingContactChoice |
| 5 | L479-L486 | Section 0A-emg: Emergency Phrase Pending Reset | *None (preprocessor / fallthrough)* | Clears pending contact, awaiting content, and whatsapp on emergency phrases | rawTrimLower, state |
| 6 | L487-L511 | Section 0A: Pending WhatsApp Awaiting Content | `jarvis_whatsapp_expired`, `jarvis_whatsapp_cancelled`, `jarvis_whatsapp_family_broadcast_confirm`, `jarvis_whatsapp_confirm` | Mutates state.pendingAwaitingContent, state.pendingWhatsApp | rawTrimLower, message, state.pendingAwaitingContent |
| 7 | L512-L541 | Section 0A: Pending WhatsApp Final Confirmation | `jarvis_whatsapp_expired`, `jarvis_whatsapp_cancelled`, `jarvis_whatsapp_locked`, `jarvis_whatsapp_family_broadcast`, `jarvis_whatsapp` | Dispatches actions.sendWhatsApp, clears pendingWhatsApp | rawTrimLower, state.pendingWhatsApp |
| 8 | L542-L557 | Section 0A: Pending Name Confirmation | `jarvis_memory` | MemoryVault.learnFact, clears pendingNameCandidate | rawTrimLower, state.pendingNameCandidate |
| 9 | L558-L571 | Section 0A: Pending Forget All Confirmation | `jarvis_memory` | MemoryVault.forgetAll, clears pendingForgetAllConfirmation | rawTrimLower, state.pendingForgetAllConfirmation |
| 10 | L572-L592 | Section 0A: Pending Contact Save Confirmation | `fallback`, `jarvis_contact_saved`, `jarvis_contact_cancelled` | ContactBook.addContact, ContactBook.save, clears pendingSaveContact | rawTrimLower, state.pendingSaveContact |
| 11 | L593-L613 | Section 0A: Pending Contact Remove Confirmation | `fallback`, `jarvis_contact_removed`, `jarvis_contact_cancelled` | ContactBook.removeContact, ContactBook.save, clears pendingRemoveContact | rawTrimLower, state.pendingRemoveContact |
| 12 | L614-L638 | Section 0A: Pending Slot Disambiguation | `jarvis_whatsapp_confirm` | Mutates state.pendingSlot, sets pendingWhatsApp | rawTrimLower, state.pendingSlot |
| 13 | L639-L650 | Section 0A: Stray Confirmation Guard (Nothing Pending) | `fallback` | None | rawTrimLower, state |
| 14 | L651-L715 | Section 0B: Emergency SOS Full Broadcast Trigger | `jarvis_emergency`, `jarvis_emergency_pending` | Schedules EMERGENCY_SCHEDULER auto-fire, logs audit | rawTrimLower, state |
| 15 | L716-L750 | Section 0C: Voice Origin PIN Rejection Guard | `jarvis_pin_voice_refused` | Refuses PIN if isVoiceOrigin is true | rawTrimLower, isVoiceOrigin, state.pendingPinAction |
| 16 | L751-L804 | Section 0D: Step-Up PIN Authentication & Lockout | `jarvis_pin_locked`, `jarvis_pin_ok`, `jarvis_pin_not_set`, `jarvis_pin_mismatch`, `jarvis_authorize_access` | PinLockoutTracker recordAttempt / recordSuccess, actions.authorizeAccess | rawTrimLower, pinCandidate, state.pendingPinAction |
| 17 | L805-L836 | Section 0E: Natural Language Memory Learning Preprocessor | `jarvis_memory` | MemoryVault.processNaturalLanguageMemory side-effect learning; may return null to let chain continue! | rawTrimLower, message |
| 18 | L837-L856 | Section 0F: Memory Recall Query Handler | `jarvis_memory` | MemoryVault.recall | rawTrimLower |
| 19 | L857-L868 | Section 0G: Memory Forget Specific Fact Handler | `jarvis_memory` | MemoryVault.forget | rawTrimLower |
| 20 | L869-L878 | Section 0H: Memory Forget All Request Handler | `jarvis_memory` | Sets state.pendingForgetAllConfirmation = true | rawTrimLower, state |
| 21 | L879-L893 | Section 0I: Candidate Name Memory Interceptor | `jarvis_memory` | Sets state.pendingNameCandidate = candidate | rawTrimLower, message, state |
| 22 | L894-L953 | Close All Applications & Confirmation | `jarvis_close_all` | Sets state.pendingCloseAllTimestamp, actions.closeAllApps | rawTrimLower, state |
| 23 | L954-L974 | Security Action Approval Handler | `jarvis_security_approved`, `jarvis_security` | SecurityGuard.approveAction, ChatbotServer.executePendingAction | rawTrimLower, currentSessionId |
| 24 | L975-L997 | Security Action Rejection Handler | `jarvis_security_rejected`, `jarvis_security` | SecurityGuard.rejectAction | rawTrimLower, currentSessionId |
| 25 | L998-L1007 | Security Audit Log Viewer | `jarvis_security_audit` | SecurityGuard.readAuditTrail | rawTrimLower |
| 26 | L1008-L1073 | Legacy Contact Choice Block (Dead / Fallback) | `jarvis_whatsapp`, `jarvis_whatsapp_cancelled`, `jarvis_whatsapp_choice` | Legacy contact choice fallback | lower, state.pendingContactChoice |
| 27 | L1074-L1083 | Contacts FAQ / Duplicate Name Query | `jarvis_contacts_faq` | None | rawTrimLower |
| 28 | L1084-L1144 | Direct Phone Dial / Call Confirmation | `jarvis_call_confirm` | Phone regex match, requests call confirmation | rawTrimLower |
| 29 | L1145-L1208 | Supported Language Switching (Tamil, Hindi, Kannada, etc.) | `jarvis_lang_tamil`, `jarvis_lang_hindi`, `jarvis_lang_kannada`, `jarvis_lang_malayalam`, `jarvis_lang_tanglish`, `jarvis_lang_english`, `jarvis_lang_unsupported` | Sets state.preferredLanguage per session | rawTrimLower, state |
| 30 | L1209-L1261 | 3D Hologram Models (Arc Reactor, Humanoid, Face, Mindmap, Health) | `jarvis_3d_model_user_face`, `jarvis_3d_model_humanoid`, `jarvis_3d_model_arc_reactor`, `jarvis_agent_mindmap`, `jarvis_system_health` | None | rawTrimLower |
| 31 | L1262-L1281 | Active Window Inspection | `jarvis_active_window` | actions.getActiveWindowTitle | rawTrimLower |
| 32 | L1282-L1319 | Clipboard Analysis & Read | `jarvis_clipboard_analysis`, `jarvis_clipboard` | actions.analyzeClipboard, actions.readClipboardText | rawTrimLower |
| 33 | L1320-L1374 | Timer Registry Integration (Set, List, Cancel Timer) | `jarvis_timer`, `jarvis_timer_list`, `jarvis_timer_cancel` | TimerRegistry.registerTimer, TimerRegistry.cancelTimer | rawTrimLower |
| 34 | L1375-L1424 | Alarm Management (Set Alarm) | `jarvis_alarm` | actions.setAlarm | rawTrimLower |
| 35 | L1425-L1496 | Reminder Management (Set, List, Cancel Reminder) | `jarvis_reminder_set`, `jarvis_reminder_list`, `jarvis_reminder_cancel` | actions.setReminder, actions.cancelReminder | rawTrimLower |
| 36 | L1497-L1522 | Contact Management: Family Members Query | `jarvis_contacts_list` | EmergencyManager.getContacts | rawTrimLower |
| 37 | L1523-L1551 | Contact Management: Show Contacts (Masked) | `jarvis_contacts_show` | ContactBook.getAllContacts (masked) | rawTrimLower |
| 38 | L1552-L1572 | Contact Management: Import Contacts (.vcf) | `jarvis_contacts_import` | ContactBook.importVcf | rawTrimLower |
| 39 | L1573-L1604 | Contact Management: Save Contact Request | `jarvis_contact_exists`, `jarvis_contact_invalid`, `jarvis_contact_confirm` | Sets state.pendingSaveContact | rawTrimLower, message, state |
| 40 | L1605-L1622 | Contact Management: Remove Contact Request | `jarvis_contact_protected`, `jarvis_whatsapp_unknown_contact`, `jarvis_contact_confirm_remove` | Sets state.pendingRemoveContact | rawTrimLower, message, state |
| 41 | L1623-L1699 | WhatsApp Messaging Dispatch & Recipient Disambiguation | `jarvis_whatsapp_confirm`, `jarvis_whatsapp_awaiting_content`, `jarvis_whatsapp_choice`, `jarvis_whatsapp_unknown_contact` | Sets state.pendingWhatsApp / pendingContactChoice | rawTrimLower, message, state |
| 42 | L1700-L1722 | Screen Recording Management (Start, Stop) | `jarvis_screen_record_start`, `jarvis_screen_record_stop` | actions.startScreenRecording, actions.stopScreenRecording | rawTrimLower |
| 43 | L1723-L1754 | Video Edit Planning (Cut, Trim, Merge, Split) | `jarvis_video_edit` | Pure VideoEditPlanner.plan | rawTrimLower |
| 44 | L1755-L1785 | Media Playback Controls (Play, Pause, Stop, Volume) | `jarvis_play`, `jarvis_pause`, `jarvis_stop`, `jarvis_volume` | actions.playMedia, actions.pauseMedia, actions.setVolume | rawTrimLower |
| 45 | L1786-L1815 | System Intruder & Security Surveillance Check | `jarvis_check_usage`, `jarvis_surveillance` | actions.checkSystemUsageStatus | rawTrimLower |
| 46 | L1816-L1838 | Surveillance Trust Authorization | `jarvis_authorize_access` | actions.authorizeAccess | rawTrimLower |
| 47 | L1839-L1883 | Proactive Healthcare & Greeting Intent Check | `jarvis_health_care`, `greeting` | ProactiveManager personal health care / daily briefing | rawTrimLower, state.preferredLanguage |
| 48 | L1884-L1930 | System Power Commands (Shutdown, Restart, Sleep, Lock, Signout) | `jarvis_power`, `jarvis_power_cancel`, `jarvis_lock_windows` | actions.shutdown, actions.restart, actions.lockWindows | rawTrimLower |
| 49 | L1931-L2010 | App Launch / Close Management via AppResolver | `jarvis_app`, `jarvis_close` | actions.launchApp, actions.closeApp | rawTrimLower |
| 50 | L2011-L2120 | CSV Predefined Intent Pattern Matching Loop | `<csv_intents>`, `fallback` | Matches data/intents.csv patterns by score; template substitutions | rawTrimLower, message |
| 51 | L2121-L2220 | Template Placeholder Replacements & Action Dispatch | `<csv_intents>` | Executes actions for placeholders ({open_...}, {vol_...}) | response, actions |
| 52 | L2221-L2250 | Language-Aware Greeting Postprocessor | `greeting` | Translates greeting to Tamil / Kannada / Hindi if preferredLanguage set | result, state.preferredLanguage |
| 53 | L2251-L2406 | Fallback & AiClient Dispatch | `fallback` | ChatLogger.logChat, outgoing SecretFilter.mask | message, currentSessionId |

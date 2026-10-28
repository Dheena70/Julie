# Dead Code and Deprecated Blocks Inventory

This document tracks verified dead or superseded blocks identified during the ChatEngine decomposition.

## 1. Block 5 (Section 0A-emg: Emergency Phrase Pending Reset)
- **Original Location**: `ChatEngine.java` lines 479-486 (commit `b201c8d`), positioned between `pendingContactChoice` and `pendingAwaitingContent`.
- **Original Function**: Cleared non-emergency pending states if `isEmergencyPhrase` matched (`sos`, `emergency`, `help me`, `i am in danger`, `danger`).
- **Superseded By**: Commit `1a8c954` elevated Emergency Distress handling to the top of the chain (Section 0B), before all pending states. Distress matches now invoke `state.clearNonEmergencyPending()` directly before entering countdown or ask-tier mode.
- **Reachability Status**: Confirmed completely dead / unreachable. Retired in commit `1a8c954`. Counter verification across all 458 differential rows and 429 golden rows confirms 0 hits.

## 2. Duplicate Pending Contact Choice Check
- **Location**: `ChatEngine.java` lines 911-970 (Section 0A in lower priority action block).
- **Original Function**: Evaluated contact disambiguation choice resolution.
- **Reachability Status**: Dead code. The top-level `pendingContactChoice` handler (lines 427-458) exhaustively handles all valid index selections, invalid attempt limits, timeouts, and cancellations, clearing `state.pendingContactChoice = null` on all paths or returning `jarvis_whatsapp_choice`. Therefore, `state.pendingContactChoice != null` is never true at line 911. Retained as-is pending final cleanup phase.

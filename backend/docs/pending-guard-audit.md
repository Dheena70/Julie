# Pending State x Confirmation Word Audit & Matrix Findings

This document audits the interaction between all 12 pending conversational states and 11 common confirmation/control follow-up phrases in `ChatEngine` (verified against `LegacyChatEngineOracle` in `ChatEngineDifferentialTest`).

## Matrix Dimensions
- **Setups (12)**:
  1. `message dad` (awaiting content)
  2. `message ravi` (contact choice disambiguation)
  3. `send whatsapp to dad hi` (whatsapp final confirmation)
  4. `my name is Ravi` (name introduction confirmation)
  5. `forget everything` (forget all memories confirmation)
  6. `save contact tester 9876500000` (contact save confirmation)
  7. `remove contact tester` (contact remove confirmation)
  8. `timer` (pending slot disambiguation)
  9. `authorize access` (PIN step-up challenge)
  10. `close all apps` (destructive close-all confirmation)
  11. `sos` (emergency auto-fire countdown)
  12. `null` (fresh session / nothing pending)
- **Follow-ups (11)**:
  `yes`, `confirm`, `cancel`, `reject`, `no`, `stop`, `1`, `2`, `hello`, `4821`, `""`
- **Total Test Cases**: 12 x 11 = 132 tests (verified 100% differential parity, 590 total passed).

---

## Unexpected Legacy Behaviors & Gaps

### 1. `authorize access` + `yes` -> `jarvis_nothing_pending`
- **Mechanism**: `authorize access` arms `state.pendingPinAction = "authorize_access"` (Block 14). However, `StrayConfirmationHandler` (Block 13) executes before Block 14 and matches bare `"yes"`.
- **Observed Behavior**: Returning `"Nothing pending, Boss."` (`jarvis_nothing_pending`).
- **Impact**: When the user receives the PIN prompt and responds with "yes", Julie replies that nothing is pending, even though `pendingPinAction` remains in state for 30 seconds.

### 2. `close all apps` + `yes` -> `jarvis_nothing_pending`
- **Mechanism**: `close all apps` prompts "Close all apps? Unsaved work will be lost. Say 'confirm' to proceed." and sets `state.pendingCloseAllTimestamp` (Block 22).
- **Observed Behavior**: Follow-up `"yes"` is intercepted by `StrayConfirmationHandler` (Block 13) which returns `"Nothing pending, Boss."` (`jarvis_nothing_pending`).
- **Parity**: Follow-up `"confirm"` correctly bypasses Block 13 and executes `actions.closeAllApps()` at Block 22.

### 3. `authorize access` + `cancel` / `reject` / `no`
- **Mechanism**: Cancel phrases do not clear `state.pendingPinAction`.
- **Observed Behavior**: "cancel" falls through to Block 16 (Cancel Commands) which only handles timer/alarm/reminder, resulting in fallback response while `pendingPinAction` stays active until 30s timeout.

### 4. `close all apps` + `cancel` / `reject` / `no`
- **Mechanism**: No explicit cancel handler for close-all timestamp.
- **Observed Behavior**: Returns fallback while `pendingCloseAllTimestamp` remains armed until 10s timeout.

### 5. Blank Input (`""`) Handling
- **Mechanism**: Section 0A handlers explicitly ignore empty/blank inputs (`ctx.lower().isEmpty()`), delegating them to Block 3 (Null / Blank Message Guard).
- **Observed Behavior**: Blank messages return `fallback` without corrupting or accidentally cancelling active non-emergency pending states. Only `PendingEmergencyHandler` (Block 2) inspects blank inputs to allow clock/auto-fire progression.

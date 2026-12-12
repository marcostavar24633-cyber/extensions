# PROJECT MANAGER PRO — Android

Native Kotlin APK, separate from Chrome extension. Main activity requests overlay permission and opens a collapsed floating control. Green means automation running, red means stopped; never report running without an active verified session. Expand inline settings; collapse protects controls. Drag handle, size and opacity, local profiles, command presets, live interval and command edits, counters and optional vibration.

## Architecture
- Overlay service: TYPE_APPLICATION_OVERLAY, foreground notification with stop action, explicit user start, no automatic sending after process restart.
- Accessibility adapter: opt-in, supported foreground packages only, semantic nodes rather than coordinates; do not overwrite drafts or send while generating. One attempt per command; uncertain result pauses. Stop on service limits or confirmation requests. No bypass of security controls.
- Session engine: immutable snapshots, one in-flight submission, apply edits at next iteration, monotonic timer, explicit stop and lifecycle cleanup.
- Android does not expose a reliable list of all running apps; show supported installed apps and observed active session, not fabricated background status. Background apps and locked screen cannot be reliably controlled via accessibility.

## Acceptance
Test overlay permission denial/revocation, drag bounds, rotation, collapse, stop, process death, manual drafts, duplicate prevention, offline recovery and unsupported UI. APK build and physical device testing required before release.

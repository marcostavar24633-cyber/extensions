# Manual account launcher — source-only first stage

The collapsed "Аккаунты" section is independent of the existing panel tabs. Each button is a manual request to bring the configured installed application forward; no browser URL, credentials, cookies, account identifiers, model selection, limit detection, or project transfer is executed. PWA: select an installed Chromium WebAPK from the user-visible launcher menu (long press to reselect). Browser shortcuts without a distinct Android application package may not be discoverable. Chrome and Firefox use their fixed package. The amber highlight means a matching foreground package was observed, not a verified account or website.

Before launching, stop and clear session/queue, cancel deferred model selection, discard the previous binding and require a new explicit trusted binding. If a gesture or send was in flight, do not launch; user must check earlier action and press again. A verified switch to another known browser also stops the existing automation; system UI/keyboard focus must not be interpreted as browser switch. Android can refuse foreground launch or hide overlays; no workaround is attempted.

Existing native trust is intentionally unchanged: Chrome requires the visible, unfocused, exact HTTPS chatgpt.com address. Firefox and WebAPK cannot be granted automation based only on package or label. Separate browser calibration, Firefox/PWA origin proof and real-device validation are pending; no browser-specific automation support is claimed. Use existing UNIQUE AI CORE PROJECT HANDOFF manually for project transfer, after verified checkpoint and claim.

## Test plan
- Run AccountSwitchPolicyTest (fixed packages, rejected arbitrary/malformed packages, foreground observation, changed browser).
- Compile, Android unit/lint and existing emulator regression once owner authorizes APK-generating CI.
- Realme: install the validated compatible release only after approval. Three independent authenticated sessions are owner-managed. Check manual launcher, PWA selection, absent app, collapse/restore, repeated switches, pending send/model gesture refusal, no stale binding, no automatic send/replay, and explicit Chrome rebind. Confirm Firefox/PWA cannot execute until origin and calibration gates are implemented and tested.
- No APK build, signing, release, or changed applicationId in this source-only stage.

## Diagnostic and visual package
The account controls use the existing graphite surfaces with a dedicated amber accent, 48dp touch targets, and accessible labels. In Diagnostics, check all account launcher capabilities, copy problems, or copy a complete redacted report. Availability is resolved launcher only; neither foreground package nor availability proves an authenticated account or trusted origin. No chat text, URLs, package identifiers, credentials or automatic actions are included in these new reports. PWA/Firefox automation remains gated.

## Gmail shortcut
A single 48dp Gmail button opens the internal mailbox editor (preselects only the observed browser slot). Three independent local email labels may be saved or cleared explicitly. The user selects a slot and opens the installed Gmail app, then manually chooses its mailbox. No Gmail/account API, OAuth, mail reading, sending, account switching, URI/email extra or credentials are used. The mailbox labels are excluded from Android backup and device transfer, and only counts/availability appear in account diagnostics. A pending action blocks opening the settings activity until checked; session and previous trust are cleared. Actual Gmail behavior needs physical QA.

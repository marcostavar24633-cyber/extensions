# AutoClick Pro Cloud

Cloud mode is independent of Android accessibility and existing ChatGPT sessions. Use Cloudflare Workers for authenticated control, Durable Objects for serialized session state, and Workflows for bounded asynchronous jobs. Use GitHub scoped credentials and a separately billed AI API or Workers AI. Never reuse browser cookies or bypass account limits.

## Milestones
1. Authenticated session control API, persistent state and audit trail.
2. Idempotent job execution, pause/stop, live settings and retry limits.
3. Read-only GitHub progress checks and AI decision proposals.
4. Explicitly authorized branch/PR writes, CI checks and human approval for sensitive actions.
5. Android/PWA dashboard and signed update distribution.

Deployment requires a Cloudflare account, authentication configuration and scoped credentials. No secrets belong in Git. Cloud mode must not claim to control existing ChatGPT chats.

## Progress snapshots

Authenticated GET /sessions/{id}/progress reads the configured GitHub branch and checks. The response retains head, observedAt, checks and truncated, and adds assessment. Each session stores its latest observation per repository and branch in Durable Object storage. Polling counts at most once per minute while all reported checks are successful. Three unchanged observations suggest review and five suggest another approved direction. This is advisory only. No jobs, writes to GitHub or changes of project are triggered. Missing, incomplete or running checks wait for evidence. A failed or cancelled check requires review.

Run node --test and node --check src/index.js locally. These tests use injected responses and do not verify deployment or live Cloudflare credentials.

# AutoClick Pro Cloud

Cloud mode is independent of Android accessibility and existing ChatGPT sessions. Use Cloudflare Workers for authenticated control, Durable Objects for serialized session state, and Workflows for bounded asynchronous jobs. Use GitHub scoped credentials and a separately billed AI API or Workers AI. Never reuse browser cookies or bypass account limits.

## Milestones
1. Authenticated session control API, persistent state and audit trail.
2. Idempotent job execution, pause/stop, live settings and retry limits.
3. Read-only GitHub progress checks and AI decision proposals.
4. Explicitly authorized branch/PR writes, CI checks and human approval for sensitive actions.
5. Android/PWA dashboard and signed update distribution.

Deployment requires a Cloudflare account, authentication configuration and scoped credentials. No secrets belong in Git. Cloud mode must not claim to control existing ChatGPT chats.

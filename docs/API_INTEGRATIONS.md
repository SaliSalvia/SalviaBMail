# API integrations and reliability contract

This app calls services directly from the Android device; there is no project-operated
API backend. Configure API credentials only in encrypted app settings. Never include
credentials, real recipient details, private reports, or provider response bodies in
issues, tests, documentation, or exported build artifacts.

## Integrations

| Integration | Request purpose | Authentication | Data sent |
|---|---|---|---|
| OpenAI-compatible AI providers (hcnsec, Google AI Studio, Groq, OpenRouter, user-added endpoints) | Model catalog/probe and copy generation | Provider-specific key; optional headers only for user-configured custom endpoints | Report evidence is sent to the selected provider for generation; user should review that provider's data retention/usage terms |
| You.com Search API | Public company-level context | `X-API-Key` | Search terms use the target's public domain/business context; do not send recipient contact data |
| Brevo transactional API | Deliver an explicitly approved email | `api-key`; stable message UUID is sent as the idempotency key | Recipient, content, and selected trial attachments |
| DNS-over-HTTPS resolvers | Sender DNS posture checks | No app credential | Sender domain and record type |
| Public company website snapshot | Read bounded public HTML for company context | No app credential | HTTP GET to the entered business domain; do not use this feature for private/internal hosts |
| User SMTP/IMAP | Sending or reading mail using the configured account | User credentials over TLS/STARTTLS | Mail content and mailbox traffic |

## Reliability behavior

- Provider requests use finite connect/read/call timeouts. A timeout after starting an email send is an ambiguous delivery outcome: the queue must not retry it automatically.
- Brevo's exact structured `400` response code `duplicate_parameter` is treated as an already-processed idempotency key. A plain error string containing the same phrase is not proof.
- `429` responses are rate limits, not delivery-success signals. Respect `Retry-After` in either supported HTTP representation (delta seconds or RFC 1123 date) before a bounded retry. Daily quota exhaustion should skip that model/provider for a cooldown period.
- Do not use SMTP `Message-ID` as a deduplication guarantee. An SMTP exception after `sendMessage` begins is `UNCERTAIN` and requires human reconciliation.
- AI output is untrusted. Only the local `QualityGate` can authorize approval; provider success alone never means that copy is safe or factual.

## Custom endpoint requirements

Use HTTPS endpoints with a valid public TLS certificate. A custom endpoint receives the configured API key and report context, so verify its operator, data handling, and terms before use. Avoid internal/private URLs and never configure extra headers with secrets beyond the intended provider credentials. The app does not promise that arbitrary OpenAI-compatible APIs have identical semantics, privacy, rate limits, or idempotency.

## Verification

The JVM suite exercises model-list parsing, quota classification, request dialect learning, and email-provider error mapping. These unit tests do not replace live provider contract tests, device tests, or vendor-side configuration verification. The remaining release evidence is tracked in [`P0_REMEDIATION_PLAN.md`](P0_REMEDIATION_PLAN.md).

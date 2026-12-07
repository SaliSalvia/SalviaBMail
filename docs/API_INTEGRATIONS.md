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

Custom AI endpoints implement the OpenAI-compatible **Chat Completions** contract (`POST .../chat/completions`, JSON `messages`, and a `choices[0].message` response). Model discovery at `GET .../models` is best-effort; when it is unavailable, the app can probe the selected/fallback model directly. This is a protocol contract, not a promise that every vendor-native API (for example, Anthropic Messages or arbitrary REST/GraphQL schemas) is interchangeable.

Use HTTPS with a valid certificate for production. HTTP is supported only after the user explicitly enables **Allow cleartext HTTP APIs** in network settings; this is intended for local/LAN inference servers and test endpoints. HTTP exposes API keys, prompts, report evidence and other request data to network observers. Never use it on an untrusted network or for production credentials. URL-embedded credentials are rejected; use the API-key/auth-header fields instead. Custom authentication headers and additional headers are supported.

Under normal operation the app keeps OkHttp's native Android TLS socket factory; it does not install a custom SSL socket factory globally. The optional user-CA compatibility layer is constructed only when explicitly enabled at app startup. A change from off to on requires a full app restart; a construction failure is surfaced in Settings.

The application uses Android's normal network stack through OkHttp, including the active system VPN, system DNS and ProxySelector. It does not force a VPN, bypass Android routing, disable TLS hostname verification, or accept invalid certificates. HTTPS-to-HTTP downgrade redirects are disabled centrally. A certificate-based TLS interception proxy requires the corresponding CA to be installed and the explicit compatibility option to be enabled. HTTP status and DNS/TLS/TCP/timeout failures are reported separately. DNS resolution failures, refused TCP connections and TLS handshakes are classified as definite pre-send failures and may safely fall back to another configured provider. Generic connection resets and response/read timeouts remain ambiguous after POST and do not trigger blind provider fallback.

The app does not promise that arbitrary OpenAI-compatible APIs have identical model catalogs, parameter support, privacy, rate limits, billing, or idempotency. Provider-specific authentication and request/response semantics must still match the selected endpoint.

## Verification

The JVM suite exercises model-list parsing, quota classification, request dialect learning, and email-provider error mapping. These unit tests do not replace live provider contract tests, device tests, or vendor-side configuration verification. The remaining release evidence is tracked in [`P0_REMEDIATION_PLAN.md`](P0_REMEDIATION_PLAN.md).

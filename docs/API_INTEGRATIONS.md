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

## Free-tier routing

- **Free-only mode is enabled by default.** The provider chain excludes HCNSEC, OpenAI, DeepSeek, Mistral, paid-only presets and any custom provider not explicitly marked as free-tier. A custom provider's free-tier checkbox is an operator attestation, not automatic proof of zero billing.
- Built-in no-cost quota providers are Google AI Studio, Groq Free and OpenRouter free variants. Quotas are account-, model-, region- and time-dependent; the app discovers model IDs at runtime and treats quota errors as provider/model availability signals rather than hard-coding daily allowances.
- OpenRouter free mode uses the documented `openrouter/free` router first, then only model IDs ending in `:free`. A $0 model price without the `:free` variant is not treated as guaranteed free access. OpenRouter currently documents 20 RPM and 50 RPD for free variants; failed requests can count toward the daily cap.
- Gemini's current free-tier text allowlist is `gemini-3.8-flash` followed by `gemini-3.5-flash-lite`; the official pricing table marks both standard text input/output as free of charge. Gemini 4 Hydrogen/Neon/Carbon and grounding tools are excluded from this zero-cost route. Google applies project/model-specific RPM, TPM and RPD limits; account eligibility and current limits must be checked in AI Studio.
- Groq's Free tier is zero-charge but has lower model-specific limits than Developer tier. The free allowlist currently includes `openai/gpt-oss-120b`, `openai/gpt-oss-20b`, and `qwen/qwen3.8-27b`; do not infer free status from the Developer-tier price table. Downgrading from Developer tier ends new usage-based charges, but outstanding invoices remain payable.
- OpenRouter's free-model RPM/RPD quotas are shared across its free model variants. The client now applies provider-wide cooldown after the shared cap is exhausted so it does not burn failed attempts against other free model IDs.
- Groq Chat Completions uses `max_completion_tokens` (the current documented field; `max_tokens` is deprecated). Its model list and rate-limit headers are treated as dynamic; the dashboard is authoritative for the account.
- Cohere's OpenAI-compatibility base is `https://api.cohere.ai/compatibility/v1`; its documented system-instruction mapping uses the `developer` role. The adapter maps the app's system message to `developer` for Cohere only; it does not alter other providers' messages.
- DeepSeek's current Chat Completions route is `https://api.deepseek.com/chat/completions` (without a `/v1` segment); its current model IDs include `deepseek-flash` and `deepseek-v4-pro`. The catalog uses `deepseek-flash` as its direct-probe fallback.
- Together AI's current public request host is `https://api.together.ai/v1/chat/completions` (the older `.xyz` host is not used by the current official quickstart). DeepInfra, Fireworks, SambaNova, Cerebras, Hugging Face and NVIDIA NIM use the provider-specific OpenAI-compatible routes recorded in the catalog; do not normalize them to a generic host-only `/v1` path.
- Promotional credits (for example, Cerebras credits), pay-as-you-go plans requiring purchased credits (for example, SambaNova), trial/prototyping-only access (for example, Cohere trial keys), experimentation-only access (for example, Mistral's free experimentation plan), and developer-only preview access (for example, NVIDIA NIM) are not labeled as recurring free production quota.
- Free-only generation is capped at two model passes per email. Model probing is limited to two candidates, health checks keep their small token budget, and the critic uses the same verified free model to avoid probing/using an unverified second model.

## Reliability behavior

- Provider requests use finite connect/read/call timeouts. A timeout after starting an email send is an ambiguous delivery outcome: the queue must not retry it automatically.
- Brevo's exact structured `400` response code `duplicate_parameter` is treated as an already-processed idempotency key. A plain error string containing the same phrase is not proof.
- `429` responses are rate limits, not delivery-success signals. Respect `Retry-After` (delta seconds or HTTP date) before at most one bounded retry; without a provider-supplied retry delay, stop rather than repeatedly consuming free requests. Daily quota exhaustion skips the model for a 24-hour in-memory cooldown.
- A generic `408`, `5xx`, lost response, malformed successful response or empty completion is treated as an ambiguous POST outcome; the app does not automatically resend it or fail over to another model/provider.
- Do not use SMTP `Message-ID` as a deduplication guarantee. An SMTP exception after `sendMessage` begins is `UNCERTAIN` and requires human reconciliation.
- AI output is untrusted. Only the local `QualityGate` can authorize approval; provider success alone never means that copy is safe or factual.

## Custom endpoint requirements

Custom AI endpoints implement the OpenAI-compatible **Chat Completions** contract (`POST .../chat/completions`, JSON `messages`, and a `choices[0].message` response). Model discovery at `GET .../models` is best-effort; when it is unavailable, the app can probe the selected/fallback model directly. This is a protocol contract, not a promise that every vendor-native API (for example, Anthropic Messages or arbitrary REST/GraphQL schemas) is interchangeable.

Use HTTPS with a valid certificate for production. HTTP is supported only after the user explicitly enables **Allow cleartext HTTP APIs** in network settings; this is intended for local/LAN inference servers and test endpoints. HTTP exposes API keys, prompts, report evidence and other request data to network observers. Never use it on an untrusted network or for production credentials. URL-embedded credentials are rejected; use the API-key/auth-header fields instead. Custom authentication headers and additional headers are supported.

Under normal operation the app keeps OkHttp's native Android TLS socket factory; it does not install a custom SSL socket factory globally. The optional user-CA compatibility layer is constructed only when explicitly enabled at app startup. A change from off to on requires a full app restart; a construction failure is surfaced in Settings.

The application uses Android's normal network stack through OkHttp, including the active system VPN, system DNS and ProxySelector. It does not force a VPN, bypass Android routing, disable TLS hostname verification, or accept invalid certificates. HTTPS-to-HTTP downgrade redirects are disabled centrally. A certificate-based TLS interception proxy requires the corresponding CA to be installed and the explicit compatibility option to be enabled. HTTP status and DNS/TLS/TCP/timeout failures are reported separately. DNS resolution failures, refused TCP connections and TLS handshakes are classified as definite pre-send failures and may safely fall back to another configured provider. Generic connection resets and response/read timeouts remain ambiguous after POST and do not trigger blind provider fallback.

The app does not promise that arbitrary OpenAI-compatible APIs have identical model catalogs, parameter support, privacy, rate limits, billing, or idempotency. Provider-specific authentication and request/response semantics must still match the selected endpoint.

## Verification

The JVM suite exercises model-list parsing, strict OpenRouter free-variant filtering, provider-aware free-model ranking, free-only provider-chain exclusion, bounded token budgets, quota classification, request dialect learning, and email-provider error mapping. These unit tests do not replace live provider contract tests, device tests, or vendor-side configuration verification. The remaining release evidence is tracked in [`P0_REMEDIATION_PLAN.md`](P0_REMEDIATION_PLAN.md).

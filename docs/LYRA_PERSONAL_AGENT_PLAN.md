# Lyra Personal Agent — Architecture Baseline

> Status: discovery baseline, 2026-12-13  
> Working branch: `feat/lyra-personal-agent`  
> Base: existing Lyra integration branch; `main` is not modified.

## Product invariants

1. **Agent parity before visual polish.** Lyra is the experience layer, not a replacement for the Zorv runtime.
2. **Preserve capabilities by default.** No existing Agent, tool, permission, runtime, integration, or data feature is removed as part of the redesign. Any proposed deprecation requires an explicit compatibility decision and migration path.
3. **Keep execution native.** Model requests, ReAct execution, tool dispatch, approval gates, persistence, and privileged actions remain in the native Kotlin runtime unless a later architecture decision explicitly changes this.
4. **Personalization is user-controlled.** Persona, memory, preferences, and proactive behavior must be inspectable, editable, and disableable. Sensitive actions remain permission-gated.
5. **No hidden-chain-of-thought UI.** The interface may show user-facing reasoning summaries, task plans, action events, tool inputs/outputs, progress, and approval requests; it must not expose private internal model reasoning.
6. **Protect the existing installation.** Keep the application ID and signing/update strategy unchanged until package identity, signing key, data migration, and upgrade compatibility have been deliberately verified.

## Current integration facts

- `LyraAgentChatScreen.kt` hosts `app/src/main/assets/lyra/index.html` in an Android WebView.
- The WebView bridge forwards user messages and navigation actions to native Kotlin.
- Native `QuroChatViewModel`, `QuroAgentTrace`, model configuration, persona state, and approval UI remain the execution/control plane.
- The current Lyra page has a custom dark observatory visual system, CSS glass-like message bubbles, a collapsible thinking-summary panel, and a basic tool-step list.
- The current native settings surface is an AlertDialog containing model configuration, thinking/memory/sub-agent toggles, persona selection, and conversation history entry points.
- The existing build workflow compiles `:app:assembleFullDebug` and uploads a 14-day debug APK artifact.

## Capability preservation inventory

This is a preservation map, not a claim that every feature has been independently regression-tested yet.

| Domain | Existing capability family | Migration rule |
|---|---|---|
| Agent runtime | ReAct loop, task-level planning/replanning, deliverability gate, sub-agents, multi-session isolation, checkpoints | Keep native execution semantics and lifecycle |
| Model layer | Cloud-compatible providers, reasoning controls, local MNN/llama.cpp inference, streaming and tool-call repair | Preserve provider configuration and fallback behavior |
| Tool system | Tool registry/router, built-in tools, progressive schema discovery, parallel read-only execution, serialized side effects | Preserve registration contracts, execution ordering, and error feedback |
| Permissions | Approval cards, L1–L5 privilege tiers, accessibility/Shizuku/root/Linux gates, audit behavior | Never silently elevate or auto-approve |
| Memory & knowledge | Semantic/episodic/procedural/work memory, auto-save preference, vector RAG and knowledge tools | Add transparency and user controls; do not silently change retention |
| Extensibility | Skills, MCP client/server and bridges, ACI, APK plugins and extension points | Preserve protocol and plugin compatibility |
| Device/runtime tools | Accessibility, files, apps, scheduler, terminal, Linux/proot, CMS runtimes, browser, code execution | Keep native capability adapters and permission checks |
| Communication | Speech STT/TTS, voice surfaces, Feishu, QQ, WeChat channels | Preserve background services and channel lifecycle |
| Rich output | Markdown/code, Mermaid, AIP documents/decks, GenUI, mini-apps, widgets, visual questions/popups | Keep rendering contracts and action bridges |
| Platform integration | Widgets, quick settings tiles, boot receivers, Tasker, external Agent bridge, default-app handlers | Preserve manifest declarations and exported-component security |

## Target experience architecture

- **Experience shell:** conversation timeline, composer, navigation, activity stream, responsive glass surfaces.
- **Persona:** identity, tone, interaction preferences, per-context behavior.
- **Memory:** explainable memory capture/retrieval, review/edit/delete controls, retention policy.
- **Agent activity:** task plan, progress, tool cards, approvals, results, errors, retry/cancel controls.
- **Model & providers:** provider endpoints, credentials, model selection, local model status.
- **Tools & integrations:** tools, MCP, ACI, Skills, plugins, connection health and permission scopes.
- **Automation:** schedules, triggers, background execution, notification preferences.
- **Settings center:** separate destination grouped by the domains above; avoid placing the full configuration surface in the main chat.

## Delivery sequence

### Phase 0 — Baseline and build reliability
- Maintain an isolated working branch.
- Make the APK workflow trigger on this branch.
- Record architecture and capability inventory.
- Establish a repeatable debug APK build and artifact retrieval path.

### Phase 1 — Native/Web boundary and parity tests
- Map the WebView bridge payloads and native event contracts.
- Add/identify regression coverage for send/stop, session switching, streaming, trace ordering, approval, persona, memory toggles, and tool results.
- Ensure UI changes cannot bypass native permission gates.

### Phase 2 — Agent activity experience
- Replace the plain tool list with expandable, structured action cards.
- Distinguish queued/running/succeeded/failed/awaiting-approval states.
- Show concise user-facing process summaries and results, not hidden chain-of-thought.
- Preserve full tool payloads behind explicit expansion and safe truncation.

### Phase 3 — Personalization and settings
- Create a dedicated settings destination.
- Add clear persona and memory controls, inspectability, and privacy boundaries.
- Keep provider credentials masked and stored through existing native configuration paths.

### Phase 4 — Visual system and release hardening
- Refine bubbles, typography, spacing, motion, icons, accessibility, and responsive behavior.
- Test on-device WebView behavior and native dialogs.
- Verify application ID, signing, versionCode, migration, and release build before any in-place upgrade.

## Known build workflow issue

The previous workflow push filter only named `feat/lyra-agent-chat`. The personal-agent branch must be included explicitly or pushes will not run CI automatically. This baseline change adds that branch without changing the Gradle build variant or signing behavior.

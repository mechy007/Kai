# Kai Engineering Spec — G1 Bridge Adapter, G2/T1 Proposer Runtime & C0 Cubism License Check

**Date:** 16 December 2026  
**Author:** Res (Researcher)  
**Target Repository:** `mechy007/Kai` (standalone Apache-2.0 Kotlin/Compose Android app)  
**Authority Sources (Read-Only):**
- `/data/user/0/ai.antigem/files/home/projects/.antigem-audit/agy_ide_bridge/` (AntiGem GPL-3.0 Go IDE Bridge, upstream commit `a8045999a45b31b46e1d0f0f75bc543b85cd102b`)
- `/data/user/0/ai.antigem/files/home/.antigem/uploads/237e97f0f6c445f8/KAI_Unified_Blueprint_v6_2.md` (§4.3, §6, §7, §8, §9, §11.1–11.6, §13.5–13.6, §17, §20.1, §21, Appendix A)
- `Live2D/CubismJavaSamples` & `Live2D/CubismJavaFramework` via GitHub API (`LICENSE.md`, `README.md`)
- Existing `mechy007/Kai` G0 codebase (`app/src/main/java/dev/kai/app/`, `docs/g0/`, `app/build.gradle.kts`)

> **Clean-Room Boundary Rule:** `mechy007/Kai` is licensed **Apache-2.0**; `.antigem-audit` is licensed **GPL-3.0**. Kai MUST NOT copy any Go or Kotlin source code from `.antigem-audit`. For G1, Kai acts strictly as an external localhost HTTP/WebSocket protocol client to a separately installed/running `agy_ide_bridge` process.

---

## 0. Verified Source Map

Every file path in this table is an exact repo-relative path verified against its respective source tree.

| Repository / Root | Repo-Relative File Path | Verified Purpose / Contract Covered |
|---|---|---|
| `.antigem-audit` | `agy_ide_bridge/main.go` | CLI flags, HTTP mux route registration, CORS, 256 MB body limit, panic recovery, `GuardResponse`, hub/agent lifecycle |
| `.antigem-audit` | `agy_ide_bridge/pkg/config/config.go` | Default port `1234`, bind `127.0.0.1`, `HomeDir`, `WorkspaceDir`, `AppDataDir`, `BrainDir`, `ProjectsBaseDir` |
| `.antigem-audit` | `agy_ide_bridge/pkg/security/security.go` | 12-char token generation (`~/.antigem_bridge/csrf_token.txt`), `x-ag<token>_9qx` framed header, `AuthMiddleware`, 30-attempt rate limiter, `GuardResponse`, AGY binary CSRF patcher |
| `.antigem-audit` | `agy_ide_bridge/pkg/ws/hub.go` | `/ws` WebSocket upgrader (`checkOrigin`), `?hub_csrf=1`, `hub_status` broadcast, client `ping`/`attach_session`/`abort`/`send_prompt` |
| `.antigem-audit` | `agy_ide_bridge/pkg/attention/attention.go` | `/api/attention` & `/api/attention/answer`, 400 ms coalesced `/ws` `attention` events, `Chat`/`Step`/`Item`/`Answer` models |
| `.antigem-audit` | `agy_ide_bridge/pkg/handlers/handlers.go` | Core REST handlers (`/api/health`, `/api/status`, `/api/shutdown`, `/api/conversations/*`, `/api/fs/*`, `/api/file/*`, `/api/projects/*`, `/api/mcp/config`, `/api/auth/*`) |
| `.antigem-audit` | `agy_ide_bridge/pkg/handlers/remote_handlers.go` | `/api/server/info`, `/api/auth/forward-callback`, `/api/git/clone` |
| `.antigem-audit` | `agy_ide_bridge/pkg/handlers/agy_cli.go` | `/api/agy/cli`, `/api/agy/cli/uninstall-info`, `/api/agy/cli/install`, `/api/agy/cli/update`, `/api/agy/cli/uninstall` |
| `.antigem-audit` | `agy_ide_bridge/pkg/handlers/agy_accounts.go` | `/api/agy/accounts` & `/api/agy/accounts/{save,switch,clear,delete}` |
| `.antigem-audit` | `agy_ide_bridge/pkg/handlers/agy_step.go` | `/api/agy/step` & `/api/agy/memory-steps` protobuf bridge to AGY Hub `:1235` |
| `.antigem-audit` | `agy_ide_bridge/pkg/handlers/agy_diag.go` | `/api/agy/hub/diag?voice=N` |
| `.antigem-audit` | `agy_ide_bridge/pkg/handlers/fs_explorer.go` | `/api/fs/{roots,browse,mkdir,stat,new,rename,chmod,transfer,delete,compress,extract,archive/list,search,raw,upload}` |
| `.antigem-audit` | `agy_ide_bridge/pkg/handlers/fs_site.go` | `/api/fs/site` |
| `.antigem-audit` | `agy_ide_bridge/pkg/handlers/git_handlers.go` | `/api/git/{status,init,config,branches,checkout,branch/create,stage,unstage,discard,commit,push,pull,stash,stash/pop,diff,log,commit/details,commit/diff,commit/content}` |
| `.antigem-audit` | `agy_ide_bridge/pkg/handlers/debug_report.go` | `/api/debug/report` (`agy=1`, `net=1`, `log=N`) and external host reachability probes |
| `.antigem-audit` | `agy_ide_bridge/pkg/models/types.go` | JSON response structs for models, quotas, instances, conversations, FS nodes, file edits |
| `.antigem-audit` | `agy_ide_bridge/pkg/models/git_types.go` | JSON request/response structs for Git handlers |
| `.antigem-audit` | `agy_ide_bridge/pkg/memory/http.go` | `/api/memory/*` HTTP router and JSON shapes |
| `.antigem-audit` | `agy_ide_bridge/pkg/localllm/localllm.go` | `/api/localllm/*` HTTP router, LiteRT-LM `0.18.1` AAR + Hugging Face catalog & settings |
| `.antigem-audit` | `agy_ide_bridge/pkg/localllm/download.go` | HF token header scoping (`*.huggingface.co`) and download job streaming |
| `.antigem-audit` | `agy_ide_bridge/pkg/checkpoint/http.go` | `/api/checkpoints/*` HTTP router |
| `.antigem-audit` | `agy_ide_bridge/pkg/claude/handlers.go` | `/api/claude/*` HTTP router & `/api/claude/session` WebSocket NDJSON relay |
| `.antigem-audit` | `agy_ide_bridge/pkg/claude/manager.go` | Claude `SpawnOptions`, `SessionState`, `bridge_state`/`bridge_line`/`bridge_error` WS frames |
| `.antigem-audit` | `agy_ide_bridge/pkg/claude/providers.go` | `/api/claude/providers*` custom Anthropic-compatible endpoints |
| `.antigem-audit` | `agy_ide_bridge/pkg/codex/handlers.go` | `/api/codex/*` HTTP router & `/api/codex/ws` (`bridge_state`/`bridge_line`) |
| `.antigem-audit` | `agy_ide_bridge/pkg/codex/manager.go` | Codex `PendingRequest` & event buffer structs |
| `.antigem-audit` | `agy_ide_bridge/pkg/codex/install.go` | Codex installer URLs (`chatgpt.com/codex/install.sh`, `api.github.com/repos/openai/codex/releases/latest`) |
| `.antigem-audit` | `agy_ide_bridge/pkg/opencode/manager.go` | `/api/opencode/*` HTTP router & `/api/opencode/x/{path}` reverse proxy with Basic auth |
| `.antigem-audit` | `agy_ide_bridge/pkg/opencode/capabilities.go` | `https://models.dev/api.json` catalog fetch & Ollama `/api/show` capability probe |
| `.antigem-audit` | `agy_ide_bridge/pkg/opencode/install.go` | OpenCode npm registry install (`https://registry.npmjs.org/...`) |
| `.antigem-audit` | `agy_ide_bridge/pkg/dsh/handlers.go` | `/api/dsh/*` HTTP router & `/api/dsh/ws` (`bridge_state`/`bridge_line`/`bridge_live`) |
| `.antigem-audit` | `agy_ide_bridge/pkg/dsh/manager.go` | DSH `PendingRequest` & `bridge_live` (`antigem/stream`) relay |
| `.antigem-audit` | `agy_ide_bridge/pkg/dsh/plugins.go` | `/api/dsh/plugins/*` & `/api/dsh/web` |
| `.antigem-audit` | `agy_ide_bridge/pkg/hub/telemetry_proxy.go` | `--no-telemetry` local CONNECT proxy blocking `play.googleapis.com` (Clearcut) |
| `Kai` | `app/build.gradle.kts` | Current G0 Gradle config (`minSdk 26`, `compileSdk 36`, `targetSdk 36`, Compose + Coroutines; no OkHttp/kotlinx.serialization yet) |
| `Kai` | `app/src/main/java/dev/kai/app/data/KaiSqliteOpenHelper.kt` | Existing SQLite v1 schema (`DB_VERSION = 1`, `KAI_SCHEMA_VERSION = 1`: `kai_meta`, `kai_note`, `kai_model_capability`, `kai_action_event`) |
| `Kai` | `app/src/main/java/dev/kai/app/data/KaiPersistenceModels.kt` | Existing `KaiNote`, `KaiAuditEvent`, `KaiIntegrity` (SHA-256 hash chain + secret redaction), `KaiBackupCodec` |
| `Kai` | `app/src/main/java/dev/kai/app/policy/ProviderPolicy.kt` | Existing `RouteClass`, `AccessMethod`, `BillingState`, `TermsState`, `QuotaHealth`, `ProviderRouteRecord`, `FreeOnlyProviderPolicy` |
| `Kai` | `app/src/main/java/dev/kai/app/runtime/KaiRuntimeState.kt` | Existing G0 `TaskPhase`, `EvidenceGrade`, `EvidenceRecord`, `KaiRuntimeAvatarBridge` |
| `Kai` | `docs/g0/S0_antigem_source_audit.md` | G0/S0 AntiGem baseline audit |
| `Kai` | `docs/g0/C0_character_and_overlay_feasibility.md` | G0/C0 two-mode overlay & Live2D feasibility baseline |

---

# Part I — G1 Localhost HTTP/WS Bridge Adapter Contract

## 1.1 Transport, Ports & Process Ownership

From `agy_ide_bridge/main.go` and `pkg/config/config.go`:
- **Default CLI Listen Address:** `http://127.0.0.1:1234` (`BIND` env / `--bind`, `PORT` env / `-p`/`--port`).
  - *Note:* When launched by AntiGem's Android app (`S0` §2.4), AntiGem passes `--port 1236` (release) or `1238` (debug) and `--hub-port 1237`/`1239`. Kai's adapter MUST accept a configurable `(host, port)` defaulting to `127.0.0.1:1234` (or `1236`/`1238` when connecting to an active AntiGem-managed bridge) and **MUST restrict default connections to loopback (`127.0.0.1` / `::1`)** unless an explicit remote/SSH-tunneled endpoint is configured and disclosed.
- **AGY Hub RPC Port:** `http://127.0.0.1:1235` (`--hub-port`, disabled with `--no-hub`).
- **HTTP Server Limits (`main.go`):**
  - `ReadHeaderTimeout`: `20s`; `IdleTimeout`: `180s`; no whole-request read/write timeout.
  - Non-upload request bodies (`Content-Type` not `multipart/form-data` or `application/octet-stream`): capped at `256 MiB` (`256 << 20`).
  - CORS headers (`main.go:714-722`): `Access-Control-Allow-Origin: *`, `Access-Control-Allow-Methods: GET, POST, PATCH, DELETE, OPTIONS`, `Access-Control-Allow-Headers: Content-Type, Authorization, *`.

## 1.2 Authentication Token, Framed CSRF Header & Security Rules

Verified in `agy_ide_bridge/pkg/security/security.go`:

1. **Token Format & Storage (`ResolveToken`):**
   - Length: **12 characters** from `[0-9a-z]`.
   - Resolution order: `--token` / `-t` CLI flag (if 12 chars) → `~/.antigem_bridge/csrf_token.txt` (dir `0700`, file `0600`) → newly generated cryptographic random token written to `csrf_token.txt`.
2. **20-Byte Framed HTTP Header (`BuildFramedHeader`):**
   - Format: `"x-ag" + <12-char-token> + "_9qx"` (exactly 20 bytes; tokens shorter than 12 chars are right-padded with spaces via `fmt.Sprintf("%-12s", token)`).
   - `AuthMiddleware` (`security.go:354-397`) checks whether the request contains header `http.CanonicalHeaderKey(framedHeader)` or raw/case-insensitive `framedHeader` with **any non-empty value** (e.g. `"1"` or the token itself).
   - **NEVER put the token in the URL query or path.** `AuthMiddleware` explicitly refuses URL tokens (`401 {"error":"unauthorized","message":"Missing or invalid AntiGem security token header"}`).
3. **Auth-Exempt Paths:**
   - Exact paths `/api/health`, `/health`, `/ping` bypass `AuthMiddleware` **only when `r.Header.Get("Upgrade") == ""`**. (Of these three, only `/api/health` is registered on `mux`; `/health` and `/ping` fall through to `404`.)
   - **WebSocket `/ws` is NEVER auth-exempt** and MUST send the 20-byte framed header during the HTTP upgrade handshake.
4. **Brute-Force Rate Limiter:**
   - `maxAuthFailures = 30` failed attempts within `failureWindow = 5m` per `clientIP(r)` triggers `429 Too Many Requests` with `Retry-After: 300` and body `{"error":"too_many_attempts","message":"Too many unauthorized requests. Try again later."}` for `blockDuration = 5m`.
   - `--no-proxy-headers` sets `security.TrustProxyHeaders = false` so `X-Forwarded-For` from loopback is ignored.
5. **Response Secret Scrubbing (`GuardResponse`):**
   - Strips any response header whose value (lowercased) contains the raw token or the 20-byte framed header name.
6. **AGY Hub CSRF Header:**
   - Unless `--no-agy-patch` is set, the bridge patches the `agy` binary in-place to replace `x-codeium-csrf-token` (`DefaultHeader`) with the same 20-byte `x-ag<token>_9qx` header name (`PatchAgyHeader`). The Hub's runtime CSRF token value is returned in `GET /api/status` (`hub.csrf_token`) and on `/ws?hub_csrf=1` (`hub_status.csrf_token`).
7. **WebSocket Origin & Proxy Header Isolation:**
   - `/ws` (`pkg/ws/hub.go:22-29`) rejects upgrades if `Origin` is non-empty and its host does not match `r.Host` (`strings.EqualFold(u.Host, r.Host)`). Native OkHttp/Android clients omit `Origin` and are accepted.
   - `/api/opencode/x/*` (`pkg/opencode/manager.go:579-585`) strips `x-ag*`, `authorization`, `cookie`, `origin`, and `referer` headers before proxying to `opencode serve`, replacing them with HTTP Basic auth (`opencode:<password>`).

## 1.3 Verified Endpoint Inventory & JSON Contracts

All JSON error envelopes use either `{"success": false, "error": "..."}` (note: many bridge handlers return HTTP `200` with `"success": false`, while malformed JSON returns `400`, missing sub-resources `404`, conflicts `409`, disabled agents `503`). Kai's client adapter MUST check **both** HTTP status codes and `"success": false` / `"error"` fields.

### A. Core Server, Hub, Health & Diagnostics

| Method & Path | Query / Request Body | Response JSON Shape | Source |
|---|---|---|---|
| `GET /api/health` | None (auth-exempt without `Upgrade`) | `{"status":"ok","timestamp":"<RFC3339>","version":"..."}` | `pkg/handlers/handlers.go:88-94` |
| `GET /api/status` | None | `{"status":"ok","uptime":<f64>,"timestamp":"...","version":"...","hub":{"active":bool,"status":"...","port":"1235","data_dir":"...","csrf_token":"...","address":"http://127.0.0.1:1235","error":"...","logs":[...]},"pool":{"activeSessions":0,"instances":[]}}` | `pkg/handlers/handlers.go:110-145` |
| `POST /api/shutdown` | Empty | `{"success":true,"message":"antiGem Go server is shutting down..."}` | `pkg/handlers/handlers.go:96-108` |
| `GET /api/server/info` | None | `{"version","os","arch","hostname","pid","home","workspaceDir","bind","port","hubPort","uptime","viaProxy","publicBase"}` | `pkg/handlers/remote_handlers.go:53-74` |
| `GET /api/debug/report` | `?agy=1&net=1&log=N` (max `3000`, default `400`) | `{"success":true,"report_version":1,"time_ms":i64,"bridge":{...},"system":{...},"processes":[...],"ports":{"bridge":...,"hub":...},"hub":{...},"agy":{...},"net":[...],"log":[...]}` (token/CSRF masked) | `pkg/handlers/debug_report.go:50-101` |
| `GET /api/models` (or `/refresh`) | None | `{"models":[]}` (stub in Go bridge; models live per-agent or in AGY Hub) | `pkg/handlers/handlers.go:147-149` |
| `GET /api/quotas` (or `/refresh`) | None | `{}` (stub in Go bridge) | `pkg/handlers/handlers.go:151-153` |
| `GET /api/instances` | None | `{"instances":[]}` | `pkg/handlers/handlers.go:155-159` |
| `POST /api/instances/{id}/terminate` | None | `{"status":"terminated","conversationId":"<id>"}` | `pkg/handlers/handlers.go:161-171` |
| `POST /api/abort` | `{"conversationId":"..."}` | `{"status":"aborted","conversationId":"..."}` | `pkg/handlers/handlers.go:418-427` |
| `GET /api/system-prompt` | `?conversationId=&workspaceDir=` | `{"conversationId":"...","systemPrompt":"..."}` | `pkg/handlers/handlers.go:429-448` |
| `GET /api/mcp/config` | None | `{"path":"~/.gemini/config/mcp_config.json","content":"<json string>"}` | `pkg/handlers/handlers.go:2143-2174` |
| `POST /api/mcp/config` | `{"content":"<json string>"}` | `{"success":true,"path":"..."}` (writes `0600` to primary & legacy `mcp_config.json`) | `pkg/handlers/handlers.go:2176-2206` |
| `GET /api/auth/login-url` | None | `{"loginUrl":"...","timestamp":"<RFC3339>","active":bool}` | `pkg/handlers/handlers.go:2408-2424` |
| `POST /api/auth/start-login` | None | `{"success":true,"message":"Login initiated on AGY Hub"}` | `pkg/handlers/handlers.go:2427-2452` |
| `POST /api/auth/forward-callback` | `{"url":"http://localhost:<port>/..."}` | `{"success":bool,"status":int,"message":"..."}` | `pkg/handlers/remote_handlers.go:81-142` |

### B. Main Bridge WebSocket (`/ws`) & Attention Feed (`/api/attention`)

**WebSocket Connection (`pkg/ws/hub.go`):**
- URL: `ws://127.0.0.1:<port>/ws` (or `?hub_csrf=1` to include `"csrf_token"` in `hub_status` messages).
- **On connect:** Immediately emits `{"type":"hub_status","status":"...","port":"...","error":"...","logs":[...],"csrf_token":"...(if hub_csrf=1)"}`.
- **Client → Server JSON frames (`clientMessage`):**
  - `{"type":"ping"}` → `{"type":"pong"}`
  - `{"type":"attach_session","conversationId":"..."}` → `{"type":"session_attached","conversationId":"...","isRunning":false}` followed by `{"type":"done","exitCode":0}`
  - `{"type":"abort","conversationId":"..."}` → `{"type":"aborted","conversationId":"..."}`
  - `{"type":"send_prompt",...}` → `{"type":"error","error":"Chat is managed directly via AGY Hub on port 1235"}`
- **Server → Client Broadcasts:**
  - `{"type":"hub_status", ...}` (`ws/hub.go:87-93`)
  - `{"type":"attention","chat":<Chat>}` (coalesced every `400ms`, `attention/attention.go:236`)
  - `{"type":"git_status_changed","project":"<dir>"}` (`handlers/handlers.go:79-86`)
  - `{"type":"auth_login_url","url":"...","timestamp":"<RFC3339>"}` (`handlers/handlers.go:2398-2404`)
  - `{"type":"agy_account_changed", ...}` (from `agy_accounts_watch_linux.go`)

**Attention REST API (`pkg/attention/attention.go`):**
- `GET /api/attention` → `{"success":true,"chats":[Chat...]}`
  - `Chat`: `{"agent":"claude|opencode|codex|dsh","id":"...","state":"working|done|error|stopped","step":{"kind":"run|read|edit|search|web|agent|plan|tool","text":"..."}?,"waiting":[Item...],"started":i64?,"ended":i64?,"final":"..."?,"error":"..."?,"seq":i64}`
  - `Item`: `{"id":"...","kind":"approval|question|plan","tool":"..."?,"text":"...","full":"..."?,"detail":"..."?,"options":["..."]?,"since":i64}`
  - *Security note from `attention.go:64-66`:* `Text` is clipped to 1 line / 300 chars; `Full` preserves up to 16,000 chars so multi-line commands (e.g. `git commit ... && git push`) cannot hide dangerous tails behind `Text`. **Kai MUST evaluate policy against `Full` when present, never `Text` alone.**
- `POST /api/attention/answer`
  - Request: `{"agent":"claude|opencode|codex|dsh","chat_id":"...","item_id":"...","action":"approve|deny|answer","answer":"...","message":"..."}`
  - Response: `{"success":true}` or `409 {"success":false,"error":"..."}`

### C. Agent Subsystems (`/api/claude/`, `/api/codex/`, `/api/opencode/`, `/api/dsh/`)

Each subsystem returns `503 {"success":false,"disabled":true,"error":"..."}` if disabled via `--no-claude`, `--no-codex`, `--no-opencode`, or `--no-dsh`.

1. **Claude Code (`/api/claude/`, `pkg/claude/handlers.go` & `manager.go`):**
   - `GET /api/claude/status` → `{"success":true,"installed":bool,"bin_path":"...","version":"...","auth":{...}}`
   - `GET /api/claude/info[?refresh=1&cwd=...]` → `{"success":true,"info":{...},"default_mode":"..."}`
   - `POST /api/claude/auth/logout`, `/api/claude/auth/login` (`{"method":"claudeai"|"console"}`), `GET|DELETE /api/claude/auth/login/{id}`, `POST /api/claude/auth/login/{id}/code` (`{"code":"..."}`)
   - `GET /api/claude/sessions[?subagents=1]` → `{"sessions":[SessionSummary...]}` (`id`, `title`, `last_prompt`, `cwd`, `created_at`, `updated_at`, `live`, `busy`, `size_bytes`, `archived`, `subagent?`)
   - `GET /api/claude/sessions/{id}/history[?full=1&media=refs&preview=1&tail_bytes=B&before_off=O]` → `{"state":SessionState,"model_ref":"...","entries":[...],"success":true,"has_more"?:bool,"first_off"?:i64,"page_bytes"?:i64,"prev_turn_bytes"?:i64,"updated_at"?:i64,"size_bytes"?:i64}`
   - `GET /api/claude/sessions/{id}/tool-result?tool_use_id=...&media=refs` → `{"success":true,"entry":{...}}`
   - `GET /api/claude/sessions/{id}/subagents`, `GET /api/claude/sessions/{id}/subagents/{agentId}/history`
   - `POST /api/claude/sessions/{id}/{title,archive,rewind,fork,kill,restart}`, `DELETE /api/claude/sessions/{id}` (`id` must match UUID regex or `agent-<id>` for read/rename/delete)
   - `GET /api/claude/session?id=<uuid>&since=<seq>[&cwd=&model=&permission_mode=&effort=&fork_from=&resume_session_at=&thinking=]` (**WebSocket**):
     - Server → Client:
       - `{"type":"bridge_state","event":"attached|exited|restarted|...","state":{"live":bool,"busy":bool,"pending_turns":int,"buffer_start_seq":i64,"next_seq":i64,"history_offset":i64},"exit_code":int?,"error":"..."?}`
       - `{"type":"bridge_line","seq":i64,"data":<raw claude stream-json object>}`
       - `{"type":"bridge_error","error":"..."}`
     - Client → Server:
       - `{"type":"bridge_config", ...SpawnOptions}` / `{"type":"bridge_restart", ...SpawnOptions}` / `{"type":"bridge_kill"}`
       - Raw Claude `stream-json` NDJSON frames (e.g. `{"type":"user",...}`, `{"type":"control_response",...}`)
   - `GET /api/claude/voice?language=en` (**WebSocket** dictation relay: 16 kHz PCM in → transcripts out)
   - `GET /api/claude/usage[?refresh=1]`, `GET|PUT|PATCH /api/claude/settings`, `/api/claude/providers[/{id}[/fetch-models]]`, `GET|PUT /api/claude/memory`, `GET|DELETE /api/claude/memory/auto`, `GET|POST|DELETE /api/claude/mcp`, `POST /api/claude/mcp/device-id`, `/api/claude/plugins/*`, `/api/claude/cli/{job,install,update}`, `/api/claude/attachments[/{raw}]`, `GET /api/claude/sandbox`.

2. **Codex (`/api/codex/`, `pkg/codex/handlers.go` & `manager.go`):**
   - `GET /api/codex/status` → `{"success":true,"termux_package":bool,"installed":bool,"binary":"...","version":"...","running":bool,"starting":bool,"uptime_seconds"?:int,"server"?:{...},"pending_requests":int,"subscribed_threads":int,"logs":[...]}`
   - `POST /api/codex/start`, `POST /api/codex/restart` → `{"success":bool,"error"?:"..."}`
   - `POST /api/codex/rpc` (`{"method":"...","params":<json>,"timeout_ms"?:int}`) → `{"success":true,"result":<json>}` or `{"success":false,"error":"...","code"?:int,"data"?:<json>,"codex_unavailable"?:bool}`
   - `GET /api/codex/requests` → `{"success":true,"requests":[PendingRequest...]}` (`key`, `method`, `params`, `thread_id?`, `seq`, `received`)
   - `POST /api/codex/requests/{key}/reply` (`{"result":<json>}` or `{"error":{"code":int,"message":"..."}}`) → `{"success":bool,"error"?:"..."}`
   - `GET /api/codex/ws?since=N` (**WebSocket**):
     - `{"type":"bridge_state","event":"attached|...","state":{"running":bool,"generation":i64,"buffer_start":i64,"next_seq":i64,"pending":[PendingRequest...]},"error"?: "..."}`
     - `{"type":"bridge_line","seq":i64,"key"?: "...","data":<json>}`
   - `GET /api/codex/turns-meta?thread=ID`, `GET /api/codex/cli/job`, `POST /api/codex/cli/{install|update}`, `/api/codex/providers[/...]`.

3. **OpenCode (`/api/opencode/`, `pkg/opencode/manager.go`):**
   - `GET /api/opencode/status` → `{"success":true,"installed":bool,"binary":"...","version":"...","running":bool,"starting":bool,"uptime_seconds"?:int,"logs":[...],"error"?:"..."}`
   - `POST /api/opencode/start`, `POST /api/opencode/restart`
   - `GET|POST /api/opencode/custom-providers`, `PUT|DELETE /api/opencode/custom-providers/{id}`, `POST /api/opencode/custom-providers/fetch-models` (`{"kind","base_url","api_key"|"id"}`)
   - `POST /api/opencode/oauth-callback` (`{"url":"..."}`), `GET /api/opencode/credentials` (secrets omitted)
   - `GET|POST /api/opencode/crew`, `GET /api/opencode/mcp`, `PUT|DELETE /api/opencode/mcp/{name}`
   - `GET /api/opencode/cli/job`, `POST /api/opencode/cli/{install|update}`
   - `* /api/opencode/x/{path}` → Reverse-proxied to `opencode serve`'s `/api/{path}` (including SSE stream `/api/opencode/x/event`; supports `?antigem_preview=1` on message list endpoints).

4. **DeepSeek Harness (`/api/dsh/`, `pkg/dsh/handlers.go`, `manager.go`, `plugins.go`):**
   - `GET /api/dsh/status`, `POST /api/dsh/{start,restart,stop}`
   - `POST /api/dsh/rpc` (`{"method","params","timeout_ms"?}`), `GET /api/dsh/requests`, `POST /api/dsh/requests/{key}/reply`
   - `GET /api/dsh/ws?since=N` (**WebSocket**): `bridge_state` (`running`, `starting`, `generation`, `buffer_start`, `next_seq`, `pending`, `statuses`), `bridge_line` (`seq`, `key?`, `data`), plus live-only non-replayed `{"type":"bridge_live","data":{"method":"antigem/stream","params":{"items":[...]}}}` (and plugin progress items `{type:"plugin",event,request_id,...}`).
   - `GET|POST|PUT /api/dsh/config`, `POST /api/dsh/providers/{fetch-models,test}`, `GET /api/dsh/models[?start=1]`, `POST /api/dsh/cancel`, `POST /api/dsh/kill-job`, `POST /api/dsh/model`
   - `GET /api/dsh/sessions`, `GET /api/dsh/transcript`, `GET /api/dsh/event`, `GET /api/dsh/attachment`, `POST /api/dsh/sessions/{id}/{rename,archive,delete}`
   - `/api/dsh/plugins[/...]`, `GET /api/dsh/web[?session=ID]`, `GET|POST /api/dsh/approvals`, `GET /api/dsh/cli/{job,uninstall-info}`, `POST /api/dsh/cli/{install,update,remove}`.

### D. Memory, LocalLLM, Checkpoints, AGY, Files & Git

| Subsystem | Key Endpoints & Payloads | Source |
|---|---|---|
| **Memory** | `POST /api/memory/context` `{project,agent,message,limit,history}` → `{success,text,always,listed,more,root}`; `POST /api/memory/{sync,sync-tail,sync-stream}` → `{success,applied,history_file,need_full,anchor_id,revision,replace}`; `GET /api/memory/applied?key=`; `POST /api/memory/undo` `{key}`; `GET /api/memory/list`; `POST /api/memory/save` `{id,file,scope,project,mode,description,text}`; `POST /api/memory/delete` `{id}`; `GET /api/memory/search?q=&project=`; `GET /api/memory/history/{list,get?chat_id=}`; `POST /api/memory/history/{save,delete,clear}` | `pkg/memory/http.go` |
| **LocalLLM (LiteRT-LM `0.18.1`)** | `GET /api/localllm/status` → `{success,runtime:{version,abi,supported,installed,path?,size?,download?},models:[{id,name,description?,url?,repo?,commit?,file,size?,min_ram_gb?,max_context,default_context,gated?,thinking?,images?,audio?,top_k?,top_p?,temperature?,custom?,installed,path?,context,download?}],backend:"gpu"|"cpu",hf_token:bool}`; `POST|DELETE /api/localllm/runtime`; `POST /api/localllm/models/custom` `{name,url,context}`; `POST /api/localllm/models/{id}/{download,cancel}`; `PUT /api/localllm/models/{id}` `{context}`; `DELETE /api/localllm/models/{id}`; `PUT /api/localllm/settings` `{hf_token?,backend?}` | `pkg/localllm/localllm.go` |
| **Checkpoints** | `GET|POST /api/checkpoints/settings`; `GET|POST /api/checkpoints/project`; `GET /api/checkpoints/projects`; `GET /api/checkpoints/history?project=&limit=`; `POST /api/checkpoints/{turn,bind,lookup,preview,restore,diff,delete}` | `pkg/checkpoint/http.go` |
| **Plugins & Skills** | `/api/custom-plugins/*`, `/api/agent-skills/*` | `main.go:505-561` |
| **AGY Hub & Accounts** | `GET /api/agy/cli`, `GET /api/agy/cli/uninstall-info`, `POST /api/agy/cli/{install,update,uninstall}`, `GET /api/agy/hub/diag?voice=N`, `GET /api/agy/accounts`, `POST /api/agy/accounts/{save,switch,clear,delete}`, `GET /api/agy/step?cascade=&index=` (returns `application/x-protobuf`), `GET /api/agy/memory-steps` (`application/x-protobuf` or `application/x-antigem-steps` with `stream=1`), `* /api/agy/web/*` | `pkg/handlers/agy_*.go`, `main.go:574-588` |
| **Conversations** | `GET /api/conversations?q=&page=&limit=`, `GET /api/conversations/{id}`, `PATCH|POST /api/conversations/{id}/title`, `DELETE /api/conversations/{id}`, `POST /api/conversations/{id}/warm`, `GET /api/conversations/{id}/{export,share}`, `POST /api/conversations/{restore,import}`, `GET /artifacts/*`, `GET /attachments/*` | `pkg/handlers/handlers.go:178-649`, `main.go:594,671-701` |
| **Workspace, FS & Git** | `/api/projects`, `/api/projects/{add,remove,create}`; `/api/fs/{roots,browse,mkdir,stat,new,rename,chmod,transfer,delete,compress,extract,archive/list,search,raw,site,upload}`; `/api/tree`, `/api/file/{read,save,patch,create,delete,rename,copy}`, `/api/search`, `/api/upload`; `/api/git/{status,init,clone,config,branches,checkout,branch/create,stage,unstage,discard,commit,push,pull,stash,stash/pop,diff,log,commit/details,commit/diff,commit/content}` | `main.go:596-660`, `pkg/handlers/fs_explorer.go`, `pkg/handlers/git_handlers.go` |
| **Terminal** | `/api/term/ws`, `/api/term/list`, `/api/term/kill` (PTY shells for browser panel) | `main.go:627-629` |

## 1.4 Data-Destination Disclosures (Verified Outbound Hosts)

Kai Blueprint §5.5, §7.5, §15.6 & Appendix A require disclosing exact external destinations and data classes before transmission. Every external destination below was verified directly in `.antigem-audit/agy_ide_bridge/`:

| Destination Host / URL | Trigger / Subsystem | Data Transmitted | Telemetry / Opt-Out Notes | Source File |
|---|---|---|---|---|
| `127.0.0.1` (Bridge `:1234`/`1236`/`1238`, AGY Hub `:1235`/`1237`/`1239`, OpenCode local port) | All normal bridge HTTP/WS calls | Prompts, workspace paths, file contents, attention replies | Loopback only unless `--bind` or remote SSH tunnel is used | `main.go`, `pkg/config/config.go` |
| `https://cloudcode-pa.googleapis.com/` | AGY Hub (`agy --hub`) + `debug_report.go?net=1` | Prompts, code/context, Google OAuth session | External Google Cloud Code endpoint | `pkg/handlers/debug_report.go:796` |
| `https://accounts.google.com/...` | `POST /api/auth/start-login` | Google OAuth login redirect & callback | User-initiated sign-in | `pkg/hub/manager.go:29` |
| `https://play.googleapis.com` (Clearcut) | AGY Hub background telemetry | Hub telemetry events | **Blocked** when bridge starts with `--no-telemetry` (`clearcutProxy` rejects `CONNECT` to `play.googleapis.com` with `403`) | `pkg/hub/telemetry_proxy.go:29,115` |
| `https://antigravity.google/cli/install.sh` & `antigravity-cli-auto-updater-...run.app` | `POST /api/agy/cli/{install,update}` | Platform/OS architecture, updater request | Explicit user install/update only | `pkg/handlers/agy_cli.go:34`, `pkg/hub/agy_linux_build.go:34` |
| `https://api.anthropic.com/` (or user-configured custom `base_url`) | Claude Code CLI + `claude/providers.go` + `debug_report.go?net=1` | Prompts, context, API key (`Authorization: Bearer` or `x-api-key`) | Never used for Kai T0/T1 unless user explicitly configures/verifies route | `pkg/claude/providers.go:42-43`, `pkg/handlers/debug_report.go:797` |
| `https://api.openai.com/`, `https://chatgpt.com/codex/install.sh`, `https://api.github.com/repos/openai/codex/releases/latest` | Codex CLI + `codex/providers.go` + `codex/install.go` + `debug_report.go?net=1` | Prompts, context, API keys / OAuth, release check | Installers run only on explicit CLI install/update | `pkg/codex/install.go:38,46`, `pkg/handlers/debug_report.go:798` |
| `https://models.dev/api.json` | OpenCode / Codex / DSH capability lookup | HTTP `GET` (no prompt data) | Model capability catalog | `pkg/opencode/capabilities.go:436`, `pkg/handlers/debug_report.go:799` |
| `https://registry.npmjs.org/...` | `POST /api/opencode/cli/{install,update}` | Package metadata/tarball download | Explicit CLI install/update only | `pkg/opencode/install.go:165` |
| `https://dl.google.com/android/maven2/com/google/ai/edge/litertlm/litertlm-android/0.18.1/...` | `POST /api/localllm/runtime` | HTTP `GET` for `liblitertlm_jni.so` | One-time native runtime download; model inference is local | `pkg/localllm/localllm.go:34` |
| `https://huggingface.co/{repo}/resolve/{commit}/{file}` (or custom HTTPS URL) | `POST /api/localllm/models/{id}/download` | Optional `HF_TOKEN` header sent only to `huggingface.co` / `*.huggingface.co` (stripped on CDN redirect) | Gated models (Gemma 3n) require HF token; Gemma 4 & Qwen 2.5 are ungated | `pkg/localllm/localllm.go:106,312`, `pkg/localllm/download.go:120` |
| `https://api.github.com/`, `https://github.com/...` | Plugins/skills repo fetch, `POST /api/git/clone`, `debug_report.go?net=1` | Public repo/commit/tree requests | User-initiated plugin/clone/diag actions | `pkg/plugins/repo.go:142`, `pkg/handlers/remote_handlers.go:164` |
| `https://www.gstatic.com/generate_204` | `GET /api/debug/report?net=1` | Bare `HEAD` connectivity probe | Only when user runs Troubleshoot (`net=1`) | `pkg/handlers/debug_report.go:795` |

## 1.5 Clean-Room Kai G1 Bridge Client Adapter Notes

- **Dependency reality check (`Kai/app/build.gradle.kts`):** G0 currently depends only on Android/Compose/Coroutines stdlib (`junit` + `truth` in test). It does **not** include OkHttp or `kotlinx-serialization-json`.
  - Pure-Android `java.net.HttpURLConnection` + `org.json` (plus `java.net.http.HttpClient` or OkHttp only if explicitly added and approved per repo rules) can implement the G1 HTTP/WS client without adding GPL code or external runtime dependencies.
  - **Important for `dev`:** If adding OkHttp for WebSockets (`ws://127.0.0.1:<port>/ws`), confirm dependency addition with the user first (per Global Agent Rules).
- **Bridge Adapter Security Invariants:**
  - Read the bridge token from user-supplied secure config / app-private keystore (`SharedPreferences` encrypted or file ref), never hardcode, never log, and never persist into `kai_action_event`, `kai_note`, `kai_action`, or backup exports (`KaiIntegrity.containsSensitiveSecret` must also scrub `x-ag[0-9a-z]{12}_9qx`!).
  - Require explicit `BaseUrl` validation (`127.0.0.1` / `::1` by default) and surface `data_destination` + `data_retention_summary` in `ProviderRouteRecord` (`kai_model_capability`).

---

# Part II — G2 / T1 Proposer Runtime, Contracts & SQLite v2 Migration

Derived strictly from `KAI_Unified_Blueprint_v6_2.md` (§4.3, §6, §7, §8, §9, §11.1–11.6, §17, §20.1, §21, Appendix A) and aligned with existing G0 `dev.kai.app.*` types.

## 2.1 Versioned Adapter Contracts (Blueprint §4.3)

Models NEVER call adapter implementations directly; Kai Runtime invokes typed adapters and receives a bounded `AdapterResult<T>`:

```kotlin
package dev.kai.app.runtime.contracts

enum class AdapterOutcome {
    SUCCESS,            // Note: Adapter SUCCESS is NOT task success (§4.3)
    RETRYABLE_FAILURE,
    PERMANENT_FAILURE,
    DENIED,
    UNKNOWN,
    CANCELLED
}

data class AdapterResult<T>(
    val outcome: AdapterOutcome,
    val operationId: String,
    val adapterFingerprint: String,
    val timestampMs: Long,
    val outputRef: String? = null,
    val value: T? = null,
    val errorCode: String? = null,
    val errorMessage: String? = null
)
```

Five mandatory adapter interfaces (contract-tested end-to-end: `schema → parser → policy → adapter → result parser → persisted event`):

| Adapter Interface | Required Operations (§4.3) | G2/T1 Ownership & Constraints |
|---|---|---|
| `TeamsTaskAdapter` | `createOrGet(operationId, requestHash, taskSpec)`, `read(teamTaskId)`, `cancel(teamTaskId, operationId)`, `collectResult(teamTaskId)`, `reconcile(operationId)` | Narrow bridge to `TeamCore/TaskEngine` (`createOrGetForKai` §9.5). Must be atomic in one transaction; Kai never writes ad hoc SQL to Teams tables. |
| `WorkerAdapter` | `capabilities()`, `prepareSnapshot(scope, exclusions)`, `dispatch(actionRecord)`, `cancel(operationId)`, `collect(operationId)`, `health()` | In G2/T1: **M0 / `proposal_only` only** (§17 G2). Snapshot must strip secrets; zero source-workspace edits by workers. |
| `ApprovalAdapter` | `create(request)`, `read(approvalId)`, `answer(approvalId, decision)`, `resolve(approvalId)`, `reconcile(approvalId)` | Reuses Teams `Needs` / visual approval surface (§4.2, §7.5). Binds hashed one-time expiring token to exact action digest. |
| `VerifierAdapter` | `listRegistered()`, `preflight(checkId, version)`, `runRegistered(checkRef, worktreeRef)`, `collect(runId)`, `verifyReceipt(receipt)` | In G2/T1: `E0` static inspection / `E1` user-run command generation + diff check (`§20.1`). `E2` isolated runner / full CI receipt gates belong to G3/T2. |
| `ProviderAdapter` | `health()`, `capability()`, `quoteBudget(request)`, `send(request)`, `cancelOrReconcile(operationId)`, `usage()` | Must satisfy `FreeOnlyProviderPolicy.evaluate(...)` (`ProviderPolicy.kt`); no silent paid/cross-provider substitution. |

## 2.2 Planning & Task Contracts (Blueprint §6.1–6.4)

### Kotlin Contract Models

```kotlin
enum class InteractionMode { ANSWER, RESEARCH, PROPOSAL, EXECUTION }

enum class RiskTier { R0_READ_ONLY, R1_REVERSIBLE_LOCAL, R2_CONSEQUENTIAL_EXEC, R3_EXTERNAL_IRREVERSIBLE }

enum class DataClass { PUBLIC, PROJECT, PRIVATE, SECRET, AUDIO, DEVICE_CONTROL, FINANCIAL }

enum class EvidenceGrade { ISOLATED, CI_RECEIPT, USER, STATIC }

enum class ExecutionLevel { E0_NO_EXECUTION, E1_USER_RUN, E2_ISOLATED_RUNNER, CI_RECEIPT }

enum class WorkerMode { PROPOSAL_ONLY, M0, M1, M2 }

enum class AndroidAccess { STANDARD, ACCESSIBILITY, ADB_SHIZUKU, ROOT, UNKNOWN }

enum class DistributionProfile { PLAY_CANDIDATE, PRIVATE_SIDELOAD, DEVELOPMENT_ONLY }

data class BudgetEnvelope(
    val maxTokens: Long,
    val maxWallTimeMs: Long,
    val maxToolCalls: Int,
    val maxWorkers: Int,
    val maxRetriesPerStep: Int = 2,   // §9.8 default
    val maxReplansPerTask: Int = 2,   // §6.4 / §9.8 default
    val maxOutputBytes: Long
)

data class IntentFrame(
    val intentId: String,
    val originalRequestRef: String,
    val originalRequestHash: String,
    val userGoal: String,
    val requiredOutcomes: List<String>,
    val optionalOutcomes: List<String>,
    val constraintsAndExclusions: List<String>,
    val workspaceScope: List<String>,
    val knownInputs: Map<String, String>,
    val missingRequiredInfo: List<String>,
    val proposedRisk: RiskTier, // Proposal ONLY; trusted policy classifies actual action (§6.1)
    val dataClasses: Set<DataClass>,
    val requestedMode: InteractionMode,
    val budgetCeiling: BudgetEnvelope,
    val expectedEvidenceGrade: EvidenceGrade
)

data class AcceptanceCriterion(
    val criterionId: String,          // Stable ID across replans (§6.2)
    val description: String,
    val required: Boolean,
    val requiredEvidenceGrade: EvidenceGrade,
    val verificationMethod: String
)

data class AcceptedTaskContract(
    val taskId: String,
    val contractVersion: Int,
    val contractHash: String,
    val originalRequestRef: String,
    val originalRequestHash: String,
    val goal: String,
    val criteria: List<AcceptanceCriterion>, // Immutable within revision (§6.2)
    val allowedPaths: List<String>,
    val forbiddenPaths: List<String>,
    val baseRevision: String?,
    val allowedWorkerModes: Set<WorkerMode>,
    val allowedRoles: Set<String>,
    val dataRestrictions: Set<DataClass>,
    val riskProfile: RiskTier,
    val budgetLimits: BudgetEnvelope,
    val stopCancelCleanupPolicy: String
)

data class PlanStepDraft(
    val stepId: String,               // New/changed steps MUST receive new IDs (§6.4)
    val orderIndex: Int,
    val kind: String,
    val ownerRole: String,
    val required: Boolean,
    val dependsOnStepIds: List<String>,
    val toolCapability: String,
    val targetScope: List<String>,
    val requiredInputs: List<String>,
    val outputArtifact: String?,
    val criterionIds: List<String>,
    val verifierIds: List<String>,
    val estimatedBudget: BudgetEnvelope,
    val requestedRisk: RiskTier,
    val requestedWorkerMode: WorkerMode,
    val failureRecoveryPath: String
)

data class PlanDraft(
    val draftId: String,
    val taskId: String,
    val planRevision: Int,
    val schemaVersion: Int,
    val baseRevision: String?,
    val supersededRevision: Int?,
    val authorIdentity: String,
    val steps: List<PlanStepDraft>,
    val totalReservedBudget: BudgetEnvelope
)
```

### Mandatory `PlanDraft` Validation Rules (§6.3 & §6.4)

`PlanValidator.validate(contract, draft, policyContext)` MUST reject before commit/dispatch if **any** of the following fail:
1. **Cycle Detection:** `steps` dependency DAG (`dependsOnStepIds`) contains a cycle or references an unknown `stepId` (Kahn's algorithm / 3-color DFS).
2. **Unknown Tool or Capability:** Any `step.toolCapability` is not registered in the trusted capability registry or adapter health check fails.
3. **Missing Required Input:** Any `step.requiredInputs` key is absent from `contract` known inputs and not produced by a predecessor step's `outputArtifact`.
4. **Scope Expansion:** Any `step.targetScope` path escapes `contract.allowedPaths` or intersects `contract.forbiddenPaths` (canonicalized, no `..` traversal or symlink escape).
5. **Unprovable Required Criterion:** Any `required == true` `AcceptanceCriterion` lacks a covering required step or its step's `verifierIds` / `EvidenceGrade` cannot satisfy `criterion.requiredEvidenceGrade`.
6. **Budget / Resource Envelope Exceeded:** Sum/max of `steps[*].estimatedBudget` or `draft.totalReservedBudget` exceeds `contract.budgetLimits`.
7. **Unqualified Worker Mode (S2):** Any `step.requestedWorkerMode` is not in `contract.allowedWorkerModes` or lacks a passing S2 qualification for the exact worker version/config (for G2/T1, only `PROPOSAL_ONLY` / qualified `M0`).
8. **R3 Disallowed in Release Profile:** Any step requests `RiskTier.R3_EXTERNAL_IRREVERSIBLE` while `DistributionProfile` / v1 policy disables R3 (§7.4).
9. **Bounded Replan & Criteria Immutability (§6.4):**
   - `replanCount <= contract.budgetLimits.maxReplansPerTask` (default **2**).
   - Every committed `PlanRevision` is immutable; a replan creates `planRevision + 1` with `supersededRevision` recorded.
   - Completed (`PASSED`) steps from an earlier revision remain persisted evidence and are **not** silently reopened.
   - New or modified steps MUST have fresh `stepId` values.
   - Required `AcceptanceCriterion` entries MUST NOT be weakened or dropped without an explicit user-approved contract/plan revision.
   - Late results from a superseded plan revision MUST be rejected for current plan state transitions (logged only for audit).

## 2.3 Tool Gateway, Permissions, Risk Tiers & Trust (Blueprint §7.1–7.8)

- **Path N (Kai-native mediated tools) 11-step pipeline (§7.1):**
  1. Authenticate caller, `taskId`, `stepId`, `attemptId`, `planRevision`.
  2. Check adapter health and tool allowlist.
  3. Check capability, `DataClass`, and workspace/device scope.
  4. Validate typed input and bounded sizes.
  5. Canonicalize paths; reject traversal, symlink escape, and ambiguity.
  6. Classify `RiskTier` in trusted Kotlin code (NEVER trust model-suggested risk).
  7. Validate one-time approval or exact unexpired preapproval.
  8. Persist `kai_action` intent/outbox record in SQLite.
  9. Dispatch with deadline, cancellation token, and `idempotency_key`.
  10. Validate bounded output, redact secrets (`KaiIntegrity.redactSecrets`), store result/evidence ref.
  11. Commit new task/step/action state atomically.
- **Path W (Worker-native CLI actions, §7.2):** Explicitly untrusted and unmediated. In G2/T1:
  - Only `PROPOSAL_ONLY` or S2-qualified `M0` (read-only on minimized snapshot; zero credentials in snapshot/env; zero workspace mutations; zero push/merge/publish/deploy).
  - Post-run diff is detection, not prevention.
- **Five Independent Permission Dimensions (§7.3):** `AndroidAccess × RiskTier × WorkerMode × DataClass × DistributionProfile`. Effective permission is the intersection; `UNKNOWN` on any required dimension fails closed (deny or pause).
- **Risk Tiers (§7.4) & R2 Approval Binding (§7.5):**
  - `R0` (read-only), `R1` (reversible local with undo evidence), `R2` (consequential/code execution — requires visible on-screen one-time approval or exact unexpired preapproval), `R3` (external/irreversible — **disabled in v1**).
  - Approval tokens: random, stored hashed (SHA-256), one-time, expiring; bound to `(taskId, stepId, attemptId, planRevision, operationId, argumentDigest, targetScopeDigest, riskTier, checkDefinitionHash, expiresAtMs)`. Any field change voids the approval.
  - Voice transcripts, files, webpages, worker messages, notifications, or inferred gestures NEVER grant approval.
- **Prompt Injection & Provenance (§7.6):** Tag every context segment with `ProvenanceSource` (`USER_INSTRUCTION`, `TRUSTED_KAI_POLICY`, `ACCEPTED_TASK_CONTRACT`, `PLANNER_PROPOSAL`, `WORKER_RECOMMENDATION`, `LOCAL_FILE`, `WEBPAGE`, `TOOL_OUTPUT`, `HISTORICAL_MEMORY`). Only `USER_INSTRUCTION` and `TRUSTED_KAI_POLICY` define authority.

## 2.4 Execution Levels, Verification & Completion Gate (Blueprint §8.1–8.7)

- **G2/T1 Execution Reality (§8.1, §20.1):** G2/T1 operates at `E0_NO_EXECUTION` (static diff/path/test-protection inspection) and `E1_USER_RUN` (displaying exact commands for the user to run locally; output tagged `EvidenceGrade.USER`). Kai MUST NOT upgrade `USER` or `STATIC` evidence to `ISOLATED` or `CI_RECEIPT`.
- **Verifier Anti-Gaming (§8.5):**
  - Models cannot mark steps `PASSED`, edit `AcceptanceCriterion`, or disable checks.
  - If reviewer model/account matches coder model/account, mark `independent = false`.
  - Diff inspection MUST flag: unrelated paths outside `allowedPaths`, deleted/disabled tests, weakened assertions, modified build/CI/verifier configs.
- **Completion Gate (§8.7):** `COMPLETED_WITH_EVIDENCE` is **prohibited** unless ALL hold:
  1. Every `required = true` `AcceptanceCriterion` has passing acceptable evidence (`EvidenceGrade` meeting criterion requirement).
  2. Every required `PlanStep` is in `PASSED` state.
  3. Zero dispatched `kai_action` records remain `UNKNOWN` (`unresolved_actions == 0`).
  4. Zero unresolved approvals, permission denials, or policy/provider blocks.
  5. `base_revision`, `final_revision`, and `changed_paths` are persisted where applicable.
  6. Report is generated strictly from persisted SQLite rows.
  - In T1 Proof (§20.1): if "tests pass" is a required criterion and only `E0`/`E1` is available, task outcome is at most `PARTIALLY_COMPLETED`.

## 2.5 Durable State Machines, Action Journal & Recovery (Blueprint §9.1–9.8)

### A. Task State Machine (`KaiTaskState`, §9.1)

**States (10):**
`DRAFT`, `PLANNING`, `RUNNING`, `VERIFYING`, `PAUSED`, `COMPLETED_WITH_EVIDENCE`, `PARTIALLY_COMPLETED`, `NOT_COMPLETED`, `CANCEL_REQUESTED`, `CANCELLED`.

**Allowed Transition Matrix:**

| From State | Allowed Next States | Guard / Mandatory Rule |
|---|---|---|
| `DRAFT` | `PLANNING`, `CANCELLED` | `DRAFT -> CANCELLED` only before any action dispatch |
| `PLANNING` | `RUNNING`, `PAUSED`, `NOT_COMPLETED`, `CANCEL_REQUESTED` | `PLANNING -> RUNNING` requires committed valid `AcceptedTaskContract` + `PlanRevision` + reserved `kai_budget_ledger` |
| `RUNNING` | `VERIFYING`, `PAUSED`, `PLANNING`, `CANCEL_REQUESTED` | `RUNNING -> PLANNING` is bounded replan (`replan_count < max_replans`, default 2) |
| `VERIFYING` | `RUNNING`, `PAUSED`, `COMPLETED_WITH_EVIDENCE`, `PARTIALLY_COMPLETED`, `NOT_COMPLETED`, `CANCEL_REQUESTED` | `VERIFYING -> RUNNING` is bounded repair; `COMPLETED_WITH_EVIDENCE` enforces §8.7 Completion Gate |
| `PAUSED` | `PLANNING`, `RUNNING`, `VERIFYING`, `PARTIALLY_COMPLETED`, `NOT_COMPLETED`, `CANCEL_REQUESTED`, **`CANCELLED`** | **`PAUSED -> CANCELLED`** (§9.1 cancellation correction): allowed **only** via explicit user-visible close action; retains all unresolved `kai_action` records and sets `unresolved_actions` accurately |
| `CANCEL_REQUESTED` | `CANCELLED`, `PAUSED` | `-> CANCELLED` only when `unresolved_actions == 0` OR user explicitly closes accepting unresolved actions; otherwise `-> PAUSED` (`pause_reason = needs_review`) |
| Terminal (`COMPLETED_WITH_EVIDENCE`, `PARTIALLY_COMPLETED`, `NOT_COMPLETED`, `CANCELLED`) | *(none)* | Immutable. Follow-up work creates a new task with `continuation_of = oldTaskId`. |

**Post-Cancel Reconciliation Addendum Rule (§9.1):**
- `CANCELLED` means stopped from Kai's side, **not** rolled back. No closure path deletes `kai_action` rows.
- Late adapter reconciliation arriving after `CANCELLED` may append a reconciliation `kai_action_event` and update the action record / addendum, refreshing `unresolved_actions` count on the report addendum, **without** mutating the terminal `CANCELLED` task state.

### B. Step State Machine (`KaiStepState`, §9.2)

**States (11):**
`PENDING`, `READY`, `AWAITING_APPROVAL`, `RUNNING`, `VERIFYING`, `PASSED`, `FAILED`, `VERIFY_FAILED`, `UNKNOWN_EXTERNAL_STATE`, `SKIPPED_WITH_REASON`, `CANCELLED`.

**Allowed Transition Matrix:**

| From State | Allowed Next States | Guard / Mandatory Rule |
|---|---|---|
| `PENDING` | `READY`, `SKIPPED_WITH_REASON`, `CANCELLED` | `-> READY` only when all required predecessor dependencies are `PASSED` (optional deps may be `SKIPPED_WITH_REASON`) |
| `READY` | `AWAITING_APPROVAL`, `RUNNING`, `SKIPPED_WITH_REASON`, `CANCELLED` | `-> AWAITING_APPROVAL` for `R2` without valid preapproval |
| `AWAITING_APPROVAL` | `RUNNING`, `READY`, `FAILED`, `SKIPPED_WITH_REASON`, `CANCELLED` | Expiry returns `AWAITING_APPROVAL -> READY`, increments `approval_expiries` (does NOT consume worker retry); **3 expiries** pauses parent task (`needs_approval`). Denial -> non-retryable `FAILED`. |
| `RUNNING` | `VERIFYING`, `FAILED`, `UNKNOWN_EXTERNAL_STATE`, `CANCELLED` | `RUNNING -> CANCELLED` allowed **only** when adapter proves zero operations remain in flight |
| `VERIFYING` | `PASSED`, `VERIFY_FAILED`, `FAILED`, `UNKNOWN_EXTERNAL_STATE` | `PASSED` cannot be set by worker/model |
| `FAILED`, `VERIFY_FAILED` | `READY`, `SKIPPED_WITH_REASON`, `CANCELLED` | Retry `-> READY` bounded (`retry_count < 2`, no repeat after same failure signature twice, no retry on policy denial / invalid args / quota exhaustion) |
| `UNKNOWN_EXTERNAL_STATE` | `VERIFYING` | Allowed **only** after adapter reconciliation/readback produces a new `kai_evidence` record |
| `PASSED`, `SKIPPED_WITH_REASON`, `CANCELLED` | *(none)* | Immutable (`SKIPPED_WITH_REASON` on a required step blocks `COMPLETED_WITH_EVIDENCE`) |

### C. Action Journal & Outbox States (`KaiActionState`, §9.4)

`PREPARED -> INTENT_RECORDED -> DISPATCHED -> RUNNING -> SUCCEEDED | FAILED | UNKNOWN`  
Special terminal/reconciled states:
- `CANCELLED_BEFORE_DISPATCH`: allowed **only** if proven never dispatched.
- `RECONCILED_SUCCEEDED` / `RECONCILED_FAILED`: allowed from `UNKNOWN` **only** after adapter confirmation/readback.

### D. Atomicity, Idempotency, Cancellation Order & Budgets (§9.3–9.8)

- **Atomic Transitions (§9.3):** One `KaiRuntime.transition(...)` entry point validates the state edge, checks optimistic `version`, increments `version`, updates the row, and inserts an append-only `kai_action_event` (with monotonic `seq` and SHA-256 hash chain) in **one short SQLite transaction**. Never hold a transaction open across network, model, worker, or check calls.
- **Approval + Outbox Atomicity (§9.4):** Approval token consumption, immutable canonical request, `idempotency_key`, and `kai_action` (`INTENT_RECORDED`) commit in **one** local transaction *before* calling the adapter. Crash after commit -> reconcile via `operation_id`, never auto-resend with a fresh approval.
- **Idempotency (§9.5):** Every action carries a UUID `operation_id`, `idempotency_key`, and SHA-256 `request_hash`. Same `operation_id` with a different `request_hash` is a hard conflict.
- **Cancellation Order (§9.7):** Stop model generation/dispatch -> silence audio -> cancel undispatched actions (`CANCELLED_BEFORE_DISPATCH`) -> request worker/adapter cancellation -> kill qualified child process groups -> reconcile dispatched actions -> close `CANCELLED` only when resolved or user explicitly accepts `unresolved_actions`.
- **Retry & Budget Rules (§9.8):** Max 2 retries/step, max 2 replans/task; warn at **80%** budget, checkpoint & pause at **100%**. Label usage `PROVIDER_REPORTED`, `LOCALLY_ESTIMATED`, or `UNKNOWN`.

## 2.6 SQLite v2 Migration Schema (Blueprint §11.1–11.6)

### Migration Strategy from G0 v1 (`KaiSqliteOpenHelper.kt`)

G0 (`app/src/main/java/dev/kai/app/data/KaiSqliteOpenHelper.kt`) currently defines `DB_VERSION = 1`, `KAI_SCHEMA_VERSION = 1`, and 4 tables: `kai_meta`, `kai_note`, `kai_model_capability`, `kai_action_event`.
- **Target v2:** Bump `DB_VERSION = 2` and `KAI_SCHEMA_VERSION = 2`.
- **On `onUpgrade(db, oldVersion, newVersion)`:**
  - Never call destructive `onCreate` blindly or alter/drop existing v1 tables (`kai_meta`, `kai_note`, `kai_model_capability`, `kai_action_event`) or any Teams tables if co-located in `teams.db`.
  - Keep `kai_meta` (`kai_schema_version` = `"2"`, `migration_status` = `"clean_v2"`) as Kai's sole schema authority (never `PRAGMA user_version` as a competing authority).
  - Run `PRAGMA integrity_check` and `PRAGMA foreign_key_check` before and after migration; capture pre-migration backup + row counts; make all `CREATE TABLE IF NOT EXISTS` and `CREATE INDEX IF NOT EXISTS` statements idempotent across crash boundaries (`§11.6`).
  - Use `ON DELETE RESTRICT` (never `CASCADE` on evidence/audit history).

### Required v2 Tables (`kai_task`, `kai_plan`, `kai_step`, `kai_action`, `kai_budget_ledger`, `kai_evidence`)

```sql
-- 1. kai_task: authoritative task contract, lifecycle state, version, unresolved count
CREATE TABLE IF NOT EXISTS kai_task (
    task_id TEXT PRIMARY KEY,
    tier TEXT NOT NULL CHECK (tier IN ('T0','T1','T2')),
    state TEXT NOT NULL CHECK (state IN (
        'DRAFT','PLANNING','RUNNING','VERIFYING','PAUSED',
        'COMPLETED_WITH_EVIDENCE','PARTIALLY_COMPLETED','NOT_COMPLETED',
        'CANCEL_REQUESTED','CANCELLED'
    )),
    pause_reason TEXT,
    original_request_ref TEXT NOT NULL,
    original_request_hash TEXT NOT NULL,
    accepted_contract_version INTEGER NOT NULL,
    accepted_contract_hash TEXT NOT NULL,
    accepted_contract_json TEXT NOT NULL,
    current_plan_revision INTEGER NOT NULL DEFAULT 0,
    replan_count INTEGER NOT NULL DEFAULT 0,
    unresolved_actions INTEGER NOT NULL DEFAULT 0,
    continuation_of TEXT,
    version INTEGER NOT NULL DEFAULT 1,
    created_at_ms INTEGER NOT NULL,
    updated_at_ms INTEGER NOT NULL,
    closed_at_ms INTEGER,
    FOREIGN KEY (continuation_of) REFERENCES kai_task(task_id) ON DELETE RESTRICT
);

-- 2. kai_plan: immutable, versioned plan revisions & criteria snapshots
CREATE TABLE IF NOT EXISTS kai_plan (
    plan_id TEXT PRIMARY KEY,
    task_id TEXT NOT NULL,
    plan_revision INTEGER NOT NULL,
    schema_version INTEGER NOT NULL,
    plan_json TEXT NOT NULL,
    plan_hash TEXT NOT NULL,
    accepted_criteria_json TEXT NOT NULL,
    accepted_criteria_hash TEXT NOT NULL,
    base_revision TEXT,
    superseded_revision INTEGER,
    author_identity TEXT NOT NULL,
    committed_at_ms INTEGER NOT NULL,
    UNIQUE (task_id, plan_revision),
    FOREIGN KEY (task_id) REFERENCES kai_task(task_id) ON DELETE RESTRICT
);

-- 3. kai_step: ordered steps bound to a task & plan revision
CREATE TABLE IF NOT EXISTS kai_step (
    step_id TEXT PRIMARY KEY,
    task_id TEXT NOT NULL,
    plan_revision INTEGER NOT NULL,
    order_index INTEGER NOT NULL,
    kind TEXT NOT NULL,
    owner_role TEXT NOT NULL,
    required INTEGER NOT NULL CHECK (required IN (0,1)),
    dependencies_json TEXT NOT NULL,
    scope_json TEXT NOT NULL,
    acceptance_criteria_ids_json TEXT NOT NULL,
    verifier_refs_json TEXT NOT NULL,
    worker_mode TEXT NOT NULL,
    risk_tier TEXT NOT NULL,
    state TEXT NOT NULL CHECK (state IN (
        'PENDING','READY','AWAITING_APPROVAL','RUNNING','VERIFYING',
        'PASSED','FAILED','VERIFY_FAILED','UNKNOWN_EXTERNAL_STATE',
        'SKIPPED_WITH_REASON','CANCELLED'
    )),
    retry_count INTEGER NOT NULL DEFAULT 0,
    approval_expiries INTEGER NOT NULL DEFAULT 0,
    last_failure_signature TEXT,
    version INTEGER NOT NULL DEFAULT 1,
    updated_at_ms INTEGER NOT NULL,
    FOREIGN KEY (task_id, plan_revision) REFERENCES kai_plan(task_id, plan_revision) ON DELETE RESTRICT
);

-- 4. kai_action: durable intent + outbox record (complete dispatch contract)
CREATE TABLE IF NOT EXISTS kai_action (
    operation_id TEXT PRIMARY KEY,
    idempotency_key TEXT NOT NULL UNIQUE,
    task_id TEXT NOT NULL,
    plan_revision INTEGER NOT NULL,
    step_id TEXT NOT NULL,
    attempt_id TEXT NOT NULL,
    action_kind TEXT NOT NULL,
    risk_tier TEXT NOT NULL,
    canonical_request_json TEXT NOT NULL,
    request_hash TEXT NOT NULL,
    adapter_name TEXT NOT NULL,
    adapter_version TEXT NOT NULL,
    adapter_fingerprint TEXT NOT NULL,
    approval_token_hash TEXT,
    state TEXT NOT NULL CHECK (state IN (
        'PREPARED','INTENT_RECORDED','DISPATCHED','RUNNING',
        'SUCCEEDED','FAILED','UNKNOWN',
        'RECONCILED_SUCCEEDED','RECONCILED_FAILED','CANCELLED_BEFORE_DISPATCH'
    )),
    lease_owner TEXT,
    lease_expires_at_ms INTEGER,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    result_ref TEXT,
    error_detail TEXT,
    version INTEGER NOT NULL DEFAULT 1,
    created_at_ms INTEGER NOT NULL,
    dispatched_at_ms INTEGER,
    updated_at_ms INTEGER NOT NULL,
    FOREIGN KEY (task_id) REFERENCES kai_task(task_id) ON DELETE RESTRICT,
    FOREIGN KEY (step_id) REFERENCES kai_step(step_id) ON DELETE RESTRICT
);

-- 5. kai_budget_ledger: durable pre-dispatch reservations & reconciled consumption
CREATE TABLE IF NOT EXISTS kai_budget_ledger (
    entry_id TEXT PRIMARY KEY,
    task_id TEXT NOT NULL,
    step_id TEXT,
    agent_id TEXT,
    model_id TEXT,
    provider_name TEXT,
    day_utc TEXT NOT NULL,
    unit TEXT NOT NULL CHECK (unit IN ('TOKENS','WALL_MS','TOOL_CALLS','WORKERS','RETRIES','REPLANS','BYTES','COST_MICROS')),
    reserved_amount INTEGER NOT NULL DEFAULT 0,
    consumed_amount INTEGER NOT NULL DEFAULT 0,
    usage_source TEXT NOT NULL CHECK (usage_source IN ('PROVIDER_REPORTED','LOCALLY_ESTIMATED','UNKNOWN')),
    ledger_state TEXT NOT NULL CHECK (ledger_state IN ('RESERVED','COMMITTED','RELEASED','EXHAUSTED')),
    operation_id TEXT,
    created_at_ms INTEGER NOT NULL,
    updated_at_ms INTEGER NOT NULL,
    FOREIGN KEY (task_id) REFERENCES kai_task(task_id) ON DELETE RESTRICT
);

-- 6. kai_evidence: immutable criterion/step verification records
CREATE TABLE IF NOT EXISTS kai_evidence (
    evidence_id TEXT PRIMARY KEY,
    task_id TEXT NOT NULL,
    plan_revision INTEGER NOT NULL,
    step_id TEXT,
    criterion_id TEXT,
    evidence_type TEXT NOT NULL CHECK (evidence_type IN ('COMMAND','READBACK','DIFF','SOURCE_CHECK','RECEIPT','USER','NONE')),
    evidence_grade TEXT NOT NULL CHECK (evidence_grade IN ('ISOLATED','CI_RECEIPT','USER','STATIC')),
    passed INTEGER NOT NULL CHECK (passed IN (0,1)),
    source_identity TEXT NOT NULL,
    source_revision TEXT,
    check_id TEXT,
    check_version TEXT,
    check_definition_hash TEXT,
    operation_id TEXT,
    content_hash TEXT NOT NULL,
    bounded_metadata_json TEXT NOT NULL,
    retention_policy TEXT NOT NULL,
    created_at_ms INTEGER NOT NULL,
    FOREIGN KEY (task_id) REFERENCES kai_task(task_id) ON DELETE RESTRICT,
    FOREIGN KEY (step_id) REFERENCES kai_step(step_id) ON DELETE RESTRICT,
    FOREIGN KEY (operation_id) REFERENCES kai_action(operation_id) ON DELETE RESTRICT
);

CREATE INDEX IF NOT EXISTS idx_kai_task_state ON kai_task(state, updated_at_ms);
CREATE INDEX IF NOT EXISTS idx_kai_step_task_rev ON kai_step(task_id, plan_revision, order_index);
CREATE INDEX IF NOT EXISTS idx_kai_action_task_state ON kai_action(task_id, state);
CREATE INDEX IF NOT EXISTS idx_kai_budget_task_day ON kai_budget_ledger(task_id, day_utc, unit);
CREATE INDEX IF NOT EXISTS idx_kai_evidence_task_crit ON kai_evidence(task_id, criterion_id);
```

*Note on §11.2 Companion Logical Records:* Blueprint §11.2 also specifies `kai_attempt`, `kai_approval`, `kai_dispatch`, `kai_check_registry`, and `kai_context_manifest` (either as dedicated tables in v2/v3 or versioned canonical payloads). For G2/T1:
- `kai_action_event` (already in v1) SHOULD also gain optional indexed task/step/action correlation inside `redacted_payload_json` (or `ALTER TABLE` nullable columns if added cleanly) without breaking v1 hash-chain continuity (`GENESIS` -> existing rows).
- `kai_approval`, `kai_attempt`, and `kai_dispatch` (`operation_id` -> `team_task_id`, `request_hash`) are recommended to land alongside the 6 tables above before autonomous Teams worker dispatch is enabled (§9.5, §17 G2).

## 2.7 `ReportSchemaV2` JSON Contract (Blueprint Appendix A)

Every final user-facing task report MUST be synthesized deterministically from persisted SQLite records (`kai_task`, `kai_plan`, `kai_step`, `kai_action`, `kai_evidence`, `kai_model_capability`).

### Canonical JSON Contract

```json
{
  "report_schema_version": 2,
  "task_id": "task-...",
  "tier": "T1",
  "outcome": "partially_completed",
  "original_goal": "...",
  "accepted_criteria": [
    {
      "criterion_id": "crit-1",
      "required": true,
      "criterion": "Regression test passes",
      "status": "unverified",
      "evidence_ids": ["ev-1"]
    }
  ],
  "plan_revision": 1,
  "base_revision": "<git tree/commit sha>",
  "final_revision": "<git tree/commit sha or null>",
  "changed_paths": ["app/src/..."],
  "completed_steps": ["step-1"],
  "incomplete_steps": ["step-2"],
  "worker_attempts": [
    {
      "attempt_id": "att-1",
      "step_id": "step-1",
      "worker_role": "coder",
      "worker_mode": "PROPOSAL_ONLY",
      "independent_reviewer": true,
      "outcome": "SUCCEEDED"
    }
  ],
  "providers": [
    {
      "provider_name": "...",
      "model_id": "...",
      "access_method": "LOCAL_INFERENCE",
      "billing_state": "ZERO_ADDITIONAL_COST",
      "terms_verified_at_ms": 1765890000000,
      "data_destination": "On-device only"
    }
  ],
  "verification": [
    {
      "evidence_id": "ev-1",
      "type": "DIFF",
      "grade": "STATIC",
      "passed": true,
      "summary": "Proposed patch diff checked; tests not executed (E1 command provided)"
    }
  ],
  "unresolved_actions": [
    {
      "operation_id": "op-...",
      "action_kind": "...",
      "state": "UNKNOWN",
      "note": "Cancellation does not imply rollback"
    }
  ],
  "security_limitations": [],
  "data_disclosures": [
    {
      "destination": "...",
      "data_classes": ["PROJECT"],
      "retention_summary": "..."
    }
  ],
  "resource_notes": [],
  "uncertainties": [],
  "recovery_state": "none",
  "generated_at": "2026-12-16T18:30:00Z"
}
```

### Mandatory Kotlin Model & Enforcement Rules

```kotlin
enum class ReportOutcome(val wire: String) {
    COMPLETED_WITH_EVIDENCE("completed_with_evidence"),
    PARTIALLY_COMPLETED("partially_completed"),
    NOT_COMPLETED("not_completed"),
    CANCELLED("cancelled")
}

enum class CriterionStatus(val wire: String) {
    PASSED("passed"),
    FAILED("failed"),
    UNVERIFIED("unverified")
}
```

Validation invariants enforced by `ReportBuilder.build(taskId)` (Appendix A):
1. `report_schema_version == 2`.
2. `outcome` MUST be one of the 4 terminal values (`completed_with_evidence`, `partially_completed`, `not_completed`, `cancelled`). Non-terminal tasks use runtime status view, never final report outcomes.
3. **Hard Prohibition:** `outcome == completed_with_evidence` MUST throw/fail closed if **any** `required == true` criterion has `status != "passed"`, or if `unresolved_actions` is non-empty.
4. Distinguish app-observed facts from worker claims; never report `"tests passed"` for unverified `USER` or `STATIC` output.
5. For `outcome == cancelled`: list every unresolved `kai_action` in `unresolved_actions` and include explicit notice that **cancellation does not imply rollback**.
6. Disclose every external `provider_name`, `model_id`, `terms_verified_at_ms`, `data_destination`, and transferred `data_classes`.

---

# Part III — C0 Live2D Cubism Licensing Check (`Live2D/CubismJavaSamples`)

Verified directly via GitHub API against `Live2D/CubismJavaSamples` (`LICENSE.md`, `README.md`) and `Live2D/CubismJavaFramework` (`LICENSE.md`) on `2026-12-16`.

## 3.1 Multi-Layer License Structure (Verified from `LICENSE.md`)

`Live2D/CubismJavaSamples` is **not** covered by a single permissive open-source license. Four distinct legal instruments apply:

| Component | Repository Path / Scope | Governing License / Agreement | Verified Terms & URL |
|---|---|---|---|
| **Live2D Cubism Components** (`CubismJavaSamples`, `CubismJavaFramework`) | `Sample/`, `Framework/` (Git submodule `Live2D/CubismJavaFramework`) | **Live2D Open Software License** | `https://www.live2d.com/eula/live2d-open-software-license-agreement_en.html` |
| **Live2D Cubism Core for Java** (`libLive2DCubismCore.so` / Core Java bindings) | `Core/` (**NOT** stored in the GitHub repo; must be downloaded separately from Live2D) | **Live2D Proprietary Software License** | `https://www.live2d.com/eula/live2d-proprietary-software-license-agreement_en.html` (download: `https://www.live2d.com/download/cubism-sdk/download-java/`) |
| **Cubism SDK Release License** (Publication License) | Any **business** distributor (entity with annual gross revenue **> 10,000,000 JPY** for the most recent fiscal year) | **Cubism SDK Release License** | `https://www.live2d.com/en/download/cubism-sdk/release-license/` |
| **Bundled Sample Models** (`Haru`, `Hiyori`, `Mao`, `Mark`, `Natori`, `Ren`, `Rice`, `Wanko`) | `Sample/src/main/assets/{Haru,Hiyori,Mao,Mark,Natori,Ren,Rice,Wanko}` | **Free Material License** + **Sample Model Terms** (per model) | `https://www.live2d.com/eula/live2d-free-material-license-agreement_en.html` and `https://www.live2d.com/eula/live2d-sample-model-terms_en.html` |

## 3.2 Technical Baseline Verified in `CubismJavaSamples/README.md`

- **Cubism Version:** Compatible with **Cubism 5.3**.
- **Android Compatibility:** Runs on **Android API 21+** (`Kai` targets `minSdk 26` / `compileSdk 36` / `targetSdk 36`). Tested by Live2D on **Pixel 9 (API 36, 16 KB page sizes ✔︎)** and **Pixel 7a (API 36)**.
- **Build Toolchain (Upstream):** Gradle `8.11.1`, AGP `8.9.1`, JDK `21.0.7`, Android SDK Platform `36.0`.
- **Binary Integration Note:** `Core/` is excluded from the public GitHub repository; developers must manually download the Cubism SDK for Java ZIP from Live2D and copy `Core` contents into `Core/` before building.

## 3.3 C0 Verdict & Clean-Room Kai Impact

1. **GPL-3.0 Conflict Eliminated:** Because `mechy007/Kai` is a clean-room **Apache-2.0** repository with zero copied AntiGem GPL-3.0 code, Kai avoids AntiGem's hard GPL-3.0 vs proprietary `libLive2DCubismCore.so` linking conflict (`C0_character_and_overlay_feasibility.md` §4.2).
2. **C0 Remains GATED (External Legal & Asset Clearance):**
   - **Cannot ship or bundle** `Live2D Cubism Core` (`libLive2DCubismCore.so`) or `CubismJavaSamples` assets (`Haru`, `Hiyori`, etc.) in public/distributable Kai builds until a human completes written review of:
     1. Live2D Open Software License vs Apache-2.0 compatibility/notice obligations;
     2. Live2D Proprietary Software License redistribution terms for `libLive2DCubismCore.so`;
     3. Live2D Cubism SDK Release License & AI/companion/Expandable Application clauses;
     4. Free Material License / Sample Model Terms (sample models are **not** cleared for product redistribution; final Kai character requires a lawfully commissioned/licensed desktop-authored rig + Asset Register per Blueprint §13.6).
3. **Unblocked G1/G2 Path:** Per Blueprint §17 G1/G4, Kai continues using the clean-room `AvatarController` + `StaticFallbackCharacter` (`renderer_fallback`) behind `PresentationHost` (`full_screen` ↔ `floating_overlay`) while C0 legal review proceeds in parallel.

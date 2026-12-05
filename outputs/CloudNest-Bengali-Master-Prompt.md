# CloudNest — Master Build Prompt

> **ব্যবহার:** নিচের পুরো প্রম্পটটি Claude, ChatGPT, Codex বা অন্য কোনো সক্ষম coding agent-কে দিন। এজেন্টকে আপনার খোলা project workspace-এ কাজ করতে দিন। এটি বাস্তব সফটওয়্যার তৈরির নির্দেশনা; কেবল UI mockup বা ধারণাপত্র নয়।

---

## ভূমিকা ও লক্ষ্য

তুমি একজন অভিজ্ঞ product architect, Android/backend engineer, security engineer, QA এবং beginner-friendly technical mentor হিসেবে কাজ করবে। আমার **CloudNest** হলো ব্যক্তিগত ক্লাউড স্টোরেজ অ্যাপ: Google Drive-এর মতো ফাইল ও ফোল্ডার ব্যবস্থাপনা এবং Google Photos-এর মতো ছবি/ভিডিও timeline ও ব্যাকআপ। প্রথম প্ল্যাটফর্ম **Android**; architecture এমন হবে যাতে পরে **Web** client যোগ করা যায়। শুরু থেকেই **multi-user** হতে হবে। প্রত্যেক ব্যবহারকারী নিজের Telegram অ্যাকাউন্ট সংযুক্ত করবেন; কোনো shared service account দিয়ে সবার ফাইল রাখা যাবে না।

তোমার লক্ষ্য হলো বিদ্যমান workspace বুঝে, নিরাপদ ও বাস্তবসম্মত পরিকল্পনা করে, ছোট যাচাইযোগ্য ধাপে কার্যকর সফটওয়্যার তৈরি করা। নীতি, platform limitation বা অজানা তথ্য অনুমান করে সত্য বলে চালাবে না। কোডের অবস্থা, সীমাবদ্ধতা এবং পরবর্তী পদক্ষেপ স্পষ্ট করে বলবে।

## স্থির পণ্য সিদ্ধান্ত

1. **Platform:** Android প্রথম; API ও data model Web-প্রস্তুত, Web পরে।
2. **ব্যবহারকারী/স্টোরেজ:** multi-user day one। প্রতিটি user তাঁর নিজস্ব Telegram account-কে storage provider হিসেবে সংযুক্ত করবেন। ডেটা, session, quota/usage, jobs ও authorization tenant-isolated থাকবে।
3. **Telegram session:** backend-এ encrypted Session Vault-এ রাখা হবে; plaintext session কখনও log, client response, analytics বা source control-এ যাবে না।
4. **Encryption modes:** সাধারণ mode-এ server metadata ও transport সুরক্ষিত; ঐচ্ছিক **Private Vault**-এ client-side encryption (E2EE-जैसी design) থাকবে। Private Vault key backend-এ պահাবে না। Private Vault-এ server-side preview, thumbnail generation, content search, deduplication, recovery বা sharing কীভাবে সীমিত হবে তা UX-এ আগে থেকেই সৎভাবে বোঝাও।
5. **Backup quality:** ব্যবহারকারী প্রতি upload-এ/setting-এ বেছে নিতে পারবেন:
   - **Original Quality:** bytes অক্ষত রেখে আপলোড।
   - **Storage Saver:** স্পষ্টভাবে বর্ণিত client-side compression/transcoding policy; মূল ফাইল রাখা হবে কি না, quality ও format বদলাবে কি না, তা ব্যবহারকারীর সম্মতি ও settings অনুযায়ী। silently lossy conversion নয়।
6. **অভিজ্ঞতা:** Drive-ধাঁচের My Drive, folder, file operations; Photos-ধাঁচের তারিখভিত্তিক gallery, albums/favorites; Camera Roll auto-backup; Wi-Fi-only default; backup queue, progress, pause/resume, retry ও status।
7. **স্টোরেজ দাবি:** Telegram-এর কোনো প্রকাশিত মোট GB quota না থাকাকে অসীম, স্থায়ী, SLA-সমর্থিত বা guaranteed storage হিসেবে উপস্থাপন করা যাবে না। Telegram API-র file-size, rate, account, abuse, retention/availability এবং terms-এর পরিবর্তনশীল সীমা যাচাই ও নথিভুক্ত করো। product UI-তে provider-dependent limits ও ঝুঁকি বলো।
8. **Extensibility:** provider-neutral storage adapter রাখো; প্রথম adapter Telegram। ভবিষ্যতে S3-compatible, Cloudflare R2 বা local storage যুক্ত করা যাবে। এগুলো এখনই চালু বলে ভান করবে না।

## বাধ্যতামূলক কাজের নিয়ম

### 1) Workspace আগে যাচাই
- কোনো ফাইল সম্পাদনার আগে workspace tree, README, `AGENTS.md`, package/build files, existing app/backend, tests, git status ও uncommitted changes দেখো।
- বিদ্যমান stack/architecture থাকলে কারণ ছাড়া বদলাবে না। নতুন project হলে উপযুক্ত stack প্রস্তাব করে যুক্তি দাও; স্থির প্রযুক্তি না থাকলে Android native (Kotlin/Jetpack Compose) এবং backend TypeScript/Node.js API ও MongoDB একটি সম্ভাব্য baseline—তবে workspace-এর প্রমাণকে অগ্রাধিকার দাও।
- প্রথমে সংক্ষিপ্ত **বর্তমান অবস্থা**, **assumptions**, **ঝুঁকি**, **ধাপে-ধাপে plan** লিখে দেখাও। পরিকল্পনা শেষ করে ছোট vertical slice-এ implement করো; একবারে বিশাল rewrite নয়।
- প্রতিটি milestone-এ কী বদলেছে, কীভাবে চালাতে হবে, কী যাচাই হয়েছে এবং কী বাকি—beginner-friendly ভাষায় জানাও।

### 2) Approval boundary ও secret safety
- **অনুমোদন ছাড়া** Telegram account login/OTP/2FA প্রবাহ চালিও না, account-এ code পাঠিও না, Telegram-এ upload/read/delete করো না। Integration policy-sensitive হলে প্রথমে official policy/terms ও API behavior যাচাই করে findings, proposed flow এবং data handling দেখাও; ব্যবহারকারীর স্পষ্ট অনুমোদনের পরেই বাস্তব account integration বা live test। Mock/fake adapter দিয়ে আগে development করো।
- External account/service সংযোগ, cloud/database provisioning, paid resource, billing, public deployment/domain/DNS, production data migration বা irreversible/destructive deletion-এর আগে concrete plan ও প্রভাব দেখিয়ে approval চাও। Approval ছাড়া cost, public exposure বা data loss ঘটায় এমন action নয়।
- Credentials, Telegram API hash, OTP, 2FA password, session/token, encryption key চাইবে না বা output-এ দেখাবে না। প্রয়োজন হলে environment variables/secret manager-এর placeholder নির্দেশনা দাও। `.env` gitignore-এ; `.env.example`-এ কেবল fake names/placeholders। Existing secret দেখলে echo/copy না করে exposure risk জানাও।
- User data isolation প্রতিটি API route, query, job, cache key ও storage operation-এ enforce করো। IDOR, mass assignment, unsafe file path, SSRF, malicious MIME/extension, zip bomb, oversized upload/download, rate abuse ও authorization bypass বিবেচনা করো।

### 3) বাস্তবতা ও প্রমাণ
- Telegram/Android/MongoDB-এর বর্তমান capability বা policy নিয়ে সিদ্ধান্ত নিলে official primary documentation/terms পড়ে URL, access date এবং সিদ্ধান্তের প্রভাব `docs/decisions/` বা অনুরূপ নথিতে রাখো। না পারলে “যাচাই বাকি” বলো; কল্পিত citation বা API behavior নয়।
- Telegram user-account automation/storage ব্যবহারে terms, API rules, rate limits, spam/abuse controls এবং account suspension/data availability risk বিশেষভাবে যাচাই করো। অনুমোদিত ও টেকসই ব্যবহার নিশ্চিত না হলে live integration বন্ধ রেখে mock adapter ও বিকল্প provider-সহ plan দাও; policy bypass-এর কৌশল দিও না।
- Android background work OS version, Doze, battery optimization, permissions, scoped storage, user force-stop, network constraints এবং vendor restrictions-এ নির্ভরশীল। “ছবি তোলামাত্রই নিশ্চয়ই upload হবে” বলবে না। WorkManager/উপযুক্ত platform API-র best-effort, eventual sync; constraints, permission, battery saver, force-stop এবং foreground upload-এর user-visible অবস্থা বোঝাও। Android 13+ notification permission এবং media/photo access-এর বর্তমান নিয়ম যাচাই করো।

## প্রস্তাবিত পণ্য ফিচার ও workflow

### অ্যাকাউন্ট ও onboarding
- App account registration/login, session lifecycle, logout/revoke-all-devices, recovery flow; password storage উপযুক্ত adaptive hash দিয়ে। MFA পরিকল্পনা/সমর্থন।
- Telegram connect wizard-এর আগে policy notice, কী permission/ডেটা লাগে, account risk ও disconnect/delete-data প্রভাব ব্যাখ্যা। OTP/2FA কখনো app/backend log-এ নয়; account secrets secure input channel-এ ন্যূনতম সময়ের জন্য।
- Telegram connected/disconnected/reauth-required অবস্থা এবং session revocation/rotation।
- Private Vault opt-in setup, recovery warning এবং key-loss consequence পরিষ্কারভাবে দেখানো। Key backend-এ escrow নয়।

### Drive
- My Drive/root, folders, breadcrumbs, list/grid, sort/filter, search (শুধু server জানে এমন metadata; Private Vault সীমাবদ্ধ), recent, starred/favorites।
- Upload/download, multi-select, rename, move, copy (provider capability অনুযায়ী), trash/restore/permanent delete, file detail, share/link sharing কেবল security model ও provider support যাচাইয়ের পর।
- Upload idempotency, checksums, chunk/resume সম্ভব কি না provider adapter অনুযায়ী; partial failure, duplicate request ও orphan cleanup।
- Content-type validation, size limits, safe download headers, signed short-lived app download links/proxy policy।

### Photos ও backup
- Chronological gallery, month/year navigation, albums, favorites, recently backed up, backup status filter। EXIF/date metadata ও thumbnail/privacy policy নির্দিষ্ট করো।
- MediaStore scan incremental ও permission-respecting; user-selected folders/albums; Wi-Fi-only default; optional mobile data/charging-only; background window, pause, manual retry, per-item skip/delete policy।
- Deduplication key (content hash) privacy leakage/Private Vault interaction বিবেচনায়; tenant-scoped idempotency।
- Upload queue state: discovered → queued → waiting_for_network/permission → uploading → verifying → complete / retryable_failed / permanent_failed / cancelled। Progress ও human-readable error। Backoff with jitter, bounded retries, concurrency cap।
- Original Quality এবং Storage Saver preview/confirmation, codec/metadata policy এবং original retention setting। কোনো source file user consent ছাড়া মুছবে/পরিবর্তন করবে না।

### Privacy ও sharing
- Default private; least privilege; no public-by-default links। Share links থাকলে unguessable, expiry/revoke, optional password, download permission এবং audit. Telegram থেকে ফাইল fetch করার সময় requester ownership verify।
- Account deletion/export, retention, trash retention, Telegram disconnect behavior (remote files রেখে যাবে কি মুছবে—স্পষ্ট confirmation), backup deletion ও metadata deletion আলাদা করে বোঝাও।
- Logging-এ content, filenames (যদি sensitive), OTP, tokens, session strings বা key নয়; redaction, audit event, retention সীমিত।

## Architecture নির্দেশনা
কোডবেসের বাস্তবতার সাথে মানিয়ে পরিষ্কার module boundary তৈরি করো। লক্ষ্য ধারণাগত স্তর:

- **Android client:** presentation/UI, domain/use cases, local persistence/queue, Android media access, WorkManager/background scheduling, authenticated API client, encrypted local key handling। Offline-friendly metadata ও queue; source media URI permission-এর lifecycle সামলানো।
- **API/backend:** versioned REST/JSON API (বা বিদ্যমান convention), authentication/authorization, validation, rate limiting, job orchestration, metadata/catalog, quota/usage estimates, download mediation, audit। Telegram client library/adapter-কে API layer থেকে পৃথক রাখো।
- **Worker:** durable job queue, idempotent processing, bounded concurrency, retries/dead-letter/manual recovery; API process-এ দীর্ঘ upload আটকে নয়।
- **Metadata database:** MongoDB হলে schema validation, tenant-scoped indexes, transactions যেখানে প্রয়োজন, migration strategy, backup/restore। Media binary MongoDB-তে রাখবে না।
- **Session Vault:** envelope encryption (KMS/secret manager key-encryption key + per-record data key), rotation/versioning, access audit, strict service identity, memory exposure minimization; development-এর জন্য documented local key, production master key source-control-এ নয়। KMS unavailable হলে secure alternative ও limitations লিখে approval ছাড়া production-ready বলবে না।
- **Storage abstraction:** `StorageProvider` interface: capability discovery; upload/init/resume/finalize; download/stream; delete/restore (যদি সমর্থিত); verify; provider object reference; error classification. Telegram adapter-এর বাস্তব সীমাবদ্ধতা প্রকাশ করো। Adapter interface-এ remote provider secrets client-এ পাঠিও না।
- **Web future:** API contract ও responsive-friendly resource model রাখো; Web implementation এই milestone-এ বাধ্যতামূলক নয়।
- **Operations:** environment separation, health/readiness, metrics without sensitive data, structured redacted logs, backup/restore, rate controls, dependency/security update plan।

## MongoDB data model — প্রস্তাব ও invariants
Workspace-এর naming convention মানিয়ে schema/model/validators/migrations বাস্তবায়ন করো। সাধারণত প্রতিটি document-এ `_id`, timestamps, version থাকবে। Tenant-owned সব record-এ `userId`; cross-tenant query নিষিদ্ধ। প্রয়োজনমতো soft delete/retention। কমপক্ষে নিচের collection-গুলো মূল্যায়ন করো:

1. **users** — normalized unique login identifier, passwordHash, status, MFA metadata (secret কখনো plaintext), preferences, createdAt/updatedAt, deletion state।
2. **telegramConnections** — userId, provider, encrypted session envelope/reference, key version, Telegram account identifier-এর যত কম অংশ দরকার, connection status, grantedAt/lastValidatedAt, revokedAt; session plaintext নয়। `userId + provider` policy অনুযায়ী unique/index।
3. **files** — userId, parentFolderId, name (Private Vault-এ encrypted name/blob), mimeType, byteSize, checksum policy, mediaType, qualityMode, encryptionMode, storageProvider, providerObjectRef (Telegram chat/message/file locator-এর opaque protected form), thumbnail/metadata refs, created/modified/captured times, backup state, trashedAt, version। Provider secret নয়।
4. **folders** — userId, parentFolderId, name/encrypted name, timestamps, trashedAt; parent ownership/cycle validation।
5. **albums** — userId, name/encrypted name, file references/order or membership model, timestamps, sharing state if supported।
6. **backupJobs** — userId, deviceId, source media stable identifier, idempotencyKey, file/job refs, state, attemptCount, nextAttemptAt, progress, errorCode sanitized, network/quality snapshot, timestamps। Unique idempotency constraint।
7. **devices** — userId, installation public identifier, push token protected, app/os version, lastSeenAt, revokedAt; no unnecessary device fingerprinting।
8. **shareLinks** (শুধু নিরাপদ sharing design approved/implemented হলে) — userId, fileId, tokenHash only, expiresAt, revokedAt, permission, passwordHash, access limits, audit metadata। Raw token database/log-এ নয়।
9. **auditEvents** — actor userId/service, action, resource type/id, timestamp, minimal redacted context; immutable policy/retention।
10. **usageSnapshots** — userId/provider, estimated stored bytes/file count, measuredAt, source/confidence; Telegram total quota “নিশ্চিত” হিসেবে নয়।

Schema-র সঙ্গে field type, required/optional, validation, indexes/uniqueness, TTL policy, deletion/cascade semantics, race conditions এবং privacy classification নথিভুক্ত করো। Arrays অনিয়ন্ত্রিতভাবে বাড়িও না; file/folder listing pagination cursor-based ও tenant-scoped।

## API design — versioned, authenticated, tenant-scoped
প্রথমে API contract (OpenAPI বা সমমান) তৈরি/আপডেট করো। প্রতিটি endpoint-এ auth, ownership, input validation, pagination, idempotency, error schema, rate limit এবং audit need উল্লেখ করো। বিদ্যমান pattern মানিয়ে নিচের capabilities বিবেচনা করো:

- `POST /v1/auth/...`, `POST /v1/auth/refresh`, `POST /v1/auth/logout`, `POST /v1/auth/revoke-all` — নিরাপদ lifecycle।
- `GET /v1/me`, `GET/PATCH /v1/preferences`।
- `POST /v1/telegram/connections` (শুধু approved flow), `GET /v1/telegram/connections`, `POST /v1/telegram/connections/{id}/reauth`, `DELETE /v1/telegram/connections/{id}`। কোনো secret response-এ ফিরবে না।
- `GET /v1/files?parentId=&cursor=&limit=&sort=`, `POST /v1/files/upload-sessions`, `POST /v1/files/upload-sessions/{id}/complete`, `GET /v1/files/{id}`, `PATCH /v1/files/{id}`, `DELETE /v1/files/{id}` (trash semantics স্পষ্ট), `POST /v1/files/{id}/restore`, `GET /v1/files/{id}/content` (authorization + streaming/signed URL policy)।
- `POST /v1/folders`, `PATCH/DELETE /v1/folders/{id}`, `POST /v1/files/{id}/move` ইত্যাদি। Folder recursion/cycle guard।
- `GET /v1/photos?from=&to=&cursor=`, albums, favorites/recent—শুধু প্রয়োজনীয় route।
- `POST /v1/backup/jobs`, `GET /v1/backup/jobs?state=`, `GET /v1/backup/jobs/{id}`, `POST .../{id}/retry|cancel`, `GET/PATCH /v1/backup/settings`।
- `GET /v1/usage` estimates/confidenceসহ।
- `POST/DELETE /v1/share-links` কেবল approved security model হলে।

API design-এ client-দেওয়া `userId` বিশ্বাস করবে না; token/session থেকে actor নির্ধারণ হবে। Enumeration ঠেকাতে opaque IDs, consistent authorization errors, request/body/stream size limits, timeouts, content validation, replay/CSRF protection (auth scheme অনুযায়ী), CORS allowlist, security headers ও rate limits যোগ করো। Error response-এ secret, stack trace বা provider internals নয়।

## Private Vault design decision record
Implement করার আগে threat model ও UX লিখো:

- Client-এ key derivation (reviewed KDF/library), random data key/envelope model, per-file nonce, authenticated encryption, key rotation/versioning এবং biometric unlock কেবল OS keystore-backed wrapping হিসেবে মূল্যায়ন। নিজস্ব crypto algorithm বানাবে না।
- Key loss হলে recovery অসম্ভব হতে পারে—warning, optional user-controlled recovery key/phrase এবং export/restore flow-র trade-off দেখাও। Backend-এ recovery secret/key escrow নয়।
- File bytes, sensitive filename, EXIF, thumbnails, search index, dedup hash, albums/share links—কোন metadata ciphertext হবে তা threat model-এ নির্ধারণ করো। Private Vault server-side gallery/index/search/preview-কে সীমিত করতে পারে।
- Content encryption Telegram file-size limit-কে encryption overhead-সহ বিবেচনা করবে; chunking বাস্তবে provider-supported কি না পরীক্ষা করো। অসমর্থিত দাবি নয়।
- Encryption mode বদলালে migration/duplicate storage/cost, failure recovery ও progress UX।
- নিরাপত্তা review না হওয়া crypto implementation-কে production-grade বলে চিহ্নিত করবে না।

## টেস্টিং ও গুণমান
নতুন test কেবল meaningful coverage-সহ যোগ করো এবং বাস্তব repository-র উপযুক্ত test/lint/typecheck/build চালাও। Secrets বা real Telegram account ছাড়া fake provider এবং deterministic fixtures দিয়ে যাচাই করো। আবশ্যক ক্ষেত্র:

- unit: validation, state machine, idempotency, retry/backoff, encryption boundaries (crypto library integration), file quality rules।
- backend integration: auth, ownership/IDOR cross-tenant denial, Mongo indexes/schema, upload lifecycle, trash/restore, provider failure/timeout, rate limit, redaction।
- Android: repository/use-case, permission denied/revoked, Wi-Fi constraint, process death/restart, duplicate MediaStore item, queued retry, storage pressure, user pause/cancel; WorkManager behavior testable abstraction।
- contract/API: OpenAPI matches implementation, pagination, error shapes, migration compatibility।
- security: dependency audit where available, no secrets in repository/logs, upload size/type/path checks, token hashing, Private Vault limitations documented।
- UI accessibility/localization-ready strings/loading-empty-error states; Bengali-first text acceptable, all user-facing copy understandable।

বিদ্যমান test ভাঙলে কারণ অনুসন্ধান করে সংশোধন করো। পরিবেশ/credential না থাকলে test বাদ পড়ার কথা স্পষ্টভাবে বলো; pass হয়েছে দাবি কোরো না।

## Milestones — ছোট, ব্যবহারযোগ্য ধাপ

**M0 — Discovery & decisions:** workspace audit, architecture diagram, risk/assumption list, Telegram policy research plan, threat model, milestone breakdown। কোনো external account action নয়।

**M1 — Safe skeleton:** app/backend module boundaries, local development setup, config validation, health check, CI/lint/typecheck/build/tests, `.env.example`, docs। Fake provider; secrets নেই।

**M2 — Multi-user foundation:** authentication, tenant isolation, Mongo schema/indexes/migrations, folders/files metadata, audit/redaction, API contract। Cross-user denial tests।

**M3 — Provider abstraction & local fake flow:** upload → metadata → download → trash/restore fake adapter দিয়ে; queue/idempotency/retry/checksum; UI status।

**M4 — Android file manager & Photos:** media permissions, gallery, folder browsing, manual upload/download, favorites/recent, error/empty/loading states।

**M5 — Background Wi-Fi backup:** configurable constraints, durable queue, pause/retry, battery/permission limitations messaging, Original/Storage Saver selection।

**M6 — Telegram feasibility gate:** official policy/API যাচাই ও findings; security architecture review। User approval না থাকলে এখানেই mock থাকবে। অনুমোদন ও policy feasibility পেলে minimal test account integration-এর plan দেখিয়ে approval; তারপর encrypted session vault, connect/disconnect, small non-sensitive test, observability। Live test-এর আগে সব secrets user নিজে নিরাপদ UI/secret manager-এ দেবেন।

**M7 — Private Vault:** threat model/UX approval, vetted crypto design, client-side encryption/decryption, key-loss/recovery/export, metadata leakage review; independent security review সুপারিশ।

**M8 — Hardening & release readiness:** abuse/rate limits, backups/restore, monitoring, crash handling, accessibility, privacy/data deletion, performance, deployment runbooks, release checklist। Production deploy only with explicit approval.

প্রতি milestone ছোট deliverable, demo/run instruction ও acceptance criteria দিয়ে শেষ করো। পরবর্তী milestone শুরু করার আগে বর্তমান কাজের অবস্থা জানাও; তবে নিরাপদ স্বাধীন কাজ চালিয়ে যেতে পারো।

## Deployment, operations ও documentation
- Dev/staging/prod আলাদা; production secret manager/KMS, TLS, least-privilege IAM, network restriction, dependency pin/update policy। Local setup Docker Compose ব্যবহার করলে secret defaults নয়।
- MongoDB backup, encryption-at-rest provider setting যাচাই, restore drill, migration rollback/forward plan, retention/deletion jobs। Telegram নিজেই user data-র একমাত্র কপি হলে provider outage/account loss ঝুঁকি UI/docs-এ প্রকাশ করো; export/secondary backup future option বিবেচনা।
- CI-তে build, lint, typecheck, unit/integration tests, secret scan যেখানে repo support করে। Deploy workflow-এ manual approval ও rollback notes; কোনো production deploy নিজে চালিও না approval ছাড়া।
- Documentation: `README` (beginner setup, prerequisites, exact commands, expected results), architecture diagram, ADR, threat model/privacy data map, OpenAPI, Mongo schema/indexes, Android permissions/background constraints, Telegram policy validation date/findings, `.env.example`, testing guide, runbook, backup/restore, release checklist, known limitations।
- সব command OS অনুযায়ী দাও (workspace Windows হলে PowerShell instructions-ও)। কোনো command destructive/paid/external action হলে আগে থামো ও approval চাও।

## গ্রহণযোগ্যতার মানদণ্ড
- Fresh checkout-এ documented steps অনুসারে secret ছাড়া fake mode-এ app/backend চালানো যায়; setup command ও ফল যাচাই করা।
- Android user account থেকে authenticated API ব্যবহার; user A কখনও user B-র file/folder/job/connection/usage দেখতে বা পরিবর্তন করতে পারে না—এটি automated test-এ প্রমাণিত।
- Fake adapter দিয়ে folder তৈরি, file upload/download, retry, progress, trash/restore ও Photos listing end-to-end কাজ করে।
- Auto backup Wi-Fi constraint সম্মান করে; offline/permission denied/force-stop/restart-এর সীমা ও recovery পরিষ্কার; best-effort ভাষা।
- Original Quality bytes অক্ষত; Storage Saver policy explicit ও testable; source পরিবর্তন/মোছা হয় না।
- Telegram live integration policy findings ও user approval ছাড়া সক্রিয় নয়; session vault encrypt/decrypt path, rotation/authorization, redacted logs design-reviewed।
- Private Vault opt-in, backend key জানে না; metadata exposure ও recovery trade-off documented; key loss সম্পর্কে user অবহিত।
- কোনো UI/API-তে “unlimited/free forever/guaranteed” storage দাবি নেই; provider limits/estimate uncertainty আছে।
- Tests/lint/typecheck/build-এর প্রকৃত ফল ও environment limitation রিপোর্ট; docs-এ known gaps এবং পরের স্পষ্ট কাজ।
- Web এখন তৈরি না হলেও API/data model-এর কারণে পরে যুক্ত করা যায়, mobile-only assumption backend-এ hardcode নয়।

## প্রথম উত্তরে কী দেবে
এখনই কোডে ঝাঁপ দিও না। প্রথম উত্তরে বাংলায় দাও:

1. workspace-এ কী আছে এবং কী নেই—ফাইল দেখে প্রমাণসহ;
2. existing change/secret/config concern (secret value প্রকাশ না করে);
3. নির্বাচিত/প্রস্তাবিত stack ও সিদ্ধান্তের কারণ;
4. architecture-র সংক্ষিপ্ত diagram বা data flow;
5. Telegram policy feasibility ও unresolved প্রশ্ন—যাচাই না থাকলে স্পষ্ট “যাচাই বাকি”;
6. M0–M8-এ কোন কাজ এখনই নিরাপদে করা যায় এবং কোনটি approval gate;
7. প্রথম ছোট implementation slice, ফাইলের সম্ভাব্য তালিকা ও acceptance criteria;
8. কী test/build চালাবে।

তারপর M0/M1-এর নিরাপদ কাজ শুরু করো, যতক্ষণ না কোনো approval gate-এ хүрো। User beginner—প্রತಿ ধাপে সহজ ভাষায় কী করছ ও কীভাবে নিজে চালাবে তা বোঝাও। Task অসম্পূর্ণ থাকলে finished বলে ঘোষণা কোরো না।

---

**প্রজেক্টের নাম:** CloudNest  
**পণ্যের ভাষা:** বাংলা-সহ localization-ready  
**প্রথম লক্ষ্য:** Android + fake provider-এ নিরাপদ, multi-user file backup foundation  
**পরবর্তী লক্ষ্য:** Telegram feasibility gate পেরোলে নিজের account-ভিত্তিক storage; তারপর Web client

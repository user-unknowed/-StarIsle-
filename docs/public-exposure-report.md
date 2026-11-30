# StarIsle 公网暴露方案与实测报告

日期：2026-11-21
范围：backend-java 网关（8081，`/api/v1/...`）、ai-engine（8000）、部署配置
结论：同意门禁、单入口架构、TLS/限流/CORS、管理端点关闭均已实现并在本地实测通过；**真实公网入口尚未开通**（缺域名/证书或隧道账号授权，见第六节）。

---

## 一、端点分层清单

### 第 1 档：公网可匿名访问（不含个人数据）

| 端点 | 说明 |
|---|---|
| `GET /health` | 健康检查 |
| `GET /error` | 错误页 |
| `POST /api/v1/auth/register` / `login` | 注册、登录 |
| `POST /api/v1/users/register` / `login` | 学生/教师注册、登录 |
| `POST /api/v1/parents/register` / `login` | 家长注册、登录 |
| `GET /api/v1/content/**` | 冥想内容、呼吸练习（纯内容） |
| `GET /api/v1/chat/topics` | 推荐话题卡片 |
| `GET /api/v1/risk/crisis/hotlines` | 危机热线（公益信息） |
| `GET /api/v1/assessment/questions/**` | 测评问卷题干（不含结果） |
| `GET /api/v1/consent/policy` | 隐私政策/同意范围说明（同意前必须可见） |

### 第 2 档：需登录（仅本人，无需额外同意）

| 端点 | 角色 | 说明 |
|---|---|---|
| `GET /api/v1/consent`、`POST /grant`、`POST /revoke`、`GET /audit` | 所有 | 同意管理只能操作本人 |
| `GET/PUT/DELETE /api/v1/users/{id}`、`GET /{id}/export` | 所有 | 仅本人 |
| `POST /api/v1/risk/detect`、`GET /api/v1/risk/level/{userId}` | 所有 | 仅本人 |
| `POST /api/v1/risk/crisis/report` | 所有 | |
| `GET /api/v1/parents/me`、绑定/解绑/授权、紧急预警与资源 | PARENT | 孩子心情/风险另有第 3 档门禁 |

### 第 3 档：需本人显式同意（未同意返回 403 code=40301，绝不返回空数据）

| 端点 | 同意范围 |
|---|---|
| `POST /api/v1/chat/message` | CHAT_MEMORY（对话记忆与对话历史） |
| `GET /api/v1/chat/history/{userId}` | CHAT_MEMORY |
| `POST /api/v1/mood/checkin` | MOOD（心情记录） |
| `GET /api/v1/mood/history/{userId}`、`GET /api/v1/mood/chart/{userId}` | MOOD |
| `POST /api/v1/assessment/submit` | ASSESSMENT（心理测评结果） |
| `GET /api/v1/assessment/result/{id}` | ASSESSMENT |
| `GET /api/v1/parents/children`、`/children/{bindingId}` | GUARDIAN_MOOD_VIEW（学生本人授权 + 绑定已由学生授权） |

### 永不公开（双闸门）

- `POST /api/migration/**`（execute/verify/checksum/keys/rotate/add/encrypt/test）
- `GET /actuator/**`
- `GET /h2-console/**`
- 未在 SecurityConfig 显式声明的路径一律 `denyAll()`
- nginx 层额外显式 `return 404` 阻断以上前缀，即使应用配置出错也不会到达网关

### ai-engine（8000）端点

除 `GET /health` 外全部要求 `X-Internal-Token`（缺令牌返回 401 `{"detail":"internal service only"}`），包括 `/chat`、`/risk/check`、`/emotion/analyze`、`/topics`、`/ws/chat/{user_id}`、`/knowledge/**`、`/skills/status`。默认绑定 `127.0.0.1`，容器内 `0.0.0.0` 但仅存在于内网，无公网端口映射。

---

## 二、同意门禁实现

- **范围**：四个 scope（CHAT_MEMORY / MOOD / ASSESSMENT / GUARDIAN_MOOD_VIEW），每个 scope 有 displayName 与用途说明，`GET /api/v1/consent/policy` 公开可读。
- **有效期与版本**：`ConsentRecord` 记录 grantedAt / expiresAt / policyVersion（当前 `2026-11-21`）；默认 180 天，上限 365 天。
- **记录与撤回**：`POST /grant` `{scope, ttlDays}`、`POST /revoke` `{scope}`；撤回即置 `revokedAt=now`、`expiresAt=now`，**立即失效**（已实测：撤回后下一次请求即 403）。
- **审计留痕**：`ConsentAuditLog` 仅追加，记录 GRANT / REVOKE / DENIED、scope、policyVersion、clientIp、userAgent、detail；`GET /api/v1/consent/audit` 可查本人记录。
- **明确错误码**：未同意返回 HTTP 403 + `{"code":40301,"message":"CONSENT_REQUIRED: ...","data":{scope, policyVersion, grantEndpoint, statusEndpoint}}`；家长场景另带 `reason=STUDENT_CONSENT_MISSING|BINDING_NOT_AUTHORIZED` 与 `blockedBindings` 明细。
- **防冒用**：测评提交的用户 ID 一律取登录态，忽略请求体中的 userId（已实测：body 伪造 userId 被忽略）。
- **防泄露修复**：家长绑定/授权接口的响应不再返回 `latestMood/riskLevel/lastCheckinDate`（此前未授权即回传心情与风险，属隐私泄露，已修复并实测为 null）。

---

## 三、公网架构与加固

```
公网 ──> [nginx 唯一入口 80/443] ──> backend-java 网关(容器内 8080)
                                        └──> ai-engine(内网 8000，需 X-Internal-Token)
                                        └──> postgres/mongodb/redis（仅容器内网）
```

- **单入口**：docker-compose 中仅 nginx 映射 80/443；backend 改为 `127.0.0.1:8081:8080`；ai-engine 与三个数据库只 `expose`，无宿主端口。
- **TLS**：nginx 仅 TLS 1.2/1.3 + HSTS；网关另有 `application-public.yml` 可选自带 TLS（PKCS12，TLS1.2/1.3）。
- **限流**：双层——nginx `limit_req` 20r/s + 网关内 `RateLimitFilter` 令牌桶（键=IP+登录用户，超限 429 `code=42900`）；公网 profile 默认 rps=20/burst=40、`trust-proxy=true`。
- **CORS 白名单**：`CORS_ALLOWED_ORIGINS` 显式配置；通配时禁止凭证；未允许来源不带 `Access-Control-Allow-Origin`。
- **管理端点关闭**：网关内需 `X-Admin-Token` 且 `admin-enabled=true`（公网 profile 硬编码 false，默认关闭）；nginx 直接 404 阻断。
- **ai-engine 收紧**：除 `/health` 全端点需内部令牌；WebSocket 握手前校验 `x-internal-token`，失败 close(1008)；无 CORS 白名单时不注册 CORS 中间件。
- **网关 WebSocket**：`/ws/chat/{userId}` 握手校验 JWT、userId 与路径一致、Origin 白名单。

---

## 四、实际改动文件清单

**backend-java 新增**
- `consent/ConsentScope.java`、`entity/ConsentRecord.java`、`entity/ConsentAuditLog.java`
- `repository/ConsentRecordRepository.java`、`repository/ConsentAuditLogRepository.java`
- `service/ConsentService.java`、`controller/ConsentController.java`
- `exception/ConsentRequiredException.java`
- `config/RateLimitFilter.java`、`config/WebSocketAuthInterceptor.java`
- `src/main/resources/application-public.yml`

**backend-java 修改**
- `config/SecurityConfig.java`（最小放行 + 管理端点双闸门 + denyAll 兜底 + 统一 401/403 JSON）
- `config/AppConfig.java`（consent/rate-limit/admin/CORS/AI token 配置）
- `config/GlobalExceptionHandler.java`（ConsentRequiredException → 403/40301；兜底异常落日志）
- `config/WebSocketConfig.java`（握手鉴权）
- `controller/ChatController.java`、`MoodController.java`、`AssessmentController.java`（重写）、`ParentController.java`（门禁 + `toBindingSummary` 防泄露）
- `service/ChatService.java`（转发 ai-engine 时带 `X-Internal-Token`）
- `src/main/resources/application.yml`

**ai-engine 修改**
- `app/main.py`：内部令牌中间件、CORS 白名单化、WebSocket 令牌校验、默认绑定 127.0.0.1

**部署**
- `server-services/deployment/docker-compose.yml`：端口隔离 + nginx 服务 + 安全环境变量
- `server-services/deployment/nginx/nginx.conf`：重写为单入口公网配置（TLS、限流、管理路径 404 阻断、WebSocket 代理）

---

## 五、实测结果（HTTP 8081 本地实例，全部真实响应）

### 未登录 / 匿名
| 请求 | 实际响应 |
|---|---|
| `GET /health` | 200 `{"status":"healthy","service":"starisle-api","version":"1.0.0"}` |
| `GET /api/v1/consent/policy` | 200，含 4 个 scope 说明与撤回路径 |
| `GET /api/v1/chat/topics` | 200 |
| `GET /api/v1/content/meditations` | 200 |
| `GET /api/v1/assessment/questions/phq9` | 200 |
| `GET /api/v1/chat/history/u1` | **401** `{"code":401,"message":"请先登录"}` |
| `GET /api/v1/mood/history` | **401** |
| `GET /api/migration/keys` | **401** |
| `GET /api/migration/keys` + 正确 `X-Admin-Token`（但 admin 默认关闭） | **401**（双闸门第二层生效） |
| `GET /actuator/health` | **401** |
| `GET /h2-console` | **401** |

### 同意门禁（登录学生）
| 请求 | 实际响应 |
|---|---|
| `POST /chat/message` 未同意 | **403** `{"code":40301,"message":"CONSENT_REQUIRED: 未获得本人对 CHAT_MEMORY 的授权","data":{scope,policyVersion,grantEndpoint,statusEndpoint}}` |
| `GET /chat/history/{uid}` 未同意 | **403** 同上 |
| `POST /mood/checkin` 未同意 | **403** `... 未获得本人对 MOOD 的授权` |
| `POST /assessment/submit` 未同意（body 伪造他人 userId） | **403** `... 未获得本人对 ASSESSMENT 的授权` |
| `POST /consent/grant CHAT_MEMORY` | 200，expiresAt=+30天 |
| `POST /chat/message` 已同意 | 200，真实模型回复（model=sft_xiaoxing_v1/final_model，22.2s） |
| `POST /consent/revoke` | 200 `"已撤回，授权立即失效"` |
| `POST /chat/message` 撤回后 | **403** 40301（立即失效） |
| `GET /consent/audit` | 200，可见 GRANT/REVOKE/DENIED、clientIp、detail |
| 测评已同意提交（body 伪造 userId） | 200，`user_id` 为登录本人、返回真实 result_id |
| `GET /assessment/result/{id}` 本人 | 200 |
| 撤回 ASSESSMENT 后再提交/查结果 | **403** 40301 |

### 家长查看孩子
| 请求 | 实际响应 |
|---|---|
| `POST /parents/children/bind` | 200，**latestMood/riskLevel/lastCheckinDate 均为 null**（修复后） |
| `POST /parents/children/{id}/authorize` | 200，同样不含隐私字段 |
| `GET /parents/children`（学生未同意） | **403** 40301 + `reason=STUDENT_CONSENT_MISSING` + `blockedBindings` 明细 |
| 学生授予 GUARDIAN_MOOD_VIEW 后 | 200，含 latestMood/riskLevel |

### 加固实测
| 项目 | 结果 |
|---|---|
| CORS 允许来源（localhost:3000 预检） | 200，`Access-Control-Allow-Origin: http://localhost:3000` |
| CORS 未允许来源（evil.example.com） | 403，无 ACAO 头 |
| 限流（400 并发请求，默认 100rps/burst200） | 208×200 / 192×429，429 体 `{"code":42900,"message":"RATE_LIMITED: 请求过于频繁"}` |
| 公网 profile（8443，20rps） | 44×200 / 36×429 |
| ai-engine 直连无令牌 | **401** `{"detail":"internal service only"}` |
| ai-engine 带令牌 | 200 |
| 网关经内部令牌转发 chat | 200，真实模型回复 |
| TLS：`https://127.0.0.1:8443/health` | 200 + `Strict-Transport-Security` 头 |
| 明文 HTTP 访问 TLS 端口 | 拒绝（requires TLS） |
| 公网 profile CORS（app.example.com） | 200 + ACAO 正确 |
| 公网 profile 管理端点 | 401 |

---

## 六、公网通道说明与局限

**已选定方案②：Cloudflare Tunnel（命名隧道）。隧道已创建并连通、公网主机名已配置；但公网解析尚未生效，阻塞于域名 NS 未委托给 Cloudflare。**

### 6.1 已完成（真实状态，2026-11-27）

- Cloudflare 账号：`ababa13322978808@foxmail.com`（通过 Trae Cloudflare 插件 API 授权操作，未使用浏览器 cert.pem 登录，未索要账号密码）。
- 账号下发现域名：`starisle.com`（zone id `4214d112c3940fe85f73db32720dcd62`，类型 full，状态 **pending**）。
- 命名隧道：`starisle-gateway`（tunnel id `0703c8b1-04f1-4248-92a7-3b91297c0d86`），远程托管（config_src=cloudflare）。
- 公网主机名：`starisle.starisle.com` → CNAME `0703c8b1-04f1-4248-92a7-3b91297c0d86.cfargotunnel.com`（proxied，已在 Cloudflare DNS 创建）。
- ingress：`starisle.starisle.com` → `http://127.0.0.1:8081`（本机网关默认 profile），末尾 `http_status:404` 兜底。
- 连接器：本机 `cloudflared 2026.11.1` 已启动，向 Cloudflare 边缘注册 4 条连接（lax01 / lax07 / lax12 / lax13），origin IP `58.63.214.213`，进程存活。
- 源站：`http://127.0.0.1:8081/health` 实测返回 `{"status":"healthy","service":"starisle-api"}`。
- 记录下发验证：直接向 Cloudflare NS `dom.ns.cloudflare.com` 查询，`starisle.starisle.com` 正确返回该 CNAME。

### 6.2 当前阻塞（需要你操作，我无法代劳）

`starisle.com` 的权威 NS 目前仍是注册商 brandbucket 的 `ns1.brandbucket.com` / `ns2.brandbucket.com`，**尚未切到 Cloudflare 分配的 `colette.ns.cloudflare.com` / `dom.ns.cloudflare.com`**。因此：

- 公网解析器（1.1.1.1 / 8.8.8.8）查询 `starisle.starisle.com` 返回 Non-existent domain；
- `https://starisle.starisle.com/health` 探测失败在 DNS 层（“未能解析此远程名称”），并非隧道或源站问题。

要让公网入口真正生效，需你在域名注册商（brandbucket）处完成以下任一操作：

- **方式 A（推荐，完整托管）**：将 `starisle.com` 的 NS 改为 `colette.ns.cloudflare.com` 和 `dom.ns.cloudflare.com`。生效后（几分钟到数小时）Cloudflare 即变为权威，`starisle.starisle.com` 立即可解析，TLS 由 Cloudflare 边缘终结。
- **方式 B（不改 NS，仅加记录）**：若 brandbucket 允许编辑 DNS，在 brandbucket 侧新增 CNAME：`starisle.starisle.com` → `0703c8b1-04f1-4248-92a7-3b91297c0d86.cfargotunnel.com`（关闭代理 / 灰云）。公网经 brandbucket 解析到 cfargotunnel，再进 Cloudflare 边缘 → 隧道 → 源站，无需 NS 全量委托。

> 我无法替你登录 brandbucket 修改 NS 或 DNS。完成后告诉我，我会立即从公网地址复测并把真实外部响应回填到本报告第六节。

### 6.3 可选即时兜底（需你确认，未自动启用）

若希望立刻拿到一个可用的公网地址而不等 NS 生效，可改用 Cloudflare **Quick Tunnel**（随机 `*.trycloudflare.com`，重启即变，仅适合临时联调）。你已明确选择方案②命名隧道，故我未自动启用；如需我立即开一个 Quick Tunnel 作为临时入口，请确认。

### 6.4 通道局限

- 依赖 Cloudflare 第三方服务；边缘带宽、延迟与可用性受其影响。
- 源站本机当前为默认 profile（H2 内存库），重启会清空测试账号与同意记录；公网长期运行应切换到 PostgreSQL（设置 `DATABASE_URL` 等）。
- 命名隧道稳定的前提是本机 `cloudflared` 进程持续运行；进程退出则公网中断。
- 凭据 JSON / token 仅存于本机用户目录，未复制进仓库或写入本报告。

### 6.5 Quick Tunnel 公网联调实测（真实外部响应，2026-11-27）

为在正式域名 NS 切换前先打通联调，额外启用了 Cloudflare **Quick Tunnel**（免登录、随机地址，进程重启即变，仅用于临时联调）：

- 公网地址：`https://rise-planes-rebound-merchandise.trycloudflare.com`
- 目标：`http://127.0.0.1:8081`（本机网关，已用最新源码重新构建）
- 链路：公网 → Cloudflare 边缘 → Quick Tunnel → 本机 8081（响应头含 `CF-Ray`，证明确经 Cloudflare）

> 联调前发现并修复了一个问题：本机运行的 jar 是 11/24 的旧构建（不含同意门禁与安全加固，日志出现 `Using generated security password`），导致 `/consent/policy` 被误拒。已 `mvn clean package` 重新构建最新源码后启动，行为恢复正确。

实测结果（全部为真实公网请求）：

| 场景 | 期望 | 实测 |
|------|------|------|
| 匿名公开：`/health` `/consent/policy` `/assessment/questions/emotion` `/chat/topics` `/risk/crisis/hotlines` `/content/meditations` | 200 | 全部 200 ✓ |
| 未登录访问隐私：`/chat/history/x` `/mood/history/x` `/consent` `/users/x` | 401 | 全部 401 ✓ |
| 管理端点无 token：`/actuator/health` `/api/migration/keys` `/h2-console` | 401 | 全部 401 ✓ |
| 注册 → 登录 | 拿 token | 成功，uid=`0a0bc1a5-...` ✓ |
| 未同意：`chat/message` `mood/checkin` `assessment/submit` `chat/history` | 403 + code 40301 | 全部返回 `code:40301`，`message` 以 `CONSENT_REQUIRED:` 开头，含 `scope`/`policyVersion`/`grantEndpoint`/`statusEndpoint` ✓ |
| 授予 `CHAT_MEMORY`/`MOOD`/`ASSESSMENT`（ttlDays=180） | 200 | 全部 200，`granted:true`，`expiresAt` 为 180 天后 ✓ |
| 授权后：`mood/checkin` `assessment/submit` `assessment/result` `chat/history` `consent` 状态 | 200 | 全部 200；测评返回 `result_id` 并可查；状态显示 4 个 scope 的生效情况 ✓ |
| 撤回 `MOOD` | 立即失效 | 撤回后再次 `mood/checkin` 立即返回 403 40301 ✓ |
| 审计日志 `/consent/audit` | 留痕 | 200，含 `GRANT`/`REVOKE`/`DENIED`、`clientIp`、`detail`、`policyVersion` ✓ |
| CORS 预检允许来源 `http://localhost:3000` | 200 + ACAO | 200，`ACAO: http://localhost:3000` ✓ |
| CORS 预检未允许来源 `https://evil.example.com` | 403 无 ACAO | 403，无 `ACAO` ✓ |

注意事项：
- Quick Tunnel 地址是**临时的**，`cloudflared` 进程重启后会变；不应用于生产或长期分享。
- 审计日志中 `clientIp` 当前为 `127.0.0.1`（cloudflared 本地回环转发）。如需记录真实公网客户端 IP，应在网关开启 `FORWARD_HEADERS_STRATEGY=native` 并让 cloudflared 透传 `X-Forwarded-For`；这是观测项，不影响安全判定。
- 正式稳定入口仍为 6.1 的命名隧道 `starisle.starisle.com`，待 6.2 的 NS 委托完成后切换；届时 Quick Tunnel 可关闭。

---

## 七、约束核对

- 未提交、未外泄任何密钥、`.env`、模型私有数据、督导个案库。
- 隐私数据默认拒绝：未同意一律 403 + 明确错误码，不返回空数据。
- 未擅自纳入公开范围的端点一律 `denyAll()` + nginx 404 双闸门。
- 公网清单仅含第一节列明的端点。

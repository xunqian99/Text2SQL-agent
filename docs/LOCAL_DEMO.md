# 本机演示与离线自检

在 Windows PowerShell 中使用 JDK 21、Maven 3.9 和已启动的 Docker Desktop。克隆后在仓库根目录执行后续命令。**完成前四步不需要模型密钥，也不会产生模型调用费用。** 首次拉取镜像和下载 Maven 依赖需要联网。

## 克隆仓库

已有本地副本可直接进入第 1 步。部分历史报告的目录较深，在 Windows 上可使用较短的父目录，并为本次克隆启用 Git 长路径支持。

```powershell
git clone -c core.longpaths=true https://github.com/xunqian99/Text2SQL-agent.git
if ($LASTEXITCODE -ne 0) { throw '请检查仓库连接和本地目录' }
Set-Location -LiteralPath Text2SQL-agent
```

## 1. 准备数据和隔离数据库

从 [Olist 数据说明](../data/raw/README.md) 下载并解压 **9 个 CSV**，确认它们直接位于 `data/raw/olist/`。首次演示建议使用隔离入口。已有初始化完成的数据库可跳过建库，直接按第 2 步设置实际端口。

```powershell
docker pull pgvector/pgvector:pg16
powershell -ExecutionPolicy Bypass -File scripts/prepare_clean_demo.ps1 -RunId my-clean-run -DatabasePort 15432 -OutputDir reports/my-clean-run
```

[初始化脚本](../scripts/prepare_clean_demo.ps1) 需要本地已有该镜像。它创建独立的容器和数据卷，绑定 `127.0.0.1:15432`，导入数据并检查权限。先确认命令成功，再查看 `reports/my-clean-run/database-summary.json`。预期有 37 张业务表，2018 年按下单时间统计的全部订单为 54,011 笔。

- 重用已成功初始化的环境时，运行中的容器无需重建。若已停止，执行 `docker start text2sql-clean-my-clean-run`。
- 另建环境需要新的 `-RunId`、未使用的输出目录和空闲端口。初始化失败时，脚本会保留已创建的资源供排查。

> **不要对已有库执行 `scripts/rebuild_db.ps1`。** 旧入口会先删除原表，再导入 CSV。即使随后导入失败，原表也可能已经丢失。仅在确认为全新的专用演示库时才考虑文末的 Compose 方案。

## 2. 配置应用连接

在同一个 PowerShell 窗口完成配置、离线自检和启动。`run_eval.ps1` 和 `start_local.ps1` 都会检查配置文件是否存在。下面的命令会保留已有文件。

```powershell
if (-not (Test-Path src/main/resources/application-local.yml)) {
    Copy-Item src/main/resources/application-local.example.yml src/main/resources/application-local.yml
}
$env:SPRING_DATASOURCE_URL = 'jdbc:postgresql://127.0.0.1:15432/olist'
$env:AGENT_PERSISTENCE_URL = $env:SPRING_DATASOURCE_URL
$env:AGENT_PERSISTENCE_ENABLED = 'false'
```

若使用已有库，将 `15432` 改为实际端口。新开窗口时需重新设置这些临时变量，否则默认连接 `localhost:5432/olist`。业务查询使用 `text2sql_ro`，持久化专用账号为 `text2sql_rw`。自定义密码分别通过 `AGENT_DB_PASSWORD` 和 `AGENT_DB_PERSISTENCE_PASSWORD` 提供。建库管理员仅用于初始化。

## 3. 离线验证参考答案

```powershell
powershell -ExecutionPolicy Bypass -File scripts/run_eval.ps1 -Split all -DryRun
```

脚本默认使用端口 `18080`，运行后退出。查看 `reports/eval-*-dryrun.json` 中本次报告。预期 **200/200**，表示参考 SQL 能在当前库中通过校验、执行与结果比对。这一步需要 PostgreSQL，跳过模型生成，面板显示的是 Gold 自检通过率，无法据此评估模型生成的 SQL 执行准确率。

## 4. 启动工作台并检查状态

```powershell
powershell -ExecutionPolicy Bypass -File scripts/start_local.ps1 -Mode demo
```

打开[本机工作台](http://127.0.0.1:8080/)，或另开一个 PowerShell 查看状态。

```powershell
$health = Invoke-RestMethod http://127.0.0.1:8080/api/health
$health | ConvertTo-Json -Depth 6
```

- 确认 `mode=demo`、`schemaAvailable=true`。无全局密钥时 `ready=false` 属于预期。若收到 HTTP 503 和 `SCHEMA_UNAVAILABLE`，先检查容器、端口、只读账号和数据导入。
- `ready=true` 仅说明已配置全局模型客户端且能读取表结构快照。健康检查不会请求模型，快照也可能来自缓存，因此 `providerVerified` 和 `databaseLiveVerified` 均为 `false`。
- 用 `-Port 18084` 可更换应用端口，访问地址也要同步更新。用 `-Preview` 只预览启动参数。结束时用 Ctrl+C 停止应用，按需执行 `docker stop text2sql-clean-my-clean-run`，数据卷会保留。

### 运行模式和预算

[启动脚本](../scripts/start_local.ps1) 先加载 `local`，再按 `-Mode` 加载对应配置。以健康响应中的 `activeProfiles`、`capabilities` 和 `limits.requestBudgetEnabled` 核对实际设置。

| 模式 | 主要用途 | 整次请求预算 |
|---|---|---|
| `demo` | 启用检索、关联规划、业务语义、示例、澄清、多轮、纠错和结果检查 | 关闭 |
| `baseline` | 提供完整表结构，关闭上述增强，保留 SQL 校验和只读执行 | 关闭 |
| `protected` | 加载 `demo` 后增加单用户认证、限流和持久化费用预留 | 开启，默认 15 秒、最多 2 次模型调用，重试至少预留 2 秒 |

预算关闭时，`limits.requestTimeoutMs` 中显示的 15000 不生效。开启时，多轮改写也占用调用次数。数据库单条查询另有默认 10 秒超时和 200 行返回上限。

应用仅监听本机。普通演示和基线没有应用认证或金额配额。受保护模式还需要独立的 `AGENT_ACCESS_TOKEN`，请按[口令与认证示例](archive/demo/ACCESS_CONTROL_20261117.md)访问页面和接口。默认每次调用预留 0.10 元，总额 1 元，[配置估价](archive/demo/COST_QUOTA_20261117.md)与实际账单可能不同。

## 5. 可选的真实问数与澄清

**真实问数和真实评测可能产生费用。** 在启动应用前配置环境变量 `AGENT_LLM_API_KEY`。启动脚本也会读取当前用户永久环境变量。已运行的应用需重启。请勿把密钥写入仓库、截图或命令行参数。

当前版本允许全天发起模型请求。单次请求的时间和调用次数仍受预算约束，启用费用配额后还会在发送前预留费用。历史实验中的分时限制仅适用于当时的版本。

在另一个窗口向 `demo` 发送一个口径明确的问题。

```powershell
$body = @{
    question = '按下单时间统计，2018 年所有状态的订单一共有多少笔？'
    sessionId = 'local-demo-check'
} | ConvertTo-Json
$result = Invoke-RestMethod -Method Post -Uri http://127.0.0.1:8080/api/ask `
    -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes($body))
$result | ConvertTo-Json -Depth 8
```

若返回 `SUCCESS`，将 `rows` 中的订单数与初始化记录中的 **54,011** 比较。该数字包含已取消和不可用的订单。如果查询只统计有效订单，结果会不同。`rowCount` 是结果集行数。没有模型密钥时，需生成 SQL 的请求会返回 HTTP 503 和 `NOT_CONFIGURED`。

要验证[连续澄清](archive/semantics/CLARIFICATION_REPLIES_20261119.md)，可用新的会话编号依次发送下列两个请求体。

| 顺序 | POST /api/ask 请求体 | 预期行为 |
|---|---|---|
| 1 | `{"question":"2018年每月销售额是多少？","sessionId":"sales-check"}` | HTTP 400，`NEEDS_CLARIFICATION`，询问是否含运费。此时尚未生成 SQL |
| 2 | `{"question":"不含运费","sessionId":"sales-check"}` | 保留年份和按月统计的要求，按商品金额继续查询，可能调用模型 |

第一步的 HTTP 400 会让 PowerShell 的 `Invoke-RestMethod` 报错。确认响应中的状态后，仍使用同一个 `sessionId` 发送第二步。

## 6. 评测命令的差异

两种入口默认都启用 15 秒、最多 2 次模型调用的请求预算，使用不同的功能配置。对比结果前先核对报告的 `meta`。

| 入口 | 不调用模型的自检 | 真实评测（可能收费） | 真实评测默认配置 |
|---|---|---|---|
| [PowerShell](../scripts/run_eval.ps1) | `-Split all -DryRun` | `powershell -ExecutionPolicy Bypass -File scripts/run_eval.ps1 -Split eval` | 关闭会话、查询缓存、纠错和结果检查 |
| [Bash](../scripts/run_eval.sh) | `DRY_RUN=true bash scripts/run_eval.sh all` | `bash scripts/run_eval.sh eval` | 沿用 `local`，公开模板开启会话、纠错和结果检查 |

Bash 需在自己的环境中设置数据库连接地址和真实评测所需的模型密钥。在 PowerShell 中，`scripts/start_local.ps1` 的 `-CallLogDir` 可以指定独立的调用日志目录。核算用量时检查全部调用，缺失用量应单独记录。

## 7. 复现记录与其他入口

- [新库初始化](https://github.com/xunqian99/Text2SQL-agent/blob/f3f9b2d5aa4ce3cf2a1fc53dc9509e9952058156/docs/CLEAN_DEMO_ACCEPTANCE_20261116.md)与[空 Maven 缓存构建](https://github.com/xunqian99/Text2SQL-agent/blob/f3f9b2d5aa4ce3cf2a1fc53dc9509e9952058156/docs/COLD_BUILD_ACCEPTANCE_20261117.md)均在同一台主机完成。后者记录了 532 个依赖文件、710 项测试和 8 项启动检查。
- [首轮 HTTP 协议](https://github.com/xunqian99/Text2SQL-agent/blob/f3f9b2d5aa4ce3cf2a1fc53dc9509e9952058156/docs/DEMO_HTTP_PROTOCOL_20261116.md)和[后续 20 条真实请求结果](https://github.com/xunqian99/Text2SQL-agent/blob/f3f9b2d5aa4ce3cf2a1fc53dc9509e9952058156/docs/DEMO_HTTP_RESULTS_20261117.md)分别记录当时的配置与验收范围。延迟目标见[阶段调整](archive/experiments/STAGE3_DEFERRAL_20261116.md)。

### 旧版 Compose 入口，仅限全新演示库

已有隔离库的读者跳过本节。旧版 [Compose 配置](../docker/docker-compose.yml) 将数据库 5432 端口映射到所有网卡。若无法限制本机以外的访问，请使用第 1 步的隔离入口。不要用旧的 `scripts/deploy.sh` 做本机演示。

确认已准备 CSV，且容器 `text2sql-postgres` 和卷 `text2sql-pgdata` 均为全新资源。**重建脚本会删除原表。需要保留数据时，不要执行以下命令。**

```powershell
docker compose -f docker/docker-compose.yml up -d --wait
if ($LASTEXITCODE -ne 0) { throw 'PostgreSQL 尚未就绪' }
powershell -ExecutionPolicy Bypass -File scripts/rebuild_db.ps1
```

初始化成功后按第 2 步连接端口 `5432`。只需检查现有环境时，优先查看健康状态和离线自检报告。

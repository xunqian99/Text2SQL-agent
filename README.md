# Text2SQL Agent

[![CI](https://github.com/xunqian99/Text2SQL-agent/actions/workflows/ci.yml/badge.svg)](https://github.com/xunqian99/Text2SQL-agent/actions/workflows/ci.yml)
![Java 21](https://img.shields.io/badge/Java-21-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.5.16-6DB33F)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-4169E1)
[![MIT](https://img.shields.io/badge/License-MIT-green)](LICENSE)

用中文查询 Olist 电商数据。系统在生成 SQL 前确认业务口径，由 PostgreSQL 以只读方式执行查询。运营人员可以沿用上一次的条件继续提问，开发者可以查看选表依据、实际 SQL、分段耗时和模型用量。

[快速开始](#快速开始) · [查询流程](#一次查询是怎样完成的) · [评测结果](#如何判断答案是否正确) · [技术指南](docs/guide.md) · [文档导航](docs/README.md)

## 从一句销售额提问开始

> **运营**　2018 年每月销售额是多少？
>
> **系统**　「销售额」有两种常见口径，含运费的 GMV，还是不含运费的商品金额？请确认一种。
>
> **运营**　不含运费

系统保留年份和按月汇总的要求，把同一个月的订单明细按商品价格求和。假设一笔订单有两件商品，价格分别是 60 和 40，运费合计 8。按这个口径，该月增加 **100**。如果选择含运费，且订单状态符合有效订单定义，[GMV](src/main/resources/schema/metrics.yml) 则增加 **108**。

工作台根据查询结果给出下一步建议。你也可以直接输入追问。

![工作台的继续分析区，提供按时间拆分、按地区拆分、查看排名和查看明细四个选项](docs/assets/follow-up-options.png)

## 快速开始

使用 Windows PowerShell、JDK 21、Maven 3.9 和 Docker Desktop。示例库包含 Olist 的 9 张原始表和 28 张扩展表。准备数据库、运行参考 SQL 自检和启动服务均无需模型密钥。

### 1. 准备数据库

Windows 下建议启用 Git 长路径支持。已有仓库可直接进入项目根目录。

```powershell
git clone -c core.longpaths=true https://github.com/xunqian99/Text2SQL-agent.git
if ($LASTEXITCODE -ne 0) { throw '请检查仓库连接和本地目录' }
Set-Location -LiteralPath Text2SQL-agent
```

按 [Olist 数据清单](data/raw/README.md) 将 9 个 CSV 放入 `data/raw/olist/`。首次运行用 [初始化脚本](scripts/prepare_clean_demo.ps1) 创建独立容器和数据卷。已有完整数据库可跳过初始化。

```powershell
docker pull pgvector/pgvector:pg16
powershell -ExecutionPolicy Bypass -File scripts/prepare_clean_demo.ps1 -RunId my-clean-run -DatabasePort 15432 -OutputDir reports/my-clean-run
if ($LASTEXITCODE -ne 0) { throw '请先检查初始化日志' }
```

> **不要对已有数据库执行 `scripts/rebuild_db.ps1`。** 它会先删除原表。再次使用上面创建的容器时，如果容器已停止，运行 `docker start text2sql-clean-my-clean-run` 即可。

### 2. 自检并启动

在同一 PowerShell 窗口执行。使用已有数据库时将 `15432` 换成实际端口。

```powershell
if (-not (Test-Path src/main/resources/application-local.yml)) {
    Copy-Item src/main/resources/application-local.example.yml src/main/resources/application-local.yml
}
$env:SPRING_DATASOURCE_URL = 'jdbc:postgresql://127.0.0.1:15432/olist'
$env:AGENT_PERSISTENCE_URL = $env:SPRING_DATASOURCE_URL
$env:AGENT_PERSISTENCE_ENABLED = 'false'

powershell -ExecutionPolicy Bypass -File scripts/run_eval.ps1 -Split all -DryRun
if ($LASTEXITCODE -ne 0) { throw '请检查数据库连接和自检报告' }
powershell -ExecutionPolicy Bypass -File scripts/start_local.ps1 -Mode demo
```

打开 [问数工作台](http://127.0.0.1:8080/) 或 [健康检查](http://127.0.0.1:8080/api/health)。检查 `mode=demo` 和 `schemaAvailable=true`。没有全局密钥时，`ready=false` 属于预期。`-DryRun` 在本机数据库执行 200 条参考 SQL，跳过模型生成。

**真实问数可能产生费用。** 在启动前通过环境变量 `AGENT_LLM_API_KEY` 提供密钥。服务已运行时，先停止再重启。首次可问“按下单时间统计，2018 年所有状态的订单一共有多少笔？”。使用原始 Olist 快照时，预期结果为 **54,011 笔**。检查返回的 `rows`，聚合查询的 `rowCount` 通常为 1。

## 一次查询是怎样完成的

```mermaid
flowchart LR
    A[中文问题] --> B{口径明确吗}
    B -->|否| C[同一会话补充条件]
    C --> B
    B -->|是| D[选表与规划关联]
    D --> E[注入指标并生成 SQL]
    E --> F[语法树校验与执行计划检查]
    F -->|通过| G[只读查询]
    G --> H[结果检查与展示]
```

`POST /api/business/ask` 向工作台返回业务结果。`POST /api/ask` 还会返回 SQL 和诊断字段。两个入口共用 [Java 编排器](src/main/java/com/text2sql/agent/orchestrator/Text2SqlOrchestrator.java)。用同一个 `sessionId` 向后者依次发送以下请求，可以验证开头的例子。

| 请求体 | 预期行为 |
|---|---|
| `{"sessionId":"sales-check","question":"2018年每月销售额是多少？"}` | 新会话返回 HTTP 400 和 `NEEDS_CLARIFICATION`，先询问运费口径，尚未生成 SQL。 |
| `{"sessionId":"sales-check","question":"不含运费"}` | 合并原问题和补充条件，继续生成查询。成功时用 `rewrittenQuestion` 核对年份和粒度，用 `sql` 核对月份字段和商品金额求和表达式，例如 `SUM(oi.price)`。 |

[选表](src/main/java/com/text2sql/agent/retrieval/HybridSchemaProvider.java)后，[关联规划器](src/main/java/com/text2sql/agent/retrieval/JoinPathPlanner.java)给出连接建议。按月统计需要 `orders` 的下单时间和 `order_items` 的商品价格。若再按品类拆分，还要关联 `products`。Spring AI 将问题、表结构和指标定义交给模型生成 SQL。

### 如何定位问题

| 现象 | 核对方式 |
|---|---|
| 缺少订单明细表 | 比较 `retrievedTables` 和 `provenance`。通过 `directHits` 和 `expandedTables` 区分直接命中与扩展，再查 `metricDependencies` 和 `safetyBridges` 是否补入依赖表或桥接表。[选表依据与截断边界](docs/guide.md#选表时怎样保留证据) |
| 销售额成倍放大 | 检查关联后每件商品出现几次。如果同一订单有两条支付记录，按订单号直接关联明细表和支付表会把 100 算成 200。[关联路径](docs/guide.md#连通性修复与关联路径规划) |
| 年度总额正确，月度趋势异常 | 核对分组使用的是下单时间还是送达时间。按月与参考结果逐项比较。[业务口径](docs/guide.md#业务口径速查) |
| 查询慢或费用偏高 | 对照 `timings`、`llm` 和逐次调用记录，计入改写与未采用的重试。[调用与费用](docs/guide.md#执行重试与费用) |

[SQL 校验器](src/main/java/com/text2sql/agent/validation/SqlValidator.java) 使用 JSqlParser 检查语法树，执行前通过 `EXPLAIN` 估算工作量。业务查询使用只读账号 `text2sql_ro`，单条 SQL 默认限时 10 秒，最多返回 200 行。校验通过后仍需核对业务结果。

## 如何判断答案是否正确

**当前源码使用 [p22](src/main/java/com/text2sql/agent/generation/PromptTemplate.java)，尚无同条件的三轮成绩。** 下表来自 2026 年 11 月 19 日的 p21 历史回归。`deepseek-flash` 在 [V3 固定题集](data/benchmarks/olist-v3-candidate/) 上回答同一组 100 道题，每题共回答 3 次。每次请求只计一次，按生成 SQL 与参考 SQL 的[规范化结果集](src/main/java/com/text2sql/agent/execution/ResultNormalizer.java)判定。

| 指标 | p21 三轮合计 | 含义 |
|---|---:|---|
| **SQL 执行准确率** | **256/300（85.33%）** | 全部可评分请求中结果正确的比例 |
| 回答覆盖率 | 268/300（89.33%） | 返回查询结果的比例 |
| 已回答问题正确率 | 256/268（95.52%） | 仅在返回结果的请求中计算 |
| 请求耗时 P50 / P95 | 2.626 秒 / 15.005 秒 | 合并 300 次服务端耗时后取第 150 和第 285 个值 |
| 已知用量与估算费用 | 1,238,988 Token / ¥0.70497272 | 294 次模型调用中有 21 次缺少用量，费用为下界 |

**44 次失分**分为 23 次超时、12 次结果不符、9 次请求澄清。单轮评测没有用户补答，澄清也计入分母。该版本未达到 [V3 协议](docs/STAGE2_V3_EVALUATION_PROTOCOL_20261119.md)要求的 89%。三轮 P95 分别为 15.008、15.000 和 15.006 秒，均值高于 8 秒的目标上限。

[查看 300 条逐题记录](docs/testing/p21-v3-results.csv) · [逐轮结果与复算方法](docs/EVALUATION.md) · [历史实验索引](reports/README.md)

## 运行范围与开发

系统面向本机单用户的 PostgreSQL 电商分析。`demo` 模式默认未启用入口认证和整次请求预算，请勿直接暴露到公网。`protected` 模式增加认证、限流和费用配额，默认每次请求最多 15 秒、2 次模型调用。详见[本机演示](docs/LOCAL_DEMO.md)和[安全策略](SECURITY.md)。

- **实现**　[Spring AI 与项目依赖](pom.xml) · [接口定义](src/main/java/com/text2sql/agent/api/AskController.java) · [架构与取舍](docs/guide.md)
- **验证**　在仓库根目录运行 `mvn test`。部分集成测试依赖本地数据库，请同时检查通过数和跳过数。[测试代码](src/test/java/com/text2sql/agent) · [持续集成](.github/workflows/ci.yml)
- **协作**　[项目路线图](docs/ROADMAP.md) · [改进计划](docs/IMPROVEMENT_PLAN.md) · [贡献指南](CONTRIBUTING.md) · [MIT 许可](LICENSE)

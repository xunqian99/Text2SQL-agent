# Text2SQL Agent

[![CI](https://github.com/xunqian99/Text2SQL-agent/actions/workflows/ci.yml/badge.svg)](https://github.com/xunqian99/Text2SQL-agent/actions/workflows/ci.yml)
![Java 21](https://img.shields.io/badge/Java-21-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.5.16-6DB33F)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-4169E1)
[![MIT](https://img.shields.io/badge/License-MIT-green)](LICENSE)

运营人员看到销售额变化，常常还想知道哪个品类、哪个月份贡献最大。固定报表未必有这个切分维度，临时查数又需要把订单、明细和商品表关联起来。

Text2SQL Agent 让运营人员用中文提问和追问。系统先确认容易混淆的统计口径，再把问题转成只读 SQL，交给 PostgreSQL 计算。

[快速开始](#快速开始) · [查询流程](#一次查询是怎样完成的) · [评测结果](#如何判断答案是否正确) · [技术指南](docs/guide.md) · [文档导航](docs/README.md)

## 从一句销售额提问开始

> **运营**　2018 年每月销售额是多少？
>
> **系统**　「销售额」有两种常见口径，含运费的 GMV，还是不含运费的商品金额？请确认一种。
>
> **运营**　不含运费

在同一会话中，系统保留 2018 年和按月汇总的要求，按商品金额继续查询。若选含运费，项目的 [GMV 定义](src/main/resources/schema/metrics.yml)要求排除已取消和不可用的订单，再按明细汇总商品价格与运费。

工作台会根据当前结果推荐下一步可以问的问题。例如，已经按品类汇总后，可以继续看时间分布或地区差异。

![工作台根据当前结果给出的按时间拆分、按地区拆分、查看排名和查看明细等追问](docs/assets/follow-up-options.png)

## 快速开始

首次运行推荐使用 Windows PowerShell、JDK 21、Maven 3.9 和 Docker Desktop。示例数据库包含 Olist 的 9 张原始表和 28 张扩展表。数据准备、参考 SQL 自检和启动工作台这三步无需模型密钥。

> **已有数据的库请勿执行 `scripts/rebuild_db.ps1`。** 该脚本会先删除表再导入数据。首次演示请使用独立容器和新数据卷。

1. [克隆仓库](docs/LOCAL_DEMO.md#克隆仓库)后，按 [Olist 数据清单](data/raw/README.md) 下载 9 个 CSV，放到 `data/raw/olist/`。已有可用数据库可跳过初始化。
2. 按 [本机演示第 1–2 步](docs/LOCAL_DEMO.md#1-准备数据和隔离数据库) 准备独立容器、复制配置模板并设置连接地址。隔离库使用 `127.0.0.1:15432`。
3. 在同一个 PowerShell 窗口执行以下命令，先检查参考 SQL，再启动工作台。

```powershell
powershell -ExecutionPolicy Bypass -File scripts/run_eval.ps1 -Split all -DryRun
if ($LASTEXITCODE -ne 0) { throw '请先检查数据库连接和自检报告' }
powershell -ExecutionPolicy Bypass -File scripts/start_local.ps1 -Mode demo
```

打开 [本机工作台](http://127.0.0.1:8080/) 或 [健康检查](http://127.0.0.1:8080/api/health)。未配置全局模型密钥时，`ready=false` 属于预期。离线自检仍会访问本机数据库，检查的是参考 SQL 和评分流程。

**可选的真实问数会调用模型，可能产生费用。** 通过环境变量 `AGENT_LLM_API_KEY` 配置后重启服务。首次可问“按下单时间统计，2018 年所有状态的订单一共有多少笔？”，对照[初始化脚本](scripts/prepare_clean_demo.ps1)中的 54,011 笔。参见[请求示例与两轮澄清](docs/LOCAL_DEMO.md#5-可选的真实问数与澄清)。

## 一次查询是怎样完成的

```mermaid
flowchart LR
    A[中文提问] --> B{口径明确吗}
    B -->|需要补充| C[同会话确认]
    C --> B
    B -->|是| D[检索表与指标定义]
    D --> E[模型生成 SQL]
    E --> F[语句校验与工作量估算]
    F -->|通过| G[只读执行]
    G --> H[核对与展示结果]
```

在 `demo` 模式下，Spring Boot 接收提问，系统检索候选表和关联关系，再通过 Spring AI 调用模型。按品类统计销售额时，订单表提供时间和状态，商品表提供品类，订单明细提供价格和运费。

**如何核对金额？** 假设一笔订单中，图书的商品金额是 60，家居用品是 40。按不含运费的口径，两个品类应分别计入 60 和 40。如果把整单金额 100 分别计入两个品类，SQL 仍可能执行成功，合计却会翻倍。

| 设计问题 | 项目中的处理方式 |
|---|---|
| 如何处理歧义？ | [澄清规则](src/main/resources/schema/ambiguities.yml)识别缺失条件。需要澄清时接口返回 HTTP 400 和 `NEEDS_CLARIFICATION`，下一轮使用相同的 `sessionId`。 |
| 如何控制查询范围？ | JSqlParser 检查 SQL 结构，执行前估算工作量。业务查询使用只读账号，默认单条查询超时 10 秒，最多返回 200 行。 |
| 如何区分结果与执行信息？ | 工作台调用 `POST /api/business/ask` 展示业务结果。开发调试可用 `POST /api/ask` 核对 SQL、分阶段耗时和调用信息。[接口定义](src/main/java/com/text2sql/agent/api/AskController.java) |
| 怎样定位错误？ | 从检索到的表、关联条件、指标定义和实际结果逐层核对。[技术指南](docs/guide.md) · [失败归因示例](docs/testing/FAILURE_ATTRIBUTION.md) |

## 如何判断答案是否正确

在 [V3 评测集的 p21 三轮回归](docs/EVALUATION.md#p21-三轮回归)中，系统对同一组 100 道题各作答三次。300 次请求中有 268 次返回查询结果，其中 256 次与参考 SQL 的结果一致。其余 32 次请求中，23 次超时，9 次需要澄清。

| 指标 | 计算方法 | p21 历史结果 |
|---|---|---:|
| **SQL 执行准确率**（Execution Accuracy） | 执行成功且结果与参考答案一致的作答数 ÷ 全部可评分作答数 | **256/300（85.33%）** |
| **已回答问题正确率** | 结果与参考答案一致的作答数 ÷ 返回查询结果的作答数 | **256/268（95.52%）** |
| 回答覆盖率 | 返回查询结果的作答数 ÷ 全部可评分作答数 | 268/300（89.33%） |

这批报告用 `SUCCESS` 标记返回结果的作答，回答覆盖率与 SQL 有效率相同。SQL 执行准确率包含超时和澄清造成的失分，未达到该阶段 89% 的目标。

<details>
<summary>查看原评测集上 p15 和 p18 的三轮结果与来源</summary>

| 历史版本 | 三轮答对数（每轮 100 题） | SQL 执行准确率 | SQL 有效率 |
|---|---|---:|---:|
| [p15 · 2026-11-17](docs/archive/evaluation/STAGE2_REGRESSION_RESULTS_20261117.md) | 84 / 84 / 88 | 256/300 · 85.33% | 279/300 · 93.00% |
| [p18 · 2026-11-18](docs/archive/evaluation/STAGE2_DIMENSION_DISPLAY_RESULTS_20261118.md) | 81 / 76 / 77 | 234/300 · 78.00% | 268/300 · 89.33% |

这两个版本使用[原题库](data/eval)中的 100 道评测题。V3 修改过题意和参考 SQL，跨题集的差值不能直接归因于模型或提示词。

</details>

源码中的[提示词版本](src/main/java/com/text2sql/agent/generation/PromptTemplate.java)已到 p22，尚无对应这个代码快照的同条件三轮成绩。可[离线复算 p15 和 p18 的历史报告](docs/EVALUATION.md#读取仓库里的历史结果)，也可查看[评测方法](docs/EVALUATION.md)和[原始报告索引](reports/README.md)。

开发者可以在项目根目录运行 `mvn test`。具体测试范围取决于本机环境，查看 Maven 输出中的执行数与跳过数。[持续集成配置](.github/workflows/ci.yml)

## 项目范围与文档

本项目面向本机、单用户的 PostgreSQL 电商数据分析。问数链路只读取业务数据。普通演示默认没有入口认证，不能直接暴露到公网。运行模式、查询超时和模型调用预算见[演示说明](docs/LOCAL_DEMO.md#运行模式和预算)。

| 想了解什么 | 从哪里开始 |
|---|---|
| 需求与业务规则 | [销售分析需求](docs/workbench/SALES_ANALYSIS_WORKBENCH_PRD.md) · [指标定义](src/main/resources/schema/metrics.yml) |
| 实现和取舍 | [架构与数据流](docs/guide.md) · [源码](src/main/java/com/text2sql/agent) · [测试](src/test/java/com/text2sql/agent) |
| 计划与验证 | [项目路线图](docs/ROADMAP.md) · [改进计划](docs/IMPROVEMENT_PLAN.md) · [评测报告](reports/README.md) |
| 参与项目 | [协作约定](CONTRIBUTING.md) · [安全策略](SECURITY.md) · [MIT 许可](LICENSE) |

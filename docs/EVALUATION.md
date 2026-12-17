# 评测方法与历史结果

代码快照 `61d23621` 使用 [`p22-c1-consolidated-v22`](../src/main/java/com/text2sql/agent/generation/PromptTemplate.java)。**该快照尚无同条件三轮评测的 SQL 执行准确率。** 以下按题集分别列出 p21 和早期版本的结果。p22 的提示词改动见 [C1 设计记录](archive/replan/REPLAN_STAGE_C1_20261119.md)。

[p21 三轮回归](#p21-三轮回归) · [原题库回归](#历史正式回归) · [评分规则](#5-指标到底在测什么) · [离线核对](#9-powershell--idea-terminal-复现) · [评测面板](#新克隆能看到哪些报告) · [报告索引](../reports/README.md)

## p21 三轮回归

2026 年 11 月 19 日，候选 `p21-period-ranking-v21` 在 [V3 协议](STAGE2_V3_EVALUATION_PROTOCOL_20261119.md)规定的同一组 100 道正式评测题上运行三轮。模型为 `deepseek-flash`。每题每轮只计一次最终判定，重试不增加作答数。

| 轮次 | 可评分作答 | 返回结果 | 答对 | 结果不符 | 超时 | 需要澄清 |
|---|---:|---:|---:|---:|---:|---:|
| C1 | 100 | 89 | 86 | 3 | 8 | 3 |
| C2 | 100 | 91 | 86 | 5 | 6 | 3 |
| C3 | 100 | 88 | 84 | 4 | 9 | 3 |
| 合计 | 300 | 268 | 256 | 12 | 23 | 9 |

- **SQL 执行准确率**为 256 ÷ 300 = **85.33%**。44 次失分包括 12 次结果不符、23 次超时和 9 次需要澄清。
- **已回答问题正确率**为 256 ÷ 268 = **95.52%**。只看返回查询结果的作答，其中 12 次与参考答案不一致。
- **回答覆盖率**为 268 ÷ 300 = **89.33%**。本批以 `status == SUCCESS` 判断是否返回结果，与 SQL 有效率采用相同计数。

复核时先汇总三轮的次数，再相除。按未舍入的比例，回答覆盖率 × 已回答问题正确率 = SQL 执行准确率。仅看已回答问题正确率会漏掉没有返回查询结果的 32 次请求。V3 协议要求三轮 SQL 执行准确率均值至少为 89%，本批未通过。

### 复算 p21 指标

[逐题 CSV](testing/p21-v3-results.csv) 从 C1、C2、C3 的 `itemEvidence` 提取。每个 `round` 和 `item_id` 组合对应一次作答。文件保留评分、计时和用量，省略问题正文、查询结果及模型输出。表内数据可用于复核汇总数字。独立重判每条 SQL 仍需要原始报告和相同的数据库快照。

| 轮次 | P95 | 模型调用 | 用量缺失 | 已知 Token | 已知用量估价 |
|---|---:|---:|---:|---:|---:|
| C1 | 15.008 秒 | 98 | 7 | 410,642 | ¥0.27560324 |
| C2 | 15.000 秒 | 98 | 6 | 421,615 | ¥0.22410796 |
| C3 | 15.006 秒 | 98 | 8 | 406,731 | ¥0.20526152 |

在仓库根目录运行以下 PowerShell 命令，无需启动应用或调用模型。

```powershell
$rows = Import-Csv docs/testing/p21-v3-results.csv
$times = @($rows | ForEach-Object { [int]$_.wall_ms } | Sort-Object)
$answers = @($rows | Where-Object status -eq 'SUCCESS').Count
$correct = @($rows | Where-Object correct -eq '1').Count
$cost = [decimal]0
foreach ($row in $rows) { $cost += [decimal]::Parse($row.known_cost_cny, [cultureinfo]::InvariantCulture) }
[pscustomobject]@{
    Requests = $rows.Count
    Correct = $correct
    Answered = $answers
    ExecutionAccuracyPct = [math]::Round(100 * $correct / $rows.Count, 2)
    AnswerCoveragePct = [math]::Round(100 * $answers / $rows.Count, 2)
    AnsweredAccuracyPct = [math]::Round(100 * $correct / $answers, 2)
    P50ms = $times[[math]::Ceiling(0.50 * $rows.Count) - 1]
    P95ms = $times[[math]::Ceiling(0.95 * $rows.Count) - 1]
    ModelCalls = ($rows | Measure-Object model_calls -Sum).Sum
    MissingUsage = ($rows | Measure-Object unknown_usage_calls -Sum).Sum
    KnownTokens = ($rows | Measure-Object known_input_tokens,known_output_tokens -Sum | Measure-Object Sum -Sum).Sum
    KnownCostCny = $cost
}
```

按服务端耗时 `wallLatencyMs` 升序排列，合并 300 次请求的 P50 为 2.626 秒，P95 为 15.005 秒。按[阶段目标](IMPROVEMENT_PLAN.md)比较时，用三轮 P95 的算术平均值，约 15.005 秒，超过 8 秒。两种算法在本批舍入后恰好相同。

294 次模型调用中，273 次回报用量，含未采用的重试。已知用量共 1,238,988 Token，按当时单价估算为 ¥0.70497272。其余 21 次的用量未知，不能按免费处理，完整费用是否达标仍无法判定。

下方 p15、p18 使用原评测集，附有原始文件。p15 与 p21 恰好都答对 256 次，p15 返回了 279 次结果，已回答问题正确率为 256/279（91.76%）。

## 历史正式回归

原题库共 200 题，开发集和评估集各 100 题。每个候选用 `deepseek-flash` 对**同一组 100 道评估题重复三轮**。每轮每题记一次最终判定，因此每个版本有 300 次作答。模型重试不增加分母，超时和请求澄清在这套单轮问答评分中都记为未答对。

| 候选及运行提交 | 三轮各答对几题 | SQL 执行准确率 | SQL 有效率 | 逐轮原始报告 |
|---|---|---|---|---|
| [p15，11 月 17 日](archive/evaluation/STAGE2_REGRESSION_RESULTS_20261117.md) · `dc663523` | 84、84、88 | 256/300（85.33%） | 279/300（93.00%） | [1](../reports/stage2-p15-regression-20261117/r1/eval-20261117-234816.json) · [2](../reports/stage2-p15-regression-20261117/r2/eval-20261117-235412.json) · [3](../reports/stage2-p15-regression-20261117/r3/eval-20261117-235952.json) |
| [p18，11 月 18 日](archive/evaluation/STAGE2_DIMENSION_DISPLAY_RESULTS_20261118.md) · `acd2819f` | 81、76、77 | 234/300（78.00%） | 268/300（89.33%） | [1](../reports/stage2-dimension-display-regression-20261118/r1/eval-20261118-223447.json) · [2](../reports/stage2-dimension-display-regression-20261118/r2/eval-20261118-224116.json) · [3](../reports/stage2-dimension-display-regression-20261118/r3/eval-20261118-224744.json) |

以 p15 为例，279 次查询执行成功，其中 23 次返回的数据与参考结果不同。剩下的 21 次里，15 次超时，6 次要求澄清。该版本的 SQL 执行准确率为 `(279 − 23) / 300 = 85.33%`。p18 的 66 次失分包括 34 次结果不匹配、26 次超时和 6 次澄清。仅凭两版总分之差无法判断某条提示词的效果。

| 候选 | 应用侧模型调用 | 已知 Token | 用量未知的调用 | 按已知用量和当时配置估算的费用下界 |
|---|---:|---:|---:|---:|
| p15 | 295 | 938,617 | 15 | ¥0.59132004 |
| p18 | 297 | 953,880 | 26 | ¥0.52808438 |

费用下界来自两份正式报告的逐调用核算，实际费用以账单为准。面板对各轮已舍入的金额求和，末位有差异，详见[面板的聚合口径](#新克隆能看到哪些报告)。评测脚本的 15 秒设置是请求预算。普通本地问数默认关闭该预算，详见[启动脚本](../scripts/start_local.ps1)和[评测脚本](../scripts/run_eval.ps1)。

### 题目和参考答案的复核

[原评估集的逐题复核](https://github.com/xunqian99/Text2SQL-agent/blob/ff0f7c7aa658dab6acd0dc870f50726297aa06ce/docs/INDEPENDENT_CONTRACT_REVIEW_20261119.md)将 100 道题分为五类。其中 60 题保留原判，7 题有参考答案缺陷，13 题与业务规则冲突，10 题有歧义，另有 10 题因当时数据恰好得出相同结果。这次复核由独立的 AI 审查者完成，使用的仍是已有题目。

[V3 参考修订](archive/evaluation/REVIEWED_REFERENCE_V3_20261119.md)保留原题号，其中 42 题明确了题意，45 题修改了参考 SQL。两类调整可能重叠。修订没有重算历史成绩。比较新旧答案前，应先查清[业务统计口径](guide.md#业务口径速查)。

## 新克隆能看到哪些报告

从仓库根目录启动应用并使用[默认面板配置](../src/main/resources/application.yml)时，**新克隆通常能读到两组历史正式报告**。历史验收时的第三组数据来自验收机上的一份本地自检文件。

| 配置条目 | 来源 | 新克隆的预期表现 |
|---|---|---|
| p15 | [11 月 17 日三轮](../reports/stage2-p15-regression-20261117/) | 256/300，85.33% |
| p18 | [11 月 18 日三轮](../reports/stage2-dimension-display-regression-20261118/) | 234/300，78.00% |
| P0 Gold 自检 | `target/p0-gold/eval-20261121-180612-dryrun.json` | 本地文件未入库。缺少它时面板显示读取提示，跳过该条目。 |

`target/` 是[忽略目录](../.gitignore)，清理构建产物也可能移除这份文件。如需展示自己的自检，可以按[自检步骤](EVALUATION.md#9-powershell--idea-terminal-复现)运行 `-DryRun`，将实际输出文件登记到 `agent.eval.dashboard.reports`，使用独立的条目名和标签，再重启应用。保留原有两组历史路径。新生成的自检有自己的时间、版本和指纹。

打开 `GET /api/evaluation/reports` 后，先检查 `warnings`。同一组中有部分文件丢失时，[读取器](../src/main/java/com/text2sql/agent/evaluation/EvaluationReportReader.java)会用其余文件计算结果。复核历史三轮数据时，确认每组的 `sourceFiles` 有三份文件且 `sampleCount` 为 300。

面板分别平均各轮 `overall.p50LatencyMs` 与 `overall.p95LatencyMs`，然后四舍五入到毫秒。例如，p18 的报告内 P95 为 15,003、15,005、15,005 毫秒，面板显示 15,004 毫秒。[正式报告](archive/evaluation/STAGE2_DIMENSION_DISPLAY_RESULTS_20261118.md)采用逐次请求墙钟时间，平均 P95 为 15.005 秒。两种计时起止点不同，合并 300 条单次耗时再计算分位数也会得到另一种统计值。

面板费用取每轮 `overall.totalCostYuan` 的和。以 p15 为例，三份报告分别保留六位小数，相加得到 `0.229983 + 0.173290 + 0.188048 = 0.591321` 元。[逐次调用核算](archive/evaluation/STAGE2_REGRESSION_RESULTS_20261117.md)得到 ¥0.59132004，差异来自舍入。两种估价都只覆盖已知用量，实际费用以账单为准。

## 其他评测能回答什么

| 问题 | 证据与适用范围 |
|---|---|
| 加入自纠错有帮助吗？ | [四配置对照](archive/experiments/ABLATION_RESULTS_20261116.md)每组各测 100 题三轮。基线 92.00%，仅纠错组 94.00%，后者实际重试 0 次。完整检查组 90.33%，两次重试都由执行前校验触发且最终答对。评分差异不能单独归因于纠错。参见[实验协议](archive/experiments/ABLATION_PROTOCOL_20261116.md)。 |
| 换一套题的表现如何？ | [冻结候选集](archive/evaluation/HOLDOUT_RESULTS_20261116.md)与原开发集分别答对 87/100、66/100，各跑一轮。[内部复核](archive/evaluation/HOLDOUT_INTERNAL_REVIEW_20261116.md)发现一项参考答案缺陷。保留原分数，尚无独立盲测结论。 |
| 如何比较时间和质量？ | [请求预算对照](archive/experiments/REQUEST_BUDGET_RESULTS_20261116.md)关闭与开启组的三轮均值为 91.33%、91.00%。[生成模式对照](archive/experiments/GENERATION_MODE_MATRIX_RESULTS_20261116.md)中默认设置和 `none` 分别为 91.00%、87.33%，各轮 P95 均值为 11.799 秒、1.474 秒。两项实验各有自己的代码与配置。 |
| 开发集筛选能当正式结果吗？ | [输出长度](https://github.com/xunqian99/Text2SQL-agent/blob/ff0f7c7aa658dab6acd0dc870f50726297aa06ce/docs/OUTPUT_BUDGET_RESULTS_20261116.md)、[思考强度](https://github.com/xunqian99/Text2SQL-agent/blob/ff0f7c7aa658dab6acd0dc870f50726297aa06ce/docs/LOW_REASONING_RESULTS_20261116.md)、[显式指令](https://github.com/xunqian99/Text2SQL-agent/blob/ff0f7c7aa658dab6acd0dc870f50726297aa06ce/docs/PROMPT_DIRECTIVE_RESULTS_20261116.md)、[示例过滤](https://github.com/xunqian99/Text2SQL-agent/blob/ff0f7c7aa658dab6acd0dc870f50726297aa06ce/docs/AVAILABLE_EXAMPLES_RESULTS_20261116.md)和 [p19 请求范围](archive/experiments/REQUEST_SCOPE_RESULTS_20261118.md)记录开发集上的候选比较。分数只用于各自的筛选。 |
| 规则修复验证了什么？ | [会员订单占比](archive/semantics/MEMBER_PENETRATION_FIX_20261116.md)用 12 个场景共 24 项检查验证业务计算。[SQL 提取](https://github.com/xunqian99/Text2SQL-agent/blob/ff0f7c7aa658dab6acd0dc870f50726297aa06ce/docs/SQL_EXTRACTION_20261116.md)、[结果检查](https://github.com/xunqian99/Text2SQL-agent/blob/ff0f7c7aa658dab6acd0dc870f50726297aa06ce/docs/RESULT_CHECKER_20261116.md)、[提示词一致性](https://github.com/xunqian99/Text2SQL-agent/blob/ff0f7c7aa658dab6acd0dc870f50726297aa06ce/docs/PROMPT_DETERMINISM_20261116.md)和[中断计时](archive/experiments/BUDGET_TIMINGS_FIX_20261116.md)检查特定环节，未据此更新 SQL 执行准确率。 |

### 2026-11-15 Benchmark v2 冻结快照

历史自检记录为 200/200。原文件 `eval-20261115-233931-dryrun.json` 未随本仓库分发，以下仅保留当时登记的标识。可直接查阅的另一份自检见 [p15 运行前的 Gold 报告](../reports/stage2-p15-regression-20261117/gold/eval-20261117-234219-dryrun.json)。

| 标识 | 2026-11-15 的历史记录 |
|---|---|
| 代码 | `b0331dabfa4c599f6f4622f5ffe5fda678995dec`，工作区标记为 `DIRTY`，提交号未覆盖全部本地变更 |
| 数据文件 SHA-256 | `61fd7005b37d5bebbc92ca9a75858a09c1de3294581996fb4b7dfeafd4884000` |
| 选中题号 SHA-256 | `23e99dd69e97258a8675ed36c4fd9b62c4ad1b5f036780825b64faa17c8588c2` |

题号相同也可能发生题面或 Gold SQL 修订。对照报告时，需同时核对数据文件、题号、代码和评分规则。

## 0. 2026-11-08 三次独立运行（历史主口径）

下文保留可核对的早期实验和方法。旧版全文可查阅[历史评测文档](https://github.com/xunqian99/Text2SQL-agent/blob/61d236213e3c8af39d86b8883228b701a78a2651/docs/EVALUATION.md)。

三次均使用 `deepseek-flash` 和 `p8-semantic-pruning-v8`。这组测试早于基准修订，每轮评估 100 题。

| 运行 | SQL 执行准确率 | SQL 有效率 | P50 / P95（毫秒） | 平均输入 Token |
|---|---:|---:|---:|---:|
| [21:02](../reports/eval-20261108-210214.json) | 85/100 | 100/100 | 1,892 / 12,607 | 1,966.58 |
| [21:25](../reports/eval-20261108-212550.json) | 86/100 | 100/100 | 2,123 / 12,064 | 1,971.09 |
| [22:14](../reports/eval-20261108-221405.json) | 84/100 | 100/100 | 1,887 / 17,265 | 1,994.36 |

三轮共有 45 次查询执行成功但结果不匹配。检查具体题目时可参考[历史失败分析](testing/FAILURE_ATTRIBUTION.md)。同日的 [192/200](../reports/eval-20261108-205522-dryrun.json) 和 [200/200](../reports/eval-20261108-211110-dryrun.json) 是参考 SQL 自检。自检改用全量表结构校验参考 SQL，并跳过执行代价检查，模型未参加这两次自检。

### 成本口径

[当日用量记录](../reports/cost-20261108.json)显示第三轮输入 199,436 Token，其中缓存命中 178,036、未命中 21,400，输出 48,992。按当时记录的每百万 Token 单价计算，费用约为 `(21,400 × 1 + 178,036 × 0.02 + 48,992 × 4) / 1,000,000 = 0.220929` 元。前两轮未区分缓存命中，原报告金额为零，仅表示当时未估价。

## 0.1 全流程演进与核心消融实验总览（Ablation Study）

早期记录的全量表结构、Top-8 检索、业务指标、关联路径和后续版本分别答对 47、52、71、77、84 题。不同阶段同时变更了模型、输入或业务规则。相邻阶段的分差只能描述当时的观察，无法拆分各模块的贡献。可核对的控制变量实验请看[四配置三轮对照及其限制](archive/experiments/ABLATION_RESULTS_20261116.md)。

10 月 8 日和 31 日的记录分别为 84/100 和 85/100。`eval-20261008-185229.json` 和 `eval-20261031-153709.json` 未随仓库分发。可在上面的 11 月 8 日三份原始报告中核对后续运行。

## 0.2 2026-11-09 单轮实验与基准修订

本节保留当日实验记录。11 月 9 日原始 JSON 未随仓库分发，不能按当前代码独立复现下列分数。

| 实验 | 观察 | 解读范围 |
|---|---|---|
| 自纠错的选答和反馈 | 对照 85/100，开启后 82/100，触发两次重试 | 需比较每次重试前后的答案，才能判断纠错是否影响那道题。 |
| 改写计数规则 | 两组都是 85/100，逐题比较有 3 道转对、3 道转错，平均输入由 1,937 增至 2,093 Token | 总分相同也会有逐题差异。单轮数据无法确定成本变化的成因。 |
| 工具调用 | 不用工具 85/100，两种工具配置均为 81/100，分别调用工具 262 和 164 次 | 观察范围限于这批题目与当时配置。 |
| 业务口径、关联路径与提示词 v9 | 记录 `eval-20261109-175426.json` 为 88/100 | 三项改动同时引入，无法单独估计关联算法贡献。 |
| Benchmark v2 修订 | 记录 `eval-20261109-181803.json` 为 96/100 | 题面、参考 SQL 或分组已经改变。该分数只描述修订后的一次运行。 |

修订涉及 `T4-035` 的最低订单数限制、`T2-004` 的四舍五入精度、`T5-003` 和 `T3-012` 的输出列、`T5-012` 的无订单会员，以及 `T4-024`、`T5-001`、`T5-014`、`T5-018` 的维度定义。以深层关联为例，两次记录分别为 3/10 和 9/10。基准已改变，这一差异无法衡量同一套题上的模型进步。

## 1. 历史阶段收尾结论与早期归档

第 1 至 4 节和第 7 节保留早期千帆模型的检索对照。以下指标只适用于该实验。

| 原定验收项 | 实测 | 判定 |
|---|---|---|
| Top-5 表平均召回率 ≥ 90% | 96.53% | 达标 |
| SQL 执行准确率比 baseline 提升至少 8 个百分点 | 47% → 52%，提升 5 个百分点 | **未达标，保留原目标** |
| 上下文输入 token 比 baseline 下降 | 2314.71 → 709.46，下降 69.35% | 达标 |

当时显式开启检索和连通性修复，归档配置为 `top-k=8`。召回率验收仍按原定 Top-5 计算。

当时的 `mvn test` 记录为 **63 条通过，0 失败，0 错误，0 跳过**。
包括校验 19、结果规范化 14、SQL 提取 7、检索 12、表召回 11。
这些是单元测试，不等同于再次完成了 100 次真实模型调用。

## 2. 正式报告与对照条件

以下早期报告仅保留本地归档文件名，仓库未附原始 JSON。

| 角色 | 报告 |
|---|---|
| 全量 schema baseline | `eval-20261002-151939.json` |
| 阶段 2 最终 Top-8 | `eval-20261002-160914.json` |
| dev Top-5 取舍依据 | `eval-20261002-153023.json` |
| dev Top-8 取舍依据 | `eval-20261002-155612.json` |
| 早期 eval Top-5，保留历史结果 | `eval-20261002-150831.json` |

两份报告共同记录了以下条件。

- `dryRun=false`，`split=eval`，100 条，`limit=0`，全部难度层。
- 模型 `ernie-4.5-turbo-32k`，服务地址 `https://qianfan.baidubce.com`。
- prompt 版本 `p1-full-schema-v1`，数据画像、外键信息均开启。
- 护栏 `limitMode=APPEND`，结果行数上限 `maxRows=200`。

对照的主要开关是 `retrievalEnabled=false/true`。两份都记录 `retrievalTopK=8`，
但检索关闭时 K 不参与选表。报告未记录代码 commit、评估集哈希和全部参数，
所以只能称为相同已记录条件下的单轮内部对照，不能宣称严格因果或统计显著。

## 3. 实测数字

| 指标 | Baseline | 最终 Top-8 | 变化 |
|---|---:|---:|---|
| SQL 执行准确率 | 47.00%（47/100） | 52.00%（52/100） | +5 个百分点 |
| SQL 有效率 | 78.00% | 92.00% | +14 个百分点 |
| 平均输入 token | 2314.71 | 709.46 | 下降 69.35% |
| 平均 DDL 字符数 | 7401.00 | 1579.55 | 下降 78.66% |
| 平均召回表数 | 37.00 | 6.69 | 上下文不再包含整库 |
| 表全召回率 | 100.00% | 93.00% | 7 条未完整召回 |
| 表平均召回率 | 100.00% | 98.48% | 逐题召回率的算术平均 |
| 表平均精确率 | 5.05% | 28.42% | 噪声表占比降低 |
| 平均延迟 | 4837.34ms | 4442.58ms | 下降 8.16% |
| P50 延迟 | 3489ms | 3203ms | 下降 286ms |
| P95 延迟 | 11721ms | 8496ms | 下降 27.51% |
| 平均金额成本 | 报告为 0 元 | 报告为 0 元 | **未有效估算，不能当免费** |

不同难度层的结果变化方向不同。

| 难度层 | Baseline | 最终 Top-8 |
|---|---:|---:|
| 单表基础 | 85.00%（17/20） | 85.00%（17/20） |
| 单表聚合 | 75.00%（15/20） | 65.00%（13/20） |
| 时间窗口 | 43.75%（7/16） | 68.75%（11/16） |
| 多表 join | 31.82%（7/22） | 45.45%（10/22） |
| 深层 join | 10.00%（1/10） | 10.00%（1/10） |
| 业务语义 | 0.00%（0/12） | 0.00%（0/12） |

两组在深层关联和业务语义题上的正确数相同，单表聚合题则少答对两题。
这一轮 Top-8 的 P95 为 8.496 秒，超过 8 秒目标。

## 4. 选择 Top-8 时如何权衡 SQL 执行准确率与召回率

开发集上的两组对照如下。

| 配置 | SQL 执行准确率 | 表全召回率 | 表平均召回率 | 平均召回表数 | 平均 DDL | 平均输入 token |
|---|---:|---:|---:|---:|---:|---:|
| dev Top-5 | 46% | 89% | 97.32% | 4.73 | 1167.00 | 595.73 |
| dev Top-8 | 48% | 96% | 99.20% | 6.68 | 1548.08 | 698.72 |

Top-8 在 dev 这轮多答对 2 题、完整召回多 7 题，代价是平均多约 103 个输入 token。
当时根据开发集结果选择 Top-8，给多表关联留出更多空间。

早期单轮 eval 中，Top-5 为 54%，Top-8 为 52%。两次观察无法判定哪个 K 在新样本上更好。

检索先按相关分数降序排列候选表，同分时直接命中的表优先，再按表名排序。直接命中的表也受 K 的限制。开启关系扩展与连通性修复时，选出 K 张表后可按配置补入桥接表，早期对照最多补两张。没有词典命中时还可能回退到全量表结构。因此最终上下文中的表数可能超过 K。

## 5. 指标到底在测什么

| 指标 | 计算方式和边界 |
|---|---|
| SQL 执行准确率（Execution Accuracy） | **执行成功且结果与参考答案一致的作答数 ÷ 可评分作答数**。[评估运行器](../src/main/java/com/text2sql/agent/evaluation/EvalRunner.java)当场执行参考 SQL（Gold），把结果与生成 SQL 的结果规范化后比较。参考 SQL 执行失败的题目单独记录，从评分分母中排除。`gold_results.json` 用于离线回放，评分用的是当场取得的结果。 |
| 已回答问题正确率 | 结果与参考答案一致的作答数 ÷ 返回结果的作答数。没有返回任何结果时，该指标无定义。 |
| SQL 有效率 | **执行成功的作答数 ÷ 可评分作答数**。数值、排序或列顺序与参考答案不同的查询也可能执行成功。 |
| 表全召回率 | 参考 SQL 中用到的表全部进入检索结果的题数占比。期望表从 SQL 解析并排除 CTE 别名。 |
| 平均召回率和平均精确率 | 每题分别计算命中表数与期望表数、召回表数的比值，再取平均。全召回率单独报告。 |
| 延迟 | `overall` 的 P50、P95 按每轮请求的 `timings.totalMs` 排序，取向上取整的对应名次。逐题记录另含 `wallLatencyMs`。面板对各轮的分位数求均值，和合并所有单次耗时再求分位数的算法不同。 |
| Token 和费用 | `overall.avgPromptTokens` 仅含输入。核算整批已知用量时按逐次调用区分命中缓存、未命中和输出。未返回用量的调用单列。早期配置单价为零的报告无法据此估算费用。 |

## 6. 结果比较与时间规则

当前 Java 评分规则见 [ResultNormalizer](../src/main/java/com/text2sql/agent/execution/ResultNormalizer.java)。

1. 数值四舍五入到 4 位小数并去掉末尾的零，因而 `610.0` 和 `610` 可等价。NULL 和空字符串分别处理。
2. 完整日期与当天零点时间戳使用相同形式。例如，`2018-01-01` 和 `2018-01-01 00:00:00.0` 都归一为 `2018-01-01 00:00:00`。非零小数秒、带时区后缀的文本、`2018-01` 和 `2018-Q1` 保留原样。
3. 列名不参与比较，列位置参与比较。
4. 参考 SQL 同时包含 `ORDER BY` 和 `LIMIT` 时保留排名组顺序，其余情况按保留重复行的多重集比较。当两条 SQL 的排序方向、空值顺序与对应的输出列一致时，允许并列组内交换顺序。最后一个并列组被截断时，允许选择该组中的其他同分行。无法映射排序键的复杂表达式、CTE 或 UNION 顶层排序回退到严格比较。

例如，按州统计订单数时，州与数量配对正确比展示顺序更重要。若问题要求排名前 10 的商品，则应按排名组核对结果。

### 2026-11-16 并列 Top-N 评测器修复

三轮复跑都把 T5-009 判错。复核发现，前 19 个排名项相同，第 20 位的 Brand_40 和 Brand_11 数量都是 5。原查询仅指定 `ORDER BY low_stock_items DESC LIMIT 20`，未规定并列时的次序。比较器据此支持上述并列规则。

修复时 `ResultNormalizerTest` 通过 18/18，Maven 全套测试通过 296/296。随后一次真实评测答对 88/100，SQL 有效率 94%，P95 为 13.513 秒。T5-009 在这次运行中通过，其他题也有变化，单轮总分不足以确定修复的净影响。

当时的报告还漏掉一次达到 8,192 Token 上限且 SQL 提取失败的调用，记录金额为 ¥0.234515，逐调用日志合计 ¥0.267563。此后修改了异常处理，使重试时保留首答用量并标记 `UNPARSEABLE`。这份历史报告的金额不适合直接用于成本验收。

## 7. 失败与漏表清单

第 3 节的早期 Top-8 实验有 **48 条失败**，按处理状态分类如下。

| 失败状态 | Baseline | 最终 Top-8 | 含义 |
|---|---:|---:|---|
| `SUCCESS` 但结果不匹配 | 31 | 40 | 执行成功，未答对 |
| `EXECUTION_FAILED` | 21 | 7 | SQL 执行失败 |
| `REJECTED` | 1 | 1 | 被护栏拒绝 |
| 合计 | 53 | 48 | 按状态汇总 |

这 40 条结果不匹配可能涉及列选择、过滤、关联、输出顺序、参考答案或比较器。报告保留了失败 SQL，却没有完整的预期和实际结果，逐题归因需要进一步核对。

例如，`T1-021` 问“里约热内卢州（RJ）的卖家有多少个？”。当时的报告记录了这条 SQL。

```sql
SELECT COUNT(DISTINCT seller_id)
FROM sellers
WHERE seller_state = 'rj'
LIMIT 1;
```

它的状态为 `SUCCESS`，但结果不匹配。应先核查小写 `'rj'` 是否与数据中的州代码一致。

早期 Top-8 共有 7 条未完整召回。

| id | 漏表 |
|---|---|
| T4-020 | `orders` |
| T5-001 | `customers` |
| T5-007 | `member_levels` |
| T5-010 | `product_category_translation` |
| T5-012 | `customers` |
| T5-018 | `order_items` |
| T6-008 | `orders` |

判断漏表的影响时，要检查关联是否筛掉了某些记录。例如 T6-008 的 `orders` 用来排除取消或不可用的订单，T5-001 的 `customers` 参与地区与会员关联，T5-018 的内连接可能过滤无明细订单。仅凭一张表没有贡献输出列，不能判断它可以省略。

## 8. 实验局限与后续纪律

原 eval 集多次用于内部评估，部分结果影响过开发决策。对外引用时应标注题库、采样范围、模型、代码和时间。评估泛化能力需要独立审核的未见样本。开发集、未完成审核的候选集、参考 SQL 自检与正式回归分别报告。

修改参考 SQL 或评分器时，保留原版本与修订记录。比较改动前后的表现，先固定题集和比较规则，再观察每题结果是否改变。避免只展示最好一轮或把单轮分差归给其中一个改动。

## 9. PowerShell / IDEA Terminal 复现

### 读取仓库里的历史结果

在仓库根目录打开 PowerShell。以下命令只读取仓库中的 JSON，无需数据库、密钥或模型调用。先检查每轮的题数和提示词版本，再分别加总每组的正确数和作答数。

```powershell
$groups = @(
    'reports/stage2-p15-regression-20261117',
    'reports/stage2-dimension-display-regression-20261118'
)
foreach ($group in $groups) {
    $rounds = foreach ($round in 1..3) {
        $files = @(Get-ChildItem -LiteralPath "$group/r$round" -Filter 'eval-*.json' -File)
        if ($files.Count -ne 1) { throw "Expected exactly one report for $group/r$round" }
        $report = Get-Content -LiteralPath $files[0].FullName -Encoding UTF8 -Raw | ConvertFrom-Json
        [pscustomobject]@{
            Round = $round
            Prompt = $report.meta.promptVersion
            Correct = $report.overall.correct
            SqlValid = $report.overall.sqlValid
            Total = $report.overall.total
        }
    }
    $rounds | Format-Table
    $correct = ($rounds | Measure-Object -Property Correct -Sum).Sum
    $total = ($rounds | Measure-Object -Property Total -Sum).Sum
    $valid = ($rounds | Measure-Object -Property SqlValid -Sum).Sum
    "$group  SQL 执行准确率 $correct/$total ($((100 * $correct / $total).ToString('F2'))%)  SQL 有效率 $valid/$total ($((100 * $valid / $total).ToString('F2'))%)"
}
```

p15 的 SQL 执行准确率为 85.33%，SQL 有效率为 93.00%。p18 对应为 78.00% 和 89.33%。如数字不同，检查[配置中的源文件](../src/main/resources/application.yml)、各轮 `meta.gitCommit`、`meta.datasetSha256` 和 `meta.sampleIdsSha256`。

### 运行自己的参考 SQL 自检

先按[本地演示说明](LOCAL_DEMO.md)准备 Java 21、Maven、数据库和 `application-local.yml`。从仓库根目录执行下列命令。`-DryRun` 在本地数据库执行参考 SQL，没有模型调用。`-Split all -Limit 0` 选择原题库全部 200 题。

```powershell
powershell -ExecutionPolicy Bypass -File scripts/run_eval.ps1 -Split all -Limit 0 -DryRun -OutputDir target/gold-check
```

在 `target/gold-check` 中检查新文件的 `meta.dryRun` 和 `overall`。面板只加载配置中的具体路径，详见[面板文件要求](#新克隆能看到哪些报告)。移除 `-DryRun` 会进入真实模型评测路径，可能产生费用。现有脚本会使用当前版本和配置，无法直接还原历史运行环境。

## 10. 相关实现与回放入口

| 从哪里查 | 能回答什么 |
|---|---|
| [检索模块](../src/main/java/com/text2sql/agent/retrieval/LexicalSchemaRetriever.java) | 哪些表由词典直接命中，哪些来自关系扩展或桥接 |
| [问数编排](../src/main/java/com/text2sql/agent/orchestrator/Text2SqlOrchestrator.java) | 从提问到执行有哪些步骤，何时澄清或重试 |
| [评估运行器](../src/main/java/com/text2sql/agent/evaluation/EvalRunner.java) | 如何执行参考 SQL、比较结果、统计可评分请求 |
| [报告读取器](../src/main/java/com/text2sql/agent/evaluation/EvaluationReportReader.java) | 面板怎样合并多轮数字，怎样标识缺失的文件和未知用量 |
| [离线回放](testing/QUERY_REPLAY.md) | 如何定位到某轮的一次回答，核对生成 SQL、重试和最终选择 |

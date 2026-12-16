# 评测报告索引

要复算 p15 和 p18 的 SQL 执行准确率，请打开[逐轮报告与计算方法](../docs/EVALUATION.md#历史正式回归)。其中的 [PowerShell 示例](../docs/EVALUATION.md#读取仓库里的历史结果)直接读取下列两组报告，无需数据库或模型密钥。p21 的 V3 三轮计数与[已回答问题正确率的分母](../docs/EVALUATION.md#p21-三轮回归)单独列出。

## 三轮回归

每组都在同一套 100 道题上运行三轮。SQL 执行准确率等于三轮执行结果与参考答案一致的作答数之和除以 300。运行目录中的 `r1`、`r2`、`r3` 分别保存各轮结果。

| 历史候选 | 运行目录 | 核对结果 | 排查具体问题 |
|---|---|---|---|
| [p15，2026-11-17](../docs/archive/evaluation/STAGE2_REGRESSION_RESULTS_20261117.md) | [三轮原始记录](stage2-p15-regression-20261117/) | [汇总](stage2-p15-regression-20261117/summary.json) | [未答对的题目](stage2-p15-regression-20261117/failure-analysis.json) |
| [p18，2026-11-18](../docs/archive/evaluation/STAGE2_DIMENSION_DISPLAY_RESULTS_20261118.md) | [三轮原始记录](stage2-dimension-display-regression-20261118/) | [汇总](stage2-dimension-display-regression-20261118/summary.json) | [逐题详情](stage2-dimension-display-regression-20261118/failure-details.json) |

核对一次作答时，先看 `meta` 中的代码、题集和提示词版本，再按题号找到 `itemEvidence`。一次作答可能有多次调用，最后只计一次判定。费用核对还需包含未被选中的尝试，缺少用量的调用单列。

## 其他实验与自检

| 想核对什么 | 说明与证据 |
|---|---|
| 不调用模型能检查什么？ | [参考 SQL 自检](stage2-p15-regression-20261117/gold/eval-20261117-234219-dryrun.json)验证参考答案的执行与评分流程。 |
| 自纠错是否实际触发？ | [四组对照的设计和结果](../docs/archive/experiments/ABLATION_RESULTS_20261116.md) · [统计汇总](ablation-20261116/summary.json) |
| 更换题集后能否比较分数？ | [冻结候选集说明](../docs/archive/evaluation/HOLDOUT_RESULTS_20261116.md) · [两组原始统计](holdout-baseline-20261116/summary.json) · [参考答案复核](../docs/archive/evaluation/HOLDOUT_INTERNAL_REVIEW_20261116.md) |
| 请求预算如何影响等待时间？ | [预算开关实验](../docs/archive/experiments/REQUEST_BUDGET_RESULTS_20261116.md) · [中断计时](../docs/archive/experiments/BUDGET_TIMINGS_FIX_20261116.md) |
| 如何复核销售额等口径的澄清？ | [短回复接续验证](../docs/archive/semantics/CLARIFICATION_REPLIES_20261119.md) · [地域与价格规则](../docs/archive/semantics/REGIONAL_PRICE_CLARIFICATION_20261119.md) |

## 归档与引用

- 2026 年 11 月 18 日的四份实验协议保留了归档前的相对路径。可按[协议名称和行号](ARCHIVE_LINKS.md)打开对应文件，原件仍可按清单核对 SHA-256。
- [早期完整索引](https://github.com/xunqian99/Text2SQL-agent/blob/f95906063a4b977aa5c354e8895cb2974cbc58f4/reports/README.md)保留了旧版本的运行说明和逐批记录。文中进度仅适用于当次实验。
- 当前代码的工作方式见[技术指南](../docs/guide.md)，运行方法见[本机演示](../docs/LOCAL_DEMO.md)。

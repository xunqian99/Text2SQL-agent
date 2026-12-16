# 评测题库与划分

原始题库有 200 道题，按题号固定划分为开发集和评估集。开发集用于筛选候选，评估集用于回归。两组都已多次使用，泛化能力另需未见样本验证。

## 题目分布

| 难度层与文件 | 主要内容 | 开发集 | 评估集 | 合计 |
|---|---|---:|---:|---:|
| [T1 单表基础](../../data/eval/T1_single_table_basic.yaml) | 过滤、排序、去重和空值 | 20 | 20 | 40 |
| [T2 单表聚合](../../data/eval/T2_single_table_agg.yaml) | 分组、求和、计数 | 20 | 20 | 40 |
| [T3 时间窗口](../../data/eval/T3_time_window.yaml) | 自然周、同比、环比 | 14 | 16 | 30 |
| [T4 多表查询](../../data/eval/T4_multi_join.yaml) | 多表关联与连接方式 | 23 | 22 | 45 |
| [T5 深层关联](../../data/eval/T5_multi_join_deep.yaml) | 中间表、跨多表聚合 | 10 | 10 | 20 |
| [T6 业务语义](../../data/eval/T6_business_semantics.yaml) | 销售额、复购率、客单价 | 13 | 12 | 25 |
| **合计** | | **100** | **100** | **200** |

[题库加载器](../../src/main/java/com/text2sql/agent/evaluation/EvalItemLoader.java)先筛选难度、应用数量上限，再划分题集。题号的 Java 哈希值为偶数时进入开发集，奇数进入评估集。要取完整评估集，使用 `-Split eval -Limit 0`。若先设 `-Limit 100`，只有截取出的 100 道题参与划分。

## 如何复核题目

以 `T6-003` 的复购率为例。先读 `question` 中对下单次数与分母的限定，再核对 `gold_sql` 是否按同一个用户身份和时间范围计算。题目里的 `notes` 说明编写时的假设，`tags` 和 `difficulty` 用于分类统计。

- **执行评分**　Java 评测当场执行参考 SQL，再与模型查询结果比较。[评分规则](../EVALUATION.md#6-结果比较与时间规则)说明数值精度、重复行和排名并列的处理方式。
- **离线回放**　[结果快照](../../data/eval/gold_results.json)用于查看已存结果。定位历史问题时须同时核对题号、题面、参考 SQL 和报告版本。
- **口径修订**　若参考 SQL 与[业务定义](../guide.md#业务口径速查)冲突，保留旧版分数，记录[参考答案修订](../archive/evaluation/REVIEWED_REFERENCE_V3_20261119.md)，不要把改题产生的分差归为模型提升。

早期题库还出现过所有会员标签相同、快照等级没有变化、时间区间内没有可计算订单等情况。遇到整组答案为零或完全相同，先检查输入数据能否区分正确和错误实现，再判断模型表现。详见[早期题库的复核记录](https://github.com/xunqian99/Text2SQL-agent/blob/f3f9b2d5aa4ce3cf2a1fc53dc9509e9952058156/docs/EVAL_SET.md)。

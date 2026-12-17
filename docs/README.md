# Text2SQL Agent 文档导航

首次运行先看[数据准备](../data/raw/README.md)和[本机演示](LOCAL_DEMO.md)。理解系统从[品类销售额案例](guide.md)开始。核对项目效果可直接[离线复算历史报告](EVALUATION.md#读取仓库里的历史结果)。

## 常用文档

| 我想了解 | 从这里开始 |
|---|---|
| 怎样启动并检查环境？ | [数据清单](../data/raw/README.md) · [隔离数据库与本机启动](LOCAL_DEMO.md) · [运行模式与预算](LOCAL_DEMO.md#运行模式和预算) |
| 为什么同一句提问会有不同答案？ | [业务口径速查](guide.md#业务口径速查) · [指标定义](../src/main/resources/schema/metrics.yml) · [澄清短回复](archive/semantics/CLARIFICATION_REPLIES_20261119.md) |
| 模型怎样选表、连表和重试？ | [架构与数据流](guide.md) · [页面追问与固定模板](guide.md#页面追问和固定模板怎样区分) · [编排代码](../src/main/java/com/text2sql/agent/orchestrator/Text2SqlOrchestrator.java) |
| 如何复核一次查询或一组评测？ | [逐题回放](testing/QUERY_REPLAY.md) · [评测与复算](EVALUATION.md) · [报告索引](../reports/README.md) |
| 如何限制访问和费用？ | [访问控制](archive/demo/ACCESS_CONTROL_20261117.md) · [费用预留](archive/demo/COST_QUOTA_20261117.md) |
| 项目做到哪一步？ | [开发路线](ROADMAP.md) · [验收目标与现有证据](IMPROVEMENT_PLAN.md) · [工作台进度](workbench/SALES_ANALYSIS_WORKBENCH_ROADMAP.md) |

## 专题资料

- **工作台设计**　[业务需求](workbench/SALES_ANALYSIS_WORKBENCH_PRD.md)与[技术规格](workbench/SALES_ANALYSIS_WORKBENCH_TECHNICAL_ARCHITECTURE.md)记录设计目标。页面实际行为以技术指南和代码为准。
- **评测与排错**　[题库说明](testing/EVAL_SET.md) · [错误归因](testing/FAILURE_ATTRIBUTION.md) · [会员订单的反例测试](archive/semantics/MEMBER_PENETRATION_FIX_20261116.md) · [缺陷记录](testing/DEFECT_LOG.md)
- **历史实验**　[评测协议与结果](archive/evaluation/) · [延迟和消融实验](archive/experiments/) · [业务口径修复](archive/semantics/)
- **工程记录**　[部署与验收](archive/demo/) · [迭代记录](archive/replan/) · [测试与排错](testing/) · [工作台](workbench/)

归档记录描述实验发生时的实现与约束。当前启动流程见[本机演示](LOCAL_DEMO.md)。历史报告内的原始提交号用于标识实验批次，部分编号已随公开历史整理而变化。核对源码时请使用文档中的版本链接和[归档说明](../reports/README.md#归档与引用)。

[返回项目首页](../README.md) · [参与开发](../CONTRIBUTING.md)

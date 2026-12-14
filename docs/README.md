# Text2SQL Agent 文档导航

首次运行先看[数据准备](../data/raw/README.md)和[本机演示](LOCAL_DEMO.md)。理解系统从[品类销售额案例](guide.md)开始。核对项目效果可直接[离线复算历史报告](EVALUATION.md#读取仓库里的历史结果)。

## 常用文档

| 我想了解 | 从这里开始 |
|---|---|
| 怎样启动并检查环境？ | [数据清单](../data/raw/README.md) · [隔离数据库与本机启动](LOCAL_DEMO.md) · [运行模式与预算](LOCAL_DEMO.md#运行模式和预算) |
| 为什么同一句提问会有不同答案？ | [业务口径速查](guide.md#业务口径速查) · [指标定义](../src/main/resources/schema/metrics.yml) · [澄清短回复](CLARIFICATION_REPLIES_20261119.md) |
| 模型怎样选表、连表和重试？ | [架构与数据流](guide.md) · [页面追问与固定模板](guide.md#页面追问和固定模板怎样区分) · [编排代码](../src/main/java/com/text2sql/agent/orchestrator/Text2SqlOrchestrator.java) |
| 如何复核一次查询或一组评测？ | [逐题回放](COURSE_DESIGN_P2_REPLAY_20261121.md) · [评测与复算](EVALUATION.md) · [报告索引](../reports/README.md) |
| 如何限制访问和费用？ | [访问控制](ACCESS_CONTROL_20261117.md) · [费用预留](COST_QUOTA_20261117.md) · [调用时段](OFFPEAK_EVALUATION_20261117.md) |
| 项目做到哪一步？ | [开发路线](ROADMAP.md) · [验收目标与现有证据](IMPROVEMENT_PLAN.md) · [工作台进度](SALES_ANALYSIS_WORKBENCH_ROADMAP.md) |

## 专题资料

- **工作台设计**　[业务需求](SALES_ANALYSIS_WORKBENCH_PRD.md)与[技术规格](SALES_ANALYSIS_WORKBENCH_TECHNICAL_ARCHITECTURE.md)记录设计目标。页面实际行为以技术指南和代码为准。
- **评测与排错**　[题库说明](EVAL_SET.md) · [错误归因](FAILURE_ATTRIBUTION.md) · [会员订单的反例测试](MEMBER_PENETRATION_FIX_20261116.md) · [缺陷记录](DEFECT_LOG.md)
- **实验原件**　部分带日期的文件由专项脚本读取，或用于验证历史实验的文件指纹。需要复核早期方案、单次实验或当时的验收过程时，可查阅[清理前的文档目录](https://github.com/xunqian99/Text2SQL-agent/tree/f3f9b2d5aa4ce3cf2a1fc53dc9509e9952058156/docs)。

[返回项目首页](../README.md) · [参与开发](../CONTRIBUTING.md)

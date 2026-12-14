# Text2SQL Agent 文档导航

第一次运行建议从[准备数据](../data/raw/README.md)和[本机演示](LOCAL_DEMO.md)开始。想理解一次问数为什么返回这个结果，可以跟着[技术指南](guide.md)中的品类销售额案例，从澄清问题走到查询核对。

## 按问题查找

| 想解决的问题 | 推荐阅读 |
|---|---|
| 怎样启动服务，先验证数据库再使用模型？ | [本机演示与离线自检](LOCAL_DEMO.md) · [运行模式与预算](LOCAL_DEMO.md#运行模式和预算) |
| 为什么同样是销售额，算出的数字不同？ | [销售分析需求](SALES_ANALYSIS_WORKBENCH_PRD.md) · [指标定义](../src/main/resources/schema/metrics.yml) · [澄清与短回复](CLARIFICATION_REPLIES_20261119.md) |
| 模型怎样选表、连表和重试？ | [架构与设计取舍](guide.md) · [问数编排代码](../src/main/java/com/text2sql/agent/orchestrator/Text2SqlOrchestrator.java) |
| 追问按钮和固定查询模板是什么关系？ | [页面追问与服务层模板](guide.md#页面追问和固定模板怎样区分) · [工作台架构规格](SALES_ANALYSIS_WORKBENCH_TECHNICAL_ARCHITECTURE.md) · [实施进度](SALES_ANALYSIS_WORKBENCH_ROADMAP.md) |
| 如何核对一次回答或一组评测？ | [逐题回放](COURSE_DESIGN_P2_REPLAY_20261121.md) · [指标与复算方法](EVALUATION.md) · [原始报告索引](../reports/README.md) |
| 如何限制访问和费用？ | [访问控制](ACCESS_CONTROL_20261117.md) · [费用预留](COST_QUOTA_20261117.md) · [调用时段](OFFPEAK_EVALUATION_20261117.md) |

## 如何阅读历史记录

[项目路线图](ROADMAP.md)记录功能建设顺序，[改进计划](IMPROVEMENT_PLAN.md)单独定义正确率、性能和成本的验收要求。两份文档中的阶段编号各自独立。带日期的文件记录当次配置、结果和决策，引用数字时请同时核对代码版本、题库与评分规则。

[返回项目首页](../README.md) · [参与开发](../CONTRIBUTING.md)

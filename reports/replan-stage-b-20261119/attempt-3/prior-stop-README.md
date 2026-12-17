# B本轮停止，当前工程恢复A

> 这是提交 [8abeee2](https://github.com/xunqian99/Text2SQL-agent/blob/8abeee236d44c66df18365398672135443437a14/reports/replan-stage-b-20261119/README.md) 的历史记录。下列链接固定到当时的文件。后续进展见 [B 阶段验收记录](../../../docs/archive/replan/REPLAN_STAGE_B_ACCEPTED_20261119.md)。

两次独立审查均拒绝。B0不成立，不准入C/D或付费评测，不进行第三次修复。

- 当前状态：[checkpoint.json](https://github.com/xunqian99/Text2SQL-agent/blob/8abeee236d44c66df18365398672135443437a14/reports/replan-stage-b-20261119/checkpoint.json)
- 最终拒绝：[独立决定](https://github.com/xunqian99/Text2SQL-agent/blob/8abeee236d44c66df18365398672135443437a14/reports/replan-stage-b-20261119/independent-review/decision.json)、[审查说明](https://github.com/xunqian99/Text2SQL-agent/blob/8abeee236d44c66df18365398672135443437a14/reports/replan-stage-b-20261119/independent-review/REVIEW.md)
- [停止原因与验证结果](https://github.com/xunqian99/Text2SQL-agent/blob/8abeee236d44c66df18365398672135443437a14/docs/REPLAN_STAGE_B_STOP_20261119.md)
- 恢复证明：[原源码、依赖、数据和运行验证](https://github.com/xunqian99/Text2SQL-agent/blob/8abeee236d44c66df18365398672135443437a14/reports/replan-stage-b-20261119/restored-baseline-identity.json)
- 被拒候选与全部本地证据的Git提交：`e2ab5c2ff5013b2573b930c864159902272ec4a5`

提交1独立93/101，8失败；提交2原101全过，但新33项中8失败。最终缺口是目录恒定不可用时，损坏参数或未知工具名在`ToolExecutor`之前被转为普通Observation，绕过故障标记，额外调用模型收口。所验未授权对象执行为0，不能抵消多余模型调用。

根目录、`attempt-2/`和`independent-review/submission-1/2`保留各自候选/失败。历史候选的1233项测试、Gold400、输入400及HTTP证据不代表当前功能已交付。恢复后的A源码与248份初始源文件逐字相同，1186项当前测试和36项保护HTTP检查通过。报告目录保留的一份旧B测试XML不计入当前分母。

供应商调用0、Token0、费用¥0。没有读取未见题、修改旧成绩、恢复U_C或重启阶段3实验。B修复仍未安全交付，整体目标未完成。

# Text2SQL Agent 架构与设计取舍

> 运营人员问“2018 年各品类的销售额是多少？”确认“含运费”后，又追问“只看健康美妆，按月列出来”。

这三句话里，第一次要确定计算规则，第二次补充了选择，第三次改变了筛选范围和分组方式。判断系统是否正确，要能解释每次保留了哪些条件、采用了哪条查询、结果如何核对。

本文以仓库中的 [demo 配置](../src/main/resources/application-demo.yml) 为准。运行步骤见[本机演示](LOCAL_DEMO.md)，历史成绩见[评测方法与记录](EVALUATION.md)。

## 从一句业务问题到一张结果表

1. **接收提问。** [AskController](../src/main/java/com/text2sql/agent/api/AskController.java) 的 `/api/business/ask` 和 `/api/ask` 共用 [Text2SqlOrchestrator](../src/main/java/com/text2sql/agent/orchestrator/Text2SqlOrchestrator.java)。业务接口返回标题、单位、结果行和追问建议。技术接口还提供 SQL、检索表、耗时与模型用量等信息。
2. **确认销售额定义。** 在新会话中直接问销售额会触发[澄清规则](../src/main/resources/schema/ambiguities.yml)，返回 HTTP 400 和 `NEEDS_CLARIFICATION`。客户端沿用同一 `sessionId` 回复“含运费”。程序先解析待确认的选项，将选择与原问题合并，再检索表结构。省掉会话编号，单独的“含运费”就失去了原问题。
3. **准备查询上下文。** 订单表提供下单时间和状态，订单明细提供价格与运费，商品表提供品类。[指标定义](../src/main/resources/schema/metrics.yml)给出含运费金额的公式 `SUM(oi.price + oi.freight_value)`。每件商品的金额计入所属品类，一笔订单里有不同品类时，整单金额不能重复计入每一类。
4. **生成并执行。** [PromptTemplate](../src/main/java/com/text2sql/agent/generation/PromptTemplate.java) 组织查询规则与相关表结构，语言模型生成 SQL。程序依次检查 SQL、评估执行计划，再让 PostgreSQL 计算。校验器可能调整行数限制，实际执行的是校验后的语句。
5. **核对结果。** 先确认年份、订单状态、运费定义保持一致，再把该品类每月的未舍入金额汇总，与品类总额对照。总额相等只能证明加总一致。即使两笔交易被分到了错误的月份，全年合计也可能不变，还需要逐月核对下单时间。

## 业务口径速查

假设一笔订单里有两件不同品类的商品，价格为 60 和 40，运费为 6 和 4。不含运费的销售额是 100，含运费的销售额是 110。按品类拆分后，含运费的两行应分别是 66 和 44。若再关联两条评价，金额与订单数都不应随之翻倍。

| 提问 | 应先确认或核对什么 |
|---|---|
| “2018 年销售额是多少？” | 先确认是否含运费。不含时合计商品价格，含运费时合计各条明细的价格与运费。含运费 GMV 按定义排除已取消、不可用订单。 |
| “各地区的订单量呢？” | 明确以客户收货地、卖家所在地还是仓库所在地统计。数订单时按订单标识去重。 |
| “客户有多少？” | 客户档案规模按记录数统计。明确询问实际人数或按人汇总行为时，用 `customer_unique_id` 识别同一个人。 |
| “收到了几条评价？多少笔订单有评价？” | 前者计评价记录，后者计不同订单。同一笔订单有两条评价时，答案分别是 2 和 1。 |
| “已送达和已取消各有多少笔？” | 未要求分组时，一行两列按点名顺序计数，空类别计 0。若明确按州分组，则每州一行。 |
| “复购率是多少？” | 除了复购条件，还需要确认分母，例如全部下单用户。仅说明下单至少两次，只定义了分子。 |
| “平均配送需要几天？” | 承运商运输时长按发货到签收计算。若明确要求下单到送达，应取订单的下单和客户收货时间。 |
| “哪些品类销售额最高？” | 按类目分组默认排除 SQL 空值。明确要求保留缺失类目时另列一组。查询整体销售额时，不要沿用类目过滤。 |

时间和排名还需要注意三个边界。

- **最近 30 天**　明确参照日期时按指定日期。历史快照默认取所问事件时间列的最大日期 D，范围从 D 前 29 天零点开始，到 D 后一天零点结束，不包括结束时刻。查询会员登录时应使用登录时间。
- **与上月比较**　先按自然月对齐。缺少 11 月时，不能直接让 12 月和 10 月相减。只有用户明确要求无订单计零或数据覆盖已确认时，才补零。
- **前 5 名**　默认最多取五行，同值用完整身份字段稳定排序。明确要求含并列名次时按 `RANK`，要求五档不同值时按 `DENSE_RANK`。

以上是生成和复核 SQL 的依据。需要结合[澄清规则](../src/main/resources/schema/ambiguities.yml)、[指标定义](../src/main/resources/schema/metrics.yml)和[生成规则](../src/main/java/com/text2sql/agent/generation/PromptTemplate.java)检查最终查询。SQL 通过语法校验后，仍可能选错统计对象。

## 选表时怎样保留证据

[LexicalSchemaRetriever](../src/main/java/com/text2sql/agent/retrieval/LexicalSchemaRetriever.java) 从左向右做最长匹配。遇到“订单明细”时，会先消费整个短语，避免同一位置的“订单”再重复得分。匹配依据来自词典、枚举及标识符。单字别名的权重乘 0.5，独立出现的表名标识符另加 1.5 分。

**以一次扩展为例。** 按[默认参数](../src/main/resources/application.yml)，从直接命中的表中取分数最高的 3 张作为起点，同分按表名排序，向外扩展 1 跳。[关系图](../src/main/java/com/text2sql/agent/retrieval/JoinGraph.java)给有物理外键的表对强度 1.0，仅有词典关联的表对强度 0.5。

| 来源 | 算例 | 处理方式 |
|---|---|---|
| 直接命中 | 假设某表累计 10 分 | 保留自己的分数，邻居扩展不会给它加分 |
| 沿外键扩展 | 10 × 0.4 × 1.0 = 4 分 | 传播时考虑起点分数和关系强度 |
| 沿词典关联扩展 | 10 × 0.4 × 0.5 = 2 分 | 多条路径到达同一张表时只取最高分，避免邻居多就反复加分 |

**直接命中的表会被挤出前 8 名吗？** 会。0.4 的衰减只降低间接关联的影响。例子中 4 分的扩展表仍然排在 1 分的直接命中表之前。排序先按分数降序，同分时直接命中优先，最后按表名升序。完全没有命中时回退到全部业务表，代价是上下文增大。

[HybridSchemaProvider](../src/main/java/com/text2sql/agent/retrieval/HybridSchemaProvider.java) 将入选表的来源写入 [SourceProvenance](../src/main/java/com/text2sql/agent/retrieval/SchemaContext.java)。排查缺表时，要区分“最初匹配过”和“最终进入上下文”。

| 标记 | 用途 |
|---|---|
| `directHits` | 入选且有直接匹配证据的表 |
| `expandedTables` | 由关系扩展或通用连通性修复补入的表，具体原因可查检索证据 |
| `metricDependencies` | 适用指标所需的表，可以与直接命中重叠 |
| `safetyBridges` | 特定业务桥接规则补入的表。例如同时出现会员和订单却缺失客户表时，若目录允许则补入客户表 |
| `fallback`、`traceable` | 是否回退全量、是否具备来源信息。缺少来源信息时，不能把空集合解释为没有命中 |

## 连通性修复与关联路径规划

**为什么选了 8 张表，模型还可能看到更多？** 第一轮排名之后，程序还会按图补桥、按指标定义补齐依赖，并执行特定的客户表桥接规则。这几步分别处理不同的遗漏。

- **补表。** `repairConnectivity` 先识别已选表中的连通分量，再从第一个分量出发做多源广度优先搜索，找通往其他分量的最短桥。默认通用补桥最多加 2 张表。路径不存在或整条桥超过剩余名额时停止，保留已有表。这个 2 张的上限只约束通用补桥。
- **选边。** [JoinPathPlanner](../src/main/java/com/text2sql/agent/retrieval/JoinPathPlanner.java) 以直接匹配、取值匹配、指标依赖等确定核心目标。它轮流从候选目标出发，用多源 Dijkstra 逐次接入目标，外键边代价为 1，词典推断边为 2。先比较候选树覆盖了多少目标，再比较总代价，最后按边强度、检索相关度等组织推荐顺序。没有可用的连接树时，保留已选表及相关外键信息。

**为什么不能承诺全局最优？** 普通最小生成树要求连接给定的全部顶点。这里有必连的核心表和可选的中间表，属于斯坦纳树问题。换根尝试只比较实际构造出的候选，没有穷举所有中间表组合。因此只能称为近似规划。即便路径连通，按优惠券找到会员和按客户档案找到会员也可能统计出不同人群，仍要核对业务含义。

## 如何控制提示词长度

[ColumnPruner](../src/main/java/com/text2sql/agent/retrieval/ColumnPruner.java) 在选表后保留主键、相关连接列、命中值所在列、指标表达式涉及的列，再根据问题补充时间和数值列。默认最低保留列数为 4，列数较少的表整表保留。若结果有金额却分错月份，就应核对上下文是否保留了下单时间，SQL 是否误用了送达时间。

[ExampleSelector](../src/main/java/com/text2sql/agent/fewshot/ExampleSelector.java) 跳过与当前问句去除首尾空白后忽略大小写完全相同的示例。剩余示例先按共同表数降序，再按 Jaccard 相似度（交集大小除以并集大小）降序，最后按示例 ID 排序。demo 最多选 **2** 条，优先选择有交集的示例，不足时再补齐。默认允许示例包含当前上下文之外的表，示例里的关联仍要对照实际结构检查。

## 页面追问和固定模板怎样区分

| 场景 | 入口与状态 | 是否调用模型 |
|---|---|---|
| 页面上点击追问建议或继续输入文字 | [页面](../src/main/resources/static/index.html)将问题发到业务接口，复用当前会话。待澄清的短回复优先按规则解析，普通追问可经 [QuestionRewriter](../src/main/java/com/text2sql/agent/session/QuestionRewriter.java) 改写，符合条件时复用表结构 | 改写和生成都可能调用模型。demo 保留最近 5 轮明细，默认关闭会话落库 |
| 服务层按固定结构统计销售额 | [SalesAnalysisService](../src/main/java/com/text2sql/agent/analysis/SalesAnalysisService.java) 接收分析上下文和视图，由[模板构建器](../src/main/java/com/text2sql/agent/analysis/SalesAnalysisQueryBuilder.java)生成总额、月份、品类或地区查询 | 模板直接交给只读执行器，无模型调用。仅支持年度范围，地区统计还要明确客户或卖家所在地 |

两条路径可以回答相似的问题。公开问数接口调用通用编排器，固定模板的[数据库测试](../src/test/java/com/text2sql/agent/analysis/SalesAnalysisDatabaseTest.java)只证明该服务的行为。

[AnalysisContext](../src/main/java/com/text2sql/agent/analysis/AnalysisContext.java) 保存指标定义指纹，记录指标、维度和筛选条件的来源。切换品类会在新副本中替换同字段的旧值，历史选择仍然可读。[AnalysisStore](../src/main/java/com/text2sql/agent/analysis/AnalysisStore.java) 在会话锁内用会话编号与客户端请求编号识别重复提交，复用同一任务记录，最多接受 3 轮新任务。状态保存在进程内存中。[并发测试](../src/test/java/com/text2sql/agent/analysis/AnalysisStoreTest.java)用计数器确认模拟工作只执行一次。这个约束仅适用于通过该存储执行的任务，不覆盖任意 HTTP 请求或服务重启。

## 执行、重试与费用

- **执行范围。** 模型看到的表结构经过裁剪。[SQL 校验器](../src/main/java/com/text2sql/agent/validation/SqlValidator.java)依据完整的授权业务目录检查查询。目录不可用时停止。demo 还会用 [EXPLAIN](../src/main/java/com/text2sql/agent/execution/QueryPlanAnalyzer.java) 检查预计工作量。计划代价是数据库估算值，无法换算成固定毫秒数。
- **触发与选答。** SQL 校验或执行失败、结果检查发现异常，都可能触发纠错。demo 允许初次生成后再尝试一次。若初次结果可执行但被判可疑，第二次仍可疑时保留第一次。分析收益时应核对实际触发次数、最终选答和参考结果。
- **时间与次数。** 单次数据库查询默认限时 10 秒、最多返回 200 行。[启动脚本](../scripts/start_local.ps1)关闭 demo 与 baseline 的整次请求预算，protected 才开启。按默认值，开启后整次请求预算为 15 秒、最多 2 次模型调用，重试需至少剩 2 秒。改写也会占用调用名额。配置上限与实测耗时要分别报告。
- **费用。** [调用记录](../src/main/java/com/text2sql/agent/observability/LlmCallRecord.java)分别按缓存命中输入、未命中输入和输出的 Token 数乘以各自每千 Token 单价，再除以 1,000。核算整次请求还要计入未采用的重试。缺用量的调用单列，已知用量只能给出部分估价。
- **缓存。** demo 关闭[应用查询缓存](../src/main/java/com/text2sql/agent/cache/SemanticCache.java)。开启后按归一化问句与配置指纹查找 SQL，命中仍要校验并读取数据库。供应商输入缓存影响 Token 估价，属于另一层。

## 如何定位回答错误

核对本次请求时，可以在技术接口 `POST /api/ask` 中查看检索来源、生成的 SQL、校验和执行信息、分段耗时与用量。请求在澄清阶段结束时还没有可供核对的 SQL。若检查的是过去的一次评测，应按报告、轮次和题号定位到[离线回放](testing/QUERY_REPLAY.md)，再核对每次尝试与最终选答。回放只读本地报告，不重新请求模型或数据库。

| 现象 | 第一步核对 | 下一步验证 |
|---|---|---|
| 只回复“含运费”却脱离原问题 | 会话编号和待澄清状态 | 查看补全后的问题是否包含原年份与品类 |
| 销售额成倍放大 | 最终 SQL 中每笔订单匹配了多少条明细 | 用已知金额的小样本核对每件商品参加计算的次数 |
| 月度总和正确但旺季不对 | 统计所用的日期列与分组表达式 | 按原始下单日期逐月复算 |
| 某组 SQL 执行准确率更高 | 代码、题目、参考答案、评分器和实际开关是否一致 | 核对重复轮次、触发次数与逐题差异，再判断能否归因 |

[结果规范化](../src/main/java/com/text2sql/agent/execution/ResultNormalizer.java)处理数值精度、空值和排序差异。SQL 有效率统计执行成功的比例。计算 SQL 执行准确率还要核对结果是否与参考答案一致。即使单批结果一致，也可能是数据没有覆盖错误分支。[会员订单反例](archive/semantics/MEMBER_PENETRATION_FIX_20261116.md)加入非会员订单、再重复会员资料，分别检验分母和去重规则。

历史清洗前后，四表及以上查询的正确数分别为 6/12 和 10/11，分母也发生了变化，不能据此把增加的分数归给连表规划。[四配置对照](archive/experiments/ABLATION_RESULTS_20261116.md)中，仅增加纠错的组实际重试 0 次，同样不能把分差归给纠错。

# 缺陷修复记录（Defect Log）

## 2026-11-16 已修复：会员渗透率指标定义冲突

`src/main/resources/schema/metrics.yml`中`member_penetration`的description/notes要求“会员有效订单/全部有效订单”，expression却是`COUNT(DISTINCT m.member_id) / COUNT(DISTINCT o.order_id)`，分子按人数。T6-005候选SQL还用INNER JOIN会员，使分母只剩会员订单；这是[显式指令筛选](https://github.com/xunqian99/Text2SQL-agent/blob/f3f9b2d5aa4ce3cf2a1fc53dc9509e9952058156/docs/PROMPT_DIRECTIVE_RESULTS_20261116.md)发现的生产输入定义缺陷，已按[专项验收](MEMBER_PENETRATION_FIX_20261116.md)修复，不改Gold或原69/100、64/100评分。

[离线复核证据](../reports/prompt-directive-screen-20261116/metric-definition-witness.json)确认该指标能在冻结选表中命中，其渲染文本SHA-256与此前实际上下文捕获一致；默认首答消息指纹也一致。字典共加载24项，本次只确认这1项冲突，不能声称其余23项已完成语义审核。

修复已同时明确计数实体和Join覆盖范围：按会员订单ID计数，从orders出发LEFT JOIN保留非会员分母，NULLIF保护空分母，并将指标文件身份加入两级SQL缓存键。最小反例“同一会员2笔有效订单＋非会员1笔”期望66.67%。原22项契约修前6通过/14失败/2错误，修后全通过；加缺失客户边界2项后24/24，完整Java511/511、注入8/8、离线审计74/74。当前真库98,207笔有效订单全属会员，100%不是非会员分母验证证据；未跑新模型评分，未审核其余23项指标。下面保留历史已修复清单。

最新专项：[2026-11-16 SQL 输出边界修复](https://github.com/xunqian99/Text2SQL-agent/blob/f3f9b2d5aa4ce3cf2a1fc53dc9509e9952058156/docs/SQL_EXTRACTION_20261116.md)，修复孤立围栏残留与按代码块/空行有损截取的问题；Java 401/401、63/63 固定边界契约、Gold 200/200。未重跑真实模型。下文保留历史体检记录，不代表当前项目整体达标；P95 与独立盲测仍有缺口。

> 时间：2026-10-31。背景：项目功能已完成、评估数字已达标，但当次做了一次
> **"假设它有问题"的全面体检**——单元测试、连真库的集成测试、干跑评估、
> 真实模型评估复跑四条线同时跑，专门找"平时看不出来"的问题。
>
> 结论：**功能和数字是对的，但存在 24 处缺陷**，其中 3 处是安全绕过、
> 1 处是"功能整体失效但只写 WARN"、1 处是"配置开关反向污染读路径"。
> 全部已修复并补了回归测试（测试数 248 → 269）。

## 一、安全类（3 处，均可实际利用）

| # | 问题 | 影响 | 根因 | 修法 |
|---|---|---|---|---|
| 1 | `pg_catalog.pg_sleep(60)` 绕过函数黑名单 | 可让查询挂住 10s 超时；`pg_catalog.pg_read_file('/etc/passwd')` 可读服务器文件 | 黑名单里只有裸名 `pg_sleep`，而 JSqlParser 的 `getName()` 会带上 schema 前缀，直接比对必然不等 | 函数名归一化：小写 → 取最后一个 `.` 之后 → 去首尾双引号 |
| 2 | `"pg_sleep"(60)` 绕过黑名单 | 同上，加一对引号即可 | 引号标识符同上 | 同上（同一条归一化逻辑覆盖） |
| 3 | `INSPECT_COLUMN(表.列)` 拼 SQL 后直接执行、不过校验器 | 表白名单/函数黑名单/单语句限制同时失效 | 五个侦察工具里，只有这一个既拼接又没走 `SqlValidator` | 表名、列名先在 catalog 里命中，再用**规范名**回填拼 SQL |

> 修法验证：先往对抗用例里加 `pg_catalog.pg_sleep`、`pg_catalog.pg_read_file`、
> `"pg_sleep"` 三条，**测试先红**，再改代码转绿。都是实测出来的洞，不是推测。

## 二、正确性类（8 处）

| # | 问题 | 影响 | 修法 |
|---|---|---|---|
| 4 | 结果**永远不标截断**（`truncated` 恒 false） | 超过 200 行仍报"没截断"，调用方以为拿全了 | 校验层补 `LIMIT maxRows+1`，执行层多取一行判截断后丢弃 |
| 5 | 缓存指纹漏了 join 提示/列剪枝/few-shot/数据画像/外键/工具侦察/max-rows | 改了配置仍命中旧 SQL，消融实验数字失真 | 指纹补齐所有影响生成结果的开关 |
| 6 | `[FINAL_SQL]` 后的解释文字被整段当 SQL | 报 `PARSE_ERROR`，被误归因为"模型写错 SQL" | 走 `SqlExtractor` 清洗；抽不出 SQL 就继续下一轮而不是失败 |
| 7 | 会话历史用"先 DELETE 再 INSERT" | 复用同一 `sessionId` 时，上一段已落库历史被整段删除且无告警 | 查已有最大轮次号 → 追加编号 |
| 8 | 多轮改写那次模型调用的 token/延迟不入账 | 每轮少算一整次调用，报告成本与账单对不上 | 改写返回 `(问题, 调用记录, 耗时)`，编排层合并入账 |
| 9 | `gold_sql` 跑不通的条目被算作"模型答错" | 准确率被与模型无关的因素拉低，失败列表归因错 | 加 `goldBroken` 标记，从准确率/分层/召回统计中剔除并单独报数 |
| 10 | 比率越界规则扫描**所有列** | 「各州订单占比」里 `order_count=40000` 被判越界 → 触发重试 → 重试结果反而覆盖正确答案 | 只检查列名像比率的列（rate/ratio/pct/percent/占比/比例/率），认不出就不判 |
| 11 | 评估集必填字段不校验 | YAML 把 `gold_sql` 写成 `goldSql` 会被静默忽略 → 跑到中途 NPE、报告不落盘 | 加载时校验 `id/question/gold_sql`，启动即报错并指出文件名+第几条 |

## 三、稳定性 / 并发 / 性能（6 处）

| # | 问题 | 影响 | 修法 |
|---|---|---|---|
| 12 | BYOK 客户端池是**无界** Map，键来自请求头 | 每次换一个 Key 就新建客户端永久驻留 → 无需鉴权的内存 DoS | 改 LRU，上限 32 |
| 13 | 会话缓存无上限，且"先建会话后生成" | 失败请求也占位，30 分钟内可堆任意多会话 | LRU 上限 1000；`sessionId` 加 `@Size(64)` + `@Pattern` |
| 14 | 缓存 `get()` 在锁内做数据库网络 I/O | 一次慢的 L2 查询把所有缓存读写串行化 | 查 L2 移到锁外，只把回填放回锁内 |
| 15 | 调用日志 `record()` 整个方法 `synchronized` 且锁内写库 | 所有并发请求在日志点排队 | 只锁文件写+计数，数据库写入移出锁 |
| 16 | 持久化连接用 `DriverManagerDataSource`，不池化 | 每次操作新建物理连接，并发稍高顶爆 `max_connections` | 改共享 Hikari 小池（上限 4），仍不进 Spring 容器 |
| 17 | 评估逐条无异常隔离 | 一条脏数据能让跑了几十上百条、花过钱的评估无报告退出 | 每条 try/catch，记一条内部错误继续 |

## 四、只有连真库才会暴露（4 处）

| # | 问题 | 影响 | 根因 | 修法 |
|---|---|---|---|---|
| 18 | **会话持久化功能整体失效** | 开了 `persistence` 后历史一条都没进库，唯一线索是一条 WARN | 建表脚本没建这两张表；应用想运行时 `CREATE TABLE` 兜底，但 `text2sql_rw` 按最小权限**没有 CREATE 权限** | 脚本补两张会话表+索引+授权；应用改成先 `to_regclass` 探测、缺表才兜底、失败给出"去跑哪个脚本" |
| 19 | 开启持久化后**业务表从 37 变 39** | 接口 `schemaTableCount` 漂移、简历口径对不上；模型看到 `semantic_cache`/`llm_call_log` 被污染 | `DatabaseSchemaReader` 只排除了 `schema_chunks` | 加内部表黑名单，外键一并过滤 |
| 20 | 主键靠**列名猜**，猜不到就裁掉 | `support_tickets.ticket_id` 被当普通列裁掉 → 这张表彻底 join 不出去 | `isPrimaryKeyCandidate` 只认 `id`/`<表名>_id`/去复数 `_id` | 改读 `pg_catalog` 真实主键。（注意：`information_schema.table_constraints` 对只读非属主用户**查不到**，会白读） |
| 21 | 外键列只在"对端是核心目标表"时保留 | 桥接表（`order_items`）的外键被裁，join 通道断掉 | 判断用的是 `targetTableNames` 而非"本次选中的表" | 改为"对端在本次选中表集合内" |
| 22 | 度量列被误裁 | 问"佣金合计""数量合计"，`commission_amount`/`quantity` 被裁 → 模型只能猜列名 | 中文提问 + 英文列名，词典未收录该别名 | 问题含度量措辞时保留**数值类型**列（文本/时间列不放宽） |

## 五、工程与文档（2 处）

| # | 问题 | 修法 |
|---|---|---|
| 23 | `mvn test` 裸跑会因 Mockito 自附加失败（59 个 Error） | 把 `-Djdk.attach.allowAttachSelf=true` 固化进 `pom.xml` 的 surefire |
| 24 | README 启动命令缺 `--spring.profiles.active=local`，照文档跑必然 503 | 文档写清 Key 的两个来源与 503 语义 |

## 六、顺带修掉的边界问题

- `SessionStore.cleanExpired` 用严格 `<`：超时为 0 时"恰好落在阈值上"的会话漏淘汰
  （既是测试 flake 的根因，也是真实的边界 bug）→ 改 `!isAfter`。
- `ColumnPruner` 同一方法里两套 null 语义（先判空、后面又直接用原值）→ 统一收敛。
- `ColumnPruner` 日志占位符写成 `{:.1f}`，SLF4J 不认 → 压缩率数字永远打不出来。

## 七、验证方式

| 手段 | 结果 |
|---|---|
| `mvn test` | **269 项全绿**（原 248 + 新增 21 条回归） |
| 连真库集成测试 | 4 条执行层 + 3 条 schema + 2 条列剪枝，无库时自动跳过 |
| 干跑评估（全量 200 条） | 默认配置 **200/200**；检索+剪枝全开 **194/200** |
| 真实模型评估复跑 | **85/100**（历史 84/100），token 与 P95 均略降 |
| 手工端到端 | `/api/health`=37 张表、会话落库不覆盖历史、只读账号写不进、澄清与 BYOK 路径均符合预期 |

## 八、面试怎么讲（最有价值的三个点）

1. **"兜底路径也必须被验证"**：会话持久化那段代码只在异常分支执行、平时看不见，
   于是长期处于不可用状态；跑过几十轮评估都没发现，因为它只写 WARN。
   → 这类缺陷的检测方法是**主动制造它触发的场景**，而不是等线上报错。
2. **"先证伪自己的假设"**：干跑让我以为瓶颈是"检索漏表"，真实评估显示 15 条失败
   全是 `SUCCESS`（SQL 跑通、结果口径不符）。假设被推翻后，我没有去盲目放大召回
   （实测 top-k 8→10、hops 1→2 都一条没救回来），只修了真正影响结果的列剪枝。
3. **"别用修改标准答案让系统变好看"**：有 6 条失败查明是 gold SQL 里写了无关 join
   （4 条悬空行数为 0、2 条会过滤掉 775 个无明细订单）。我没有改 gold，
   因为那会让 47%→52%→62%→71%→84% 这条曲线失去可比性——只把它记录成评估集缺陷。

## 九、2026-11-08 补充：CTE 数据修改 / FROM 表函数（H2/H4）

- 实测绕过：`WITH x AS (DELETE FROM orders RETURNING *) SELECT * FROM x` 的最外层是 `PlainSelect`，只判 `instanceof Select` 会放行；`SELECT * FROM dblink(...)` / `pg_ls_dir(...)` 走 `FromItemVisitor`，函数黑名单覆盖不到。
- 修法：`SqlValidator.collectCteAndFromViolations` 检查 `WithItem.getStatement()`（避免 DML CTE 的 `ClassCastException`）与 FROM 的 `TableFunction`；`ToolExecutor.CHECK_JOIN` 强制 `表.列 = 表.列` 并校验真实列。
- 回归：新增 6 条对抗用例，`AdversarialSqlTest` 47 → 53；`mvn test` 280/0/0/0；dry-run 200/200。

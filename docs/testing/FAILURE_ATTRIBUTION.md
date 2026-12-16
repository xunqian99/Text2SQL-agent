# 失败归因（错在哪一层）

最新单轮失败见[冻结候选基线](../archive/evaluation/HOLDOUT_RESULTS_20261116.md)：开发集34条（4条澄清、30条结果不匹配），候选集13条（均执行成功但结果不匹配）。新增证据暴露上下文漏表导致UNKNOWN_TABLE后删条件、输出格式/枚举/关联口径偏离，以及退款数量作为分组维度引发结果检查误报；逐题完整语义归因仍未完成。此轮未改题目、Gold或评分器，不与旧eval失败集合混用。

最新失败集合与实际纠错证据见 [2026-11-16 四配置三轮归档](../archive/experiments/ABLATION_RESULTS_20261116.md)。下文是历史人工分析，不代表当前失败题集合；自动细分字段/Join/口径错误仍未完成。历史 Gold 争议也不能当作删除当前失败或覆盖冻结基准的理由。

> 数据源：`reports/eval-20261108-210214.json`（第一次）、`reports/eval-20261108-212550.json`（第二次）、`reports/eval-20261108-221405.json`（第三次）与 `_archive/20261108-205341/reports/eval-20261008-185229.json`（历史 84%，本地归档）的 `failures` + `data/eval/T*.yaml` 的 `gold_sql`。
> 依据保存的请求证据，区分检索、生成、校验、执行和评分阶段的失败。

## 2026-11-08 第一次（15 条）

数据源：`reports/eval-20261108-210214.json`。15 条失败全部 `SUCCESS`，检索类 0 条；与 2026-10-31 的 85% 复跑相比 **13/15 重合**，新增 T3-016、T5-012，上一轮 T2-037、T5-016 本轮通过。

| 层 | 数量 | ID |
|---|---:|---|
| 输出列/结果形状 | 7 | T2-015、T2-019、T3-012、T4-017、T4-024、T5-003、T5-018 |
| 聚合去重口径 | 2 | T4-013、T5-009 |
| 时间/业务口径 | 1 | T3-018（shipments 发货-送达 vs orders 下单-签收） |
| 度量列/过滤 | 1 | T4-035（price vs payment_value，且缺 HAVING ≥2） |
| 数值精度 | 1 | T2-004（ROUND 2 vs 4） |
| 输出格式 | 1 | T3-016（DOW 整数 vs FMDay 文本） |
| join 类型/过滤 | 1 | T5-012（INNER JOIN vs LEFT JOIN，会员覆盖口径不同） |
| gold 多余 join | 1 | T5-007（gold 多 join members/member_levels，模型未 join，结果被过滤） |

**结论不变**：15 条没有一条是表检索错误；瓶颈仍在输出列形状（7 条）与口径约定。T5-018 的不完整召回（漏 `order_items`）不是被检索拦下，而是 gold 的 inner join 过滤了 775 条无明细订单；模型没 join 反而更接近题意——这类 gold 缺陷应单独登记，不能通过改写 gold 抬高历史 SQL 执行准确率。

## 2026-11-08 第二次（14 条）

数据源：`reports/eval-20261108-212550.json`。14 条全部 `SUCCESS`，检索类 0 条；与第一次 15 条相比 **12 条重合**，第一次独有 T3-016、T4-024、T5-007，第二次独有 T2-037、T6-002。

| 层 | 数量 | ID |
|---|---:|---|
| 输出列/结果形状 | 6 | T2-015、T2-019、T3-012、T4-017、T5-003、T5-018 |
| 聚合去重口径 | 2 | T4-013、T5-009 |
| 时间/业务口径 | 1 | T3-018 |
| 度量列/过滤 | 1 | T4-035 |
| 数值精度 | 1 | T2-004 |
| join 类型/过滤 | 2 | T5-012、T6-002（INNER vs LEFT JOIN，客单价分母不同） |
| gold 口径缺陷 | 1 | T2-037（gold 把「订单数」写成 customers 的 COUNT(*)，模型按 orders 计数反而更贴题意） |

## 2026-11-08 第三次（16 条）

数据源：`reports/eval-20261108-221405.json`。16 条全部 `SUCCESS`，检索类 0 条；与第一次 15 条 **14 条重合**，第三次独有 T5-016、T6-002，第一次独有 T3-016；与第二次 14 条 **13 条重合**，第三次独有 T4-024、T5-007、T5-016，第二次独有 T2-037。

| 层 | 数量 | ID |
|---|---:|---|
| 输出列/结果形状 | 7 | T2-015、T2-019、T3-012、T4-017、T4-024、T5-003、T5-018 |
| 聚合去重口径 | 2 | T4-013、T5-009 |
| 时间/业务口径 | 2 | T3-018、T5-016（退款明细额 vs 退款单额） |
| 度量列/过滤 | 1 | T4-035 |
| 数值精度 | 1 | T2-004 |
| join 类型/过滤 | 2 | T5-012、T6-002（INNER vs LEFT JOIN） |
| gold 多余 join | 1 | T5-007（gold 多 join members/member_levels） |

## 历史 84% 那轮的 16 条

16 条失败**没有一条**是表检索错误（检索全召回率 98%、平均 99.55%）。
它们的分布是：

| 层 | 数量 | 典型 |
|---|---|---|
| **输出列/结果形状** | 7 | 输出 id 还是 name、多一列少一列、行/列转置 |
| **过滤条件** | 2 | 凭空加 status、错选 WHERE |
| **聚合函数** | 3 | COUNT(*) vs COUNT(DISTINCT)、有无 HAVING |
| **业务口径/时间窗** | 3 | 增长量 vs 增长率、配送时长口径、退款额列 |
| **数值精度** | 1 | ROUND(4) vs ROUND(2) |

**关键洞察**：这说明系统真正的瓶颈不在"检索"（检索已经很好），
而在**"模型与 gold 的结果形状约定不一致"**——这恰恰是 prompt 规则该管、
却没管好的部分。

## 逐条归因

### 1. 输出列/结果形状（7 条）——最大类

| ID | 问题 | gold | 生成 | 差在哪 |
|---|---|---|---|---|
| T2-015 | 每个会员等级的平均积分 | `level_id` | `level_name` | 输出 id 还是 name；模型多 join 了 member_levels 取显示名 |
| T2-019 | 每个活动的预算总额 | `campaign_id, budget` | `campaign_name, SUM(budget)` | campaigns 本身一行一活动，gold 不聚合；模型输出 name |
| T4-017 | 每个会员等级的订单数 | `m.level_id, COUNT(*)` | `ml.level_name, COUNT(DISTINCT)` | id vs name + 聚合函数双重差异 |
| T5-003 | 英文类目退款金额前15 | `category, refund_cnt, refund_amt`（3列） | `category, refund_amt`（2列） | 模型漏了 refunds 表，少了 refund_cnt 列 |
| T5-018 | 收货州 vs 登记州一致性 | 按 (addr_state, customer_state) **成对**出行 | 按 customer_state 分 same/diff **两列** | 输出形状完全不同（行↔列转置） |
| T6-013 | 优惠券 GMV/折扣率 | 直接 join 后 SUM | 先按 order 预聚合再 join | 见"折扣放大" |
| T3-012 | 2018 vs 2017 增长 | `y2017, y2018, yoy_change` | `orders_2017, orders_2018, growth_rate` | 列名 + 增长量 vs 增长率 |

### 2. 过滤条件（2 条）

| ID | 问题 | gold | 生成 | 差在哪 |
|---|---|---|---|---|
| T2-033 | 结算净额合计 | `SUM(net_amount)` 无过滤 | `SUM(net_amount) WHERE status = 3` | 模型凭空加 `status = 3` 过滤 |
| T6-006 | 已送达订单准时率 | `WHERE order_delivered_customer_date IS NOT NULL` | `WHERE order_status = 'delivered'` | 分母口径不同（两种"已送达"定义） |

### 3. 聚合函数（3 条）

| ID | 问题 | gold | 生成 | 差在哪 |
|---|---|---|---|---|
| T4-013 | 差评订单各州多少笔 | `COUNT(*)` | `COUNT(DISTINCT o.order_id)` | 评价表一单多评时，两者不同 |
| T4-017 | 每等级订单数 | `COUNT(*)` | `COUNT(DISTINCT o.order_id)` | 同上 |
| T5-009 | 低库存商品按仓库/区域/品牌 | `COUNT(*)` | `COUNT(DISTINCT i.product_id)` | 一商品多仓库时不同 |

### 4. 业务口径/时间窗（3 条）

| ID | 问题 | gold | 生成 | 差在哪 |
|---|---|---|---|---|
| T3-012 | 同比增长了多少 | `cur.cnt - prev.cnt`（增长**量**） | 百分比增长率 | 绝对量 vs 比率，语义不同 |
| T3-018 | 每个州平均配送时长 | `order_delivered_customer_date - order_purchase_timestamp`（orders 表） | `delivered_at - shipped_at`（shipments 表） | **时间窗口径不同**，见下方"规则冲突" |
| T5-016 | 按类目和原因统计退款 | `SUM(ri.refund_value)` | `SUM(r.refund_amount)` | 退款**明细**额 vs 退款**单**额，且多 join 了 orders |

### 5. 数值精度（1 条）

| ID | 问题 | gold | 生成 | 差在哪 |
|---|---|---|---|---|
| T2-004 | 平均每个订单多少条明细 | `ROUND(AVG(cnt), 4)` | `ROUND(AVG(item_cnt), 2)` | 逻辑完全相同，只差 **4 位 vs 2 位小数** |

## 两大"规则帮倒忙"的硬证据

两个案例都显示，
**某些规则与参考答案的约定冲突，导致严格评分下降**。

### 冲突一：Prompt 规则 12（统一两位小数）

- 规则原文：`其余一般金额、单价、平均值，统一用 ROUND(表达式, 2) 保留两位小数`
- T2-004 的 gold 用的是 `ROUND(..., 4)`
- 结果：模型严格照规则写成 2 位，与 gold 的 4 位小数不等 → **被判错**
- 说明：prompt 里的数值精度规则不能一刀切，需要按指标分别约定。

### 冲突二：Prompt 规则 16（配送时长用 shipments）

- 规则原文：`查询承运商配送时长时，直接使用 shipments 表的 (delivered_at - shipped_at)，无需关联轨迹表`
- T3-018 的 gold 用的是 `orders` 表的 `order_delivered_customer_date - order_purchase_timestamp`
- 结果：模型照规则选了 shipments 口径，与 gold 的 orders 口径不等 → **被判错**
- 说明：规则 16 的前提是"承运商配送时长"，但 gold 定义的"配送时长"是
  "下单到送达"。**"配送"一词在两个口径间歧义**，规则把模型带偏了。

### 冲突三（附带发现）：gold 自身有已知缺陷

- T6-013 的 gold 注释里明确写着：
  `注意 coupon_usages 与 order_items 是一对多，SUM(discount_amount) 会被放大`
- 生成的 SQL 恰恰**先按 order 预聚合**避免了放大，数学上更正确
- SQL 执行准确率采用**结果集比对**，模型"更对的答案"被 gold 的"有缺陷的答案"判错
- 结论：**结果集比对会把 gold 的口径缺陷固化为标准答案**。
  这是评估方法本身的局限，不是模型的错。

### 冲突四（2026-10-31 新增）：gold 里存在"不产出列"的 join

用干跑（dry-run 把 gold SQL 当成模型输出喂进链路）跑全量 200 条时，
有 6 条 T5 题卡在校验层，报的都是 `UNKNOWN_TABLE` / `UNKNOWN_COLUMN`。
逐条查数据后可以分成两类：

**A. join 完全不影响结果（4 条）**——被 join 的表一张列都没被 SELECT/GROUP BY 用到，
且外键悬空行数为 0，所以加不加这个 join，结果集完全一样：

| ID | gold 里多余的 join | 悬空行数 | 结论 |
|---|---|---:|---|
| T5-007 | `members` / `member_levels` | 0 | 对结果无影响 |
| T5-011 | `customers` | 0 | 对结果无影响 |
| T5-017 | `members` / `member_levels` | 0 | 对结果无影响 |
| T5-020 | `inventory` | 0 | 对结果无影响 |

**B. join 会当过滤器（2 条）**——`order_items` 的 inner join 会丢掉
**775 条没有明细的订单**，但题目问的是"物流轨迹按州分布"、"地址州一致性订单量"，
并没有要求"只算有商品的订单"：

| ID | 多余 join | 影响 |
|---|---|---|
| T5-015 | `JOIN order_items` | 排除 775 个无明细订单 |
| T5-018 | `JOIN order_items` | 同上 |

**这说明什么**：这 6 条不是检索/剪枝的缺陷，而是 **gold 里写了与问题无关的 join**。
真实链路里模型不会主动去 join 一张用不到的表，所以它们大概率不会在真实评估里出现——
干跑把它们暴露出来，是因为干跑会强行执行 gold SQL。

**为什么没有直接改 gold**：改 gold 会让历史数字（64%→71%→84% 这条曲线）失去可比性，
属于"用修改标准答案来让系统变好看"，是评估里最不能做的事。
正确做法是单独记一笔，等下一次**整体重跑评估集**时一起修正。

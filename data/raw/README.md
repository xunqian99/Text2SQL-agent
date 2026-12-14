# 本机演示所需的 Olist 数据

仓库不分发原始 CSV。使用已有的完整数据库时可以直接[配置连接](../../docs/LOCAL_DEMO.md#2-配置应用连接)。新建数据库只需要 Olist 的 9 个 CSV，**不需要 BIRD Mini-Dev**。

## 下载和放置

下载 [Olist 巴西电商数据集](https://www.kaggle.com/datasets/olistbr/brazilian-ecommerce)，将文件直接解压到仓库根目录下的 `data/raw/olist/`。保留原文件名，避免多嵌套一层解压目录。

```text
data/raw/olist/
├── olist_customers_dataset.csv
├── olist_geolocation_dataset.csv
├── olist_order_items_dataset.csv
├── olist_order_payments_dataset.csv
├── olist_order_reviews_dataset.csv
├── olist_orders_dataset.csv
├── olist_products_dataset.csv
├── olist_sellers_dataset.csv
└── product_category_name_translation.csv
```

在仓库根目录运行以下 PowerShell 命令，按[导入脚本](../schema/02_load_olist.sql)实际引用的文件名检查是否齐全。此检查只读取文件名，不连接数据库。

```powershell
$csvNames = Select-String -Path data/schema/02_load_olist.sql -Pattern "/data/olist/([^']+\.csv)" |
    ForEach-Object { $_.Matches[0].Groups[1].Value }
if ($csvNames.Count -ne 9) { throw '请检查导入脚本中的 CSV 路径' }
$missing = $csvNames | Where-Object { -not (Test-Path -LiteralPath "data/raw/olist/$_" -PathType Leaf) }
if ($missing) { throw "缺少文件 $($missing -join ', ')" }
Write-Output '已找到全部 9 个 CSV'
```

## 初始化与验证

启动 Docker Desktop 后按[本机演示与离线自检](../../docs/LOCAL_DEMO.md)准备 `pgvector/pgvector:pg16` 镜像并创建独立数据库。脚本将 CSV 只读挂载到容器的 `/data/olist/`。导入成功后，先运行不调用模型的参考 SQL 自检。

**已有数据的库不要执行 `scripts/rebuild_db.ps1`。** 该脚本会删除并重建表，不能用于检查 CSV 是否齐全。若只想核对旧版 Compose 演示库的行数，可对相应容器运行[行数检查脚本](../../scripts/check_counts.sql)。

## 可选的外部评测数据

[BIRD Mini-Dev](https://bird-bench.github.io/) 仅供另行研究。可将 `bird_minidev.zip` 放在 `data/raw/`。本项目的 Olist 初始化和 200 题自检均不读取该压缩包。

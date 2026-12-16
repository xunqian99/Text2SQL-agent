# Security Policy

## 这个项目保护什么

Text2SQL Agent 的安全边界是**只读、不可写、资源可控**：

- JSqlParser AST 白名单：只允许单条 `SELECT`，表/列白名单，危险函数黑名单；
- PostgreSQL 只读账号 `text2sql_ro`：物理层拒绝 INSERT/UPDATE/DELETE/DDL；
- 10 秒查询超时 + 200 行结果上限 + LIMIT 改写；
- 53 条对抗用例覆盖写操作、多语句、危险函数、系统目录、列越权等已知攻击面（47 原有 + 6 新增：CTE 数据修改 / FROM 表函数）。

## 报告漏洞

请不要在公开 Issue 里贴可复现的攻击 SQL。

优先使用 GitHub 仓库 **Security → Advisories → Report a vulnerability** 私密报告，并附上：

- 影响版本 / commit；
- 最小复现 SQL；
- 实际影响（读到数据 / 绕过校验 / 资源耗尽）；
- 你期望的修复方向（可选）。

如果 Security Advisories 不可用，请通过仓库主页留下的联系方式私下联系维护者。

## 已知边界（不是漏洞，但上线前必须处理）

- **认证按运行模式区分**：普通demo/baseline默认无认证；本机protected模式已有单用户认证，详见[入口保护](docs/archive/demo/ACCESS_CONTROL_20261117.md)。没有多租户隔离，仍是单租户、单只读业务账号。
- **没有行级/列级数据权限（RLS）**：合法 `SELECT` 仍可能读到不该读的行或列。
- **资源控制按运行模式区分**：protected已有共享速率桶、HTTP并发闸门和[持久化费用预留](docs/archive/demo/COST_QUOTA_20261117.md)，费用按配置单价估算，不能承诺供应商账单硬封顶；普通demo/baseline默认不开启上述入口保护。远程TLS、代理及实际部署未验收，不应直接暴露公网。
- **语义错误不属于安全漏洞**：SQL 合法、执行成功但业务口径不对，属于准确率问题，不是注入。
- **提示注入**：用户问题可能诱导模型生成越权 SQL；当前靠 AST + 只读账号兜底，不保证语义上不泄露合法表里的数据。

## 不在范围内

- 需要物理访问服务器、数据库超级用户权限的攻击；
- 第三方模型/数据库服务本身的漏洞；
- 社会工程、钓鱼、物理入侵。

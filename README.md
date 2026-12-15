# 医院挂号系统

《软件系统综合设计》课程设计 · 4 人小组 · 2 周开发周期

患者可以注册账号、选择可预约的医生排班和号源，在「我的挂号」中模拟缴费或退号。医生在「门诊接诊」查看本人排班并确认就诊。管理员维护账号、排班和统计报表。系统保留院内代办流程和历史单据。

**JDK 26** · **Swing + FlatLaf 3.8（FlatMac 浅色主题）** · **JDBC** · **openGauss / MySQL 8.4**

[快速开始](#快速开始) · [演示账号](#演示账号) · [功能与权限](#功能与权限) · [数据库脚本](#数据库脚本) · [开发与验收](#开发与验收)

![患者端预约挂号，按科室选择有余号的排班](docs/images/patient.png)

<details>
<summary>查看登录页、管理员概览与用户管理</summary>

![登录与患者注册入口](docs/images/login.png)
![管理员门诊概览](docs/images/overview.png)
![管理员可修改账号角色和关联档案](docs/images/users.png)

</details>

## 快速开始

### 1. 打开工程

用 IntelliJ IDEA 打开仓库根目录。项目不使用 Maven 或 Gradle，依赖已随仓库提供。

1. 在 **File → Project Structure** 中选择 **JDK 26**（最低 JDK 21；JDK 17 缺少 `List.getFirst` 无法编译），项目编码使用 UTF-8。
2. 将 `src/` 标记为 **Sources Root**，在 **Libraries** 中将 [lib/](lib/) 下的 `flatlaf-3.8.jar`、`opengauss-jdbc-5.1.0-og.jar` 和 `mysql-connector-j-8.4.0.jar` 添加到当前模块。
3. 将运行配置的工作目录设为仓库根目录，主类为 [`hospital.App`](src/hospital/App.java)。

### 2. 连接共享数据库（openGauss / MySQL）

组员接入已升级的共享库后可直接运行。**旧版 v1.2 数据库**由维护者按[数据库脚本](#数据库脚本)执行一次对应的 07 增量升级。已含 `sys_user.patient_id` 的库不用重复执行。openGauss 与 MySQL 8.4 是两个独立库，数据互不同步。

首次运行时，将组内提供的 `db.properties` 放在项目根目录，或按下表复制模板并填写 `url`、`user`、`password`。程序也兼容 `src/db.properties`。登录页只提供登录和患者注册，日常连接配置由内置 `admin` 登录后管理。请勿将真实配置提交到 Git 或打入公开压缩包。

| 配置项 | openGauss（默认共享库） | MySQL 8.4（独立兼容库） |
|---|---|---|
| 配置文件 | `db.properties`（模板：[db.properties.template](config/db.properties.template)） | `db-mysql.properties`（模板：[db-mysql.properties.template](config/db-mysql.properties.template)） |
| 驱动类 | `org.opengauss.Driver` | `com.mysql.cj.jdbc.Driver` |
| JDBC 地址格式 | `jdbc:opengauss://主机:端口/hospital?sslmode=require` | `jdbc:mysql://主机:端口/hospital?sslMode=REQUIRED&serverTimezone=Asia/Shanghai` |
| 启动配置 | 根目录 `db.properties` → `src/db.properties` → classpath `/db.properties` | 可选用 `-Dhospital.config=db-mysql.properties` 指定已准备好的文件，或使用发行包的 MySQL 启动脚本 |

- **共享联调注意**：若云端服务器开启了安全组/防火墙白名单，需放行组员访问对应数据库端口；使用本机全局代理或 TUN 模式连接云端 MySQL 出现超时时，可关闭代理或在配置中绑定本机直连网卡（见模板说明）。
- **TLS 证书校验**：演示模式可使用 `sslmode=require` / `sslMode=REQUIRED` 加密传输；需要校验服务端证书身份时，按模板改用 `verify-ca` / `verify-full` 并指定 `sslrootcert`。

### 3. 启动与试用

运行 `hospital.App`，点击「注册患者账号」填写用户名、密码、就诊人姓名和电话。登录后，选择科室、可预约排班和号源，确认后进入「我的挂号」。选中单据即可模拟缴费，填写原因后可退号。课程演示不涉及真实资金。已有患者档案请由管理员核验后绑定。详见[使用与演示指南](docs/使用与演示指南.md)。

<details>
<summary>不使用 IDEA：用 Windows PowerShell 编译运行或构建零凭据组员包</summary>

```powershell
# 方式一：直接编译并运行（确保工作目录已有 db.properties）
$build = (New-Item -ItemType Directory -Force -Path 'out/classes').FullName
$files = (Get-ChildItem 'src/hospital' -Recurse -Filter '*.java').FullName
javac -encoding UTF-8 -cp 'lib/*' -d $build $files
Copy-Item 'src/hospital/assets' -Destination "$build/hospital/assets" -Recurse -Force
if ($LASTEXITCODE -eq 0) { java -cp "$build;lib/*" hospital.App }

# 方式二：构建可双击启动的零凭据组员压缩包（输出到 dist/，自动排除真实 .properties）
powershell -ExecutionPolicy Bypass -File scripts/build.ps1
```

导出可运行 JAR 或分发组员包时，`lib/` 下的依赖必须随包提供。真实 `db.properties` / `db-mysql.properties` 仅通过私密渠道单独发给组员并放在启动脚本同目录，不要打包进 JAR 或 ZIP。

</details>

## 演示账号

初始化脚本创建 4 个院内教学账号，**初始密码均为 `123456`**。患者自行设置密码。修改后以当前库为准。账号密码以 SHA-256 摘要保存在 `sys_user.pwd_hash`。

| 角色 | 用户名 | 侧栏入口 |
|---|---|---|
| 患者 | 首次使用自行注册，无预设患者账号 | 预约挂号、我的挂号，共 2 项 |
| 管理员 | `admin` | 门诊概览、4 项基础资料、2 项排班号源、4 项挂号收费、统计报表，共 12 项 |
| 医生 | `doctor1`（张明远） | 门诊接诊，查看本人队列并确认就诊 |
| 院内代办 | `guahao`、`guahao2` | 患者管理、挂号、退号、收费、日结汇总，共 5 项 |

原「挂号员」账号沿用数据库角色值，界面显示为「院内代办」。四种统计汇总为「统计报表」页的四个标签。医生接诊仅对医生账号开放。

## 功能与权限

### 门诊概览

管理员进入概览页或点击「刷新」时，系统在后台线程异步查询当日数据并复用连接池，避免远端数据库握手阻塞界面。首页展示四项核心指标、停诊待退提醒、科室挂号热度前五名、全院号源饱和度及今日最近挂号，可直接快捷跳转办理挂号或处理停诊待退单。

| 指标 | 统计口径 |
|---|---|
| 今日挂号 | 今天创建的挂号单，含已退号单；预约明天的号也计入今天 |
| 今日出诊号源 | 出诊日期为今天的全部号源，含停用号源。饱和度 = 已预约数 ÷ 放号总数 |
| 今日退号笔数 | 今天办理退号的挂号单笔数，同时展示当日退号率；已收费单退号同步记入退款 |
| 今日净收入 | 今天的收款金额减去今天的退款金额，与「日结汇总」一致 |

### 账号、数据源与本机设置

- **患者注册**时用户名上限为 30 个 UTF-8 字节，密码至少 6 位。系统在同一事务中创建档案与已启用的患者账号。证件号选填，已建档的证件号不能自动绑定。患者只能查看和操作本人档案下的挂号单。
- **管理员绑定已有档案**时，先在「患者管理」核验就诊人及档案编号，再进入「用户管理 → 新增用户」或选中账号点击「修改角色」，选择「患者」并核对姓名和编号。每份档案限绑一个账号，医生角色必须关联医生。切换角色会解除旧关联，保留历史单据。内置 `admin` 和当前登录账号的角色受保护，修改后请目标用户重新登录。
- **修改密码**：登录后点击右上角「修改密码」，输入当前密码和两次新密码。新密码至少 6 位，且不能与当前密码相同。成功后自动退出，需重新登录。管理员还可在「用户管理」重置其他账号的密码。内置 `admin` 只能通过「修改密码」验证当前密码后改密。
- **数据库配置**：仅用户名为 `admin` 且处于启用状态的管理员可见。可「测试连接」或「验证并保存」；更改地址或数据库用户名时，必须重新输入数据库密码。保存只修改本机配置，重启后生效。两库数据不会自动迁移。若原配置错误导致无法登录，请手动修正本地文件。

### 课程功能清单

下表沿用 [需求一页纸](docs/01_需求一页纸.md) 的 22 个功能编号。概览、患者自助预约、分页检索与账号扩展不另行编号。

| 模块 | 功能 |
|---|---|
| 基础资料与权限 | F01 患者建档 · F02 患者查询与修改 · F03 科室维护 · F04 医生维护 · F21 登录与权限 · F22 用户管理 |
| 排班号源 | F05 排班生成 · F06 号源生成与停诊 · F07 排班查询 |
| 挂号收费 | F08 挂号 · F09 挂号费计算 · F10 挂号单查询 · F11 退号 · F12 号源回滚 · F13 收费登记 · F14 日结汇总 |
| 医生工作 | F15 医生工作台 · F16 就诊确认 |
| 统计报表 | F17 挂号量统计 · F18 号源使用率 · F19 退号率 · F20 收入统计 |

## 数据库脚本

适用环境：
- **openGauss（默认）**：openGauss Lite 5.0.3（GaussDB Kernel，`server_version` 报 9.2.4），`ENCODING=UTF8`、`LC_COLLATE=C`、`DBCOMPATIBILITY=A`，8 张业务表均在 `public` 模式下。
- **MySQL 8.4（兼容）**：`utf8mb4` 字符集、InnoDB 引擎，使用独立兼容脚本初始化，与 openGauss 共用同一套 8 表业务模型。

> [!WARNING]
> `01_schema.sql` 与 `01_schema_mysql.sql` 会删除并重建 8 张表，**只用于新库或明确要重置的独立测试库**。严禁在团队共享库上执行，也不要单独重跑 `02_data*.sql`，否则会破坏共享数据或触发唯一约束冲突。

| 目标 | 按顺序执行 |
|---|---|
| 新建或重置 openGauss 独立演示库 | [01 建表](sql/01_schema.sql) → [02 初始化演示数据](sql/02_data.sql) → [04 核对](sql/04_verify.sql) |
| 新建或重置 MySQL 8.4 独立演示库 | [01 MySQL 建表](sql/01_schema_mysql.sql) → [02 MySQL 初始化数据](sql/02_data_mysql.sql) |
| 从 openGauss v1.0 保留数据升级 | [03 升至 v1.1](sql/03_upgrade.sql) → [05 升至 v1.2](sql/05_upgrade_v1_2.sql) → [07 患者账号](sql/07_upgrade_patient_accounts.sql) → [04 核对](sql/04_verify.sql) |
| 从 openGauss v1.1 保留数据升级 | [05 升至 v1.2](sql/05_upgrade_v1_2.sql) → [07 患者账号](sql/07_upgrade_patient_accounts.sql) → [04 核对](sql/04_verify.sql) |
| 已有 openGauss v1.2 库 | 执行一次 [07 患者账号升级](sql/07_upgrade_patient_accounts.sql)，再用 [04 核对](sql/04_verify.sql) 检查一致性 |
| 已有 MySQL 8.4 v1.2 库 | 执行一次 [07 MySQL 患者账号升级](sql/07_upgrade_patient_accounts_mysql.sql)，DDL 自动提交 |
| 演示数据日期已过 | 仅在已导入 02 的 v1.2 教学演示库执行 [06 补充演示数据](sql/06_demo_refresh.sql) → [04 核对](sql/04_verify.sql) |

- **初始化**：02 按数据库当天造数，包含 10 个科室、40 位医生、300 位患者、60 个排班、1,800 个号源、1,000 张挂号单及对应收费记录、4 个账号。
- **升级**：先退出旧客户端并备份，使用 [upgrade_baseline.sql](tools/验收/upgrade_baseline.sql) 对比升级前后的行数与金额。03、05、07 是一次性脚本，不要在新库重复执行。04 的四项 `failures` 均应为 0。
- **补数据**：06 只补数据库今天、明天、后天缺失的示例排班，并为新增排班生成号源和示例单据，不覆盖已有排班。用 [demo_lookup.sql](tools/验收/demo_lookup.sql) 查找可演示的单据和号码。

## 关键业务规则

| 场景 | 处理方式 |
|---|---|
| 并发占号 | 每个号一条 `slot`，剩余号数实时统计「可挂」记录。事务内先锁定排班再条件更新号源，影响行数为 0 表示占号失败；有效单唯一约束（openGauss 部分唯一索引 / MySQL 生成列唯一约束）确保同一号源并发下零超卖 |
| 防重复提交与异步加载 | 远端查询与提交全部在后台线程执行，配合提交锁与按钮防抖，消除双击重复挂号/重复收费和界面假死 |
| 挂号截止 | 按客户端本地时间，当天上午号 12:00、下午号 18:00 截止。选号和提交双端校验 |
| 价格与科室 | 挂号单保留医生配置价和本单金额，管理员改价必填原因。排班保存当时科室，医生调科后旧排班暂停新挂号，历史报表归属不变 |
| 收费与就诊 | 正常排班的「已挂号」「已就诊」单均可收费，每单限一次。已退号不能收费；已就诊不能退号 |
| 停诊 | 未挂出的号源批量停用，已挂单不自动退号，禁止收费和确认就诊。到「退号 → 停诊待处理」办理 |
| 退号事务 | 仅今天或未来出诊的「已挂号」单可退。记录退号人、原因与时间，正常号源改回可挂，停诊号源改为停用，已收费则同步退费。任一步失败整体回滚 |
| 报表日期 | 挂号量、退号率按挂号日，号源使用率按出诊日。科室收入统计按收费日计算历史收款总额，跨日退款和净额查日结 |

## 开发与验收

```text
src/hospital/
├── App.java        启动入口：FlatMacLightLaf.setup() → UiTheme.apply()
├── assets/         登录主视觉、概览横幅与应用图标资源
├── ui/             登录、主窗口、账号与数据库配置对话框、会话
│   ├── common/     主题、异步加载器、分页栏、表格、日期控件与图标
│   └── module/     门诊概览、可视化双栏挂号台、业务面板及 dialog/
├── service/        业务校验、事务、挂号截止规则、数据库配置
├── dao/            原生 JDBC 与 PreparedStatement，双库方言适配与统计聚合
├── entity/         8 张表的实体，stat/ 下为统计结果对象
└── util/DBUtil.java 线程安全连接池、双库主键返回、配置切换与 TLS 状态评估
config/             db.properties.template / db-mysql.properties.template
scripts/            build.ps1（纯 Swing 零凭据组员包构建脚本）
tools/              只读云端校验（ReadOnlyCloudVerify）、隔离库双库验收（DualDbAcceptance）
```

按 `ui → service → dao → entity` 分层。界面不写 SQL、不直接创建 DAO。Service 获取连接并管理事务；DAO 的数据库方法以 `Connection` 为第一个参数，不自行连接、提交或回滚。以挂号为例：[RegisterPanel](src/hospital/ui/module/RegisterPanel.java) → [RegistrationService](src/hospital/service/RegistrationService.java) → [SlotDao](src/hospital/dao/SlotDao.java) 条件占号 → [RegistrationDao](src/hospital/dao/RegistrationDao.java) 写单并返回主键。

<details>
<summary>本项目的双库方言兼容约定（openGauss 与 MySQL 8.4）</summary>

- **主键返回**：openGauss 使用 `SERIAL` + `RETURNING`，MySQL 8.4 使用 `AUTO_INCREMENT` + `Statement.RETURN_GENERATED_KEYS`，由 `DBUtil` 统一封装适配。
- **字符与金额**：openGauss A 兼容模式下 `VARCHAR(n)` 按字节计，常用汉字按 3 个 UTF-8 字节预留；金额统一使用 `NUMERIC(8,2)` / `DECIMAL(8,2)`。
- **时间与分页**：时间戳查询统一按 `reg_time >= ? AND reg_time < ?` 传入当天与次日零点；不使用 `CAST(reg_time AS date) = CURRENT_DATE`。条件聚合统一使用 `SUM(CASE WHEN ... THEN 1 ELSE 0 END)`，不使用 `FILTER (WHERE ...)` 或 `LATERAL`。
- **标识符与索引**：表名和字段名统一小写下划线、不加双引号；openGauss 通过部分唯一索引保证同一号源仅有一张有效挂号单，MySQL 通过生成列唯一索引实现等价语义。

</details>

| 需要做什么 | 资料 |
|---|---|
| 了解需求和数据模型 | [需求一页纸](docs/01_需求一页纸.md) · [表清单与关系](docs/02_表清单.md) · [接口与业务约定](docs/04_接口约定.md) |
| 加入开发与配置共享库 | [分工表](docs/03_分工表.md) · [协作接入说明](docs/06_协作接入说明.md) · [使用与演示指南](docs/使用与演示指南.md) |
| 排查连接与运行问题 | [JDBC 环境验证](tools/环境验证/README.md) |
| 准备答辩或双库回归测试 | [验收用例](docs/07_验收用例.md) · [演示与实库验收](docs/08_演示与实库验收.md) · [双库验收程序](tools/DualDbAcceptance.java) |

**项目边界**：桌面客户端直连数据库，无独立应用服务器。患者管理与挂号单列表已支持关键词检索与分页查询；其余低频字典表保持整表检索。患者自助操作使用同一个桌面客户端。未接入真实支付、电子病历或药品库存管理。仅用于课程演示和模拟数据，不用于真实医疗服务。

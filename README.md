# 医院挂号系统 · 患者自助预约版

《软件系统综合设计》课程设计 · 4 人小组 · 2 周开发周期

同一套桌面应用提供患者、院内代办、医生和管理员四种工作界面。患者可以从选科室、选医生到选号、缴费独立完成一次预约。医生在「门诊接诊」确认就诊，管理员在「门诊概览」查看当天挂号、退号和收款情况。缴费与退费只更新演示记录，不涉及真实资金。

**JDK 26** · **Swing + FlatLaf 3.8** · **JDBC** · **openGauss / MySQL 8.4**

[快速开始](#快速开始) · [演示账号](#演示账号) · [预约与退费演示](#预约与退费演示) · [功能与权限](#功能与权限) · [数据库脚本](#数据库脚本) · [开发与验收](#开发与验收)

> [!IMPORTANT]
> 从 v1.2 升级的团队请先确认 `sys_user` 表已包含 `patient_id`。若缺少该列，由数据库维护者备份后执行一次对应的 [07 增量脚本](#数据库脚本)。已经升级的共享库无需重复执行。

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

### 2. 准备数据库配置

已有团队共享库的组员只需把对应的配置文件放在项目根目录。首次搭建独立演示库时，先按[数据库脚本](#数据库脚本)初始化 `hospital`，再复制下表中的模板，填写 `url`、`user` 和 `password`。三个字段均不能为空。数据库密码与下方的[演示账号](#演示账号)密码用途不同。

| 数据库 | 从模板复制到项目根目录 | JDBC 地址示例 |
|---|---|---|
| openGauss | [配置模板](config/db.properties.template) → `db.properties` | `jdbc:opengauss://主机:端口/hospital?sslmode=require` |
| MySQL 8.4 | [配置模板](config/db-mysql.properties.template) → `db-mysql.properties` | `jdbc:mysql://主机:端口/hospital?sslMode=REQUIRED&connectionTimeZone=Asia/Shanghai` |

两个数据库独立保存账号、排班和挂号单，数据不会自动同步。团队联调时请确认所有人使用同一实例。真实配置只保存在本机，不要提交到 Git 或打入分发包。

### 3. 在 IDEA 中选择数据库并运行

**登录页只提供登录和患者注册。** 要分别体验两个数据库，可以复制一份 `hospital.App` 运行配置，在 **Run → Edit Configurations → Modify options → Add VM options** 中设置启动参数。

| 运行配置 | VM options | 使用的文件 |
|---|---|---|
| openGauss | 留空 | 默认读取根目录的 `db.properties`，也兼容 `src/db.properties` |
| MySQL 8.4 | `-Dhospital.config=db-mysql.properties` | 根目录的 `db-mysql.properties` |

选择运行配置后启动程序。若使用打包版，直接双击 `启动-openGauss.cmd` 或 `启动-MySQL.cmd`。

> [!TIP]
> **指定了 MySQL 却仍连到 openGauss？** 检查参数是否填在 **VM options**、工作目录是否为仓库根目录、文件名是否与参数一致。[DBUtil](src/hospital/util/DBUtil.java) 找不到指定文件时，会继续查找 `src/db.properties` 和 classpath 中的 `/db.properties`。演示前可用内置 `admin` 打开「数据库配置」，核对当前文件和 JDBC 地址。

<details>
<summary>Windows PowerShell 编译与启动</summary>

在仓库根目录执行以下命令。编译一次后，在下方两条启动命令中任选一条。

```powershell
$build = (New-Item -ItemType Directory -Force -Path 'out/classes').FullName
$files = (Get-ChildItem 'src/hospital' -Recurse -Filter '*.java').FullName
javac -encoding UTF-8 -cp 'lib/*' -d $build $files
if ($LASTEXITCODE -ne 0) { throw '编译失败，请检查 JDK 和 lib 目录' }
$assets = New-Item -ItemType Directory -Force -Path "$build/hospital/assets"
Copy-Item 'src/hospital/assets/*' -Destination $assets.FullName -Recurse -Force
```

**使用默认配置**

```powershell
java -cp "$build;lib/*" hospital.App
```

**使用 MySQL 配置**

```powershell
if (-not (Test-Path -LiteralPath 'db-mysql.properties' -PathType Leaf)) { throw '请先准备 db-mysql.properties' }
java '-Dhospital.config=db-mysql.properties' -cp "$build;lib/*" hospital.App
```

需要分发时，运行 `powershell -ExecutionPolicy Bypass -File scripts/build.ps1`。脚本将程序、驱动和配置模板打包到 `dist/`。运行时的 Java 版本应与编译版本相同或更高。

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

## 预约与退费演示

使用独立演示库和虚构的就诊人信息。下面这组操作可以同时检查患者端的单据状态和管理员端的日结数据。

| 步骤 | 操作 | 核对结果 |
|---|---|---|
| 1. 注册 | 在登录页点击「注册患者账号」，填写账号、密码、就诊人姓名和联系电话 | 用新账号登录，侧栏显示「预约挂号」和「我的挂号」 |
| 2. 预约 | 在「预约挂号」选择科室、明天有余号的排班和具体号源，核对费用后确认 | 记下挂号单号，关闭成功提示后进入「我的挂号」 |
| 3. 缴费 | 选中刚才的单据，点击「模拟缴费」 | 查看缴费状态和明细，同一单据不能重复缴费 |
| 4. 退号 | 选中同一张单据，点击「退号」并填写原因 | 挂号状态变为「已退号」，系统记录退费。正常排班下，该号源重新可挂 |
| 5. 对账 | 切换到 `admin`，打开「日结汇总」 | 当天收款和退款分别计入一笔。若两步在同一天完成，这张单据对当天净收入的贡献为 0 元 |

想演示接诊时，请另选 `doctor1` 对应医生张明远当天尚未截止的正常排班。挂号后切换到 `doctor1`，在「门诊接诊」选中该单，点击「标记已就诊」。已就诊单无法退号，未来日期的单据不能提前确认就诊。更多场景见[使用与演示指南](docs/使用与演示指南.md)。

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
| openGauss 演示排班已过期 | 仅在已导入 02 的独立教学演示库执行 [06 补充演示数据](sql/06_demo_refresh.sql) → [04 核对](sql/04_verify.sql) |

- **初始化**：02 按数据库当天造数，包含 10 个科室、40 位医生、300 位患者、60 个排班、1,800 个号源、1,000 张挂号单及对应收费记录、4 个账号。
- **升级**：先退出旧客户端并备份，使用 [upgrade_baseline.sql](tools/验收/upgrade_baseline.sql) 对比升级前后的行数与金额。03、05、07 是一次性脚本，不要在新库重复执行。04 的四项 `failures` 均应为 0。
- **补数据**：06 只补数据库今天、明天、后天缺失的示例排班，并为新增排班生成号源和示例单据，不覆盖已有排班。用 [demo_lookup.sql](tools/验收/demo_lookup.sql) 查找可演示的单据和号码。

## 关键业务规则

| 场景 | 处理方式 |
|---|---|
| 并发占号 | 每个号一条 `slot`，剩余号数实时统计「可挂」记录。事务内先锁定排班再条件更新号源，影响行数为 0 表示占号失败；有效单唯一约束（openGauss 部分唯一索引 / MySQL 生成列唯一约束）确保同一号源并发下零超卖 |
| 防重复提交与异步加载 | 挂号与模拟缴费在后台线程执行，提交期间禁用操作按钮，防止连续点击重复提交 |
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
│   └── module/     门诊概览、预约挂号、我的挂号、门诊接诊等业务面板
├── service/        业务校验、事务、挂号截止规则、数据库配置
├── dao/            原生 JDBC 与 PreparedStatement，双库方言适配与统计聚合
├── entity/         8 张表的实体，stat/ 下为统计结果对象
└── util/DBUtil.java 连接池、双库主键返回、启动配置读取与 TLS 状态评估
config/             db.properties.template / db-mysql.properties.template
scripts/            build.ps1（纯 Swing 零凭据组员包构建脚本）
tools/              只读云端校验（ReadOnlyCloudVerify）、隔离库双库验收（DualDbAcceptance）
```

按 `ui → service → dao → entity` 分层。界面不写 SQL、不直接创建 DAO。Service 获取连接并管理事务；DAO 的数据库方法以 `Connection` 为第一个参数，不自行连接、提交或回滚。患者预约的调用路径为 [RegisterPanel](src/hospital/ui/module/RegisterPanel.java) → [RegistrationService](src/hospital/service/RegistrationService.java) → [SlotDao](src/hospital/dao/SlotDao.java) 条件占号 → [RegistrationDao](src/hospital/dao/RegistrationDao.java) 写单并返回主键。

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

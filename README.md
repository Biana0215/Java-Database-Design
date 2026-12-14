# 医院挂号系统

《软件系统综合设计》课程设计 · 4 人小组 · 2 周开发周期

面向医院门诊的 Java 桌面应用。挂号员为患者建档、选号和收费，医生查看本人排班并确认就诊，管理员负责排班、停诊处理与门诊统计。系统保留退号和退费记录，支持在同一号源上重新挂号。

**JDK 26** · **Swing + FlatLaf 3.8** · **JDBC** · **openGauss**

[快速开始](#快速开始) · [演示账号](#演示账号) · [功能与权限](#功能与权限) · [数据库脚本](#数据库脚本) · [开发与验收](#开发与验收)

![管理员门诊概览：今日挂号、出诊号源、退款、净收入及科室统计](docs/images/overview.png)

<details>
<summary>查看登录与注册入口</summary>

![门诊工作站登录页，支持显示密码及申请挂号员账号](docs/images/login.png)

</details>

## 快速开始

### 1. 打开工程

用 IntelliJ IDEA 打开仓库根目录。项目不使用 Maven 或 Gradle，依赖已随仓库提供。

1. 在 **File → Project Structure** 中选择 **JDK 26**，项目编码使用 UTF-8。
2. 将 `src/` 标记为 **Sources Root**，在 **Libraries** 中将 [lib/](lib/) 下的 `flatlaf-3.8.jar` 和 `opengauss-jdbc-5.1.0-og.jar` 添加到当前模块。
3. 将运行配置的工作目录设为仓库根目录，主类为 [`hospital.App`](src/hospital/App.java)。

### 2. 连接 openGauss

**组员接入已初始化的 v1.2 共享库时，不需要执行任何建表或造数脚本。** 新建演示库或升级旧库，请先按[数据库脚本](#数据库脚本)选择对应步骤。

复制 [`src/db.properties.example`](src/db.properties.example) 为 `src/db.properties`，按实际环境填写 `url`、`user` 和 `password`。数据库密码与下方的系统登录密码不同。本地配置已由 Git 忽略，不要提交。

| 配置项 | 说明 |
|---|---|
| 驱动类 | `org.opengauss.Driver` |
| JDBC 地址格式 | `jdbc:opengauss://主机:端口/hospital` |
| 读取顺序 | 工作目录的 `db.properties` → `src/db.properties` → classpath 中的 `/db.properties`，使用第一个找到的文件 |

### 3. 启动与试用

在 IDEA 运行 `hospital.App`，用 `admin` 登录查看「门诊概览」。要演示一笔业务，可用 `guahao` 给患者挂明天的号，收费后退号，再换一位患者挂回同一号码。完整的就诊、停诊退费和双客户端演示见[演示与实库验收](docs/08_演示与实库验收.md)。

<details>
<summary>不使用 IDEA：在项目根目录用 Windows PowerShell 编译运行</summary>

```powershell
$build = (New-Item -ItemType Directory -Force -Path 'out/classes').FullName
$files = (Get-ChildItem 'src/hospital' -Recurse -Filter '*.java').FullName
javac -encoding UTF-8 -cp 'lib/*' -d $build $files
if ($LASTEXITCODE -eq 0) { java -cp "$build;lib/*" hospital.App }
```

导出可运行 JAR 时，两个依赖都必须随包提供并加入运行时 classpath。请将真实的 `db.properties` 放在工作目录，不要打包进 JAR。

</details>

## 演示账号

下表为 `02_data.sql` 创建的教学账号，**初始密码均为 `123456`**。修改后以当前库为准。账号密码以 SHA-256 摘要保存在 `sys_user.pwd_hash`。

| 角色 | 用户名 | 侧栏入口 |
|---|---|---|
| 管理员 | `admin` | 门诊概览 + 16 个业务入口，共 17 项 |
| 挂号员 | `guahao`、`guahao2` | 患者管理、挂号、退号、收费、日结汇总 |
| 医生 | `doctor1`（张明远） | 今日挂号、就诊确认，仅处理本人排班 |

管理员可以看到医生工作菜单，但不能代替医生确认就诊。演示医生操作时请切换到 `doctor1`。

## 功能与权限

### 门诊概览

管理员进入概览页或点击「刷新」时，系统在后台查询当日数据。首页展示四项指标、科室挂号量前五名和号源使用率，可直接进入患者管理、办理挂号、收费登记和排班查询。

| 指标 | 统计口径 |
|---|---|
| 今日挂号 | 今天创建的挂号单，含已退号单；预约明天的号也计入今天 |
| 今日出诊号源 | 出诊日期为今天的全部号源，含停用号源。使用率 = 已挂数 ÷ 号源总数 |
| 今日退款 | 今天发生退费的收费单笔数。未收费就退号不算退款 |
| 今日净收入 | 今天的收款金额减去今天的退款金额，与「日结汇总」一致 |

### 账号与本机设置

- **申请账号**：登录页点击「注册账号」。用户名不超过 30 个 UTF-8 字节，密码至少 6 位，需输入两次。新账号默认为停用的挂号员，管理员在「用户管理 → 刷新」中核实后选中并启用。医生账号由管理员创建并关联医生。
- **修改密码**：登录后点击右上角「修改密码」，输入当前密码和两次新密码。新密码至少 6 位，且不能与当前密码相同。成功后自动退出，需重新登录。管理员还可在「用户管理」重置他人密码。
- **数据库配置**：仅用户名为 `admin` 且处于启用状态的管理员可见。可「测试连接」或「验证并保存」；更改地址或数据库用户名时，必须重新输入数据库密码。保存只修改本机配置，不迁移数据。**完全退出并重启程序**后才切换连接。若原配置错误导致无法登录，请手动修正本地文件。

### 课程功能清单

下表沿用[需求一页纸](docs/01_需求一页纸.md)的 22 个功能编号。概览与账号扩展不另行编号。

| 模块 | 功能 |
|---|---|
| 基础资料与权限 | F01 患者建档 · F02 患者查询与修改 · F03 科室维护 · F04 医生维护 · F21 登录与权限 · F22 用户管理 |
| 排班号源 | F05 排班生成 · F06 号源生成与停诊 · F07 排班查询 |
| 挂号收费 | F08 挂号 · F09 挂号费计算 · F10 挂号单查询 · F11 退号 · F12 号源回滚 · F13 收费登记 · F14 日结汇总 |
| 医生工作 | F15 医生工作台 · F16 就诊确认 |
| 统计报表 | F17 挂号量统计 · F18 号源使用率 · F19 退号率 · F20 收入统计 |

## 数据库脚本

适用环境：openGauss（GaussDB Kernel，`server_version` 报 9.2.4），`ENCODING=UTF8`、`LC_COLLATE=C`、`DBCOMPATIBILITY=A`。先连接目标数据库，8 张业务表均在 `public` 模式下。

> [!WARNING]
> `01_schema.sql` 会删除并重建 8 张表，**只用于新库或明确要重置的演示库**。不要在共享库上执行，也不要单独重跑 `02_data.sql`，否则会遇到科室名等唯一约束冲突。

| 目标 | 按顺序执行 |
|---|---|
| 新建或重置独立演示库 | [01 建表](sql/01_schema.sql) → [02 初始化演示数据](sql/02_data.sql) → [04 核对](sql/04_verify.sql) |
| 从 v1.0 保留数据升级 | [03 升至 v1.1](sql/03_upgrade.sql) → [05 升至 v1.2](sql/05_upgrade_v1_2.sql) → [04 核对](sql/04_verify.sql) |
| 从 v1.1 保留数据升级 | [05 升至 v1.2](sql/05_upgrade_v1_2.sql) → [04 核对](sql/04_verify.sql) |
| 已有 v1.2 库 | 无需升级；可用 [04 核对](sql/04_verify.sql) 只读检查数据一致性 |
| 演示数据日期已过 | 仅在已导入 02 的 v1.2 教学演示库执行 [06 补充演示数据](sql/06_demo_refresh.sql) → [04 核对](sql/04_verify.sql) |

- **初始化**：02 按数据库当天造数，包含 10 个科室、40 位医生、300 位患者、60 个排班、1,800 个号源、1,000 张挂号单及对应收费记录、4 个账号。
- **升级**：先退出旧客户端并备份，使用 [upgrade_baseline.sql](tools/验收/upgrade_baseline.sql) 对比升级前后的行数与金额。03、05 是一次性脚本，不要在新库重复执行。04 的四项 `failures` 均应为 0。
- **补数据**：06 只补数据库今天、明天、后天缺失的示例排班，并为新增排班生成号源和示例单据，不覆盖已有排班。用 [demo_lookup.sql](tools/验收/demo_lookup.sql) 查找可演示的单据和号码。

## 关键业务规则

| 场景 | 处理方式 |
|---|---|
| 号源占用 | 每个号一条 `slot`，剩余号数实时统计「可挂」记录。锁定排班后条件更新号源，影响行数为 0 表示占号失败。部分唯一索引确保每个号源最多只有一张「已挂号」或「已就诊」的有效单 |
| 挂号截止 | 按客户端本地时间，当天上午号 12:00、下午号 18:00 截止。选号和提交都校验 |
| 价格与科室 | 挂号单保留医生配置价和本单金额，管理员改价必填原因。排班保存当时科室，医生调科后旧排班暂停新挂号，历史报表归属不变 |
| 收费与就诊 | 正常排班的「已挂号」「已就诊」单均可收费，每单限一次。已退号不能收费；已就诊不能退号 |
| 停诊 | 未挂出的号源批量停用，已挂单不自动退号，禁止收费和确认就诊。到「退号 → 停诊待处理」办理 |
| 退号事务 | 仅今天或未来出诊的「已挂号」单可退。记录退号人、原因与时间，正常号源改回可挂，停诊号源改为停用，已收费则同步退费。任一步失败整体回滚 |
| 报表日期 | 挂号量、退号率按挂号日，号源使用率按出诊日。科室收入统计按收费日计算历史收款总额，跨日退款和净额查日结 |

## 开发与验收

```text
src/hospital/
├── App.java        启动入口：FlatLightLaf.setup() → UiTheme.apply()
├── ui/             登录、主窗口、账号对话框、会话
│   ├── common/     主题、表格、日期控件、Java2D 插画与图标
│   └── module/     门诊概览、业务面板及 dialog/ 对话框
├── service/        业务校验、事务、挂号截止规则、数据库配置
├── dao/            原生 JDBC 与 PreparedStatement，含统计聚合
├── entity/         8 张表的实体，stat/ 下为统计结果对象
└── util/DBUtil.java 读取本地配置、提供连接与资源释放工具
```

按 `ui → service → dao → entity` 分层。界面不写 SQL、不直接创建 DAO。Service 获取连接并管理事务；DAO 的数据库方法以 `Connection` 为第一个参数，不自行连接、提交或回滚。以挂号为例：[RegisterPanel](src/hospital/ui/module/RegisterPanel.java) → [RegistrationService](src/hospital/service/RegistrationService.java) → [SlotDao](src/hospital/dao/SlotDao.java) 条件占号 → [RegistrationDao](src/hospital/dao/RegistrationDao.java) 写单并返回主键。

<details>
<summary>本项目的 openGauss 方言约定</summary>

- A 兼容模式下 `VARCHAR(n)` 按字节计，常用汉字按 3 个 UTF-8 字节预留。金额使用 `NUMERIC(8,2)`。
- 时间戳查询按 `reg_time >= ? AND reg_time < ?` 传入当天与次日零点。不要使用 `CAST(reg_time AS date) = CURRENT_DATE`，本库转换后仍保留时间。
- 主键用 `SERIAL`，插入后用 `RETURNING`。不使用 `GENERATED AS IDENTITY`、`ON CONFLICT`、`FILTER (WHERE ...)` 或 `LATERAL`；需要时分别采用自增序列、`ON DUPLICATE KEY UPDATE`、`SUM(CASE WHEN ... THEN 1 ELSE 0 END)` 或子查询。
- 标识符统一用小写下划线、不加双引号，不使用跨库查询。

</details>

| 需要做什么 | 资料 |
|---|---|
| 了解需求和数据模型 | [需求一页纸](docs/01_需求一页纸.md) · [表清单与关系](docs/02_表清单.md) · [接口与业务约定](docs/04_接口约定.md) |
| 加入开发 | [分工表](docs/03_分工表.md) · [协作接入说明](docs/06_协作接入说明.md) · [早期开发记录](docs/05_开发提示词.md) |
| 排查连接与运行问题 | [JDBC 环境验证](tools/环境验证/README.md) |
| 准备答辩或回归测试 | [验收用例](docs/07_验收用例.md) · [演示与实库验收](docs/08_演示与实库验收.md) |

**项目边界**：桌面客户端直连数据库，无独立应用服务器。患者查询上限 200 条，挂号单查询上限 500 条，暂不分页。不提供患者自助端、在线支付、电子病历或药品库存管理。仅用于课程演示和模拟数据，不用于真实医疗服务。

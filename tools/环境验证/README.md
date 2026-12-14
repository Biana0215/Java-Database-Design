# openGauss JDBC 环境验证

[DbCheck.java](DbCheck.java) 用于检查 JDK 26、openGauss JDBC 驱动和数据库连接。它只在当前连接的 `pg_temp.env_check` 临时表中写入测试记录，关闭连接后由数据库清理，不需要先执行项目建表脚本。

## 运行方式

从**仓库根目录**运行，使用仓库自带的驱动。以下命令读取主程序的 `src/db.properties`；若使用根目录的 `db.properties`，请相应替换最后一个参数。

```powershell
$build = (New-Item -ItemType Directory -Force -Path 'out/db-check').FullName
javac -encoding UTF-8 -cp 'lib/*' -d $build 'tools/环境验证/DbCheck.java'
if ($LASTEXITCODE -eq 0) { java -cp "$build;lib/*" DbCheck src/db.properties }
```

也可复制本目录的 [db-opengauss.properties.template](db-opengauss.properties.template) 为 `db-opengauss.properties`，按实际环境填写配置。此时将命令的最后一个参数替换为 `'tools/环境验证/db-opengauss.properties'`。在 IDEA 中运行时，同样把配置文件路径填入 **Program arguments**，工作目录选仓库根目录。不要提交填写了真实密码的文件。

## 预期结果

| 序号 | 检查 | 通过条件 |
|---|---|---|
| 1 | 驱动加载 | 找到 `org.opengauss.Driver` |
| 2 | 建立连接 | 显示数据库与驱动版本 |
| 3 | 执行查询 | `SELECT version()` 返回版本信息 |
| 4 | 创建临时表 | 当前连接可创建会话临时表 |
| 5 | 事务回滚 | 插入两条记录并回滚后，表中剩 0 行 |
| 6 | 事务提交和中文读写 | 提交后查询到的中文与写入值一致 |
| 7 | 主键唯一约束 | 重复主键被拒绝，SQLState 为 `23505` |

七项均为 `[OK]` 表示 JDBC 自检通过，不代表业务表、演示数据或账号已初始化。业务数据一致性检查见 [04_verify.sql](../../sql/04_verify.sql)，完整回归见[演示与实库验收](../../docs/08_演示与实库验收.md)。

## 常见报错对照表

| 现象 | 检查方向 |
|---|---|
| 读不到配置文件 | 核对工作目录和参数路径。自检不传参数时读取工作目录下的 `db-opengauss.properties` |
| 找不到驱动类 / `No suitable driver` | 确认 `lib/opengauss-jdbc-5.1.0-og.jar` 在运行时 classpath 中，URL 以 `jdbc:opengauss://` 开头 |
| `Connection refused` 或超时 | 确认数据库实例已启动、地址与端口正确、客户端可连接所在局域网 |
| 认证失败 | 确认数据库用户名与密码正确，不要使用门诊系统的登录账号；使用仓库自带的 openGauss 驱动 |
| 无法创建临时表 | 与数据库维护人确认该用户在目标库有创建临时表的权限 |
| 中文显示乱码 | 确认配置文件、项目源码及数据库使用 UTF-8；区分终端显示异常与第 6 项实际读写失败 |

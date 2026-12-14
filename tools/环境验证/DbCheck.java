import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;

/**
 * openGauss JDBC 七项自检。仅写入当前会话的临时表，连接关闭时自动清理。
 * 从仓库根目录运行，参数为 UTF-8 配置文件路径，详见同目录 README.md。
 */
public class DbCheck {

    private static final String TMP_NAME = "env_check";
    private static final String TMP_TABLE = "pg_temp." + TMP_NAME;

    public static void main(String[] args) {
        String cfgFile = args.length > 0 ? args[0] : "db-opengauss.properties";
        Properties cfg = new Properties();
        try (Reader r = new InputStreamReader(new FileInputStream(cfgFile), StandardCharsets.UTF_8)) {
            cfg.load(r);
        } catch (Exception e) {
            System.out.println("[FAIL] 读不到配置文件 " + cfgFile + " : " + e.getMessage());
            return;
        }

        String driver   = cfg.getProperty("driver", "").trim();
        String url      = cfg.getProperty("url", "").trim();
        String user     = cfg.getProperty("user", "").trim();
        String password = cfg.getProperty("password", "");

        System.out.println("配置文件 : " + cfgFile);
        System.out.println("驱动类   : " + driver);
        System.out.println("URL      : " + url);
        System.out.println("用户     : " + user);
        System.out.println("------------------------------------------------------------");

        // ---- 1. 驱动 ----
        try {
            Class.forName(driver);
            System.out.println("[OK]   1. 驱动加载成功");
        } catch (ClassNotFoundException e) {
            System.out.println("[FAIL] 1. 找不到驱动类 " + driver);
            System.out.println("       把驱动 jar 加进 classpath / IDEA 的 Libraries 后再试");
            return;
        }

        // ---- 2. 连接 ----
        Connection conn = null;
        try {
            DriverManager.setLoginTimeout(8);
            conn = DriverManager.getConnection(url, user, password);
            DatabaseMetaData md = conn.getMetaData();
            System.out.println("[OK]   2. 连接成功");
            System.out.println("       数据库 : " + md.getDatabaseProductName() + " " + md.getDatabaseProductVersion());
            System.out.println("       驱动   : " + md.getDriverName() + " " + md.getDriverVersion());
        } catch (SQLException e) {
            System.out.println("[FAIL] 2. 连接失败 : " + e.getMessage());
            System.out.println("       SQLState=" + e.getSQLState() + " errorCode=" + e.getErrorCode());
            System.out.println("       排查看 README.md 的「常见报错对照表」");
            return;
        }

        try {
            // ---- 3. 版本查询（验证能执行 SQL、能读结果集）----
            try (Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("SELECT version()")) {
                if (rs.next()) {
                    String v = rs.getString(1);
                    System.out.println("[OK]   3. 执行查询成功，服务端版本首行：");
                    System.out.println("       " + (v.length() > 90 ? v.substring(0, 90) + "..." : v));
                }
            } catch (SQLException e) {
                System.out.println("[FAIL] 3. 查询失败 : " + e.getMessage());
            }

            // ---- 4. 建临时表 ----
            try (Statement st = conn.createStatement()) {
                st.executeUpdate("CREATE TEMP TABLE " + TMP_NAME
                        + " (id INT PRIMARY KEY, note VARCHAR(50)) ON COMMIT PRESERVE ROWS");
                System.out.println("[OK]   4. 创建会话临时表成功（" + TMP_TABLE + "）");
            } catch (SQLException e) {
                System.out.println("[FAIL] 4. 建表失败 : " + e.getMessage());
                System.out.println("       请确认当前账号有创建临时表的权限");
                return;
            }

            // ---- 5. 事务回滚 ----
            try {
                conn.setAutoCommit(false);
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO " + TMP_TABLE + " (id, note) VALUES (?, ?)")) {
                    ps.setInt(1, 901); ps.setString(2, "rollback-A"); ps.executeUpdate();
                    ps.setInt(1, 902); ps.setString(2, "rollback-B"); ps.executeUpdate();
                }
                conn.rollback();
                conn.setAutoCommit(true);
                int n = count(conn);
                System.out.println((n == 0 ? "[OK]   5. 事务回滚生效，回滚后剩 " + n + " 行"
                                           : "[FAIL] 5. 回滚后仍有 " + n + " 行，事务没生效"));
            } catch (SQLException e) {
                System.out.println("[FAIL] 5. 事务测试出错 : " + e.getMessage());
                return;
            }

            // ---- 6. 事务提交 + 中文写入 ----
            try {
                conn.setAutoCommit(false);
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO " + TMP_TABLE + " (id, note) VALUES (?, ?)")) {
                    ps.setInt(1, 903); ps.setString(2, "中文提交测试");
                    ps.executeUpdate();
                }
                conn.commit();
                conn.setAutoCommit(true);

                try (Statement st = conn.createStatement();
                     ResultSet rs = st.executeQuery("SELECT note FROM " + TMP_TABLE + " WHERE id = 903")) {
                    String note = rs.next() ? rs.getString(1) : null;
                    boolean ok = "中文提交测试".equals(note);
                    System.out.println((ok ? "[OK]   6. 提交成功且中文无乱码"
                                           : "[FAIL] 6. 读回的内容是「" + note + "」，中文可能乱码"));
                }
            } catch (SQLException e) {
                System.out.println("[FAIL] 6. 提交测试出错 : " + e.getMessage());
                return;
            }

            // ---- 7. 主键约束：只有唯一冲突才算通过----
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO " + TMP_TABLE + " (id, note) VALUES (?, ?)")) {
                ps.setInt(1, 903); ps.setString(2, "重复主键");
                ps.executeUpdate();
                System.out.println("[FAIL] 7. 重复主键竟然插入成功，约束没生效");
            } catch (SQLException e) {
                if ("23505".equals(e.getSQLState())) {
                    System.out.println("[OK]   7. 主键唯一约束生效，重复插入被拦下");
                } else {
                    System.out.println("[FAIL] 7. 检查主键约束时发生其他错误：" + e.getMessage());
                }
                System.out.println("       SQLState=" + e.getSQLState() + " errorCode=" + e.getErrorCode());
            }

            System.out.println("------------------------------------------------------------");
            System.out.println("自检结束。上面 7 项如果全是 [OK]，你的 JDBC 环境可以直接开工。");

        } finally {
            try { conn.close(); } catch (SQLException ignore) { }
        }
    }

    private static int count(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM " + TMP_TABLE)) {
            return rs.next() ? rs.getInt(1) : -1;
        }
    }
}

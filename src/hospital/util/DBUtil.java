package hospital.util;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 双库（openGauss / MySQL 8.4）数据库工具类：
 * 1. 内置轻量线程安全连接池，消除远端数据库反复 TCP + TLS 握手导致的界面卡顿；
 * 2. 支持登录前切换配置文件（db.properties / db-mysql.properties）与网卡绑定路由；
 * 3. 提供统一双库主键返回、LIKE 转义、唯一冲突/并发冲突/网络异常识别及事务模板；
 * 4. 严格保护敏感配置：所有对外摘要与错误提示不输出密码或明文凭据。
 */
public final class DBUtil {

    public static final String OPENGAUSS_DRIVER = "org.opengauss.Driver";
    public static final String MYSQL_DRIVER = "com.mysql.cj.jdbc.Driver";

    private static final int MAX_POOL_SIZE = 8;
    private static final long MAX_IDLE_MS = 120_000L;
    private static final long VALIDATE_IDLE_MS = 15_000L;
    private static final int BORROW_WAIT_MS = 20_000;
    private static final Pattern HOST_DB_PATTERN = Pattern.compile(
            "^jdbc:(opengauss|postgresql|mysql)://([^/:?]+)(?::(\\d+))?/([^?]+)(?:\\?(.*))?$",
            Pattern.CASE_INSENSITIVE);

    private static final Object CONFIG_LOCK = new Object();
    private static volatile Path configPath;
    private static volatile Properties config;
    private static volatile RuntimeException configError;

    private static final ConnectionPool POOL = new ConnectionPool();
    private static final ExecutorService WARMUP_EXECUTOR = Executors.newVirtualThreadPerTaskExecutor();

    static {
        reloadConfig(resolveDefaultConfigPath());
        Runtime.getRuntime().addShutdownHook(new Thread(DBUtil::shutdownPool, "db-pool-shutdown"));
    }

    private DBUtil() {
    }

    @FunctionalInterface
    public interface SqlConsumer<T> {
        void accept(T value) throws SQLException;
    }

    @FunctionalInterface
    public interface SqlFunction<T, R> {
        R apply(T value) throws SQLException;
    }

    public record ConfigOption(Path path, String displayName, String engine, String tlsLabel) {
        @Override
        public String toString() {
            return displayName;
        }
    }

    public record TlsAssessment(String level, String summary, boolean verifiesServerIdentity, boolean encrypted) {
    }

    private static Path resolveDefaultConfigPath() {
        Path root = Path.of(System.getProperty("hospital.config", "db.properties"));
        Path source = Path.of("src", "db.properties");
        return !Files.isRegularFile(root) && Files.isRegularFile(source) ? source : root;
    }

    /**
     * 重新加载指定配置文件并清空旧连接池。仅应在未登录（登录页切换）或测试环境调用。
     */
    public static void switchConfig(Path path) {
        if (path == null) {
            return;
        }
        reloadConfig(path);
    }

    private static void reloadConfig(Path target) {
        synchronized (CONFIG_LOCK) {
            POOL.clear();
            configPath = target;
            Properties loaded = null;
            RuntimeException error = null;
            try {
                loaded = readConfigFile(target);
                String url = loaded.getProperty("url", "").trim();
                String driver = loaded.getProperty("driver", "").trim();
                if (!driver.isEmpty()) {
                    ensureDriverClass(driver);
                } else if (!url.isEmpty()) {
                    ensureDriverClass(url.toLowerCase(Locale.ROOT).startsWith("jdbc:mysql:")
                            ? MYSQL_DRIVER : OPENGAUSS_DRIVER);
                } else {
                    ensureDriverClass(OPENGAUSS_DRIVER);
                }
            } catch (RuntimeException e) {
                error = e;
            }
            config = loaded;
            configError = error;
        }
    }

    private static Properties readConfigFile(Path target) {
        try (InputStream in = Files.isRegularFile(target) ? Files.newInputStream(target)
                : DBUtil.class.getResourceAsStream("/db.properties")) {
            if (in == null) {
                throw new IllegalStateException("未找到数据库配置文件（" + target.getFileName()
                        + "），请复制配置模板并填写连接信息");
            }
            Properties props = new Properties();
            try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                props.load(reader);
            }
            return props;
        } catch (IOException e) {
            throw new IllegalStateException("读取数据库配置文件失败：" + target.getFileName(), e);
        }
    }

    /**
     * 扫描当前工作目录下可用的配置文件（排除模板文件），供登录页切换 openGauss / MySQL。
     */
    public static List<ConfigOption> listAvailableConfigs() {
        List<ConfigOption> options = new ArrayList<>();
        Path cwd = Path.of("").toAbsolutePath();
        try (var stream = Files.list(cwd)) {
            List<Path> candidates = stream
                    .filter(Files::isRegularFile)
                    .filter(p -> {
                        String name = p.getFileName().toString().toLowerCase(Locale.ROOT);
                        return (name.equals("db.properties") || (name.startsWith("db-") && name.endsWith(".properties")))
                                && !name.contains("template") && !name.contains("example");
                    })
                    .sorted(Comparator.comparing(p -> {
                        String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
                        return n.equals("db.properties") ? "0" : n;
                    }))
                    .toList();
            for (Path p : candidates) {
                options.add(describeConfigFile(p));
            }
        } catch (IOException ignored) {
            // 扫描失败时退回当前配置
        }
        Path current = configPath;
        if (current != null && Files.isRegularFile(current)) {
            Path absCurrent = current.toAbsolutePath().normalize();
            boolean present = options.stream()
                    .anyMatch(o -> o.path().toAbsolutePath().normalize().equals(absCurrent));
            if (!present) {
                options.add(0, describeConfigFile(current));
            }
        }
        return options;
    }

    private static ConfigOption describeConfigFile(Path p) {
        String fileName = p.getFileName().toString();
        String engine = "未知引擎";
        String tlsLabel = "未检测";
        try {
            Properties props = readConfigFile(p);
            String url = props.getProperty("url", "").trim();
            engine = detectEngineName(url);
            tlsLabel = assessTls(url).level();
        } catch (Exception ignored) {
            engine = "配置待检查";
        }
        String label = engine + "（" + fileName + "）";
        return new ConfigOption(p, label, engine, tlsLabel);
    }

    public static Path activeConfigPath() {
        return configPath;
    }

    public static String activeConfigFileName() {
        Path p = configPath;
        return p == null ? "db.properties" : p.getFileName().toString();
    }

    /**
     * 安全摘要（不含主机 IP、用户名或密码），用于登录页和主窗口状态栏展示。
     */
    public static String activeDatabaseSummary() {
        Properties props = config;
        if (props == null) {
            return "未加载配置（" + activeConfigFileName() + "）";
        }
        String url = props.getProperty("url", "").trim();
        String engine = detectEngineName(url);
        String dbName = extractDatabaseName(url);
        TlsAssessment tls = assessTls(url);
        return engine + " · " + dbName + " · " + tls.level() + "（" + activeConfigFileName() + "）";
    }

    public static String activeEngineName() {
        Properties props = config;
        if (props == null) {
            return "未配置";
        }
        return detectEngineName(props.getProperty("url", "").trim());
    }

    public static TlsAssessment activeTlsAssessment() {
        Properties props = config;
        if (props == null) {
            return new TlsAssessment("未知", "尚未加载配置文件", false, false);
        }
        return assessTls(props.getProperty("url", "").trim());
    }

    public static String detectEngineName(String url) {
        if (url == null) {
            return "未知引擎";
        }
        String lower = url.toLowerCase(Locale.ROOT);
        if (lower.startsWith("jdbc:mysql:")) {
            return "MySQL";
        }
        if (lower.startsWith("jdbc:opengauss:")) {
            return "openGauss";
        }
        if (lower.startsWith("jdbc:postgresql:")) {
            return "PostgreSQL";
        }
        return "未知引擎";
    }

    public static String extractDatabaseName(String url) {
        if (url == null) {
            return "未知库";
        }
        Matcher m = HOST_DB_PATTERN.matcher(url.trim());
        return m.matches() ? m.group(4) : "未知库";
    }

    public static boolean isLoopbackUrl(String url) {
        if (url == null) {
            return false;
        }
        Matcher m = HOST_DB_PATTERN.matcher(url.trim());
        if (!m.matches()) {
            return false;
        }
        String host = m.group(2).toLowerCase(Locale.ROOT);
        return "localhost".equals(host) || "127.0.0.1".equals(host) || "::1".equals(host);
    }

    /**
     * 评估 JDBC URL 的 TLS 加密与证书身份校验级别。
     */
    public static TlsAssessment assessTls(String url) {
        if (url == null || url.isBlank()) {
            return new TlsAssessment("未配置", "未填写连接地址", false, false);
        }
        String lower = url.toLowerCase(Locale.ROOT);
        String query = "";
        int q = lower.indexOf('?');
        if (q >= 0 && q + 1 < lower.length()) {
            query = lower.substring(q + 1);
        }
        if (lower.startsWith("jdbc:mysql:")) {
            String sslMode = queryParam(query, "sslmode");
            if ("verify_identity".equals(sslMode)) {
                return new TlsAssessment("TLS 全校验", "已启用 TLS 并校验 CA 证书链与主机名（VERIFY_IDENTITY）", true, true);
            }
            if ("verify_ca".equals(sslMode)) {
                return new TlsAssessment("TLS 证书链校验", "已启用 TLS 并校验 CA 证书链，未校验主机名（VERIFY_CA）", true, true);
            }
            if ("required".equals(sslMode) || "preferred".equals(sslMode)) {
                return new TlsAssessment("TLS 加密（未校验身份）",
                        "已启用 TLS 传输加密，但未校验服务器证书身份（sslMode=" + sslMode.toUpperCase(Locale.ROOT)
                                + "），生产环境建议配置 CA 并改用 VERIFY_CA / VERIFY_IDENTITY",
                        false, true);
            }
            if ("disabled".equals(sslMode)) {
                return new TlsAssessment("明文连接", "已禁用 TLS 加密（sslMode=DISABLED），仅限本机隔离测试使用", false, false);
            }
            return new TlsAssessment("TLS 默认（未显式校验）",
                    "未显式指定 sslMode，MySQL 8.4 驱动默认尝试加密但不校验服务器证书", false, true);
        } else {
            String sslMode = queryParam(query, "sslmode");
            if ("verify-full".equals(sslMode)) {
                return new TlsAssessment("TLS 全校验", "已启用 TLS 并校验 CA 证书链与主机名（verify-full）", true, true);
            }
            if ("verify-ca".equals(sslMode)) {
                return new TlsAssessment("TLS 证书链校验", "已启用 TLS 并校验 CA 证书链，未校验主机名（verify-ca）", true, true);
            }
            if ("require".equals(sslMode)) {
                return new TlsAssessment("TLS 加密（未校验身份）",
                        "已启用 TLS 传输加密，但未校验服务器证书身份（sslmode=require），生产环境建议配置 sslrootcert 并改用 verify-ca / verify-full",
                        false, true);
            }
            if ("disable".equals(sslMode)) {
                return new TlsAssessment("明文连接", "已禁用 TLS 加密（sslmode=disable），仅限本机隔离测试使用", false, false);
            }
            return new TlsAssessment("未指定 TLS",
                    "未显式指定 sslmode，公网连接建议至少设置 sslmode=require，并尽量配置 CA 使用 verify-ca / verify-full",
                    false, false);
        }
    }

    private static String queryParam(String lowerQuery, String lowerKey) {
        if (lowerQuery.isEmpty()) {
            return "";
        }
        for (String pair : lowerQuery.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0 && pair.substring(0, eq).trim().equals(lowerKey)) {
                return pair.substring(eq + 1).trim();
            }
        }
        return "";
    }

    /**
     * 后台异步预热一条连接，避免首次业务点击等待远端 TLS 握手。
     */
    public static void warmUpAsync() {
        if (configError != null || config == null) {
            return;
        }
        WARMUP_EXECUTOR.submit(() -> {
            try (Connection ignored = getConnection()) {
                // 连接归还至连接池待复用
            } catch (Exception ignored) {
                // 预热失败静默忽略，真实操作时再呈现友好提示
            }
        });
    }

    public static void shutdownPool() {
        POOL.clear();
    }

    public static Connection getConnection() throws SQLException {
        if (configError != null) {
            throw new SQLException(configError.getMessage(), configError);
        }
        return POOL.borrow();
    }

    /**
     * 事务模板（有返回值）：自动提交，遇到任意异常（包括 BusinessException/RuntimeException）必定显式回滚。
     */
    public static <T> T inTransaction(SqlFunction<Connection, T> action) throws SQLException {
        Connection conn = getConnection();
        try {
            conn.setAutoCommit(false);
            T result = action.apply(conn);
            conn.commit();
            return result;
        } catch (Throwable t) {
            rollbackQuietly(conn);
            if (t instanceof SQLException se) {
                throw se;
            }
            if (t instanceof RuntimeException re) {
                throw re;
            }
            if (t instanceof Error err) {
                throw err;
            }
            throw new SQLException("事务执行失败", t);
        } finally {
            close(conn);
        }
    }

    /**
     * 事务模板（无返回值）。
     */
    public static void inTransactionVoid(SqlConsumer<Connection> action) throws SQLException {
        inTransaction(conn -> {
            action.accept(conn);
            return null;
        });
    }

    public static void rollbackQuietly(Connection conn) {
        if (conn == null) {
            return;
        }
        try {
            if (!conn.isClosed() && !conn.getAutoCommit()) {
                conn.rollback();
            }
        } catch (SQLException ignored) {
        }
    }

    public static boolean isMySql(Connection conn) throws SQLException {
        if (conn == null) {
            return false;
        }
        String product = conn.getMetaData().getDatabaseProductName();
        return product != null && product.toLowerCase(Locale.ROOT).contains("mysql");
    }

    /**
     * 双库兼容自增主键插入：
     * - MySQL 使用 Statement.RETURN_GENERATED_KEYS + executeUpdate()
     * - openGauss / PostgreSQL 使用 INSERT ... RETURNING <idColumn> + executeQuery()
     */
    public static int executeInsertReturningId(Connection conn, String insertSqlWithoutReturning,
                                               String idColumn, SqlConsumer<PreparedStatement> binder)
            throws SQLException {
        boolean mysql = isMySql(conn);
        String sql = mysql ? insertSqlWithoutReturning : insertSqlWithoutReturning + " returning " + idColumn;
        try (PreparedStatement ps = mysql
                ? conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)
                : conn.prepareStatement(sql)) {
            binder.accept(ps);
            if (mysql) {
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) {
                    return rs.next() ? rs.getInt(1) : 0;
                }
            } else {
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getInt(1) : 0;
                }
            }
        }
    }

    /**
     * 转义 LIKE 通配符，配套 SQL 中的 {@code LIKE ? ESCAPE '!'}，在 openGauss 与 MySQL 下语义一致。
     */
    public static String toLikePattern(String keyword) {
        if (keyword == null) {
            return "%";
        }
        String escaped = keyword
                .replace("!", "!!")
                .replace("%", "!%")
                .replace("_", "!_");
        return "%" + escaped + "%";
    }

    /**
     * 校验字符串 UTF-8 字节数不超过表定义上限（兼容 openGauss A 兼容模式按字节计长）。
     */
    public static void checkUtf8MaxBytes(String value, int maxBytes, String label) {
        if (value != null && value.getBytes(StandardCharsets.UTF_8).length > maxBytes) {
            throw new IllegalArgumentException(label + "过长（最多 " + maxBytes + " 字节，约 "
                    + (maxBytes / 3) + " 个汉字）");
        }
    }

    /**
     * 双库唯一约束冲突判断：openGauss/PostgreSQL 为 SQLState 23505，MySQL 为 SQLState 23000 且错误码 1062。
     */
    public static boolean isUniqueViolation(SQLException e) {
        Throwable cur = e;
        while (cur != null) {
            if (cur instanceof SQLException se) {
                SQLException next = se;
                while (next != null) {
                    String state = next.getSQLState();
                    if ("23505".equals(state) || ("23000".equals(state) && next.getErrorCode() == 1062)) {
                        return true;
                    }
                    next = next.getNextException();
                }
            }
            cur = cur.getCause();
        }
        return false;
    }

    /**
     * 双库并发锁等待超时或死锁判断。
     */
    public static boolean isConcurrencyConflict(SQLException e) {
        Throwable cur = e;
        while (cur != null) {
            if (cur instanceof SQLException se) {
                String state = se.getSQLState();
                int code = se.getErrorCode();
                if ("40001".equals(state) || "40P01".equals(state) || "55P03".equals(state)
                        || code == 1205 || code == 1213) {
                    return true;
                }
            }
            cur = cur.getCause();
        }
        return false;
    }

    /**
     * 将常见底层 JDBC 异常翻译为可读的中文反馈，且不暴露敏感连接信息。
     */
    public static String friendlySqlMessage(String operation, SQLException e) {
        if (isConcurrencyConflict(e)) {
            return operation + "冲突：当前记录正在被其他客户端处理，请刷新后重试";
        }
        String state = e.getSQLState();
        int code = e.getErrorCode();
        String raw = e.getMessage() == null ? "" : e.getMessage();
        String lower = raw.toLowerCase(Locale.ROOT);
        if ((state != null && state.startsWith("08"))
                || lower.contains("communications link failure")
                || lower.contains("connection timed out")
                || lower.contains("sockettimeoutexception")
                || lower.contains("connection refused")
                || lower.contains("broken pipe")
                || lower.contains("connection reset")) {
            return operation + "失败：远端数据库连接超时或中断，请检查网络、代理设置（无线网卡绑定）或稍后重试";
        }
        if (lower.contains("ssl") || lower.contains("certificate") || lower.contains("pkix")
                || lower.contains("handshake")) {
            return operation + "失败：TLS 加密握手或证书校验未通过，请核对 sslmode/sslMode 与证书配置";
        }
        if ((state != null && state.startsWith("28")) || code == 1045 || lower.contains("access denied")
                || lower.contains("authentication failed")) {
            return operation + "失败：数据库账号鉴权未通过，请检查本机配置文件中的账号与密码";
        }
        if ("22001".equals(state) || code == 1406 || lower.contains("value too long")) {
            return operation + "失败：输入内容超出字段长度限制，请缩短后重试";
        }
        if ("23503".equals(state) || ("23000".equals(state) && (code == 1451 || code == 1452))) {
            return operation + "失败：关联数据不存在或正被历史单据引用";
        }
        return operation + "失败，请稍后重试（状态码 " + (state == null ? "未知" : state) + "）";
    }

    private static Connection openPhysicalConnection() throws SQLException {
        Properties current = config;
        if (current == null) {
            throw new SQLException("尚未加载数据库配置文件");
        }
        String url = required(current, "url");
        String user = required(current, "user");
        String password = required(current, "password");
        return openPhysicalConnection(url, user, password);
    }

    private static Connection openPhysicalConnection(String url, String user, String password) throws SQLException {
        ensureDriverForUrl(url);
        boolean mysql = url.toLowerCase(Locale.ROOT).startsWith("jdbc:mysql:");
        Properties options = new Properties();
        options.setProperty("user", user);
        options.setProperty("password", password);
        options.setProperty("connectTimeout", mysql ? "15000" : "15");
        options.setProperty("loginTimeout", "20");
        options.setProperty("socketTimeout", mysql ? "45000" : "45");

        String localAddr = System.getProperty("hospital.localAddress", "").trim();
        boolean shouldBind = !localAddr.isEmpty() && !isLoopbackUrl(url) && isValidLocalAddress(localAddr);
        String finalUrl = url;
        if (mysql) {
            if (shouldBind && !url.toLowerCase(Locale.ROOT).contains("localsocketaddress=")) {
                finalUrl = url + (url.contains("?") ? "&" : "?") + "localSocketAddress=" + localAddr;
            }
        } else if (shouldBind && !url.toLowerCase(Locale.ROOT).contains("socketfactory=")) {
            options.setProperty("socketFactory", BoundSocketFactory.class.getName());
        }
        return DriverManager.getConnection(finalUrl, options);
    }

    private static boolean isValidLocalAddress(String addr) {
        try {
            InetAddress inet = InetAddress.getByName(addr);
            return !inet.isLoopbackAddress();
        } catch (Exception e) {
            return false;
        }
    }

    private static void ensureDriverForUrl(String url) throws SQLException {
        String driver = url.toLowerCase(Locale.ROOT).startsWith("jdbc:mysql:") ? MYSQL_DRIVER : OPENGAUSS_DRIVER;
        try {
            ensureDriverClass(driver);
        } catch (RuntimeException e) {
            throw new SQLException(e.getMessage(), e);
        }
    }

    private static void ensureDriverClass(String driver) {
        try {
            Class.forName(driver);
        } catch (ClassNotFoundException e) {
            throw new RuntimeException("加载 JDBC 驱动失败：未找到 " + driver + "，请确认 lib 目录下驱动 JAR 完整。", e);
        }
    }

    public static String configuredUrl() throws SQLException {
        return required(config, "url");
    }

    public static String configuredUser() throws SQLException {
        return required(config, "user");
    }

    private static Properties candidate(String url, String user, String password) throws SQLException {
        Properties next = new Properties();
        if (config != null) {
            next.putAll(config);
        }
        if (password == null || password.isEmpty()) {
            if (config == null || !configuredUrl().equals(url) || !configuredUser().equals(user)) {
                throw new SQLException("修改地址或用户名时必须填写数据库密码");
            }
        } else {
            next.setProperty("password", password);
        }
        next.setProperty("url", url);
        next.setProperty("driver", url.toLowerCase(Locale.ROOT).startsWith("jdbc:mysql:")
                ? MYSQL_DRIVER : OPENGAUSS_DRIVER);
        next.setProperty("user", user);
        return next;
    }

    public static Connection openCandidate(String url, String user, String password) throws SQLException {
        Properties next = candidate(url, user, password);
        return openPhysicalConnection(url, user, required(next, "password"));
    }

    /** 同目录原子替换。当前进程继续使用原配置，避免登录会话跨库。 */
    public static void saveForRestart(String url, String user, String password) throws IOException, SQLException {
        Properties next = candidate(url, user, password);
        Path path = configPath.toAbsolutePath();
        Path tmp = Files.createTempFile(path.getParent(), "db-settings-", ".properties");
        try {
            try (var writer = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                next.store(writer, "Hospital - local database configuration");
            }
            Files.move(tmp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private static String required(Properties props, String key) throws SQLException {
        if (props == null) {
            throw new SQLException("未加载数据库配置文件");
        }
        String value = props.getProperty(key);
        if (value == null || value.trim().isEmpty()) {
            throw new SQLException("配置文件缺少 " + key + " 配置项");
        }
        return value.trim();
    }

    public static void close(ResultSet rs, Statement st, Connection conn) {
        if (rs != null) {
            try {
                rs.close();
            } catch (SQLException ignored) {
            }
        }
        if (st != null) {
            try {
                st.close();
            } catch (SQLException ignored) {
            }
        }
        if (conn != null) {
            try {
                conn.close();
            } catch (SQLException ignored) {
            }
        }
    }

    public static void close(Connection conn) {
        close(null, null, conn);
    }

    public static LocalDate toLocalDate(ResultSet rs, String column) throws SQLException {
        java.sql.Date date = rs.getDate(column);
        return date == null ? null : date.toLocalDate();
    }

    public static LocalDateTime toLocalDateTime(ResultSet rs, String column) throws SQLException {
        java.sql.Timestamp timestamp = rs.getTimestamp(column);
        return timestamp == null ? null : timestamp.toLocalDateTime();
    }

    public static void main(String[] args) {
        try (Connection conn = getConnection()) {
            DatabaseMetaData meta = conn.getMetaData();
            System.out.println("配置摘要：" + activeDatabaseSummary());
            System.out.println("数据库产品名：" + meta.getDatabaseProductName());
            System.out.println("数据库版本：" + meta.getDatabaseProductVersion());
            String catalog = conn.getCatalog();
            System.out.println("当前库名：" + (catalog == null || catalog.isBlank() ? "未获取到" : catalog));
            System.out.println("TLS 状态：" + activeTlsAssessment().summary());
            System.out.println("数据库连接自检成功。");
        } catch (Exception e) {
            System.err.println("数据库连接自检失败：" + e.getMessage());
        } finally {
            shutdownPool();
        }
    }

    /**
     * 轻量级线程安全连接池：避免引入第三方依赖，同时彻底消除远端连接反复 TLS 握手延迟。
     */
    private static final class ConnectionPool {
        private static final class PooledEntry {
            final Connection physical;
            final long generation;
            volatile long lastUsedAt;

            PooledEntry(Connection physical, long generation) {
                this.physical = physical;
                this.generation = generation;
                this.lastUsedAt = System.currentTimeMillis();
            }
        }

        private final Deque<PooledEntry> idle = new ArrayDeque<>();
        private int totalCreated;
        private long generation;

        Connection borrow() throws SQLException {
            long deadline = System.currentTimeMillis() + BORROW_WAIT_MS;
            while (true) {
                PooledEntry candidate = null;
                boolean shouldCreate = false;
                long genSnapshot;
                synchronized (this) {
                    genSnapshot = generation;
                    while (!idle.isEmpty()) {
                        PooledEntry entry = idle.pollFirst();
                        if (entry.generation != generation
                                || System.currentTimeMillis() - entry.lastUsedAt > MAX_IDLE_MS) {
                            totalCreated = Math.max(0, totalCreated - 1);
                            closePhysicalQuietly(entry.physical);
                            continue;
                        }
                        candidate = entry;
                        break;
                    }
                    if (candidate == null) {
                        if (totalCreated < MAX_POOL_SIZE) {
                            totalCreated++;
                            shouldCreate = true;
                        } else {
                            long waitMs = deadline - System.currentTimeMillis();
                            if (waitMs <= 0) {
                                throw new SQLException("数据库连接繁忙，等待空闲连接超时，请稍后重试", "08001");
                            }
                            try {
                                wait(Math.min(waitMs, 500L));
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                                throw new SQLException("等待数据库连接被中断", e);
                            }
                            continue;
                        }
                    }
                }

                if (candidate != null) {
                    if (isHealthy(candidate)) {
                        return wrap(candidate);
                    }
                    discard(candidate);
                    continue;
                }

                if (shouldCreate) {
                    try {
                        Connection physical = openPhysicalConnection();
                        PooledEntry fresh = new PooledEntry(physical, genSnapshot);
                        return wrap(fresh);
                    } catch (Throwable t) {
                        synchronized (this) {
                            totalCreated = Math.max(0, totalCreated - 1);
                            notifyAll();
                        }
                        if (t instanceof SQLException se) {
                            throw se;
                        }
                        throw new SQLException("建立数据库连接失败：" + t.getMessage(), t);
                    }
                }
            }
        }

        private boolean isHealthy(PooledEntry entry) {
            try {
                if (entry.physical.isClosed()) {
                    return false;
                }
                if (System.currentTimeMillis() - entry.lastUsedAt > VALIDATE_IDLE_MS) {
                    return entry.physical.isValid(3);
                }
                return true;
            } catch (SQLException e) {
                return false;
            }
        }

        private void release(PooledEntry entry) {
            boolean reusable = false;
            try {
                if (!entry.physical.isClosed()) {
                    if (!entry.physical.getAutoCommit()) {
                        try {
                            entry.physical.rollback();
                        } catch (SQLException ignored) {
                        }
                        entry.physical.setAutoCommit(true);
                    }
                    entry.physical.clearWarnings();
                    reusable = true;
                }
            } catch (SQLException ignored) {
                reusable = false;
            }

            synchronized (this) {
                if (reusable && entry.generation == generation && idle.size() < MAX_POOL_SIZE) {
                    entry.lastUsedAt = System.currentTimeMillis();
                    idle.offerFirst(entry);
                    notifyAll();
                    return;
                }
                totalCreated = Math.max(0, totalCreated - 1);
                notifyAll();
            }
            closePhysicalQuietly(entry.physical);
        }

        private void discard(PooledEntry entry) {
            synchronized (this) {
                totalCreated = Math.max(0, totalCreated - 1);
                notifyAll();
            }
            closePhysicalQuietly(entry.physical);
        }

        void clear() {
            List<Connection> toClose = new ArrayList<>();
            synchronized (this) {
                generation++;
                while (!idle.isEmpty()) {
                    toClose.add(idle.pollFirst().physical);
                    totalCreated = Math.max(0, totalCreated - 1);
                }
                notifyAll();
            }
            if (!toClose.isEmpty()) {
                WARMUP_EXECUTOR.execute(() -> {
                    for (Connection c : toClose) {
                        closePhysicalQuietly(c);
                    }
                });
            }
        }

        private Connection wrap(PooledEntry entry) {
            final boolean[] closed = {false};
            final boolean[] broken = {false};
            return (Connection) Proxy.newProxyInstance(
                    Connection.class.getClassLoader(),
                    new Class<?>[]{Connection.class},
                    (proxy, method, args) -> {
                        String name = method.getName();
                        if ("close".equals(name)) {
                            if (!closed[0]) {
                                closed[0] = true;
                                if (broken[0]) {
                                    discard(entry);
                                } else {
                                    release(entry);
                                }
                            }
                            return null;
                        }
                        if ("isClosed".equals(name)) {
                            return closed[0] || entry.physical.isClosed();
                        }
                        if ("equals".equals(name)) {
                            return proxy == args[0];
                        }
                        if ("hashCode".equals(name)) {
                            return System.identityHashCode(proxy);
                        }
                        if ("toString".equals(name)) {
                            return "PooledConnection(" + entry.physical + ")";
                        }
                        if (closed[0]) {
                            throw new SQLException("连接已归还连接池，不能继续使用");
                        }
                        try {
                            return method.invoke(entry.physical, args);
                        } catch (InvocationTargetException e) {
                            Throwable cause = e.getCause();
                            if (cause instanceof SQLException se) {
                                String state = se.getSQLState();
                                if (state != null && state.startsWith("08")) {
                                    broken[0] = true;
                                }
                            }
                            throw cause;
                        }
                    });
        }

        private static void closePhysicalQuietly(Connection conn) {
            if (conn != null) {
                try {
                    conn.close();
                } catch (SQLException ignored) {
                }
            }
        }
    }
}

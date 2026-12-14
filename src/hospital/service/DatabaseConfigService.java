package hospital.service;

import hospital.dao.SysUserDao;
import hospital.entity.SysUser;
import hospital.util.DBUtil;

import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 本机数据库连接配置服务（仅内置 admin 可用）：
 * 1. 支持 openGauss 与 MySQL 8.4 的安全 TLS 参数校验（含 verify-ca / verify-full / VERIFY_CA / VERIFY_IDENTITY 及证书路径）；
 * 2. 禁止在非本机回环地址上禁用 TLS；
 * 3. 界面永不回显已保存的数据库密码，保存走原子替换，重启后生效。
 */
public final class DatabaseConfigService {

    private static final Pattern BASE_URL = Pattern.compile(
            "^jdbc:(opengauss|mysql)://([a-zA-Z0-9._-]+):([0-9]{1,5})/([a-zA-Z0-9_-]+)(?:\\?([^\\s]+))?$");

    private static final Set<String> ALLOWED_OG_PARAMS = Set.of(
            "sslmode", "sslrootcert", "sslcert", "sslkey", "connecttimeout", "sockettimeout", "currentschema");
    private static final Set<String> ALLOWED_MYSQL_PARAMS = Set.of(
            "sslmode", "trustcertificatekeystoreurl", "trustcertificatekeystoretype",
            "trustcertificatekeystorepassword", "connectiontimezone", "servertimezone",
            "characterencoding", "useunicode", "connecttimeout", "sockettimeout",
            "allowpublickeyretrieval");

    private final SysUserDao users = new SysUserDao();
    private static volatile boolean saved;

    public record Settings(String url, String user) {
    }

    public static boolean isAdmin(SysUser account) {
        return account != null && "admin".equals(account.getUsername())
                && "管理员".equals(account.getRole()) && "启用".equals(account.getStatus());
    }

    private void authorize(int userId) throws SQLException {
        if (saved) {
            throw new BusinessException("配置已保存，请重启程序后再修改");
        }
        try (Connection conn = DBUtil.getConnection()) {
            if (!isAdmin(users.findById(conn, userId))) {
                throw new BusinessException("仅启用的 admin 管理员账号可修改数据库配置");
            }
        }
    }

    public Settings load(int userId) {
        try {
            authorize(userId);
            return new Settings(DBUtil.configuredUrl(), DBUtil.configuredUser());
        } catch (SQLException e) {
            throw new BusinessException("无法读取当前配置，请检查本机数据库连接", e);
        }
    }

    /** 校验 JDBC URL 格式、白名单参数及 TLS 安全策略。 */
    public static DBUtil.TlsAssessment validateUrl(String rawUrl) {
        String url = rawUrl == null ? "" : rawUrl.trim();
        Matcher match = BASE_URL.matcher(url);
        if (!match.matches()) {
            throw new BusinessException("支持 openGauss 与 MySQL 地址，示例：\n"
                    + "jdbc:opengauss://主机:端口/hospital?sslmode=verify-ca&sslrootcert=路径\n"
                    + "jdbc:mysql://主机:端口/hospital?sslMode=VERIFY_CA&connectionTimeZone=Asia/Shanghai");
        }
        String engine = match.group(1).toLowerCase(Locale.ROOT);
        int port = Integer.parseInt(match.group(3));
        if (port < 1 || port > 65535) {
            throw new BusinessException("端口号必须在 1–65535 之间");
        }
        String query = match.group(5);
        if (query != null && !query.isEmpty()) {
            Set<String> allowed = "mysql".equals(engine) ? ALLOWED_MYSQL_PARAMS : ALLOWED_OG_PARAMS;
            for (String pair : query.split("&")) {
                int eq = pair.indexOf('=');
                if (eq <= 0 || eq == pair.length() - 1) {
                    throw new BusinessException("连接参数格式错误：" + pair);
                }
                String key = pair.substring(0, eq).trim().toLowerCase(Locale.ROOT);
                String val = pair.substring(eq + 1).trim();
                if (!allowed.contains(key)) {
                    throw new BusinessException("不支持的连接参数：" + pair.substring(0, eq));
                }
                if ("sslmode".equals(key)) {
                    if ("mysql".equals(engine)) {
                        String upper = val.toUpperCase(Locale.ROOT);
                        if (!Set.of("REQUIRED", "VERIFY_CA", "VERIFY_IDENTITY", "DISABLED").contains(upper)) {
                            throw new BusinessException("MySQL sslMode 仅支持 REQUIRED、VERIFY_CA、VERIFY_IDENTITY（或本机 DISABLED）");
                        }
                    } else {
                        String lower = val.toLowerCase(Locale.ROOT);
                        if (!Set.of("require", "verify-ca", "verify-full", "disable").contains(lower)) {
                            throw new BusinessException("openGauss sslmode 仅支持 require、verify-ca、verify-full（或本机 disable）");
                        }
                    }
                }
            }
        }
        DBUtil.TlsAssessment tls = DBUtil.assessTls(url);
        if (!tls.encrypted() && !DBUtil.isLoopbackUrl(url)) {
            throw new BusinessException("公网/远端数据库禁止明文连接，请启用 sslmode=require/verify-ca/verify-full 或 sslMode=REQUIRED/VERIFY_CA/VERIFY_IDENTITY");
        }
        return tls;
    }

    /** 测试和保存走同一校验，返回当前目标连接的 TLS 评估结果。 */
    public DBUtil.TlsAssessment verify(int userId, Settings settings, String password, boolean save) {
        Settings active = load(userId);
        String url = settings.url() == null ? "" : settings.url().trim();
        String user = settings.user() == null ? "" : settings.user().trim();
        DBUtil.TlsAssessment tls = validateUrl(url);
        if (user.isBlank()) {
            throw new BusinessException("请填写数据库用户名");
        }
        if ((password == null || password.isEmpty()) && (!active.url().equals(url) || !active.user().equals(user))) {
            throw new BusinessException("更改地址或用户名后，请重新输入数据库密码");
        }
        try (Connection conn = DBUtil.openCandidate(url, user, password)) {
            users.checkHospitalSchema(conn);
            if (!isAdmin(users.findByUsername(conn, "admin"))) {
                throw new BusinessException("目标库没有可用的 admin 管理员账号");
            }
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("试连目标库", e)
                    + "。请核对地址、账号密码、TLS 证书及 8 表结构。未修改配置。", e);
        }
        if (save) {
            try {
                authorize(userId);
                DBUtil.saveForRestart(url, user, password);
                saved = true;
            } catch (IOException | SQLException e) {
                throw new BusinessException("保存失败，请检查当前连接和本机配置文件写入权限", e);
            }
        }
        return tls;
    }
}

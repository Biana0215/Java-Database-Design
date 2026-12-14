package hospital.service;

import hospital.dao.SysUserDao;
import hospital.entity.SysUser;
import hospital.util.DBUtil;

import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 仅内置 admin 可管理本机连接。界面不接收现有的数据库密码。 */
public final class DatabaseConfigService {
    private static final Pattern URL = Pattern.compile(
            "jdbc:opengauss://([a-zA-Z0-9._-]+):([0-9]{1,5})/([a-zA-Z0-9_-]+)");
    private final SysUserDao users = new SysUserDao();
    // 与 DBUtil 的进程级配置快照同生命周期，防止重开窗口覆盖待生效的配置。
    private static volatile boolean saved;

    public record Settings(String url, String user) {}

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

    /** 测试和保存走同一校验，保存时始终重新试连。 */
    public void verify(int userId, Settings settings, String password, boolean save) {
        Settings active = load(userId);
        String url = settings.url().trim();
        String user = settings.user().trim();
        Matcher match = URL.matcher(url);
        if (!match.matches() || Integer.parseInt(match.group(2)) < 1 || Integer.parseInt(match.group(2)) > 65535) {
            throw new BusinessException("地址格式：jdbc:opengauss://主机:端口/库名，端口范围 1–65535");
        }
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
            throw new BusinessException("试连失败，请核对地址、数据库账号密码及 v1.2 表结构。未修改配置。", e);
        }
        if (save) {
            try {
                authorize(userId);
                DBUtil.saveForRestart(url, user, password);
                saved = true;
            } catch (IOException | SQLException e) {
                throw new BusinessException("保存失败，请检查当前连接和 db.properties 文件写入权限", e);
            }
        }
    }
}

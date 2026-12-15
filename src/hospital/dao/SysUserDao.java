package hospital.dao;

import hospital.entity.PageResult;
import hospital.entity.SysUser;
import hospital.util.DBUtil;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

/**
 * 系统用户数据访问类（双库兼容：openGauss + MySQL 8.4）。
 */
public class SysUserDao {

    public SysUser findByUsername(Connection conn, String username) throws SQLException {
        String sql = "select u.*, d.doctor_name "
                + "from sys_user u left join doctor d on u.doctor_id=d.doctor_id "
                + "where u.username=?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        }
    }

    public SysUser findById(Connection conn, int userId) throws SQLException {
        String sql = "select u.*, d.doctor_name "
                + "from sys_user u left join doctor d on u.doctor_id=d.doctor_id "
                + "where u.user_id=?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        }
    }

    public List<SysUser> findAll(Connection conn) throws SQLException {
        String sql = "select u.*, d.doctor_name "
                + "from sys_user u left join doctor d on u.doctor_id=d.doctor_id "
                + "order by u.user_id";
        List<SysUser> list = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(mapRow(rs));
            }
        }
        return list;
    }

    public PageResult<SysUser> searchPage(Connection conn, String keyword, String role, String status,
                                          int page, int pageSize) throws SQLException {
        StringBuilder where = new StringBuilder(" where 1=1");
        List<String> params = new ArrayList<>();
        if (keyword != null && !keyword.isBlank()) {
            where.append(" and (u.username like ? escape '!' or d.doctor_name like ? escape '!')");
            String pattern = DBUtil.toLikePattern(keyword.trim());
            params.add(pattern);
            params.add(pattern);
        }
        if (role != null && !role.isBlank()) {
            where.append(" and u.role=?");
            params.add(role.trim());
        }
        if (status != null && !status.isBlank()) {
            where.append(" and u.status=?");
            params.add(status.trim());
        }

        int total;
        String countSql = "select count(*) from sys_user u left join doctor d on u.doctor_id=d.doctor_id" + where;
        try (PreparedStatement ps = conn.prepareStatement(countSql)) {
            for (int i = 0; i < params.size(); i++) {
                ps.setString(i + 1, params.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                total = rs.next() ? rs.getInt(1) : 0;
            }
        }

        int safePageSize = Math.max(1, pageSize);
        int maxPage = total == 0 ? 1 : (total + safePageSize - 1) / safePageSize;
        int safePage = Math.max(1, Math.min(page, maxPage));
        int offset = (safePage - 1) * safePageSize;

        String sql = "select u.*, d.doctor_name "
                + "from sys_user u left join doctor d on u.doctor_id=d.doctor_id"
                + where + " order by u.user_id limit ? offset ?";
        List<SysUser> items = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            int i = 0;
            for (; i < params.size(); i++) {
                ps.setString(i + 1, params.get(i));
            }
            ps.setInt(i + 1, safePageSize);
            ps.setInt(i + 2, offset);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    items.add(mapRow(rs));
                }
            }
        }
        return new PageResult<>(items, safePage, safePageSize, total);
    }

    public int countEnabledAdmins(Connection conn) throws SQLException {
        String sql = "select count(*) from sys_user where role='管理员' and status='启用'";
        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    public int insert(Connection conn, SysUser user) throws SQLException {
        boolean linked = user.getPatientId() != null;
        String sql = "insert into sys_user (username, pwd_hash, role, doctor_id, status"
                + (linked ? ", patient_id) values (?, ?, ?, ?, ?, ?)" : ") values (?, ?, ?, ?, ?)");
        return DBUtil.executeInsertReturningId(conn, sql, "user_id", ps -> {
            ps.setString(1, user.getUsername());
            ps.setString(2, user.getPwdHash());
            ps.setString(3, user.getRole());
            if (user.getDoctorId() == null) {
                ps.setNull(4, Types.INTEGER);
            } else {
                ps.setInt(4, user.getDoctorId());
            }
            ps.setString(5, user.getStatus());
            if (linked) ps.setInt(6, user.getPatientId());
        });
    }

    public boolean updateUsername(Connection conn, int userId, String username) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("update sys_user set username=? where user_id=?")) {
            ps.setString(1, username);
            ps.setInt(2, userId);
            return ps.executeUpdate() == 1;
        }
    }

    public boolean updateStatus(Connection conn, int userId, String status) throws SQLException {
        String sql = "update sys_user set status=? where user_id=?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, status);
            ps.setInt(2, userId);
            return ps.executeUpdate() > 0;
        }
    }

    public boolean changePassword(Connection conn, int userId, String oldHash, String newHash)
            throws SQLException {
        String sql = "update sys_user set pwd_hash=? where user_id=? and status='启用' and lower(pwd_hash)=?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, newHash);
            ps.setInt(2, userId);
            ps.setString(3, oldHash);
            return ps.executeUpdate() == 1;
        }
    }

    public boolean updatePassword(Connection conn, int userId, String pwdHash) throws SQLException {
        String sql = "update sys_user set pwd_hash=? where user_id=?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, pwdHash);
            ps.setInt(2, userId);
            return ps.executeUpdate() > 0;
        }
    }

    /** 试连时只核对 8 张系统表和 v1.2 关键字段，不拉取业务记录。 */
    public void checkHospitalSchema(Connection conn) throws SQLException {
        String sql = "select s.dept_id, r.base_reg_fee, r.fee_adjust_reason, r.refund_operator_id "
                + "from schedule s, registration r, dept, doctor, patient, slot, charge, sys_user where 1=0";
        try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet ignored = ps.executeQuery()) {
            // 能执行查询即表明目标库提供上述字段。
        }
    }

    /** 兼容升级前的库，登录查询仍可用，患者操作明确提示升级。 */
    public boolean supportsPatientAccounts(Connection conn) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("select * from sys_user where 1=0");
             ResultSet rs = ps.executeQuery()) {
            for (int i = 1; i <= rs.getMetaData().getColumnCount(); i++) {
                if ("patient_id".equalsIgnoreCase(rs.getMetaData().getColumnLabel(i))) return true;
            }
            return false;
        }
    }

    public boolean updateRole(Connection conn, int userId, String role, Integer doctorId, Integer patientId)
            throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "update sys_user set role=?, doctor_id=?, patient_id=? where user_id=?")) {
            ps.setString(1, role);
            ps.setObject(2, doctorId, Types.INTEGER);
            ps.setObject(3, patientId, Types.INTEGER);
            ps.setInt(4, userId);
            return ps.executeUpdate() == 1;
        }
    }

    private SysUser mapRow(ResultSet rs) throws SQLException {
        SysUser user = new SysUser();
        user.setUserId(rs.getInt("user_id"));
        user.setUsername(rs.getString("username"));
        user.setPwdHash(rs.getString("pwd_hash"));
        user.setRole(rs.getString("role"));
        int doctorId = rs.getInt("doctor_id");
        if (!rs.wasNull()) {
            user.setDoctorId(doctorId);
        }
        for (int i = 1; i <= rs.getMetaData().getColumnCount(); i++) {
            if ("patient_id".equalsIgnoreCase(rs.getMetaData().getColumnLabel(i))) {
                int patientId = rs.getInt(i);
                if (!rs.wasNull()) user.setPatientId(patientId);
                break;
            }
        }
        user.setStatus(rs.getString("status"));
        user.setDoctorName(rs.getString("doctor_name"));
        return user;
    }
}

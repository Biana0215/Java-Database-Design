package hospital.dao;

import hospital.entity.Dept;
import hospital.entity.PageResult;
import hospital.util.DBUtil;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * 科室数据访问类（双库兼容：openGauss + MySQL 8.4）。
 */
public class DeptDao {

    public List<Dept> findAll(Connection conn) throws SQLException {
        String sql = "select dept_id, dept_name, dept_phone, location, status "
                + "from dept order by dept_id";
        List<Dept> list = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(mapRow(rs));
            }
        }
        return list;
    }

    public PageResult<Dept> searchPage(Connection conn, String keyword, String status, int page, int pageSize)
            throws SQLException {
        StringBuilder where = new StringBuilder(" where 1=1");
        List<Object> params = new ArrayList<>();
        if (keyword != null && !keyword.isBlank()) {
            where.append(" and (dept_name like ? escape '!' or location like ? escape '!' or dept_phone like ? escape '!')");
            String pattern = DBUtil.toLikePattern(keyword.trim());
            params.add(pattern);
            params.add(pattern);
            params.add(pattern);
        }
        if (status != null && !status.isBlank()) {
            where.append(" and status=?");
            params.add(status.trim());
        }

        int total;
        try (PreparedStatement ps = conn.prepareStatement("select count(*) from dept" + where)) {
            bind(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                total = rs.next() ? rs.getInt(1) : 0;
            }
        }

        int safePageSize = Math.max(1, pageSize);
        int maxPage = total == 0 ? 1 : (total + safePageSize - 1) / safePageSize;
        int safePage = Math.max(1, Math.min(page, maxPage));
        int offset = (safePage - 1) * safePageSize;

        List<Dept> items = new ArrayList<>();
        String sql = "select dept_id, dept_name, dept_phone, location, status from dept"
                + where + " order by dept_id limit ? offset ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            int idx = bind(ps, params);
            ps.setInt(idx, safePageSize);
            ps.setInt(idx + 1, offset);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    items.add(mapRow(rs));
                }
            }
        }
        return new PageResult<>(items, safePage, safePageSize, total);
    }

    public List<Dept> findEnabled(Connection conn) throws SQLException {
        String sql = "select dept_id, dept_name, dept_phone, location, status "
                + "from dept where status='启用' order by dept_id";
        List<Dept> list = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(mapRow(rs));
            }
        }
        return list;
    }

    public Dept findById(Connection conn, int deptId) throws SQLException {
        String sql = "select dept_id, dept_name, dept_phone, location, status "
                + "from dept where dept_id=?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, deptId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        }
    }

    public Dept findByName(Connection conn, String deptName) throws SQLException {
        String sql = "select dept_id, dept_name, dept_phone, location, status "
                + "from dept where dept_name=?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, deptName);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        }
    }

    public int insert(Connection conn, Dept dept) throws SQLException {
        String sql = "insert into dept (dept_name, dept_phone, location, status) values (?, ?, ?, ?)";
        return DBUtil.executeInsertReturningId(conn, sql, "dept_id", ps -> {
            ps.setString(1, dept.getDeptName());
            ps.setString(2, dept.getDeptPhone());
            ps.setString(3, dept.getLocation());
            ps.setString(4, dept.getStatus());
        });
    }

    public boolean update(Connection conn, Dept dept) throws SQLException {
        String sql = "update dept set dept_name=?, dept_phone=?, location=? where dept_id=?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, dept.getDeptName());
            ps.setString(2, dept.getDeptPhone());
            ps.setString(3, dept.getLocation());
            ps.setInt(4, dept.getDeptId());
            return ps.executeUpdate() > 0;
        }
    }

    public boolean updateStatus(Connection conn, int deptId, String status) throws SQLException {
        String sql = "update dept set status=? where dept_id=?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, status);
            ps.setInt(2, deptId);
            return ps.executeUpdate() > 0;
        }
    }

    private static int bind(PreparedStatement ps, List<Object> params) throws SQLException {
        for (int i = 0; i < params.size(); i++) {
            ps.setObject(i + 1, params.get(i));
        }
        return params.size() + 1;
    }

    private Dept mapRow(ResultSet rs) throws SQLException {
        Dept dept = new Dept();
        dept.setDeptId(rs.getInt("dept_id"));
        dept.setDeptName(rs.getString("dept_name"));
        dept.setDeptPhone(rs.getString("dept_phone"));
        dept.setLocation(rs.getString("location"));
        dept.setStatus(rs.getString("status"));
        return dept;
    }
}

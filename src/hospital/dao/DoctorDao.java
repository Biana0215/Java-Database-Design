package hospital.dao;

import hospital.entity.Doctor;
import hospital.entity.PageResult;
import hospital.util.DBUtil;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * 医生数据访问类（双库兼容：openGauss + MySQL 8.4）。
 */
public class DoctorDao {

    public List<Doctor> findAll(Connection conn) throws SQLException {
        String sql = "select d.doctor_id, d.doctor_name, d.dept_id, d.title, "
                + "d.reg_fee, d.phone, d.status, dp.dept_name "
                + "from doctor d join dept dp on d.dept_id=dp.dept_id "
                + "order by d.doctor_id";
        List<Doctor> list = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(mapRow(rs));
            }
        }
        return list;
    }

    public PageResult<Doctor> searchPage(Connection conn, Integer deptId, String keyword, String status,
                                         int page, int pageSize) throws SQLException {
        StringBuilder where = new StringBuilder(" where 1=1");
        List<Object> params = new ArrayList<>();
        if (deptId != null && deptId > 0) {
            where.append(" and d.dept_id=?");
            params.add(deptId);
        }
        if (keyword != null && !keyword.isBlank()) {
            where.append(" and (d.doctor_name like ? escape '!' or d.title like ? escape '!' or d.phone like ? escape '!')");
            String pattern = DBUtil.toLikePattern(keyword.trim());
            params.add(pattern);
            params.add(pattern);
            params.add(pattern);
        }
        if (status != null && !status.isBlank()) {
            where.append(" and d.status=?");
            params.add(status.trim());
        }

        int total;
        String countSql = "select count(*) from doctor d join dept dp on d.dept_id=dp.dept_id" + where;
        try (PreparedStatement ps = conn.prepareStatement(countSql)) {
            bind(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                total = rs.next() ? rs.getInt(1) : 0;
            }
        }

        int safePageSize = Math.max(1, pageSize);
        int maxPage = total == 0 ? 1 : (total + safePageSize - 1) / safePageSize;
        int safePage = Math.max(1, Math.min(page, maxPage));
        int offset = (safePage - 1) * safePageSize;

        List<Doctor> items = new ArrayList<>();
        String sql = "select d.doctor_id, d.doctor_name, d.dept_id, d.title, "
                + "d.reg_fee, d.phone, d.status, dp.dept_name "
                + "from doctor d join dept dp on d.dept_id=dp.dept_id"
                + where + " order by d.doctor_id limit ? offset ?";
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

    public List<Doctor> findActiveByDept(Connection conn, int deptId) throws SQLException {
        String sql = "select d.doctor_id, d.doctor_name, d.dept_id, d.title, "
                + "d.reg_fee, d.phone, d.status, dp.dept_name "
                + "from doctor d join dept dp on d.dept_id=dp.dept_id "
                + "where d.dept_id=? and d.status='在职' "
                + "order by d.title, d.doctor_id";
        List<Doctor> list = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, deptId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        }
        return list;
    }

    public Doctor findById(Connection conn, int doctorId) throws SQLException {
        String sql = "select d.doctor_id, d.doctor_name, d.dept_id, d.title, "
                + "d.reg_fee, d.phone, d.status, dp.dept_name "
                + "from doctor d join dept dp on d.dept_id=dp.dept_id "
                + "where d.doctor_id=?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, doctorId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        }
    }

    public int insert(Connection conn, Doctor doctor) throws SQLException {
        String sql = "insert into doctor (doctor_name, dept_id, title, reg_fee, phone, status) "
                + "values (?, ?, ?, ?, ?, ?)";
        return DBUtil.executeInsertReturningId(conn, sql, "doctor_id", ps -> {
            ps.setString(1, doctor.getDoctorName());
            ps.setInt(2, doctor.getDeptId());
            ps.setString(3, doctor.getTitle());
            ps.setBigDecimal(4, doctor.getRegFee());
            ps.setString(5, doctor.getPhone());
            ps.setString(6, doctor.getStatus());
        });
    }

    public boolean update(Connection conn, Doctor doctor) throws SQLException {
        String sql = "update doctor set doctor_name=?, dept_id=?, title=?, "
                + "reg_fee=?, phone=?, status=? where doctor_id=?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, doctor.getDoctorName());
            ps.setInt(2, doctor.getDeptId());
            ps.setString(3, doctor.getTitle());
            ps.setBigDecimal(4, doctor.getRegFee());
            ps.setString(5, doctor.getPhone());
            ps.setString(6, doctor.getStatus());
            ps.setInt(7, doctor.getDoctorId());
            return ps.executeUpdate() > 0;
        }
    }

    public boolean updateStatus(Connection conn, int doctorId, String status) throws SQLException {
        String sql = "update doctor set status=? where doctor_id=?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, status);
            ps.setInt(2, doctorId);
            return ps.executeUpdate() > 0;
        }
    }

    private static int bind(PreparedStatement ps, List<Object> params) throws SQLException {
        for (int i = 0; i < params.size(); i++) {
            Object v = params.get(i);
            if (v instanceof Integer iv) {
                ps.setInt(i + 1, iv);
            } else {
                ps.setString(i + 1, String.valueOf(v));
            }
        }
        return params.size() + 1;
    }

    private Doctor mapRow(ResultSet rs) throws SQLException {
        Doctor doctor = new Doctor();
        doctor.setDoctorId(rs.getInt("doctor_id"));
        doctor.setDoctorName(rs.getString("doctor_name"));
        doctor.setDeptId(rs.getInt("dept_id"));
        doctor.setTitle(rs.getString("title"));
        doctor.setRegFee(rs.getBigDecimal("reg_fee"));
        doctor.setPhone(rs.getString("phone"));
        doctor.setStatus(rs.getString("status"));
        doctor.setDeptName(rs.getString("dept_name"));
        return doctor;
    }
}

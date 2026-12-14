package hospital.dao;

import hospital.entity.PageResult;
import hospital.entity.Patient;
import hospital.util.DBUtil;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 患者数据访问类（双库兼容：openGauss + MySQL 8.4，支持真分页与安全 LIKE 转义）。
 */
public class PatientDao {

    public Patient findById(Connection conn, int patientId) throws SQLException {
        String sql = "select patient_id, patient_name, gender, birth_date, id_card, "
                + "phone, address, create_time from patient where patient_id=?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, patientId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        }
    }

    public Patient findByIdCard(Connection conn, String idCard) throws SQLException {
        String sql = "select patient_id, patient_name, gender, birth_date, id_card, "
                + "phone, address, create_time from patient where id_card=?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, idCard);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        }
    }

    /** 兼容旧调用，默认返回第 1 页最多 200 条。 */
    public List<Patient> search(Connection conn, String keyword) throws SQLException {
        return searchPage(conn, keyword, null, 1, 200).items();
    }

    /**
     * 双库真分页查询：按姓名、证件号、电话或住址模糊匹配，可选性别筛选。
     */
    public PageResult<Patient> searchPage(Connection conn, String keyword, String gender,
                                          int page, int pageSize) throws SQLException {
        StringBuilder where = new StringBuilder(" where 1=1");
        List<String> params = new ArrayList<>();
        if (keyword != null && !keyword.isBlank()) {
            where.append(" and (patient_name like ? escape '!' or id_card like ? escape '!'"
                    + " or phone like ? escape '!' or address like ? escape '!')");
            String likeValue = DBUtil.toLikePattern(keyword.trim());
            params.add(likeValue);
            params.add(likeValue);
            params.add(likeValue);
            params.add(likeValue);
        }
        if (gender != null && !gender.isBlank()) {
            where.append(" and gender=?");
            params.add(gender.trim());
        }

        int total;
        try (PreparedStatement ps = conn.prepareStatement("select count(*) from patient" + where)) {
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

        List<Patient> list = new ArrayList<>();
        String sql = "select patient_id, patient_name, gender, birth_date, id_card, "
                + "phone, address, create_time from patient"
                + where + " order by patient_id desc limit ? offset ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            int i = 0;
            for (; i < params.size(); i++) {
                ps.setString(i + 1, params.get(i));
            }
            ps.setInt(i + 1, safePageSize);
            ps.setInt(i + 2, offset);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        }
        return new PageResult<>(list, safePage, safePageSize, total);
    }

    public int insert(Connection conn, Patient patient) throws SQLException {
        String sql = "insert into patient (patient_name, gender, birth_date, id_card, "
                + "phone, address, create_time) "
                + "values (?, ?, ?, ?, ?, ?, coalesce(?, current_timestamp))";
        return DBUtil.executeInsertReturningId(conn, sql, "patient_id", ps -> {
            ps.setString(1, patient.getPatientName());
            ps.setString(2, patient.getGender());
            setNullableDate(ps, 3, patient.getBirthDate());
            ps.setString(4, patient.getIdCard());
            ps.setString(5, patient.getPhone());
            ps.setString(6, patient.getAddress());
            setNullableTimestamp(ps, 7, patient.getCreateTime());
        });
    }

    public boolean update(Connection conn, Patient patient) throws SQLException {
        String sql = "update patient set patient_name=?, gender=?, birth_date=?, "
                + "phone=?, address=? where patient_id=?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, patient.getPatientName());
            ps.setString(2, patient.getGender());
            setNullableDate(ps, 3, patient.getBirthDate());
            ps.setString(4, patient.getPhone());
            ps.setString(5, patient.getAddress());
            ps.setInt(6, patient.getPatientId());
            return ps.executeUpdate() > 0;
        }
    }

    private Patient mapRow(ResultSet rs) throws SQLException {
        Patient patient = new Patient();
        patient.setPatientId(rs.getInt("patient_id"));
        patient.setPatientName(rs.getString("patient_name"));
        patient.setGender(rs.getString("gender"));
        patient.setBirthDate(DBUtil.toLocalDate(rs, "birth_date"));
        patient.setIdCard(rs.getString("id_card"));
        patient.setPhone(rs.getString("phone"));
        patient.setAddress(rs.getString("address"));
        patient.setCreateTime(DBUtil.toLocalDateTime(rs, "create_time"));
        return patient;
    }

    private void setNullableDate(PreparedStatement ps, int index, LocalDate value) throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.DATE);
        } else {
            ps.setDate(index, Date.valueOf(value));
        }
    }

    private void setNullableTimestamp(PreparedStatement ps, int index, LocalDateTime value)
            throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.TIMESTAMP);
        } else {
            ps.setTimestamp(index, Timestamp.valueOf(value));
        }
    }
}

package hospital.dao;

import hospital.entity.PageResult;
import hospital.entity.Registration;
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
 * 挂号单数据访问类（双库兼容：openGauss + MySQL 8.4）。
 * 修复原版 findStoppedPending 中 MySQL 不支持的 strpos()，新增单表 FOR UPDATE 行锁与真分页查询。
 */
public class RegistrationDao {

    private static final String FROM_JOINS =
            " from registration r "
                    + "join patient p on r.patient_id=p.patient_id "
                    + "join slot sl on r.slot_id=sl.slot_id "
                    + "join schedule s on sl.schedule_id=s.schedule_id "
                    + "join dept dp on s.dept_id=dp.dept_id "
                    + "join doctor d on s.doctor_id=d.doctor_id "
                    + "left join sys_user op on r.operator_id=op.user_id "
                    + "left join sys_user u on r.refund_operator_id=u.user_id "
                    + "left join charge c on c.reg_id=r.reg_id";

    private static final String SELECT_COLUMNS =
            "select r.reg_id, r.patient_id, r.slot_id, r.reg_time, r.reg_type, "
                    + "r.reg_fee, r.status, r.operator_id, r.refund_time, r.refund_reason, "
                    + "r.base_reg_fee, r.fee_adjust_reason, "
                    + "op.username as operator_name, u.username as refund_operator_name, "
                    + "p.patient_name, p.gender as patient_gender, p.phone as patient_phone, "
                    + "d.doctor_id, d.doctor_name, dp.dept_name, s.work_date, s.period, s.status as schedule_status, "
                    + "sl.seq_no as slot_seq_no, "
                    + "c.amount as charged_amount, c.status as charge_status, "
                    + "c.pay_method as charge_pay_method, c.pay_time as charge_pay_time, "
                    + "c.refund_time as charge_refund_time"
                    + FROM_JOINS;

    public int insert(Connection conn, Registration registration) throws SQLException {
        String sql = "insert into registration (patient_id, slot_id, reg_time, reg_type, "
                + "reg_fee, status, operator_id, refund_time, refund_reason, base_reg_fee, fee_adjust_reason) "
                + "values (?, ?, coalesce(?, current_timestamp), ?, ?, ?, ?, ?, ?, ?, ?)";
        return DBUtil.executeInsertReturningId(conn, sql, "reg_id", ps -> {
            ps.setInt(1, registration.getPatientId());
            ps.setInt(2, registration.getSlotId());
            setNullableTimestamp(ps, 3, registration.getRegTime());
            ps.setString(4, registration.getRegType());
            ps.setBigDecimal(5, registration.getRegFee());
            ps.setString(6, registration.getStatus());
            if (registration.getOperatorId() == null) {
                ps.setNull(7, Types.INTEGER);
            } else {
                ps.setInt(7, registration.getOperatorId());
            }
            setNullableTimestamp(ps, 8, registration.getRefundTime());
            ps.setString(9, registration.getRefundReason());
            ps.setBigDecimal(10, registration.getBaseRegFee());
            ps.setString(11, registration.getFeeAdjustReason());
        });
    }

    public Registration findById(Connection conn, int regId) throws SQLException {
        String sql = SELECT_COLUMNS + " where r.reg_id=?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, regId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        }
    }

    /**
     * 仅锁定 registration 单表行以读取最新已提交状态（兼容 openGauss 与 MySQL 8.4 REPEATABLE-READ）。
     * 注意：不带 LEFT JOIN，避免 openGauss/PostgreSQL 报外连接不可加 FOR UPDATE 的错误。
     */
    public Registration findByIdForUpdate(Connection conn, int regId) throws SQLException {
        String sql = "select reg_id, patient_id, slot_id, reg_time, reg_type, reg_fee, status, "
                + "operator_id, refund_time, refund_reason, base_reg_fee, fee_adjust_reason "
                + "from registration where reg_id=? for update";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, regId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                Registration r = new Registration();
                r.setRegId(rs.getInt("reg_id"));
                r.setPatientId(rs.getInt("patient_id"));
                r.setSlotId(rs.getInt("slot_id"));
                r.setRegTime(DBUtil.toLocalDateTime(rs, "reg_time"));
                r.setRegType(rs.getString("reg_type"));
                r.setRegFee(rs.getBigDecimal("reg_fee"));
                r.setStatus(rs.getString("status"));
                int opId = rs.getInt("operator_id");
                if (!rs.wasNull()) {
                    r.setOperatorId(opId);
                }
                r.setRefundTime(DBUtil.toLocalDateTime(rs, "refund_time"));
                r.setRefundReason(rs.getString("refund_reason"));
                r.setBaseRegFee(rs.getBigDecimal("base_reg_fee"));
                r.setFeeAdjustReason(rs.getString("fee_adjust_reason"));
                return r;
            }
        }
    }

    /** 兼容原有调用：按单日挂号时间搜索（最多 500 条）。 */
    public List<Registration> search(Connection conn, Integer patientId, LocalDate date,
                                     Integer doctorId, String status) throws SQLException {
        return searchPage(conn, null, patientId, date, date, doctorId, status, null, false, 1, 500).items();
    }

    /**
     * 综合双库分页查询：支持关键词（单号/患者姓名/证件号/电话/医生）、患者、挂号日期范围、
     * 医生、挂号状态、收费状态（未收费/已收费/已退费）及停诊待处理模式。
     */
    public PageResult<Registration> searchPage(Connection conn, String keyword, Integer patientId,
                                               LocalDate fromDate, LocalDate toDate, Integer doctorId,
                                               String status, String chargeStatus, boolean stoppedPendingOnly,
                                               int page, int pageSize) throws SQLException {
        StringBuilder where = new StringBuilder(" where 1=1");
        List<Object> params = new ArrayList<>();

        if (stoppedPendingOnly) {
            where.append(" and s.status='停诊' and r.status='已挂号' and s.work_date>=?");
            params.add(Date.valueOf(LocalDate.now()));
        } else {
            if (fromDate != null) {
                where.append(" and r.reg_time >= ?");
                params.add(Timestamp.valueOf(fromDate.atStartOfDay()));
            }
            if (toDate != null) {
                where.append(" and r.reg_time < ?");
                params.add(Timestamp.valueOf(toDate.plusDays(1).atStartOfDay()));
            }
            if (status != null && !status.isBlank()) {
                where.append(" and r.status=?");
                params.add(status.trim());
            }
        }
        if (patientId != null) {
            where.append(" and r.patient_id=?");
            params.add(patientId);
        }
        if (doctorId != null && doctorId > 0) {
            where.append(" and s.doctor_id=?");
            params.add(doctorId);
        }
        if (chargeStatus != null && !chargeStatus.isBlank()) {
            String cs = chargeStatus.trim();
            if ("未收费".equals(cs)) {
                where.append(" and c.charge_id is null");
            } else {
                where.append(" and c.status=?");
                params.add(cs);
            }
        }
        if (keyword != null && !keyword.isBlank()) {
            String trimmed = keyword.trim();
            String like = DBUtil.toLikePattern(trimmed);
            if (trimmed.matches("\\d{1,9}")) {
                where.append(" and (r.reg_id=? or p.patient_name like ? escape '!'"
                        + " or p.phone like ? escape '!' or p.id_card like ? escape '!'"
                        + " or d.doctor_name like ? escape '!')");
                params.add(Integer.parseInt(trimmed));
                params.add(like);
                params.add(like);
                params.add(like);
                params.add(like);
            } else {
                where.append(" and (p.patient_name like ? escape '!'"
                        + " or p.phone like ? escape '!' or p.id_card like ? escape '!'"
                        + " or d.doctor_name like ? escape '!')");
                params.add(like);
                params.add(like);
                params.add(like);
                params.add(like);
            }
        }

        int total;
        try (PreparedStatement ps = conn.prepareStatement("select count(*)" + FROM_JOINS + where)) {
            bindParams(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                total = rs.next() ? rs.getInt(1) : 0;
            }
        }

        int safePageSize = Math.max(1, pageSize);
        int maxPage = total == 0 ? 1 : (total + safePageSize - 1) / safePageSize;
        int safePage = Math.max(1, Math.min(page, maxPage));
        int offset = (safePage - 1) * safePageSize;

        String order = stoppedPendingOnly ? " order by s.work_date asc, r.reg_id asc" : " order by r.reg_time desc, r.reg_id desc";
        String sql = SELECT_COLUMNS + where + order + " limit ? offset ?";
        List<Registration> list = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            int nextIndex = bindParams(ps, params);
            ps.setInt(nextIndex, safePageSize);
            ps.setInt(nextIndex + 1, offset);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        }
        return new PageResult<>(list, safePage, safePageSize, total);
    }

    /**
     * 双库兼容停诊待退单查询：使用标准 LIKE ... ESCAPE '!' 替代 openGauss 独有的 strpos()。
     */
    public List<Registration> findStoppedPending(Connection conn, LocalDate from, String keyword)
            throws SQLException {
        String kw = keyword == null ? "" : keyword.trim();
        String sql = SELECT_COLUMNS + " where s.status='停诊' and r.status='已挂号'"
                + " and s.work_date>=?"
                + (kw.isEmpty() ? "" : " and (p.patient_name like ? escape '!' or d.doctor_name like ? escape '!' or p.phone like ? escape '!')")
                + " order by s.work_date, r.reg_id limit 500";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setDate(1, Date.valueOf(from));
            if (!kw.isEmpty()) {
                String pattern = DBUtil.toLikePattern(kw);
                ps.setString(2, pattern);
                ps.setString(3, pattern);
                ps.setString(4, pattern);
            }
            try (ResultSet rs = ps.executeQuery()) {
                List<Registration> result = new ArrayList<>();
                while (rs.next()) {
                    result.add(mapRow(rs));
                }
                return result;
            }
        }
    }

    /** 统计某排班下仍处于“已挂号”状态的有效单数，用于停诊前影响评估。 */
    public int countActiveRegisteredBySchedule(Connection conn, int scheduleId) throws SQLException {
        String sql = "select count(*) from registration r join slot sl on sl.slot_id=r.slot_id "
                + "where sl.schedule_id=? and r.status='已挂号'";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, scheduleId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    /** 统计今天及以后停诊排班下待退号单总数，供门诊概览预警。 */
    public int countStoppedPending(Connection conn, LocalDate from) throws SQLException {
        String sql = "select count(*) from registration r "
                + "join slot sl on sl.slot_id=r.slot_id "
                + "join schedule s on s.schedule_id=sl.schedule_id "
                + "where s.status='停诊' and r.status='已挂号' and s.work_date>=?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setDate(1, Date.valueOf(from));
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    public List<Registration> findByDoctorAndDate(Connection conn, int doctorId, LocalDate date)
            throws SQLException {
        return findByDoctorAndDate(conn, doctorId, date, null, null);
    }

    public List<Registration> findByDoctorAndDate(Connection conn, int doctorId, LocalDate date,
                                                  String keyword, String statusFilter) throws SQLException {
        StringBuilder sql = new StringBuilder(SELECT_COLUMNS)
                .append(" where s.doctor_id=? and s.work_date=?")
                .append(" and (s.status='正常' or r.status='已就诊')");
        List<Object> params = new ArrayList<>();
        params.add(doctorId);
        params.add(Date.valueOf(date));
        if (statusFilter != null && !statusFilter.isBlank()) {
            sql.append(" and r.status=?");
            params.add(statusFilter.trim());
        } else {
            sql.append(" and r.status <> '已退号'");
        }
        if (keyword != null && !keyword.isBlank()) {
            String like = DBUtil.toLikePattern(keyword.trim());
            sql.append(" and (p.patient_name like ? escape '!' or p.phone like ? escape '!')");
            params.add(like);
            params.add(like);
        }
        sql.append(" order by case when s.period='上午' then 0 else 1 end, sl.seq_no, r.reg_time");

        List<Registration> list = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            bindParams(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        }
        return list;
    }

    public boolean markRefunded(Connection conn, int regId,
                                LocalDateTime refundTime, String reason, int operatorId) throws SQLException {
        String sql = "update registration set status='已退号', refund_time=?, "
                + "refund_reason=?, refund_operator_id=? where reg_id=? and status='已挂号'";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            setNullableTimestamp(ps, 1, refundTime);
            ps.setString(2, reason);
            ps.setInt(3, operatorId);
            ps.setInt(4, regId);
            return ps.executeUpdate() > 0;
        }
    }

    public boolean markVisited(Connection conn, int regId) throws SQLException {
        String sql = "update registration set status='已就诊' "
                + "where reg_id=? and status='已挂号'";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, regId);
            return ps.executeUpdate() > 0;
        }
    }

    private Registration mapRow(ResultSet rs) throws SQLException {
        Registration r = new Registration();
        r.setRegId(rs.getInt("reg_id"));
        r.setPatientId(rs.getInt("patient_id"));
        r.setSlotId(rs.getInt("slot_id"));
        r.setRegTime(DBUtil.toLocalDateTime(rs, "reg_time"));
        r.setRegType(rs.getString("reg_type"));
        r.setRegFee(rs.getBigDecimal("reg_fee"));
        r.setBaseRegFee(rs.getBigDecimal("base_reg_fee"));
        r.setFeeAdjustReason(rs.getString("fee_adjust_reason"));
        r.setOperatorName(rs.getString("operator_name"));
        r.setRefundOperatorName(rs.getString("refund_operator_name"));
        r.setChargedAmount(rs.getBigDecimal("charged_amount"));
        r.setChargeStatus(rs.getString("charge_status"));
        r.setChargePayMethod(rs.getString("charge_pay_method"));
        r.setChargePayTime(DBUtil.toLocalDateTime(rs, "charge_pay_time"));
        r.setChargeRefundTime(DBUtil.toLocalDateTime(rs, "charge_refund_time"));
        r.setStatus(rs.getString("status"));
        int operatorId = rs.getInt("operator_id");
        if (!rs.wasNull()) {
            r.setOperatorId(operatorId);
        }
        r.setRefundTime(DBUtil.toLocalDateTime(rs, "refund_time"));
        r.setRefundReason(rs.getString("refund_reason"));
        r.setPatientName(rs.getString("patient_name"));
        r.setPatientGender(rs.getString("patient_gender"));
        r.setPatientPhone(rs.getString("patient_phone"));
        r.setDoctorId(rs.getInt("doctor_id"));
        r.setDoctorName(rs.getString("doctor_name"));
        r.setDeptName(rs.getString("dept_name"));
        r.setWorkDate(DBUtil.toLocalDate(rs, "work_date"));
        r.setPeriod(rs.getString("period"));
        r.setScheduleStatus(rs.getString("schedule_status"));
        int seqNo = rs.getInt("slot_seq_no");
        if (!rs.wasNull()) {
            r.setSlotSeqNo(seqNo);
        }
        return r;
    }

    private int bindParams(PreparedStatement ps, List<Object> params) throws SQLException {
        for (int i = 0; i < params.size(); i++) {
            Object value = params.get(i);
            int index = i + 1;
            if (value instanceof Integer intValue) {
                ps.setInt(index, intValue);
            } else if (value instanceof String stringValue) {
                ps.setString(index, stringValue);
            } else if (value instanceof Date dateValue) {
                ps.setDate(index, dateValue);
            } else if (value instanceof Timestamp tsValue) {
                ps.setTimestamp(index, tsValue);
            } else {
                ps.setObject(index, value);
            }
        }
        return params.size() + 1;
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

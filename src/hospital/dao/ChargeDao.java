package hospital.dao;

import hospital.entity.Charge;
import hospital.util.DBUtil;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;

/**
 * 收费单数据访问类（双库兼容：openGauss + MySQL 8.4）。
 */
public class ChargeDao {

    public int insert(Connection conn, Charge charge) throws SQLException {
        String sql = "insert into charge (reg_id, amount, pay_method, pay_time, "
                + "refund_time, status, operator_id) "
                + "values (?, ?, ?, coalesce(?, current_timestamp), ?, ?, ?)";
        return DBUtil.executeInsertReturningId(conn, sql, "charge_id", ps -> {
            ps.setInt(1, charge.getRegId());
            ps.setBigDecimal(2, charge.getAmount());
            ps.setString(3, charge.getPayMethod());
            setNullableTimestamp(ps, 4, charge.getPayTime());
            setNullableTimestamp(ps, 5, charge.getRefundTime());
            ps.setString(6, charge.getStatus());
            if (charge.getOperatorId() == null) {
                ps.setNull(7, Types.INTEGER);
            } else {
                ps.setInt(7, charge.getOperatorId());
            }
        });
    }

    public Charge findByRegId(Connection conn, int regId) throws SQLException {
        String sql = "select charge_id, reg_id, amount, pay_method, pay_time, "
                + "refund_time, status, operator_id from charge where reg_id=?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, regId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        }
    }

    /**
     * 锁定当前收费单读取最新已提交状态：
     * 在 MySQL REPEATABLE-READ 隔离级别下避免读取事务开始前的旧 MVCC 快照，
     * 彻底杜绝“退号与收费并发导致已退号仍显示已收费”的不一致问题。
     */
    public Charge findByRegIdForUpdate(Connection conn, int regId) throws SQLException {
        String sql = "select charge_id, reg_id, amount, pay_method, pay_time, "
                + "refund_time, status, operator_id from charge where reg_id=? for update";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, regId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        }
    }

    public boolean markRefunded(Connection conn, int chargeId, LocalDateTime refundTime)
            throws SQLException {
        String sql = "update charge set status='已退费', refund_time=? "
                + "where charge_id=? and status='已收费'";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            setNullableTimestamp(ps, 1, refundTime);
            ps.setInt(2, chargeId);
            return ps.executeUpdate() > 0;
        }
    }

    private Charge mapRow(ResultSet rs) throws SQLException {
        Charge charge = new Charge();
        charge.setChargeId(rs.getInt("charge_id"));
        charge.setRegId(rs.getInt("reg_id"));
        charge.setAmount(rs.getBigDecimal("amount"));
        charge.setPayMethod(rs.getString("pay_method"));
        charge.setPayTime(DBUtil.toLocalDateTime(rs, "pay_time"));
        charge.setRefundTime(DBUtil.toLocalDateTime(rs, "refund_time"));
        charge.setStatus(rs.getString("status"));
        int operatorId = rs.getInt("operator_id");
        if (!rs.wasNull()) {
            charge.setOperatorId(operatorId);
        }
        return charge;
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

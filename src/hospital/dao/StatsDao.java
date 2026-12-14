package hospital.dao;

import hospital.entity.stat.DailyPaymentStat;
import hospital.entity.stat.DeptCountStat;
import hospital.entity.stat.IncomeStat;
import hospital.entity.stat.RateStat;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 统计报表数据访问类（双库兼容：openGauss + MySQL 8.4 ONLY_FULL_GROUP_BY）。
 */
public class StatsDao {

    public List<DeptCountStat> countRegByDept(Connection conn, LocalDate from, LocalDate to)
            throws SQLException {
        String sql = "select d.dept_name as dept_name, count(r.reg_id) as reg_count "
                + "from dept d "
                + "left join schedule s on s.dept_id = d.dept_id "
                + "left join slot sl on sl.schedule_id = s.schedule_id "
                + "left join registration r on r.slot_id = sl.slot_id "
                + "    and r.reg_time >= ? and r.reg_time < ? "
                + "group by d.dept_id, d.dept_name "
                + "order by count(r.reg_id) desc, d.dept_name";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setTimestamp(1, startOfDay(from));
            ps.setTimestamp(2, startOfNextDay(to));
            try (ResultSet rs = ps.executeQuery()) {
                List<DeptCountStat> result = new ArrayList<>();
                while (rs.next()) {
                    result.add(new DeptCountStat(rs.getString("dept_name"), rs.getInt("reg_count")));
                }
                return result;
            }
        }
    }

    public List<DeptCountStat> countRegByDoctor(Connection conn, LocalDate from, LocalDate to)
            throws SQLException {
        String sql = "select d.dept_name, doc.doctor_name, doc.doctor_id, count(r.reg_id) as reg_count "
                + "from schedule s join dept d on d.dept_id = s.dept_id "
                + "join doctor doc on doc.doctor_id = s.doctor_id "
                + "left join slot sl on sl.schedule_id = s.schedule_id "
                + "left join registration r on r.slot_id = sl.slot_id "
                + "and r.reg_time >= ? and r.reg_time < ? "
                + "group by d.dept_name, doc.doctor_id, doc.doctor_name "
                + "order by d.dept_name, count(r.reg_id) desc, doc.doctor_id";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setTimestamp(1, startOfDay(from));
            ps.setTimestamp(2, startOfNextDay(to));
            try (ResultSet rs = ps.executeQuery()) {
                List<DeptCountStat> result = new ArrayList<>();
                while (rs.next()) {
                    String label = rs.getString("dept_name") + " / " + rs.getString("doctor_name")
                            + "（" + rs.getInt("doctor_id") + "）";
                    result.add(new DeptCountStat(label, rs.getInt("reg_count")));
                }
                return result;
            }
        }
    }

    public List<RateStat> slotUsageByDept(Connection conn, LocalDate from, LocalDate to)
            throws SQLException {
        String sql = "select d.dept_name as dept_name, "
                + "count(sl.slot_id) as total_count, "
                + "sum(case when sl.status = '已挂' then 1 else 0 end) as hit_count "
                + "from dept d "
                + "left join schedule s on s.dept_id = d.dept_id "
                + "    and s.work_date >= ? and s.work_date < ? "
                + "left join slot sl on sl.schedule_id = s.schedule_id "
                + "group by d.dept_id, d.dept_name "
                + "order by d.dept_name";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setDate(1, Date.valueOf(from));
            ps.setDate(2, Date.valueOf(to.plusDays(1)));
            try (ResultSet rs = ps.executeQuery()) {
                List<RateStat> result = new ArrayList<>();
                while (rs.next()) {
                    int total = rs.getInt("total_count");
                    int hit = intOrZero(rs, "hit_count");
                    result.add(new RateStat(rs.getString("dept_name"), total, hit, rateOf(hit, total)));
                }
                return result;
            }
        }
    }

    public List<RateStat> refundRateByDept(Connection conn, LocalDate from, LocalDate to)
            throws SQLException {
        String sql = "select d.dept_name as dept_name, "
                + "count(r.reg_id) as total_count, "
                + "sum(case when r.status = '已退号' then 1 else 0 end) as hit_count "
                + "from dept d "
                + "left join schedule s on s.dept_id = d.dept_id "
                + "left join slot sl on sl.schedule_id = s.schedule_id "
                + "left join registration r on r.slot_id = sl.slot_id "
                + "    and r.reg_time >= ? and r.reg_time < ? "
                + "group by d.dept_id, d.dept_name "
                + "order by d.dept_name";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setTimestamp(1, startOfDay(from));
            ps.setTimestamp(2, startOfNextDay(to));
            try (ResultSet rs = ps.executeQuery()) {
                List<RateStat> result = new ArrayList<>();
                while (rs.next()) {
                    int total = rs.getInt("total_count");
                    int hit = intOrZero(rs, "hit_count");
                    result.add(new RateStat(rs.getString("dept_name"), total, hit, rateOf(hit, total)));
                }
                return result;
            }
        }
    }

    public List<IncomeStat> incomeByDept(Connection conn, LocalDate from, LocalDate to)
            throws SQLException {
        String sql = "select d.dept_name as dept_name, "
                + "coalesce(sum(c.amount), 0) as total_amount, "
                + "count(c.charge_id) as charge_count "
                + "from dept d "
                + "left join schedule s on s.dept_id = d.dept_id "
                + "left join slot sl on sl.schedule_id = s.schedule_id "
                + "left join registration r on r.slot_id = sl.slot_id "
                + "left join charge c on c.reg_id = r.reg_id "
                + "    and c.pay_time >= ? and c.pay_time < ? "
                + "group by d.dept_id, d.dept_name "
                + "order by coalesce(sum(c.amount), 0) desc, d.dept_name";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setTimestamp(1, startOfDay(from));
            ps.setTimestamp(2, startOfNextDay(to));
            try (ResultSet rs = ps.executeQuery()) {
                List<IncomeStat> result = new ArrayList<>();
                while (rs.next()) {
                    BigDecimal amount = rs.getBigDecimal("total_amount");
                    result.add(new IncomeStat(rs.getString("dept_name"),
                            amount == null ? BigDecimal.ZERO : amount,
                            rs.getInt("charge_count")));
                }
                return result;
            }
        }
    }

    public List<DailyPaymentStat> dailySummary(Connection conn, LocalDate date) throws SQLException {
        String sql = "select coalesce(pay_method, '未填写') as label, "
                + "sum(case when is_refund=0 then 1 else 0 end) as payment_count, "
                + "coalesce(sum(case when is_refund=0 then amount else 0 end), 0) as payment_amount, "
                + "sum(case when is_refund=1 then 1 else 0 end) as refund_count, "
                + "coalesce(sum(case when is_refund=1 then amount else 0 end), 0) as refund_amount "
                + "from (select pay_method, amount, 0 as is_refund from charge "
                + "where pay_time >= ? and pay_time < ? "
                + "union all select pay_method, amount, 1 as is_refund from charge "
                + "where status='已退费' and refund_time >= ? and refund_time < ?) events "
                + "group by coalesce(pay_method, '未填写') order by label";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setTimestamp(1, startOfDay(date));
            ps.setTimestamp(2, startOfNextDay(date));
            ps.setTimestamp(3, startOfDay(date));
            ps.setTimestamp(4, startOfNextDay(date));
            try (ResultSet rs = ps.executeQuery()) {
                List<DailyPaymentStat> result = new ArrayList<>();
                while (rs.next()) {
                    BigDecimal payAmt = rs.getBigDecimal("payment_amount");
                    BigDecimal refAmt = rs.getBigDecimal("refund_amount");
                    result.add(new DailyPaymentStat(rs.getString("label"),
                            rs.getInt("payment_count"), payAmt == null ? BigDecimal.ZERO : payAmt,
                            rs.getInt("refund_count"), refAmt == null ? BigDecimal.ZERO : refAmt));
                }
                return result;
            }
        }
    }

    private static double rateOf(int hit, int total) {
        if (total <= 0) {
            return 0.0;
        }
        return Math.round(hit * 1000.0 / total) / 10.0;
    }

    private static int intOrZero(ResultSet rs, String column) throws SQLException {
        int value = rs.getInt(column);
        return rs.wasNull() ? 0 : value;
    }

    private static Timestamp startOfDay(LocalDate date) {
        return Timestamp.valueOf(date.atStartOfDay());
    }

    private static Timestamp startOfNextDay(LocalDate date) {
        return Timestamp.valueOf(date.plusDays(1).atStartOfDay());
    }
}

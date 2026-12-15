package hospital.dao;

import hospital.entity.BookableSchedule;
import hospital.entity.PageResult;
import hospital.entity.Schedule;
import hospital.util.DBUtil;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 排班数据访问类（双库兼容：openGauss + MySQL 8.4）。
 * 新增单条聚合查询 searchWithStats，彻底消除 SchedulePanel 与 ScheduleQueryPanel 的 N+1 远端查询卡顿。
 */
public class ScheduleDao {

    public List<BookableSchedule> findBookable(Connection conn, LocalDate from) throws SQLException {
        String sql = "select s.schedule_id, s.dept_id, dp.dept_name, d.doctor_id, d.doctor_name, "
                + "d.title, s.work_date, s.period, d.reg_fee from schedule s "
                + "join doctor d on d.doctor_id=s.doctor_id and d.dept_id=s.dept_id "
                + "join dept dp on dp.dept_id=s.dept_id "
                + "where s.work_date>=? and s.status='正常' and d.status='在职' and dp.status='启用' "
                + "and exists (select 1 from slot sl where sl.schedule_id=s.schedule_id and sl.status='可挂') "
                + "order by s.work_date, case when s.period='上午' then 0 else 1 end, s.dept_id, s.doctor_id";
        List<BookableSchedule> available = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setDate(1, Date.valueOf(from));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    available.add(new BookableSchedule(rs.getInt("schedule_id"), rs.getInt("dept_id"),
                            rs.getString("dept_name"), rs.getInt("doctor_id"), rs.getString("doctor_name"),
                            rs.getString("title"), rs.getDate("work_date").toLocalDate(), rs.getString("period"),
                            rs.getBigDecimal("reg_fee")));
                }
            }
        }
        return available;
    }

    public List<Schedule> findByDeptAndDate(Connection conn, int deptId, LocalDate date)
            throws SQLException {
        return searchWithStats(conn, deptId, date, date, null, null, 1, 200).items();
    }

    /**
     * 单 SQL 聚合分页查询：一次性返回科室名、医生名、职称、可挂数、已挂数、停用数。
     * 完全遵守 MySQL 8.4 ONLY_FULL_GROUP_BY 规范与 openGauss GROUP BY 规范。
     */
    public PageResult<Schedule> searchWithStats(Connection conn, Integer deptId,
                                                LocalDate fromDate, LocalDate toDate,
                                                Integer doctorId, String status,
                                                int page, int pageSize) throws SQLException {
        StringBuilder where = new StringBuilder(" where 1=1");
        List<Object> params = new ArrayList<>();
        if (deptId != null && deptId > 0) {
            where.append(" and s.dept_id=?");
            params.add(deptId);
        }
        if (fromDate != null) {
            where.append(" and s.work_date >= ?");
            params.add(Date.valueOf(fromDate));
        }
        if (toDate != null) {
            where.append(" and s.work_date <= ?");
            params.add(Date.valueOf(toDate));
        }
        if (doctorId != null && doctorId > 0) {
            where.append(" and s.doctor_id=?");
            params.add(doctorId);
        }
        if (status != null && !status.isBlank()) {
            where.append(" and s.status=?");
            params.add(status.trim());
        }

        int total;
        String countSql = "select count(*) from schedule s" + where;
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

        String sql = "select s.schedule_id, s.doctor_id, s.dept_id, s.work_date, s.period, "
                + "s.slot_total, s.status, d.doctor_name, d.title as doctor_title, dp.dept_name, "
                + "coalesce(sum(case when sl.status='可挂' then 1 else 0 end), 0) as available_count, "
                + "coalesce(sum(case when sl.status='已挂' then 1 else 0 end), 0) as booked_count, "
                + "coalesce(sum(case when sl.status='停用' then 1 else 0 end), 0) as stopped_count "
                + "from schedule s "
                + "join doctor d on s.doctor_id=d.doctor_id "
                + "join dept dp on s.dept_id=dp.dept_id "
                + "left join slot sl on sl.schedule_id=s.schedule_id"
                + where
                + " group by s.schedule_id, s.doctor_id, s.dept_id, s.work_date, s.period, "
                + "s.slot_total, s.status, d.doctor_name, d.title, dp.dept_name "
                + "order by s.work_date asc, case when s.period='上午' then 0 else 1 end, s.dept_id, s.doctor_id "
                + "limit ? offset ?";

        List<Schedule> list = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            int nextIdx = bind(ps, params);
            ps.setInt(nextIdx, safePageSize);
            ps.setInt(nextIdx + 1, offset);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRowWithStats(rs));
                }
            }
        }
        return new PageResult<>(list, safePage, safePageSize, total);
    }

    public List<Schedule> findByDoctor(Connection conn, int doctorId) throws SQLException {
        String sql = "select s.schedule_id, s.doctor_id, s.dept_id, s.work_date, s.period, "
                + "s.slot_total, s.status, d.doctor_name, d.title as doctor_title, dp.dept_name "
                + "from schedule s join doctor d on s.doctor_id=d.doctor_id "
                + "join dept dp on s.dept_id=dp.dept_id "
                + "where s.doctor_id=? "
                + "order by s.work_date desc, case when s.period='上午' then 0 else 1 end";
        List<Schedule> list = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, doctorId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapBasicRow(rs));
                }
            }
        }
        return list;
    }

    public Schedule findById(Connection conn, int scheduleId) throws SQLException {
        String sql = "select s.schedule_id, s.doctor_id, s.dept_id, s.work_date, s.period, "
                + "s.slot_total, s.status, d.doctor_name, d.title as doctor_title, dp.dept_name "
                + "from schedule s join doctor d on s.doctor_id=d.doctor_id "
                + "join dept dp on s.dept_id=dp.dept_id "
                + "where s.schedule_id=?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, scheduleId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapBasicRow(rs) : null;
            }
        }
    }

    /** 业务写入先锁住排班单表行，再检查单据与号源。锁随事务提交/回滚释放。 */
    public Schedule lockById(Connection conn, int scheduleId) throws SQLException {
        String sql = "select schedule_id, doctor_id, dept_id, work_date, period, slot_total, status "
                + "from schedule where schedule_id=? for update";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, scheduleId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                Schedule schedule = new Schedule();
                schedule.setScheduleId(rs.getInt("schedule_id"));
                schedule.setDoctorId(rs.getInt("doctor_id"));
                schedule.setDeptId(rs.getInt("dept_id"));
                schedule.setWorkDate(DBUtil.toLocalDate(rs, "work_date"));
                schedule.setPeriod(rs.getString("period"));
                schedule.setSlotTotal(rs.getInt("slot_total"));
                schedule.setStatus(rs.getString("status"));
                return schedule;
            }
        }
    }

    public boolean existsByDoctorDatePeriod(Connection conn, int doctorId,
                                            LocalDate date, String period) throws SQLException {
        String sql = "select 1 from schedule "
                + "where doctor_id=? and work_date=? and period=? limit 1";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, doctorId);
            ps.setDate(2, Date.valueOf(date));
            ps.setString(3, period);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public int insert(Connection conn, Schedule schedule) throws SQLException {
        String sql = "insert into schedule (doctor_id, dept_id, work_date, period, slot_total, status) "
                + "values (?, ?, ?, ?, ?, ?)";
        return DBUtil.executeInsertReturningId(conn, sql, "schedule_id", ps -> {
            ps.setInt(1, schedule.getDoctorId());
            ps.setInt(2, schedule.getDeptId());
            ps.setDate(3, Date.valueOf(schedule.getWorkDate()));
            ps.setString(4, schedule.getPeriod());
            ps.setInt(5, schedule.getSlotTotal());
            ps.setString(6, schedule.getStatus());
        });
    }

    public boolean updateStatus(Connection conn, int scheduleId, String status) throws SQLException {
        String sql = "update schedule set status=? where schedule_id=?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, status);
            ps.setInt(2, scheduleId);
            return ps.executeUpdate() > 0;
        }
    }

    private static int bind(PreparedStatement ps, List<Object> params) throws SQLException {
        for (int i = 0; i < params.size(); i++) {
            Object v = params.get(i);
            int idx = i + 1;
            if (v instanceof Integer iv) {
                ps.setInt(idx, iv);
            } else if (v instanceof Date dv) {
                ps.setDate(idx, dv);
            } else {
                ps.setString(idx, String.valueOf(v));
            }
        }
        return params.size() + 1;
    }

    private Schedule mapBasicRow(ResultSet rs) throws SQLException {
        Schedule s = new Schedule();
        s.setScheduleId(rs.getInt("schedule_id"));
        s.setDoctorId(rs.getInt("doctor_id"));
        s.setDeptId(rs.getInt("dept_id"));
        s.setWorkDate(DBUtil.toLocalDate(rs, "work_date"));
        s.setPeriod(rs.getString("period"));
        s.setSlotTotal(rs.getInt("slot_total"));
        s.setStatus(rs.getString("status"));
        s.setDoctorName(rs.getString("doctor_name"));
        s.setDoctorTitle(rs.getString("doctor_title"));
        s.setDeptName(rs.getString("dept_name"));
        return s;
    }

    private Schedule mapRowWithStats(ResultSet rs) throws SQLException {
        Schedule s = mapBasicRow(rs);
        s.setAvailableCount(rs.getInt("available_count"));
        s.setBookedCount(rs.getInt("booked_count"));
        s.setStoppedCount(rs.getInt("stopped_count"));
        return s;
    }
}

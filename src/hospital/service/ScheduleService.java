package hospital.service;

import hospital.dao.DeptDao;
import hospital.dao.DoctorDao;
import hospital.dao.RegistrationDao;
import hospital.dao.ScheduleDao;
import hospital.dao.SlotDao;
import hospital.entity.BookableSchedule;
import hospital.entity.Dept;
import hospital.entity.Doctor;
import hospital.entity.PageResult;
import hospital.entity.Schedule;
import hospital.util.DBUtil;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 排班业务类：单 SQL 聚合分页查询、多行批量放号、停诊前影响评估与后端管理员鉴权。
 */
public class ScheduleService {

    public record StopImpact(Schedule schedule, int availableSlots, int pendingRegistrations) {
    }

    public record StopResult(int disabledSlots, int pendingRegistrations) {
    }

    private final ScheduleDao scheduleDao = new ScheduleDao();
    private final SlotDao slotDao = new SlotDao();
    private final DeptDao deptDao = new DeptDao();
    private final DoctorDao doctorDao = new DoctorDao();
    private final RegistrationDao registrationDao = new RegistrationDao();

    public List<BookableSchedule> listBookable() {
        try (Connection conn = DBUtil.getConnection()) {
            LocalDateTime now = LocalDateTime.now();
            return scheduleDao.findBookable(conn, now.toLocalDate()).stream()
                    .filter(s -> BookingDeadline.isOpen(s.date(), s.period(), now)).toList();
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("查询可预约排班", e), e);
        }
    }

    public List<Schedule> listByDeptAndDate(int deptId, LocalDate date) {
        if (deptId <= 0) {
            throw new BusinessException("科室编号非法：" + deptId);
        }
        if (date == null) {
            throw new BusinessException("查询日期不能为空");
        }
        try (Connection conn = DBUtil.getConnection()) {
            return scheduleDao.findByDeptAndDate(conn, deptId, date);
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("查询排班", e), e);
        }
    }

    public PageResult<Schedule> searchPage(Integer deptId, LocalDate fromDate, LocalDate toDate,
                                           Integer doctorId, String status, int page, int pageSize) {
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new BusinessException("起始日期不能晚于结束日期");
        }
        String st = status == null || status.isBlank() ? null : status.trim();
        if (st != null && !"正常".equals(st) && !"停诊".equals(st)) {
            throw new BusinessException("排班状态非法：" + st);
        }
        try (Connection conn = DBUtil.getConnection()) {
            return scheduleDao.searchWithStats(conn, deptId, fromDate, toDate, doctorId, st, page, pageSize);
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("查询排班", e), e);
        }
    }

    public List<Schedule> listByDoctor(int doctorId) {
        if (doctorId <= 0) {
            throw new BusinessException("医生编号非法：" + doctorId);
        }
        try (Connection conn = DBUtil.getConnection()) {
            return scheduleDao.findByDoctor(conn, doctorId);
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("查询医生排班", e), e);
        }
    }

    /** 兼容旧调用（供隔离测试脚本直接调用）。 */
    public int createSchedule(int doctorId, LocalDate date, String period, int slotTotal) {
        return createScheduleInternal(doctorId, date, period, slotTotal, null);
    }

    /** 带管理员权限校验的新增排班入口（UI 统一调用）。 */
    public int createSchedule(int doctorId, LocalDate date, String period, int slotTotal, int operatorId) {
        return createScheduleInternal(doctorId, date, period, slotTotal, operatorId);
    }

    private int createScheduleInternal(int doctorId, LocalDate date, String period,
                                       int slotTotal, Integer operatorId) {
        if (doctorId <= 0) {
            throw new BusinessException("医生编号非法：" + doctorId);
        }
        if (date == null) {
            throw new BusinessException("排班日期不能为空");
        }
        if (date.isBefore(LocalDate.now())) {
            throw new BusinessException("排班日期不能早于今天");
        }
        String periodValue = requirePeriod(period);
        if (slotTotal < 1 || slotTotal > 100) {
            throw new BusinessException("号源总数必须在 1~100 之间");
        }

        try {
            return DBUtil.inTransaction(conn -> {
                if (operatorId != null) {
                    AuthGuard.requireAdmin(conn, operatorId);
                }
                Doctor doctor = doctorDao.findById(conn, doctorId);
                if (doctor == null) {
                    throw new BusinessException("医生不存在");
                }
                if (!"在职".equals(doctor.getStatus())) {
                    throw new BusinessException("该医生已离职，不能排班");
                }
                Dept dept = deptDao.findById(conn, doctor.getDeptId());
                if (dept == null || !"启用".equals(dept.getStatus())) {
                    throw new BusinessException("科室已停用，不能新增排班");
                }
                if (scheduleDao.existsByDoctorDatePeriod(conn, doctorId, date, periodValue)) {
                    throw new BusinessException("该医生该日期该时段已有排班");
                }

                Schedule schedule = new Schedule();
                schedule.setDoctorId(doctorId);
                schedule.setDeptId(dept.getDeptId());
                schedule.setWorkDate(date);
                schedule.setPeriod(periodValue);
                schedule.setSlotTotal(slotTotal);
                schedule.setStatus("正常");

                int scheduleId = scheduleDao.insert(conn, schedule);
                if (scheduleId <= 0) {
                    throw new SQLException("未取回新增排班的编号");
                }
                int inserted = slotDao.batchInsert(conn, scheduleId, slotTotal);
                if (inserted != slotTotal) {
                    throw new SQLException("号源生成数量不正确，排班已回滚");
                }
                return scheduleId;
            });
        } catch (BusinessException e) {
            throw e;
        } catch (SQLException e) {
            if (DBUtil.isUniqueViolation(e)) {
                throw new BusinessException("该医生该日期该时段已有排班", e);
            }
            throw new BusinessException(DBUtil.friendlySqlMessage("新增排班", e), e);
        }
    }

    /** 停诊前预览影响：实时查看将停用的空号数与已挂号待退单数。 */
    public StopImpact previewStopImpact(int scheduleId) {
        if (scheduleId <= 0) {
            throw new BusinessException("排班编号非法：" + scheduleId);
        }
        try (Connection conn = DBUtil.getConnection()) {
            Schedule schedule = scheduleDao.findById(conn, scheduleId);
            if (schedule == null) {
                throw new BusinessException("排班不存在");
            }
            int avail = slotDao.countAvailable(conn, scheduleId);
            int pending = registrationDao.countActiveRegisteredBySchedule(conn, scheduleId);
            return new StopImpact(schedule, avail, pending);
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("读取排班停诊影响", e), e);
        }
    }

    public int stopSchedule(int scheduleId) {
        return stopScheduleInternal(scheduleId, null).disabledSlots();
    }

    public StopResult stopScheduleWithResult(int scheduleId, int operatorId) {
        return stopScheduleInternal(scheduleId, operatorId);
    }

    private StopResult stopScheduleInternal(int scheduleId, Integer operatorId) {
        if (scheduleId <= 0) {
            throw new BusinessException("排班编号非法：" + scheduleId);
        }
        try {
            return DBUtil.inTransaction(conn -> {
                if (operatorId != null) {
                    AuthGuard.requireAdmin(conn, operatorId);
                }
                Schedule schedule = scheduleDao.lockById(conn, scheduleId);
                if (schedule == null) {
                    throw new BusinessException("排班不存在");
                }
                if ("停诊".equals(schedule.getStatus())) {
                    throw new BusinessException("该排班已是停诊状态，请勿重复操作");
                }
                if (schedule.getWorkDate() != null && schedule.getWorkDate().isBefore(LocalDate.now())) {
                    throw new BusinessException("过往日期的历史排班不支持再办理停诊");
                }
                if (!scheduleDao.updateStatus(conn, scheduleId, "停诊")) {
                    throw new BusinessException("停诊失败，排班状态已变更");
                }
                int disabled = slotDao.disableAvailableBySchedule(conn, scheduleId);
                int pending = registrationDao.countActiveRegisteredBySchedule(conn, scheduleId);
                return new StopResult(disabled, pending);
            });
        } catch (BusinessException e) {
            throw e;
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("排班停诊", e), e);
        }
    }

    private String requirePeriod(String period) {
        String value = period == null ? "" : period.trim();
        if (value.isEmpty()) {
            throw new BusinessException("出诊时段不能为空");
        }
        if (!"上午".equals(value) && !"下午".equals(value)) {
            throw new BusinessException("时段值非法：" + value);
        }
        return value;
    }
}

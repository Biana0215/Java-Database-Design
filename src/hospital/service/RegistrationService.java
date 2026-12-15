package hospital.service;

import hospital.dao.ChargeDao;
import hospital.dao.DeptDao;
import hospital.dao.DoctorDao;
import hospital.dao.PatientDao;
import hospital.dao.RegistrationDao;
import hospital.dao.ScheduleDao;
import hospital.dao.SlotDao;
import hospital.entity.Charge;
import hospital.entity.Dept;
import hospital.entity.Doctor;
import hospital.entity.PageResult;
import hospital.entity.Registration;
import hospital.entity.Schedule;
import hospital.entity.Slot;
import hospital.entity.SysUser;
import hospital.util.DBUtil;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 挂号、退号退款与医生就诊确认业务类（双库强一致）。
 * 所有写事务严格遵守 schedule -> registration -> charge 加锁顺序并在任意异常时显式回滚。
 */
public class RegistrationService {

    public record RefundResult(int regId, boolean scheduleStopped, boolean chargeRefunded, BigDecimal refundedAmount) {
    }

    private final RegistrationDao registrationDao = new RegistrationDao();
    private final PatientDao patientDao = new PatientDao();
    private final SlotDao slotDao = new SlotDao();
    private final ScheduleDao scheduleDao = new ScheduleDao();
    private final DeptDao deptDao = new DeptDao();
    private final DoctorDao doctorDao = new DoctorDao();
    private final ChargeDao chargeDao = new ChargeDao();

    public List<Registration> search(Integer patientId, LocalDate date,
                                     Integer doctorId, String status) {
        return searchPage(null, patientId, date, date, doctorId, status, null, false, 1, 500).items();
    }

    public PageResult<Registration> searchPage(String keyword, Integer patientId,
                                               LocalDate fromDate, LocalDate toDate,
                                               Integer doctorId, String status, String chargeStatus,
                                               boolean stoppedPendingOnly, int page, int pageSize) {
        String statusValue = status == null ? null : status.trim();
        if (statusValue != null && statusValue.isEmpty()) {
            statusValue = null;
        }
        if (statusValue != null && !"已挂号".equals(statusValue)
                && !"已就诊".equals(statusValue) && !"已退号".equals(statusValue)) {
            throw new BusinessException("挂号状态值非法：" + statusValue);
        }
        String chargeValue = chargeStatus == null ? null : chargeStatus.trim();
        if (chargeValue != null && chargeValue.isEmpty()) {
            chargeValue = null;
        }
        if (chargeValue != null && !"未收费".equals(chargeValue)
                && !"已收费".equals(chargeValue) && !"已退费".equals(chargeValue)) {
            throw new BusinessException("收费状态值非法：" + chargeValue);
        }
        if (!stoppedPendingOnly && fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new BusinessException("起始日期不能晚于结束日期");
        }
        try (Connection conn = DBUtil.getConnection()) {
            return registrationDao.searchPage(conn, keyword, patientId, fromDate, toDate,
                    doctorId, statusValue, chargeValue, stoppedPendingOnly, page, pageSize);
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("查询挂号单", e), e);
        }
    }

    public List<Registration> findStoppedPending(String keyword) {
        String kw = keyword == null ? "" : keyword.trim();
        try (Connection conn = DBUtil.getConnection()) {
            return registrationDao.findStoppedPending(conn, LocalDate.now(), kw);
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("查询停诊待退单", e), e);
        }
    }

    public int countStoppedPending() {
        try (Connection conn = DBUtil.getConnection()) {
            return registrationDao.countStoppedPending(conn, LocalDate.now());
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("统计停诊待退单", e), e);
        }
    }

    public Registration get(int regId) {
        if (regId <= 0) {
            throw new BusinessException("挂号单编号非法：" + regId);
        }
        try (Connection conn = DBUtil.getConnection()) {
            Registration registration = registrationDao.findById(conn, regId);
            if (registration == null) {
                throw new BusinessException("挂号单不存在");
            }
            return registration;
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("查询挂号单", e), e);
        }
    }

    public PageResult<Registration> searchOwnPage(int userId, String status, int page, int pageSize) {
        if (status != null && !status.isBlank() && !List.of("已挂号", "已就诊", "已退号").contains(status)) {
            throw new BusinessException("挂号状态非法");
        }
        try (Connection conn = DBUtil.getConnection()) {
            int patientId = AuthGuard.requirePatient(conn, userId).getPatientId();
            return registrationDao.searchPage(conn, null, patientId, null, null, null,
                    status == null || status.isBlank() ? null : status, null, false,
                    Math.max(1, page), Math.max(1, Math.min(100, pageSize)));
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("查询本人挂号单", e), e);
        }
    }

    public Registration getForUser(int regId, int userId) {
        try (Connection conn = DBUtil.getConnection()) {
            SysUser user = AuthGuard.requireEnabled(conn, userId);
            Registration reg = registrationDao.findById(conn, regId);
            if (reg == null) throw new BusinessException("挂号单不存在");
            if ("医生".equals(user.getRole())) {
                if (!java.util.Objects.equals(user.getDoctorId(), reg.getDoctorId())) throw new BusinessException("仅可查看本人接诊记录");
            } else if ("患者".equals(user.getRole())) {
                AuthGuard.requirePatientAccess(user, reg.getPatientId());
            } else if (!"管理员".equals(user.getRole()) && !"挂号员".equals(user.getRole())) {
                throw new BusinessException("无权查询挂号单");
            }
            return reg;
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("查询挂号单详情", e), e);
        }
    }

    public List<Registration> findOwnByDate(int operatorId, LocalDate date) {
        return findOwnByDate(operatorId, date, null, null);
    }

    public List<Registration> findOwnByDate(int operatorId, LocalDate date, String keyword, String statusFilter) {
        if (date == null) {
            throw new BusinessException("查询日期不能为空");
        }
        String sf = statusFilter == null || statusFilter.isBlank() ? null : statusFilter.trim();
        if (sf != null && !"已挂号".equals(sf) && !"已就诊".equals(sf)) {
            throw new BusinessException("医生工作台状态筛选非法：" + sf);
        }
        try (Connection conn = DBUtil.getConnection()) {
            int doctorId = AuthGuard.requireDoctorId(conn, operatorId);
            return registrationDao.findByDoctorAndDate(conn, doctorId, date, keyword, sf);
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("查询本人门诊挂号单", e), e);
        }
    }

    public int register(int patientId, int slotId, int operatorId) {
        return register(patientId, slotId, operatorId, null, null);
    }

    /**
     * 原子挂号：先锁排班，再校验科室/医生/停诊/截止时刻，最后通过条件更新占号并写单。
     */
    public int register(int patientId, int slotId, int operatorId,
                        BigDecimal feeOverride, String adjustmentReason) {
        if (patientId <= 0) {
            throw new BusinessException("患者编号非法：" + patientId);
        }
        if (slotId <= 0) {
            throw new BusinessException("号源编号非法：" + slotId);
        }

        try {
            return DBUtil.inTransaction(conn -> {
                SysUser operator = AuthGuard.requireBookingOperator(conn, operatorId);
                AuthGuard.requirePatientAccess(operator, patientId);
                BigDecimal override = validateFeeOverride(operator, feeOverride);

                if (patientDao.findById(conn, patientId) == null) {
                    throw new BusinessException("患者不存在");
                }

                Slot slot = slotDao.findById(conn, slotId);
                if (slot == null) {
                    throw new BusinessException("号源不存在");
                }

                Schedule schedule = scheduleDao.lockById(conn, slot.getScheduleId());
                if (schedule == null) {
                    throw new BusinessException("排班不存在");
                }
                if ("停诊".equals(schedule.getStatus())) {
                    throw new BusinessException("该医生该时段已停诊，不能挂号");
                }

                Doctor doctor = doctorDao.findById(conn, schedule.getDoctorId());
                if (doctor == null) {
                    throw new BusinessException("医生不存在");
                }
                if (doctor.getDeptId() != schedule.getDeptId()) {
                    throw new BusinessException("医生已调科，该排班暂停新增挂号");
                }
                Dept dept = deptDao.findById(conn, schedule.getDeptId());
                if (!"在职".equals(doctor.getStatus()) || dept == null || !"启用".equals(dept.getStatus())) {
                    throw new BusinessException("医生已离职或科室已停用，不能办理新挂号");
                }
                if (doctor.getRegFee() == null) {
                    throw new BusinessException("该医生挂号费未配置，无法挂号");
                }

                BigDecimal baseFee = doctor.getRegFee();
                boolean adjusted = override != null && override.compareTo(baseFee) != 0;
                String reason = adjusted ? requireReason(adjustmentReason, "改价") : null;
                LocalDateTime bookedAt = LocalDateTime.now();
                if (!BookingDeadline.isOpen(schedule.getWorkDate(), schedule.getPeriod(), bookedAt)) {
                    throw new BusinessException("该排班已截止挂号（" + schedule.getPeriod()
                            + " " + BookingDeadline.cutoffFor(schedule.getPeriod()) + " 截止）");
                }

                // 原子条件占号：仅当 status='可挂' 时更新为 '已挂'
                if (!slotDao.markUsed(conn, slotId)) {
                    throw new BusinessException("该号已被挂走或停用，请刷新后重选");
                }

                Registration registration = new Registration();
                registration.setPatientId(patientId);
                registration.setSlotId(slotId);
                registration.setRegTime(bookedAt);
                registration.setRegType(toRegType(doctor.getTitle()));
                registration.setRegFee(adjusted ? override : baseFee);
                registration.setBaseRegFee(baseFee);
                registration.setFeeAdjustReason(reason);
                registration.setStatus("已挂号");
                registration.setOperatorId(operatorId);

                int regId = registrationDao.insert(conn, registration);
                if (regId <= 0) {
                    throw new SQLException("未取回新增挂号单的编号");
                }
                return regId;
            });
        } catch (BusinessException e) {
            throw e;
        } catch (SQLException e) {
            if (DBUtil.isUniqueViolation(e)) {
                throw new BusinessException("该号已被挂走，请刷新后重选", e);
            }
            throw new BusinessException(DBUtil.friendlySqlMessage("挂号", e), e);
        }
    }

    public void refund(int regId, int operatorId, String reason) {
        refundWithResult(regId, operatorId, reason);
    }

    /**
     * 原子退号与退费：
     * 1. 严格按 schedule -> registration(FOR UPDATE) -> charge(FOR UPDATE) 顺序加锁；
     * 2. 在 MySQL 8.4 REPEATABLE-READ 下依然能看到刚提交的收费单并同步置为“已退费”；
     * 3. 正常排班号源回滚为“可挂”，停诊排班号源保持“停用”；三步任一失败整体回滚。
     */
    public RefundResult refundWithResult(int regId, int operatorId, String reason) {
        if (regId <= 0) {
            throw new BusinessException("挂号单编号非法：" + regId);
        }
        String refundReason = requireReason(reason, "退号");
        LocalDate today = LocalDate.now();
        LocalDateTime now = LocalDateTime.now();

        try {
            return DBUtil.inTransaction(conn -> {
                SysUser operator = AuthGuard.requireBookingOperator(conn, operatorId);

                Registration initial = registrationDao.findById(conn, regId);
                if (initial == null) {
                    throw new BusinessException("挂号单不存在");
                }
                AuthGuard.requirePatientAccess(operator, initial.getPatientId());
                Slot slot = slotDao.findById(conn, initial.getSlotId());
                if (slot == null) {
                    throw new BusinessException("号源不存在");
                }
                Schedule schedule = scheduleDao.lockById(conn, slot.getScheduleId());
                if (schedule == null) {
                    throw new BusinessException("排班不存在");
                }

                // 加 FOR UPDATE 锁定挂号单，防止 MySQL REPEATABLE-READ 读取旧快照
                Registration lockedReg = registrationDao.findByIdForUpdate(conn, regId);
                if (lockedReg == null) {
                    throw new BusinessException("挂号单不存在");
                }
                AuthGuard.requirePatientAccess(operator, lockedReg.getPatientId());
                if (!"已挂号".equals(lockedReg.getStatus())) {
                    throw new BusinessException("该挂号单状态为“" + statusText(lockedReg.getStatus()) + "”，不能退号");
                }
                if (schedule.getWorkDate() != null && schedule.getWorkDate().isBefore(today)) {
                    throw new BusinessException("该号就诊日期已过期，不能退号");
                }

                boolean stopped = "停诊".equals(schedule.getStatus());
                if (!slotDao.release(conn, slot.getSlotId(), stopped)) {
                    throw new BusinessException("号源状态异常，无法释放");
                }
                if (!registrationDao.markRefunded(conn, regId, now, refundReason, operatorId)) {
                    throw new BusinessException("退号失败，挂号单状态已变更");
                }

                // 锁定收费单（当前读），保证刚并发提交的收费记录同步退费
                Charge charge = chargeDao.findByRegIdForUpdate(conn, regId);
                boolean chargeRefunded = false;
                BigDecimal refundedAmount = BigDecimal.ZERO;
                if (charge != null && "已收费".equals(charge.getStatus())) {
                    if (!chargeDao.markRefunded(conn, charge.getChargeId(), now)) {
                        throw new BusinessException("退费失败，收费单状态已变更");
                    }
                    chargeRefunded = true;
                    refundedAmount = charge.getAmount() == null ? BigDecimal.ZERO : charge.getAmount();
                }

                return new RefundResult(regId, stopped, chargeRefunded, refundedAmount);
            });
        } catch (BusinessException e) {
            throw e;
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("退号", e), e);
        }
    }

    /**
     * 医生就诊确认：仅本人正常排班、今天及以前的“已挂号”单可确认为“已就诊”。
     */
    public void markVisited(int regId, int operatorId) {
        if (regId <= 0) {
            throw new BusinessException("挂号单编号非法：" + regId);
        }
        try {
            DBUtil.inTransactionVoid(conn -> {
                int doctorId = AuthGuard.requireDoctorId(conn, operatorId);

                Registration initial = registrationDao.findById(conn, regId);
                if (initial == null) {
                    throw new BusinessException("挂号单不存在");
                }
                Slot slot = slotDao.findById(conn, initial.getSlotId());
                if (slot == null) {
                    throw new BusinessException("号源或排班不存在");
                }
                Schedule schedule = scheduleDao.lockById(conn, slot.getScheduleId());
                if (schedule == null) {
                    throw new BusinessException("号源或排班不存在");
                }
                if (schedule.getDoctorId() != doctorId) {
                    throw new BusinessException("只能确认本人排班的挂号单");
                }
                if ("停诊".equals(schedule.getStatus())) {
                    throw new BusinessException("该排班已停诊，不能确认就诊");
                }
                if (schedule.getWorkDate() != null && schedule.getWorkDate().isAfter(LocalDate.now())) {
                    throw new BusinessException("该号尚未到就诊日期，不能提前标记就诊");
                }

                Registration lockedReg = registrationDao.findByIdForUpdate(conn, regId);
                if (lockedReg == null) {
                    throw new BusinessException("挂号单不存在");
                }
                if ("已就诊".equals(lockedReg.getStatus())) {
                    throw new BusinessException("该挂号单已确认就诊，请勿重复操作");
                }
                if (!"已挂号".equals(lockedReg.getStatus())) {
                    throw new BusinessException("该挂号单状态为“" + statusText(lockedReg.getStatus()) + "”，不能确认就诊");
                }

                if (!registrationDao.markVisited(conn, regId)) {
                    throw new BusinessException("只有已挂号状态可标记就诊");
                }
            });
        } catch (BusinessException e) {
            throw e;
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("就诊确认", e), e);
        }
    }

    static SysUser requireRegistrationOperator(Connection conn, int operatorId) throws SQLException {
        return AuthGuard.requireRegistrationOperator(conn, operatorId);
    }

    private BigDecimal validateFeeOverride(SysUser operator, BigDecimal fee) {
        if (fee == null) {
            return null;
        }
        if (!"管理员".equals(operator.getRole())) {
            throw new BusinessException("只有管理员可以修改单笔挂号费");
        }
        if (fee.signum() <= 0 || fee.compareTo(new BigDecimal("999999.99")) > 0
                || fee.stripTrailingZeros().scale() > 2) {
            throw new BusinessException("挂号费须在 0.01 至 999999.99 元之间，且最多两位小数");
        }
        return fee.setScale(2, RoundingMode.UNNECESSARY);
    }

    private String toRegType(String title) {
        if ("主任医师".equals(title) || "副主任医师".equals(title)) {
            return "专家";
        }
        return "普通";
    }

    private String statusText(String status) {
        return status == null || status.trim().isEmpty() ? "未知" : status;
    }

    private String requireReason(String value, String operation) {
        if (value == null || value.isBlank()) {
            throw new BusinessException("请填写" + operation + "原因");
        }
        String reason = value.strip();
        if (reason.getBytes(StandardCharsets.UTF_8).length > 200) {
            throw new BusinessException(operation + "原因超过 200 字节（约 66 个汉字），请缩短后重试");
        }
        return reason;
    }
}

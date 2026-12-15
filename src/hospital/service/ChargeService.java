package hospital.service;

import hospital.dao.ChargeDao;
import hospital.dao.RegistrationDao;
import hospital.dao.ScheduleDao;
import hospital.dao.SlotDao;
import hospital.entity.Charge;
import hospital.entity.Registration;
import hospital.entity.Schedule;
import hospital.entity.Slot;
import hospital.util.DBUtil;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;

/**
 * 收费业务类（双库强一致）：
 * 严格按 schedule -> registration -> charge 顺序加行锁，
 * 在 openGauss（READ COMMITTED）和 MySQL 8.4（REPEATABLE-READ）下均消除收费与退号并发脏读。
 */
public class ChargeService {

    private final ChargeDao chargeDao = new ChargeDao();
    private final RegistrationDao registrationDao = new RegistrationDao();
    private final SlotDao slotDao = new SlotDao();
    private final ScheduleDao scheduleDao = new ScheduleDao();

    public Charge getByRegId(int regId) {
        if (regId <= 0) {
            throw new BusinessException("挂号单编号非法：" + regId);
        }
        try (Connection conn = DBUtil.getConnection()) {
            Charge charge = chargeDao.findByRegId(conn, regId);
            if (charge == null) {
                throw new BusinessException("该挂号单尚未收费");
            }
            return charge;
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("查询收费单", e), e);
        }
    }

    public int charge(int regId, String payMethod, int operatorId) {
        if (regId <= 0) {
            throw new BusinessException("挂号单编号非法：" + regId);
        }
        String method = requirePayMethod(payMethod);

        try {
            return DBUtil.inTransaction(conn -> {
                var operator = AuthGuard.requireBookingOperator(conn, operatorId);

                // 先定位号源与排班，再统一以 schedule 行锁串行化排班级并发
                Registration initial = registrationDao.findById(conn, regId);
                if (initial == null) {
                    throw new BusinessException("挂号单不存在");
                }
                AuthGuard.requirePatientAccess(operator, initial.getPatientId());
                Slot slot = slotDao.findById(conn, initial.getSlotId());
                if (slot == null) {
                    throw new BusinessException("号源或排班不存在");
                }
                Schedule schedule = scheduleDao.lockById(conn, slot.getScheduleId());
                if (schedule == null) {
                    throw new BusinessException("号源或排班不存在");
                }
                if ("停诊".equals(schedule.getStatus())) {
                    throw new BusinessException("该排班已停诊，禁止收费，请前往「退号 → 停诊待处理」办理退号");
                }

                // 加 FOR UPDATE 锁定挂号单与收费单，强制在 MySQL REPEATABLE-READ 下读取最新已提交状态
                Registration lockedReg = registrationDao.findByIdForUpdate(conn, regId);
                if (lockedReg == null) {
                    throw new BusinessException("挂号单不存在");
                }
                AuthGuard.requirePatientAccess(operator, lockedReg.getPatientId());
                String status = lockedReg.getStatus();
                if (!"已挂号".equals(status) && !"已就诊".equals(status)) {
                    throw new BusinessException("该挂号单状态为“" + statusText(status) + "”，不能收费");
                }

                Charge existingCharge = chargeDao.findByRegIdForUpdate(conn, regId);
                if (existingCharge != null) {
                    throw new BusinessException("该挂号单已存在收费记录（状态：" + statusText(existingCharge.getStatus()) + "），不能重复收费");
                }
                if (lockedReg.getRegFee() == null) {
                    throw new BusinessException("挂号费缺失，无法收费");
                }

                Charge charge = new Charge();
                charge.setRegId(regId);
                charge.setAmount(lockedReg.getRegFee());
                charge.setPayMethod(method);
                charge.setPayTime(LocalDateTime.now());
                charge.setStatus("已收费");
                charge.setOperatorId(operatorId);

                int chargeId = chargeDao.insert(conn, charge);
                if (chargeId <= 0) {
                    throw new SQLException("未取回新增收费单的编号");
                }
                return chargeId;
            });
        } catch (BusinessException e) {
            throw e;
        } catch (SQLException e) {
            if (DBUtil.isUniqueViolation(e)) {
                throw new BusinessException("该挂号单已收费，请勿重复提交", e);
            }
            throw new BusinessException(DBUtil.friendlySqlMessage("收费", e), e);
        }
    }

    private String requirePayMethod(String payMethod) {
        String value = payMethod == null ? "" : payMethod.trim();
        if (value.isEmpty()) {
            throw new BusinessException("支付方式不能为空");
        }
        if (!"现金".equals(value) && !"微信".equals(value)
                && !"支付宝".equals(value) && !"银行卡".equals(value)) {
            throw new BusinessException("支付方式非法：" + value);
        }
        return value;
    }

    private String statusText(String status) {
        return status == null || status.trim().isEmpty() ? "未知" : status;
    }
}

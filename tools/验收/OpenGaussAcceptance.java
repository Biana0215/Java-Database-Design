import hospital.dao.StatsDao;
import hospital.entity.Registration;
import hospital.entity.stat.DailyPaymentStat;
import hospital.service.BookingDeadline;
import hospital.service.BusinessException;
import hospital.service.ChargeService;
import hospital.service.RegistrationService;
import hospital.service.ScheduleService;
import hospital.service.SlotService;
import hospital.service.StatsService;
import hospital.util.DBUtil;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** 只用于已导入演示数据的独立 hospital_acceptance 库。 */
public class OpenGaussAcceptance {
    public static void main(String[] args) throws Exception {
        LocalDate today = LocalDate.now();
        verifyCutoffs(today);
        if (args.length == 1 && "--cutoffs-only".equals(args[0])) {
            return;
        }
        LocalDate date = args.length == 0 ? today.plusDays(14) : LocalDate.parse(args[0]);
        require(date.isAfter(today), "请使用未安排过的未来日期");

        int admin, cashier, secondCashier, doctor, firstPatient, secondPatient;
        try (Connection conn = DBUtil.getConnection()) {
            require("hospital_acceptance".equals(one(conn, "select current_database()", String.class)),
                    "验收工具只连接独立库 hospital_acceptance");
            admin = one(conn, "select user_id from sys_user where username='admin'", Integer.class);
            cashier = one(conn, "select user_id from sys_user where username='guahao'", Integer.class);
            secondCashier = one(conn, "select user_id from sys_user where username='guahao2'", Integer.class);
            doctor = one(conn, "select doctor_id from sys_user where username='doctor1'", Integer.class);
            firstPatient = one(conn, "select min(patient_id) from patient", Integer.class);
            secondPatient = one(conn, "select max(patient_id) from patient", Integer.class);
        }
        require(firstPatient != secondPatient, "请先导入 sql/02_data.sql");

        ScheduleService schedules = new ScheduleService();
        SlotService slots = new SlotService();
        RegistrationService registrations = new RegistrationService();
        ChargeService charges = new ChargeService();
        StatsService stats = new StatsService();
        int scheduleId = schedules.createSchedule(doctor, date, "上午", 3);
        var available = slots.listAvailable(scheduleId);
        int firstSlot = available.get(0).getSlotId();
        int secondSlot = available.get(1).getSlotId();

        BigDecimal adjustedFee = BigDecimal.valueOf(12.34);
        BigDecimal configuredFee;
        try (Connection conn = DBUtil.getConnection()) {
            configuredFee = one(conn, "select reg_fee from doctor where doctor_id=?", BigDecimal.class, doctor);
        }
        if (adjustedFee.compareTo(configuredFee) == 0) {
            adjustedFee = adjustedFee.add(BigDecimal.ONE);
        }

        DailyPaymentStat yesterdayBefore = cash(stats, today.minusDays(1));
        DailyPaymentStat todayBefore = cash(stats, today);
        int priced = registrations.register(firstPatient, firstSlot, admin, adjustedFee, "验收专用优惠");
        charges.charge(priced, "现金", cashier);
        // 仅移动本轮测试创建的付款时间，以便在同一天验收跨日逻辑。
        try (Connection conn = DBUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement("update charge set pay_time=? where reg_id=?")) {
            ps.setTimestamp(1, Timestamp.valueOf(today.minusDays(1).atTime(10, 0)));
            ps.setInt(2, priced);
            require(ps.executeUpdate() == 1, "未找到本轮生成的收款");
        }
        registrations.refund(priced, secondCashier, "测试退费");
        Registration audit = registrations.get(priced);
        require(configuredFee.compareTo(audit.getBaseRegFee()) == 0
                && adjustedFee.compareTo(audit.getRegFee()) == 0
                && adjustedFee.compareTo(audit.getChargedAmount()) == 0
                && "验收专用优惠".equals(audit.getFeeAdjustReason())
                && "guahao2".equals(audit.getRefundOperatorName()), "改价或退号审计字段不完整");
        DailyPaymentStat yesterdayAfter = cash(stats, today.minusDays(1));
        DailyPaymentStat todayAfter = cash(stats, today);
        require(yesterdayAfter.paymentCount() - yesterdayBefore.paymentCount() == 1
                && yesterdayAfter.netAmount().subtract(yesterdayBefore.netAmount()).compareTo(adjustedFee) == 0
                && todayAfter.refundCount() - todayBefore.refundCount() == 1
                && todayAfter.netAmount().subtract(todayBefore.netAmount()).compareTo(adjustedFee.negate()) == 0,
                "跨日收款或退费归属错误");
        System.out.println("[OK] 改价和退号留痕，跨日收退分账");

        List<Integer> race = simultaneously(
                () -> registrations.register(firstPatient, firstSlot, cashier),
                () -> registrations.register(secondPatient, firstSlot, secondCashier));
        require(race.stream().filter(result -> result > 0).count() == 1, "同一个号应只有一次挂号成功");
        System.out.println("[OK] 退号后重挂，同号并发只产生一张有效单");

        int pending = registrations.register(firstPatient, secondSlot, cashier);
        List<Integer> paymentRace = simultaneously(() -> charges.charge(pending, "现金", cashier), () -> {
            registrations.refund(pending, secondCashier, "并发验收");
            return pending;
        });
        Registration result = registrations.get(pending);
        require(paymentRace.get(1) == pending && "已退号".equals(result.getStatus())
                && (result.getChargeStatus() == null || "已退费".equals(result.getChargeStatus())),
                "收费与退号同时执行后状态不一致");
        schedules.stopSchedule(scheduleId);
        int remaining = race.stream().filter(id -> id > 0).findFirst().orElseThrow();
        registrations.refund(remaining, cashier, "停诊验收");
        require(slots.listAvailable(scheduleId).isEmpty(), "停诊后退号不应放出可挂号源");
        System.out.println("[OK] 收费与退号并发、停诊后退号");
        verifyDepartmentSnapshot(scheduleId, doctor);
    }

    private static void verifyCutoffs(LocalDate today) {
        LocalTime noon = LocalTime.NOON;
        LocalTime evening = LocalTime.of(18, 0);
        require(BookingDeadline.isOpen(today, "上午", today.atTime(noon.minusSeconds(1))), "上午截止前");
        require(!BookingDeadline.isOpen(today, "上午", today.atTime(noon)), "上午截止边界");
        require(BookingDeadline.isOpen(today, "下午", today.atTime(evening.minusSeconds(1))), "下午截止前");
        require(!BookingDeadline.isOpen(today, "下午", today.atTime(evening)), "下午截止边界");
        require(BookingDeadline.isOpen(today.plusDays(1), "上午", today.atTime(evening)), "未来排班可预挂");
        System.out.println("[OK] 上午、下午挂号截止及未来号边界");
    }

    private static void verifyDepartmentSnapshot(int scheduleId, int doctorId) throws SQLException {
        try (Connection conn = DBUtil.getConnection()) {
            conn.setAutoCommit(false);
            try {
                int oldDept = one(conn, "select dept_id from schedule where schedule_id=?", Integer.class, scheduleId);
                int newDept = one(conn, "select min(dept_id) from dept where dept_id<>?", Integer.class, oldDept);
                LocalDate today = LocalDate.now();
                var dao = new StatsDao();
                var before = dao.countRegByDept(conn, today.minusDays(10), today).stream()
                        .map(row -> row.getDeptName() + ":" + row.getRegCount()).toList();
                try (PreparedStatement ps = conn.prepareStatement("update doctor set dept_id=? where doctor_id=?")) {
                    ps.setInt(1, newDept);
                    ps.setInt(2, doctorId);
                    require(ps.executeUpdate() == 1, "测试医生调科失败");
                }
                var after = dao.countRegByDept(conn, today.minusDays(10), today).stream()
                        .map(row -> row.getDeptName() + ":" + row.getRegCount()).toList();
                require(before.equals(after), "调科不应改变历史科室报表");
            } finally {
                conn.rollback();
            }
        }
        System.out.println("[OK] 医生调科后历史报表保持原科室");
    }

    private static DailyPaymentStat cash(StatsService stats, LocalDate date) {
        return stats.dailySummary(date).stream().filter(s -> "现金".equals(s.method())).findFirst()
                .orElse(new DailyPaymentStat("现金", 0, BigDecimal.ZERO, 0, BigDecimal.ZERO));
    }

    private static List<Integer> simultaneously(Callable<Integer> a, Callable<Integer> b) throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> runAfterStart(ready, start, a));
            var second = pool.submit(() -> runAfterStart(ready, start, b));
            boolean started = ready.await(5, TimeUnit.SECONDS);
            start.countDown();
            require(started, "并发线程未就绪");
            return List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS));
        }
    }

    private static int runAfterStart(CountDownLatch ready, CountDownLatch start, Callable<Integer> action) throws Exception {
        ready.countDown();
        start.await();
        try {
            return action.call();
        } catch (BusinessException e) {
            if (e.getCause() != null) {
                throw e;
            }
            System.out.println("并发一方收到拒绝：" + e.getMessage());
            return 0;
        }
    }

    private static <T> T one(Connection conn, String sql, Class<T> type, int... params) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setInt(i + 1, params[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                require(rs.next(), "缺少测试数据");
                Object value;
                if (type == Integer.class) {
                    int number = rs.getInt(1);
                    value = rs.wasNull() ? null : number;
                } else if (type == BigDecimal.class) {
                    value = rs.getBigDecimal(1);
                } else {
                    value = rs.getString(1);
                }
                require(value != null, "缺少测试数据");
                return type.cast(value);
            }
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }
}

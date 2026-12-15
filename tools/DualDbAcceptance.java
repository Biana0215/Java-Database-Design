import hospital.dao.StatsDao;
import hospital.entity.Dept;
import hospital.entity.Doctor;
import hospital.entity.PageResult;
import hospital.entity.Patient;
import hospital.entity.Registration;
import hospital.entity.Schedule;
import hospital.entity.SlotDetail;
import hospital.entity.SysUser;
import hospital.entity.stat.DailyPaymentStat;
import hospital.service.BookingDeadline;
import hospital.service.BusinessException;
import hospital.service.ChargeService;
import hospital.service.DatabaseConfigService;
import hospital.service.DeptService;
import hospital.service.DoctorService;
import hospital.service.PatientService;
import hospital.service.RegistrationService;
import hospital.service.ScheduleService;
import hospital.service.SlotService;
import hospital.service.StatsService;
import hospital.service.SysUserService;
import hospital.util.DBUtil;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * 双库（openGauss / MySQL 8.4）全流程 + 并发 + 权限 + 事务回滚自动化验收工具。
 * 安全闸门：强制校验目标库名必须为 hospital_acceptance，绝不允许对团队共享库 hospital 写入测试数据。
 */
public class DualDbAcceptance {

    public static void main(String[] args) throws Exception {
        LocalDate today = LocalDate.now();
        verifyCutoffs(today);
        verifyTlsRules();

        String engine;
        int adminId, cashierId, cashier2Id, doctorUserId, doctorId, firstPatient, secondPatient;
        try (Connection conn = DBUtil.getConnection()) {
            boolean mysql = DBUtil.isMySql(conn);
            engine = mysql ? "MySQL " + conn.getMetaData().getDatabaseProductVersion()
                    : "openGauss/PG " + conn.getMetaData().getDatabaseProductVersion();
            String dbName = one(conn, mysql ? "select database()" : "select current_database()", String.class);
            require("hospital_acceptance".equals(dbName),
                    "安全拦截：当前连接库为 [" + dbName + "]，本工具仅允许在隔离测试库 hospital_acceptance 运行！");

            adminId = one(conn, "select user_id from sys_user where username='admin'", Integer.class);
            cashierId = one(conn, "select user_id from sys_user where username='guahao'", Integer.class);
            cashier2Id = one(conn, "select user_id from sys_user where username='guahao2'", Integer.class);
            doctorUserId = one(conn, "select user_id from sys_user where username='doctor1'", Integer.class);
            doctorId = one(conn, "select doctor_id from sys_user where username='doctor1'", Integer.class);
            firstPatient = one(conn, "select min(patient_id) from patient", Integer.class);
            secondPatient = one(conn, "select max(patient_id) from patient", Integer.class);
        }
        System.out.println("=== 开始执行双库全流程隔离验收 [" + engine + "] ===");
        require(firstPatient != secondPatient, "请先导入初始化测试数据");

        SysUserService userService = new SysUserService();
        DeptService deptService = new DeptService();
        DoctorService doctorService = new DoctorService();
        PatientService patientService = new PatientService();
        ScheduleService scheduleService = new ScheduleService();
        SlotService slotService = new SlotService();
        RegistrationService regService = new RegistrationService();
        ChargeService chargeService = new ChargeService();
        StatsService statsService = new StatsService();

        // 1. 患者自助注册、档案绑定、角色调整、改密与内置 admin 保护
        SysUser loggedAdmin = userService.login("admin", "123456");
        require("管理员".equals(loggedAdmin.getRole()) && loggedAdmin.getPwdHash() == null, "admin 登录校验失败");
        String regUser = "test_reg_" + (System.currentTimeMillis() % 100000);
        Patient profile = new Patient();
        profile.setPatientName("自助预约测试");
        profile.setPhone("13800000000");
        profile.setIdCard("QA" + regUser);
        int newUserId = userService.register(regUser, "abc12345", "abc12345", profile);
        int ownId = patientService.getOwn(newUserId).getPatientId();
        require("患者".equals(userService.login(regUser, "abc12345").getRole()), "自助注册后应能直接登录");
        expectBusinessError(() -> userService.register(regUser + "_2", "abc12345", "abc12345", profile), "已存在的证件号不得自动绑定");
        PageResult<SysUser> userPage = userService.searchPage(regUser, "患者", "启用", 1, 10);
        require(userPage.totalCount() == 1 && userPage.items().getFirst().getPatientId() == ownId, "患者账号检索失败");
        expectBusinessError(() -> userService.changeRole(newUserId, "管理员", null, null, cashierId), "仅管理员可修改角色");
        expectBusinessError(() -> userService.changeRole(adminId, "患者", null, ownId, adminId), "内置管理员角色应受保护");
        expectBusinessError(() -> userService.changeRole(cashierId, "患者", null, ownId, adminId), "禁止重复绑定患者档案");
        userService.changeRole(newUserId, "管理员", null, null, adminId);
        expectBusinessError(() -> new DatabaseConfigService().load(newUserId), "普通管理员不应访问数据库配置");
        expectBusinessError(() -> userService.resetPassword(adminId, "reset666", newUserId), "内置 admin 不可被重置密码");
        expectBusinessError(() -> userService.resetPassword(newUserId, "reset666", newUserId), "本人应通过修改密码验证旧密码");
        userService.changeRole(newUserId, "医生", doctorId, null, adminId);
        SysUser asDoctor = userService.login(regUser, "abc12345");
        require(asDoctor.getDoctorId() == doctorId && asDoctor.getPatientId() == null, "医生关联更新失败");
        userService.changeRole(newUserId, "患者", null, ownId, adminId);
        require(userService.login(regUser, "abc12345").getDoctorId() == null, "转为患者后应解除医生关联");
        expectBusinessError(() -> new DatabaseConfigService().load(newUserId), "患者不应访问数据库配置");
        expectBusinessError(() -> userService.changeStatus(newUserId, "停用", cashierId), "代办不应能停用用户");
        expectBusinessError(() -> userService.changeStatus(adminId, "停用", adminId), "内置 admin 不可停用");
        expectBusinessError(() -> userService.rename(adminId, "admin2", adminId), "内置 admin 不可改名");
        userService.changePassword(newUserId, "abc12345", "xyz98765", "xyz98765");
        expectBusinessError(() -> userService.login(regUser, "abc12345"), "旧密码应失效");
        require(userService.login(regUser, "xyz98765").getUserId() == newUserId, "新密码登录失败");
        userService.resetPassword(newUserId, "reset666", adminId);
        require(userService.login(regUser, "reset666").getUserId() == newUserId, "重置密码登录失败");
        userService.changeStatus(newUserId, "停用", adminId);
        expectBusinessError(() -> userService.login(regUser, "reset666"), "停用后应拒绝登录");
        expectBusinessError(() -> regService.searchOwnPage(newUserId, null, 1, 10), "停用后应拒绝查询");
        userService.changeStatus(newUserId, "启用", adminId);
        System.out.println("[OK] 1. 患者注册、档案绑定、角色调整、改密重置与 admin 保护");

        // 2. 科室/医生/患者 CRUD + 双库唯一冲突翻译 + LIKE 特殊字符转义 + 分页 + 权限拦截
        Dept tempDept = new Dept();
        tempDept.setDeptName("测试科_%!_" + (System.currentTimeMillis() % 10000));
        tempDept.setDeptPhone("010-88880001");
        tempDept.setLocation("测试楼一层");
        expectBusinessError(() -> deptService.create(tempDept, cashierId), "挂号员不应新增科室");
        int tempDeptId = deptService.create(tempDept, adminId);
        expectBusinessError(() -> deptService.create(tempDept, adminId), "重复科室名应报中文业务异常");
        PageResult<Dept> deptPage = deptService.searchPage("_%!", "启用", 1, 10);
        require(deptPage.totalCount() == 1 && deptPage.items().getFirst().getDeptId() == tempDeptId,
                "LIKE 特殊字符 _%! 转义查询失败");

        Doctor tempDoc = new Doctor();
        tempDoc.setDoctorName("测试医生甲");
        tempDoc.setDeptId(tempDeptId);
        tempDoc.setTitle("主治医师");
        tempDoc.setRegFee(new BigDecimal("25.00"));
        expectBusinessError(() -> doctorService.create(tempDoc, doctorUserId), "医生角色不应新增医生");
        int tempDocId = doctorService.create(tempDoc, adminId);

        Patient pSpecial = new Patient();
        pSpecial.setPatientName("李%测试_患者!");
        pSpecial.setGender("男");
        pSpecial.setBirthDate(LocalDate.of(1990, 5, 1));
        pSpecial.setIdCard("ACCEPT_" + (System.currentTimeMillis() % 1000000));
        pSpecial.setPhone("13800009999");
        expectBusinessError(() -> patientService.create(pSpecial, doctorUserId), "医生不应代建患者档案");
        int specialPatientId = patientService.create(pSpecial, cashierId);
        expectBusinessError(() -> patientService.create(pSpecial, cashierId), "重复证件号应提示已建档");
        PageResult<Patient> patPage1 = patientService.searchPage(null, null, 1, 20);
        PageResult<Patient> patPage2 = patientService.searchPage(null, null, 2, 20);
        require(patPage1.totalCount() > 300 && patPage1.items().size() == 20 && patPage2.items().size() == 20
                && patPage1.items().getFirst().getPatientId() != patPage2.items().getFirst().getPatientId(),
                "患者真分页校验失败");
        PageResult<Patient> patEsc = patientService.searchPage("%测试_患者!", "男", 1, 10);
        require(patEsc.totalCount() == 1 && patEsc.items().getFirst().getPatientId() == specialPatientId,
                "患者 LIKE 转义匹配失败");
        System.out.println("[OK] 2. 科室/医生/患者 CRUD、唯一约束提示、LIKE 转义、真分页与 RBAC 拦截");

        // 3. 停用科室拦截新增排班与挂号，且原排班与旧单可查
        LocalDate futureDate = today.plusDays(14);
        int schedTemp = scheduleService.createSchedule(tempDocId, futureDate, "上午", 5, adminId);
        deptService.changeStatus(tempDeptId, "停用", adminId);
        expectBusinessError(() -> scheduleService.createSchedule(tempDocId, futureDate, "下午", 5, adminId),
                "停用科室应禁止新增排班");
        int slotOfDisabledDept = slotService.listAvailable(schedTemp).getFirst().getSlotId();
        expectBusinessError(() -> regService.register(firstPatient, slotOfDisabledDept, cashierId),
                "停用科室排班应禁止新挂号");
        System.out.println("[OK] 3. 停用科室禁止新增排班与新挂号");

        // 4. 多行批量生成号源 + 单 SQL 聚合排班查询 + 正常挂号/收费/就诊/拒退
        LocalDate todaySchedDate = today;
        int todaySchedId = findOrCreateNormalSchedule(scheduleService, doctorId, todaySchedDate, "下午", 6, adminId);
        // 为防下午已过 18:00 截止，使用未来日期测挂号/并发，今天或历史测就诊
        LocalDate testDate = today.plusDays(15);
        int futureSchedId = scheduleService.createSchedule(doctorId, testDate, "上午", 25, adminId);
        PageResult<Schedule> aggPage = scheduleService.searchPage(null, testDate, testDate, doctorId, "正常", 1, 20);
        require(aggPage.totalCount() >= 1 && aggPage.items().getFirst().getAvailableCount() == 25
                && aggPage.items().getFirst().getBookedCount() == 0, "单 SQL 聚合排班余量错误");

        var availSlots = slotService.listAvailable(futureSchedId);
        require(availSlots.size() == 25, "多行 batchInsert 号源数量错误");

        int patientSlot = availSlots.getLast().getSlotId();
        expectBusinessError(() -> regService.register(firstPatient, patientSlot, newUserId), "患者不可代挂");
        int ownReg = regService.register(ownId, patientSlot, newUserId);
        require(regService.searchOwnPage(newUserId, "已挂号", 1, 10).totalCount() == 1, "本人记录查询失败");
        require(regService.getForUser(ownReg, doctorUserId).getDoctorId() == doctorId, "医生应能查看本人挂号单");
        chargeService.charge(ownReg, "微信", newUserId);
        require(regService.refundWithResult(ownReg, newUserId, "自助退号").chargeRefunded(), "本人退号应同步退费");
        System.out.println("[OK] 4. 患者自助挂号、按本人查询、缴费和退号");

        // 5. 管理员改价审计 + 挂号员改价被拒 + 跨日收退分账
        int slot0 = availSlots.get(0).getSlotId();
        BigDecimal configuredFee = doctorService.get(doctorId).getRegFee();
        BigDecimal adjustedFee = configuredFee.compareTo(new BigDecimal("18.50")) == 0
                ? new BigDecimal("21.50") : new BigDecimal("18.50");
        expectBusinessError(() -> regService.register(firstPatient, slot0, cashierId, adjustedFee, "越权改价"),
                "挂号员不应改价");
        expectBusinessError(() -> regService.register(firstPatient, slot0, adminId, adjustedFee, "   "),
                "管理员实质改价不填原因应被拒");

        DailyPaymentStat yesterdayBefore = cash(statsService, today.minusDays(1));
        DailyPaymentStat todayBefore = cash(statsService, today);
        int pricedRegId = regService.register(firstPatient, slot0, adminId, adjustedFee, "自动化验收优惠");
        expectBusinessError(() -> regService.getForUser(pricedRegId, newUserId), "患者不可查看他人挂号明细");
        expectBusinessError(() -> chargeService.charge(pricedRegId, "微信", newUserId), "患者不可为他人缴费");
        expectBusinessError(() -> regService.refundWithResult(pricedRegId, newUserId, "误操作"), "患者不可为他人退号");
        chargeService.charge(pricedRegId, "现金", cashierId);
        expectBusinessError(() -> chargeService.charge(pricedRegId, "现金", cashierId), "重复收费必须被拒绝");
        // 将本轮测试收款时间拨至昨天，验证跨日分账
        try (Connection conn = DBUtil.getConnection();
             PreparedStatement ps = conn.prepareStatement("update charge set pay_time=? where reg_id=?")) {
            ps.setTimestamp(1, Timestamp.valueOf(today.minusDays(1).atTime(10, 0)));
            ps.setInt(2, pricedRegId);
            require(ps.executeUpdate() == 1, "更新跨日测试收费时间失败");
        }
        RegistrationService.RefundResult refundRes = regService.refundWithResult(pricedRegId, cashier2Id, "跨日退号测试");
        require(!refundRes.scheduleStopped() && refundRes.chargeRefunded()
                && refundRes.refundedAmount().compareTo(adjustedFee) == 0, "退号退费返回结果异常");

        Registration audit = regService.get(pricedRegId);
        require(configuredFee.compareTo(audit.getBaseRegFee()) == 0
                && adjustedFee.compareTo(audit.getRegFee()) == 0
                && "自动化验收优惠".equals(audit.getFeeAdjustReason())
                && "guahao2".equals(audit.getRefundOperatorName())
                && "已退费".equals(audit.getChargeStatus()), "审计留痕字段不完整");

        DailyPaymentStat yesterdayAfter = cash(statsService, today.minusDays(1));
        DailyPaymentStat todayAfter = cash(statsService, today);
        require(yesterdayAfter.paymentCount() - yesterdayBefore.paymentCount() == 1
                && yesterdayAfter.netAmount().subtract(yesterdayBefore.netAmount()).compareTo(adjustedFee) == 0
                && todayAfter.refundCount() - todayBefore.refundCount() == 1
                && todayAfter.netAmount().subtract(todayBefore.netAmount()).compareTo(adjustedFee.negate()) == 0,
                "跨日日结收退分账不准确");
        System.out.println("[OK] 4-5. 批量放号、聚合查询、管理员改价留痕与跨日收退分账");

        // 6. 高并发抢号测试（8 线程同时争抢刚退回的同一个号源 slot0）
        List<Callable<Integer>> grabTasks = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            int pId = (i % 2 == 0) ? firstPatient : secondPatient;
            int opId = (i % 2 == 0) ? cashierId : cashier2Id;
            grabTasks.add(() -> regService.register(pId, slot0, opId));
        }
        List<Integer> grabResults = runSimultaneously(grabTasks);
        List<Integer> winners = grabResults.stream().filter(id -> id > 0).toList();
        require(winners.size() == 1, "8 线程抢同一号源必须且仅能成功 1 次，实际=" + winners.size());
        int winnerRegId = winners.getFirst();
        List<SlotDetail> details = slotService.listDetailsBySchedule(futureSchedId);
        require(details.stream().anyMatch(d -> d.slotId() == slot0 && Integer.valueOf(winnerRegId).equals(d.regId())),
                "SlotDetail 未正确回填占号挂号单");
        System.out.println("[OK] 6. 8 线程高并发抢同一号源仅成功 1 次（退号重挂 + 零超卖）");

        // 7. 收费与退号高并发交叉测试（连续 10 轮，专门严测 MySQL 8.4 REPEATABLE-READ 锁一致性）
        for (int round = 0; round < 10; round++) {
            final int roundNo = round;
            int raceSlot = availSlots.get(1 + round).getSlotId();
            int pendingReg = regService.register(firstPatient, raceSlot, cashierId);
            List<Integer> race = runSimultaneously(List.of(
                    () -> chargeService.charge(pendingReg, "微信", cashierId),
                    () -> {
                        regService.refund(pendingReg, cashier2Id, "并发收退第" + roundNo + "轮");
                        return pendingReg;
                    }
            ));
            Registration after = regService.get(pendingReg);
            require(race.get(1) == pendingReg && "已退号".equals(after.getStatus()),
                    "第 " + round + " 轮退号应成功");
            require(after.getChargeStatus() == null || ("已退费".equals(after.getChargeStatus()) && after.getChargeRefundTime() != null),
                    "第 " + round + " 轮出现已退号且仍已收费不一致！chargeStatus=" + after.getChargeStatus());
        }
        System.out.println("[OK] 7. 10 轮收费与退号并发交叉测试全部一致（彻底消灭 MySQL REPEATABLE-READ 脏态）");

        // 8. 停诊全流程：停诊影响预检、停诊、停诊待处理关键词查询（验证修复 strpos）、拒收拒诊、退号保持停用
        ScheduleService.StopImpact impact = scheduleService.previewStopImpact(futureSchedId);
        require(impact.pendingRegistrations() == 1, "停诊前受影响有效单应为 1，实际=" + impact.pendingRegistrations());
        ScheduleService.StopResult stopRes = scheduleService.stopScheduleWithResult(futureSchedId, adminId);
        require(stopRes.disabledSlots() == 24 && stopRes.pendingRegistrations() == 1, "停诊返回统计不准确");

        // 验证修复原版 strpos() 在 MySQL 下崩溃的停诊待处理搜索
        String winnerPatientName = regService.get(winnerRegId).getPatientName();
        List<Registration> stoppedList = regService.findStoppedPending(winnerPatientName);
        require(stoppedList.stream().anyMatch(r -> r.getRegId() == winnerRegId),
                "停诊待处理按关键词检索失败");
        PageResult<Registration> stoppedPage = regService.searchPage(winnerPatientName, null, null, null,
                null, null, null, true, 1, 20);
        require(stoppedPage.items().stream().anyMatch(r -> r.getRegId() == winnerRegId),
                "停诊待处理分页检索失败");

        expectBusinessError(() -> chargeService.charge(winnerRegId, "支付宝", cashierId), "停诊单禁止收费");
        expectBusinessError(() -> regService.markVisited(winnerRegId, doctorUserId), "停诊单禁止确认就诊");

        RegistrationService.RefundResult stoppedRefund = regService.refundWithResult(winnerRegId, cashierId, "医生停诊退号");
        require(stoppedRefund.scheduleStopped() && !stoppedRefund.chargeRefunded(), "停诊未收费退号返回错误");
        require(slotService.listAvailable(futureSchedId).isEmpty(), "停诊后退号绝不能放出可挂号源");
        System.out.println("[OK] 8. 停诊预检、停诊待处理双库关键词查询、拒收拒诊与退号保持停用");

        // 9. 正常就诊确认 + 就诊后补收费 + 已就诊拒退 + 医生越权拒诊 + 未来号拒诊
        int visitRegId = prepareTodayRegistrationForVisit(todaySchedId, firstPatient, cashierId, regService, slotService);
        // 管理员不能代医生确认就诊
        expectBusinessError(() -> regService.markVisited(visitRegId, adminId), "管理员不能代医生确认就诊");
        regService.markVisited(visitRegId, doctorUserId);
        expectBusinessError(() -> regService.markVisited(visitRegId, doctorUserId), "已就诊单不可重复确认");
        expectBusinessError(() -> regService.refund(visitRegId, cashierId, "就诊后企图退号"), "已就诊单不可退号");
        int postVisitCharge = chargeService.charge(visitRegId, "银行卡", cashierId);
        require(postVisitCharge > 0, "已就诊单允许补收费");
        expectBusinessError(() -> chargeService.charge(visitRegId, "银行卡", cashierId), "已补收费单不可重复收费");
        System.out.println("[OK] 9. 医生本人确认就诊、管理员禁代诊、已就诊禁退号与诊后补收");

        // 10. 医生调科后历史科室报表保持原归属（单事务回滚验证）
        verifyDepartmentSnapshot(futureSchedId, doctorId);

        // 11. 统计单连接聚合包（概览 + 四表）
        StatsService.OverviewSnapshot ov = statsService.loadOverview(today);
        StatsService.FullReportBundle rep = statsService.loadAllReports(today.minusDays(7), today, false);
        StatsService.FullReportBundle repDoc = statsService.loadAllReports(today.minusDays(7), today, true);
        require(ov != null && !rep.counts().isEmpty() && !repDoc.counts().isEmpty(), "单连接聚合报表失败");
        System.out.println("[OK] 11. 单连接门诊概览与四类统计报表（含按医生细分）");

        // 12. 最终 4 项数据一致性检查全部为 0
        verifyFourConsistencyChecks();
        System.out.println("[OK] 12. 4 项数据一致性核查全部为 0");
        System.out.println("=== 全部 12 组自动化隔离验收测试 100% 通过！ ===");
        DBUtil.shutdownPool();
    }

    private static int findOrCreateNormalSchedule(ScheduleService schedules, int doctorId,
                                                  LocalDate date, String period, int total, int adminId) {
        try {
            return schedules.createSchedule(doctorId, date, period, total, adminId);
        } catch (BusinessException e) {
            return schedules.listByDoctor(doctorId).stream()
                    .filter(s -> date.equals(s.getWorkDate()) && period.equals(s.getPeriod()) && "正常".equals(s.getStatus()))
                    .map(Schedule::getScheduleId)
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("找不到当天可用排班：" + e.getMessage()));
        }
    }

    /** 若当天下午未截止则正常走 register；若已过 18:00 截止则在隔离测试库直接落单一条今天待诊单供测就诊流程。 */
    private static int prepareTodayRegistrationForVisit(int todaySchedId, int patientId, int cashierId,
                                                        RegistrationService regService, SlotService slotService) throws SQLException {
        int slotId = slotService.listAvailable(todaySchedId).getFirst().getSlotId();
        if (BookingDeadline.isOpen(LocalDate.now(), "下午", java.time.LocalDateTime.now())) {
            return regService.register(patientId, slotId, cashierId);
        }
        return DBUtil.inTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("update slot set status='已挂' where slot_id=? and status='可挂'")) {
                ps.setInt(1, slotId);
                require(ps.executeUpdate() == 1, "准备今日就诊测试号源失败");
            }
            return DBUtil.executeInsertReturningId(conn,
                    "insert into registration (patient_id, slot_id, reg_type, reg_fee, status, operator_id, base_reg_fee) "
                            + "values (?, ?, '专家', 50.00, '已挂号', ?, 50.00)",
                    "reg_id", ps -> {
                        ps.setInt(1, patientId);
                        ps.setInt(2, slotId);
                        ps.setInt(3, cashierId);
                    });
        });
    }

    private static void verifyCutoffs(LocalDate today) {
        LocalTime noon = LocalTime.NOON;
        LocalTime evening = LocalTime.of(18, 0);
        require(BookingDeadline.isOpen(today, "上午", today.atTime(noon.minusSeconds(1))), "上午截止前");
        require(!BookingDeadline.isOpen(today, "上午", today.atTime(noon)), "上午截止边界");
        require(BookingDeadline.isOpen(today, "下午", today.atTime(evening.minusSeconds(1))), "下午截止前");
        require(!BookingDeadline.isOpen(today, "下午", today.atTime(evening)), "下午截止边界");
        require(BookingDeadline.isOpen(today.plusDays(1), "上午", today.atTime(evening)), "未来排班可预挂");
        System.out.println("[OK] 0a. 上午 12:00 / 下午 18:00 挂号截止规则边界");
    }

    private static void verifyTlsRules() {
        require(DatabaseConfigService.validateUrl("jdbc:opengauss://example.com:7654/hospital?sslmode=verify-full&sslrootcert=/ca.crt").verifiesServerIdentity(),
                "openGauss verify-full 应识别为强校验");
        require(DatabaseConfigService.validateUrl("jdbc:mysql://example.com:3306/hospital?sslMode=VERIFY_IDENTITY&connectionTimeZone=Asia/Shanghai").verifiesServerIdentity(),
                "MySQL VERIFY_IDENTITY 应识别为强校验");
        require(!DatabaseConfigService.validateUrl("jdbc:opengauss://example.com:7654/hospital?sslmode=require").verifiesServerIdentity(),
                "openGauss require 不应宣称已校验身份");
        expectBusinessError(() -> DatabaseConfigService.validateUrl("jdbc:mysql://example.com:3306/hospital?sslMode=DISABLED"),
                "公网地址禁用 TLS 应被拦截");
        DatabaseConfigService.validateUrl("jdbc:mysql://127.0.0.1:33306/hospital_acceptance?sslMode=DISABLED");
        System.out.println("[OK] 0b. TLS 校验级别识别与非本机明文拦截策略");
    }

    private static void verifyDepartmentSnapshot(int scheduleId, int doctorId) throws SQLException {
        try (Connection conn = DBUtil.getConnection()) {
            conn.setAutoCommit(false);
            try {
                int oldDept = one(conn, "select dept_id from schedule where schedule_id=?", Integer.class, scheduleId);
                int newDept = one(conn, "select min(dept_id) from dept where dept_id<>?", Integer.class, oldDept);
                LocalDate today = LocalDate.now();
                StatsDao dao = new StatsDao();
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
        System.out.println("[OK] 10. 医生调科后历史科室统计保持原科室归属");
    }

    private static void verifyFourConsistencyChecks() throws SQLException {
        String[][] checks = {
                {"同一号源有多张有效单", "select count(*) from (select slot_id from registration where status in ('已挂号','已就诊') group by slot_id having count(*) > 1) t"},
                {"号源与有效挂号状态不一致", "select count(*) from slot sl where (sl.status='已挂' and not exists (select 1 from registration r where r.slot_id=sl.slot_id and r.status in ('已挂号','已就诊'))) or (sl.status<>'已挂' and exists (select 1 from registration r where r.slot_id=sl.slot_id and r.status in ('已挂号','已就诊')))"},
                {"停诊排班含可挂号源", "select count(*) from slot sl join schedule s on s.schedule_id=sl.schedule_id where s.status='停诊' and sl.status='可挂'"},
                {"已退号且仍已收费或退款缺时间", "select count(*) from charge c join registration r on r.reg_id=c.reg_id where (r.status='已退号' and c.status='已收费') or (c.status='已退费' and c.refund_time is null)"}
        };
        try (Connection conn = DBUtil.getConnection()) {
            for (String[] chk : checks) {
                int failures = one(conn, chk[1], Integer.class);
                require(failures == 0, "一致性检查失败 [" + chk[0] + "] failures=" + failures);
            }
        }
    }

    private static DailyPaymentStat cash(StatsService stats, LocalDate date) {
        return stats.dailySummary(date).stream().filter(s -> "现金".equals(s.method())).findFirst()
                .orElse(new DailyPaymentStat("现金", 0, BigDecimal.ZERO, 0, BigDecimal.ZERO));
    }

    private static List<Integer> runSimultaneously(List<Callable<Integer>> actions) throws Exception {
        int n = actions.size();
        CountDownLatch ready = new CountDownLatch(n);
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(n)) {
            List<Future<Integer>> futures = new ArrayList<>();
            for (Callable<Integer> action : actions) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    try {
                        return action.call();
                    } catch (BusinessException e) {
                        return 0;
                    }
                }));
            }
            require(ready.await(10, TimeUnit.SECONDS), "并发线程未就绪");
            start.countDown();
            List<Integer> results = new ArrayList<>();
            for (Future<Integer> f : futures) {
                results.add(f.get(30, TimeUnit.SECONDS));
            }
            return results;
        }
    }

    private static void expectBusinessError(Runnable action, String desc) {
        try {
            action.run();
        } catch (BusinessException expected) {
            return;
        }
        throw new IllegalStateException("预期应触发 BusinessException 但未触发：" + desc);
    }

    private static <T> T one(Connection conn, String sql, Class<T> type, int... params) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setInt(i + 1, params[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                require(rs.next(), "缺少数据：" + sql);
                Object v = type == Integer.class ? rs.getInt(1)
                        : (type == BigDecimal.class ? rs.getBigDecimal(1) : rs.getString(1));
                require(v != null && !rs.wasNull(), "查询结果为空：" + sql);
                return type.cast(v);
            }
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException("断言失败：" + message);
        }
    }
}

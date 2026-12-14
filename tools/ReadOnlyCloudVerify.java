import hospital.dao.SysUserDao;
import hospital.entity.Dept;
import hospital.entity.Doctor;
import hospital.entity.PageResult;
import hospital.entity.Patient;
import hospital.entity.Registration;
import hospital.entity.Schedule;
import hospital.entity.SlotDetail;
import hospital.entity.SysUser;
import hospital.service.DeptService;
import hospital.service.DoctorService;
import hospital.service.PatientService;
import hospital.service.RegistrationService;
import hospital.service.ScheduleService;
import hospital.service.SlotService;
import hospital.service.StatsService;
import hospital.service.SysUserService;
import hospital.util.DBUtil;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;

/**
 * 云端共享库严格只读验收工具（支持 openGauss 与 MySQL 8.4）：
 * 1. 不对任何业务表（public.* / hospital.*）执行 INSERT/UPDATE/DELETE 或 DDL；
 * 2. 验证所有新版查询、分页、LIKE 转义、停诊待处理查询（含原 MySQL strpos 修复）、
 *    单 SQL 聚合排班、号源明细、统计报表、4 项一致性核对、连接池复用提速；
 * 3. 不输出任何主机 IP、用户名、密码或配置明文。
 */
public class ReadOnlyCloudVerify {

    public static void main(String[] args) throws Exception {
        if (args.length < 1) {
            System.err.println("用法: ReadOnlyCloudVerify <config-path> [label]");
            System.exit(1);
        }
        Path cfg = Path.of(args[0]);
        String label = args.length >= 2 ? args[1] : cfg.getFileName().toString();
        DBUtil.switchConfig(cfg);

        System.out.println("=== 只读实库验收：" + label + " ===");
        System.out.println("配置摘要：" + DBUtil.activeDatabaseSummary());
        System.out.println("TLS 评估：" + DBUtil.activeTlsAssessment().summary());

        // 1. 首次建连耗时 + 8 表检查 + 4 项一致性检查
        long t0 = System.currentTimeMillis();
        boolean mysql;
        int doctorUserId;
        int anyScheduleId;
        try (Connection conn = DBUtil.getConnection()) {
            long t1 = System.currentTimeMillis();
            mysql = DBUtil.isMySql(conn);
            System.out.println("[OK] 首次建连耗时=" + (t1 - t0) + "ms | 产品="
                    + conn.getMetaData().getDatabaseProductName() + " " + conn.getMetaData().getDatabaseProductVersion());

            new SysUserDao().checkHospitalSchema(conn);
            System.out.println("[OK] 8 表及 v1.2 字段完整性检查通过");

            String[][] checks = {
                    {"同一号源有多张有效单", "select count(*) from (select slot_id from registration where status in ('已挂号','已就诊') group by slot_id having count(*) > 1) t"},
                    {"号源与有效挂号状态不一致", "select count(*) from slot sl where (sl.status='已挂' and not exists (select 1 from registration r where r.slot_id=sl.slot_id and r.status in ('已挂号','已就诊'))) or (sl.status<>'已挂' and exists (select 1 from registration r where r.slot_id=sl.slot_id and r.status in ('已挂号','已就诊')))"},
                    {"停诊排班含可挂号源", "select count(*) from slot sl join schedule s on s.schedule_id=sl.schedule_id where s.status='停诊' and sl.status='可挂'"},
                    {"已退号且仍已收费或退款缺时间", "select count(*) from charge c join registration r on r.reg_id=c.reg_id where (r.status='已退号' and c.status='已收费') or (c.status='已退费' and c.refund_time is null)"}
            };
            for (String[] chk : checks) {
                try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(chk[1])) {
                    rs.next();
                    int cnt = rs.getInt(1);
                    if (cnt != 0) {
                        throw new IllegalStateException("一致性异常：" + chk[0] + " = " + cnt);
                    }
                }
            }
            System.out.println("[OK] 4 项一致性核查全部为 0");

            try (Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("select user_id from sys_user where username='doctor1'")) {
                rs.next();
                doctorUserId = rs.getInt(1);
            }
            try (Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("select min(schedule_id) from schedule")) {
                rs.next();
                anyScheduleId = rs.getInt(1);
            }
        }

        // 2. 验证连接池复用 + 全部升级后的只读 Service 查询
        long p0 = System.currentTimeMillis();
        DeptService deptService = new DeptService();
        DoctorService doctorService = new DoctorService();
        PatientService patientService = new PatientService();
        SysUserService userService = new SysUserService();
        ScheduleService scheduleService = new ScheduleService();
        SlotService slotService = new SlotService();
        RegistrationService regService = new RegistrationService();
        StatsService statsService = new StatsService();

        PageResult<Dept> depts = deptService.searchPage("科", "启用", 1, 20);
        PageResult<Doctor> docs = doctorService.searchPage(null, "医师", "在职", 1, 20);
        PageResult<Patient> pat1 = patientService.searchPage(null, null, 1, 20);
        PageResult<Patient> pat2 = patientService.searchPage(null, null, 2, 20);
        PageResult<Patient> patEsc = patientService.searchPage("_%!", null, 1, 20);
        PageResult<SysUser> users = userService.searchPage(null, null, "启用", 1, 20);

        LocalDate today = LocalDate.now();
        PageResult<Schedule> scheds = scheduleService.searchPage(null, today.minusDays(7), today.plusDays(7), null, null, 1, 20);
        List<SlotDetail> slotDetails = slotService.listDetailsBySchedule(anyScheduleId);
        PageResult<Registration> regsAll = regService.searchPage(null, null, today.minusDays(7), today, null, null, null, false, 1, 20);
        PageResult<Registration> regsUnpaid = regService.searchPage("张", null, today.minusDays(7), today, null, null, "未收费", false, 1, 20);
        // 重点验证修复原 MySQL strpos() 崩溃的停诊待处理关键词检索
        List<Registration> stoppedKw = regService.findStoppedPending("张");
        PageResult<Registration> stoppedPage = regService.searchPage("张", null, null, null, null, null, null, true, 1, 20);
        List<Registration> docQueue = regService.findOwnByDate(doctorUserId, today, null, null);

        StatsService.OverviewSnapshot overview = statsService.loadOverview(today);
        StatsService.FullReportBundle reports = statsService.loadAllReports(today.minusDays(7), today, false);
        StatsService.FullReportBundle reportsByDoc = statsService.loadAllReports(today.minusDays(7), today, true);
        long p1 = System.currentTimeMillis();

        System.out.println("[OK] 连接池复用执行全部 16 项业务只读/分页/聚合查询耗时=" + (p1 - p0) + "ms");
        System.out.println("     科室=" + depts.totalCount() + " | 在职医生=" + docs.totalCount()
                + " | 患者=" + pat1.totalCount() + " (第1页" + pat1.items().size() + "/第2页" + pat2.items().size()
                + ", 转义匹配=" + patEsc.totalCount() + ") | 启用用户=" + users.totalCount());
        System.out.println("     近15天排班=" + scheds.totalCount() + " | 样例排班号源明细=" + slotDetails.size()
                + " | 近8天挂号=" + regsAll.totalCount() + " | 含'张'未收费=" + regsUnpaid.totalCount());
        System.out.println("     停诊待处理(关键词'张')=" + stoppedKw.size() + " (分页=" + stoppedPage.totalCount()
                + ") | doctor1 今日队列=" + docQueue.size());
        System.out.println("     概览(今日挂号=" + overview.totalRegistrations() + ", 号源=" + overview.totalSlots()
                + ", 退款=" + overview.refundCount() + ", 净收入=" + overview.netIncome()
                + ", 停诊待退=" + overview.stoppedPendingCount() + ") | 报表科室=" + reports.counts().size()
                + " / 医生=" + reportsByDoc.counts().size());

        // 3. openGauss 会话级临时表方言验证（绝不触碰 public 业务表或序列）
        if (!mysql) {
            verifyOpenGaussSessionTempDialect();
        }

        System.out.println("=== 只读实库验收通过：" + label + " ===");
        DBUtil.shutdownPool();
    }

    private static void verifyOpenGaussSessionTempDialect() throws SQLException {
        try (Connection conn = DBUtil.getConnection()) {
            conn.setAutoCommit(false);
            try {
                try (Statement st = conn.createStatement()) {
                    st.executeUpdate("create temp table tmp_upgrade_verify ("
                            + "id int primary key, name varchar(60) not null unique) on commit delete rows");
                }
                int id1 = DBUtil.executeInsertReturningId(conn,
                        "insert into tmp_upgrade_verify (id, name) values (101, ?)", "id",
                        ps -> ps.setString(1, "多库_%!_验证"));
                if (id1 != 101) {
                    throw new IllegalStateException("openGauss RETURNING 主键返回失败");
                }
                try (PreparedStatement ps = conn.prepareStatement(
                        "insert into tmp_upgrade_verify (id, name) values (102, ?), (103, ?)")) {
                    ps.setString(1, "批量A");
                    ps.setString(2, "批量B");
                    if (ps.executeUpdate() != 2) {
                        throw new IllegalStateException("openGauss 多行 INSERT 失败");
                    }
                }
                try (PreparedStatement ps = conn.prepareStatement(
                        "select id from tmp_upgrade_verify where name like ? escape '!' for update")) {
                    ps.setString(1, DBUtil.toLikePattern("_%!"));
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next() || rs.getInt(1) != id1) {
                            throw new IllegalStateException("openGauss LIKE ESCAPE + FOR UPDATE 校验失败");
                        }
                    }
                }
                // 校验 23505 唯一冲突识别（利用 SAVEPOINT 避免中止主事务）
                var sp = conn.setSavepoint("dup_check");
                boolean dupCaught = false;
                try {
                    DBUtil.executeInsertReturningId(conn,
                            "insert into tmp_upgrade_verify (id, name) values (104, ?)", "id",
                            ps -> ps.setString(1, "批量A"));
                } catch (SQLException e) {
                    dupCaught = DBUtil.isUniqueViolation(e);
                    conn.rollback(sp);
                }
                if (!dupCaught) {
                    throw new IllegalStateException("openGauss 唯一冲突 23505 识别失败");
                }
                System.out.println("[OK] openGauss 会话级 pg_temp 方言自检通过（RETURNING 主键 / 多行 INSERT / LIKE ESCAPE / FOR UPDATE / 23505，零触碰 public 表）");
            } finally {
                conn.rollback();
                conn.setAutoCommit(true);
            }
        }
    }
}

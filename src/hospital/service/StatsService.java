package hospital.service;

import hospital.dao.RegistrationDao;
import hospital.dao.StatsDao;
import hospital.entity.stat.DailyPaymentStat;
import hospital.entity.stat.DeptCountStat;
import hospital.entity.stat.IncomeStat;
import hospital.entity.stat.RateStat;
import hospital.util.DBUtil;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

/**
 * 统计报表业务类：支持单连接批量聚合加载（门诊概览与四表合一），降低远端网络开销。
 */
public class StatsService {

    public record OverviewSnapshot(
            List<DeptCountStat> deptCounts,
            int totalRegistrations,
            int usedSlots,
            int totalSlots,
            int refundCount,
            BigDecimal netIncome,
            int stoppedPendingCount
    ) {
    }

    public record FullReportBundle(
            List<DeptCountStat> counts,
            List<RateStat> usage,
            List<RateStat> refundRates,
            List<IncomeStat> incomes
    ) {
    }

    private final StatsDao statsDao = new StatsDao();
    private final RegistrationDao registrationDao = new RegistrationDao();

    /** 单条复用连接一次性加载门诊概览所有指标与停诊待退预警。 */
    public OverviewSnapshot loadOverview(LocalDate date) {
        LocalDate target = date == null ? LocalDate.now() : date;
        try (Connection conn = DBUtil.getConnection()) {
            List<DeptCountStat> counts = statsDao.countRegByDept(conn, target, target);
            List<RateStat> rates = statsDao.slotUsageByDept(conn, target, target);
            List<DailyPaymentStat> daily = statsDao.dailySummary(conn, target);
            int stoppedPending = registrationDao.countStoppedPending(conn, target);

            int totalReg = counts.stream().mapToInt(DeptCountStat::getRegCount).sum();
            int used = rates.stream().mapToInt(RateStat::getHit).sum();
            int total = rates.stream().mapToInt(RateStat::getTotal).sum();
            int refunds = daily.stream().mapToInt(DailyPaymentStat::refundCount).sum();
            BigDecimal net = daily.stream().map(DailyPaymentStat::netAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            return new OverviewSnapshot(counts, totalReg, used, total, refunds, net, stoppedPending);
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("加载门诊概览", e), e);
        }
    }

    /** 单条复用连接一次性加载四个统计页签。 */
    public FullReportBundle loadAllReports(LocalDate from, LocalDate to, boolean byDoctor) {
        LocalDate start = defaultFrom(from);
        LocalDate end = defaultTo(to);
        checkRange(start, end);
        try (Connection conn = DBUtil.getConnection()) {
            List<DeptCountStat> counts = byDoctor
                    ? statsDao.countRegByDoctor(conn, start, end)
                    : statsDao.countRegByDept(conn, start, end);
            List<RateStat> usage = statsDao.slotUsageByDept(conn, start, end);
            List<RateStat> refund = statsDao.refundRateByDept(conn, start, end);
            List<IncomeStat> income = statsDao.incomeByDept(conn, start, end);
            return new FullReportBundle(counts, usage, refund, income);
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("加载统计报表", e), e);
        }
    }

    public List<DeptCountStat> countRegByDept(LocalDate from, LocalDate to) {
        LocalDate start = defaultFrom(from);
        LocalDate end = defaultTo(to);
        checkRange(start, end);
        try (Connection conn = DBUtil.getConnection()) {
            return statsDao.countRegByDept(conn, start, end);
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("统计科室挂号量", e), e);
        }
    }

    public List<DeptCountStat> countRegByDoctor(LocalDate from, LocalDate to) {
        LocalDate start = defaultFrom(from);
        LocalDate end = defaultTo(to);
        checkRange(start, end);
        try (Connection conn = DBUtil.getConnection()) {
            return statsDao.countRegByDoctor(conn, start, end);
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("统计医生挂号量", e), e);
        }
    }

    public List<RateStat> slotUsageByDept(LocalDate from, LocalDate to) {
        LocalDate start = defaultFrom(from);
        LocalDate end = defaultTo(to);
        checkRange(start, end);
        try (Connection conn = DBUtil.getConnection()) {
            return statsDao.slotUsageByDept(conn, start, end);
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("统计号源使用率", e), e);
        }
    }

    public List<RateStat> refundRateByDept(LocalDate from, LocalDate to) {
        LocalDate start = defaultFrom(from);
        LocalDate end = defaultTo(to);
        checkRange(start, end);
        try (Connection conn = DBUtil.getConnection()) {
            return statsDao.refundRateByDept(conn, start, end);
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("统计退号率", e), e);
        }
    }

    public List<IncomeStat> incomeByDept(LocalDate from, LocalDate to) {
        LocalDate start = defaultFrom(from);
        LocalDate end = defaultTo(to);
        checkRange(start, end);
        try (Connection conn = DBUtil.getConnection()) {
            return statsDao.incomeByDept(conn, start, end);
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("统计科室收入", e), e);
        }
    }

    public List<DailyPaymentStat> dailySummary(LocalDate date) {
        LocalDate target = date == null ? LocalDate.now() : date;
        try (Connection conn = DBUtil.getConnection()) {
            return statsDao.dailySummary(conn, target);
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("统计日结汇总", e), e);
        }
    }

    private static LocalDate defaultFrom(LocalDate from) {
        return from == null ? LocalDate.now().withDayOfMonth(1) : from;
    }

    private static LocalDate defaultTo(LocalDate to) {
        return to == null ? LocalDate.now() : to;
    }

    private static void checkRange(LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            throw new BusinessException("起始日期不能晚于结束日期");
        }
    }
}

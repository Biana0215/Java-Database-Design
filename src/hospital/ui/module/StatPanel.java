package hospital.ui.module;

import hospital.entity.stat.DeptCountStat;
import hospital.entity.stat.IncomeStat;
import hospital.entity.stat.RateStat;
import hospital.service.StatsService;
import hospital.ui.common.AsyncRunner;
import hospital.ui.common.CsvExporter;
import hospital.ui.common.DateSpinner;
import hospital.ui.common.TableUtil;
import hospital.ui.common.UiTheme;
import hospital.ui.common.UiUtil;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 统计报表：单连接异步批量拉取四类报表，新增快捷日期区间、底部全院合计条与 CSV 导出。
 */
public class StatPanel extends JPanel {

    private static final String[] COUNT_COLUMNS = {"科室 / 医生", "挂号人次"};
    private static final String[] USAGE_COLUMNS = {"科室", "放号总数", "已挂数", "使用率(%)"};
    private static final String[] REFUND_COLUMNS = {"科室", "挂号数", "退号数", "退号率(%)"};
    private static final String[] INCOME_COLUMNS = {"科室", "收款笔数", "收款总额（元）"};

    private static final String TAB_COUNT = "挂号量统计";
    private static final String TAB_USAGE = "号源使用率";
    private static final String TAB_REFUND = "退号率";
    private static final String TAB_INCOME = "收入统计";

    private final StatsService statsService = new StatsService();
    private final AsyncRunner.SerialLoader loader = new AsyncRunner.SerialLoader();

    private final DateSpinner fromSpinner = new DateSpinner(LocalDate.now().withDayOfMonth(1));
    private final DateSpinner toSpinner = new DateSpinner(LocalDate.now());
    private final JCheckBox byDoctor = new JCheckBox("按医生细分");
    private final JTabbedPane tabbedPane = new JTabbedPane();
    private final JLabel footerSummary = new JLabel("正在加载统计报表…");

    private final JTable countTable = TableUtil.createReadOnlyTable(COUNT_COLUMNS);
    private final JTable usageTable = TableUtil.createReadOnlyTable(USAGE_COLUMNS);
    private final JTable refundTable = TableUtil.createReadOnlyTable(REFUND_COLUMNS);
    private final JTable incomeTable = TableUtil.createReadOnlyTable(INCOME_COLUMNS);

    private StatsService.FullReportBundle lastBundle;

    public StatPanel() {
        this(0);
    }

    public StatPanel(int tabIndex) {
        setLayout(new BorderLayout(0, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        add(buildQueryBar(), BorderLayout.NORTH);
        add(buildTabbedPane(), BorderLayout.CENTER);
        add(buildFooterBar(), BorderLayout.SOUTH);

        installCenterRenderer(countTable);
        installCenterRenderer(usageTable);
        installCenterRenderer(refundTable);
        installCenterRenderer(incomeTable);

        tabbedPane.setSelectedIndex(tabIndex >= 0 && tabIndex < tabbedPane.getTabCount() ? tabIndex : 0);
        tabbedPane.addChangeListener(e -> updateFooterSummary());
        reloadAllAsync();
    }

    private JPanel buildQueryBar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        bar.add(new JLabel("起始日期："));
        bar.add(fromSpinner);
        bar.add(new JLabel("结束日期："));
        bar.add(toSpinner);
        JButton statButton = new JButton("统计");
        statButton.addActionListener(e -> reloadAllAsync());
        JButton todayBtn = new JButton("今日");
        todayBtn.addActionListener(e -> applyRange(LocalDate.now(), LocalDate.now()));
        JButton weekBtn = new JButton("近7日");
        weekBtn.addActionListener(e -> applyRange(LocalDate.now().minusDays(6), LocalDate.now()));
        JButton monthBtn = new JButton("本月");
        monthBtn.addActionListener(e -> applyRange(LocalDate.now().withDayOfMonth(1), LocalDate.now()));
        JButton exportBtn = new JButton("导出 CSV");
        exportBtn.addActionListener(e -> exportActiveTab());

        bar.add(statButton);
        bar.add(todayBtn);
        bar.add(weekBtn);
        bar.add(monthBtn);
        bar.add(exportBtn);
        return bar;
    }

    private void applyRange(LocalDate from, LocalDate to) {
        fromSpinner.setLocalDate(from);
        toSpinner.setLocalDate(to);
        reloadAllAsync();
    }

    private JTabbedPane buildTabbedPane() {
        JPanel countPanel = new JPanel(new BorderLayout());
        byDoctor.addActionListener(e -> reloadAllAsync());
        countPanel.add(byDoctor, BorderLayout.NORTH);
        countPanel.add(wrap(countTable, "按挂号日期统计挂号人次（含已退号，归属排班当时科室）"), BorderLayout.CENTER);
        tabbedPane.addTab(TAB_COUNT, countPanel);
        tabbedPane.addTab(TAB_USAGE, wrap(usageTable, "按出诊日期统计（已挂数 ÷ 放号总数，停诊号源计入分母）"));
        tabbedPane.addTab(TAB_REFUND, wrap(refundTable, "按挂号日期统计（已退号单数 ÷ 挂号单数）"));
        tabbedPane.addTab(TAB_INCOME, wrap(incomeTable, "按收费日期统计历史收款总额，退款与净额见「日结汇总」"));
        return tabbedPane;
    }

    private JPanel buildFooterBar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 10));
        bar.setOpaque(false);
        bar.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, UiTheme.BORDER));
        footerSummary.setFont(UiTheme.font(Font.PLAIN, 13));
        footerSummary.setForeground(UiTheme.TEXT_PRIMARY);
        bar.add(footerSummary);
        return bar;
    }

    private JScrollPane wrap(JTable table, String title) {
        JScrollPane scrollPane = new JScrollPane(table);
        scrollPane.setBorder(UiTheme.tableTitle(title));
        return scrollPane;
    }

    private void installCenterRenderer(JTable table) {
        DefaultTableCellRenderer renderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                Component c = super.getTableCellRendererComponent(t, value, isSelected, hasFocus, row, column);
                setHorizontalAlignment(SwingConstants.CENTER);
                return c;
            }
        };
        for (int i = 0; i < table.getColumnCount(); i++) {
            table.getColumnModel().getColumn(i).setCellRenderer(renderer);
        }
    }

    private void reloadAllAsync() {
        LocalDate from = fromSpinner.getLocalDate();
        LocalDate to = toSpinner.getLocalDate();
        if (from.isAfter(to)) {
            UiUtil.warn(this, "起始日期不能晚于结束日期");
            return;
        }
        boolean doctorDetail = byDoctor.isSelected();
        loader.load(this,
                () -> {
                    footerSummary.setText("正在聚合统计 " + from + " 至 " + to + " 的四类报表…");
                    footerSummary.setForeground(UiTheme.TEXT_MUTED);
                    for (JTable t : new JTable[]{countTable, usageTable, refundTable, incomeTable}) {
                        TableUtil.setEmptyText(t, "正在统计中…");
                    }
                },
                () -> statsService.loadAllReports(from, to, doctorDetail),
                bundle -> {
                    lastBundle = bundle;
                    fillCount(bundle.counts());
                    fillUsage(bundle.usage());
                    fillRefund(bundle.refundRates());
                    fillIncome(bundle.incomes());
                    updateFooterSummary();
                },
                err -> {
                    footerSummary.setText("统计失败：" + AsyncRunner.resolveMessage(err));
                    footerSummary.setForeground(UiTheme.DANGER);
                    UiUtil.showThrowable(this, err);
                });
    }

    private void fillCount(List<DeptCountStat> list) {
        List<Object[]> data = new ArrayList<>();
        for (DeptCountStat s : list) {
            data.add(new Object[]{value(s.getDeptName()), s.getRegCount()});
        }
        TableUtil.setEmptyText(countTable, "区间内暂无挂号记录");
        TableUtil.fillRows(countTable, data);
    }

    private void fillUsage(List<RateStat> list) {
        List<Object[]> data = new ArrayList<>();
        for (RateStat s : list) {
            data.add(new Object[]{value(s.getDeptName()), s.getTotal(), s.getHit(), s.getRate()});
        }
        TableUtil.setEmptyText(usageTable, "区间内暂无排班号源");
        TableUtil.fillRows(usageTable, data);
    }

    private void fillRefund(List<RateStat> list) {
        List<Object[]> data = new ArrayList<>();
        for (RateStat s : list) {
            data.add(new Object[]{value(s.getDeptName()), s.getTotal(), s.getHit(), s.getRate()});
        }
        TableUtil.setEmptyText(refundTable, "区间内暂无挂号与退号记录");
        TableUtil.fillRows(refundTable, data);
    }

    private void fillIncome(List<IncomeStat> list) {
        List<Object[]> data = new ArrayList<>();
        for (IncomeStat s : list) {
            BigDecimal amount = s.getAmount() == null ? BigDecimal.ZERO : s.getAmount().setScale(2, RoundingMode.HALF_UP);
            data.add(new Object[]{value(s.getLabel()), s.getCount(), amount});
        }
        TableUtil.setEmptyText(incomeTable, "区间内暂无收费记录");
        TableUtil.fillRows(incomeTable, data);
    }

    private void updateFooterSummary() {
        if (lastBundle == null) return;
        footerSummary.setForeground(UiTheme.PRIMARY_DARK);
        String range = fromSpinner.getLocalDate() + " 至 " + toSpinner.getLocalDate();
        int idx = tabbedPane.getSelectedIndex();
        if (idx == 0) {
            int total = lastBundle.counts().stream().mapToInt(DeptCountStat::getRegCount).sum();
            footerSummary.setText(range + " 全院挂号量合计：" + total + " 人次（共 " + lastBundle.counts().size() + " 项）");
        } else if (idx == 1) {
            int total = lastBundle.usage().stream().mapToInt(RateStat::getTotal).sum();
            int hit = lastBundle.usage().stream().mapToInt(RateStat::getHit).sum();
            double rate = total == 0 ? 0.0 : Math.round(hit * 1000.0 / total) / 10.0;
            footerSummary.setText(range + " 全院号源使用率：已挂 " + hit + " / 放号 " + total + "（" + rate + "%）");
        } else if (idx == 2) {
            int total = lastBundle.refundRates().stream().mapToInt(RateStat::getTotal).sum();
            int hit = lastBundle.refundRates().stream().mapToInt(RateStat::getHit).sum();
            double rate = total == 0 ? 0.0 : Math.round(hit * 1000.0 / total) / 10.0;
            footerSummary.setText(range + " 全院退号率：已退 " + hit + " / 挂号 " + total + "（" + rate + "%）");
        } else {
            int count = lastBundle.incomes().stream().mapToInt(IncomeStat::getCount).sum();
            BigDecimal amt = lastBundle.incomes().stream()
                    .map(s -> s.getAmount() == null ? BigDecimal.ZERO : s.getAmount())
                    .reduce(BigDecimal.ZERO, BigDecimal::add)
                    .setScale(2, RoundingMode.HALF_UP);
            footerSummary.setText(range + " 全院历史收款合计：" + count + " 笔，总额 ¥" + amt.toPlainString());
        }
    }

    private void exportActiveTab() {
        int idx = tabbedPane.getSelectedIndex();
        JTable target = switch (idx) {
            case 0 -> countTable;
            case 1 -> usageTable;
            case 2 -> refundTable;
            default -> incomeTable;
        };
        String name = tabbedPane.getTitleAt(idx) + "_" + fromSpinner.getLocalDate() + "_" + toSpinner.getLocalDate();
        CsvExporter.exportTable(this, target, name);
    }

    private static String value(String text) {
        return text == null ? "" : text;
    }
}

package hospital.ui.module;

import hospital.entity.stat.DailyPaymentStat;
import hospital.service.StatsService;
import hospital.ui.common.AsyncRunner;
import hospital.ui.common.CsvExporter;
import hospital.ui.common.DateSpinner;
import hospital.ui.common.TableUtil;
import hospital.ui.common.UiTheme;
import hospital.ui.common.UiUtil;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 日结汇总面板：异步统计、收退分账展示（支持跨日退费净额为负红字标示）、快捷日期切换及 CSV 导出。
 */
public class DailySummaryPanel extends JPanel {

    private static final String[] COLUMNS = {"支付方式", "收款笔数", "收款（元）", "退款笔数", "退款（元）", "净额（元）"};
    private static final Color COLOR_NEGATIVE = new Color(200, 0, 0);
    private static final int AMOUNT_COLUMN = 5;

    private final StatsService statsService = new StatsService();
    private final AsyncRunner.SerialLoader loader = new AsyncRunner.SerialLoader();

    private final DateSpinner dateSpinner = new DateSpinner(LocalDate.now());
    private final JTable table = TableUtil.createReadOnlyTable(COLUMNS);
    private final JLabel summaryLabel = new JLabel("正在加载日结数据…");
    private final JButton statButton = new JButton("统计");
    private final JButton exportButton = new JButton("导出 CSV");

    public DailySummaryPanel() {
        setLayout(new BorderLayout(0, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        add(buildQueryBar(), BorderLayout.NORTH);
        add(buildTableArea(), BorderLayout.CENTER);
        add(buildSummaryBar(), BorderLayout.SOUTH);

        installAmountRenderer();
        reloadAsync();
    }

    private JPanel buildQueryBar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        bar.add(new JLabel("日结日期："));
        bar.add(dateSpinner);
        statButton.addActionListener(e -> reloadAsync());
        JButton todayBtn = new JButton("今日");
        todayBtn.addActionListener(e -> {
            dateSpinner.setLocalDate(LocalDate.now());
            reloadAsync();
        });
        JButton yesterdayBtn = new JButton("昨日");
        yesterdayBtn.addActionListener(e -> {
            dateSpinner.setLocalDate(LocalDate.now().minusDays(1));
            reloadAsync();
        });
        exportButton.addActionListener(e -> CsvExporter.exportTable(this, table,
                "日结汇总_" + dateSpinner.getLocalDate()));
        bar.add(statButton);
        bar.add(todayBtn);
        bar.add(yesterdayBtn);
        bar.add(exportButton);
        return bar;
    }

    private JScrollPane buildTableArea() {
        JScrollPane scrollPane = new JScrollPane(table);
        scrollPane.setBorder(UiTheme.tableTitle("按支付方式日结汇总（收款按收费日、退款按退费日分别入账）"));
        return scrollPane;
    }

    private JPanel buildSummaryBar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 10));
        bar.setOpaque(false);
        bar.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, UiTheme.BORDER));
        summaryLabel.setFont(UiTheme.font(Font.PLAIN, 13));
        summaryLabel.setForeground(UiTheme.TEXT_PRIMARY);
        bar.add(summaryLabel);
        return bar;
    }

    private void installAmountRenderer() {
        DefaultTableCellRenderer renderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                Component c = super.getTableCellRendererComponent(t, value, isSelected, hasFocus, row, column);
                setHorizontalAlignment(SwingConstants.CENTER);
                if (!isSelected) {
                    c.setForeground(column == AMOUNT_COLUMN && value instanceof BigDecimal amount
                            && amount.signum() < 0 ? COLOR_NEGATIVE : t.getForeground());
                }
                return c;
            }
        };
        for (int i = 0; i < table.getColumnCount(); i++) {
            table.getColumnModel().getColumn(i).setCellRenderer(renderer);
        }
    }

    private void reloadAsync() {
        LocalDate date = dateSpinner.getLocalDate();
        loader.load(this,
                () -> {
                    summaryLabel.setText("正在汇总 " + date + " 的收退款明细…");
                    TableUtil.setEmptyText(table, "正在统计中…");
                },
                () -> statsService.dailySummary(date),
                list -> {
                    List<Object[]> data = new ArrayList<>();
                    BigDecimal payTotal = BigDecimal.ZERO;
                    BigDecimal refTotal = BigDecimal.ZERO;
                    BigDecimal netTotal = BigDecimal.ZERO;
                    int payments = 0;
                    int refunds = 0;
                    for (DailyPaymentStat stat : list) {
                        payTotal = payTotal.add(stat.paymentAmount());
                        refTotal = refTotal.add(stat.refundAmount());
                        netTotal = netTotal.add(stat.netAmount());
                        payments += stat.paymentCount();
                        refunds += stat.refundCount();
                        data.add(new Object[]{
                                stat.method(),
                                stat.paymentCount(),
                                stat.paymentAmount().setScale(2, RoundingMode.HALF_UP),
                                stat.refundCount(),
                                stat.refundAmount().setScale(2, RoundingMode.HALF_UP),
                                stat.netAmount().setScale(2, RoundingMode.HALF_UP)
                        });
                    }
                    TableUtil.setEmptyText(table, date + " 暂无收退费记录");
                    TableUtil.fillRows(table, data);
                    summaryLabel.setText(date + " 合计：收款 " + payments + " 笔（¥"
                            + payTotal.setScale(2, RoundingMode.HALF_UP).toPlainString()
                            + "）  |  退款 " + refunds + " 笔（¥"
                            + refTotal.setScale(2, RoundingMode.HALF_UP).toPlainString()
                            + "）  |  当日净额：¥" + netTotal.setScale(2, RoundingMode.HALF_UP).toPlainString());
                    summaryLabel.setForeground(netTotal.signum() < 0 ? COLOR_NEGATIVE : UiTheme.PRIMARY_DARK);
                },
                err -> {
                    TableUtil.setEmptyText(table, "统计失败，请重试");
                    summaryLabel.setText("统计失败：" + AsyncRunner.resolveMessage(err));
                    summaryLabel.setForeground(UiTheme.DANGER);
                    UiUtil.showThrowable(this, err);
                });
    }
}

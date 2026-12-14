package hospital.ui.module.dialog;

import hospital.entity.Schedule;
import hospital.entity.SlotDetail;
import hospital.service.SlotService;
import hospital.ui.common.AsyncRunner;
import hospital.ui.common.RegistrationDetailDialog;
import hospital.ui.common.TableUtil;
import hospital.ui.common.UiTheme;
import hospital.ui.common.UiUtil;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 号源明细对话框：异步查询单排班下全部号源及当前有效挂号单归属（患者、挂号状态、收费状态）。
 */
public class SlotDetailDialog extends JDialog {

    private static final String[] COLUMNS = {"序号", "号源状态", "当前挂号单", "患者姓名", "挂号状态", "收费状态"};
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final SlotService slotService = new SlotService();
    private final JTable table = TableUtil.createReadOnlyTable(COLUMNS);
    private final JLabel summaryLabel = new JLabel("正在加载号源明细…");
    private final JButton detailButton = new JButton("单据明细");
    private final JButton refreshButton = new JButton("刷新");

    private final Schedule schedule;
    private final List<SlotDetail> rows = new ArrayList<>();

    public SlotDetailDialog(Component parent, Schedule schedule) {
        super(SwingUtilities.getWindowAncestor(parent), buildTitle(schedule), ModalityType.APPLICATION_MODAL);
        this.schedule = schedule;
        initUi(parent);
        reloadAsync();
    }

    private void initUi(Component parent) {
        setLayout(new BorderLayout(0, 8));

        JPanel header = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 8));
        summaryLabel.setForeground(UiTheme.TEXT_MUTED);
        header.add(summaryLabel);
        add(header, BorderLayout.NORTH);

        installCenterRenderer();
        JScrollPane scrollPane = new JScrollPane(table);
        scrollPane.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createEmptyBorder(0, 12, 0, 12),
                UiTheme.tableTitle("号源与当前占用明细")));
        add(scrollPane, BorderLayout.CENTER);

        JPanel buttonBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        detailButton.setEnabled(false);
        detailButton.addActionListener(e -> openRegDetail());
        refreshButton.addActionListener(e -> reloadAsync());
        JButton closeButton = new JButton("关闭");
        closeButton.addActionListener(e -> dispose());
        buttonBar.add(detailButton);
        buttonBar.add(refreshButton);
        buttonBar.add(closeButton);
        add(buttonBar, BorderLayout.SOUTH);

        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                SlotDetail s = selectedSlot();
                detailButton.setEnabled(s != null && s.regId() != null);
            }
        });

        UiTheme.styleControls(getContentPane());
        setSize(760, 520);
        setLocationRelativeTo(parent);
        setResizable(true);
        getRootPane().setDefaultButton(closeButton);
    }

    private void installCenterRenderer() {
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

    private void reloadAsync() {
        if (schedule == null) {
            summaryLabel.setText("未获取到排班信息");
            return;
        }
        TableUtil.setEmptyText(table, "正在加载号源明细…");
        AsyncRunner.run(this, summaryLabel, "正在查询号源状态…",
                () -> slotService.listDetailsBySchedule(schedule.getScheduleId()),
                this::renderDetails, refreshButton);
    }

    private void renderDetails(List<SlotDetail> details) {
        rows.clear();
        List<Object[]> data = new ArrayList<>();
        int avail = 0, taken = 0, stopped = 0;
        for (SlotDetail d : details) {
            rows.add(d);
            if ("可挂".equals(d.slotStatus())) avail++;
            else if ("已挂".equals(d.slotStatus())) taken++;
            else if ("停用".equals(d.slotStatus())) stopped++;

            String chargeText = d.regId() == null ? "—"
                    : (d.chargeStatus() == null ? "未收费" : d.chargeStatus());
            data.add(new Object[]{
                    d.seqNo(),
                    d.slotStatus(),
                    d.regId() == null ? "—" : d.regId(),
                    d.patientName() == null ? "—" : d.patientName(),
                    d.regStatus() == null ? "—" : d.regStatus(),
                    chargeText
            });
        }
        TableUtil.setEmptyText(table, "该排班暂无号源");
        TableUtil.fillRows(table, data);
        summaryLabel.setText("共 " + details.size() + " 个号源 · 可挂 " + avail
                + " · 已挂 " + taken + " · 停用 " + stopped);
        detailButton.setEnabled(false);
    }

    private void openRegDetail() {
        SlotDetail s = selectedSlot();
        if (s == null || s.regId() == null) {
            UiUtil.warn(this, "请选中一个已挂号源查看单据明细");
            return;
        }
        RegistrationDetailDialog.show(this, s.regId());
    }

    private SlotDetail selectedSlot() {
        int idx = TableUtil.getSelectedRowModelIndex(table);
        if (idx < 0 || idx >= rows.size()) {
            return null;
        }
        return rows.get(idx);
    }

    private static String buildTitle(Schedule schedule) {
        if (schedule == null) {
            return "号源明细";
        }
        String date = schedule.getWorkDate() == null ? "" : schedule.getWorkDate().format(DATE_FORMAT);
        return "号源明细 - " + value(schedule.getDeptName()) + " · " + value(schedule.getDoctorName())
                + "（" + date + " " + value(schedule.getPeriod()) + "）";
    }

    private static String value(String text) {
        return text == null ? "" : text;
    }
}

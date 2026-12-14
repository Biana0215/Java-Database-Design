package hospital.ui.module;

import hospital.entity.PageResult;
import hospital.entity.Registration;
import hospital.entity.SysUser;
import hospital.service.RegistrationService;
import hospital.ui.Session;
import hospital.ui.common.AsyncRunner;
import hospital.ui.common.DateSpinner;
import hospital.ui.common.PaginationBar;
import hospital.ui.common.RegistrationDetailDialog;
import hospital.ui.common.TableUtil;
import hospital.ui.common.UiTheme;
import hospital.ui.common.UiUtil;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 退号退费面板：
 * 支持“停诊待处理”专项视图与待处理数量提示、关键词与日期范围检索、双库真分页、异步原子退号退费防重复提交。
 */
public class RefundPanel extends JPanel {

    private static final String[] COLUMNS = {"挂号单号", "患者", "科室", "医生", "就诊日期", "时段", "序号",
            "挂号费（元）", "排班状态", "挂号状态", "收费状态", "挂号时间"};
    private static final String STOPPED_PENDING = "停诊待处理";
    private static final String[] STATUS_OPTIONS = {"已挂号", STOPPED_PENDING, "已就诊", "已退号", "全部"};
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String ALL = "全部";
    private static final String STATUS_REGISTERED = "已挂号";

    private final RegistrationService registrationService = new RegistrationService();
    private final AsyncRunner.SerialLoader loader = new AsyncRunner.SerialLoader();

    private final JTextField keywordField = new JTextField(14);
    private final DateSpinner fromSpinner = new DateSpinner(LocalDate.now());
    private final DateSpinner toSpinner = new DateSpinner(LocalDate.now());
    private final JComboBox<String> statusCombo = new JComboBox<>(STATUS_OPTIONS);
    private final JLabel pendingHintLabel = new JLabel();
    private final JTable table = TableUtil.createReadOnlyTable(COLUMNS);
    private final JButton detailButton = new JButton("单据明细");
    private final JButton refundButton = new JButton("退号");
    private final PaginationBar paginationBar;

    private final List<Registration> rows = new ArrayList<>();
    private boolean refunding;
    private boolean switchingMode;

    public RefundPanel() {
        setLayout(new BorderLayout(0, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        paginationBar = new PaginationBar(20, (page, size) -> loadPage(page, size));

        add(buildQueryBar(), BorderLayout.NORTH);
        add(buildTableArea(), BorderLayout.CENTER);
        add(buildBottomArea(), BorderLayout.SOUTH);

        installCenterRenderer();
        bindEvents();
        loadPage(1, paginationBar.getPageSize());
    }

    /** 供门诊概览或排班管理一键跳转至“停诊待处理”模式。 */
    public void switchToStoppedPending() {
        switchingMode = true;
        try {
            statusCombo.setSelectedItem(STOPPED_PENDING);
            keywordField.setText("");
            updateDateSpinnersEnabled();
        } finally {
            switchingMode = false;
        }
        paginationBar.resetToFirstPage();
        loadPage(1, paginationBar.getPageSize());
    }

    private JPanel buildQueryBar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        keywordField.putClientProperty("JTextField.placeholderText", "单号 / 患者 / 电话 / 医生");
        statusCombo.setPreferredSize(new Dimension(114, 32));
        bar.add(new JLabel("检索："));
        bar.add(keywordField);
        bar.add(new JLabel("挂号日期："));
        bar.add(fromSpinner);
        bar.add(new JLabel("至"));
        bar.add(toSpinner);
        bar.add(new JLabel("筛选："));
        bar.add(statusCombo);

        JButton queryButton = new JButton("查询");
        queryButton.addActionListener(e -> {
            paginationBar.resetToFirstPage();
            loadPage(1, paginationBar.getPageSize());
        });
        bar.add(queryButton);
        pendingHintLabel.setForeground(UiTheme.WARNING);
        bar.add(pendingHintLabel);
        return bar;
    }

    private JScrollPane buildTableArea() {
        JScrollPane scrollPane = new JScrollPane(table);
        scrollPane.setBorder(UiTheme.tableTitle("挂号单列表（今天及未来出诊的「已挂号」单可退；已收费单同事务同步退费）"));
        return scrollPane;
    }

    private JPanel buildBottomArea() {
        JPanel bottom = new JPanel(new BorderLayout(0, 4));
        bottom.setOpaque(false);
        bottom.add(paginationBar, BorderLayout.NORTH);

        JPanel bar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        bar.add(detailButton);
        bar.add(refundButton);
        bottom.add(bar, BorderLayout.SOUTH);
        return bottom;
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

    private void bindEvents() {
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                updateButtons();
            }
        });
        keywordField.addActionListener(e -> {
            paginationBar.resetToFirstPage();
            loadPage(1, paginationBar.getPageSize());
        });
        statusCombo.addActionListener(e -> {
            if (switchingMode) return;
            updateDateSpinnersEnabled();
            paginationBar.resetToFirstPage();
            loadPage(1, paginationBar.getPageSize());
        });
        detailButton.addActionListener(e -> {
            Registration r = selectedRegistration();
            if (r != null) {
                RegistrationDetailDialog.show(this, r.getRegId());
            }
        });
        refundButton.addActionListener(e -> doRefund());
    }

    private void updateDateSpinnersEnabled() {
        boolean stoppedMode = STOPPED_PENDING.equals(statusCombo.getSelectedItem());
        fromSpinner.setEnabled(!stoppedMode);
        toSpinner.setEnabled(!stoppedMode);
    }

    private void loadPage(int page, int pageSize) {
        String status = (String) statusCombo.getSelectedItem();
        boolean stoppedMode = STOPPED_PENDING.equals(status);
        LocalDate from = stoppedMode ? null : fromSpinner.getLocalDate();
        LocalDate to = stoppedMode ? null : toSpinner.getLocalDate();
        if (!stoppedMode && from.isAfter(to)) {
            UiUtil.warn(this, "起始日期不能晚于结束日期");
            return;
        }
        String keyword = keywordField.getText();
        String statusFilter = (stoppedMode || ALL.equals(status)) ? null : status;

        record LoadBundle(PageResult<Registration> pageData, int stoppedPendingTotal) {}
        loader.load(this,
                () -> {
                    paginationBar.setLoading(true, stoppedMode ? "正在查询停诊待退号单…" : "正在查询挂号单…");
                    TableUtil.setEmptyText(table, "正在加载中…");
                },
                () -> new LoadBundle(
                        registrationService.searchPage(keyword, null, from, to, null, statusFilter, null,
                                stoppedMode, page, pageSize),
                        registrationService.countStoppedPending()),
                bundle -> {
                    renderPage(bundle.pageData());
                    int pending = bundle.stoppedPendingTotal();
                    pendingHintLabel.setText(pending > 0 ? "当前停诊待处理：" + pending + " 单" : "无停诊待处理单");
                    pendingHintLabel.setForeground(pending > 0 ? UiTheme.DANGER : UiTheme.TEXT_MUTED);
                },
                err -> {
                    TableUtil.setEmptyText(table, "加载失败，请点击查询重试");
                    paginationBar.setError("加载失败：" + AsyncRunner.resolveMessage(err));
                    UiUtil.showThrowable(this, err);
                });
    }

    private void renderPage(PageResult<Registration> result) {
        rows.clear();
        List<Object[]> data = new ArrayList<>();
        for (Registration r : result.items()) {
            rows.add(r);
            data.add(new Object[]{
                    r.getRegId(),
                    value(r.getPatientName()),
                    value(r.getDeptName()),
                    value(r.getDoctorName()),
                    format(r.getWorkDate()),
                    value(r.getPeriod()),
                    r.getSlotSeqNo() == null ? "—" : r.getSlotSeqNo(),
                    r.getRegFee() == null ? null : r.getRegFee().setScale(2, RoundingMode.HALF_UP),
                    value(r.getScheduleStatus()),
                    value(r.getStatus()),
                    r.getChargeStatus() == null ? "未收费" : r.getChargeStatus(),
                    format(r.getRegTime())
            });
        }
        TableUtil.setEmptyText(table, "当前条件下无挂号单");
        TableUtil.fillRows(table, data);
        paginationBar.update(result);
        updateButtons();
    }

    private void doRefund() {
        if (refunding) {
            return;
        }
        Registration r = selectedRegistration();
        if (r == null) {
            return;
        }
        if (!STATUS_REGISTERED.equals(r.getStatus())) {
            UiUtil.warn(this, "只有「已挂号」状态的单据可以退号");
            return;
        }
        if (r.getWorkDate() != null && r.getWorkDate().isBefore(LocalDate.now())) {
            UiUtil.warn(this, "该号就诊日期已过期，不能办理退号");
            return;
        }
        int operatorId = currentUserId();
        if (operatorId <= 0) {
            UiUtil.error(this, "登录状态已失效，请重新登录");
            return;
        }

        boolean isStopped = "停诊".equals(r.getScheduleStatus());
        boolean isCharged = "已收费".equals(r.getChargeStatus());
        String message = "确认办理退号？\n"
                + "挂号单号：#" + r.getRegId() + "（" + value(r.getDeptName()) + " · " + value(r.getDoctorName()) + "）\n"
                + "患者：" + value(r.getPatientName()) + "\n"
                + "就诊：" + format(r.getWorkDate()) + " " + value(r.getPeriod())
                + (r.getSlotSeqNo() == null ? "" : " 第 " + r.getSlotSeqNo() + " 号") + "\n"
                + "号源处理：" + (isStopped ? "停诊排班，退号后号源保持「停用」" : "正常排班，退号后号源恢复「可挂」") + "\n"
                + "费用处理：" + (isCharged ? "已收费 " + money(r.getChargedAmount()) + " 元，将同步登记「已退费」" : "未收费，无需退费");
        if (!UiUtil.confirm(this, message)) {
            return;
        }

        String defaultReason = isStopped ? "医生停诊退号" : "";
        String reason = (String) JOptionPane.showInputDialog(this, "请输入退号原因（必填）：",
                "填写退号原因", JOptionPane.PLAIN_MESSAGE, null, null, defaultReason);
        if (reason == null) {
            return;
        }
        String reasonText = reason.trim();
        if (reasonText.isEmpty()) {
            UiUtil.warn(this, "退号原因不能为空");
            return;
        }

        refunding = true;
        refundButton.setText("办理中…");
        AsyncRunner.run(this, null, null,
                () -> registrationService.refundWithResult(r.getRegId(), operatorId, reasonText),
                res -> {
                    String tip = "退号成功（挂号单 #" + res.regId() + "）！\n"
                            + "号源状态：" + (res.scheduleStopped() ? "排班已停诊，号源保持停用" : "号源已恢复为可挂") + "\n"
                            + "退款状态：" + (res.chargeRefunded()
                            ? "已同步登记退费 " + money(res.refundedAmount()) + " 元"
                            : "原单未收费，无需退费");
                    UiUtil.info(this, tip);
                    loadPage(paginationBar.getCurrentPage(), paginationBar.getPageSize());
                },
                () -> {
                    refunding = false;
                    refundButton.setText("退号");
                    updateButtons();
                },
                refundButton, detailButton);
    }

    private void updateButtons() {
        Registration r = selectedRegistration();
        detailButton.setEnabled(r != null);
        refundButton.setEnabled(!refunding && r != null
                && STATUS_REGISTERED.equals(r.getStatus())
                && r.getWorkDate() != null && !r.getWorkDate().isBefore(LocalDate.now()));
    }

    private Registration selectedRegistration() {
        int index = TableUtil.getSelectedRowModelIndex(table);
        if (index < 0 || index >= rows.size()) {
            return null;
        }
        return rows.get(index);
    }

    private static int currentUserId() {
        SysUser user = Session.getCurrentUser();
        return user == null ? -1 : user.getUserId();
    }

    private static String format(LocalDate date) {
        return date == null ? "" : date.format(DATE_FORMAT);
    }

    private static String format(LocalDateTime time) {
        return time == null ? "" : time.format(TIME_FORMAT);
    }

    private static String money(BigDecimal amount) {
        return amount == null ? "0.00" : amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String value(String text) {
        return text == null ? "" : text;
    }
}

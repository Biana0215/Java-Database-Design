package hospital.ui.module;

import hospital.entity.PageResult;
import hospital.entity.Registration;
import hospital.entity.SysUser;
import hospital.service.ChargeService;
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
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 收费登记面板：支持关键词（单号/患者/电话/医生）、挂号日期范围、挂号状态与收费状态筛选、双库真分页及异步防重复收款。
 */
public class ChargePanel extends JPanel {

    private static final String[] COLUMNS = {"挂号单号", "患者", "科室", "医生", "就诊日期", "时段", "序号",
            "挂号费（元）", "排班状态", "挂号状态", "收费状态"};
    private static final String[] REG_STATUS_OPTIONS = {"全部状态", "已挂号", "已就诊", "已退号"};
    private static final String[] CHARGE_STATUS_OPTIONS = {"未收费", "全部收费", "已收费", "已退费"};
    private static final String[] PAY_METHODS = {"微信", "支付宝", "现金", "银行卡"};
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final String NOT_CHARGED = "未收费";

    private final RegistrationService registrationService = new RegistrationService();
    private final ChargeService chargeService = new ChargeService();
    private final AsyncRunner.SerialLoader loader = new AsyncRunner.SerialLoader();

    private final JTextField keywordField = new JTextField(14);
    private final DateSpinner fromSpinner = new DateSpinner(LocalDate.now());
    private final DateSpinner toSpinner = new DateSpinner(LocalDate.now());
    private final JComboBox<String> statusCombo = new JComboBox<>(REG_STATUS_OPTIONS);
    private final JComboBox<String> chargeCombo = new JComboBox<>(CHARGE_STATUS_OPTIONS);
    private final JTable table = TableUtil.createReadOnlyTable(COLUMNS);
    private final JButton detailButton = new JButton("单据明细");
    private final JButton chargeButton = new JButton("收费");
    private final PaginationBar paginationBar;

    private final List<Registration> rows = new ArrayList<>();
    private boolean charging;

    public ChargePanel() {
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

    private JPanel buildQueryBar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        keywordField.putClientProperty("JTextField.placeholderText", "单号 / 患者 / 电话 / 医生");
        statusCombo.setPreferredSize(new Dimension(102, 32));
        chargeCombo.setPreferredSize(new Dimension(102, 32));
        bar.add(new JLabel("检索："));
        bar.add(keywordField);
        bar.add(new JLabel("挂号日期："));
        bar.add(fromSpinner);
        bar.add(new JLabel("至"));
        bar.add(toSpinner);
        bar.add(new JLabel("挂号状态："));
        bar.add(statusCombo);
        bar.add(new JLabel("收费状态："));
        bar.add(chargeCombo);

        JButton queryButton = new JButton("查询");
        queryButton.addActionListener(e -> {
            paginationBar.resetToFirstPage();
            loadPage(1, paginationBar.getPageSize());
        });
        JButton resetButton = new JButton("重置筛选");
        resetButton.addActionListener(e -> {
            keywordField.setText("");
            fromSpinner.setLocalDate(LocalDate.now());
            toSpinner.setLocalDate(LocalDate.now());
            statusCombo.setSelectedIndex(0);
            chargeCombo.setSelectedIndex(0);
            paginationBar.resetToFirstPage();
            loadPage(1, paginationBar.getPageSize());
        });
        bar.add(queryButton);
        bar.add(resetButton);
        return bar;
    }

    private JScrollPane buildTableArea() {
        JScrollPane scrollPane = new JScrollPane(table);
        scrollPane.setBorder(UiTheme.tableTitle("挂号单与收费状态（正常排班的已挂号/已就诊未收费单可收款）"));
        return scrollPane;
    }

    private JPanel buildBottomArea() {
        JPanel bottom = new JPanel(new BorderLayout(0, 4));
        bottom.setOpaque(false);
        bottom.add(paginationBar, BorderLayout.NORTH);

        JPanel bar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        bar.add(detailButton);
        bar.add(chargeButton);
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
            paginationBar.resetToFirstPage();
            loadPage(1, paginationBar.getPageSize());
        });
        chargeCombo.addActionListener(e -> {
            paginationBar.resetToFirstPage();
            loadPage(1, paginationBar.getPageSize());
        });
        detailButton.addActionListener(e -> {
            Registration r = selectedRegistration();
            if (r != null) {
                RegistrationDetailDialog.show(this, r.getRegId());
            }
        });
        chargeButton.addActionListener(e -> doCharge());
    }

    private void loadPage(int page, int pageSize) {
        LocalDate from = fromSpinner.getLocalDate();
        LocalDate to = toSpinner.getLocalDate();
        if (from.isAfter(to)) {
            UiUtil.warn(this, "起始日期不能晚于结束日期");
            return;
        }
        String keyword = keywordField.getText();
        String regStatus = statusCombo.getSelectedIndex() == 0 ? null : (String) statusCombo.getSelectedItem();
        String chargeFilter = "全部收费".equals(chargeCombo.getSelectedItem())
                ? null : (String) chargeCombo.getSelectedItem();

        loader.load(this,
                () -> {
                    paginationBar.setLoading(true, "正在查询待收费与收费记录…");
                    TableUtil.setEmptyText(table, "正在加载中…");
                },
                () -> registrationService.searchPage(keyword, null, from, to, null, regStatus, chargeFilter, false, page, pageSize),
                this::renderPage,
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
            String chargeStatus = r.getChargeStatus() == null ? NOT_CHARGED : r.getChargeStatus();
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
                    chargeStatus
            });
        }
        TableUtil.setEmptyText(table, "当前条件下无匹配单据");
        TableUtil.fillRows(table, data);
        paginationBar.update(result);
        updateButtons();
    }

    private void doCharge() {
        if (charging) {
            return;
        }
        Registration r = selectedRegistration();
        if (r == null) {
            return;
        }
        if (r.getChargeStatus() != null) {
            UiUtil.warn(this, "该挂号单收费状态为“" + r.getChargeStatus() + "”，不能重复收费");
            return;
        }
        if ("停诊".equals(r.getScheduleStatus())) {
            UiUtil.warn(this, "该排班已停诊，禁止收费，请前往「退号 → 停诊待处理」办理退号");
            return;
        }
        if (!"已挂号".equals(r.getStatus()) && !"已就诊".equals(r.getStatus())) {
            UiUtil.warn(this, "该挂号单状态为“" + value(r.getStatus()) + "”，不能收费");
            return;
        }
        int operatorId = currentUserId();
        if (operatorId <= 0) {
            UiUtil.error(this, "登录状态已失效，请重新登录");
            return;
        }

        JComboBox<String> methodCombo = new JComboBox<>(PAY_METHODS);
        String tip = "挂号单号：#" + r.getRegId() + "\n"
                + "患者：" + value(r.getPatientName()) + "  科室/医生：" + value(r.getDeptName()) + " · " + value(r.getDoctorName()) + "\n"
                + "应收金额：" + money(r.getRegFee()) + " 元\n"
                + "请选择支付方式：";
        int result = JOptionPane.showConfirmDialog(this, new Object[]{tip, methodCombo}, "收费确认",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (result != JOptionPane.OK_OPTION) {
            return;
        }
        String payMethod = (String) methodCombo.getSelectedItem();

        charging = true;
        chargeButton.setText("收款中…");
        AsyncRunner.run(this, null, null,
                () -> chargeService.charge(r.getRegId(), payMethod, operatorId),
                chargeId -> {
                    UiUtil.info(this, "收费成功！\n收费单号：#" + chargeId
                            + "\n支付方式：" + payMethod + "  实收金额：" + money(r.getRegFee()) + " 元");
                    loadPage(paginationBar.getCurrentPage(), paginationBar.getPageSize());
                },
                () -> {
                    charging = false;
                    chargeButton.setText("收费");
                    updateButtons();
                },
                chargeButton, detailButton);
    }

    private void updateButtons() {
        Registration r = selectedRegistration();
        detailButton.setEnabled(r != null);
        boolean canCharge = !charging && r != null
                && r.getChargeStatus() == null
                && !"停诊".equals(r.getScheduleStatus())
                && ("已挂号".equals(r.getStatus()) || "已就诊".equals(r.getStatus()));
        chargeButton.setEnabled(canCharge);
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

    private static String money(BigDecimal amount) {
        return amount == null ? "0.00" : amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String value(String text) {
        return text == null ? "" : text;
    }
}

package hospital.ui.module;

import hospital.entity.Registration;
import hospital.entity.SysUser;
import hospital.service.RegistrationService;
import hospital.ui.Session;
import hospital.ui.common.AsyncRunner;
import hospital.ui.common.DateSpinner;
import hospital.ui.common.RegistrationDetailDialog;
import hospital.ui.common.TableUtil;
import hospital.ui.common.UiTheme;
import hospital.ui.common.UiUtil;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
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
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 医生工作台（今日挂号）：
 * 异步加载本人出诊队列，展示序号、患者性别/电话、收费状态、挂号状态，支持姓名检索、筛选与一键确认就诊。
 */
public class DoctorWorkPanel extends JPanel {

    private static final String[] COLUMNS = {"挂号单号", "序号", "时段", "患者", "性别", "联系电话",
            "挂号费（元）", "收费状态", "挂号状态", "挂号时间"};
    private static final String[] STATUS_OPTIONS = {"全部待/已诊", "已挂号", "已就诊"};
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String STATUS_REGISTERED = "已挂号";
    private static final String STATUS_VISITED = "已就诊";

    private final RegistrationService registrationService = new RegistrationService();
    private final AsyncRunner.SerialLoader loader = new AsyncRunner.SerialLoader();

    private final DateSpinner dateSpinner = new DateSpinner(LocalDate.now());
    private final JTextField keywordField = new JTextField(12);
    private final JComboBox<String> statusCombo = new JComboBox<>(STATUS_OPTIONS);
    private final JButton refreshButton = new JButton("刷新");
    private final JButton detailButton = new JButton("单据明细");
    private final JButton visitButton = new JButton("确认就诊");
    private final JLabel statLabel = new JLabel(" ");
    private final JTable table = TableUtil.createReadOnlyTable(COLUMNS);

    private final List<Registration> rows = new ArrayList<>();
    private final Integer doctorId;
    private final int operatorId;
    private final boolean isDoctorRole;
    private boolean confirming;

    public DoctorWorkPanel() {
        SysUser user = Session.getCurrentUser();
        this.operatorId = user == null ? 0 : user.getUserId();
        this.doctorId = user == null ? null : user.getDoctorId();
        this.isDoctorRole = user != null && "医生".equals(user.getRole()) && doctorId != null;

        setLayout(new BorderLayout(0, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        add(buildQueryBar(), BorderLayout.NORTH);
        add(buildTableArea(), BorderLayout.CENTER);
        add(buildButtonBar(), BorderLayout.SOUTH);

        installCenterRenderer();
        bindEvents();
        reloadAsync();
    }

    private JPanel buildQueryBar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        keywordField.putClientProperty("JTextField.placeholderText", "患者姓名 / 电话");
        statusCombo.setPreferredSize(new Dimension(134, 32));
        bar.add(new JLabel("出诊日期："));
        bar.add(dateSpinner);
        JButton todayBtn = new JButton("今日");
        todayBtn.addActionListener(e -> {
            dateSpinner.setLocalDate(LocalDate.now());
            reloadAsync();
        });
        bar.add(todayBtn);
        bar.add(new JLabel("患者："));
        bar.add(keywordField);
        bar.add(statusCombo);
        bar.add(refreshButton);
        statLabel.setForeground(UiTheme.PRIMARY_DARK);
        bar.add(statLabel);
        return bar;
    }

    private JScrollPane buildTableArea() {
        int[] widths = {78, 52, 58, 112, 52, 126, 92, 92, 92, 146};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        JScrollPane scrollPane = new JScrollPane(table);
        scrollPane.setBorder(UiTheme.tableTitle("我的门诊患者队列（按上午/下午与号源序号排列，已自动排除已退号与停诊待退单）"));
        return scrollPane;
    }

    private JPanel buildButtonBar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        bar.add(detailButton);
        bar.add(visitButton);
        return bar;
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
        refreshButton.addActionListener(e -> reloadAsync());
        dateSpinner.addChangeListener(e -> reloadAsync());
        keywordField.addActionListener(e -> reloadAsync());
        statusCombo.addActionListener(e -> reloadAsync());
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                updateButtons();
            }
        });
        detailButton.addActionListener(e -> {
            Registration r = selectedRegistration();
            if (r != null) {
                RegistrationDetailDialog.show(this, r.getRegId());
            }
        });
        visitButton.addActionListener(e -> doMarkVisited());
    }

    private void reloadAsync() {
        if (!isDoctorRole) {
            rows.clear();
            TableUtil.clearRows(table);
            TableUtil.setEmptyText(table, "当前账号未绑定医生身份（请使用 doctor1 等医生账号登录操作）");
            statLabel.setText("当前为管理预览：医生业务需由关联医生的账号登录处理");
            statLabel.setForeground(UiTheme.WARNING);
            updateButtons();
            return;
        }
        LocalDate date = dateSpinner.getLocalDate();
        String kw = keywordField.getText();
        String sf = statusCombo.getSelectedIndex() == 0 ? null : (String) statusCombo.getSelectedItem();

        loader.load(this,
                () -> {
                    statLabel.setText("正在加载 " + date + " 门诊队列…");
                    TableUtil.setEmptyText(table, "正在加载中…");
                },
                () -> registrationService.findOwnByDate(operatorId, date, kw, sf),
                list -> {
                    rows.clear();
                    List<Object[]> data = new ArrayList<>();
                    int visited = 0;
                    int waiting = 0;
                    for (Registration r : list) {
                        if (STATUS_VISITED.equals(r.getStatus())) visited++;
                        else if (STATUS_REGISTERED.equals(r.getStatus())) waiting++;
                        rows.add(r);
                        data.add(new Object[]{
                                r.getRegId(),
                                r.getSlotSeqNo() == null ? "—" : r.getSlotSeqNo(),
                                value(r.getPeriod()),
                                value(r.getPatientName()),
                                value(r.getPatientGender()),
                                value(r.getPatientPhone()),
                                r.getRegFee() == null ? null : r.getRegFee().setScale(2, RoundingMode.HALF_UP),
                                r.getChargeStatus() == null ? "未收费" : r.getChargeStatus(),
                                value(r.getStatus()),
                                format(r.getRegTime())
                        });
                    }
                    TableUtil.setEmptyText(table, date + " 暂无符合条件的门诊挂号单");
                    TableUtil.fillRows(table, data);
                    statLabel.setText(date + " 门诊共 " + list.size() + " 人（待诊 " + waiting + " · 已就诊 " + visited + "）");
                    statLabel.setForeground(UiTheme.PRIMARY_DARK);
                    updateButtons();
                },
                err -> {
                    TableUtil.setEmptyText(table, "加载失败，请点击刷新重试");
                    statLabel.setText("加载失败：" + AsyncRunner.resolveMessage(err));
                    statLabel.setForeground(UiTheme.DANGER);
                    UiUtil.showThrowable(this, err);
                });
    }

    private void doMarkVisited() {
        if (confirming) return;
        Registration r = selectedRegistration();
        if (r == null) return;
        if (!STATUS_REGISTERED.equals(r.getStatus())) {
            UiUtil.warn(this, "只有「已挂号」单据可以确认就诊");
            return;
        }
        String chargeHint = r.getChargeStatus() == null ? "\n（提示：该单目前尚未收费，确认就诊后仍可在收费窗口补收）" : "";
        String msg = "确认将患者“" + value(r.getPatientName()) + "”标记为已就诊？\n"
                + "挂号单号：#" + r.getRegId() + "  时段：" + value(r.getPeriod())
                + (r.getSlotSeqNo() == null ? "" : " · 第 " + r.getSlotSeqNo() + " 号")
                + chargeHint;
        if (!UiUtil.confirm(this, msg)) {
            return;
        }

        confirming = true;
        visitButton.setText("提交中…");
        AsyncRunner.run(this, statLabel, "正在提交就诊确认…", () -> {
            registrationService.markVisited(r.getRegId(), operatorId);
            return r.getRegId();
        }, regId -> {
            UiUtil.info(this, "挂号单 #" + regId + " 已确认就诊");
            reloadAsync();
        }, () -> {
            confirming = false;
            visitButton.setText("确认就诊");
            updateButtons();
        }, visitButton, detailButton, refreshButton);
    }

    private void updateButtons() {
        Registration r = selectedRegistration();
        detailButton.setEnabled(r != null);
        boolean canConfirm = !confirming && isDoctorRole && r != null
                && STATUS_REGISTERED.equals(r.getStatus())
                && (r.getWorkDate() == null || !r.getWorkDate().isAfter(LocalDate.now()));
        visitButton.setEnabled(canConfirm);
    }

    private Registration selectedRegistration() {
        int index = TableUtil.getSelectedRowModelIndex(table);
        if (index < 0 || index >= rows.size()) {
            return null;
        }
        return rows.get(index);
    }

    private static String format(LocalDateTime time) {
        return time == null ? "" : time.format(TIME_FORMAT);
    }

    private static String value(String text) {
        return text == null ? "" : text;
    }
}

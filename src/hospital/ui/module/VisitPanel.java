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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 就诊确认面板：异步加载本人排班单据，支持搜索、默认筛查待诊患者、防重复确认与历史日期补标。
 */
public class VisitPanel extends JPanel {

    private static final String[] COLUMNS = {"挂号单号", "序号", "时段", "患者", "性别", "电话", "收费状态", "挂号状态", "挂号时间"};
    private static final String[] STATUS_OPTIONS = {"已挂号", "全部待/已诊", "已就诊"};
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String STATUS_REGISTERED = "已挂号";

    private final RegistrationService registrationService = new RegistrationService();
    private final AsyncRunner.SerialLoader loader = new AsyncRunner.SerialLoader();

    private final DateSpinner dateSpinner = new DateSpinner(LocalDate.now());
    private final JTextField keywordField = new JTextField(12);
    private final JComboBox<String> statusCombo = new JComboBox<>(STATUS_OPTIONS);
    private final JButton refreshButton = new JButton("刷新");
    private final JButton detailButton = new JButton("单据明细");
    private final JButton visitButton = new JButton("标记已就诊");
    private final JLabel hintLabel = new JLabel(" ");
    private final JTable table = TableUtil.createReadOnlyTable(COLUMNS);

    private final List<Registration> rows = new ArrayList<>();
    private final Integer doctorId;
    private final int operatorId;
    private final boolean isDoctorRole;
    private boolean confirming;

    public VisitPanel() {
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
        statusCombo.setPreferredSize(new Dimension(118, 32));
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
        hintLabel.setForeground(UiTheme.PRIMARY_DARK);
        bar.add(hintLabel);
        return bar;
    }

    private JScrollPane buildTableArea() {
        JScrollPane scrollPane = new JScrollPane(table);
        scrollPane.setBorder(UiTheme.tableTitle("就诊确认列表（仅本人正常排班、今天及以前的「已挂号」单可确认，已就诊不可退号）"));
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
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                updateButtons();
            }
        });
        refreshButton.addActionListener(e -> reloadAsync());
        dateSpinner.addChangeListener(e -> reloadAsync());
        keywordField.addActionListener(e -> reloadAsync());
        statusCombo.addActionListener(e -> reloadAsync());
        detailButton.addActionListener(e -> {
            Registration r = selectedRegistration();
            if (r != null) {
                RegistrationDetailDialog.show(this, r.getRegId());
            }
        });
        visitButton.addActionListener(e -> markVisited());
    }

    private void reloadAsync() {
        if (!isDoctorRole) {
            rows.clear();
            TableUtil.clearRows(table);
            TableUtil.setEmptyText(table, "当前账号未绑定医生身份，不能代医生确认就诊（请切换到 doctor1 等医生账号）");
            hintLabel.setText("管理员不能代医生确认就诊");
            hintLabel.setForeground(UiTheme.WARNING);
            updateButtons();
            return;
        }
        LocalDate date = dateSpinner.getLocalDate();
        String kw = keywordField.getText();
        String sel = (String) statusCombo.getSelectedItem();
        String sf = "全部待/已诊".equals(sel) ? null : sel;

        loader.load(this,
                () -> {
                    hintLabel.setText("正在加载待确认单据…");
                    TableUtil.setEmptyText(table, "正在加载中…");
                },
                () -> registrationService.findOwnByDate(operatorId, date, kw, sf),
                list -> {
                    rows.clear();
                    List<Object[]> data = new ArrayList<>();
                    int registered = 0;
                    for (Registration r : list) {
                        if (STATUS_REGISTERED.equals(r.getStatus())) registered++;
                        rows.add(r);
                        data.add(new Object[]{
                                r.getRegId(),
                                r.getSlotSeqNo() == null ? "—" : r.getSlotSeqNo(),
                                value(r.getPeriod()),
                                value(r.getPatientName()),
                                value(r.getPatientGender()),
                                value(r.getPatientPhone()),
                                r.getChargeStatus() == null ? "未收费" : r.getChargeStatus(),
                                value(r.getStatus()),
                                format(r.getRegTime())
                        });
                    }
                    TableUtil.setEmptyText(table, date + " 暂无符合条件的单据");
                    TableUtil.fillRows(table, data);
                    hintLabel.setText("共 " + list.size() + " 条，待确认就诊 " + registered + " 人");
                    hintLabel.setForeground(UiTheme.PRIMARY_DARK);
                    updateButtons();
                },
                err -> {
                    TableUtil.setEmptyText(table, "加载失败，请点击刷新重试");
                    hintLabel.setText("加载失败：" + AsyncRunner.resolveMessage(err));
                    hintLabel.setForeground(UiTheme.DANGER);
                    UiUtil.showThrowable(this, err);
                });
    }

    private void markVisited() {
        if (confirming) return;
        Registration r = selectedRegistration();
        if (r == null) return;
        if (!STATUS_REGISTERED.equals(r.getStatus())) {
            UiUtil.warn(this, "只有「已挂号」的单据可以确认就诊");
            return;
        }
        if (r.getWorkDate() != null && r.getWorkDate().isAfter(LocalDate.now())) {
            UiUtil.warn(this, "未来日期的排班尚未到就诊时间，不能提前标记就诊");
            return;
        }
        String message = "确认将患者“" + value(r.getPatientName()) + "”标记为已就诊？\n"
                + "挂号单号：#" + r.getRegId() + "\n"
                + "出诊：" + r.getWorkDate() + " " + value(r.getPeriod())
                + (r.getSlotSeqNo() == null ? "" : " · 第 " + r.getSlotSeqNo() + " 号")
                + "\n确认后该挂号单不可再办理退号。";
        if (!UiUtil.confirm(this, message)) {
            return;
        }

        confirming = true;
        visitButton.setText("提交中…");
        AsyncRunner.run(this, hintLabel, "正在确认就诊…", () -> {
            registrationService.markVisited(r.getRegId(), operatorId);
            return r.getRegId();
        }, regId -> {
            UiUtil.info(this, "挂号单 #" + regId + " 已标记为已就诊");
            reloadAsync();
        }, () -> {
            confirming = false;
            visitButton.setText("标记已就诊");
            updateButtons();
        }, visitButton, detailButton, refreshButton);
    }

    private void updateButtons() {
        Registration r = selectedRegistration();
        detailButton.setEnabled(r != null);
        visitButton.setEnabled(!confirming && isDoctorRole && r != null
                && STATUS_REGISTERED.equals(r.getStatus())
                && (r.getWorkDate() == null || !r.getWorkDate().isAfter(LocalDate.now())));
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

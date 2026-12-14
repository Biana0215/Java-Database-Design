package hospital.ui.module;

import hospital.entity.Dept;
import hospital.entity.Doctor;
import hospital.entity.Patient;
import hospital.entity.Registration;
import hospital.entity.Schedule;
import hospital.entity.Slot;
import hospital.entity.SysUser;
import hospital.service.BookingDeadline;
import hospital.service.DeptService;
import hospital.service.DoctorService;
import hospital.service.PatientService;
import hospital.service.RegistrationService;
import hospital.service.ScheduleService;
import hospital.service.SlotService;
import hospital.ui.Session;
import hospital.ui.common.DateSpinner;
import hospital.ui.common.TableUtil;
import hospital.ui.common.UiTheme;
import hospital.ui.common.UiUtil;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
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
 * 挂号面板：上半部查患者、选科室医生日期时段号源后确认挂号，下半部查询挂号单。
 */
public class RegisterPanel extends JPanel {

    private static final String[] PATIENT_COLUMNS = {"编号", "姓名", "性别", "出生日期", "证件号", "电话"};
    private static final String[] REG_COLUMNS = {"挂号单号", "患者", "医生", "就诊日期", "时段",
            "挂号费", "状态", "挂号时间"};
    private static final String[] PERIODS = {"上午", "下午"};
    private static final String[] REG_STATUS = {"全部状态", "已挂号", "已就诊", "已退号"};
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String STATUS_STOPPED = "停诊";

    private static final int COMBO_WIDTH = 112;
    private static final int COMBO_HEIGHT = 34;

    private final PatientService patientService = new PatientService();
    private final DeptService deptService = new DeptService();
    private final DoctorService doctorService = new DoctorService();
    private final ScheduleService scheduleService = new ScheduleService();
    private final SlotService slotService = new SlotService();
    private final RegistrationService registrationService = new RegistrationService();

    private final JTextField patientKeywordField = new JTextField(12);
    private final JTable patientTable = TableUtil.createReadOnlyTable(PATIENT_COLUMNS);
    private final JLabel patientLabel = new JLabel("当前患者：未选择");

    private final JComboBox<DeptItem> deptCombo = new JComboBox<>();
    private final JComboBox<DoctorItem> doctorCombo = new JComboBox<>();
    private final DateSpinner dateSpinner = new DateSpinner(LocalDate.now());
    private final JComboBox<String> periodCombo = new JComboBox<>(PERIODS);
    private final JComboBox<SlotItem> slotCombo = new JComboBox<>();
    private final JLabel remainLabel = new JLabel("剩余 —");

    private final JTextField feeField = new JTextField(8);
    private final JButton registerButton = new JButton("确认挂号");

    private final DateSpinner queryDateSpinner = new DateSpinner(LocalDate.now());
    private final JComboBox<DoctorItem> queryDoctorCombo = new JComboBox<>();
    private final JComboBox<String> queryStatusCombo = new JComboBox<>(REG_STATUS);
    private final JTable regTable = TableUtil.createReadOnlyTable(REG_COLUMNS);

    private final List<Patient> patients = new ArrayList<>();
    private final List<Registration> regRows = new ArrayList<>();

    private Patient currentPatient;
    private final JCheckBox queryCurrentPatient = new JCheckBox("仅当前患者");
    private BigDecimal currentFee;

    private boolean fillingDept;
    private boolean fillingDoctor;

    public RegisterPanel() {
        setLayout(new BorderLayout());
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JComponent top = buildTopArea();
        JComponent bottom = buildBottomArea();
        top.setMinimumSize(new Dimension(0, 238));
        bottom.setMinimumSize(new Dimension(0, 142));
        JSplitPane splitPane = new JSplitPane(JSplitPane.VERTICAL_SPLIT, top, bottom) {
            @Override public void doLayout() {
                if (getHeight() > 0 && getDividerLocation() < 0) {
                    setDividerLocation(Math.max(255, getHeight()*54/100));
                }
                super.doLayout();
            }
        };
        splitPane.setResizeWeight(0.54);
        splitPane.setDividerSize(6);
        splitPane.setContinuousLayout(true);
        splitPane.setBorder(BorderFactory.createEmptyBorder());
        add(splitPane, BorderLayout.CENTER);

        installCenterRenderer();
        bindEvents();
        loadDepts();
        loadDoctors();
        loadQueryDoctors();
        searchPatients();
        reloadSlots();
        reloadRegs();
    }

    /** 上半部：患者查询行 + 选号行 + 挂号费行 + 患者结果表。 */
    private JComponent buildTopArea() {
        JPanel panel = new JPanel(new BorderLayout(0, 4));
        panel.setBorder(BorderFactory.createEmptyBorder(0, 0, 4, 0));

        JPanel conditions = new JPanel();
        conditions.setLayout(new BoxLayout(conditions, BoxLayout.Y_AXIS));
        conditions.add(buildPatientRow());
        conditions.add(buildSlotRow());
        conditions.add(buildFeeRow());
        panel.add(conditions, BorderLayout.NORTH);

        JScrollPane patientScroll = new JScrollPane(patientTable);
        patientScroll.setBorder(UiTheme.tableTitle("患者查询结果（选中一行即确定当前患者）"));
        patientScroll.setPreferredSize(new Dimension(0, 120));
        panel.add(patientScroll, BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildPatientRow() {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 2));
        row.add(new JLabel("患者："));
        row.add(patientKeywordField);
        JButton searchButton = new JButton("查询");
        searchButton.addActionListener(e -> searchPatients());
        patientKeywordField.addActionListener(e -> searchPatients());
        row.add(searchButton);
        row.add(patientLabel);
        return row;
    }

    private JPanel buildSlotRow() {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 2));
        deptCombo.setPreferredSize(new Dimension(COMBO_WIDTH, COMBO_HEIGHT));
        doctorCombo.setPreferredSize(new Dimension(170, COMBO_HEIGHT));
        periodCombo.setPreferredSize(new Dimension(80, COMBO_HEIGHT));
        slotCombo.setPreferredSize(new Dimension(110, COMBO_HEIGHT));
        row.add(new JLabel("科室："));
        row.add(deptCombo);
        row.add(new JLabel("医生："));
        row.add(doctorCombo);
        row.add(new JLabel("日期："));
        row.add(dateSpinner);
        row.add(new JLabel("时段："));
        row.add(periodCombo);
        return row;
    }

    private JPanel buildFeeRow() {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 2));
        feeField.setEditable(false);
        feeField.setFocusable(false);
        feeField.setPreferredSize(new Dimension(90, COMBO_HEIGHT));
        row.add(new JLabel("号源："));
        row.add(slotCombo);
        row.add(new JLabel("挂号费（元）："));
        row.add(feeField);
        row.add(registerButton);
        remainLabel.setForeground(UiTheme.PRIMARY);
        row.add(remainLabel);
        return row;
    }

    /** 下半部：挂号单查询条件 + 结果表。 */
    private JComponent buildBottomArea() {
        JPanel panel = new JPanel(new BorderLayout(0, 4));
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        queryDoctorCombo.setPreferredSize(new Dimension(102, COMBO_HEIGHT));
        queryStatusCombo.setPreferredSize(new Dimension(98, COMBO_HEIGHT));
        bar.add(new JLabel("挂号日期"));
        bar.add(queryDateSpinner);
        queryDoctorCombo.setToolTipText("医生");
        bar.add(queryDoctorCombo);
        queryStatusCombo.setToolTipText("挂号状态");
        bar.add(queryStatusCombo);
        bar.add(queryCurrentPatient);
        JButton queryButton = new JButton("查询");
        queryButton.addActionListener(e -> reloadRegs());
        bar.add(queryButton);
        JButton detailButton = new JButton("单据明细");
        detailButton.addActionListener(e -> showRegistrationDetails());
        bar.add(detailButton);
        panel.add(bar, BorderLayout.NORTH);

        int[] widths = {78,80,80,125,60,72,85,180};
        for (int i=0; i<widths.length; i++) regTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        JScrollPane scrollPane = new JScrollPane(regTable);
        scrollPane.setBorder(UiTheme.tableTitle("挂号单列表"));
        panel.add(scrollPane, BorderLayout.CENTER);
        return panel;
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
        for (int i = 0; i < regTable.getColumnCount(); i++) {
            regTable.getColumnModel().getColumn(i).setCellRenderer(renderer);
        }
        for (int i = 0; i < patientTable.getColumnCount(); i++) {
            patientTable.getColumnModel().getColumn(i).setCellRenderer(renderer);
        }
    }

    private void bindEvents() {
        patientTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                applySelectedPatient();
            }
        });

        deptCombo.addActionListener(e -> {
            if (fillingDept) {
                return;
            }
            loadDoctors();
            reloadSlots();
        });
        doctorCombo.addActionListener(e -> {
            if (fillingDoctor) {
                return;
            }
            applySelectedDoctor();
            reloadSlots();
        });
        dateSpinner.addChangeListener(e -> reloadSlots());
        periodCombo.addActionListener(e -> reloadSlots());
        registerButton.addActionListener(e -> doRegister());
    }

    private void loadDepts() {
        fillingDept = true;
        try {
            deptCombo.removeAllItems();
            for (Dept dept : deptService.listEnabled()) {
                deptCombo.addItem(new DeptItem(dept.getDeptId(), dept.getDeptName()));
            }
            if (deptCombo.getItemCount() > 0) {
                deptCombo.setSelectedIndex(0);
            }
        } catch (Exception e) {
            UiUtil.showException(this, e);
        } finally {
            fillingDept = false;
        }
    }

    private void loadDoctors() {
        int deptId = selectedDeptId();
        fillingDoctor = true;
        try {
            doctorCombo.removeAllItems();
            if (deptId > 0) {
                for (Doctor doctor : doctorService.listByDept(deptId)) {
                    doctorCombo.addItem(new DoctorItem(doctor.getDoctorId(),
                            value(doctor.getDoctorName()) + "（" + value(doctor.getTitle()) + "）",
                            doctor.getRegFee()));
                }
            }
            if (doctorCombo.getItemCount() > 0) {
                doctorCombo.setSelectedIndex(0);
            }
        } catch (Exception e) {
            UiUtil.showException(this, e);
        } finally {
            fillingDoctor = false;
        }
        applySelectedDoctor();
    }

    /** 查询区医生下拉，含“全部”，取全部医生（离职的也可回查历史单据）。 */
    private void loadQueryDoctors() {
        try {
            queryDoctorCombo.removeAllItems();
            queryDoctorCombo.addItem(new DoctorItem(-1, "全部医生", null));
            for (Doctor doctor : doctorService.listAll()) {
                String label = value(doctor.getDoctorName()) + "（" + value(doctor.getTitle()) + "）";
                queryDoctorCombo.addItem(new DoctorItem(doctor.getDoctorId(), label, doctor.getRegFee()));
            }
            queryDoctorCombo.setSelectedIndex(0);
        } catch (Exception e) {
            UiUtil.showException(this, e);
        }
    }

    private void searchPatients() {
        try {
            List<Patient> list = patientService.search(patientKeywordField.getText());
            patients.clear();
            patients.addAll(list);
            List<Object[]> data = new ArrayList<>();
            for (Patient patient : list) {
                data.add(new Object[]{
                        patient.getPatientId(),
                        value(patient.getPatientName()),
                        value(patient.getGender()),
                        format(patient.getBirthDate()),
                        value(patient.getIdCard()),
                        value(patient.getPhone())
                });
            }
            TableUtil.fillRows(patientTable, data);
            if (list.isEmpty()) {
                currentPatient = null;
                patientLabel.setText("当前患者：未选择（未找到匹配患者）");
            } else {
                patientTable.setRowSelectionInterval(0, 0);
            }
        } catch (Exception e) {
            UiUtil.showException(this, e);
        }
    }

    private void applySelectedPatient() {
        int index = TableUtil.getSelectedRowModelIndex(patientTable);
        if (index < 0 || index >= patients.size()) {
            currentPatient = null;
            patientLabel.setText("当前患者：未选择");
            return;
        }
        currentPatient = patients.get(index);
        patientLabel.setText("当前患者：" + value(currentPatient.getPatientName())
                + "（" + value(currentPatient.getIdCard()) + "）");
    }

    private void applySelectedDoctor() {
        DoctorItem item = (DoctorItem) doctorCombo.getSelectedItem();
        currentFee = item == null ? null : item.regFee;
        feeField.setText(currentFee == null ? "—" : money(currentFee));
    }

    /** 按科室 + 医生 + 日期 + 时段定位排班，再取该排班的可挂号源。 */
    private void reloadSlots() {
        registerButton.setEnabled(false);
        slotCombo.removeAllItems();
        remainLabel.setText("剩余 —");
        int deptId = selectedDeptId();
        int doctorId = selectedDoctorId();
        if (deptId <= 0 || doctorId <= 0) {
            return;
        }
        LocalDate date = dateSpinner.getLocalDate();
        String period = (String) periodCombo.getSelectedItem();
        try {
            Schedule target = null;
            for (Schedule schedule : scheduleService.listByDeptAndDate(deptId, date)) {
                if (schedule.getDoctorId() == doctorId && period.equals(schedule.getPeriod())) {
                    target = schedule;
                    break;
                }
            }
            if (target == null) {
                remainLabel.setText("该医生当日该时段无排班");
                return;
            }
            if (STATUS_STOPPED.equals(target.getStatus())) {
                remainLabel.setText("该排班已停诊");
                return;
            }
            if (!BookingDeadline.isOpen(date, period, LocalDateTime.now())) {
                remainLabel.setText("已截止挂号（" + BookingDeadline.cutoffFor(period) + "）");
                return;
            }
            List<Slot> slots = slotService.listAvailable(target.getScheduleId());
            for (Slot slot : slots) {
                slotCombo.addItem(new SlotItem(slot.getSlotId(), "序号 " + slot.getSeqNo()));
            }
            if (slots.isEmpty()) {
                slotCombo.setSelectedIndex(-1);
            }
            registerButton.setEnabled(!slots.isEmpty());
            remainLabel.setText("剩余 " + slots.size() + " 个");
        } catch (Exception e) {
            UiUtil.showException(this, e);
        }
    }

    private void doRegister() {
        if (currentPatient == null) {
            UiUtil.warn(this, "请先查询并选中患者");
            return;
        }
        SlotItem slot = (SlotItem) slotCombo.getSelectedItem();
        if (slot == null) {
            UiUtil.warn(this, "请选择号源");
            return;
        }
        DoctorItem doctor = (DoctorItem) doctorCombo.getSelectedItem();
        int operatorId = currentUserId();
        if (operatorId <= 0) {
            UiUtil.error(this, "登录状态已失效，请重新登录");
            return;
        }

        LocalDate date = dateSpinner.getLocalDate();
        String period = (String) periodCombo.getSelectedItem();
        if (!BookingDeadline.isOpen(date, period, LocalDateTime.now())) {
            reloadSlots();
            UiUtil.warn(this, "该排班已截止挂号");
            return;
        }
        BigDecimal feeOverride = null;
        String adjustmentReason = null;
        if ("管理员".equals(Session.getRole())) {
            String amount = JOptionPane.showInputDialog(this, "本单挂号费（留空使用医生配置价）",
                    currentFee == null ? "" : money(currentFee));
            if (amount == null) {
                return;
            }
            if (!amount.isBlank()) {
                String entered = amount.trim();
                if (!entered.matches("[0-9]{1,6}(\\.[0-9]{1,2})?") || new BigDecimal(entered).signum() <= 0) {
                    UiUtil.warn(this, "请输入 0.01 至 999999.99 元之间的金额，最多两位小数");
                    return;
                }
                BigDecimal selectedFee = new BigDecimal(entered);
                if (currentFee == null || selectedFee.compareTo(currentFee) != 0) {
                    adjustmentReason = JOptionPane.showInputDialog(this, "请输入改价原因");
                    if (adjustmentReason == null) {
                        return;
                    }
                    if (adjustmentReason.isBlank()) {
                        UiUtil.warn(this, "请填写改价原因");
                        return;
                    }
                    feeOverride = selectedFee;
                }
            }
        }
        BigDecimal confirmedFee = feeOverride == null ? currentFee : feeOverride;
        String message = "确认为以下患者挂号？\n"
                + "患者：" + value(currentPatient.getPatientName())
                + "（" + value(currentPatient.getIdCard()) + "）\n"
                + "医生：" + (doctor == null ? "" : doctor.label) + "\n"
                + "就诊：" + format(dateSpinner.getLocalDate()) + " "
                + periodCombo.getSelectedItem() + " " + slot.label + "\n"
                + "挂号费：" + (confirmedFee == null ? "—" : money(confirmedFee)) + " 元";
        if (!UiUtil.confirm(this, message)) {
            return;
        }

        try {
            int regId = registrationService.register(currentPatient.getPatientId(), slot.slotId, operatorId,
                    feeOverride, adjustmentReason);
            UiUtil.info(this, "挂号成功，挂号单号 " + regId);
            slotCombo.setSelectedIndex(-1);
            reloadSlots();
            reloadRegs();
        } catch (Exception e) {
            UiUtil.error(this, e.getMessage() == null || e.getMessage().trim().isEmpty()
                    ? "挂号失败，请稍后重试" : e.getMessage());
            reloadSlots();
        }
    }

    private void showRegistrationDetails() {
        int index = TableUtil.getSelectedRowModelIndex(regTable);
        if (index < 0 || index >= regRows.size()) {
            UiUtil.warn(this, "请先选中一张挂号单");
            return;
        }
        try {
            Registration registration = registrationService.get(regRows.get(index).getRegId());
            String details = "挂号单号：" + registration.getRegId()
                    + "\n医生配置价：" + auditAmount(registration.getBaseRegFee())
                    + "\n挂号单金额：" + auditAmount(registration.getRegFee())
                    + "\n改价原因：" + (registration.getFeeAdjustReason() == null
                            ? "无记录" : registration.getFeeAdjustReason())
                    + "\n收款金额：" + (registration.getChargedAmount() == null
                            ? "未收费" : money(registration.getChargedAmount()) + " 元（" + registration.getChargeStatus() + "）");
            if ("已退号".equals(registration.getStatus())) {
                details += "\n退号办理人：" + (registration.getRefundOperatorName() == null
                            ? "历史记录未登记" : registration.getRefundOperatorName())
                        + "\n退号时间：" + format(registration.getRefundTime())
                        + "\n退号原因：" + value(registration.getRefundReason());
            }
            JTextArea content = new JTextArea(details, 10, 32);
            content.setEditable(false);
            content.setLineWrap(true);
            content.setWrapStyleWord(true);
            JOptionPane.showMessageDialog(this, new JScrollPane(content), "单据明细", JOptionPane.INFORMATION_MESSAGE);
        } catch (Exception e) {
            UiUtil.showException(this, e);
        }
    }

    private static String auditAmount(BigDecimal amount) {
        return amount == null ? "历史记录未登记" : money(amount) + " 元";
    }

    private void reloadRegs() {
        DoctorItem doctor = (DoctorItem) queryDoctorCombo.getSelectedItem();
        Integer doctorId = doctor == null || doctor.doctorId <= 0 ? null : doctor.doctorId;
        String status = (String) queryStatusCombo.getSelectedItem();
        try {
            if (queryCurrentPatient.isSelected() && currentPatient == null) {
                TableUtil.clearRows(regTable);
                regRows.clear();
                UiUtil.warn(this, "请先从上方患者查询结果选中一人");
                return;
            }
            Integer patientId = queryCurrentPatient.isSelected() ? currentPatient.getPatientId() : null;
            List<Registration> list = registrationService.search(patientId,
                    queryDateSpinner.getLocalDate(), doctorId, queryStatusCombo.getSelectedIndex() == 0 ? null : status);
            regRows.clear();
            List<Object[]> data = new ArrayList<>();
            for (Registration registration : list) {
                regRows.add(registration);
                data.add(new Object[]{
                        registration.getRegId(),
                        value(registration.getPatientName()),
                        value(registration.getDoctorName()),
                        format(registration.getWorkDate()),
                        value(registration.getPeriod()),
                        registration.getRegFee() == null ? null
                                : registration.getRegFee().setScale(2, RoundingMode.HALF_UP),
                        value(registration.getStatus()),
                        format(registration.getRegTime())
                });
            }
            TableUtil.fillRows(regTable, data);
        } catch (Exception e) {
            UiUtil.showException(this, e);
        }
    }

    private int selectedDeptId() {
        DeptItem item = (DeptItem) deptCombo.getSelectedItem();
        return item == null ? -1 : item.deptId;
    }

    private int selectedDoctorId() {
        DoctorItem item = (DoctorItem) doctorCombo.getSelectedItem();
        return item == null ? -1 : item.doctorId;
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

    /** 科室下拉项。 */
    private static final class DeptItem {
        private final int deptId;
        private final String deptName;

        private DeptItem(int deptId, String deptName) {
            this.deptId = deptId;
            this.deptName = deptName == null ? "" : deptName;
        }

        @Override
        public String toString() {
            return deptName;
        }
    }

    /** 医生下拉项，随项携带挂号费，避免每次选择再查库。 */
    private static final class DoctorItem {
        private final int doctorId;
        private final String label;
        private final BigDecimal regFee;

        private DoctorItem(int doctorId, String label, BigDecimal regFee) {
            this.doctorId = doctorId;
            this.label = label == null ? "" : label;
            this.regFee = regFee;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    /** 号源下拉项，显示“序号 N”。 */
    private static final class SlotItem {
        private final int slotId;
        private final String label;

        private SlotItem(int slotId, String label) {
            this.slotId = slotId;
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }
}

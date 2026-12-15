package hospital.ui.module;

import hospital.entity.BookableSchedule;
import hospital.entity.Dept;
import hospital.entity.Doctor;
import hospital.entity.PageResult;
import hospital.entity.Patient;
import hospital.entity.Registration;
import hospital.entity.Schedule;
import hospital.entity.Slot;
import hospital.entity.SysUser;
import hospital.service.BookingDeadline;
import hospital.service.ChargeService;
import hospital.service.DeptService;
import hospital.service.DoctorService;
import hospital.service.PatientService;
import hospital.service.RegistrationService;
import hospital.service.ScheduleService;
import hospital.service.SlotService;
import hospital.ui.Session;
import hospital.ui.common.AsyncRunner;
import hospital.ui.common.DateSpinner;
import hospital.ui.common.PaginationBar;
import hospital.ui.common.RegistrationDetailDialog;
import hospital.ui.common.TableUtil;
import hospital.ui.common.UiTheme;
import hospital.ui.common.UiUtil;
import hospital.ui.module.dialog.PatientEditDialog;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 重构版 Bento 双栏挂号工作台：
 * - 顶部模式切换：「窗口挂号办理」与「挂号单记录」，彻底告别旧版上下挤压的 SplitPane；
 * - 左侧：患者检索卡片 + 科室/医生/日期/时段 + 可视化点击选号矩阵（告别下拉框选号）；
 * - 右侧：实时挂号确认凭条卡（患者、出诊信息、大号应收金额、一键确认挂号与快捷收费）。
 */
public class RegisterPanel extends JPanel {

    private static final String[] PATIENT_COLUMNS = {"编号", "姓名", "性别", "出生日期", "证件号", "电话"};
    private static final String[] REG_COLUMNS = {"挂号单号", "患者", "科室", "医生", "就诊日期", "时段",
            "序号", "挂号费（元）", "挂号状态", "收费状态", "挂号时间"};
    private static final String[] PERIODS = {"上午", "下午"};
    private static final String[] REG_STATUS = {"全部状态", "已挂号", "已就诊", "已退号"};
    private static final String[] PAY_METHODS = {"微信", "支付宝", "现金", "银行卡"};
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String STATUS_STOPPED = "停诊";

    private final PatientService patientService = new PatientService();
    private final DeptService deptService = new DeptService();
    private final DoctorService doctorService = new DoctorService();
    private final ScheduleService scheduleService = new ScheduleService();
    private final SlotService slotService = new SlotService();
    private final RegistrationService registrationService = new RegistrationService();
    private final ChargeService chargeService = new ChargeService();

    private final AsyncRunner.SerialLoader patientLoader = new AsyncRunner.SerialLoader();
    private final AsyncRunner.SerialLoader doctorLoader = new AsyncRunner.SerialLoader();
    private final AsyncRunner.SerialLoader slotLoader = new AsyncRunner.SerialLoader();
    private final AsyncRunner.SerialLoader regLoader = new AsyncRunner.SerialLoader();

    // 视图切换
    private final CardLayout viewCards = new CardLayout();
    private final JPanel viewHolder = new JPanel(viewCards);
    private final JToggleButton bookTabBtn = new ModePill("窗口挂号办理");
    private final JToggleButton listTabBtn = new ModePill("挂号单记录");

    // 左侧：患者检索与可视化选号
    private final JTextField patientKeywordField = new JTextField(16);
    private final JTable patientTable = TableUtil.createReadOnlyTable(PATIENT_COLUMNS);

    private List<BookableSchedule> bookable = List.of();
    private final JComboBox<SessionItem> sessions = new JComboBox<>();
    private final JComboBox<DeptItem> deptCombo = new JComboBox<>();
    private final JComboBox<DoctorItem> doctorCombo = new JComboBox<>();
    private final DateSpinner dateSpinner = new DateSpinner(LocalDate.now());
    private final JComboBox<String> periodCombo = new JComboBox<>(PERIODS);
    private final JButton refreshSlotsButton = new JButton("刷新号源");
    private final JLabel remainBadge = new JLabel("正在初始化排班…");
    private final JPanel slotMatrix = new JPanel(new GridLayout(0, 6, 8, 8));

    // 右侧：实时挂号凭条卡
    private final JLabel ticketPatient = new JLabel("未选择患者");
    private final JLabel ticketPatientSub = new JLabel("请在左侧点击选择或新建患者");
    private final JLabel ticketDept = new JLabel("—");
    private final JLabel ticketDoctor = new JLabel("—");
    private final JLabel ticketTime = new JLabel("—");
    private final JLabel ticketSlot = new JLabel("未选号");
    private final JLabel ticketFee = new JLabel("¥ 0.00");
    private final JLabel submitStatus = new JLabel(" ");
    private final JButton registerButton = new JButton("确认挂号");

    // 挂号单记录页
    private final JTextField regKeywordField = new JTextField(12);
    private final DateSpinner queryFromSpinner = new DateSpinner(LocalDate.now());
    private final DateSpinner queryToSpinner = new DateSpinner(LocalDate.now());
    private final JComboBox<DoctorItem> queryDoctorCombo = new JComboBox<>();
    private final JComboBox<String> queryStatusCombo = new JComboBox<>(REG_STATUS);
    private final JCheckBox queryCurrentPatient = new JCheckBox("仅当前患者");
    private final JTable regTable = TableUtil.createReadOnlyTable(REG_COLUMNS);
    private final PaginationBar regPagination;

    private final List<Patient> patients = new ArrayList<>();
    private final List<Registration> regRows = new ArrayList<>();
    private final List<SlotChip> slotChips = new ArrayList<>();

    private Patient currentPatient;
    private SlotItem selectedSlot;
    private BigDecimal currentFee;
    private boolean fillingDept;
    private boolean fillingDoctor;
    private boolean submitting;

    private final boolean patientMode = "患者".equals(Session.getRole());
    private final int userId = currentUserId();
    private final Runnable openOwnRecords;

    public RegisterPanel() {
        this(null);
    }

    public RegisterPanel(Runnable openOwnRecords) {
        this.openOwnRecords = openOwnRecords;
        putClientProperty("hospital.bento", Boolean.TRUE);
        setLayout(new BorderLayout(0, 14));
        setOpaque(false);

        regPagination = new PaginationBar(20, (page, size) -> reloadRegs(page, size));

        add(buildModeBar(), BorderLayout.NORTH);

        viewHolder.setOpaque(false);
        viewHolder.add(buildBookingWorkspace(), "book");
        if (!patientMode) viewHolder.add(buildRecordListView(), "list");
        add(viewHolder, BorderLayout.CENTER);

        bindEvents();
        initAllAsync();
    }

    private JComponent buildModeBar() {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setOpaque(false);

        JPanel seg = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 4)) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(new Color(0xE6EEF8));
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                g.dispose();
            }
        };
        seg.setOpaque(false);
        ButtonGroup bg = new ButtonGroup();
        bg.add(bookTabBtn);
        bg.add(listTabBtn);
        bookTabBtn.setSelected(true);
        seg.add(bookTabBtn);
        seg.add(listTabBtn);
        if (patientMode) {
            JLabel hint = new JLabel("仅限本人预约，挂号后可在「我的挂号」中缴费或退号");
            hint.setForeground(UiTheme.TEXT_MUTED);
            bar.add(hint, BorderLayout.WEST);
            ticketPatient.setText("正在读取就诊人…");
            ticketPatientSub.setText(" ");
        } else {
            bar.add(seg, BorderLayout.WEST);
        }

        remainBadge.setFont(UiTheme.titleFont(12, true));
        remainBadge.setForeground(UiTheme.PRIMARY);
        bar.add(remainBadge, BorderLayout.EAST);
        return bar;
    }

    private JComponent buildBookingWorkspace() {
        JPanel split = new JPanel(new GridBagLayout());
        split.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.fill = GridBagConstraints.BOTH;
        c.gridy = 0;
        c.weighty = 1.0;

        // 左栏：66%（上：选患者，下：可视化选号矩阵）
        JPanel leftCol = new JPanel(new GridBagLayout());
        leftCol.setOpaque(false);
        GridBagConstraints lc = new GridBagConstraints();
        lc.gridx = 0;
        lc.weightx = 1.0;
        lc.fill = GridBagConstraints.BOTH;

        lc.gridy = 0;
        lc.weighty = 0.44;
        lc.insets = new Insets(0, 0, 14, 0);
        if (!patientMode) leftCol.add(buildPatientCard(), lc);

        lc.gridy = 1;
        lc.weighty = 0.56;
        lc.insets = new Insets(0, 0, 0, 0);
        leftCol.add(buildSlotCard(), lc);

        c.gridx = 0;
        c.weightx = 0.66;
        c.insets = new Insets(0, 0, 0, 14);
        split.add(leftCol, c);

        // 右栏：34%（实时挂号凭条卡）
        c.gridx = 1;
        c.weightx = 0.34;
        c.insets = new Insets(0, 0, 0, 0);
        split.add(buildTicketCard(), c);
        return split;
    }

    private JComponent buildPatientCard() {
        JPanel card = UiTheme.card(16, 18);
        card.setLayout(new BorderLayout(0, 10));

        JPanel head = new JPanel(new BorderLayout(8, 0));
        head.setOpaque(false);
        JLabel title = new JLabel("1. 选择就诊患者");
        title.setFont(UiTheme.titleFont(15, true));
        title.setForeground(UiTheme.TEXT_PRIMARY);
        head.add(title, BorderLayout.WEST);

        JPanel searchRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        searchRow.setOpaque(false);
        patientKeywordField.putClientProperty("JTextField.placeholderText", "搜索姓名 / 证件号 / 电话");
        patientKeywordField.setPreferredSize(new Dimension(210, 34));
        JButton searchBtn = new JButton("查询");
        searchBtn.addActionListener(e -> searchPatientsAsync(null));
        patientKeywordField.addActionListener(e -> searchPatientsAsync(null));
        JButton addBtn = new JButton("新建患者");
        addBtn.addActionListener(e -> openQuickNewPatient());
        searchRow.add(patientKeywordField);
        searchRow.add(searchBtn);
        searchRow.add(addBtn);
        head.add(searchRow, BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);

        JScrollPane sp = new JScrollPane(patientTable);
        sp.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, UiTheme.DIVIDER));
        sp.getViewport().setBackground(UiTheme.SURFACE);
        card.add(sp, BorderLayout.CENTER);
        return card;
    }

    private JComponent buildSlotCard() {
        JPanel card = UiTheme.card(16, 18);
        card.setLayout(new BorderLayout(0, 12));

        JPanel top = new JPanel(new BorderLayout(0, 10));
        top.setOpaque(false);

        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        JLabel title = new JLabel(patientMode ? "选择出诊医生与号源" : "2. 选择出诊医生与号源");
        title.setFont(UiTheme.titleFont(15, true));
        title.setForeground(UiTheme.TEXT_PRIMARY);
        head.add(title, BorderLayout.WEST);
        head.add(refreshSlotsButton, BorderLayout.EAST);
        top.add(head, BorderLayout.NORTH);

        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        filters.setOpaque(false);
        deptCombo.setPreferredSize(new Dimension(126, 34));
        doctorCombo.setPreferredSize(new Dimension(176, 34));
        periodCombo.setPreferredSize(new Dimension(84, 34));
        filters.add(new JLabel("科室"));
        filters.add(deptCombo);
        if (patientMode) {
            sessions.setPreferredSize(new Dimension(330, 34));
            filters.add(new JLabel("可预约排班"));
            filters.add(sessions);
        } else {
            filters.add(new JLabel("医生"));
            filters.add(doctorCombo);
            filters.add(new JLabel("日期"));
            filters.add(dateSpinner);
            filters.add(new JLabel("时段"));
            filters.add(periodCombo);
        }
        top.add(UiTheme.toolbarSurface(filters), BorderLayout.CENTER);
        card.add(top, BorderLayout.NORTH);

        slotMatrix.setOpaque(false);
        slotMatrix.setBorder(BorderFactory.createEmptyBorder(4, 2, 4, 2));
        JPanel matrixWrap = new JPanel(new BorderLayout());
        matrixWrap.setBackground(UiTheme.SURFACE);
        matrixWrap.add(slotMatrix, BorderLayout.NORTH);
        JScrollPane slotScroll = new JScrollPane(matrixWrap);
        slotScroll.setBorder(BorderFactory.createEmptyBorder());
        slotScroll.getViewport().setBackground(UiTheme.SURFACE);
        slotScroll.getVerticalScrollBar().setUnitIncrement(20);
        card.add(slotScroll, BorderLayout.CENTER);
        return card;
    }

    private JComponent buildTicketCard() {
        JPanel card = UiTheme.card(20, 20);
        card.setLayout(new BorderLayout(0, 14));

        // 顶部蓝底凭条头
        JPanel banner = new JPanel(new BorderLayout(0, 4)) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setPaint(new GradientPaint(0, 0, new Color(0xEFF6FF), getWidth(), getHeight(), new Color(0xE0F2FE)));
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
                g.dispose();
            }
        };
        banner.setOpaque(false);
        banner.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
        JLabel tTitle = new JLabel("门诊挂号确认凭条");
        tTitle.setFont(UiTheme.titleFont(15, true));
        tTitle.setForeground(UiTheme.PRIMARY_DARK);
        ticketPatient.setFont(UiTheme.titleFont(18, true));
        ticketPatient.setForeground(UiTheme.TEXT_PRIMARY);
        ticketPatientSub.setFont(UiTheme.font(Font.PLAIN, 12));
        ticketPatientSub.setForeground(UiTheme.TEXT_MUTED);
        JPanel pStack = new JPanel(new GridLayout(2, 1, 0, 2));
        pStack.setOpaque(false);
        pStack.add(ticketPatient);
        pStack.add(ticketPatientSub);
        banner.add(tTitle, BorderLayout.NORTH);
        banner.add(pStack, BorderLayout.CENTER);
        card.add(banner, BorderLayout.NORTH);

        // 中部明细键值对
        JPanel details = new JPanel();
        details.setOpaque(false);
        details.setLayout(new BoxLayout(details, BoxLayout.Y_AXIS));
        details.add(ticketRow("就诊科室", ticketDept));
        details.add(ticketRow("出诊医生", ticketDoctor));
        details.add(ticketRow("就诊时间", ticketTime));
        ticketSlot.setFont(UiTheme.titleFont(14, true));
        ticketSlot.setForeground(UiTheme.PRIMARY);
        details.add(ticketRow("已选号序", ticketSlot));

        // 虚线凭条分割线
        JComponent dashed = new JComponent() {
            @Override public Dimension getPreferredSize() { return new Dimension(0, 22); }
            @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, 22); }
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setColor(UiTheme.CONTROL_BORDER);
                g.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[]{5f, 5f}, 0f));
                g.drawLine(0, getHeight() / 2, getWidth(), getHeight() / 2);
                g.dispose();
            }
        };
        details.add(dashed);

        JPanel feeRow = new JPanel(new BorderLayout());
        feeRow.setOpaque(false);
        feeRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        JLabel feeCaption = new JLabel("应收挂号费");
        feeCaption.setFont(UiTheme.font(Font.PLAIN, 13));
        feeCaption.setForeground(UiTheme.TEXT_MUTED);
        ticketFee.setFont(UiTheme.numberFont(28));
        ticketFee.setForeground(UiTheme.PRIMARY);
        feeRow.add(feeCaption, BorderLayout.WEST);
        feeRow.add(ticketFee, BorderLayout.EAST);
        details.add(feeRow);
        details.add(Box.createVerticalGlue());
        card.add(details, BorderLayout.CENTER);

        // 底部主操作按钮
        JPanel bottom = new JPanel(new BorderLayout(0, 8));
        bottom.setOpaque(false);
        submitStatus.setFont(UiTheme.font(Font.PLAIN, 12));
        submitStatus.setForeground(UiTheme.TEXT_MUTED);
        submitStatus.setHorizontalAlignment(SwingConstants.CENTER);
        bottom.add(submitStatus, BorderLayout.NORTH);

        registerButton.setEnabled(false);
        registerButton.setPreferredSize(new Dimension(0, 46));
        registerButton.setFont(UiTheme.titleFont(15, true));
        bottom.add(registerButton, BorderLayout.CENTER);

        JButton goList = new JButton(patientMode ? "查看我的挂号 →" : "查看今日已挂号单 →");
        goList.putClientProperty("JButton.buttonType", "toolBarButton");
        goList.setForeground(UiTheme.PRIMARY);
        goList.setFont(UiTheme.titleFont(12, true));
        goList.addActionListener(e -> showRecords());
        bottom.add(goList, BorderLayout.SOUTH);
        card.add(bottom, BorderLayout.SOUTH);
        return card;
    }

    private static JPanel ticketRow(String label, JLabel value) {
        JPanel row = new JPanel(new BorderLayout(8, 0));
        row.setOpaque(false);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        row.setBorder(BorderFactory.createEmptyBorder(6, 2, 6, 2));
        JLabel k = new JLabel(label);
        k.setFont(UiTheme.font(Font.PLAIN, 13));
        k.setForeground(UiTheme.TEXT_MUTED);
        if (value.getFont().getSize() < 14) {
            value.setFont(UiTheme.titleFont(13, true));
            value.setForeground(UiTheme.TEXT_PRIMARY);
        }
        row.add(k, BorderLayout.WEST);
        row.add(value, BorderLayout.EAST);
        return row;
    }

    private JComponent buildRecordListView() {
        JPanel card = UiTheme.card(18, 18);
        card.setLayout(new BorderLayout(0, 12));

        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        regKeywordField.putClientProperty("JTextField.placeholderText", "单号 / 患者 / 医生");
        queryDoctorCombo.setPreferredSize(new Dimension(136, 34));
        queryStatusCombo.setPreferredSize(new Dimension(108, 34));

        bar.add(new JLabel("检索"));
        bar.add(regKeywordField);
        bar.add(new JLabel("挂号日期"));
        bar.add(queryFromSpinner);
        bar.add(new JLabel("至"));
        bar.add(queryToSpinner);
        bar.add(queryDoctorCombo);
        bar.add(queryStatusCombo);
        bar.add(queryCurrentPatient);

        JButton queryButton = new JButton("查询");
        queryButton.addActionListener(e -> {
            regPagination.resetToFirstPage();
            reloadRegs(1, regPagination.getPageSize());
        });
        regKeywordField.addActionListener(e -> {
            regPagination.resetToFirstPage();
            reloadRegs(1, regPagination.getPageSize());
        });
        JButton detailButton = new JButton("单据明细");
        detailButton.addActionListener(e -> showRegistrationDetails());
        bar.add(queryButton);
        bar.add(detailButton);
        card.add(UiTheme.toolbarSurface(bar), BorderLayout.NORTH);

        int[] widths = {76, 118, 84, 82, 98, 56, 56, 86, 86, 86, 140};
        for (int i = 0; i < widths.length; i++) {
            regTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        JScrollPane sp = new JScrollPane(regTable);
        sp.setBorder(UiTheme.tableTitle("挂号单查询列表"));
        sp.getViewport().setBackground(UiTheme.SURFACE);
        card.add(sp, BorderLayout.CENTER);
        card.add(regPagination, BorderLayout.SOUTH);
        return card;
    }

    private void bindEvents() {
        bookTabBtn.addActionListener(e -> viewCards.show(viewHolder, "book"));
        listTabBtn.addActionListener(e -> {
            viewCards.show(viewHolder, "list");
            reloadRegs(regPagination.getCurrentPage(), regPagination.getPageSize());
        });
        patientTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) applySelectedPatient();
        });
        deptCombo.addActionListener(e -> {
            if (fillingDept) return;
            if (patientMode) fillSessions(-1);
            else loadDoctorsThenSlots();
        });
        sessions.addActionListener(e -> {
            if (!fillingDoctor) applySession();
        });
        doctorCombo.addActionListener(e -> {
            if (!fillingDoctor) {
                applySelectedDoctor();
                reloadSlotsAsync();
            }
        });
        dateSpinner.addChangeListener(e -> {
            updateTicketMeta();
            reloadSlotsAsync();
        });
        periodCombo.addActionListener(e -> {
            updateTicketMeta();
            reloadSlotsAsync();
        });
        refreshSlotsButton.addActionListener(e -> refreshAvailability());
        registerButton.addActionListener(e -> doRegister());
        queryStatusCombo.addActionListener(e -> {
            regPagination.resetToFirstPage();
            reloadRegs(1, regPagination.getPageSize());
        });
        queryCurrentPatient.addActionListener(e -> {
            regPagination.resetToFirstPage();
            reloadRegs(1, regPagination.getPageSize());
        });
    }

    public void showRecords() {
        if (patientMode) {
            if (openOwnRecords != null) openOwnRecords.run();
            return;
        }
        listTabBtn.setSelected(true);
        viewCards.show(viewHolder, "list");
        reloadRegs(1, regPagination.getPageSize());
    }

    public void refreshAvailability() {
        if (submitting) return;
        if (!patientMode) {
            reloadSlotsAsync();
            return;
        }
        loadOwnProfile();
        int deptId = selectedDeptId();
        int scheduleId = selectedSession() == null ? -1 : selectedSession().scheduleId();
        doctorLoader.load(this, () -> {
            clearSlots();
            deptCombo.setEnabled(false);
            sessions.setEnabled(false);
            remainBadge.setText("正在查找可预约排班…");
        }, scheduleService::listBookable, list -> {
            bookable = list;
            fillingDept = true;
            try {
                deptCombo.removeAllItems();
                list.stream().map(s -> new DeptItem(s.deptId(), s.deptName())).distinct().forEach(d -> {
                    deptCombo.addItem(d);
                    if (d.deptId == deptId) deptCombo.setSelectedItem(d);
                });
            } finally {
                fillingDept = false;
                deptCombo.setEnabled(!list.isEmpty());
            }
            fillSessions(scheduleId);
        }, err -> {
            remainBadge.setText("排班加载失败，请刷新重试");
            UiUtil.showThrowable(this, err);
        });
    }

    private BookableSchedule selectedSession() {
        SessionItem item = (SessionItem) sessions.getSelectedItem();
        return item == null ? null : item.schedule;
    }

    private void fillSessions(int preferredId) {
        fillingDoctor = true;
        try {
            sessions.removeAllItems();
            for (BookableSchedule s : bookable) {
                if (s.deptId() != selectedDeptId()) continue;
                SessionItem item = new SessionItem(s);
                sessions.addItem(item);
                if (s.scheduleId() == preferredId) sessions.setSelectedItem(item);
            }
        } finally {
            fillingDoctor = false;
            sessions.setEnabled(sessions.getItemCount() > 0);
        }
        applySession();
    }

    private void applySession() {
        BookableSchedule s = selectedSession();
        currentFee = s == null ? null : s.fee();
        ticketFee.setText(s == null ? "¥ —" : "¥ " + money(currentFee));
        ticketDept.setText(s == null ? "—" : s.deptName());
        ticketDoctor.setText(s == null ? "—" : s.doctorName() + "（" + s.title() + "）");
        ticketTime.setText(s == null ? "—" : format(s.date()) + "  " + s.period());
        reloadSlotsAsync();
    }

    private void loadOwnProfile() {
        patientLoader.load(this, () -> {
            currentPatient = null;
            registerButton.setEnabled(false);
            ticketPatient.setText("正在读取就诊人…");
            ticketPatientSub.setText(" ");
        }, () -> patientService.getOwn(userId), patient -> {
            currentPatient = patient;
            ticketPatient.setText(patient.getPatientName());
            ticketPatientSub.setText("本人 · 档案编号 " + patient.getPatientId());
            updateBookingButton();
        }, err -> {
            ticketPatient.setText("无法读取就诊人");
            UiUtil.showThrowable(this, err);
        });
    }

    private void updateBookingButton() {
        registerButton.setEnabled(!submitting && selectedSlot != null && currentPatient != null);
    }

    private void initAllAsync() {
        if (patientMode) {
            refreshAvailability();
            return;
        }
        record InitData(List<Dept> enabledDepts, List<Doctor> allDoctors) {}
        remainBadge.setText("正在加载科室与排班…");
        AsyncRunner.run(this, null, null,
                () -> new InitData(deptService.listEnabled(), doctorService.listAll()),
                data -> {
                    fillingDept = true;
                    try {
                        deptCombo.removeAllItems();
                        for (Dept d : data.enabledDepts()) {
                            deptCombo.addItem(new DeptItem(d.getDeptId(), d.getDeptName()));
                        }
                        if (deptCombo.getItemCount() > 0) deptCombo.setSelectedIndex(0);

                        queryDoctorCombo.removeAllItems();
                        queryDoctorCombo.addItem(new DoctorItem(-1, "全部医生", null));
                        for (Doctor doc : data.allDoctors()) {
                            queryDoctorCombo.addItem(new DoctorItem(doc.getDoctorId(),
                                    value(doc.getDoctorName()) + "（" + value(doc.getTitle()) + "）", doc.getRegFee()));
                        }
                        queryDoctorCombo.setSelectedIndex(0);
                    } finally {
                        fillingDept = false;
                    }
                    loadDoctorsThenSlots();
                    searchPatientsAsync(null);
                });
    }

    private void loadDoctorsThenSlots() {
        int deptId = selectedDeptId();
        if (deptId <= 0) {
            doctorCombo.removeAllItems();
            applySelectedDoctor();
            reloadSlotsAsync();
            return;
        }
        doctorLoader.load(this,
                () -> {
                    remainBadge.setText("正在加载科室医生…");
                    registerButton.setEnabled(false);
                },
                () -> doctorService.listByDept(deptId),
                doctors -> {
                    fillingDoctor = true;
                    try {
                        doctorCombo.removeAllItems();
                        for (Doctor doc : doctors) {
                            doctorCombo.addItem(new DoctorItem(doc.getDoctorId(),
                                    value(doc.getDoctorName()) + "（" + value(doc.getTitle()) + "）", doc.getRegFee()));
                        }
                        if (doctorCombo.getItemCount() > 0) doctorCombo.setSelectedIndex(0);
                    } finally {
                        fillingDoctor = false;
                    }
                    applySelectedDoctor();
                    reloadSlotsAsync();
                },
                err -> {
                    remainBadge.setText("加载医生失败");
                    UiUtil.showThrowable(this, err);
                });
    }

    private void searchPatientsAsync(Integer selectPatientId) {
        if (patientMode) return;
        String kw = patientKeywordField.getText();
        patientLoader.load(this,
                () -> TableUtil.setEmptyText(patientTable, "正在检索患者…"),
                () -> patientService.searchPage(kw, null, 1, 50).items(),
                list -> {
                    patients.clear();
                    patients.addAll(list);
                    List<Object[]> data = new ArrayList<>();
                    int selectRow = 0;
                    for (int i = 0; i < list.size(); i++) {
                        Patient p = list.get(i);
                        if (selectPatientId != null && p.getPatientId() == selectPatientId) selectRow = i;
                        data.add(new Object[]{
                                p.getPatientId(),
                                value(p.getPatientName()),
                                value(p.getGender()),
                                format(p.getBirthDate()),
                                value(p.getIdCard()),
                                value(p.getPhone())
                        });
                    }
                    TableUtil.setEmptyText(patientTable, "未找到匹配患者，可点击「新建患者」建档");
                    TableUtil.fillRows(patientTable, data);
                    if (list.isEmpty()) {
                        currentPatient = null;
                        applySelectedPatient();
                    } else {
                        patientTable.setRowSelectionInterval(selectRow, selectRow);
                        applySelectedPatient();
                    }
                },
                err -> {
                    TableUtil.setEmptyText(patientTable, "患者查询失败");
                    UiUtil.showThrowable(this, err);
                });
    }

    private void openQuickNewPatient() {
        PatientEditDialog dialog = new PatientEditDialog(this, null);
        dialog.setVisible(true);
        if (dialog.isConfirmed() && dialog.getSavedPatient() != null) {
            Patient created = dialog.getSavedPatient();
            patientKeywordField.setText(created.getPatientName());
            searchPatientsAsync(created.getPatientId());
        }
    }

    private void applySelectedPatient() {
        if (patientMode) return;
        int index = TableUtil.getSelectedRowModelIndex(patientTable);
        if (index < 0 || index >= patients.size()) {
            currentPatient = null;
            updateBookingButton();
            ticketPatient.setText("未选择患者");
            ticketPatientSub.setText("请在左侧点击选择或新建患者");
            return;
        }
        currentPatient = patients.get(index);
        updateBookingButton();
        ticketPatient.setText(value(currentPatient.getPatientName())
                + (currentPatient.getGender() == null ? "" : " · " + currentPatient.getGender()));
        String sub = (currentPatient.getPhone() == null ? "无电话" : currentPatient.getPhone())
                + (currentPatient.getIdCard() == null ? "" : "  |  " + currentPatient.getIdCard());
        ticketPatientSub.setText(sub);
    }

    private void applySelectedDoctor() {
        DoctorItem item = (DoctorItem) doctorCombo.getSelectedItem();
        currentFee = item == null ? null : item.regFee;
        ticketFee.setText(currentFee == null ? "¥ —" : "¥ " + money(currentFee));
        updateTicketMeta();
    }

    private void updateTicketMeta() {
        DeptItem d = (DeptItem) deptCombo.getSelectedItem();
        DoctorItem doc = (DoctorItem) doctorCombo.getSelectedItem();
        ticketDept.setText(d == null ? "—" : d.deptName);
        ticketDoctor.setText(doc == null ? "—" : doc.label);
        ticketTime.setText(format(dateSpinner.getLocalDate()) + "  " + periodCombo.getSelectedItem());
    }

    private void clearSlots() {
        slotLoader.invalidate();
        registerButton.setEnabled(false);
        selectedSlot = null;
        ticketSlot.setText("未选号");
        slotMatrix.removeAll();
        slotChips.clear();
        slotMatrix.revalidate();
        slotMatrix.repaint();
    }

    private void reloadSlotsAsync() {
        clearSlots();
        BookableSchedule session = selectedSession();
        if (patientMode && session == null) {
            remainBadge.setText("暂无可预约排班");
            showSlotPlaceholder("暂无可预约的号源，请稍后刷新");
            return;
        }
        int deptId = selectedDeptId();
        int doctorId = patientMode ? session.doctorId() : selectedDoctorId();
        if (deptId <= 0 || doctorId <= 0) {
            showSlotPlaceholder("请先选择出诊科室与医生");
            return;
        }
        LocalDate date = patientMode ? session.date() : dateSpinner.getLocalDate();
        String period = patientMode ? session.period() : (String) periodCombo.getSelectedItem();

        record SlotLoadResult(String message, List<Slot> slots) {}
        slotLoader.load(this,
                () -> {
                    remainBadge.setText("正在查询号源余量…");
                    showSlotPlaceholder("正在加载实时号源矩阵…");
                },
                () -> {
                    int scheduleId;
                    if (patientMode) {
                        scheduleId = session.scheduleId();
                    } else {
                        Schedule target = scheduleService.listByDeptAndDate(deptId, date).stream()
                                .filter(s -> s.getDoctorId() == doctorId && period.equals(s.getPeriod()))
                                .findFirst().orElse(null);
                        if (target == null) return new SlotLoadResult("该医生当日该时段暂无排班", List.of());
                        if (STATUS_STOPPED.equals(target.getStatus())) return new SlotLoadResult("该排班已停诊，不可挂号", List.of());
                        scheduleId = target.getScheduleId();
                    }
                    if (!BookingDeadline.isOpen(date, period, LocalDateTime.now())) {
                        return new SlotLoadResult("已截止挂号（" + BookingDeadline.cutoffFor(period) + " 截止）", List.of());
                    }
                    List<Slot> slots = slotService.listAvailable(scheduleId);
                    String text = slots.isEmpty() ? "该排班号源已挂满（剩余 0 个）" : "当前可挂号源 " + slots.size() + " 个";
                    return new SlotLoadResult(text, slots);
                },
                res -> {
                    slotMatrix.removeAll();
                    slotChips.clear();
                    remainBadge.setText(res.message());
                    remainBadge.setForeground(res.slots().isEmpty() ? UiTheme.WARNING : UiTheme.SUCCESS);
                    if (res.slots().isEmpty()) {
                        showSlotPlaceholder(res.message());
                        registerButton.setEnabled(false);
                        return;
                    }
                    slotMatrix.setLayout(new GridLayout(0, 6, 8, 8));
                    ButtonGroup bg = new ButtonGroup();
                    for (int i = 0; i < res.slots().size(); i++) {
                        Slot sl = res.slots().get(i);
                        SlotItem item = new SlotItem(sl.getSlotId(), sl.getSeqNo(),
                                String.format("第 %02d 号", sl.getSeqNo()));
                        SlotChip chip = new SlotChip(item);
                        chip.addActionListener(e -> selectSlot(item));
                        bg.add(chip);
                        slotChips.add(chip);
                        slotMatrix.add(chip);
                        if (i == 0) {
                            chip.setSelected(true);
                            selectSlot(item);
                        }
                    }
                    slotMatrix.revalidate();
                    slotMatrix.repaint();
                    updateBookingButton();
                },
                err -> {
                    remainBadge.setText("号源加载失败");
                    remainBadge.setForeground(UiTheme.DANGER);
                    showSlotPlaceholder("号源加载失败，请点击右上角「刷新号源」重试");
                    UiUtil.showThrowable(this, err);
                });
    }

    private void showSlotPlaceholder(String text) {
        slotMatrix.removeAll();
        slotMatrix.setLayout(new BorderLayout());
        JLabel empty = new JLabel(text, SwingConstants.CENTER);
        empty.setFont(UiTheme.font(Font.PLAIN, 13));
        empty.setForeground(UiTheme.TEXT_TERTIARY);
        empty.setBorder(BorderFactory.createEmptyBorder(36, 0, 36, 0));
        slotMatrix.add(empty, BorderLayout.CENTER);
        slotMatrix.revalidate();
        slotMatrix.repaint();
    }

    private void selectSlot(SlotItem item) {
        this.selectedSlot = item;
        ticketSlot.setText(item == null ? "未选号" : item.label);
        updateBookingButton();
    }

    private void doRegister() {
        if (submitting) return;
        if (currentPatient == null) {
            UiUtil.warn(this, "请先查询并选中挂号患者");
            return;
        }
        if (selectedSlot == null) {
            UiUtil.warn(this, "当前没有可选号源");
            return;
        }
        BookableSchedule session = selectedSession();
        if (patientMode && session == null) return;
        int operatorId = userId;
        if (operatorId <= 0) {
            UiUtil.error(this, "登录状态已失效，请重新登录");
            return;
        }

        LocalDate date = patientMode ? session.date() : dateSpinner.getLocalDate();
        String period = patientMode ? session.period() : (String) periodCombo.getSelectedItem();
        if (!BookingDeadline.isOpen(date, period, LocalDateTime.now())) {
            reloadSlotsAsync();
            UiUtil.warn(this, "该排班已截止挂号");
            return;
        }

        BigDecimal feeOverride = null;
        String adjustmentReason = null;
        if ("管理员".equals(Session.getRole())) {
            String amount = JOptionPane.showInputDialog(this, "本单挂号费（留空或保持原价则使用医生配置价）：",
                    currentFee == null ? "" : money(currentFee));
            if (amount == null) return;
            if (!amount.isBlank()) {
                String entered = amount.trim();
                if (!entered.matches("[0-9]{1,6}(\\.[0-9]{1,2})?") || new BigDecimal(entered).signum() <= 0) {
                    UiUtil.warn(this, "请输入 0.01 至 999999.99 元之间的金额，最多两位小数");
                    return;
                }
                BigDecimal selectedFee = new BigDecimal(entered);
                if (currentFee == null || selectedFee.compareTo(currentFee) != 0) {
                    adjustmentReason = JOptionPane.showInputDialog(this, "改价留痕必填：请输入本单改价原因");
                    if (adjustmentReason == null) return;
                    if (adjustmentReason.isBlank()) {
                        UiUtil.warn(this, "实质改价必须填写原因");
                        return;
                    }
                    feeOverride = selectedFee;
                }
            }
        }

        BigDecimal confirmedFee = feeOverride == null ? currentFee : feeOverride;
        String message = (patientMode ? "请确认本次预约信息\n" : "确认为以下患者办理挂号？\n")
                + "患者：" + value(currentPatient.getPatientName())
                + (patientMode || currentPatient.getIdCard() == null ? "" : "（" + currentPatient.getIdCard() + "）") + "\n"
                + "医生：" + ticketDoctor.getText() + "\n"
                + "就诊：" + format(date) + " " + period + " · " + selectedSlot.label + "\n"
                + "挂号费：" + (confirmedFee == null ? "—" : money(confirmedFee)) + " 元";
        if (!UiUtil.confirm(this, message)) return;

        submitting = true;
        registerButton.setText("提交中…");
        final int patientId = currentPatient.getPatientId();
        final String patientName = currentPatient.getPatientName();
        final SlotItem bookedSlot = selectedSlot;
        final BigDecimal finalOverride = feeOverride;
        final String finalReason = adjustmentReason;

        AsyncRunner.run(this, submitStatus, "正在提交挂号…",
                () -> registrationService.register(patientId, bookedSlot.slotId, operatorId, finalOverride, finalReason),
                regId -> {
                    submitStatus.setText("挂号成功（#" + regId + "）");
                    if (patientMode) {
                        UiUtil.info(this, "挂号成功，单号 #" + regId + "。请在「我的挂号」中完成模拟缴费。");
                        showRecords();
                    } else {
                        offerImmediateCharge(regId, patientName, bookedSlot.label, confirmedFee, operatorId);
                        regPagination.resetToFirstPage();
                    }
                },
                () -> {
                    submitting = false;
                    registerButton.setText("确认挂号");
                    if (!patientMode || isShowing()) reloadSlotsAsync();
                    else clearSlots();
                },
                registerButton, deptCombo, doctorCombo, sessions, dateSpinner, periodCombo, refreshSlotsButton);
    }

    private void offerImmediateCharge(int regId, String patientName, String slotLabel,
                                      BigDecimal fee, int operatorId) {
        JComboBox<String> methodCombo = new JComboBox<>(PAY_METHODS);
        Object[] body = {
                "挂号成功！挂号单号：#" + regId + "（" + slotLabel + "）\n"
                        + "患者：" + value(patientName) + "  应付挂号费：" + money(fee) + " 元\n\n"
                        + "是否立即为本单办理收费？（点击取消可稍后在「收费」页面收款）",
                methodCombo
        };
        int choice = JOptionPane.showConfirmDialog(this, body, "挂号成功 · 立即收费",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.INFORMATION_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) return;
        String payMethod = (String) methodCombo.getSelectedItem();
        AsyncRunner.run(this, submitStatus, "正在为单号 #" + regId + " 登记收费…",
                () -> chargeService.charge(regId, payMethod, operatorId),
                chargeId -> {
                    UiUtil.info(this, "收费成功！\n挂号单号：#" + regId + "\n收费单号：#" + chargeId
                            + "\n支付方式：" + payMethod + "  金额：" + money(fee) + " 元");
                    reloadRegs(1, regPagination.getPageSize());
                });
    }

    private void showRegistrationDetails() {
        int index = TableUtil.getSelectedRowModelIndex(regTable);
        if (index < 0 || index >= regRows.size()) {
            UiUtil.warn(this, "请先选中一张挂号单");
            return;
        }
        RegistrationDetailDialog.show(this, regRows.get(index).getRegId());
    }

    private void reloadRegs(int page, int pageSize) {
        if (patientMode) return;
        LocalDate from = queryFromSpinner.getLocalDate();
        LocalDate to = queryToSpinner.getLocalDate();
        if (from.isAfter(to)) {
            UiUtil.warn(this, "查询起始日期不能晚于结束日期");
            return;
        }
        if (queryCurrentPatient.isSelected() && currentPatient == null) {
            TableUtil.clearRows(regTable);
            regRows.clear();
            regPagination.update(new PageResult<>(List.of(), 1, pageSize, 0));
            return;
        }
        DoctorItem doctor = (DoctorItem) queryDoctorCombo.getSelectedItem();
        Integer doctorId = doctor == null || doctor.doctorId <= 0 ? null : doctor.doctorId;
        String status = queryStatusCombo.getSelectedIndex() == 0 ? null : (String) queryStatusCombo.getSelectedItem();
        Integer patientId = queryCurrentPatient.isSelected() ? currentPatient.getPatientId() : null;
        String keyword = regKeywordField.getText();

        regLoader.load(this,
                () -> {
                    regPagination.setLoading(true, "正在查询挂号单列表…");
                    TableUtil.setEmptyText(regTable, "正在加载中…");
                },
                () -> registrationService.searchPage(keyword, patientId, from, to, doctorId, status, null, false, page, pageSize),
                res -> {
                    regRows.clear();
                    List<Object[]> data = new ArrayList<>();
                    for (Registration r : res.items()) {
                        regRows.add(r);
                        data.add(new Object[]{
                                r.getRegId(),
                                value(r.getPatientName()),
                                value(r.getDeptName()),
                                value(r.getDoctorName()),
                                format(r.getWorkDate()),
                                value(r.getPeriod()),
                                r.getSlotSeqNo() == null ? "—" : r.getSlotSeqNo(),
                                r.getRegFee() == null ? null : r.getRegFee().setScale(2, RoundingMode.HALF_UP),
                                value(r.getStatus()),
                                r.getChargeStatus() == null ? "未收费" : r.getChargeStatus(),
                                format(r.getRegTime())
                        });
                    }
                    TableUtil.setEmptyText(regTable, "暂无符合条件的挂号单");
                    TableUtil.fillRows(regTable, data);
                    regPagination.update(res);
                },
                err -> {
                    TableUtil.setEmptyText(regTable, "查询失败，请重试");
                    regPagination.setError("加载失败：" + AsyncRunner.resolveMessage(err));
                    UiUtil.showThrowable(this, err);
                });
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

    private static String format(LocalDate date) { return date == null ? "" : date.format(DATE_FORMAT); }
    private static String format(LocalDateTime time) { return time == null ? "" : time.format(TIME_FORMAT); }
    private static String money(BigDecimal amount) {
        return amount == null ? "0.00" : amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
    private static String value(String text) { return text == null ? "" : text; }

    private record SessionItem(BookableSchedule schedule) {
        @Override public String toString() {
            return format(schedule.date()) + " " + schedule.period() + " · " + schedule.doctorName() + "（" + schedule.title() + "）";
        }
    }
    private record DeptItem(int deptId, String deptName) {
        @Override public String toString() { return deptName; }
    }
    private record DoctorItem(int doctorId, String label, BigDecimal regFee) {
        @Override public String toString() { return label; }
    }
    private record SlotItem(int slotId, int seqNo, String label) {
        @Override public String toString() { return label; }
    }

    /** 顶部视图切换胶囊。 */
    private static final class ModePill extends JToggleButton {
        ModePill(String text) {
            super(text);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setFont(UiTheme.titleFont(13, true));
            setBorder(BorderFactory.createEmptyBorder(7, 16, 7, 16));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (isSelected()) {
                g.setColor(Color.WHITE);
                g.fill(new RoundRectangle2D.Double(0, 0, getWidth(), getHeight(), 10, 10));
                setForeground(UiTheme.PRIMARY);
            } else {
                setForeground(UiTheme.TEXT_MUTED);
            }
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    /** 可视化选号方格芯片。 */
    private static final class SlotChip extends JToggleButton {
        private boolean hover;

        SlotChip(SlotItem item) {
            super(String.format("%02d 号", item.seqNo));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setFont(UiTheme.titleFont(13, true));
            setPreferredSize(new Dimension(78, 38));
            addMouseListener(new java.awt.event.MouseAdapter() {
                @Override public void mouseEntered(java.awt.event.MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(java.awt.event.MouseEvent e) { hover = false; repaint(); }
            });
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            if (isSelected()) {
                g.setPaint(new GradientPaint(0, 0, UiTheme.PRIMARY, w, 0, UiTheme.SKY));
                g.fill(new RoundRectangle2D.Double(0, 0, w, h, 10, 10));
                setForeground(Color.WHITE);
            } else {
                g.setColor(hover ? UiTheme.PRIMARY_SOFT : UiTheme.SURFACE_TINT);
                g.fill(new RoundRectangle2D.Double(0, 0, w - 1, h - 1, 10, 10));
                g.setColor(hover ? UiTheme.PRIMARY : UiTheme.BORDER);
                g.draw(new RoundRectangle2D.Double(0, 0, w - 1, h - 1, 10, 10));
                setForeground(hover ? UiTheme.PRIMARY : UiTheme.TEXT_PRIMARY);
            }
            g.dispose();
            super.paintComponent(graphics);
        }
    }
}

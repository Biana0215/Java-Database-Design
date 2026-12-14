package hospital.ui.module;

import hospital.entity.Dept;
import hospital.entity.PageResult;
import hospital.entity.Schedule;
import hospital.entity.SysUser;
import hospital.service.DeptService;
import hospital.service.ScheduleService;
import hospital.ui.Session;
import hospital.ui.common.AsyncRunner;
import hospital.ui.common.DateSpinner;
import hospital.ui.common.PaginationBar;
import hospital.ui.common.TableUtil;
import hospital.ui.common.UiTheme;
import hospital.ui.common.UiUtil;
import hospital.ui.module.dialog.ScheduleCreateDialog;
import hospital.ui.module.dialog.SlotDetailDialog;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 排班管理：单 SQL 聚合分页（零 N+1 卡顿）、日期范围与状态筛选、停诊影响预检及快捷跳转停诊待处理。
 */
public class SchedulePanel extends JPanel {

    private static final String[] COLUMNS = {"排班号", "科室", "医生", "职称", "出诊日期", "时段",
            "放号总数", "可挂数", "已挂数", "停用数", "状态"};
    private static final String[] STATUS_FILTER = {"全部状态", "正常", "停诊"};
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final String STATUS_STOPPED = "停诊";

    private final DeptService deptService = new DeptService();
    private final ScheduleService scheduleService = new ScheduleService();
    private final AsyncRunner.SerialLoader loader = new AsyncRunner.SerialLoader();
    private final Consumer<String> navigate;

    private final JComboBox<DeptItem> deptCombo = new JComboBox<>();
    private final DateSpinner fromSpinner = new DateSpinner(LocalDate.now());
    private final DateSpinner toSpinner = new DateSpinner(LocalDate.now().plusDays(7));
    private final JComboBox<String> statusCombo = new JComboBox<>(STATUS_FILTER);
    private final JTable table = TableUtil.createReadOnlyTable(COLUMNS);
    private final JButton createButton = new JButton("生成排班");
    private final JButton stopButton = new JButton("停诊");
    private final JButton slotButton = new JButton("查看号源");
    private final JButton pendingButton = new JButton("停诊待处理");
    private final JButton refreshButton = new JButton("刷新");
    private final PaginationBar paginationBar;

    private final List<Schedule> rows = new ArrayList<>();
    private boolean fillingDept;

    public SchedulePanel() {
        this(null);
    }

    public SchedulePanel(Consumer<String> navigate) {
        this.navigate = navigate;
        setLayout(new BorderLayout(0, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        paginationBar = new PaginationBar(20, (page, size) -> loadPage(page, size));

        add(buildQueryBar(), BorderLayout.NORTH);
        add(buildTableArea(), BorderLayout.CENTER);
        add(buildBottomArea(), BorderLayout.SOUTH);

        installRowRenderer();
        bindEvents();
        loadDeptsThenReload();
    }

    private JPanel buildQueryBar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        deptCombo.setPreferredSize(new Dimension(150, 32));
        statusCombo.setPreferredSize(new Dimension(104, 32));

        bar.add(new JLabel("科室："));
        bar.add(deptCombo);
        bar.add(new JLabel("出诊日期："));
        bar.add(fromSpinner);
        bar.add(new JLabel("至"));
        bar.add(toSpinner);
        bar.add(new JLabel("状态："));
        bar.add(statusCombo);

        JButton queryButton = new JButton("查询");
        queryButton.addActionListener(e -> {
            paginationBar.resetToFirstPage();
            loadPage(1, paginationBar.getPageSize());
        });
        JButton todayBtn = new JButton("今日");
        todayBtn.addActionListener(e -> {
            LocalDate now = LocalDate.now();
            fromSpinner.setLocalDate(now);
            toSpinner.setLocalDate(now);
            paginationBar.resetToFirstPage();
            loadPage(1, paginationBar.getPageSize());
        });
        JButton weekBtn = new JButton("未来7天");
        weekBtn.addActionListener(e -> {
            LocalDate now = LocalDate.now();
            fromSpinner.setLocalDate(now);
            toSpinner.setLocalDate(now.plusDays(7));
            paginationBar.resetToFirstPage();
            loadPage(1, paginationBar.getPageSize());
        });
        bar.add(queryButton);
        bar.add(todayBtn);
        bar.add(weekBtn);
        return bar;
    }

    private JScrollPane buildTableArea() {
        int[] widths = {66, 95, 84, 88, 102, 56, 76, 68, 68, 68, 76};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        JScrollPane scrollPane = new JScrollPane(table);
        scrollPane.setBorder(UiTheme.tableTitle("排班列表（单查询实时聚合号源余量）"));
        return scrollPane;
    }

    private JPanel buildBottomArea() {
        JPanel bottom = new JPanel(new BorderLayout(0, 4));
        bottom.setOpaque(false);
        bottom.add(paginationBar, BorderLayout.NORTH);

        JPanel bar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        bar.add(createButton);
        bar.add(stopButton);
        bar.add(slotButton);
        if (navigate != null) {
            bar.add(pendingButton);
        }
        bar.add(refreshButton);
        bottom.add(bar, BorderLayout.SOUTH);
        return bottom;
    }

    private void bindEvents() {
        deptCombo.addActionListener(e -> {
            if (!fillingDept) {
                paginationBar.resetToFirstPage();
                loadPage(1, paginationBar.getPageSize());
            }
        });
        statusCombo.addActionListener(e -> {
            if (!fillingDept) {
                paginationBar.resetToFirstPage();
                loadPage(1, paginationBar.getPageSize());
            }
        });
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                updateButtons();
            }
        });
        createButton.addActionListener(e -> openCreateDialog());
        stopButton.addActionListener(e -> stopSchedule());
        slotButton.addActionListener(e -> openSlotDialog());
        pendingButton.addActionListener(e -> {
            if (navigate != null) {
                navigate.accept("停诊待处理");
            }
        });
        refreshButton.addActionListener(e -> loadPage(paginationBar.getCurrentPage(), paginationBar.getPageSize()));
    }

    private void installRowRenderer() {
        DefaultTableCellRenderer renderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                Component c = super.getTableCellRendererComponent(t, value, isSelected, hasFocus, row, column);
                setHorizontalAlignment(SwingConstants.CENTER);
                Schedule schedule = scheduleAt(t.convertRowIndexToModel(row));
                if (!isSelected) {
                    boolean stopped = schedule != null && STATUS_STOPPED.equals(schedule.getStatus());
                    c.setForeground(stopped ? UiTheme.TEXT_MUTED : UiTheme.TEXT_PRIMARY);
                }
                return c;
            }
        };
        for (int i = 0; i < table.getColumnCount(); i++) {
            table.getColumnModel().getColumn(i).setCellRenderer(renderer);
        }
    }

    private void loadDeptsThenReload() {
        int prevDept = selectedDeptId();
        paginationBar.setLoading(true, "正在加载科室与排班…");
        AsyncRunner.run(this, null, null, deptService::listAll, depts -> {
            fillingDept = true;
            try {
                deptCombo.removeAllItems();
                deptCombo.addItem(new DeptItem(-1, "全部科室"));
                for (Dept dept : depts) {
                    String label = dept.getDeptName() + ("启用".equals(dept.getStatus()) ? "" : "（停用）");
                    DeptItem item = new DeptItem(dept.getDeptId(), label);
                    deptCombo.addItem(item);
                    if (dept.getDeptId() == prevDept) {
                        deptCombo.setSelectedItem(item);
                    }
                }
                if (deptCombo.getSelectedIndex() < 0 && deptCombo.getItemCount() > 0) {
                    deptCombo.setSelectedIndex(0);
                }
            } finally {
                fillingDept = false;
            }
            loadPage(1, paginationBar.getPageSize());
        }, refreshButton);
    }

    private void loadPage(int page, int pageSize) {
        LocalDate from = fromSpinner.getLocalDate();
        LocalDate to = toSpinner.getLocalDate();
        if (from.isAfter(to)) {
            UiUtil.warn(this, "起始日期不能晚于结束日期");
            return;
        }
        Integer deptId = selectedDeptId() > 0 ? selectedDeptId() : null;
        String status = statusCombo.getSelectedIndex() == 0 ? null : (String) statusCombo.getSelectedItem();
        loader.load(this,
                () -> {
                    paginationBar.setLoading(true, "正在聚合查询排班与号源余量…");
                    TableUtil.setEmptyText(table, "正在加载中…");
                },
                () -> scheduleService.searchPage(deptId, from, to, null, status, page, pageSize),
                this::renderPage,
                err -> {
                    TableUtil.setEmptyText(table, "加载失败，请点击查询重试");
                    paginationBar.setError("加载失败：" + AsyncRunner.resolveMessage(err));
                    UiUtil.showThrowable(this, err);
                });
    }

    private void renderPage(PageResult<Schedule> result) {
        rows.clear();
        List<Object[]> data = new ArrayList<>();
        for (Schedule s : result.items()) {
            rows.add(s);
            data.add(new Object[]{
                    s.getScheduleId(),
                    text(s.getDeptName()),
                    text(s.getDoctorName()),
                    text(s.getDoctorTitle()),
                    format(s.getWorkDate()),
                    text(s.getPeriod()),
                    s.getSlotTotal(),
                    s.getAvailableCount() == null ? 0 : s.getAvailableCount(),
                    s.getBookedCount() == null ? 0 : s.getBookedCount(),
                    s.getStoppedCount() == null ? 0 : s.getStoppedCount(),
                    text(s.getStatus())
            });
        }
        TableUtil.setEmptyText(table, "所选条件下暂无排班");
        TableUtil.fillRows(table, data);
        paginationBar.update(result);
        updateButtons();
    }

    private void openCreateDialog() {
        ScheduleCreateDialog dialog = new ScheduleCreateDialog(this, selectedDeptId());
        dialog.setVisible(true);
        if (dialog.isConfirmed()) {
            UiUtil.info(this, "排班生成成功（排班号 #" + dialog.getCreatedScheduleId() + "），号源已同步创建");
            loadPage(paginationBar.getCurrentPage(), paginationBar.getPageSize());
        }
    }

    /** 停诊前先异步评估空号与受影响已挂号人数，二次确认后在事务内执行停诊。 */
    private void stopSchedule() {
        Schedule schedule = selectedSchedule();
        if (schedule == null) {
            return;
        }
        if (STATUS_STOPPED.equals(schedule.getStatus())) {
            UiUtil.warn(this, "该排班已是停诊状态");
            return;
        }
        int operatorId = currentUserId();
        if (operatorId <= 0) {
            UiUtil.error(this, "登录状态已失效，请重新登录");
            return;
        }

        AsyncRunner.run(this, null, null,
                () -> scheduleService.previewStopImpact(schedule.getScheduleId()),
                impact -> {
                    String msg = "确认将以下排班置为「停诊」？\n"
                            + "科室/医生：" + text(schedule.getDeptName()) + " · " + text(schedule.getDoctorName()) + "\n"
                            + "出诊时段：" + format(schedule.getWorkDate()) + " " + text(schedule.getPeriod()) + "\n"
                            + "将立即停用未挂出空号：" + impact.availableSlots() + " 个\n"
                            + "当前已有有效挂号单：" + impact.pendingRegistrations() + " 张\n\n"
                            + "说明：已挂单不会自动退号，将禁止收费和确认就诊；请前往「退号 → 停诊待处理」统一办理退号退费。";
                    if (!UiUtil.confirm(this, msg)) {
                        return;
                    }
                    AsyncRunner.run(this, null, null,
                            () -> scheduleService.stopScheduleWithResult(schedule.getScheduleId(), operatorId),
                            res -> {
                                String done = "停诊办理成功！\n已停用空号：" + res.disabledSlots() + " 个";
                                if (res.pendingRegistrations() > 0) {
                                    done += "\n受影响待退挂号单：" + res.pendingRegistrations()
                                            + " 张（请前往「退号 → 停诊待处理」办理）";
                                }
                                UiUtil.info(this, done);
                                loadPage(paginationBar.getCurrentPage(), paginationBar.getPageSize());
                            }, stopButton, createButton, slotButton, refreshButton);
                }, stopButton, createButton, slotButton, refreshButton);
    }

    private void openSlotDialog() {
        Schedule schedule = selectedSchedule();
        if (schedule == null) {
            return;
        }
        new SlotDetailDialog(this, schedule).setVisible(true);
    }

    private void updateButtons() {
        Schedule schedule = selectedSchedule();
        slotButton.setEnabled(schedule != null);
        boolean canStop = schedule != null && !STATUS_STOPPED.equals(schedule.getStatus())
                && schedule.getWorkDate() != null && !schedule.getWorkDate().isBefore(LocalDate.now());
        stopButton.setEnabled(canStop);
    }

    private int selectedDeptId() {
        DeptItem item = (DeptItem) deptCombo.getSelectedItem();
        return item == null ? -1 : item.deptId;
    }

    private Schedule selectedSchedule() {
        return scheduleAt(TableUtil.getSelectedRowModelIndex(table));
    }

    private Schedule scheduleAt(int modelRow) {
        if (modelRow < 0 || modelRow >= rows.size()) {
            return null;
        }
        return rows.get(modelRow);
    }

    private static int currentUserId() {
        SysUser u = Session.getCurrentUser();
        return u == null ? -1 : u.getUserId();
    }

    private static String format(LocalDate date) {
        return date == null ? "" : date.format(DATE_FORMAT);
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }

    private record DeptItem(int deptId, String deptName) {
        @Override
        public String toString() {
            return deptName;
        }
    }
}

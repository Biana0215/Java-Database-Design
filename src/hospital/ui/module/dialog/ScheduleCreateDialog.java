package hospital.ui.module.dialog;

import hospital.entity.Dept;
import hospital.entity.Doctor;
import hospital.entity.SysUser;
import hospital.service.DeptService;
import hospital.service.DoctorService;
import hospital.service.ScheduleService;
import hospital.ui.Session;
import hospital.ui.common.AsyncRunner;
import hospital.ui.common.DateSpinner;
import hospital.ui.common.UiTheme;
import hospital.ui.common.UiUtil;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.time.LocalDate;
import java.util.List;

/**
 * 生成排班对话框：支持直接选择启用科室与在职医生，全异步加载与提交（防止重复建班）。
 */
public class ScheduleCreateDialog extends JDialog {

    private static final int DIALOG_WIDTH = 460;
    private static final int DIALOG_HEIGHT = 340;
    private static final int MIN_SLOT = 1;
    private static final int MAX_SLOT = 100;
    private static final int DEFAULT_SLOT = 30;
    private static final int FIELD_WIDTH = 220;
    private static final int FIELD_HEIGHT = 30;

    private final DeptService deptService = new DeptService();
    private final DoctorService doctorService = new DoctorService();
    private final ScheduleService scheduleService = new ScheduleService();
    private final AsyncRunner.SerialLoader doctorLoader = new AsyncRunner.SerialLoader();

    private final JComboBox<DeptItem> deptCombo = new JComboBox<>();
    private final JComboBox<DoctorItem> doctorCombo = new JComboBox<>();
    private final DateSpinner dateSpinner = new DateSpinner(LocalDate.now());
    private final JComboBox<String> periodCombo = new JComboBox<>(new String[]{"上午", "下午"});
    private final JSpinner slotSpinner = new JSpinner(new SpinnerNumberModel(DEFAULT_SLOT, MIN_SLOT, MAX_SLOT, 1));
    private final JLabel statusLabel = new JLabel("正在加载科室…");
    private final JButton okButton = new JButton("确定生成");
    private final JButton cancelButton = new JButton("取消");

    private final int initialDeptId;
    private boolean fillingDept;
    private boolean confirmed;
    private int createdScheduleId;

    public ScheduleCreateDialog(Component parent, int initialDeptId) {
        super(SwingUtilities.getWindowAncestor(parent), "生成排班与号源", ModalityType.APPLICATION_MODAL);
        this.initialDeptId = initialDeptId;
        initUi(parent);
        loadDeptsAsync();
    }

    public boolean isConfirmed() {
        return confirmed;
    }

    public int getCreatedScheduleId() {
        return createdScheduleId;
    }

    private void initUi(Component parent) {
        setLayout(new BorderLayout(0, 6));
        setResizable(false);

        JPanel form = new JPanel(new GridLayout(5, 2, 10, 10));
        form.setBorder(BorderFactory.createEmptyBorder(16, 18, 6, 18));
        form.add(new JLabel("出诊科室："));
        form.add(wrapLeft(deptCombo));
        form.add(new JLabel("出诊医生："));
        form.add(wrapLeft(doctorCombo));
        form.add(new JLabel("出诊日期："));
        form.add(wrapLeft(dateSpinner));
        form.add(new JLabel("出诊时段："));
        form.add(wrapLeft(periodCombo));
        form.add(new JLabel("放号总数（1~100）："));
        form.add(wrapLeft(slotSpinner));

        JPanel bottom = new JPanel(new BorderLayout());
        bottom.setBorder(BorderFactory.createEmptyBorder(0, 18, 12, 18));
        statusLabel.setForeground(UiTheme.TEXT_MUTED);
        bottom.add(statusLabel, BorderLayout.WEST);

        JPanel buttonBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        okButton.setBackground(UiTheme.PRIMARY);
        okButton.setForeground(Color.WHITE);
        okButton.addActionListener(e -> onConfirm());
        cancelButton.addActionListener(e -> dispose());
        buttonBar.add(cancelButton);
        buttonBar.add(okButton);
        bottom.add(buttonBar, BorderLayout.EAST);

        deptCombo.addActionListener(e -> {
            if (!fillingDept) {
                loadDoctorsForSelectedDept();
            }
        });

        add(form, BorderLayout.CENTER);
        add(bottom, BorderLayout.SOUTH);
        getRootPane().setDefaultButton(okButton);

        UiTheme.styleControls(getContentPane());
        setSize(DIALOG_WIDTH, DIALOG_HEIGHT);
        setLocationRelativeTo(parent);
    }

    private JPanel wrapLeft(JComponent component) {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        component.setPreferredSize(new Dimension(FIELD_WIDTH, FIELD_HEIGHT));
        panel.add(component);
        return panel;
    }

    private void loadDeptsAsync() {
        AsyncRunner.run(this, statusLabel, "正在加载启用科室…", deptService::listEnabled, depts -> {
            fillingDept = true;
            try {
                deptCombo.removeAllItems();
                for (Dept d : depts) {
                    DeptItem item = new DeptItem(d.getDeptId(), d.getDeptName());
                    deptCombo.addItem(item);
                    if (d.getDeptId() == initialDeptId) {
                        deptCombo.setSelectedItem(item);
                    }
                }
                if (deptCombo.getSelectedIndex() < 0 && deptCombo.getItemCount() > 0) {
                    deptCombo.setSelectedIndex(0);
                }
            } finally {
                fillingDept = false;
            }
            loadDoctorsForSelectedDept();
        }, okButton, deptCombo, doctorCombo);
    }

    private void loadDoctorsForSelectedDept() {
        DeptItem dept = (DeptItem) deptCombo.getSelectedItem();
        doctorCombo.removeAllItems();
        if (dept == null) {
            statusLabel.setText("暂无启用科室");
            return;
        }
        doctorLoader.load(this,
                () -> {
                    statusLabel.setText("正在加载科室在职医生…");
                    okButton.setEnabled(false);
                },
                () -> doctorService.listByDept(dept.deptId),
                (List<Doctor> doctors) -> {
                    doctorCombo.removeAllItems();
                    for (Doctor doctor : doctors) {
                        String label = value(doctor.getDoctorName()) + "（" + value(doctor.getTitle()) + "）";
                        doctorCombo.addItem(new DoctorItem(doctor.getDoctorId(), label));
                    }
                    if (doctorCombo.getItemCount() > 0) {
                        doctorCombo.setSelectedIndex(0);
                        statusLabel.setText("已就绪，点击确定一次性生成排班和号源");
                        okButton.setEnabled(true);
                    } else {
                        statusLabel.setText("该科室暂无在职医生");
                        okButton.setEnabled(false);
                    }
                },
                err -> {
                    statusLabel.setText("加载医生失败");
                    okButton.setEnabled(false);
                    UiUtil.showThrowable(this, err);
                });
    }

    private void onConfirm() {
        DoctorItem doctor = (DoctorItem) doctorCombo.getSelectedItem();
        if (doctor == null) {
            UiUtil.warn(this, "请选择出诊医生");
            return;
        }
        LocalDate date = dateSpinner.getLocalDate();
        if (date.isBefore(LocalDate.now())) {
            UiUtil.warn(this, "出诊日期不能早于今天");
            return;
        }
        int slotTotal = ((Number) slotSpinner.getValue()).intValue();
        if (slotTotal < MIN_SLOT || slotTotal > MAX_SLOT) {
            UiUtil.warn(this, "号源数必须在 " + MIN_SLOT + "~" + MAX_SLOT + " 之间");
            return;
        }
        SysUser user = Session.getCurrentUser();
        if (user == null) {
            UiUtil.error(this, "登录状态已失效，请重新登录");
            return;
        }

        String period = (String) periodCombo.getSelectedItem();
        int operatorId = user.getUserId();
        AsyncRunner.run(this, statusLabel, "正在创建排班并批量生成 " + slotTotal + " 个号源…",
                () -> scheduleService.createSchedule(doctor.doctorId, date, period, slotTotal, operatorId),
                scheduleId -> {
                    createdScheduleId = scheduleId;
                    confirmed = true;
                    dispose();
                },
                okButton, cancelButton, deptCombo, doctorCombo, dateSpinner, periodCombo, slotSpinner);
    }

    private static String value(String text) {
        return text == null ? "" : text;
    }

    private record DeptItem(int deptId, String name) {
        @Override
        public String toString() {
            return name;
        }
    }

    private record DoctorItem(int doctorId, String label) {
        @Override
        public String toString() {
            return label;
        }
    }
}

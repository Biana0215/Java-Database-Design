package hospital.ui.module.dialog;

import hospital.entity.Patient;
import hospital.entity.SysUser;
import hospital.service.PatientService;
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
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.time.LocalDate;

/**
 * 患者编辑对话框：异步保存、提交防抖与后端权限校验，证件号建档后锁定不可修改。
 */
public class PatientEditDialog extends JDialog {

    private static final String[] GENDERS = {"男", "女", "未填写"};
    private static final String GENDER_EMPTY = "未填写";
    private static final int DIALOG_WIDTH = 440;
    private static final int DIALOG_HEIGHT = 365;
    private static final int FIELD_WIDTH = 220;
    private static final int FIELD_HEIGHT = 30;
    private static final int DEFAULT_AGE = 30;

    private final PatientService patientService = new PatientService();

    private final JTextField nameField = new JTextField();
    private final JComboBox<String> genderCombo = new JComboBox<>(GENDERS);
    private final DateSpinner birthSpinner = new DateSpinner(LocalDate.now().minusYears(DEFAULT_AGE));
    private final JTextField idCardField = new JTextField();
    private final JTextField phoneField = new JTextField();
    private final JTextField addressField = new JTextField();
    private final JLabel statusLabel = new JLabel(" ");
    private final JButton okButton = new JButton("确定");
    private final JButton cancelButton = new JButton("取消");

    private final Patient target;
    private Patient savedPatient;
    private boolean confirmed;

    public PatientEditDialog(Component parent, Patient patient) {
        super(SwingUtilities.getWindowAncestor(parent),
                patient == null ? "新增患者档案" : "修改患者档案", ModalityType.APPLICATION_MODAL);
        this.target = patient;
        initUi(parent);
        fillFields();
    }

    public boolean isConfirmed() {
        return confirmed;
    }

    public Patient getSavedPatient() {
        return savedPatient;
    }

    private void initUi(Component parent) {
        setLayout(new BorderLayout(0, 6));
        setResizable(false);

        JPanel form = new JPanel(new GridLayout(6, 2, 10, 10));
        form.setBorder(BorderFactory.createEmptyBorder(16, 18, 6, 18));
        nameField.putClientProperty("JTextField.placeholderText", "必填");
        idCardField.putClientProperty("JTextField.placeholderText", "建档后不可修改（可选但唯一）");
        phoneField.putClientProperty("JTextField.placeholderText", "联系电话");
        addressField.putClientProperty("JTextField.placeholderText", "常住地址");

        form.add(new JLabel("姓名："));
        form.add(nameField);
        form.add(new JLabel("性别："));
        form.add(wrapLeft(genderCombo));
        form.add(new JLabel("出生日期："));
        form.add(wrapLeft(birthSpinner));
        form.add(new JLabel("证件号："));
        form.add(idCardField);
        form.add(new JLabel("电话："));
        form.add(phoneField);
        form.add(new JLabel("住址："));
        form.add(addressField);

        JPanel bottom = new JPanel(new BorderLayout());
        bottom.setBorder(BorderFactory.createEmptyBorder(0, 18, 12, 18));
        statusLabel.setForeground(UiTheme.TEXT_MUTED);
        bottom.add(statusLabel, BorderLayout.WEST);

        JPanel buttonBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        okButton.setBackground(UiTheme.PRIMARY);
        okButton.setForeground(java.awt.Color.WHITE);
        okButton.addActionListener(e -> onConfirm());
        cancelButton.addActionListener(e -> dispose());
        buttonBar.add(cancelButton);
        buttonBar.add(okButton);
        bottom.add(buttonBar, BorderLayout.EAST);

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

    private void fillFields() {
        if (target == null) {
            return;
        }
        nameField.setText(value(target.getPatientName()));
        genderCombo.setSelectedItem(target.getGender() == null ? GENDER_EMPTY : target.getGender());
        if (target.getBirthDate() != null) {
            birthSpinner.setLocalDate(target.getBirthDate());
        }
        idCardField.setText(value(target.getIdCard()));
        idCardField.setEditable(false);
        idCardField.setFocusable(false);
        idCardField.setToolTipText("证件号建档后不可修改");
        phoneField.setText(value(target.getPhone()));
        addressField.setText(value(target.getAddress()));
    }

    private void onConfirm() {
        String name = nameField.getText() == null ? "" : nameField.getText().trim();
        if (name.isEmpty()) {
            UiUtil.warn(this, "患者姓名不能为空");
            nameField.requestFocusInWindow();
            return;
        }
        LocalDate birth = birthSpinner.getLocalDate();
        if (birth != null && birth.isAfter(LocalDate.now())) {
            UiUtil.warn(this, "出生日期不能晚于今天");
            return;
        }
        SysUser user = Session.getCurrentUser();
        if (user == null) {
            UiUtil.error(this, "登录状态已失效，请重新登录");
            return;
        }

        String gender = (String) genderCombo.getSelectedItem();
        if (GENDER_EMPTY.equals(gender)) {
            gender = null;
        }
        String idCard = idCardField.getText() == null ? "" : idCardField.getText().trim();
        String phone = phoneField.getText() == null ? "" : phoneField.getText().trim();
        String address = addressField.getText() == null ? "" : addressField.getText().trim();

        Patient patient = new Patient();
        if (target != null) {
            patient.setPatientId(target.getPatientId());
        }
        patient.setPatientName(name);
        patient.setGender(gender);
        patient.setBirthDate(birth);
        patient.setIdCard(idCard.isEmpty() ? null : idCard);
        patient.setPhone(phone.isEmpty() ? null : phone);
        patient.setAddress(address.isEmpty() ? null : address);

        int operatorId = user.getUserId();
        boolean isCreate = target == null;
        AsyncRunner.run(this, statusLabel, "正在保存患者档案…", () -> {
            if (isCreate) {
                patientService.create(patient, operatorId);
            } else {
                patientService.update(patient, operatorId);
            }
            return patient;
        }, saved -> {
            savedPatient = saved;
            confirmed = true;
            UiUtil.info(this, isCreate ? "患者建档成功（编号 #" + saved.getPatientId() + "）" : "患者信息已保存");
            dispose();
        }, okButton, cancelButton, nameField, genderCombo, birthSpinner, idCardField, phoneField, addressField);
    }

    private static String value(String text) {
        return text == null ? "" : text;
    }
}

package hospital.ui.common;

import hospital.service.BusinessException;

import javax.swing.JOptionPane;
import javax.swing.JTextField;
import java.awt.Component;
import java.util.concurrent.ExecutionException;

/**
 * 弹窗与输入取值的统一入口，支持异常链解包以提供清晰中文错误反馈。
 */
public final class UiUtil {

    private static final String TITLE_INFO = "提示";
    private static final String TITLE_ERROR = "操作失败";
    private static final String TITLE_WARN = "警告";
    private static final String TITLE_CONFIRM = "确认";

    private UiUtil() {
    }

    public static void info(Component parent, String message) {
        JOptionPane.showMessageDialog(parent, text(message, ""), TITLE_INFO,
                JOptionPane.INFORMATION_MESSAGE);
    }

    public static void error(Component parent, String message) {
        JOptionPane.showMessageDialog(parent, text(message, "操作失败，请稍后重试"), TITLE_ERROR,
                JOptionPane.ERROR_MESSAGE);
    }

    public static void warn(Component parent, String message) {
        JOptionPane.showMessageDialog(parent, text(message, ""), TITLE_WARN,
                JOptionPane.WARNING_MESSAGE);
    }

    public static boolean confirm(Component parent, String message) {
        int result = JOptionPane.showConfirmDialog(parent, text(message, ""), TITLE_CONFIRM,
                JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        return result == JOptionPane.YES_OPTION;
    }

    public static String requireText(JTextField field, String fieldName) {
        if (field == null) {
            return null;
        }
        String value = field.getText();
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        return value.trim();
    }

    public static void showException(Component parent, Exception e) {
        showThrowable(parent, e);
    }

    public static void showThrowable(Component parent, Throwable error) {
        if (error == null) {
            error(parent, "发生未知错误，请稍后重试");
            return;
        }
        Throwable cur = error;
        while (cur instanceof ExecutionException && cur.getCause() != null) {
            cur = cur.getCause();
        }
        if (cur instanceof BusinessException && cur.getMessage() != null && !cur.getMessage().isBlank()) {
            error(parent, cur.getMessage());
            return;
        }
        String message = AsyncRunner.resolveMessage(cur);
        error(parent, message);
    }

    private static String text(String message, String fallback) {
        if (message == null || message.trim().isEmpty()) {
            return fallback;
        }
        return message;
    }
}

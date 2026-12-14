package hospital;

import com.formdev.flatlaf.themes.FlatMacLightLaf;
import hospital.ui.LoginFrame;
import hospital.ui.common.UiTheme;

import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * 纯 Swing 桌面版入口：启用 FlatMac 现代主题与一体化窗口标题栏，支持运行期一键切换浅色/暗黑模式。
 */
public class App {

    private App() {
    }

    public static void main(String[] args) {
        System.setProperty("flatlaf.useWindowDecorations", "true");
        System.setProperty("flatlaf.menuBarEmbedded", "true");
        SwingUtilities.invokeLater(App::start);
    }

    private static void start() {
        FlatMacLightLaf.setup();
        JFrame.setDefaultLookAndFeelDecorated(true);
        JDialog.setDefaultLookAndFeelDecorated(true);
        UiTheme.apply();
        new LoginFrame().setVisible(true);
    }
}

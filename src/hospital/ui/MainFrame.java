package hospital.ui;

import hospital.entity.SysUser;
import hospital.service.DatabaseConfigService;
import hospital.ui.common.Glyph;
import hospital.ui.common.UiTheme;
import hospital.ui.module.*;

import javax.swing.*;
import java.awt.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainFrame extends JFrame {
    private static final String ROLE_ADMIN = "管理员";
    private static final String ROLE_REGISTRAR = "挂号员";
    private static final String ROLE_DOCTOR = "医生";
    private static final String OVERVIEW = "门诊概览";
    private record MenuItem(String group, String name) {}

    private final CardLayout cards = new CardLayout();
    private final JPanel pages = new JPanel(cards);
    private final Map<String, JToggleButton> links = new LinkedHashMap<>();
    private final JLabel title = new JLabel();
    private final JLabel section = new JLabel();
    private final JLabel date = new JLabel();
    private OverviewPanel overview;

    public MainFrame(SysUser user) {
        super("医院挂号系统 · 门诊工作站");
        if (user != null && !Session.isLoggedIn()) Session.setCurrentUser(user);
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        List<MenuItem> items = buildMenu(Session.getRole());
        add(sidebar(items), BorderLayout.WEST);
        JPanel workspace = new JPanel(new BorderLayout());
        workspace.setBackground(UiTheme.BACKGROUND);
        workspace.add(topBar(), BorderLayout.NORTH);
        pages.setOpaque(false);
        pages.setBorder(BorderFactory.createEmptyBorder(16, 20, 18, 20));
        workspace.add(pages, BorderLayout.CENTER);
        add(workspace);
        Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setMinimumSize(new Dimension(Math.min(980,screen.width), Math.min(620,screen.height)));
        setSize(Math.min(1350,screen.width), Math.min(878,screen.height));
        setLocationRelativeTo(null);
        if (!items.isEmpty()) showModule(items.getFirst());
    }

    private JPanel sidebar(List<MenuItem> items) {
        JPanel rail = new JPanel(new BorderLayout());
        rail.setPreferredSize(new Dimension(206,0));
        rail.setBackground(UiTheme.NAV);
        JLabel brand = new JLabel("门诊工作站",new Glyph("标志",33), SwingConstants.LEFT);
        brand.setIconTextGap(12);
        brand.setForeground(UiTheme.MINT);
        brand.setFont(UiTheme.titleFont(19,true));
        brand.setBorder(BorderFactory.createEmptyBorder(17,22,17,0));
        rail.add(brand,BorderLayout.NORTH);
        JPanel nav = new JPanel();
        nav.setLayout(new BoxLayout(nav,BoxLayout.Y_AXIS));
        nav.setBackground(UiTheme.NAV);
        nav.setBorder(BorderFactory.createEmptyBorder(0,12,3,8));
        ButtonGroup group = new ButtonGroup();
        String last = "";
        for (MenuItem item : items) {
            if (!last.equals(item.group) && !item.name.equals(OVERVIEW)) {
                JLabel label = new JLabel(item.group);
                label.setForeground(UiTheme.NAV_MUTED);
                label.setFont(UiTheme.font(Font.PLAIN,12));
                label.setBorder(BorderFactory.createEmptyBorder(6,14,3,0));
                label.setAlignmentX(0);
                nav.add(label);
            }
            last = item.group;
            JToggleButton link = new JToggleButton(item.name,new Glyph(item.name,18));
            link.setHorizontalAlignment(SwingConstants.LEFT);
            link.setIconTextGap(13);
            link.setForeground(UiTheme.NAV_TEXT);
            link.setBackground(UiTheme.NAV);
            link.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            link.putClientProperty("FlatLaf.style", "arc: 14; borderWidth: 0; focusWidth: 0; hoverBackground: #1F4550; selectedBackground: #087C75; selectedForeground: #FFFFFF; pressedBackground: #14665F");
            link.setMargin(new Insets(4,14,4,10));
            link.setMaximumSize(new Dimension(Integer.MAX_VALUE,32));
            link.setPreferredSize(new Dimension(172,32));
            link.setAlignmentX(0);
            link.addActionListener(e -> showModule(item));
            group.add(link);
            links.put(item.name,link);
            nav.add(link);
        }
        JScrollPane scroll = new JScrollPane(nav,JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(null);
        scroll.getViewport().setBackground(UiTheme.NAV);
        scroll.getVerticalScrollBar().setUnitIncrement(28);
        scroll.getVerticalScrollBar().setBackground(UiTheme.NAV);
        scroll.getVerticalScrollBar().setPreferredSize(new Dimension(6,0));
        rail.add(scroll);
        JPanel profile = new JPanel(new BorderLayout(12,0));
        profile.setBackground(new Color(0x0C2834));
        profile.setBorder(BorderFactory.createEmptyBorder(10,22,10,16));
        JLabel avatar = new JLabel(new Glyph("用户名",24));
        avatar.setForeground(UiTheme.MINT);
        profile.add(avatar,BorderLayout.WEST);
        JPanel info = new JPanel(new GridLayout(2,1));
        info.setOpaque(false);
        JLabel name = new JLabel(Session.isLoggedIn() ? Session.getCurrentUser().getUsername() : "未登录");
        name.putClientProperty("html.disable",true);
        name.setForeground(Color.WHITE);
        name.setFont(UiTheme.titleFont(14,true));
        JLabel role = new JLabel(Session.getRole());
        role.setForeground(UiTheme.NAV_MUTED);
        role.setFont(UiTheme.font(Font.PLAIN,12));
        info.add(name);info.add(role);profile.add(info);
        rail.add(profile,BorderLayout.SOUTH);
        return rail;
    }

    private JPanel topBar() {
        JPanel header = new JPanel(new BorderLayout());
        header.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0,0,1,0,UiTheme.DIVIDER),
                BorderFactory.createEmptyBorder(15,26,15,20)));
        JPanel heading = new JPanel(new FlowLayout(FlowLayout.LEFT,0,4));
        section.setForeground(UiTheme.TEXT_MUTED);
        heading.add(section);
        title.setFont(UiTheme.titleFont(19,true));
        heading.add(title);
        header.add(heading,BorderLayout.WEST);
        JPanel tools = new JPanel(new FlowLayout(FlowLayout.RIGHT,6,0));
        date.setForeground(UiTheme.TEXT_MUTED);
        date.setBorder(BorderFactory.createEmptyBorder(0,0,0,12));
        tools.add(date);
        if (DatabaseConfigService.isAdmin(Session.getCurrentUser())) {
            tools.add(action("数据库配置", () -> AccountDialog.configure(this)));
        }
        tools.add(action("修改密码", () -> AccountDialog.changePassword(this,this::logout)));
        tools.add(action("退出登录",this::logout));
        header.add(tools,BorderLayout.EAST);
        return header;
    }

    private JButton action(String text, Runnable task) {
        JButton button = new JButton(text,new Glyph(text,17));
        button.setIconTextGap(7);
        button.putClientProperty("JButton.buttonType","toolBarButton");
        button.setFont(UiTheme.font(Font.PLAIN,13));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.addActionListener(e -> task.run());
        return button;
    }

    private void showModule(MenuItem item) {
        JToggleButton link = links.get(item.name);
        link.setSelected(true);
        link.scrollRectToVisible(new Rectangle(link.getSize()));
        title.setText(item.name);
        section.setText(item.group + "    /    ");
        date.setText(LocalDate.now().format(DateTimeFormatter.ofPattern("M月d日  EEEE",Locale.CHINA)));
        // 只初始化访问过的模块，避免登录时为其他菜单提前查库。
        if (link.getClientProperty("loaded") == null) {
            if (OVERVIEW.equals(item.name)) {
                overview = new OverviewPanel(name -> links.get(name).doClick(0));
                pages.add(overview,item.name);
            } else {
                pages.add(UiTheme.workspace(createPanel(item.name)),item.name);
            }
            link.putClientProperty("loaded",true);
        }
        cards.show(pages,item.name);
        if (OVERVIEW.equals(item.name)) overview.refresh();
    }

    private void logout() {
        Session.clear();
        new LoginFrame().setVisible(true);
        dispose();
    }

    /**
     * 按角色生成菜单项，分组顺序与权限矩阵一致。
     */
    private static List<MenuItem> buildMenu(String role) {
        List<MenuItem> items = new ArrayList<>();
        if (ROLE_ADMIN.equals(role)) {
            addGroup(items, "工作台", "门诊概览");
            addGroup(items, "基础资料", "患者管理", "科室管理", "医生管理", "用户管理");
            addGroup(items, "排班号源", "排班管理", "排班查询");
            addGroup(items, "挂号收费", "挂号", "退号", "收费", "日结汇总");
            addGroup(items, "医生工作", "今日挂号", "就诊确认");
            addGroup(items, "统计报表", "挂号量统计", "号源使用率", "退号率", "收入统计");
        } else if (ROLE_REGISTRAR.equals(role)) {
            addGroup(items, "基础资料", "患者管理");
            addGroup(items, "挂号收费", "挂号", "退号", "收费", "日结汇总");
        } else if (ROLE_DOCTOR.equals(role)) {
            addGroup(items, "医生工作", "今日挂号", "就诊确认");
        }
        return items;
    }

    private static void addGroup(List<MenuItem> items, String group, String... names) {
        for (String name : names) {
            items.add(new MenuItem(group, name));
        }
    }

    /**
     * 模块面板工厂：按菜单名返回对应业务面板，未接入的落到占位面板。
     */
    private JPanel createPanel(String name) {
        switch (name) {
            // A · 排班号源
            case "排班管理": return new SchedulePanel();
            case "排班查询": return new ScheduleQueryPanel();

            // B · 挂号收费
            case "挂号": return new RegisterPanel();
            case "退号": return new RefundPanel();
            case "收费": return new ChargePanel();
            case "日结汇总": return new DailySummaryPanel();

            // C · 医生工作与统计报表
            case "今日挂号": return new DoctorWorkPanel();
            case "就诊确认": return new VisitPanel();
            case "挂号量统计": return new StatPanel(0);
            case "号源使用率": return new StatPanel(1);
            case "退号率": return new StatPanel(2);
            case "收入统计": return new StatPanel(3);

            // D · 基础资料
            case "患者管理": return new PatientPanel();
            case "科室管理": return new DeptPanel();
            case "医生管理": return new DoctorPanel();
            case "用户管理": return new UserPanel();

            default:
                return new PlaceholderPanel(name);
        }
    }

}

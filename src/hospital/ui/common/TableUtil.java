package hospital.ui.common;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableCellRenderer;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.math.BigDecimal;
import java.util.List;

/**
 * 现代 SaaS 数据表格：
 * - 自动为「患者 / 姓名 / 医生」列绘制柔色首字圆形头像（告别呆板原生 Swing 表格）；
 * - 带状态圆点的浅底胶囊标签；
 * - 丝滑鼠标悬停行高亮、等宽数字右对齐、浅雾蓝表头。
 */
public final class TableUtil {

    private static final int CELL_PADDING = 12;
    private static final String PROP_EMPTY_TEXT = "hospital.table.emptyText";
    private static final String[] NUMERIC_KEYWORDS = {"数", "量", "额", "率", "人次", "笔数", "费用", "挂号费", "剩余", "可挂", "已挂", "停用", "（元）"};
    private static final Color[][] AVATAR_PALETTE = {
            {new Color(0x2563EB), new Color(0xDBEAFE)},
            {new Color(0x059669), new Color(0xD1FAE5)},
            {new Color(0x7C3AED), new Color(0xEDE9FE)},
            {new Color(0x0284C7), new Color(0xE0F2FE)},
            {new Color(0xD97706), new Color(0xFEF3C7)},
            {new Color(0xDB2777), new Color(0xFCE7F3)}
    };

    private TableUtil() {
    }

    public static JTable createReadOnlyTable(String[] columnNames) {
        final String[] names = columnNames == null ? new String[0] : columnNames.clone();
        DefaultTableModel model = new DefaultTableModel(names, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }

            @Override
            public Class<?> getColumnClass(int columnIndex) {
                for (int r = 0; r < getRowCount(); r++) {
                    Object val = getValueAt(r, columnIndex);
                    if (val != null) {
                        if (val instanceof Integer) return Integer.class;
                        if (val instanceof Long) return Long.class;
                        if (val instanceof BigDecimal) return BigDecimal.class;
                        if (val instanceof Double) return Double.class;
                        return String.class;
                    }
                }
                return Object.class;
            }
        };

        final int[] hoveredRow = {-1};
        JTable table = new JTable(model) {
            private final PillLabel pill = new PillLabel();
            private final AvatarCell avatarCell = new AvatarCell();

            @Override
            protected void paintComponent(Graphics graphics) {
                super.paintComponent(graphics);
                if (getRowCount() == 0) {
                    Graphics2D g = (Graphics2D) graphics.create();
                    g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    Object custom = getClientProperty(PROP_EMPTY_TEXT);
                    String message = custom instanceof String s && !s.isBlank() ? s : "暂无符合条件的记录";
                    g.setFont(UiTheme.font(Font.PLAIN, 13));
                    g.setColor(UiTheme.TEXT_TERTIARY);
                    int y = Math.min(getHeight() / 2, 90);
                    g.drawString(message, (getWidth() - g.getFontMetrics().stringWidth(message)) / 2, y);
                    g.dispose();
                }
            }

            @Override
            public Component prepareRenderer(TableCellRenderer renderer, int row, int column) {
                Component cell = super.prepareRenderer(renderer, row, column);
                Color bg = isRowSelected(row) ? UiTheme.primarySoft()
                        : (row == hoveredRow[0] ? UiTheme.hoverRow() : UiTheme.surface());
                cell.setBackground(bg);
                if (isRowSelected(row)) {
                    cell.setForeground(UiTheme.textPrimary());
                }
                int modelColumn = convertColumnIndexToModel(column);
                String heading = modelColumn >= 0 ? getModel().getColumnName(modelColumn) : "";
                if (heading != null && heading.contains("状态")) {
                    Object raw = getValueAt(row, column);
                    String status = raw == null ? "—" : String.valueOf(raw);
                    Color[] colors = UiTheme.statusColors(status);
                    pill.setBackground(bg);
                    pill.fg = colors[0];
                    pill.fill = colors[1];
                    pill.setText(status);
                    pill.dash = "—".equals(status);
                    return pill;
                }
                if (heading != null && (heading.equals("患者") || heading.equals("姓名") || heading.equals("患者姓名"))) {
                    Object raw = getValueAt(row, column);
                    String name = raw == null ? "" : String.valueOf(raw).trim();
                    if (!name.isEmpty() && !name.equals("—")) {
                        avatarCell.setBackground(bg);
                        avatarCell.setPerson(name);
                        return avatarCell;
                    }
                }
                if (cell instanceof JLabel label) {
                    boolean numeric = isNumericColumn(heading);
                    label.setHorizontalAlignment(numeric ? SwingConstants.RIGHT : SwingConstants.LEFT);
                    label.setFont(numeric ? UiTheme.numberFont(13, false) : UiTheme.font(Font.PLAIN, 13));
                    if (!isRowSelected(row) && label.getForeground() != null
                            && label.getForeground().equals(getForeground())) {
                        label.setForeground(UiTheme.textPrimary());
                    }
                    label.setBorder(BorderFactory.createEmptyBorder(0, CELL_PADDING, 0, CELL_PADDING));
                }
                return cell;
            }
        };

        table.addMouseMotionListener(new MouseMotionAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                int r = table.rowAtPoint(e.getPoint());
                if (r != hoveredRow[0]) {
                    hoveredRow[0] = r;
                    table.repaint();
                }
            }
        });
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseExited(MouseEvent e) {
                if (hoveredRow[0] != -1) {
                    hoveredRow[0] = -1;
                    table.repaint();
                }
            }
        });

        table.setRowHeight(UiTheme.ROW_HEIGHT);
        table.setFont(UiTheme.font(Font.PLAIN, 13));
        table.setForeground(UiTheme.TEXT_PRIMARY);
        table.setBackground(UiTheme.SURFACE);
        table.setSelectionBackground(UiTheme.PRIMARY_SOFT);
        table.setSelectionForeground(UiTheme.TEXT_PRIMARY);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowSelectionAllowed(true);
        table.setColumnSelectionAllowed(false);
        table.setShowHorizontalLines(true);
        table.setShowVerticalLines(false);
        table.setGridColor(UiTheme.DIVIDER);
        table.setIntercellSpacing(new Dimension(0, 1));
        table.setAutoCreateRowSorter(true);
        table.setFillsViewportHeight(true);

        JTableHeader header = table.getTableHeader();
        header.setPreferredSize(new Dimension(0, UiTheme.HEADER_HEIGHT));
        header.setDefaultRenderer(new HeaderRenderer());
        header.setBackground(UiTheme.TABLE_HEADER_BG);
        header.setReorderingAllowed(false);
        return table;
    }

    public static void setEmptyText(JTable table, String text) {
        if (table != null) {
            table.putClientProperty(PROP_EMPTY_TEXT, text);
            table.repaint();
        }
    }

    public static void clearRows(JTable table) {
        model(table).setRowCount(0);
    }

    public static void addRow(JTable table, Object[] values) {
        model(table).addRow(values == null ? new Object[0] : values);
    }

    public static void fillRows(JTable table, List<Object[]> rows) {
        clearRows(table);
        if (rows == null) return;
        DefaultTableModel model = model(table);
        for (Object[] row : rows) {
            if (row != null) model.addRow(row);
        }
    }

    public static int getSelectedRowModelIndex(JTable table) {
        if (table == null) return -1;
        int viewRow = table.getSelectedRow();
        return viewRow < 0 ? -1 : table.convertRowIndexToModel(viewRow);
    }

    static boolean isNumericColumn(String columnName) {
        if (columnName == null || columnName.contains("状态") || columnName.contains("单号")
                || columnName.contains("编号") || columnName.contains("号码")) {
            return false;
        }
        for (String keyword : NUMERIC_KEYWORDS) {
            if (columnName.contains(keyword)) return true;
        }
        return false;
    }

    private static DefaultTableModel model(JTable table) {
        if (table == null || !(table.getModel() instanceof DefaultTableModel)) {
            throw new IllegalArgumentException("表格必须由 TableUtil.createReadOnlyTable 创建");
        }
        return (DefaultTableModel) table.getModel();
    }

    /** 患者/姓名列带柔色圆形首字头像。 */
    private static final class AvatarCell extends JLabel {
        private String person = "";
        private Color fg = AVATAR_PALETTE[0][0];
        private Color circleBg = AVATAR_PALETTE[0][1];

        AvatarCell() {
            setOpaque(false);
        }

        void setPerson(String name) {
            this.person = name;
            int idx = Math.abs(name.hashCode()) % AVATAR_PALETTE.length;
            this.fg = AVATAR_PALETTE[idx][0];
            this.circleBg = AVATAR_PALETTE[idx][1];
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(getBackground());
            g.fillRect(0, 0, getWidth(), getHeight());

            int d = 26;
            int ax = CELL_PADDING;
            int ay = (getHeight() - d) / 2;
            g.setColor(circleBg);
            g.fillOval(ax, ay, d, d);
            String initial = person.isEmpty() ? "?" : person.substring(0, 1);
            g.setFont(UiTheme.titleFont(12, true));
            g.setColor(fg);
            FontMetrics fm = g.getFontMetrics();
            g.drawString(initial, ax + (d - fm.stringWidth(initial)) / 2,
                    ay + (d + fm.getAscent() - fm.getDescent()) / 2);

            g.setFont(UiTheme.titleFont(13, false));
            g.setColor(UiTheme.textPrimary());
            FontMetrics nfm = g.getFontMetrics();
            g.drawString(person, ax + d + 9, (getHeight() + nfm.getAscent() - nfm.getDescent()) / 2);
            g.dispose();
        }
    }

    /** 带状态小圆点的柔和胶囊徽章。 */
    private static final class PillLabel extends JLabel {
        Color fg = UiTheme.TEXT_MUTED;
        Color fill = UiTheme.TABLE_HEADER_BG;
        boolean dash;

        PillLabel() {
            setOpaque(false);
            setFont(UiTheme.titleFont(12, true));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(getBackground());
            g.fillRect(0, 0, getWidth(), getHeight());
            g.setFont(getFont());
            String text = getText() == null ? "" : getText();
            int textW = g.getFontMetrics().stringWidth(text);
            int x = CELL_PADDING;
            int baseline = (getHeight() + g.getFontMetrics().getAscent() - g.getFontMetrics().getDescent()) / 2;
            if (dash) {
                g.setColor(UiTheme.TEXT_TERTIARY);
                g.drawString(text, x, baseline);
            } else {
                int h = 24;
                int w = textW + 26;
                int y = (getHeight() - h) / 2;
                g.setColor(fill);
                g.fillRoundRect(x, y, w, h, h, h);
                g.setColor(fg);
                g.fillOval(x + 9, y + (h - 6) / 2, 6, 6);
                g.drawString(text, x + 19, baseline);
            }
            g.dispose();
        }
    }

    private static final class HeaderRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                       boolean hasFocus, int row, int column) {
            super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            setOpaque(true);
            setHorizontalAlignment(isNumericColumn(String.valueOf(value)) ? SwingConstants.RIGHT : SwingConstants.LEFT);
            setFont(UiTheme.titleFont(12, true));
            setBackground(UiTheme.tableHeaderBg());
            setForeground(UiTheme.textMuted());
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, UiTheme.borderColor()),
                    BorderFactory.createEmptyBorder(0, CELL_PADDING, 0, CELL_PADDING)));
            return this;
        }
    }
}

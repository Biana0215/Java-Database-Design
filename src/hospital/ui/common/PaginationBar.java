package hospital.ui.common;

import hospital.entity.PageResult;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.util.function.BiConsumer;

/**
 * 简洁中文分页栏：展示总条数、当前区间、每页条数切换及首/上/下/末页导航。
 */
public final class PaginationBar extends JPanel {

    private static final Integer[] PAGE_SIZES = {20, 50, 100};

    private final JLabel infoLabel = new JLabel("共 0 条记录");
    private final JComboBox<Integer> sizeCombo = new JComboBox<>(PAGE_SIZES);
    private final JButton firstButton = new JButton("首页");
    private final JButton prevButton = new JButton("上一页");
    private final JLabel pageLabel = new JLabel("第 1 / 1 页");
    private final JButton nextButton = new JButton("下一页");
    private final JButton lastButton = new JButton("末页");

    private int currentPage = 1;
    private int totalPages = 1;
    private int pageSize;
    private boolean updating;
    private boolean loading;
    private final BiConsumer<Integer, Integer> onPageChange;

    public PaginationBar(int defaultPageSize, BiConsumer<Integer, Integer> onPageChange) {
        super(new BorderLayout(8, 0));
        this.pageSize = defaultPageSize;
        this.onPageChange = onPageChange;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(4, 2, 0, 2));

        infoLabel.setForeground(UiTheme.TEXT_MUTED);
        infoLabel.setFont(UiTheme.font(Font.PLAIN, 13));
        add(infoLabel, BorderLayout.WEST);

        JPanel nav = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        nav.setOpaque(false);
        sizeCombo.setSelectedItem(defaultPageSize);
        if (sizeCombo.getSelectedItem() == null) {
            sizeCombo.addItem(defaultPageSize);
            sizeCombo.setSelectedItem(defaultPageSize);
        }
        sizeCombo.setPreferredSize(new Dimension(70, 30));
        sizeCombo.setToolTipText("每页显示条数");

        for (JButton b : new JButton[]{firstButton, prevButton, nextButton, lastButton}) {
            b.setFont(UiTheme.font(Font.PLAIN, 13));
            b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }

        pageLabel.setForeground(UiTheme.TEXT_PRIMARY);
        pageLabel.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));

        nav.add(new JLabel("每页"));
        nav.add(sizeCombo);
        nav.add(new JLabel("条"));
        nav.add(firstButton);
        nav.add(prevButton);
        nav.add(pageLabel);
        nav.add(nextButton);
        nav.add(lastButton);
        add(nav, BorderLayout.EAST);

        firstButton.addActionListener(e -> goTo(1));
        prevButton.addActionListener(e -> goTo(Math.max(1, currentPage - 1)));
        nextButton.addActionListener(e -> goTo(Math.min(totalPages, currentPage + 1)));
        lastButton.addActionListener(e -> goTo(totalPages));
        sizeCombo.addActionListener(e -> {
            if (!updating && sizeCombo.getSelectedItem() instanceof Integer size) {
                this.pageSize = size;
                goTo(1);
            }
        });
        refreshButtons();
    }

    public int getCurrentPage() {
        return currentPage;
    }

    public int getPageSize() {
        return pageSize;
    }

    public void resetToFirstPage() {
        this.currentPage = 1;
    }

    public void setLoading(boolean loading, String text) {
        this.loading = loading;
        if (loading && text != null) {
            infoLabel.setText(text);
        }
        refreshButtons();
    }

    public void update(PageResult<?> page) {
        this.loading = false;
        this.updating = true;
        try {
            if (page == null) {
                this.currentPage = 1;
                this.totalPages = 1;
                infoLabel.setText("共 0 条记录");
                pageLabel.setText("第 1 / 1 页");
            } else {
                this.currentPage = page.page();
                this.totalPages = page.totalPages();
                this.pageSize = page.pageSize();
                if (page.totalCount() == 0) {
                    infoLabel.setText("共 0 条符合条件的记录");
                } else {
                    infoLabel.setText("共 " + page.totalCount() + " 条记录（第 "
                            + page.fromRow() + "–" + page.toRow() + " 条）");
                }
                pageLabel.setText("第 " + currentPage + " / " + totalPages + " 页");
            }
        } finally {
            this.updating = false;
        }
        refreshButtons();
    }

    public void setError(String message) {
        this.loading = false;
        infoLabel.setText(message == null || message.isBlank() ? "加载失败，请点击查询重试" : message);
        refreshButtons();
    }

    private void goTo(int page) {
        this.currentPage = page;
        if (onPageChange != null) {
            onPageChange.accept(currentPage, pageSize);
        }
    }

    private void refreshButtons() {
        boolean enabled = !loading;
        sizeCombo.setEnabled(enabled);
        firstButton.setEnabled(enabled && currentPage > 1);
        prevButton.setEnabled(enabled && currentPage > 1);
        nextButton.setEnabled(enabled && currentPage < totalPages);
        lastButton.setEnabled(enabled && currentPage < totalPages);
    }
}

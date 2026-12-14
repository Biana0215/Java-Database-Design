package hospital.ui.common;

import javax.swing.JFileChooser;
import javax.swing.JTable;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.Component;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * 表格数据导出为 UTF-8（含 BOM）CSV，方便直接在 Excel 中无乱码打开。
 */
public final class CsvExporter {

    private CsvExporter() {
    }

    public static void exportTable(Component parent, JTable table, String defaultBaseName) {
        if (table == null || table.getRowCount() == 0) {
            UiUtil.warn(parent, "当前表格没有可导出的数据");
            return;
        }
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("导出 CSV 报表");
        chooser.setFileFilter(new FileNameExtensionFilter("CSV 文件 (*.csv)", "csv"));
        chooser.setSelectedFile(new File(defaultBaseName + ".csv"));
        if (chooser.showSaveDialog(parent) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File target = chooser.getSelectedFile();
        if (!target.getName().toLowerCase().endsWith(".csv")) {
            target = new File(target.getParentFile(), target.getName() + ".csv");
        }
        if (target.exists() && !UiUtil.confirm(parent, "文件已存在，是否覆盖？\n" + target.getName())) {
            return;
        }

        try (var out = new BufferedOutputStream(Files.newOutputStream(target.toPath()));
             Writer writer = new OutputStreamWriter(out, StandardCharsets.UTF_8)) {
            // 写入 UTF-8 BOM，确保 Windows Excel 直接识别中文
            out.write(0xEF);
            out.write(0xBB);
            out.write(0xBF);

            int cols = table.getColumnCount();
            for (int c = 0; c < cols; c++) {
                if (c > 0) {
                    writer.write(',');
                }
                writer.write(escape(table.getColumnName(c)));
            }
            writer.write("\r\n");

            int rows = table.getRowCount();
            for (int r = 0; r < rows; r++) {
                for (int c = 0; c < cols; c++) {
                    if (c > 0) {
                        writer.write(',');
                    }
                    Object value = table.getValueAt(r, c);
                    writer.write(escape(value == null ? "" : value.toString()));
                }
                writer.write("\r\n");
            }
            writer.flush();
            UiUtil.info(parent, "导出成功：\n" + target.getAbsolutePath());
        } catch (IOException e) {
            UiUtil.error(parent, "导出失败：" + e.getMessage());
        }
    }

    private static String escape(String text) {
        if (text == null) {
            return "";
        }
        boolean quote = text.contains(",") || text.contains("\"") || text.contains("\n") || text.contains("\r");
        if (!quote) {
            return text;
        }
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }
}

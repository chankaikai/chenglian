package com.chenglian.scm.excel;

import com.chenglian.scm.common.BizException;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.temporal.Temporal;
import java.util.*;

/** Excel 读写工具。导出样式沿用 chenglian 仓库：中文表头、首行冻结、列宽自适应，另加表头底色和筛选。 */
public final class ExcelKit {
    public static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    public static final int MAX_EXPORT_ROWS = 50000;
    public static final int MAX_IMPORT_ROWS = 2000;

    private ExcelKit() {
    }

    /** 防公式注入：以 = + - @ 开头的文本前加单引号，Excel 就不会当公式执行 */
    public static String safe(String s) {
        if (s == null || s.isEmpty()) {
            return s;
        }
        char c = s.charAt(0);
        return (c == '=' || c == '+' || c == '-' || c == '@' || c == '\t' || c == '\r') ? "'" + s : s;
    }

    public static void write(HttpServletResponse resp, String fileName, String sheetName, List<String> headers,
                             List<List<Object>> rows) throws IOException {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet(sheetName);
            Palette pal = paletteOf(sheetName);
            CellStyle head = headStyle(wb, pal);
            CellStyle[] text = {bodyStyle(wb, pal, false, false), bodyStyle(wb, pal, true, false)};
            CellStyle[] num = {bodyStyle(wb, pal, false, true), bodyStyle(wb, pal, true, true)};
            Row h = sheet.createRow(0);
            h.setHeightInPoints(28);
            for (int i = 0; i < headers.size(); i++) {
                Cell c = h.createCell(i);
                c.setCellValue(headers.get(i));
                c.setCellStyle(head);
            }
            int[] width = new int[headers.size()];
            for (int i = 0; i < headers.size(); i++) {
                width[i] = len(headers.get(i)) + 4;
            }
            int r = 1;
            for (List<Object> row : rows) {
                Row x = sheet.createRow(r);
                x.setHeightInPoints(20);
                int z = r % 2 == 0 ? 1 : 0;
                r++;
                for (int i = 0; i < headers.size(); i++) {
                    Object v = i < row.size() ? row.get(i) : null;
                    if (v == null) {
                        x.createCell(i).setCellStyle(text[z]); // 空单元格也带底色和边框，整张表才整齐
                        continue;
                    }
                    Cell c = x.createCell(i);
                    if (v instanceof Number n && !(v instanceof Boolean)) {
                        c.setCellValue(new BigDecimal(n.toString()).doubleValue());
                        c.setCellStyle(num[z]);
                        width[i] = Math.max(width[i], 12);
                    } else {
                        String s = safe(v instanceof Temporal ? v.toString().replace('T', ' ') : String.valueOf(v));
                        c.setCellValue(s);
                        c.setCellStyle(text[z]);
                        width[i] = Math.max(width[i], Math.min(len(s) + 2, 60));
                    }
                }
            }
            for (int i = 0; i < headers.size(); i++) {
                sheet.setColumnWidth(i, Math.min(width[i], 60) * 256);
            }
            sheet.createFreezePane(0, 1);
            if (!headers.isEmpty()) {
                sheet.setAutoFilter(new CellRangeAddress(0, 0, 0, headers.size() - 1));
            }
            send(resp, fileName);
            wb.write(resp.getOutputStream());
        }
    }

    /** 导入模板：第一页表头（必填列带 * ）和一行示例，第二页是填写说明 */
    public static void writeTemplate(HttpServletResponse resp, String fileName, String sheetName, List<String> headers,
                                     List<String> example, List<String[]> notes) throws IOException {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet(sheetName);
            Palette pal = paletteOf(sheetName);
            CellStyle head = headStyle(wb, pal);
            XSSFCellStyle ex = bodyStyle(wb, pal, true, false);
            XSSFFont f = (XSSFFont) wb.createFont();
            f.setColor(rgb(pal.accent()));
            f.setItalic(true);
            ex.setFont(f);
            Row h = sheet.createRow(0);
            h.setHeightInPoints(30);
            Row e = sheet.createRow(1);
            e.setHeightInPoints(22);
            for (int i = 0; i < headers.size(); i++) {
                Cell c = h.createCell(i);
                c.setCellValue(headers.get(i));
                c.setCellStyle(head);
                Cell d = e.createCell(i);
                d.setCellValue(i < example.size() ? example.get(i) : "");
                d.setCellStyle(ex);
                sheet.setColumnWidth(i, Math.max(len(headers.get(i)) + 6, 18) * 256);
            }
            sheet.createFreezePane(0, 1);
            if (!headers.isEmpty()) {
                sheet.setAutoFilter(new CellRangeAddress(0, 0, 0, headers.size() - 1)); // 模板也带筛选，方便整理数据
            }
            Sheet help = wb.createSheet("填写说明");
            XSSFCellStyle noteCell = base(wb, true);
            noteCell.setAlignment(HorizontalAlignment.LEFT);
            XSSFCellStyle nameCell = bodyStyle(wb, pal, true, false);
            XSSFFont bold = (XSSFFont) wb.createFont();
            bold.setBold(true);
            bold.setColor(rgb(pal.head()));
            nameCell.setFont(bold);
            Row hr = help.createRow(0);
            hr.setHeightInPoints(28);
            hr.createCell(0).setCellValue("列名");
            hr.createCell(1).setCellValue("说明");
            hr.getCell(0).setCellStyle(head);
            hr.getCell(1).setCellStyle(head);
            int r = 1;
            for (String[] n : notes) {
                Row x = help.createRow(r++);
                x.setHeightInPoints(22);
                Cell a = x.createCell(0);
                a.setCellValue(n[0]);
                a.setCellStyle(nameCell);
                Cell b = x.createCell(1);
                b.setCellValue(n[1]);
                b.setCellStyle(noteCell);
            }
            help.createRow(r + 1).createCell(0).setCellValue("第 2 行彩色斜体为示例，导入前请删除；带 * 的列必填；一次最多导入 " + MAX_IMPORT_ROWS + " 行。");
            help.setColumnWidth(0, 22 * 256);
            help.setColumnWidth(1, 90 * 256);
            send(resp, fileName);
            wb.write(resp.getOutputStream());
        }
    }

    /** 读取第一页：首行为表头（末尾的 * 会去掉），返回每行 列名→文本，同时带 _row 行号 */
    public static List<Map<String, String>> read(InputStream in) {
        try (Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = wb.getSheetAt(0);
            DataFormatter fmt = new DataFormatter();
            Row h = sheet.getRow(0);
            if (h == null) {
                throw new BizException("文件里没有表头，请使用系统提供的模板");
            }
            List<String> heads = new ArrayList<>();
            for (int i = 0; i < h.getLastCellNum(); i++) {
                String s = fmt.formatCellValue(h.getCell(i)).trim().replaceAll("\\*$", "").trim();
                heads.add(s);
            }
            List<Map<String, String>> out = new ArrayList<>();
            for (int r = 1; r <= sheet.getLastRowNum(); r++) {
                Row x = sheet.getRow(r);
                if (x == null) {
                    continue;
                }
                Map<String, String> m = new LinkedHashMap<>();
                boolean any = false;
                for (int i = 0; i < heads.size(); i++) {
                    Cell c = x.getCell(i);
                    String v = c == null ? "" : fmt.formatCellValue(c).trim();
                    if (!v.isEmpty()) {
                        any = true;
                    }
                    m.put(heads.get(i), v);
                }
                if (!any) {
                    continue;
                }
                m.put("_row", String.valueOf(r + 1));
                out.add(m);
                if (out.size() > MAX_IMPORT_ROWS) {
                    throw new BizException("一次最多导入 " + MAX_IMPORT_ROWS + " 行，请分批");
                }
            }
            return out;
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException("无法读取文件，请上传 .xlsx 格式的模板文件");
        }
    }

    /** 配色：表头深色 + 隔行浅色 + 示例行强调色。按数据集名称取色，不同数据导出/模板的颜色不同。 */
    private record Palette(String head, String stripe, String accent) {
    }

    private static final Palette[] PALETTES = {
            new Palette("4F46E5", "EEF2FF", "4338CA"), // 靛蓝
            new Palette("0F766E", "F0FDFA", "0D9488"), // 青绿
            new Palette("BE123C", "FFF1F2", "E11D48"), // 玫红
            new Palette("B45309", "FFFBEB", "D97706"), // 琥珀
            new Palette("0369A1", "F0F9FF", "0284C7"), // 天蓝
            new Palette("7E22CE", "FAF5FF", "9333EA"), // 紫
            new Palette("047857", "ECFDF5", "059669"), // 翠绿
            new Palette("334155", "F8FAFC", "475569"), // 石板灰
            new Palette("C2410C", "FFF7ED", "EA580C"), // 橙
            new Palette("A21CAF", "FDF4FF", "C026D3"), // 品红
            new Palette("0E7490", "ECFEFF", "0891B2"), // 青
            new Palette("4D7C0F", "F7FEE7", "65A30D"), // 草绿
    };

    private static Palette paletteOf(String seed) {
        return PALETTES[Math.floorMod(seed == null ? 0 : seed.hashCode(), PALETTES.length)];
    }

    private static XSSFColor rgb(String hex) {
        return new XSSFColor(new byte[]{(byte) Integer.parseInt(hex.substring(0, 2), 16), (byte) Integer.parseInt(hex.substring(2, 4), 16),
                (byte) Integer.parseInt(hex.substring(4, 6), 16)}, null);
    }

    private static XSSFCellStyle base(Workbook wb, boolean wrap) {
        XSSFCellStyle s = (XSSFCellStyle) wb.createCellStyle();
        s.setAlignment(HorizontalAlignment.CENTER);
        s.setVerticalAlignment(VerticalAlignment.CENTER);
        s.setWrapText(wrap);
        s.setBorderBottom(BorderStyle.THIN);
        s.setBorderTop(BorderStyle.THIN);
        s.setBorderLeft(BorderStyle.THIN);
        s.setBorderRight(BorderStyle.THIN);
        XSSFColor line = rgb("E2E8F0");
        s.setBottomBorderColor(line);
        s.setTopBorderColor(line);
        s.setLeftBorderColor(line);
        s.setRightBorderColor(line);
        return s;
    }

    private static XSSFCellStyle headStyle(Workbook wb, Palette p) {
        XSSFCellStyle s = base(wb, true);
        XSSFFont f = (XSSFFont) wb.createFont();
        f.setBold(true);
        f.setFontHeightInPoints((short) 11);
        f.setColor(rgb("FFFFFF"));
        s.setFont(f);
        s.setFillForegroundColor(rgb(p.head()));
        s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        return s;
    }

    /** 数据行样式：水平居中；stripe=true 为隔行底色；number=true 带千分位 */
    private static XSSFCellStyle bodyStyle(Workbook wb, Palette p, boolean stripe, boolean number) {
        XSSFCellStyle s = base(wb, false);
        if (stripe) {
            s.setFillForegroundColor(rgb(p.stripe()));
            s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        }
        if (number) {
            s.setDataFormat(wb.createDataFormat().getFormat("#,##0.00###"));
        }
        return s;
    }

    private static int len(String s) {
        int n = 0;
        for (char c : s.toCharArray()) {
            n += c > 255 ? 2 : 1;
        }
        return n;
    }

    private static void send(HttpServletResponse resp, String fileName) {
        resp.setContentType(XLSX);
        resp.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20"));
    }
}

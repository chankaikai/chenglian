package com.scm.service;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * 全系统统一的 Excel 版式：标题栏、导出信息行、深蓝表头、斑马纹、细边框、冻结表头、自动筛选、
 * 数值右对齐并带千分位、横向 A4 打印并带页脚。所有导出都经过这里，保证外观一致。
 */
public final class ExcelExporter {
  private ExcelExporter() {}

  public enum Kind { TEXT, INTEGER, DECIMAL, MONEY, DATETIME }

  public static final class Col {
    final String header; final String key; final int width; final Kind kind; final Map<String, String> labels;
    private Col(String header, String key, int width, Kind kind, Map<String, String> labels) { this.header = header; this.key = key; this.width = width; this.kind = kind; this.labels = labels; }
    public static Col text(String header, String key, int width) { return new Col(header, key, width, Kind.TEXT, null); }
    public static Col integer(String header, String key, int width) { return new Col(header, key, width, Kind.INTEGER, null); }
    public static Col decimal(String header, String key, int width) { return new Col(header, key, width, Kind.DECIMAL, null); }
    public static Col money(String header, String key, int width) { return new Col(header, key, width, Kind.MONEY, null); }
    public static Col time(String header, String key, int width) { return new Col(header, key, width, Kind.DATETIME, null); }
    /** 把编码值翻译成中文标签，例如 1→启用。 */
    public static Col label(String header, String key, int width, Map<String, String> labels) { return new Col(header, key, width, Kind.TEXT, labels); }
  }

  public static final Map<String, String> ENABLED = Map.of("1", "启用", "0", "停用");
  public static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

  /** 配色主题：标题栏、表头、斑马纹、信息行四个颜色（RGB）。默认沿用报表中心的深蓝，基础资料各用一种颜色便于区分。 */
  public record Theme(int title, int head, int band, int soft) {
    public static final Theme NAVY = new Theme(0x1F3A6E, 0x2F549E, 0xF3F6FC, 0xE8EEFA);
    public static final Theme INDIGO = new Theme(0x3B3F9E, 0x5560C8, 0xF3F4FD, 0xE6E8FA);
    public static final Theme GREEN = new Theme(0x1B6B4F, 0x2E9170, 0xF1FAF6, 0xDFF3EA);
    public static final Theme ORANGE = new Theme(0xA9531A, 0xD9792B, 0xFFF7EE, 0xFDE9D3);
    public static final Theme PURPLE = new Theme(0x5B3A9E, 0x7E5CC8, 0xF7F3FD, 0xEAE1FA);
    public static final Theme TEAL = new Theme(0x14707A, 0x24A0AC, 0xF0FAFB, 0xD9F1F3);
  }
  private static XSSFColor rgb(int v) { return rgb((v >> 16) & 0xFF, (v >> 8) & 0xFF, v & 0xFF); }

  public static byte[] build(String title, String sheetName, List<Col> cols, List<Map<String, Object>> rows, String exportedBy) { return build(title, sheetName, cols, rows, exportedBy, Theme.NAVY); }

  public static byte[] build(String title, String sheetName, List<Col> cols, List<Map<String, Object>> rows, String exportedBy, Theme theme) {
    try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      Sheet sheet = wb.createSheet(sheetName);
      int last = Math.max(cols.size() - 1, 0);
      XSSFColor navy = rgb(theme.title()), band = rgb(theme.band()), line = rgb(0xC9, 0xD3, 0xE6), soft = rgb(theme.soft());

      XSSFFont titleFont = font(wb, 16, true, rgb(255, 255, 255)), infoFont = font(wb, 10, false, rgb(0x55, 0x60, 0x7A)), headFont = font(wb, 11, true, rgb(255, 255, 255)), bodyFont = font(wb, 10, false, rgb(0x22, 0x2B, 0x45));

      XSSFCellStyle titleStyle = base(wb, navy, titleFont, HorizontalAlignment.LEFT, false, line);
      titleStyle.setIndention((short) 1);
      XSSFCellStyle infoStyle = base(wb, soft, infoFont, HorizontalAlignment.LEFT, false, line);
      infoStyle.setIndention((short) 1);
      XSSFCellStyle headStyle = base(wb, rgb(theme.head()), headFont, HorizontalAlignment.CENTER, true, line);

      Row titleRow = sheet.createRow(0); titleRow.setHeightInPoints(34);
      Row infoRow = sheet.createRow(1); infoRow.setHeightInPoints(22);
      for (int c = 0; c <= last; c++) { titleRow.createCell(c).setCellStyle(titleStyle); infoRow.createCell(c).setCellStyle(infoStyle); }
      titleRow.getCell(0).setCellValue(title);
      infoRow.getCell(0).setCellValue("导出时间 " + LocalDateTime.now().format(TS) + "　　导出人 " + (exportedBy == null ? "" : exportedBy) + "　　共 " + rows.size() + " 条记录");
      if (last > 0) { sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, last)); sheet.addMergedRegion(new CellRangeAddress(1, 1, 0, last)); }

      Row head = sheet.createRow(2); head.setHeightInPoints(26);
      for (int c = 0; c < cols.size(); c++) { Cell cell = head.createCell(c); cell.setCellValue(cols.get(c).header); cell.setCellStyle(headStyle); sheet.setColumnWidth(c, Math.min(cols.get(c).width, 60) * 256 + 512); }

      DataFormat fmt = wb.createDataFormat();
      XSSFCellStyle[][] styles = new XSSFCellStyle[2][Kind.values().length];
      for (int zebra = 0; zebra < 2; zebra++) for (Kind k : Kind.values()) {
        XSSFCellStyle st = base(wb, zebra == 1 ? band : rgb(255, 255, 255), bodyFont, k == Kind.TEXT || k == Kind.DATETIME ? HorizontalAlignment.LEFT : HorizontalAlignment.RIGHT, k == Kind.TEXT, line);
        if (k == Kind.INTEGER) st.setDataFormat(fmt.getFormat("#,##0"));
        if (k == Kind.DECIMAL) st.setDataFormat(fmt.getFormat("#,##0.###"));
        if (k == Kind.MONEY) st.setDataFormat(fmt.getFormat("#,##0.00"));
        if (k == Kind.TEXT || k == Kind.DATETIME) st.setIndention((short) 1);
        styles[zebra][k.ordinal()] = st;
      }
      int r = 3;
      for (Map<String, Object> row : rows) {
        Row x = sheet.createRow(r); x.setHeightInPoints(20);
        int zebra = (r - 3) % 2;
        for (int c = 0; c < cols.size(); c++) {
          Col col = cols.get(c); Cell cell = x.createCell(c); Object v = row.get(col.key);
          cell.setCellStyle(styles[zebra][col.kind.ordinal()]);
          if (v == null) continue;
          switch (col.kind) {
            case INTEGER, DECIMAL, MONEY -> { try { cell.setCellValue(new BigDecimal(String.valueOf(v)).doubleValue()); } catch (NumberFormatException e) { cell.setCellValue(String.valueOf(v)); } }
            case DATETIME -> cell.setCellValue(time(v));
            default -> { String s = String.valueOf(v); cell.setCellValue(col.labels != null ? col.labels.getOrDefault(s, s) : s); }
          }
        }
        r++;
      }
      if (rows.isEmpty()) { Row x = sheet.createRow(3); Cell cell = x.createCell(0); cell.setCellValue("暂无符合条件的数据"); cell.setCellStyle(styles[0][Kind.TEXT.ordinal()]); if (last > 0) sheet.addMergedRegion(new CellRangeAddress(3, 3, 0, last)); }
      sheet.createFreezePane(0, 3);
      if (!cols.isEmpty()) sheet.setAutoFilter(new CellRangeAddress(2, Math.max(2, r - 1), 0, last));
      sheet.setDisplayGridlines(false);
      PrintSetup ps = sheet.getPrintSetup(); ps.setLandscape(true); ps.setPaperSize(PrintSetup.A4_PAPERSIZE); ps.setFitWidth((short) 1); ps.setFitHeight((short) 0);
      sheet.setFitToPage(true); sheet.setHorizontallyCenter(true);
      sheet.getFooter().setCenter("第 &P 页 / 共 &N 页"); sheet.getHeader().setRight("澄链供应链协同平台");
      wb.write(out);
      return out.toByteArray();
    } catch (java.io.IOException e) { throw new IllegalStateException("生成 Excel 失败", e); }
  }

  /** 操作日志专用版式：列顺序固定，短列居中，详情左对齐并自动换行，表头浅灰底加粗居中。 */
  public static byte[] buildAuditSheet(List<Map<String, Object>> rows) {
    try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      Sheet sheet = wb.createSheet("操作日志");
      XSSFColor line = rgb(0xC9, 0xD3, 0xE6);
      XSSFFont headFont = font(wb, 11, true, rgb(0x22, 0x2B, 0x45)), bodyFont = font(wb, 10, false, rgb(0x22, 0x2B, 0x45));
      XSSFCellStyle head = base(wb, rgb(0xEE, 0xEE, 0xEE), headFont, HorizontalAlignment.CENTER, true, line);
      XSSFCellStyle center = base(wb, rgb(255, 255, 255), bodyFont, HorizontalAlignment.CENTER, true, line);
      XSSFCellStyle left = base(wb, rgb(255, 255, 255), bodyFont, HorizontalAlignment.LEFT, true, line);
      String[] headers = { "时间", "操作人", "角色", "模块", "动作", "对象", "详情", "IP" };
      int[] widths = { 20, 14, 10, 14, 14, 12, 70, 16 };
      Row h = sheet.createRow(0); h.setHeightInPoints(24);
      for (int c = 0; c < headers.length; c++) { Cell cell = h.createCell(c); cell.setCellValue(headers[c]); cell.setCellStyle(head); sheet.setColumnWidth(c, widths[c] * 256 + 512); }
      DateTimeFormatter full = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
      int r = 1;
      for (Map<String, Object> row : rows) {
        Row x = sheet.createRow(r++);
        Object t = row.get("created_at");
        String time = t instanceof java.sql.Timestamp ts ? ts.toLocalDateTime().format(full) : t instanceof LocalDateTime ldt ? ldt.format(full) : String.valueOf(t == null ? "" : t).replace('T', ' ');
        String[] values = { time, str(row.get("operator_name")), str(row.get("role_label")), str(row.get("module_label")), str(row.get("action_label")), str(row.get("object")), str(row.get("detail")), str(row.get("ip")) };
        for (int c = 0; c < values.length; c++) { Cell cell = x.createCell(c); cell.setCellValue(values[c]); cell.setCellStyle(c == 6 ? left : center); }
      }
      sheet.createFreezePane(0, 1);
      wb.write(out);
      return out.toByteArray();
    } catch (java.io.IOException e) { throw new IllegalStateException("生成 Excel 失败", e); }
  }
  private static String str(Object o) { return o == null ? "" : String.valueOf(o); }

  private static String time(Object v) {
    if (v instanceof java.sql.Timestamp t) return t.toLocalDateTime().format(TS);
    if (v instanceof LocalDateTime t) return t.format(TS);
    String s = String.valueOf(v).replace('T', ' ');
    return s.length() > 16 ? s.substring(0, 16) : s;
  }
  private static XSSFColor rgb(int r, int g, int b) { return new XSSFColor(new byte[] { (byte) r, (byte) g, (byte) b }, null); }
  private static XSSFFont font(XSSFWorkbook wb, int size, boolean bold, XSSFColor color) { XSSFFont f = wb.createFont(); f.setFontName("微软雅黑"); f.setFontHeightInPoints((short) size); f.setBold(bold); f.setColor(color); return f; }
  private static XSSFCellStyle base(XSSFWorkbook wb, XSSFColor fill, XSSFFont font, HorizontalAlignment h, boolean wrap, XSSFColor border) {
    XSSFCellStyle st = wb.createCellStyle();
    st.setFillForegroundColor(fill); st.setFillPattern(FillPatternType.SOLID_FOREGROUND); st.setFont(font);
    st.setAlignment(h); st.setVerticalAlignment(VerticalAlignment.CENTER); st.setWrapText(wrap);
    st.setBorderTop(BorderStyle.THIN); st.setBorderBottom(BorderStyle.THIN); st.setBorderLeft(BorderStyle.THIN); st.setBorderRight(BorderStyle.THIN);
    st.setTopBorderColor(border); st.setBottomBorderColor(border); st.setLeftBorderColor(border); st.setRightBorderColor(border);
    return st;
  }
}

package com.scm.service;

import com.scm.security.SessionUser;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** 商品、合作伙伴、仓库的 Excel 批量导入。校验全部通过才会写库，任何一行有问题整份文件都不导入。 */
@Service
public class MasterImportService {
  static final int MAX_ROWS = 1000, HEADER_ROW = 0, SAMPLE_ROW = 1, FIRST_DATA_ROW = 2;
  private static final String PUBLIC_LABEL = "公共（所有部门可见）";
  private final JdbcTemplate db;
  private final PermissionService permissions;
  private final OrgScope org;
  private final DepartmentService departments;
  private final AuditLogger audit;

  public MasterImportService(JdbcTemplate db, PermissionService permissions, OrgScope org, DepartmentService departments, AuditLogger audit) {
    this.db = db; this.permissions = permissions; this.org = org; this.departments = departments; this.audit = audit;
  }

  private record Spec(String table, String label, String sheet, String[] headers, String[] sample, String[] notes) {}
  private static final Map<String, Spec> SPECS = Map.of(
      "products", new Spec("product", "商品", "商品资料",
          new String[] { "商品编码*", "商品名称*", "分类", "单位*", "采购价", "销售价", "安全库存", "所属部门" },
          new String[] { "SKU-001", "示例商品（导入时忽略此行）", "电子元件", "件", "10.50", "15.00", "20", "" },
          new String[] { "必填，最长 50 位，系统内不能重复", "必填，最长 100 个字", "可不填，最长 50 个字", "必填，如 件、箱、kg，最长 20 个字", "可不填，默认 0，不能为负，最多 2 位小数", "可不填，默认 0，不能为负，最多 2 位小数", "可不填，默认 0，不能为负，最多 3 位小数", "从下拉列表选择，决定哪些部门能看到这条资料" }),
      "partners", new Spec("partner", "合作伙伴", "合作伙伴",
          new String[] { "伙伴编码*", "名称*", "类型*", "联系人", "电话", "地址", "所属部门" },
          new String[] { "P-001", "示例供应商（导入时忽略此行）", "供应商", "张三", "13800000000", "上海市浦东新区", "" },
          new String[] { "必填，最长 50 位，系统内不能重复", "必填，最长 100 个字", "必填，只能选 供应商 或 客户", "可不填，最长 50 个字", "可不填，最长 30 位", "可不填，最长 200 个字", "从下拉列表选择，决定哪些部门能看到这条资料" }),
      "warehouses", new Spec("warehouse", "仓库", "仓库管理",
          new String[] { "仓库编码*", "仓库名称*", "地址", "所属部门" },
          new String[] { "WH-001", "示例仓库（导入时忽略此行）", "上海市松江区", "" },
          new String[] { "必填，最长 50 位，系统内不能重复", "必填，最长 100 个字", "可不填，最长 200 个字", "从下拉列表选择，决定哪些部门能看到这条资料" }));

  private Spec spec(String module) { Spec s = SPECS.get(module); if (s == null) throw new IllegalArgumentException("不支持的导入类型"); return s; }
  private void must(SessionUser actor, Spec s) {
    String code = s.table() + ":import";
    if (!permissions.has(actor, code)) throw new AccessDeniedException("缺少权限：" + code + "（导入需要所在部门的业务范围匹配）");
  }
  /** 可选的所属部门：管理员为全部启用部门，其他人为自己所在业务单元内的启用部门。路径 → 编号。 */
  private LinkedHashMap<String, Long> deptChoices(SessionUser actor) {
    LinkedHashMap<String, Long> out = new LinkedHashMap<>();
    Set<Long> allowed = "ADMIN".equals(actor.role()) ? null : org.unitDepts(actor.id());
    for (Long id : db.queryForList("SELECT id FROM department WHERE status=1 ORDER BY sort_no,id", Long.class)) {
      if (allowed != null && !allowed.contains(id)) continue;
      out.put(departments.path(id), id);
    }
    return out;
  }

  /** 新建/导入资料时可选的所属部门（路径名称）。 */
  public List<Map<String, Object>> deptOptions(SessionUser actor) {
    List<Map<String, Object>> out = new ArrayList<>();
    for (Map.Entry<String, Long> e : deptChoices(actor).entrySet()) out.add(Map.of("id", e.getValue(), "name", e.getKey()));
    return out;
  }
  public byte[] template(SessionUser actor, String module) throws IOException {
    Spec s = spec(module); must(actor, s);
    LinkedHashMap<String, Long> depts = deptChoices(actor);
    boolean admin = "ADMIN".equals(actor.role());
    try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bo = new ByteArrayOutputStream()) {
      XSSFFont white = wb.createFont(); white.setBold(true); white.setColor(IndexedColors.WHITE.getIndex());
      XSSFFont gray = wb.createFont(); gray.setItalic(true); gray.setColor(IndexedColors.GREY_50_PERCENT.getIndex());
      XSSFFont bold = wb.createFont(); bold.setBold(true);
      XSSFCellStyle head = wb.createCellStyle(); head.setFont(white); head.setFillForegroundColor(new XSSFColor(new byte[] { 0x35, 0x55, (byte) 0xA8 }, null)); head.setFillPattern(FillPatternType.SOLID_FOREGROUND); head.setAlignment(HorizontalAlignment.CENTER); head.setVerticalAlignment(VerticalAlignment.CENTER);
      XSSFCellStyle sample = wb.createCellStyle(); sample.setFont(gray); sample.setDataFormat(wb.createDataFormat().getFormat("@")); sample.setFillForegroundColor(new XSSFColor(new byte[] { (byte) 0xF2, (byte) 0xF3, (byte) 0xF5 }, null)); sample.setFillPattern(FillPatternType.SOLID_FOREGROUND);
      XSSFCellStyle text = wb.createCellStyle(); text.setDataFormat(wb.createDataFormat().getFormat("@"));
      XSSFCellStyle h2 = wb.createCellStyle(); h2.setFont(bold); h2.setFillForegroundColor(new XSSFColor(new byte[] { (byte) 0xE8, (byte) 0xEE, (byte) 0xFF }, null)); h2.setFillPattern(FillPatternType.SOLID_FOREGROUND);
      XSSFCellStyle wrap = wb.createCellStyle(); wrap.setWrapText(true); wrap.setVerticalAlignment(VerticalAlignment.TOP);

      XSSFSheet guide = wb.createSheet("填写说明");
      guide.setColumnWidth(0, 18 * 256); guide.setColumnWidth(1, 80 * 256);
      guide.createRow(0).createCell(0).setCellValue(s.label() + "批量导入模板 · 填写说明");
      String[][] rules = {
          { "怎么填", "到「" + s.sheet() + "」工作表，从第 " + (FIRST_DATA_ROW + 1) + " 行开始往下填，每行一条。第 2 行是示例，导入时会被忽略，请不要删除表头和示例行。" },
          { "数量", "一次最多 " + MAX_ROWS + " 行。有任何一行不符合要求，整份文件都不会导入，请按提示改好后重新上传。" },
          { "所属部门", admin ? "管理员可以留空，留空表示公共资料，所有部门都能看到；也可以选某个部门，只有该部门所在的一级部门及其下级能看到。" : "留空时使用你自己的首选部门；也可以选你所在业务单元内的其他部门。其他部门的人看不到这条资料。" } };
      for (int i = 0; i < rules.length; i++) { Row r = guide.createRow(2 + i); r.setHeightInPoints(40); Cell a = r.createCell(0); a.setCellValue(rules[i][0]); a.setCellStyle(h2); Cell b = r.createCell(1); b.setCellValue(rules[i][1]); b.setCellStyle(wrap); }
      int base = 2 + rules.length + 1;
      for (int i = 0; i < s.headers().length; i++) { Row r = guide.createRow(base + i); Cell a = r.createCell(0); a.setCellValue(s.headers()[i]); a.setCellStyle(h2); Cell b = r.createCell(1); b.setCellValue(s.notes()[i]); b.setCellStyle(wrap); }

      XSSFSheet opt = wb.createSheet("选项");
      int n = 0;
      if (admin) opt.createRow(n++).createCell(0).setCellValue(PUBLIC_LABEL);
      for (String p : depts.keySet()) opt.createRow(n++).createCell(0).setCellValue(p);
      wb.setSheetHidden(wb.getSheetIndex(opt), true);

      XSSFSheet sh = wb.createSheet(s.sheet());
      Row hr = sh.createRow(HEADER_ROW); hr.setHeightInPoints(24);
      Row sr = sh.createRow(SAMPLE_ROW);
      for (int i = 0; i < s.headers().length; i++) {
        Cell c = hr.createCell(i); c.setCellValue(s.headers()[i]); c.setCellStyle(head); sh.setColumnWidth(i, (i == 1 ? 30 : 16) * 256);
        Cell e = sr.createCell(i); e.setCellValue(s.sample()[i]); e.setCellStyle(sample);
        sh.setDefaultColumnStyle(i, text);
      }
      int deptCol = s.headers().length - 1;
      if (n > 0) addList(sh, "选项!$A$1:$A$" + n, deptCol);
      if ("partners".equals(module)) { XSSFDataValidationHelper h = new XSSFDataValidationHelper(sh); DataValidation v = h.createValidation(h.createExplicitListConstraint(new String[] { "供应商", "客户" }), new CellRangeAddressList(FIRST_DATA_ROW, 2000, 2, 2)); v.setShowErrorBox(true); v.createErrorBox("类型不对", "只能选 供应商 或 客户"); sh.addValidationData(v); }
      sh.createFreezePane(0, 1);
      wb.setActiveSheet(wb.getSheetIndex(sh));
      wb.write(bo);
      return bo.toByteArray();
    }
  }
  private void addList(XSSFSheet sh, String formula, int col) {
    XSSFDataValidationHelper h = new XSSFDataValidationHelper(sh);
    DataValidation v = h.createValidation(h.createFormulaListConstraint(formula), new CellRangeAddressList(FIRST_DATA_ROW, 2000, col, col));
    v.setShowErrorBox(true); v.createErrorBox("部门不对", "请从下拉列表中选择"); sh.addValidationData(v);
  }

  @Transactional
  public synchronized Map<String, Object> importFile(SessionUser actor, String module, MultipartFile file) throws IOException {
    Spec s = spec(module); must(actor, s);
    if (file == null || file.isEmpty()) throw new IllegalArgumentException("请先选择填写好的模板文件");
    String fn = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
    if (!fn.endsWith(".xlsx")) throw new IllegalArgumentException("只支持 .xlsx 格式，请使用下载的模板填写");
    boolean admin = "ADMIN".equals(actor.role());
    LinkedHashMap<String, Long> depts = deptChoices(actor);
    Long defaultDept = admin ? null : org.primaryDept(actor.id());
    List<Map<String, Object>> errors = new ArrayList<>();
    List<String[]> items = new ArrayList<>(); List<Long> itemDepts = new ArrayList<>();
    try (XSSFWorkbook wb = new XSSFWorkbook(file.getInputStream())) {
      Sheet sh = wb.getSheet(s.sheet());
      if (sh == null) throw new IllegalArgumentException("找不到「" + s.sheet() + "」工作表，请使用系统下载的最新模板");
      DataFormatter fmt = new DataFormatter();
      Row hr = sh.getRow(HEADER_ROW);
      for (int i = 0; i < s.headers().length; i++) {
        String h = hr == null || hr.getCell(i) == null ? "" : fmt.formatCellValue(hr.getCell(i)).strip();
        if (!s.headers()[i].equals(h)) throw new IllegalArgumentException("表头与最新模板不一致（第 1 行第 " + (i + 1) + " 列应为「" + s.headers()[i] + "」），请重新下载最新模板后填写");
      }
      Set<String> seen = new HashSet<>(); int rows = 0; int w = s.headers().length;
      for (int ri = FIRST_DATA_ROW; ri <= sh.getLastRowNum(); ri++) {
        Row row = sh.getRow(ri); String[] v = new String[w]; boolean blank = true;
        for (int i = 0; i < w; i++) { Cell c = row == null ? null : row.getCell(i); v[i] = c == null ? "" : fmt.formatCellValue(c).strip(); if (!v[i].isEmpty()) blank = false; }
        if (blank) continue;
        if (++rows > MAX_ROWS) { errors.add(err(s, ri + 1, -1, "一次最多导入 " + MAX_ROWS + " 行，请分批导入")); break; }
        int before = errors.size(), rn = ri + 1;
        String code = v[0], name = v[1];
        if (code.isEmpty()) errors.add(err(s, rn, 0, "编码不能为空"));
        else if (code.length() > 50) errors.add(err(s, rn, 0, "编码不能超过 50 位"));
        else if (!seen.add(code.toUpperCase(Locale.ROOT))) errors.add(err(s, rn, 0, "编码「" + code + "」在文件中重复"));
        else if (exists(s.table(), code)) errors.add(err(s, rn, 0, "编码「" + code + "」在系统中已存在（可能属于其他部门的资料）"));
        if (name.isEmpty()) errors.add(err(s, rn, 1, "名称不能为空")); else if (name.length() > 100) errors.add(err(s, rn, 1, "名称不能超过 100 个字"));
        switch (module) {
          case "products" -> {
            if (v[2].length() > 50) errors.add(err(s, rn, 2, "分类不能超过 50 个字"));
            if (v[3].isEmpty()) errors.add(err(s, rn, 3, "单位不能为空")); else if (v[3].length() > 20) errors.add(err(s, rn, 3, "单位不能超过 20 个字"));
            checkNum(errors, s, rn, 4, v[4], 2); checkNum(errors, s, rn, 5, v[5], 2); checkNum(errors, s, rn, 6, v[6], 3);
          }
          case "partners" -> {
            if (v[2].isEmpty()) errors.add(err(s, rn, 2, "类型不能为空，请选择 供应商 或 客户")); else if (!v[2].equals("供应商") && !v[2].equals("客户")) errors.add(err(s, rn, 2, "类型只能是 供应商 或 客户"));
            if (v[3].length() > 50) errors.add(err(s, rn, 3, "联系人不能超过 50 个字"));
            if (v[4].length() > 30) errors.add(err(s, rn, 4, "电话不能超过 30 位"));
            if (v[5].length() > 200) errors.add(err(s, rn, 5, "地址不能超过 200 个字"));
          }
          default -> { if (v[2].length() > 200) errors.add(err(s, rn, 2, "地址不能超过 200 个字")); }
        }
        int dc = w - 1; Long dept = defaultDept;
        if (!v[dc].isEmpty()) {
          if (v[dc].equals(PUBLIC_LABEL)) { if (!admin) errors.add(err(s, rn, dc, "只有管理员可以导入公共资料")); dept = null; }
          else if ((dept = depts.get(v[dc])) == null) errors.add(err(s, rn, dc, "部门「" + v[dc] + "」不存在、已停用或不在你的业务范围内，请从下拉列表选择"));
        } else if (!admin && dept == null) errors.add(err(s, rn, dc, "你还没有所属部门，请先选择所属部门"));
        if (errors.size() == before) { items.add(v); itemDepts.add(dept); }
      }
      if (rows == 0) throw new IllegalArgumentException("没有读到任何数据，请从第 " + (FIRST_DATA_ROW + 1) + " 行开始填写");
      if (!errors.isEmpty()) return Map.of("success", false, "total", rows, "errorCount", errors.size(), "errors", errors.size() > 300 ? errors.subList(0, 300) : errors);
      for (int i = 0; i < items.size(); i++) {
        String[] v = items.get(i); Long dept = itemDepts.get(i);
        switch (module) {
          case "products" -> db.update("INSERT INTO product(code,name,category,unit,purchase_price,sale_price,safety_stock,status,dept_id) VALUES(?,?,?,?,?,?,?,1,?)", v[0], v[1], nul(v[2]), v[3], num(v[4]), num(v[5]), num(v[6]), dept);
          case "partners" -> db.update("INSERT INTO partner(code,name,type,contact,phone,address,status,dept_id) VALUES(?,?,?,?,?,?,1,?)", v[0], v[1], v[2].equals("供应商") ? "SUPPLIER" : "CUSTOMER", nul(v[3]), nul(v[4]), nul(v[5]), dept);
          default -> db.update("INSERT INTO warehouse(code,name,address,status,dept_id) VALUES(?,?,?,1,?)", v[0], v[1], nul(v[2]), dept);
        }
      }
      audit.log(actor.id(), "IMPORT", s.table().toUpperCase(Locale.ROOT), 0, "通过模板批量导入了 " + items.size() + " 条" + s.label() + "资料");
      return Map.of("success", true, "total", rows, "imported", items.size());
    }
  }
  private boolean exists(String table, String code) { Integer n = db.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE UPPER(code)=?", Integer.class, code.toUpperCase(Locale.ROOT)); return n != null && n > 0; }
  private static String nul(String v) { return v == null || v.isBlank() ? null : v; }
  private static BigDecimal num(String v) { return v == null || v.isBlank() ? BigDecimal.ZERO : new BigDecimal(v.replace(",", "")); }
  private void checkNum(List<Map<String, Object>> errors, Spec s, int row, int col, String v, int scale) {
    if (v.isEmpty()) return;
    BigDecimal d;
    try { d = new BigDecimal(v.replace(",", "")); } catch (NumberFormatException e) { errors.add(err(s, row, col, "「" + v + "」不是有效数字")); return; }
    if (d.signum() < 0) errors.add(err(s, row, col, "不能为负数"));
    else if (d.stripTrailingZeros().scale() > scale) errors.add(err(s, row, col, "最多 " + scale + " 位小数"));
    else if (d.compareTo(new BigDecimal("999999999999")) > 0) errors.add(err(s, row, col, "数值过大"));
  }
  private static Map<String, Object> err(Spec s, int row, int col, String msg) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("row", row);
    m.put("column", col < 0 ? "—" : CellReference.convertNumToColString(col) + " 列（" + s.headers()[col].replace("*", "") + "）");
    m.put("message", msg);
    return m;
  }
}

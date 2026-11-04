package com.scm.service;

import com.scm.security.SessionUser;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Pattern;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 用户批量导入：每次下载模板时，部门和角色下拉都从数据库实时生成，所以新建部门、角色之后重新下载就是最新的。
 * 导入时先整体校验，任何一行有问题就一行都不导入，并逐条返回“第几行、哪一列、什么问题”。
 */
@Service
public class UserImportService {
  public static final String DEFAULT_PASSWORD = "Scm@2026";
  static final int HEADER_ROW = 2, FIRST_DATA_ROW = 4, MAX_ROWS = 500;
  static final String[] HEADERS = { "登录账号*", "姓名*", "手机号*", "角色*", "所属部门", "工号", "身份证号", "职位", "初始密码" };
  private static final Pattern ACCOUNT = Pattern.compile("^[A-Za-z0-9_.-]{3,30}$"), PHONE = Pattern.compile("^\\d{11}$"), ID18 = Pattern.compile("^\\d{17}[\\dX]$"), EMP = Pattern.compile("^[A-Za-z0-9-]{1,40}$");

  private final JdbcTemplate db;
  private final PasswordEncoder encoder;
  private final RoleService roles;
  private final DepartmentService departments;
  private final PublicIdService publicIds;
  private final AuditLogger audit;

  public UserImportService(JdbcTemplate db, PasswordEncoder encoder, RoleService roles, DepartmentService departments, PublicIdService publicIds, AuditLogger audit) {
    this.db = db; this.encoder = encoder; this.roles = roles; this.departments = departments; this.publicIds = publicIds; this.audit = audit;
  }

  private void must(SessionUser a) {
    if (!"ADMIN".equals(a.role())) throw new AccessDeniedException("仅管理员可以批量导入用户");
  }

  /** 部门全路径，例如「仓储部 / 入库组」，同名部门也能区分。 */
  private Map<String, Long> deptChoices(SessionUser actor) {
    Map<Long, Map<String, Object>> all = new LinkedHashMap<>();
    for (Map<String, Object> d : db.queryForList("SELECT id,name,parent_id,status FROM department ORDER BY sort_no,id")) all.put(((Number) d.get("id")).longValue(), d);
    Set<Long> allowed = new HashSet<>();
    for (Map<String, Object> d : departments.assignable(actor)) allowed.add(((Number) d.get("id")).longValue());
    Map<String, Long> out = new LinkedHashMap<>();
    for (Long id : all.keySet()) {
      if (!allowed.contains(id)) continue;
      List<String> parts = new ArrayList<>(); Long cur = id; int guard = 0;
      while (cur != null && guard++ < 6) { Map<String, Object> d = all.get(cur); if (d == null) break; parts.add(0, String.valueOf(d.get("name"))); cur = d.get("parent_id") == null ? null : ((Number) d.get("parent_id")).longValue(); }
      out.put(String.join(" / ", parts), id);
    }
    return out;
  }

  // ------------------------------------------------------------ 模板
  public byte[] template(SessionUser actor) throws IOException {
    must(actor);
    Map<String, Long> depts = deptChoices(actor);
    List<Map<String, Object>> roleList = roles.options(actor);
    try (XSSFWorkbook wb = new XSSFWorkbook()) {
      XSSFFont white = wb.createFont(); white.setBold(true); white.setColor(IndexedColors.WHITE.getIndex()); white.setFontHeightInPoints((short) 11);
      XSSFFont bold = wb.createFont(); bold.setBold(true);
      XSSFFont title = wb.createFont(); title.setBold(true); title.setFontHeightInPoints((short) 16); title.setColor(new XSSFColor(new byte[] { 0x1F, 0x3A, (byte) 0x6E }, null));
      XSSFFont red = wb.createFont(); red.setBold(true); red.setColor(IndexedColors.RED.getIndex());
      XSSFFont gray = wb.createFont(); gray.setItalic(true); gray.setColor(IndexedColors.GREY_50_PERCENT.getIndex());

      XSSFCellStyle head = wb.createCellStyle(); head.setFont(white); head.setFillForegroundColor(new XSSFColor(new byte[] { 0x35, 0x55, (byte) 0xA8 }, null)); head.setFillPattern(FillPatternType.SOLID_FOREGROUND); head.setAlignment(HorizontalAlignment.CENTER); head.setVerticalAlignment(VerticalAlignment.CENTER); border(head);
      XSSFCellStyle titleStyle = wb.createCellStyle(); titleStyle.setFont(title); titleStyle.setVerticalAlignment(VerticalAlignment.CENTER);
      XSSFCellStyle notice = wb.createCellStyle(); notice.setFont(red); notice.setWrapText(true); notice.setVerticalAlignment(VerticalAlignment.CENTER); notice.setFillForegroundColor(new XSSFColor(new byte[] { (byte) 0xFF, (byte) 0xF4, (byte) 0xDF }, null)); notice.setFillPattern(FillPatternType.SOLID_FOREGROUND);
      XSSFCellStyle sample = wb.createCellStyle(); sample.setFont(gray); sample.setDataFormat(wb.createDataFormat().getFormat("@")); sample.setFillForegroundColor(new XSSFColor(new byte[] { (byte) 0xF2, (byte) 0xF3, (byte) 0xF5 }, null)); sample.setFillPattern(FillPatternType.SOLID_FOREGROUND); border(sample);
      XSSFCellStyle text = wb.createCellStyle(); text.setDataFormat(wb.createDataFormat().getFormat("@")); border(text);
      XSSFCellStyle band = wb.createCellStyle(); band.cloneStyleFrom(text); band.setFillForegroundColor(new XSSFColor(new byte[] { (byte) 0xF7, (byte) 0xF9, (byte) 0xFF }, null)); band.setFillPattern(FillPatternType.SOLID_FOREGROUND);
      XSSFCellStyle h2 = wb.createCellStyle(); h2.setFont(bold); h2.setFillForegroundColor(new XSSFColor(new byte[] { (byte) 0xE8, (byte) 0xEE, (byte) 0xFF }, null)); h2.setFillPattern(FillPatternType.SOLID_FOREGROUND); border(h2);
      XSSFCellStyle wrap = wb.createCellStyle(); wrap.setWrapText(true); wrap.setVerticalAlignment(VerticalAlignment.TOP); border(wrap);

      // ---- 填写说明
      XSSFSheet guide = wb.createSheet("填写说明");
      guide.setColumnWidth(0, 18 * 256); guide.setColumnWidth(1, 90 * 256);
      Row t = guide.createRow(0); t.setHeightInPoints(30); Cell tc = t.createCell(0); tc.setCellValue("用户批量导入模板 · 填写说明"); tc.setCellStyle(titleStyle);
      String[][] rules = {
          { "怎么填", "到「人员信息」工作表，从第 " + (FIRST_DATA_ROW + 1) + " 行开始往下填写，每行一位新员工。第 4 行是示例，导入时会被忽略，请不要删除表头和前 4 行。" },
          { "数量", "一次最多导入 " + MAX_ROWS + " 行。有任何一行不符合要求，整份文件都不会导入，请按提示修改后重新上传。" },
          { "登录账号*", "必填，3 到 30 位，只能是字母、数字、下划线、点和短横线，不能与系统里已有账号重复。" },
          { "姓名*", "必填，最长 50 个字。" },
          { "手机号*", "必填，必须是 11 位数字。该列已设为文本格式，请直接填写，不要加空格或横线。" },
          { "角色*", "必填，只能从下拉列表中选择。下拉内容是你下载模板这一刻系统里已启用的角色。" },
          { "所属部门", "从下拉列表中选择，显示的是部门全路径。留空则自动放入「默认部门」。下拉内容是你下载模板这一刻系统里已启用的部门。" },
          { "工号", "可不填，系统会自动分配，规则是 A + 年份 + 个人编号。例如 2026 年第一位自动分配的工号是 A20260001，之后依次是 A20260002、A20260003；编号用完 4 位（A20269999）之后继续顺延为 A202610000，以此类推。自己填写时只能用字母、数字和短横线，不能与已有工号重复。" },
          { "身份证号", "可不填。填写时必须是 18 位：前 17 位是数字，最后一位是数字或大写 X。该列已设为文本格式，请不要改成数字格式，否则 Excel 会把后几位变成 0。" },
          { "职位", "可不填，最长 50 个字。" },
          { "初始密码", "可不填，不填时初始密码为 " + DEFAULT_PASSWORD + "。填写时至少 8 位，且同时包含字母和数字。所有导入的账号首次登录都必须修改密码。" },
          { "模板版本", "本模板生成于 " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")) + "。新建部门、角色之后，请重新下载模板，不要使用旧模板。" } };
      for (int i = 0; i < rules.length; i++) {
        Row r = guide.createRow(2 + i); r.setHeightInPoints(rules[i][1].length() > 85 ? 48 : 32);
        Cell a = r.createCell(0); a.setCellValue(rules[i][0]); a.setCellStyle(h2);
        Cell b = r.createCell(1); b.setCellValue(rules[i][1]); b.setCellStyle(wrap);
      }

      // ---- 选项（隐藏）
      XSSFSheet opt = wb.createSheet("选项");
      opt.createRow(0).createCell(0).setCellValue("部门"); opt.getRow(0).createCell(1).setCellValue("角色");
      List<String> deptNames = new ArrayList<>(depts.keySet());
      List<String> roleNames = new ArrayList<>(); for (Map<String, Object> r : roleList) roleNames.add(String.valueOf(r.get("name")));
      for (int i = 0; i < Math.max(deptNames.size(), roleNames.size()); i++) {
        Row r = opt.createRow(i + 1);
        if (i < deptNames.size()) r.createCell(0).setCellValue(deptNames.get(i));
        if (i < roleNames.size()) r.createCell(1).setCellValue(roleNames.get(i));
      }

      // ---- 人员信息
      XSSFSheet sh = wb.createSheet("人员信息");
      wb.setSheetOrder("人员信息", 0);
      int[] widths = { 18, 14, 16, 16, 28, 16, 24, 16, 16 };
      for (int i = 0; i < widths.length; i++) sh.setColumnWidth(i, widths[i] * 256);
      Row r0 = sh.createRow(0); r0.setHeightInPoints(32); Cell c0 = r0.createCell(0); c0.setCellValue("用户批量导入"); c0.setCellStyle(titleStyle);
      sh.addMergedRegion(new CellRangeAddress(0, 0, 0, 8));
      Row r1 = sh.createRow(1); r1.setHeightInPoints(36); Cell c1 = r1.createCell(0);
      c1.setCellValue("请从第 " + (FIRST_DATA_ROW + 1) + " 行开始填写（第 4 行是示例，不要删除表头）；带 * 的列必填；手机号 11 位，身份证号 18 位；工号不填由系统自动分配；角色和部门请用下拉选择。详细规则见「填写说明」。");
      c1.setCellStyle(notice); sh.addMergedRegion(new CellRangeAddress(1, 1, 0, 8));
      Row hr = sh.createRow(HEADER_ROW); hr.setHeightInPoints(26);
      for (int i = 0; i < HEADERS.length; i++) { Cell c = hr.createCell(i); c.setCellValue(HEADERS[i]); c.setCellStyle(head); }
      String[] ex = { "zhangsan", "张三（示例）", "13800138000", roleNames.isEmpty() ? "" : roleNames.get(roleNames.size() - 1), deptNames.isEmpty() ? "" : deptNames.get(0), "", "11010519900101123X", "仓管员", "" };
      Row er = sh.createRow(3); for (int i = 0; i < HEADERS.length; i++) { Cell c = er.createCell(i); c.setCellValue(ex[i]); c.setCellStyle(sample); }
      for (int r = FIRST_DATA_ROW; r < FIRST_DATA_ROW + MAX_ROWS; r++) {
        Row row = sh.createRow(r);
        for (int i = 0; i < HEADERS.length; i++) { Cell c = row.createCell(i); c.setCellStyle((r % 2 == 0) ? text : band); }
      }
      sh.createFreezePane(0, FIRST_DATA_ROW);
      int last = FIRST_DATA_ROW + MAX_ROWS - 1;
      XSSFDataValidationHelper helper = new XSSFDataValidationHelper(sh);
      list(sh, helper, "'选项'!$B$2:$B$" + Math.max(2, roleNames.size() + 1), 3, last, "请从下拉列表中选择角色", !roleNames.isEmpty());
      list(sh, helper, "'选项'!$A$2:$A$" + Math.max(2, deptNames.size() + 1), 4, last, "请从下拉列表中选择部门，留空则进入默认部门", !deptNames.isEmpty());
      length(sh, helper, 2, last, 11, "手机号必须是 11 位数字");
      length(sh, helper, 6, last, 18, "身份证号必须是 18 位（最后一位可以是大写 X）");
      wb.setSheetHidden(wb.getSheetIndex("选项"), true);
      wb.setActiveSheet(0);
      ByteArrayOutputStream out = new ByteArrayOutputStream(); wb.write(out); return out.toByteArray();
    }
  }

  private static void border(XSSFCellStyle s) {
    s.setBorderTop(BorderStyle.THIN); s.setBorderBottom(BorderStyle.THIN); s.setBorderLeft(BorderStyle.THIN); s.setBorderRight(BorderStyle.THIN);
    short c = IndexedColors.GREY_25_PERCENT.getIndex(); s.setTopBorderColor(c); s.setBottomBorderColor(c); s.setLeftBorderColor(c); s.setRightBorderColor(c);
  }

  private static void list(XSSFSheet sh, XSSFDataValidationHelper h, String formula, int col, int last, String tip, boolean enabled) {
    if (!enabled) return;
    DataValidation v = h.createValidation(h.createFormulaListConstraint(formula), new CellRangeAddressList(FIRST_DATA_ROW, last, col, col));
    v.setShowErrorBox(true); v.setErrorStyle(DataValidation.ErrorStyle.STOP); v.createErrorBox("输入不正确", tip); v.setShowPromptBox(true); v.createPromptBox("提示", tip); v.setSuppressDropDownArrow(true);
    sh.addValidationData(v);
  }

  private static void length(XSSFSheet sh, XSSFDataValidationHelper h, int col, int last, int len, String tip) {
    DataValidation v = h.createValidation(h.createTextLengthConstraint(DataValidationConstraint.OperatorType.EQUAL, String.valueOf(len), null), new CellRangeAddressList(FIRST_DATA_ROW, last, col, col));
    v.setEmptyCellAllowed(col != 2); v.setShowErrorBox(true); v.setErrorStyle(DataValidation.ErrorStyle.WARNING); v.createErrorBox("长度不对", tip); v.setShowPromptBox(true); v.createPromptBox("提示", tip);
    sh.addValidationData(v);
  }

  // ------------------------------------------------------------ 导入
  private record Parsed(int row, String username, String name, String phone, String roleCode, String roleBase, Long deptId, String employeeNo, String idCard, String title, String password) {}

  @Transactional
  public synchronized Map<String, Object> importUsers(SessionUser actor, MultipartFile file) throws IOException {
    must(actor);
    if (file == null || file.isEmpty()) throw new IllegalArgumentException("请先选择填写好的模板文件");
    String fn = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
    if (!fn.endsWith(".xlsx")) throw new IllegalArgumentException("只支持 .xlsx 格式，请使用下载的模板填写");
    List<Map<String, Object>> errors = new ArrayList<>();
    List<Parsed> items = new ArrayList<>();
    Map<String, Long> depts = deptChoices(actor);
    Map<String, Map<String, Object>> roleByName = new HashMap<>();
    for (Map<String, Object> r : roles.options(actor)) roleByName.put(String.valueOf(r.get("name")), r);
    try (XSSFWorkbook wb = new XSSFWorkbook(file.getInputStream())) {
      Sheet sh = wb.getSheet("人员信息");
      if (sh == null) throw new IllegalArgumentException("找不到「人员信息」工作表，请使用系统下载的最新模板");
      DataFormatter fmt = new DataFormatter();
      Row hr = sh.getRow(HEADER_ROW);
      for (int i = 0; i < HEADERS.length; i++) {
        String h = hr == null || hr.getCell(i) == null ? "" : fmt.formatCellValue(hr.getCell(i)).strip();
        if (!HEADERS[i].equals(h)) throw new IllegalArgumentException("表头与最新模板不一致（第 " + (HEADER_ROW + 1) + " 行第 " + (i + 1) + " 列应为「" + HEADERS[i] + "」），请重新下载最新模板后填写");
      }
      Set<String> seenUser = new HashSet<>(), seenPhone = new HashSet<>(), seenEmp = new HashSet<>(), seenId = new HashSet<>();
      int rows = 0;
      for (int ri = FIRST_DATA_ROW; ri <= sh.getLastRowNum(); ri++) {
        Row row = sh.getRow(ri);
        String[] v = new String[HEADERS.length]; boolean blank = true;
        for (int i = 0; i < HEADERS.length; i++) { Cell c = row == null ? null : row.getCell(i); v[i] = c == null ? "" : fmt.formatCellValue(c).strip(); if (!v[i].isEmpty()) blank = false; }
        if (blank) continue;
        if (++rows > MAX_ROWS) { errors.add(err(ri + 1, 0, "一次最多导入 " + MAX_ROWS + " 行，请分批导入")); break; }
        int before = errors.size(), rowNo = ri + 1;
        String username = v[0], name = v[1], phone = v[2], roleName = v[3], deptName = v[4], emp = v[5], idCard = v[6], title = v[7], pwd = v[8];
        // 登录账号
        if (username.isEmpty()) errors.add(err(rowNo, 0, "登录账号不能为空"));
        else if (!ACCOUNT.matcher(username).matches()) errors.add(err(rowNo, 0, "登录账号只能是 3 到 30 位字母、数字、下划线、点或短横线"));
        else if (!seenUser.add(username.toLowerCase(Locale.ROOT))) errors.add(err(rowNo, 0, "登录账号「" + username + "」在文件中重复"));
        else if (count("SELECT COUNT(*) FROM sys_user WHERE LOWER(username)=?", username.toLowerCase(Locale.ROOT)) > 0) errors.add(err(rowNo, 0, "登录账号「" + username + "」在系统中已存在"));
        // 姓名
        if (name.isEmpty()) errors.add(err(rowNo, 1, "姓名不能为空")); else if (name.length() > 50) errors.add(err(rowNo, 1, "姓名不能超过 50 个字"));
        // 手机号
        if (phone.isEmpty()) errors.add(err(rowNo, 2, "手机号不能为空"));
        else if (phone.length() < 11 && phone.matches("\\d+")) errors.add(err(rowNo, 2, "手机号不足 11 位（当前 " + phone.length() + " 位）"));
        else if (phone.length() > 11 && phone.matches("\\d+")) errors.add(err(rowNo, 2, "手机号超过 11 位（当前 " + phone.length() + " 位）"));
        else if (!PHONE.matcher(phone).matches()) errors.add(err(rowNo, 2, "手机号只能是 11 位数字，不能含有空格、横线或其他字符"));
        else if (!seenPhone.add(phone)) errors.add(err(rowNo, 2, "手机号「" + phone + "」在文件中重复"));
        else if (count("SELECT COUNT(*) FROM sys_user WHERE phone=?", phone) > 0) errors.add(err(rowNo, 2, "手机号「" + phone + "」已被系统中的其他账号使用"));
        // 角色
        Map<String, Object> role = null;
        if (roleName.isEmpty()) errors.add(err(rowNo, 3, "请选择角色"));
        else if ((role = roleByName.get(roleName)) == null) errors.add(err(rowNo, 3, "角色「" + roleName + "」不存在、已停用或你无权分配，请从下拉列表中选择"));
        // 部门
        Long deptId = null;
        if (deptName.isEmpty()) { if (!"ADMIN".equals(actor.role())) errors.add(err(rowNo, 4, "请选择所属部门")); }
        else if ((deptId = depts.get(deptName)) == null) errors.add(err(rowNo, 4, "部门「" + deptName + "」不存在或已停用，请从下拉列表中选择（新建部门后需重新下载模板）"));
        // 工号
        if (!emp.isEmpty()) {
          if (!EMP.matcher(emp).matches()) errors.add(err(rowNo, 5, "工号只能是字母、数字和短横线，最长 40 位"));
          else if (!seenEmp.add(emp.toUpperCase(Locale.ROOT))) errors.add(err(rowNo, 5, "工号「" + emp + "」在文件中重复"));
          else if (count("SELECT COUNT(*) FROM sys_user WHERE UPPER(employee_no)=?", emp.toUpperCase(Locale.ROOT)) > 0) errors.add(err(rowNo, 5, "工号「" + emp + "」在系统中已存在"));
        }
        // 身份证号
        if (!idCard.isEmpty()) {
          if (idCard.length() < 18) errors.add(err(rowNo, 6, "身份证号不足 18 位（当前 " + idCard.length() + " 位）"));
          else if (idCard.length() > 18) errors.add(err(rowNo, 6, "身份证号超过 18 位（当前 " + idCard.length() + " 位）"));
          else if (!ID18.matcher(idCard).matches()) errors.add(err(rowNo, 6, "身份证号含有不允许的字符：前 17 位只能是数字，最后一位只能是数字或大写 X"));
          else if (!seenId.add(idCard)) errors.add(err(rowNo, 6, "身份证号在文件中重复"));
          else if (count("SELECT COUNT(*) FROM sys_user WHERE id_card=?", idCard) > 0) errors.add(err(rowNo, 6, "身份证号已被系统中的其他账号使用"));
        }
        if (title.length() > 50) errors.add(err(rowNo, 7, "职位不能超过 50 个字"));
        if (!pwd.isEmpty() && (pwd.length() < 8 || !pwd.matches(".*[A-Za-z].*") || !pwd.matches(".*\\d.*"))) errors.add(err(rowNo, 8, "初始密码至少 8 位，且必须同时包含字母和数字"));
        if (errors.size() == before) items.add(new Parsed(rowNo, username, name, phone, String.valueOf(role.get("code")), String.valueOf(role.get("baseRole")), deptId, emp, idCard, title, pwd));
      }
      if (rows == 0) throw new IllegalArgumentException("没有读到任何数据，请从第 " + (FIRST_DATA_ROW + 1) + " 行开始填写");
      if (!errors.isEmpty()) return Map.of("success", false, "total", rows, "errorCount", errors.size(), "errors", errors.size() > 300 ? errors.subList(0, 300) : errors);
      // ---- 全部通过，开始创建
      int year = LocalDate.now().getYear();
      int seq = maxSeq(year);
      List<Map<String, Object>> created = new ArrayList<>();
      for (Parsed p : items) {
        String emp = p.employeeNo();
        if (emp.isEmpty()) { seq++; emp = String.format("A%d%04d", year, seq); while (count("SELECT COUNT(*) FROM sys_user WHERE UPPER(employee_no)=?", emp) > 0) { seq++; emp = String.format("A%d%04d", year, seq); } }
        db.update("INSERT INTO sys_user(username,password,real_name,role,role_code,status,phone,employee_no,id_card,job_title,must_change_password) VALUES(?,?,?,?,?,1,?,?,?,?,1)",
            p.username(), encoder.encode(p.password().isEmpty() ? DEFAULT_PASSWORD : p.password()), p.name(), p.roleBase(), p.roleCode(), p.phone(), emp, p.idCard().isEmpty() ? null : p.idCard(), p.title().isEmpty() ? null : p.title());
        long id = db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        publicIds.assign(id);
        departments.assignOnCreate(actor, id, p.deptId() == null ? List.of() : List.of(p.deptId()));
        Map<String, Object> m = new LinkedHashMap<>(); m.put("row", p.row()); m.put("username", p.username()); m.put("name", p.name()); m.put("employeeNo", emp); created.add(m);
      }
      audit.log(actor.id(), "IMPORT", "USER", 0, "管理员通过模板批量导入了 " + created.size() + " 个用户账号");
      return Map.of("success", true, "total", rows, "imported", created.size(), "items", created.size() > 300 ? created.subList(0, 300) : created, "defaultPassword", DEFAULT_PASSWORD);
    }
  }

  private int count(String sql, Object arg) { Integer n = db.queryForObject(sql, Integer.class, arg); return n == null ? 0 : n; }

  /** 当年已有的最大个人编号（工号形如 A+年+编号，编号至少 4 位）。 */
  private int maxSeq(int year) {
    String prefix = "A" + year;
    Integer m = db.queryForObject("SELECT COALESCE(MAX(CAST(SUBSTRING(employee_no,?) AS UNSIGNED)),0) FROM sys_user WHERE employee_no REGEXP ?", Integer.class, prefix.length() + 1, "^" + prefix + "[0-9]{4,}$");
    return m == null ? 0 : m;
  }

  private static Map<String, Object> err(int row, int col, String msg) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("row", row);
    m.put("column", col < 0 || col >= HEADERS.length || msg.startsWith("一次最多") ? "—" : CellReference.convertNumToColString(col) + " 列（" + HEADERS[col].replace("*", "") + "）");
    m.put("message", msg);
    return m;
  }
}

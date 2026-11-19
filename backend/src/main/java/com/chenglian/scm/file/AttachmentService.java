package com.chenglian.scm.file;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chenglian.scm.common.BizException;
import com.chenglian.scm.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** 通用附件：发货照片、验收照片、质检报告。文件存放在 scm.upload-dir（Docker 中是持久化卷）。 */
@Service
@RequiredArgsConstructor
public class AttachmentService {

    private static final long MAX = 10L * 1024 * 1024;
    private static final Set<String> IMG_EXT = Set.of("png", "jpg", "jpeg", "webp");
    private static final Set<String> DOC_EXT = Set.of("png", "jpg", "jpeg", "webp", "pdf", "doc", "docx", "xls", "xlsx");
    private static final String[] ALL = {"ADMIN", "BUYER", "SUPPLIER", "WH_ADMIN"};

    /** 业务类型 → 业务表、允许上传的角色、是否只收照片 */
    private record Kind(String table, String[] uploaders, boolean photoOnly, int max) {}

    private static final Map<String, Kind> KINDS = Map.of(
            "SHIPMENT", new Kind("sc_shipment", new String[]{"ADMIN", "SUPPLIER"}, true, 9),
            "ACCEPT", new Kind("sc_accept", new String[]{"ADMIN", "BUYER"}, true, 9),
            "QC", new Kind("sc_qc_report", new String[]{"ADMIN", "SUPPLIER"}, false, 9));

    private final AttachmentMapper mapper;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Value("${scm.upload-dir:/data/uploads}")
    private String uploadDir;

    private static Kind kind(String type) {
        Kind k = KINDS.get(type);
        if (k == null) throw new BizException("不支持的附件类型");
        return k;
    }

    private void checkBiz(String type, Long id) {
        Kind k = kind(type);
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM " + k.table() + " WHERE id=?", Integer.class, id);
        if (n == null || n == 0) throw new BizException(404, "单据不存在");
        checkOwner(type, id);
    }

    /** 采购方只能动自己的单据附件，供应商只能动关联到自己的单据附件；仓储和管理员不限 */
    private void checkOwner(String type, Long id) {
        if (CurrentUser.has("ADMIN", "WH_ADMIN")) return;
        Kind k = kind(type);
        Map<String, Object> row = jdbc.queryForMap("SELECT supplier_id, buyer FROM " + k.table() + " WHERE id=?", id);
        if (CurrentUser.has("BUYER") && CurrentUser.get().getUsername().equals(row.get("buyer"))) return;
        if (CurrentUser.has("SUPPLIER") && row.get("supplier_id") != null) {
            List<Long> mine = jdbc.queryForList("SELECT supplier_id FROM sys_user WHERE id=? AND supplier_id IS NOT NULL", Long.class, CurrentUser.get().getUserId());
            if (!mine.isEmpty() && mine.get(0).longValue() == ((Number) row.get("supplier_id")).longValue()) return;
        }
        throw new BizException(403, "没有权限查看或修改这张单据的附件");
    }

    public List<Attachment> list(String type, Long id) {
        CurrentUser.require(ALL);
        checkBiz(type, id);
        return mapper.selectList(new LambdaQueryWrapper<Attachment>().eq(Attachment::getBizType, type)
                .eq(Attachment::getBizId, id).orderByAsc(Attachment::getId));
    }

    public Attachment upload(String type, Long id, MultipartFile file) {
        Kind k = kind(type);
        CurrentUser.require(k.uploaders());
        checkBiz(type, id);
        if (mapper.selectCount(new LambdaQueryWrapper<Attachment>().eq(Attachment::getBizType, type).eq(Attachment::getBizId, id)) >= k.max()) {
            throw new BizException("每张单据最多上传 " + k.max() + " 个文件");
        }
        if (file == null || file.isEmpty()) {
            throw new BizException("请选择要上传的文件");
        }
        if (file.getSize() > MAX) {
            throw new BizException("文件不能超过 10MB");
        }
        String orig = file.getOriginalFilename() == null ? "file" : Paths.get(file.getOriginalFilename()).getFileName().toString();
        int dot = orig.lastIndexOf('.');
        String ext = dot < 0 ? "" : orig.substring(dot + 1).toLowerCase(Locale.ROOT);
        if (!(k.photoOnly() ? IMG_EXT : DOC_EXT).contains(ext)) {
            throw new BizException(k.photoOnly() ? "照片仅支持 PNG、JPG、WEBP 格式" : "文件仅支持 PDF、Word、Excel 及 PNG、JPG、WEBP 格式");
        }
        String stored = UUID.randomUUID().toString().replace("-", "") + "." + ext;
        try {
            Path dir = Paths.get(uploadDir).toAbsolutePath().normalize();
            Files.createDirectories(dir);
            Files.copy(file.getInputStream(), dir.resolve(stored), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new BizException("文件保存失败，请稍后重试");
        }
        Attachment a = new Attachment();
        a.setBizType(type);
        a.setBizId(id);
        a.setFileName(orig.length() > 200 ? orig.substring(orig.length() - 200) : orig);
        a.setStoredName(stored);
        a.setContentType(file.getContentType());
        a.setFileSize(file.getSize());
        mapper.insert(a);
        return a;
    }

    public Attachment get(Long attId) {
        Attachment a = mapper.selectById(attId);
        if (a == null) {
            throw new BizException(404, "附件不存在");
        }
        CurrentUser.require(ALL);
        checkOwner(a.getBizType(), a.getBizId());
        return a;
    }

    public Path path(Attachment a) {
        Path dir = Paths.get(uploadDir).toAbsolutePath().normalize();
        Path p = dir.resolve(a.getStoredName()).normalize();
        if (!p.startsWith(dir) || !Files.exists(p)) {
            throw new BizException(404, "文件已丢失");
        }
        return p;
    }

    public void delete(Long attId) {
        Attachment a = get(attId);
        CurrentUser.require(kind(a.getBizType()).uploaders());
        mapper.deleteById(attId);
    }
}

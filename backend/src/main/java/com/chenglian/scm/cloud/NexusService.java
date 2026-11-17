package com.chenglian.scm.cloud;

import com.chenglian.scm.chat.ChatService;
import com.chenglian.scm.chat.SessionUser;
import com.chenglian.scm.mail.MailService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Nexus 在线办公套件的服务端部分：文件内容就是云上云里的文件（同一套目录、同一份 20GB 容量）。
 * 这里补上：覆盖保存编辑后的内容、回收站（删除后仍占容量，彻底删除才释放）、打包 zip、把文件交给站内信发送。
 */
@Service
public class NexusService {

    private final JdbcTemplate db;
    private final CloudService cloud;
    private final ChatService files;
    private final MailService mail;

    public NexusService(JdbcTemplate db, CloudService cloud, ChatService files, MailService mail) {
        this.db = db;
        this.cloud = cloud;
        this.files = files;
        this.mail = mail;
    }

    private static final long MAX = 100L * 1024 * 1024;

    private boolean trashed(long userId, long fileId) {
        Integer n = db.queryForObject("SELECT COUNT(*) FROM nexus_trash WHERE kind='F' AND item_id=? AND user_id=?", Integer.class, fileId, userId);
        return n != null && n > 0;
    }

    public Map<String, Object> meta(SessionUser u, long fileId) {
        cloud.active(u.id());
        Map<String, Object> f = cloud.fileRow(u.id(), fileId);
        if (trashed(u.id(), fileId)) throw new IllegalArgumentException("文件在回收站中");
        return Map.of("id", fileId, "name", f.get("name"), "ext", f.get("ext"), "size", f.get("size_bytes"), "folderId", f.get("folder_id") == null ? "" : f.get("folder_id"));
    }

    // ------------------------------------------------------------ 覆盖保存（在线编辑）
    @Transactional
    public Map<String, Object> saveContent(SessionUser u, long fileId, byte[] bytes) throws IOException {
        cloud.active(u.id());
        Map<String, Object> f = cloud.fileRow(u.id(), fileId);
        if (trashed(u.id(), fileId)) throw new IllegalArgumentException("文件在回收站中，请先还原再编辑");
        if (bytes == null || bytes.length == 0) throw new IllegalArgumentException("内容为空，未保存");
        if (bytes.length > MAX) throw new IllegalArgumentException("文件不能超过 100MB");
        long oldFid = ((Number) f.get("chat_file_id")).longValue();
        long oldSize = ((Number) f.get("size_bytes")).longValue();
        cloud.ensureRoom(u.id(), Math.max(0, bytes.length - oldSize));
        long fid = files.storeRaw(bytes, String.valueOf(f.get("ext")));
        db.update("UPDATE cloud_file SET chat_file_id=?, size_bytes=? WHERE id=? AND user_id=?", fid, bytes.length, fileId, u.id());
        if (fid != oldFid) files.releaseFile(oldFid);
        else files.releaseFile(fid); // 内容没变：storeRaw 多加的一次引用还回去
        return Map.of("size", bytes.length);
    }

    // ------------------------------------------------------------ 回收站
    @Transactional
    public Map<String, Object> trash(SessionUser u, List<Long> fileIds, List<Long> folderIds) {
        cloud.active(u.id());
        int n = 0;
        for (Long id : folderIds) {
            Map<String, Object> fo = cloud.folder(u.id(), id);
            if (trashedFolder(u.id(), id)) continue;
            db.update("INSERT INTO nexus_trash(user_id,kind,item_id,orig_parent,orig_name) VALUES(?,?,?,?,?)", u.id(), "D", id, fo.get("parent_id"), fo.get("name"));
            db.update("UPDATE cloud_folder SET parent_id=-1 WHERE id=? AND user_id=?", id, u.id());
            n++;
        }
        for (Long id : fileIds) {
            Map<String, Object> f = cloud.fileRow(u.id(), id);
            if (trashed(u.id(), id)) continue;
            db.update("INSERT INTO nexus_trash(user_id,kind,item_id,orig_parent,orig_name) VALUES(?,?,?,?,?)", u.id(), "F", id, f.get("folder_id"), f.get("name"));
            db.update("UPDATE cloud_file SET folder_id=-1 WHERE id=? AND user_id=?", id, u.id());
            n++;
        }
        return Map.of("moved", n);
    }

    private boolean trashedFolder(long userId, long id) {
        Integer c = db.queryForObject("SELECT COUNT(*) FROM nexus_trash WHERE kind='D' AND item_id=? AND user_id=?", Integer.class, id, userId);
        return c != null && c > 0;
    }

    public Map<String, Object> trashList(SessionUser u) {
        List<Map<String, Object>> rows = db.queryForList("SELECT t.id,t.kind,t.item_id itemId,t.orig_name name,t.deleted_at deletedAt,"
                + "CASE WHEN t.kind='F' THEN (SELECT size_bytes FROM cloud_file f WHERE f.id=t.item_id) ELSE NULL END size,"
                + "CASE WHEN t.kind='F' THEN (SELECT ext FROM cloud_file f WHERE f.id=t.item_id) ELSE NULL END ext "
                + "FROM nexus_trash t WHERE t.user_id=? ORDER BY t.deleted_at DESC LIMIT 1000", u.id());
        for (Map<String, Object> r : rows) {
            if ("D".equals(r.get("kind"))) {
                long fid = ((Number) r.get("itemId")).longValue();
                long sum = 0;
                for (Long d : cloud.descendants(u.id(), fid)) sum += db.queryForObject("SELECT COALESCE(SUM(size_bytes),0) FROM cloud_file WHERE user_id=? AND folder_id=?", Long.class, u.id(), d);
                r.put("size", sum);
            }
        }
        return Map.of("items", rows);
    }

    @Transactional
    public Map<String, Object> restore(SessionUser u, List<Long> trashIds) {
        cloud.active(u.id());
        int n = 0;
        for (Long tid : trashIds) {
            List<Map<String, Object>> t = db.queryForList("SELECT * FROM nexus_trash WHERE id=? AND user_id=?", tid, u.id());
            if (t.isEmpty()) continue;
            Map<String, Object> r = t.get(0);
            long item = ((Number) r.get("item_id")).longValue();
            Long parent = r.get("orig_parent") == null ? null : ((Number) r.get("orig_parent")).longValue();
            if (parent != null) {
                Integer ok = db.queryForObject("SELECT COUNT(*) FROM cloud_folder WHERE id=? AND user_id=? AND parent_id<>-1", Integer.class, parent, u.id());
                if (ok == null || ok == 0) parent = null; // 原文件夹已不在：还原到根目录
            }
            String name = String.valueOf(r.get("orig_name"));
            if ("F".equals(r.get("kind"))) {
                String finalName = cloud.uniqueFileName(u.id(), parent, name);
                db.update("UPDATE cloud_file SET folder_id=?,name=?,ext=? WHERE id=? AND user_id=?", parent, finalName, CloudService.extOf(finalName), item, u.id());
            } else {
                String finalName = name;
                for (int i = 1; cloud.folderNameTaken(u.id(), parent, finalName, item) && i < 100; i++) finalName = name + " (" + i + ")";
                db.update("UPDATE cloud_folder SET parent_id=?,name=? WHERE id=? AND user_id=?", parent, finalName, item, u.id());
            }
            db.update("DELETE FROM nexus_trash WHERE id=?", tid);
            n++;
        }
        return Map.of("restored", n);
    }

    /** 彻底删除：真正释放空间，不可恢复 */
    @Transactional
    public Map<String, Object> purge(SessionUser u, List<Long> trashIds) {
        cloud.active(u.id());
        List<Long> fs = new ArrayList<>(), ds = new ArrayList<>();
        for (Long tid : trashIds) {
            List<Map<String, Object>> t = db.queryForList("SELECT kind,item_id FROM nexus_trash WHERE id=? AND user_id=?", tid, u.id());
            if (t.isEmpty()) continue;
            long item = ((Number) t.get(0).get("item_id")).longValue();
            ("F".equals(t.get(0).get("kind")) ? fs : ds).add(item);
            db.update("DELETE FROM nexus_trash WHERE id=?", tid);
        }
        // 子文件夹里若还有别的回收站条目（先删了文件、后删了文件夹），一并清掉
        for (Long d : ds) for (Long x : cloud.descendants(u.id(), d))
            db.update("DELETE FROM nexus_trash WHERE user_id=? AND ((kind='D' AND item_id=?) OR (kind='F' AND item_id IN (SELECT id FROM cloud_file WHERE user_id=? AND folder_id=?)))", u.id(), x, u.id(), x);
        Map<String, Object> r = cloud.delete(u, fs, ds);
        return r;
    }

    @Transactional
    public Map<String, Object> emptyTrash(SessionUser u) {
        List<Long> ids = db.queryForList("SELECT id FROM nexus_trash WHERE user_id=?", Long.class, u.id());
        return purge(u, ids);
    }

    // ------------------------------------------------------------ 打包
    private void addFolder(ZipOutputStream z, long userId, long folderId, String prefix, Set<String> used) throws IOException {
        for (Map<String, Object> f : db.queryForList("SELECT id,name,chat_file_id FROM cloud_file WHERE user_id=? AND folder_id=?", userId, folderId)) addFile(z, prefix + f.get("name"), ((Number) f.get("chat_file_id")).longValue(), String.valueOf(f.get("name")), used);
        for (Map<String, Object> d : db.queryForList("SELECT id,name FROM cloud_folder WHERE user_id=? AND parent_id=?", userId, folderId)) addFolder(z, userId, ((Number) d.get("id")).longValue(), prefix + d.get("name") + "/", used);
    }

    private void addFile(ZipOutputStream z, String path, long chatFileId, String name, Set<String> used) throws IOException {
        String p = path;
        for (int i = 1; used.contains(p); i++) p = path + " (" + i + ")";
        used.add(p);
        z.putNextEntry(new ZipEntry(p));
        z.write(files.readStored(chatFileId, name).data());
        z.closeEntry();
    }

    /** 把选中的文件/文件夹打成 zip，保存到云上云（占用容量），之后可「发送到站内信」 */
    @Transactional
    public Map<String, Object> pack(SessionUser u, List<Long> fileIds, List<Long> folderIds, String zipName, Long targetFolder) throws IOException {
        cloud.active(u.id());
        if (fileIds.isEmpty() && folderIds.isEmpty()) throw new IllegalArgumentException("请先选择要打包的文件或文件夹");
        if (targetFolder != null) cloud.folder(u.id(), targetFolder);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        Set<String> used = new HashSet<>();
        long total = 0;
        try (ZipOutputStream z = new ZipOutputStream(bos, java.nio.charset.StandardCharsets.UTF_8)) {
            for (Long id : fileIds) {
                Map<String, Object> f = cloud.fileRow(u.id(), id);
                if (trashed(u.id(), id)) continue;
                total += ((Number) f.get("size_bytes")).longValue();
                if (total > MAX) throw new IllegalArgumentException("选中的内容超过 100MB，无法打包");
                addFile(z, String.valueOf(f.get("name")), ((Number) f.get("chat_file_id")).longValue(), String.valueOf(f.get("name")), used);
            }
            for (Long id : folderIds) {
                Map<String, Object> fo = cloud.folder(u.id(), id);
                for (Long d : cloud.descendants(u.id(), id)) total += db.queryForObject("SELECT COALESCE(SUM(size_bytes),0) FROM cloud_file WHERE user_id=? AND folder_id=?", Long.class, u.id(), d);
                if (total > MAX) throw new IllegalArgumentException("选中的内容超过 100MB，无法打包");
                addFolder(z, u.id(), id, fo.get("name") + "/", used);
            }
        }
        byte[] zip = bos.toByteArray();
        if (zip.length > MAX) throw new IllegalArgumentException("压缩包超过 100MB，无法保存");
        cloud.ensureRoom(u.id(), zip.length);
        String name = zipName == null || zipName.isBlank() ? "打包文件" : zipName.trim().replaceAll("[\\\\/:*?\"<>|]", "_");
        if (!name.toLowerCase(Locale.ROOT).endsWith(".zip")) name += ".zip";
        if (name.length() > 100) name = name.substring(0, 96) + ".zip";
        long fid = files.storeRaw(zip, "zip");
        String finalName = cloud.uniqueFileName(u.id(), targetFolder, name);
        db.update("INSERT INTO cloud_file(user_id,folder_id,name,ext,size_bytes,chat_file_id) VALUES(?,?,?,?,?,?)", u.id(), targetFolder, finalName, "zip", zip.length, fid);
        Long newId = db.queryForObject("SELECT id FROM cloud_file WHERE user_id=? AND chat_file_id=? AND name=? ORDER BY id DESC LIMIT 1", Long.class, u.id(), fid, finalName);
        return Map.of("id", newId, "name", finalName, "size", zip.length);
    }

    // ------------------------------------------------------------ 发送到站内信
    @Transactional
    public Map<String, Object> toMail(SessionUser u, List<Long> fileIds) {
        cloud.active(u.id());
        if (fileIds.isEmpty()) throw new IllegalArgumentException("请先选择要发送的文件（文件夹请先打包）");
        MailService.Me me = new MailService.Me(u.id(), u.username(), u.realName(), false);
        List<Map<String, Object>> added = new ArrayList<>();
        for (Long id : fileIds) {
            Map<String, Object> f = cloud.fileRow(u.id(), id);
            if (trashed(u.id(), id)) throw new IllegalArgumentException("回收站里的文件不能发送");
            added.add(mail.addPending(me, String.valueOf(f.get("name")), String.valueOf(f.get("ext")), ((Number) f.get("size_bytes")).longValue(), ((Number) f.get("chat_file_id")).longValue()));
        }
        return Map.of("attachments", added);
    }

}

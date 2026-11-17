package com.chenglian.scm.chat;

import com.chenglian.scm.common.Result;
import com.chenglian.scm.security.CurrentUser;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** 群组空间接口（自动建群的部门群/管理群、私聊、消息、文件、位置、转发、收藏、禁言、公告……）。 */
@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private final ChatService chat;
    private final ChatGroups groups;
    private final com.chenglian.scm.cloud.CloudService cloud;

    public ChatController(ChatService chat, ChatGroups groups, com.chenglian.scm.cloud.CloudService cloud) {
        this.chat = chat;
        this.groups = groups;
        this.cloud = cloud;
    }

    private SessionUser me() {
        var u = CurrentUser.get();
        return new SessionUser(u.getUserId(), u.getUsername(), u.getRealName(), ChatGroups.tierCode(groups.tier(u.getUserId())), false);
    }

    private static String str(Object o) { return o == null ? "" : String.valueOf(o); }

    private static Long optLong(Object o) { return o == null || String.valueOf(o).isBlank() ? null : Long.valueOf(String.valueOf(o)); }

    private static List<Long> longs(Object o) {
        List<Long> r = new ArrayList<>();
        if (o instanceof Collection<?> c) for (Object x : c) if (x != null) r.add(((Number) x).longValue());
        return r;
    }

    @GetMapping("/conversations")
    public Result<Map<String, Object>> conversations() { return Result.ok(Map.of("items", chat.conversations(me()))); }

    @GetMapping("/unread")
    public Result<Map<String, Object>> unread() { return Result.ok(Map.of("count", chat.unreadTotal(me()))); }

    @GetMapping("/conversations/{id}/members")
    public Result<Map<String, Object>> members(@PathVariable long id) { return Result.ok(chat.members(me(), id)); }

    @GetMapping("/conversations/{id}/messages")
    public Result<Map<String, Object>> messages(@PathVariable long id, @RequestParam(required = false) Long afterId,
                                                @RequestParam(required = false) Long beforeId, @RequestParam(required = false) Long from,
                                                @RequestParam(defaultValue = "30") int limit, @RequestParam(required = false) Long around) {
        return Result.ok(chat.messages(me(), id, afterId, beforeId, from, limit, around));
    }

    @GetMapping("/conversations/{id}/can-at-all")
    public Result<Map<String, Object>> canAtAll(@PathVariable long id) {
        return Result.ok(Map.of("allowed", chat.canAtAll(me(), id)));
    }

    @PostMapping("/conversations/{id}/messages")
    public Result<Map<String, Object>> send(@PathVariable long id, @RequestBody Map<String, Object> b) {
        return Result.ok(chat.sendText(me(), id, b.get("clientMsgId") == null ? null : str(b.get("clientMsgId")),
                b.get("content") == null ? null : str(b.get("content")), b.get("quoteId") == null ? null : ((Number) b.get("quoteId")).longValue()));
    }

    @PostMapping(value = "/conversations/{id}/files", consumes = "multipart/form-data")
    public Result<Map<String, Object>> sendFile(@PathVariable long id, @RequestParam String clientMsgId, @RequestParam("file") MultipartFile file) throws IOException {
        return Result.ok(chat.sendFile(me(), id, clientMsgId, file));
    }

    @PostMapping("/conversations/{id}/read")
    public Result<Map<String, Object>> read(@PathVariable long id, @RequestBody Map<String, Object> b) {
        return Result.ok(chat.markRead(me(), id, b.get("lastId") == null ? 0L : ((Number) b.get("lastId")).longValue()));
    }

    @GetMapping("/conversations/{id}/draft")
    public Result<Map<String, Object>> draft(@PathVariable long id) { return Result.ok(chat.getDraft(me(), id)); }

    @PutMapping("/conversations/{id}/draft")
    public Result<Map<String, Object>> saveDraft(@PathVariable long id, @RequestBody Map<String, Object> b) {
        return Result.ok(chat.saveDraft(me(), id, b.get("content") == null ? "" : str(b.get("content"))));
    }

    @PostMapping("/messages/{id}/recall")
    public Result<Map<String, Object>> recall(@PathVariable long id) { return Result.ok(chat.recall(me(), id)); }

    @GetMapping("/messages/{id}/file")
    public ResponseEntity<byte[]> file(@PathVariable long id, @RequestParam(defaultValue = "false") boolean thumb,
                                       @RequestParam(defaultValue = "false") boolean download) throws IOException {
        ChatService.Download d = chat.download(me(), id, thumb, true);
        boolean inline = !download && d.mime().startsWith("image/") && !d.mime().contains("svg");
        ContentDisposition cd = (inline ? ContentDisposition.inline() : ContentDisposition.attachment()).filename(d.name(), StandardCharsets.UTF_8).build();
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, cd.toString()).header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.parseMediaType(inline ? d.mime() : "application/octet-stream")).body(d.data());
    }

    @PostMapping("/conversations/{id}/sticker")
    public Result<Map<String, Object>> sticker(@PathVariable long id, @RequestBody Map<String, Object> b) {
        return Result.ok(chat.sendSticker(me(), id, str(b.get("clientMsgId")), str(b.get("sticker"))));
    }

    @PostMapping("/conversations/{id}/location")
    public Result<Map<String, Object>> location(@PathVariable long id, @RequestBody Map<String, Object> b) {
        if (b.get("lat") == null || b.get("lng") == null) throw new IllegalArgumentException("缺少位置坐标");
        return Result.ok(chat.sendLocation(me(), id, str(b.get("clientMsgId")), str(b.get("name")), str(b.get("address")),
                ((Number) b.get("lat")).doubleValue(), ((Number) b.get("lng")).doubleValue()));
    }

    @PostMapping("/messages/hide")
    public Result<Map<String, Object>> hide(@RequestBody Map<String, Object> b) { return Result.ok(chat.hideMessages(me(), longs(b.get("ids")))); }

    @SuppressWarnings("unchecked")
    @PostMapping("/forward")
    public Result<Map<String, Object>> forward(@RequestBody Map<String, Object> b) {
        return Result.ok(chat.forward(me(), longs(b.get("messageIds")), b.get("targets") instanceof List<?> t ? (List<Map<String, Object>>) t : List.of(), Boolean.TRUE.equals(b.get("merge"))));
    }

    @GetMapping("/conversations/{id}/search")
    public Result<Map<String, Object>> search(@PathVariable long id, @RequestParam String keyword, @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size) {
        return Result.ok(chat.search(me(), id, keyword, page, size));
    }

    @GetMapping("/conversations/{id}/info")
    public Result<Map<String, Object>> info(@PathVariable long id) { return Result.ok(chat.info(me(), id)); }

    @PutMapping("/conversations/{id}/settings")
    public Result<Map<String, Object>> settings(@PathVariable long id, @RequestBody Map<String, Object> b) { return Result.ok(chat.saveSettings(me(), id, b)); }

    @PutMapping("/conversations/{id}/announcement")
    public Result<Map<String, Object>> announcement(@PathVariable long id, @RequestBody Map<String, Object> b) { return Result.ok(chat.setAnnouncement(me(), id, str(b.get("content")))); }

    @PostMapping("/conversations/{id}/announcement/seen")
    public Result<Map<String, Object>> announcementSeen(@PathVariable long id) { return Result.ok(chat.announcementSeen(me(), id)); }

    @PostMapping(value = "/conversations/{id}/avatar", consumes = "multipart/form-data")
    public Result<Map<String, Object>> setAvatar(@PathVariable long id, @RequestParam("file") MultipartFile file) throws IOException {
        return Result.ok(chat.setGroupAvatar(me(), id, file));
    }

    @GetMapping("/conversations/{id}/avatar")
    public ResponseEntity<byte[]> avatar(@PathVariable long id) throws IOException {
        ChatService.Download d = chat.groupAvatar(me(), id);
        return ResponseEntity.ok().header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.parseMediaType(d.mime().startsWith("image/") && !d.mime().contains("svg") ? d.mime() : "application/octet-stream")).body(d.data());
    }

    @PostMapping("/conversations/{id}/mute")
    public Result<Map<String, Object>> mute(@PathVariable long id, @RequestBody Map<String, Object> b) {
        return Result.ok(chat.setMute(me(), id, ((Number) b.get("userId")).longValue(), Boolean.TRUE.equals(b.get("on")), b.get("minutes") == null ? 0 : ((Number) b.get("minutes")).intValue()));
    }

    @PostMapping("/conversations/{id}/clear")
    public Result<Map<String, Object>> clear(@PathVariable long id, @RequestBody(required = false) Map<String, Object> b) {
        Map<String, Object> r = new LinkedHashMap<>(chat.clearHistory(me(), id));
        if (b != null && Boolean.TRUE.equals(b.get("alsoCloud"))) r.put("cloudDeleted", cloud.deleteFromConversation(me().id(), id));
        return Result.ok(r);
    }

    @GetMapping("/contacts")
    public Result<Map<String, Object>> contacts(@RequestParam(required = false) String keyword, @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "50") int size) {
        return Result.ok(chat.contacts(me(), keyword, page, size));
    }

    @GetMapping("/contacts/{id}")
    public Result<Map<String, Object>> contact(@PathVariable long id) { return Result.ok(chat.contactProfile(me(), id)); }

    @PostMapping("/contacts/{id}/reveal-phone")
    public Result<Map<String, Object>> reveal(@PathVariable long id) { return Result.ok(chat.revealPhone(me(), id)); }

    @PostMapping("/direct")
    public Result<Map<String, Object>> direct(@RequestBody Map<String, Object> b) { return Result.ok(chat.openDirect(me(), ((Number) b.get("userId")).longValue())); }

    @GetMapping("/favorites")
    public Result<Map<String, Object>> favorites(@RequestParam(required = false) String type, @RequestParam(required = false) String keyword,
                                                 @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size) {
        return Result.ok(chat.favorites(me(), type, keyword, page, size));
    }

    @PostMapping("/messages/{id}/favorite")
    public Result<Map<String, Object>> favorite(@PathVariable long id) { return Result.ok(chat.favorite(me(), id)); }

    @DeleteMapping("/favorites/{id}")
    public Result<Map<String, Object>> unfavorite(@PathVariable long id) { return Result.ok(chat.unfavorite(me(), id)); }

    /** 管理员手动触发一次同步（组织架构调整后立即生效） */
    @PostMapping("/sync")
    public Result<Void> sync() { chat.syncAll(); return Result.ok(); }

    /** 添加联系人选择器等用到的轻量用户列表（云盘分享、会议邀请沿用） */
    @GetMapping("/users")
    public Result<List<Map<String, Object>>> users() {
        return Result.ok(chat.userOptions(me()));
    }
}

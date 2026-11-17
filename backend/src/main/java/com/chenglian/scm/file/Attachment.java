package com.chenglian.scm.file;

import com.baomidou.mybatisplus.annotation.TableName;
import com.chenglian.scm.common.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_attachment")
public class Attachment extends BaseEntity {
    private String bizType;
    private Long bizId;
    private String fileName;
    private String storedName;
    private String contentType;
    private Long fileSize;
}

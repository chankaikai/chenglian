package com.chenglian.scm.workflow;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("wf_remind")
public class WfRemind {
    @TableId(type = IdType.INPUT)
    private Long stepId;
    private Integer level;
    private LocalDateTime updatedAt;
}

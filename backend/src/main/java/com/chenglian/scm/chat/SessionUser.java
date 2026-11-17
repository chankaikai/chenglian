package com.chenglian.scm.chat;

/** 群组空间使用的当前用户。role 是职级代码：ADMIN(总经理/管理员) / DIRECTOR(经理) / MANAGER(主管) / OPERATOR(员工)。 */
public record SessionUser(long id, String username, String realName, String role, boolean mustChangePassword) {}

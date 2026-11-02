package com.scm.security;

public record SessionUser(long id, String username, String realName, String role, boolean mustChangePassword) {}

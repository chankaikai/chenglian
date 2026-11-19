# 时间点恢复（误删/误改数据后回到某一时刻）

MySQL 已开启 binlog（保留 7 天）。整库备份（每天 02:00，管理员「运维」页也可手动备份）加上 binlog，可以恢复到备份之后的任意时刻。

1. 先在「运维」页把系统恢复到出事**之前**最近的一份整库备份（恢复前会自动再做一份「恢复前备份」）。
2. 在备份时间点之后、出事时间点之前，回放 binlog（在宿主机执行，时间换成实际值）：

```bash
docker exec chenglian-mysql sh -c 'ls -l /var/lib/mysql/binlog.*'
docker exec chenglian-mysql sh -c "mysqlbinlog --start-datetime='2026-11-19 02:00:00' --stop-datetime='2026-11-19 15:29:59' /var/lib/mysql/binlog.0000* | mysql -uroot -p\$MYSQL_ROOT_PASSWORD"
```

3. `stop-datetime` 填写误操作发生**前一秒**。回放前建议先把输出重定向到文件，确认内容无误再导入。

注意：binlog 只覆盖数据库，不含上传文件（upload_data 卷），上传文件需另行拷贝。

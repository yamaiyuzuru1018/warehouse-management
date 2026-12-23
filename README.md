# 仓库管理系统源码

Spring Boot 2、Vue 2 和 ECharts 的简易库存项目。包括部门、供应商、商品、进货、退货、销售及统计看板。默认 H2 文件库，端口 8097。

```powershell
mvn spring-boot:run
```

使用 JDK 17 和 Maven，在本目录运行后访问 http://127.0.0.1:8097。MySQL 可通过 `DB_URL`、`DB_USER`、`DB_PASSWORD` 环境变量配置。出库会检查库存不足，详细操作见 [设计文档](设计文档.md)。

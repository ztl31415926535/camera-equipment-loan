# 学院摄影器材预约与借还系统

**第一次参加答辩、没有系统学过 Java？先看 [零基础答辩通行指南](docs/零基础答辩通行指南.md)**：从设置 JDK、准备数据库，到两条最常考的演示路线和老师问答。
全量修复后实际执行的自动化、隔离数据库和真实窗口验收见 [2026-12-24 验收记录](docs/2026-12-24全量修复验收记录.md)。

[12 月 15 日四人分工与答辩准备](docs/12月15日四人分工与答辩准备.md) · 各模块任务、联调顺序及预答辩准备。

[数据库与学生账号清单](docs/数据库与学生账号.md) · 完成 007 后可选导入 [008 课堂数据](database/008_student_catalog.sql)，包含 202 件器材、20 个学生账号和 391 条预约及借还记录；加上基础数据，标准新库共 405 件器材。需要复现统计截图时，可再执行 [009 故障统计样本](database/009_fault_statistics_demo.sql)。

四人协作的 Java 课程项目，JavaFX + Java 21 + JDBC + MySQL。
已整合器材管理、学生预约、审批借还、故障换机四个分支，原始提交历史保留。

**组员先看 [组员上手与答辩指导书](docs/组员上手与答辩指导书.md)。**
后续升级的完整需求、四人分工与接口协作见 [项目升级需求与四人分工](docs/项目升级需求与四人分工.md)。
模块接口见 [协作与接口约定](docs/协作与接口约定.md)，验证结果见 [合并与测试记录](docs/合并与测试记录.md)。

## 可以演示什么

- 学生、管理员账号密码登录，按角色显示操作入口。
- 管理员查询、添加、编辑和删除未被业务引用的器材，统计各状态数量。
- 学生检查借用时段、提交预约、查看个人记录、取消待审批或待换机申请。
- 管理员批准、拒绝、领用登记、归还验收，保存审批意见和实际操作时间。
- 故障登记联动未领用的已批准预约；保存故障原因，推荐同型号且原时段可用的器材。
- 学生确认自己的换机申请，保存换机历史；提交时重新验证并发占用情况。
- 学生可为本人已领用的器材报障。管理员在待确认队列查看并登记，系统保留提交人与处理记录。
- 相邻时段可预约，重叠批准被拦截；未归还器材不能再次发放。

## 首次运行

1. 安装 JDK 21 和 MySQL 8.0.16 或以上版本，在 IDEA 中将项目 SDK、Maven Runner JRE 设为 JDK 21。
2. 用 IDEA 打开本仓库根目录，加载 Maven 项目。
3. 启动本机 MySQL。在 Workbench 中，空库依次执行 `database/001_schema.sql`、`002_demo_data.sql`、`004_login_and_faults.sql`、`005_reservation_group.sql`、`006_brand_and_catalog_copy.sql`、`007_equipment_catalog.sql`、`009_student_fault_reports.sql`。已有旧库只补尚未执行的升级脚本，不要重跑 001。课堂数据可选用 008_student_catalog.sql 和 009_fault_statistics_demo.sql。已升级到 007 的库请补 009_student_fault_reports.sql，启用学生报障。007 会补充约 200 件器材及分类参数，说明见 [器材数据与参数说明](docs/器材数据与参数说明.md)。
4. 复制 `config/db.example.properties` 为 `config/db.properties`，填写自己的数据库账号密码。运行账号需要业务表的 SELECT、INSERT、UPDATE 权限（包括新增的 `student_fault_report`），以及 equipment 表的 DELETE 权限。建表升级请使用数据库管理员账号。
5. 在 IDEA 右侧 Maven 面板双击 `Plugins → javafx → javafx:run`，或双击根目录 `run-app.cmd`。也可以在项目终端运行下面命令。

```powershell
.\mvnw.cmd javafx:run
```

macOS/Linux 使用 `./mvnw javafx:run`。首次启动 Maven 需要联网下载依赖。

| 角色 | 应用登录账号 | 应用登录密码 |
|---|---|---|
| 学生 | student_demo | Student@123 |
| 管理员 | admin_demo | Admin@123 |

这两组是课堂演示账号，和 MySQL 连接密码无关。每次执行 004 都会把这两个账号的密码重置为上表的值。
账号密码使用随机盐 PBKDF2 哈希保存，兼容已有哈希账号。

`003_checkout_demo_data.sql` 是可选历史演示数据，手动走完整流程时无需执行。
数据库内容保存在每个人自己的电脑里，Git 只共享代码和 SQL 脚本。

## 代码分块

| 负责人 | Java 目录（src/main/java/cn/edu/camera 下） | 页面（src/main/resources/views 下） |
|---|---|---|
| 1 号 | equipment | equipment.fxml |
| 2 号 | booking、common/TimeWindow.java | booking.fxml |
| 3 号 | checkout、stats、calendar | checkout.fxml、statistics.fxml |
| 4 号 | replacement | replacement.fxml |
| 组长协调共享（3 号补登录入口、注册与角色校验） | auth、common/Database.java、MainController、CameraLoanApp、model | login.fxml、main.fxml、styles/app.css |

每块保留 Controller（界面）、Service（业务）和 Repository（SQL）三层。学生端的换机按钮位于 2 号页面，实际换机规则调用 4 号 Service。

## 验证

```powershell
.\mvnw.cmd test
```

默认执行不依赖数据库的单元测试。完整数据库及桌面测试使用本机 MySQL 管理员配置文件，该文件包含 `user=...`、`password=...`，可带 `[client]` 段。文件保存在仓库外，不上传。

```powershell
.\mvnw.cmd test "-DmysqlIntegration=true" "-DdesktopSmoke=true" "-DmysqlAdminConfig=C:/你的本地路径/admin.cnf"
```

测试会创建随机名称的独立数据库并在结束后删除自身测试库；桌面测试会短暂打开真实窗口，截图保存在 target/previews。不会重置 camera_loan。
本次验证的完整命令、通过数量和真实窗口截图索引见上方验收记录；自动化通过不等于每个人已理解，答辩前仍须用自己的演示库走一遍。

## 当前范围

这是能演示核心业务的课程桌面版。学生和管理员从各自入口登录，学生可自助注册，管理员仍使用固定演示身份。暂未提供找回密码、邮件/短信提醒、跨网络服务端或安装包发布。已领用器材发生故障先人工回收；自动换机只处理已批准但尚未领用的预约。测试通过不代替四位成员亲自操作、理解代码和整理报告。

学生端升级分支说明：[2号学生端升级交付说明](docs/2号学生端升级交付说明.md)（含截图、运行方式和待同学对接内容）。

最新整合说明：[2026-12-11合并记录](docs/2026-12-11合并记录.md)。已有数据库需执行005升级，学生页已接入日历和排行榜。

最新预约页面：[2026-12-12预约页面调整](docs/2026-12-12预约页面调整.md)。更新后执行006升级脚本；品牌可在管理员器材编辑窗口填写。

3 号 12 月 16 日收尾：[收尾记录与答辩材料](docs/3号收尾记录与答辩材料.md)（验收口径、测试结果、报告段落和截图） · [系统结构图（现状）](docs/系统结构图-现状.html)。

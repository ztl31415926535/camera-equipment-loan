# 学院摄影器材预约与借还系统

四人协作的 Java 课程项目底版，使用 JavaFX、JDBC 和 MySQL。

## 当前完成情况

- 可启动的 JavaFX 主窗口，四个独立 FXML 页面及控制器。
- 学生预约页支持读取器材、提交待审批申请、查看个人记录、取消申请和检查数据库时段冲突。
- 共用预约状态、器材状态、MySQL 连接工具。
- 建表脚本、两条演示身份、两台同型号相机及一件三脚架。
- 时间规则测试，以及需要桌面环境的 FXML 加载测试。

后续由各成员实现器材 CRUD、审批借还、故障换机和登录权限。
当前导航用于开发联调。学生预约页明确使用 student_demo 演示身份，数据读写真实 MySQL。
学生预约模块的接口与测试说明见 [学生预约模块说明](docs/学生预约模块说明.md)。

## 先启动界面

1. 安装 JDK 21，在 IDEA 中将 Project SDK 和 Maven Runner JRE 都选为 JDK 21。
2. 通过 Git 克隆仓库，以 Maven 项目打开根目录的 pom.xml。
3. 在项目根目录的终端运行下面的命令。首次运行需要联网下载 Maven 和依赖。

```powershell
.\mvnw.cmd javafx:run
```

macOS/Linux 使用 `./mvnw javafx:run`。也可以从 IDEA 的 Maven 面板运行 javafx:run。
Maven 自动下载 JavaFX 依赖，本项目已固定 JavaFX 21.0.5 与 Maven 3.9.9。
界面启动可以先于 MySQL 配置完成。

## 配置本机 MySQL

使用 MySQL 8.0.16 或更高版本。在 MySQL Workbench 等工具中依次执行：

1. database/001_schema.sql，用于首次创建数据库与表。
2. database/002_demo_data.sql，用于写入演示身份和器材，可重复执行。

每个人使用自己的测试数据库。001 脚本用于空库的首次建表，后续结构变更新增编号脚本。
复制 config/db.example.properties 为 config/db.properties，填入本机 MySQL 用户、密码和地址。
组员可将示例中的 camera_app 替换为自己已有的数据库账户。
本地 db.properties 已由 .gitignore 排除。仓库保留可共享的配置示例。

从项目根目录检查连接和器材表：

```powershell
.\mvnw.cmd compile exec:java "-Dexec.mainClass=cn.edu.camera.common.DatabaseCheck"
```

演示身份为 student_demo 和 admin_demo，供数据库联调使用，登录密码与认证功能待实现。
数据库时间按学院本地时间解释，四个人的开发环境统一使用 Asia/Shanghai。

## 分工与入口

| 成员 | 页面 | Java 包 | 第一个任务 |
|---|---|---|---|
| 1 号 | views/equipment.fxml | cn.edu.camera.equipment | 从数据库显示器材列表 |
| 2 号 | views/booking.fxml | cn.edu.camera.booking | 提交待审批申请与我的预约 |
| 3 号 | views/checkout.fxml | cn.edu.camera.checkout | 审批申请、领用、归还 |
| 4 号 | views/replacement.fxml | cn.edu.camera.replacement | 查找受影响预约并完成换机 |

FXML 位于 src/main/resources，Java 代码位于 src/main/java。
业务类和 SQL 读写类放入各自包中。共享规则在 common，状态枚举在 model。

2 号可以从 BookingController 和 booking.fxml 开始，复用 common/TimeWindow。
当前已读取 equipment、将申请写成 PENDING，并按 student_id 展示“我的预约”。
BookingRepository.hasConflict 提供数据库冲突查询，供 3、4 号按协作约定在事务中调用。

详细状态、接口、事务及 Git 约定见 [协作与接口约定](docs/协作与接口约定.md)。

## 测试

```powershell
.\mvnw.cmd test
```

在有桌面的环境下，还可以运行五个 FXML 页面的加载检查：

```powershell
.\mvnw.cmd test "-DdesktopSmoke=true"
```

测试会短暂打开窗口并自动关闭。数据库连接用上面的 DatabaseCheck 单独验证。

## Git 第一次开工

确认 main 已拉到最新后，为具体任务开功能分支。2 号示例如下。

```bash
git switch main
git pull --ff-only
git switch -c feat/booking-submit
```

在 IDEA 选择本次改动，检查差异后 Commit、Push，再创建合入 main 的 PR。
把功能说明、测试结果和新增 SQL 脚本写进 PR。组员检查后合并。
组长协调共享文件，大家各自保留截图和测试记录，用于最终开发报告。

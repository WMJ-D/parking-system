# 智泊停车 Java 后端 · IntelliJ IDEA 启动步骤

项目路径：`D:\中地\代码\个人产品\parking-system\java-server`

默认端口 **3001**，与现有 Vue 前端代理 `/api -> localhost:3001` 一致。数据库沿用 `parking_system`（MySQL root / 123456）。

## 0. 启动前准备

1. 安装 **JDK 17**（与参考框架 my-springboot 相同）。在 IDEA 中确认：
   `File` → `Project Structure` → `Project` → `SDK` 选择 17，`Language level` 选 17。
2. 本机 MySQL 已启动，且已导入：
   - `parking-system/db/schema.sql`
   - `parking-system/db/seed.sql`
3. **先停掉 Node 后端**（同样占用 3001），否则 Java 服务无法绑定端口。
   前端 `parking-system/web` 可继续 `npm run dev`（5173）。

## 1. 用 IDEA 打开项目

任选一种：

- `File` → `Open` → 选中文件夹 `parking-system\java-server` → `Trust Project`。
- 或先打开 `parking-system`，再在 Maven 工具窗里把 `java-server/pom.xml` 加为 Maven 项目。

打开后右下角提示 Maven 导入时点 **Load Maven Project** / **Trust**。

## 2. 配置 Maven 与 JDK

1. `File` → `Settings` → `Build, Execution, Deployment` → `Build Tools` → `Maven`
   - 可直接使用项目自带 Wrapper（推荐）：后续用 `mvnw.cmd`，不必单独装 Maven。
2. 同一页确认 `JDK for importer` 为 17。
3. 打开 `java-server/pom.xml`，右侧点大象图标 **Reload All Maven Projects**，等到依赖下载完成。

## 3. 确认运行配置

`src/main/resources/application.properties` 已包含：

```properties
server.port=3001
spring.datasource.url=jdbc:mysql://127.0.0.1:3306/parking_system?...
spring.datasource.username=root
spring.datasource.password=123456
```

若本机 MySQL 账号不同，只改这一处，不要改端口（前端代理写死 3001）。

## 4. 启动服务

1. 在项目树找到 `src/main/java/com/zhibo/parking/ParkingApplication.java`。
2. 打开文件，点击类名左侧绿色三角 → **Run 'ParkingApplication'**。
3. 控制台出现类似：
   `parking-server listening` / `Tomcat started on port 3001`
   即启动成功。

也可在 IDEA 终端中：

```powershell
cd D:\中地\代码\个人产品\parking-system\java-server
.\mvnw.cmd spring-boot:run
```

## 5. 验证

- 浏览器或 IDEA HTTP Client：`GET http://localhost:3001/health` 应返回 `{"status":"UP"}`。
- 未登录访问 `GET http://localhost:3001/api/auth/me` 应返回 HTTP 401。
- 打开前端 http://localhost:5173 ，账号 `admin / 123456` 登录。

## 6. 常见问题

| 现象 | 处理 |
|---|---|
| 端口 3001 已被占用 | 结束 Node 的 `node src/index.js` 后再启动 |
| `Communications link failure` | 确认 MySQL80 服务运行，库名 `parking_system` |
| 登录提示账号或密码错误 | 执行过 seed.sql；密码是 bcrypt，不是明文 |
| IDEA 找不到主类 | 确认打开的是 `java-server` 模块，SDK 为 17 |
| 依赖下载失败 | 配置国内 Maven 镜像后 Reload |

调试：在 `ParkingApplication` 左侧选 **Debug**，即可对 Controller / Service 下断点。

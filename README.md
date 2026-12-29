# Aifei

**简体中文** | [English](README.en.md)

世界首个 AI Coding 框架。

官网: https://aifei.cn

文档: https://aifei.cn/doc

Demo：https://gitee.com/jfinal/aifei-eco/tree/main/aifei-demo

生态：https://gitee.com/jfinal/aifei-eco

## 简介

Aifei 是世界首个 AI Coding 框架。

Aifei 开创 Just Service 开发范式，面向 AI Coding 设计，从结构层面减少 Token 消耗、缩短上下文长度、提升 Attention 浓度，极大提升代码生成质量、生成稳定性与开发体验。

Aifei 采用极简设计，内核仅 3333 行代码且无第三方依赖，将极简推至全新高度。从 JFinal 到 Aifei，专注极简设计 15 年。

Aifei 大幅消除传统框架中被视为必需的概念，如 Controller、Render、Repository、Mapper，极小化认知负荷与上下文噪音，极大化模型注意力浓度。

Just Service. Only Aifei can do.

## 为什么是 Aifei

过去三年，AI 写代码的能力快速跃升，代码生成正从辅助走向主导。人类完全手写代码的时代正在过去，开发者角色将转向决策与审查。

围绕 AI Coding 的模型、IDE 与各类工具快速发展，但从框架层面为 AI Coding 而设计的服务端 framework 仍然缺位。

传统框架面向人类手写代码时代。Aifei 面向 AI Coding 时代。

在 AI Coding 场景下，框架需要优先满足大模型对代码结构的需求：

- 更少的 Token 消耗
- 更高的 Attention 浓度
- 更低的上下文噪音
- 更高的上下文信噪比
- 更稳定的生成模式
- 更直接的业务表达方式

框架不再只是人类组织代码的工具，也会成为大模型理解、生成与维护代码的上下文结构。现有框架并未围绕这些核心需求构建。Aifei 正是为此而生。

## 快速上手

### Service

Just Service 开发范式之下，在框架搭好之后，模型只需专注生成业务代码。

在 AI Coding 场景中，这意味着模型只需围绕单一 Service 层生成代码，无需在 Controller、Service、Dao、Repository、Mapper、Render 等多层结构之间进行映射、拆分与补全，从而显著减少 Token 消耗，降低上下文噪音，并提升生成稳定性与代码质量：

```java
@Path("/vip")
public class VipService {

    // 查询、排序、分页
    public Page<Vip> index(Map<?, ?> filter, int pageNum, int pageSize) {
        String sql = "select * from vip #where(...) #and(...) ...";
        return Vip.sql(sql, filter).paginate(pageNum, pageSize);
    }

    // 插入
    public Out insert(Vip vip) {
        vip.insert();
        return Out.ok("插入成功");
    }
    
    // 修改
    public Vip edit(int id) {
        return Vip.findById(id);
    }

    // 更新
    public Out update(Vip vip) {
        vip.update();
        return Out.ok("更新成功");
    }

    // 删除
    public Out delete(int id) {
        Vip.deleteById(id);
        return Out.ok("删除成功");
    }
}
```

由 `InstanceFactory` 创建的 Service 必须具有工厂可访问的 `public` 无参构造器，工厂不会扩大访问权限。上例未声明构造器，Java 会为该 `public` 类提供默认的 `public` 无参构造器；如果声明了有参构造器，需要显式保留 `public` 无参构造器。

工厂默认优先使用 Lambda 创建对象，也可在启动时调用 `InstanceFactory.setJit(false)` 选择普通反射。该设置对 `InstanceFactory` 全局生效，不影响 JVM 的 JIT 编译。

### 配置

Aifei 配置在 AifeiConfig 接口中集中管理。

集中式配置避免了分散式约定、隐式行为与多入口配置带来的上下文噪音，使 AI 在生成、理解与修改项目结构时更稳定、更直接、更可预测。

以 VIP 订阅会员项目配置为例：

```java
/**
 * Aifei 配置中心
 */
public class AppConfig implements AifeiConfig<In, Out> {

    Prop p;

    /**
     * 偏好配置
     */
    public void config(Settings<In, Out> settings) {
        // 加载配置
        p = PropKit.use("app-config.txt");

        // 配置日志
        settings.setLogFactory(new Log4jLogFactory());

        // 配置 Server、Dispatcher、Handler
        settings.setServer(new UndertowServer(), new IoDispatcher());
        settings.addHandler(new IoHandler());

        // 定制 action 注入参数，注入登录账号
        settings.configArgument(kit -> {
            kit.register(Account.class, LoginAccountArgument.class);
        });
    }

    /**
     * 路由配置
     */
    public void config(Routes routes) {
        routes.scan("cn.aifei.vip", new AuthInterceptor());
    }

    /**
     * 插件配置
     */
    public void config(Plugins plugins) {
        DruidSupplier ds = new DruidSupplier(p.get("jdbcUrl"), p.get("user"), p.get("password"));
        AifeiDbPlugin dbPlugin = new AifeiDbPlugin("main", ds);

        dbPlugin.setDialect(new MysqlDialect());    // 配置方言
        dbPlugin.addModelSet(new ModelSet());       // 添加生成的 Model 集合
        dbPlugin.setPrintSql(true);                 // 配置打印 SQL，便于排错与优化
        dbPlugin.setFormatSql(false);               // 配置 SQL 格式化
        // dbPlugin.setPrintSqlToLog(true);         // 配置 SQL 打印到日志文件，便于找到慢 SQL 进行优化
        
        plugins.add(dbPlugin);
    }
}
```

上传和下载目录默认为 `appHome/upload` 和 `appHome/download`。通过 `settings.setUploadPath(...)` 和 `settings.setDownloadPath(...)` 配置时，相对路径基于应用根目录 `appHome` 解析，绝对路径直接使用。

### 启动

main 方法中调用 Aifei.start(...) 即可启动：

```java
public class AifeiVip {
    public static void main(String[] args) {
        Aifei.start(new AppConfig(), args);
    }
}
```

### HIO

Aifei 采用 HIO 自主架构，即 Handler、Input、Output 组成的处理模型。让用户自主掌控处理流程、数据结构。

Handler 用于掌控处理流程，Input、Output 用于掌控输入输出数据结构。

该模型将请求处理流程收敛为明确、稳定且可预测的结构，有助于 AI 在生成代码时形成一致模式，减少理解成本与结构歧义。

三者均由用户自主定义，不依赖 Servlet，可按需切换底层 IO 实现。

## 核心理念

### Just Service

Just Service 是 Aifei 成为 AI Coding 框架的核心。

它消除了传统框架中的 Controller、Render、Dao、Repository、Mapper 等非业务性结构，将代码收敛为单一的 Service 层。

这一设计并非只是**更少代码**，而是直接作用于大模型的工作机制：

- 显著减少 Token 消耗，缩短上下文长度
- 提升注意力浓度，让模型聚焦于业务语义
- 降低上下文噪音，减少无关结构对生成的干扰
- 提供更稳定的生成模式，避免结构复杂导致输出波动

在传统框架中，大量分层结构与样板代码会占据上下文预算，稀释模型对核心业务的关注。而 Just Service 将上下文尽可能留给业务逻辑本身。

在框架搭好之后，AI 只需围绕 Service 生成代码，无需在多层结构之间来回映射与补全，从而获得更直接、更稳定的生成结果。

例如：

```java
@Path("/user")
public class UserService {
    public User getById(int id) {
        return User.findById(id);
    }
}
```

在 Web 场景下，以上代码可通过访问 `/user/getById?id=...` 直接调用。

注：Aifei 是通用服务端框架，不限定于 Web 系统，Web 只是应用场景之一。

### 上下文腐化

上下文腐化（Context Rot）是 AI Coding 的隐性瓶颈。大模型虽然拥有越来越长的上下文窗口，但**可容纳**并不等于**可稳定使用**。随着上下文不断变长，模型并不会稳定、均匀、无损地利用其中所有信息。

在传统框架中，Controller、Dao、Repository、Mapper、Render 等非业务结构，以及样板代码、重复配置、历史上下文与无关文件，会持续占据上下文预算，稀释模型对当前业务目标的注意力。

AI Coding 的关键不只是让模型拥有更大的上下文窗口，而是让项目结构天然具备更高的上下文信噪比与注意力浓度。换句话说，框架要优化的不是名义上下文窗口，而是**有效上下文窗口**。Just Service 正是通过减少非业务结构，将上下文尽可能留给业务逻辑本身。

## 数据库访问

### 开始

Aifei 的数据库模块继承了 JFinal 数据库模块的大部分核心 API 与使用体验。

从 API 使用层面看，Aifei 相比 JFinal 的主要变化在于：查询改为链式调用，并新增 `sql(...)` 方法统一承载 SQL 与参数。

这一设计并非只是 API 风格变化，而是将数据库访问收敛为统一、稳定、可预测的生成模式：

- SQL 始终通过单一入口表达
- 参数传递方式始终保持一致
- 调用结构不再分散

这使 AI 在生成数据库代码时，无需在多种写法之间选择，从而减少结构分叉、降低上下文复杂度，并提升生成稳定性。

深入底层实现，Aifei 数据库模块采用全新架构，代码量缩减近 50%，进一步减少理解成本与 Token 消耗。

### Db + Row 模式

Aifei db 的所有数据库操作通过 Db + Row 模式实现。

这一模式将数据访问收敛为单一抽象，避免 DAO、Mapper、Entity 等多套体系并存带来的结构分裂问题。

在 AI Coding 场景中，这意味着：

- 所有数据操作路径一致
- 无需在多种访问模型之间切换
- 上下文中只存在一套数据操作语义

从而显著降低上下文噪音，并帮助模型形成稳定的生成模式。

### Model

Aifei db 并不提供独立的 Model 层，而是将 Model 视为一种 Row。

这一设计减少了抽象层级，使数据访问不再存在 Row / Model / DTO 等多重语义切换。

对于大模型来说，这意味着：

- 更少的概念切换
- 更短的上下文路径
- 更稳定的代码生成结构

```
    // User 是一种 Row，而非新增抽象。操作语义与 Row 共享
    User.of(123).delete();

    User.of(456).name("james").update();
```

### 插入

一行代码即可完成：

```
    // 通过 Row 插入数据
    Row.of("user").set("name", "james").insert();
    
    // 通过 Model 插入数据
    new User().name("james").insert();
```

### 删除

一行代码即可完成：

```
    // 通过 Db 删除
    Db.deleteById("user", 123);
    
    // 通过 Row 删除
    Row.of("user").id(123).delete();
    
    // 通过 Model 删除
    User.deleteById(123);
```

### 修改

一行代码即可完成：

```
    // 通过 Row 修改
    Row.of("user").id(123).set("name", "james").update();
    
    // 通过 Model 修改
    User.of(123).name("james").update();
```

### 查询

Aifei 将查询统一为“SQL + 链式调用”的固定结构：

```
    // SQL + 链式 API
    String sql = "select ... from ... #where(...) #and(...) #orderBy(...)";
    Db.sql(sql, filter).find();
    
    // 同一 SQL 不同 API 共享
    Db.sql(sql, filter).paginate(1, 30);
```

这一结构具有明确边界：

- SQL 负责表达查询语义
- API 负责控制执行方式

两者职责清晰，不混合、不分散，使 AI 在生成查询代码时无需推断隐式行为。

更多示例：

```
    // 查询第一个
    Db.sql("select * from user").findFirst();

    // 查询一个，未查到时抛异常
    Db.sql("select * from user").findOne();

    // 分页，并对每页进行迭代。适合对全表进行全量操作
    User.sql("select * from user").forEachPage(10, (Page<User> page) -> {
        for (User user : page.getRows()) {
            System.out.println(user.getName());
        }
        return true;    // 返回 false 终止于当前分页
    });
```

统一的调用形式，使模型更容易复用生成结果，减少结构偏差。

#### 动态查询条件

`#where` 和 `#and` 的参数用法相同。下面的查询按文件名和大小筛选文件。`name` 和 `size_bytes` 是数据库字段，`q` 和 `minSize` 是参数 Map 中的键。

```sql
SELECT * FROM files
#where(name, 'contains', q)
#and(size_bytes, '>=', minSize)
```

`#where` 开始一组条件。参数值为 `null` 或空字符串时，跳过对应条件。首个生效的条件生成 `WHERE`，后续条件生成 `AND`。

- 传入 `q = "a_b"`、`minSize = 1024` 时，生成 `WHERE name LIKE ? ESCAPE '[' AND size_bytes >= ?`。
- 只传入 `minSize = 1024` 时，`#and` 生成 `WHERE size_bytes >= ?`。
- 两个参数都不传时，生成 `SELECT * FROM files`。

这样，AI 生成动态查询时，无需为每个可选条件编写 `#if` 分支，也无需用 `WHERE 1 = 1` 占位。已有固定的 `WHERE` 子句时，可以直接在后面使用 `#and`。

#### 字符串匹配

- `like` 和 `like raw` 保留 **SQL 通配符**。`%` 匹配零个或多个字符，`_` 匹配一个字符。`like` 在参数两端加 `%`，`like raw` 原样使用完整模式。
- `contains`、`starts with` 和 `ends with` 按**字面量**分别匹配子串、前缀和后缀。直接传入原文即可，Aifei 会自动将 `%`、`_` 和 `[` 转义为 `[%`、`[_` 和 `[[`。

假设有四个文件 `axb`、`axb.txt`、`a_b.txt` 和 `log.a_b`。只传入 `q = "a_b"`，替换上例中 `#where` 的操作符，就能看到区别。

| 操作符 | 生成的 SQL | 绑定参数 | 匹配的文件 |
|---|---|---|---|
| `like` | `LIKE ?` | `%a_b%` | 全部四个文件 |
| `like raw` | `LIKE ?` | `a_b` | `axb` |
| `contains` | `LIKE ? ESCAPE '['` | `%a[_b%` | `a_b.txt`、`log.a_b` |
| `starts with` | `LIKE ? ESCAPE '['` | `a[_b%` | `a_b.txt` |
| `ends with` | `LIKE ? ESCAPE '['` | `%a[_b` | `log.a_b` |

这五个操作符的否定形式（如 `not contains`）生成 `NOT LIKE`，转义规则和绑定参数保持不变。

需要自行指定通配符的位置时，用 `like raw`。例如 `#where(name, 'like raw', 'a_b.%')` 匹配 `axb.txt` 和 `a_b.txt`。

以上操作符都将参数值转换为字符串后绑定。大小写是否敏感由数据库决定。

#### 排序指令 `#orderBy`

```
    // 前端传递 orderBy 变量
    {
       name: 'james',
       orderBy: { field: 'created', order: 'desc' }
    }

    // 后端接收参数并使用
    public List<User> search(Map<?, ?> filter) {
        // orderBy 指令参数 created、id 为可用于排序的白名单，用于防止 SQL 注入
        String sql = "select * from user #where(name, '=', name) #orderBy(created, id)";
        return User.sql(sql, filter).find();
    }
```

#orderBy 指令将排序生成收敛为白名单约束下的固定模式：

- 排序字段受限于白名单
- 排序结构固定
- 无需拼接字符串

这不仅提升安全性，也使 AI 在生成排序逻辑时无需构造复杂表达，从而提升生成稳定性。

#### SQL 指令的大小写

- 查询条件指令 `#where` 和 `#and` 也可写成 `#WHERE` 和 `#AND`。
- 排序指令 `#orderBy` 也可写成 `#orderby` 或 `#ORDERBY`，默认参数名都是 `orderBy`。
- 绑定参数时，`#para`、`#p`、`#PARA` 和 `#P` 等价。

指令名区分大小写，`#Where` 等未列出的写法无效。

`#where` 和 `#and` 的第二个参数必须是字符串常量。操作符须全大写或全小写，单词之间用一个空格，首尾不留空格。例如 `'STARTS WITH'` 和 `'starts with'` 等价。

命名参数须保留原来的大小写。例如 `#WHERE(name, 'STARTS WITH', q)` 读取 Map 中的 `q`，写成 `Q` 会读取另一个键。

#### SQL 参数绑定与复用

`Db.sql` 和 `Db.sqlById` 按 SQL 正文选择参数绑定方式。外部文件中的每个 `#sql` 块独立判断。

- **纯 SQL** 用 `?`，按传入顺序绑定参数。
- **Enjoy SQL** 用 `#para(n)` 引用从 0 开始的位置参数，或用 `#para(name)` 引用 Map 中的值。`#where` 和 `#and` 会自行绑定条件值。

```java
Db.sql("select * from users where id = ?", 123).find();
Db.sql("select * from users where id = #para(0) #and(state, '=', 1)", 123).find();
Db.sql("select * from users where id = #para(id)", Kv.of("id", 123)).find();
```

模板中不要手写 `?` 占位符，即使只用了 `#if` 或 `#orderBy`。模板按指令生成占位符的顺序绑定参数，跳过的分支不会绑定参数。即使所有分支都跳过，也不会把原始参数补回 SQL。

每次调用 `sql` 或 `sqlById` 都独立记录查询条件和绑定参数。参数 Map 不能为 `null`，可以跨查询复用。内置 SQL 指令不会向 Map 写入渲染状态，模板无需写入变量时也可以传入只读 Map。

`SqlKit` 返回的 `SqlPara` 已包含本次执行所需的绑定参数。`SqlPara` 的 `isEnjoySql`、`setEnjoySql` 和 `setParasIfNotEnjoySql` 方法已移除。位置参数通过 `#para(n)` 读取，模板中不再提供 `_PARA_ARRAY_`。

原有的 `SqlKit.PARA_ARRAY_KEY`、`SqlKit.SQL_PARA_KEY`、`WhereDirective.FIRST_CONDITION_KEY` 和四参数 `Condition.generate` 已移除。

### 事务

```
    // id 为 1 的账号转账 100 元到 id 为 2 的账号
    Db.transaction(tx -> {
        int money = 100;
        int n1 = Db.sql("update account set money = money - ? where id = ? and money >= ?", money, 1, money).update();
        int n2 = Db.sql("update account set money = money + ? where id = ?", money, 2).update();
        return n1 == 1 && n2 == 1 ? Out.ok("转账成功") : Out.fail("转账失败");
    });
```

`Db.transaction(atom)` 在开启最外层事务时使用配置的默认隔离级别，也可以用 `Db.transaction(Isolation.READ_COMMITTED, atom)` 显式指定。两种写法都支持以下回调。

- `tx.onCommitSuccess(...)` 在最外层事务提交成功后执行，例如使缓存失效。
- `tx.onRollbackSuccess(...)` 在最外层事务未尝试提交且回滚成功后执行，例如删除本次上传的文件。若 `commit()` 抛出异常，即使随后 `rollback()` 正常返回，提交结果仍不确定，两种回调都不会执行。

各层注册的回调由最外层事务统一管理。连接和 `ThreadLocal` 清理后，符合条件的回调按注册顺序的逆序执行。

同一线程、同一 `DbConfig` 下的嵌套事务共用一个事务。`tx.getIsolation()` 始终返回最外层事务确定的 `Isolation` 枚举值。

- 内层未指定隔离级别时，直接继承外层的隔离级别，即使配置的默认级别更高也一样。
- 内层显式指定的隔离级别是最低要求。外层级别相同或更高时，内层按外层级别执行。
- 内层要求更高级别时，框架在执行内层业务前抛出 `AifeiDbException`，并将整个事务标记为回滚。即使外层捕获异常，事务也无法提交。

嵌套事务不再提升隔离级别。原先依赖自动提升的业务，请在最外层事务开始时指定满足所有内层要求的隔离级别。

如果重写了 `TransactionExecutor.execute`，请处理 `isolation` 为 `null` 的情况。这表示调用方通过 `Db.transaction(atom)` 等方式省略了隔离级别。显式调用 `Db.transaction(null, atom)` 仍会抛出 `IllegalArgumentException`。

直接构造 `Transaction` 的代码需将第二个参数从 `int` 改为 `Isolation` 并重新编译。

### 批量操作

Aifei 的批量操作支持 Row / Model 参数名、参数数量都不相同的场景，完美解决 JFinal 遗留问题：

```
    // 批量插入
    List<Row> list = new ArrayList<>();
    list.add(new Row().set("age", 11));
    list.add(new Row().set("name", "测试123"));
    Db.batchInsert("user", list);

    // 批量更新
    List<Row> list = new ArrayList<>();
    list.add(new Row().set("id", 1).set("age", 18));         // 更新 age
    list.add(new Row().set("id", 2).set("name", "测试456"));  // 更新 name
    Db.batchUpdate("user", list);
```

Aifei 的批量操作支持参数结构不一致的场景。

这使 AI 在处理复杂数据时：

- 无需对数据结构做额外归一化
- 无需引入分支逻辑处理差异
- 仍可保持统一生成模式

从而避免生成复杂度随数据结构增长而急剧上升。

批量操作在 Excel 导入等场景下是刚需，该功能相对 JFinal 有极大提升。

批量操作默认每次调用 JDBC `executeBatch()` 最多执行 1000 条语句。Row 插入和更新按表和字段分组，每组独立分批。所有批次由最外层事务统一提交或回滚。

可通过 `Db.batch().batchSize(500).insert(rows)` 自定义每批大小。

**兼容性说明**

`Batch.batchSize()` 的返回类型由 `Integer` 改为 `int`，未显式设置时返回 `1000`。`batchSize(int)` 的签名不变。

- 该返回类型变更破坏了二进制兼容性。调用无参 `batchSize()` 的代码需移除对返回值的判空逻辑并重新编译，否则运行时可能抛出 `NoSuchMethodError`。
- 重写 `batchSize()` 的 `Batch` 子类需将返回类型改为 `int` 并返回正整数。

已移除 `Batch.commitOnBatchSize` 的读写方法。原有调用方需移除相关调用并重新编译。若要每 1000 条独立提交，可在外层事务之外分段调用批量插入。

```java
for (int i = 0; i < rows.size(); i += 1000) {
    Db.batchInsert(rows.subList(i, Math.min(i + 1000, rows.size())));
}
```

### 完整性

Aifei db 功能完整覆盖 JFinal 数据库功能，但代码量缩减近 50%，在降低 Token 消耗的同时，将数据库操作体验提升到新的高度。

## AI Coding

AI Coding 是 Aifei 的核心应用场景。

Aifei 并非在传统框架之上增加 AI 用法，而是从框架结构本身出发，直接围绕大模型的工作机制重新思考服务端开发。

Just Service 将代码结构压缩至最小，使大模型在生成代码时可以将绝大部分上下文预算用于业务逻辑本身，而不是消耗在框架结构、分层映射与样板代码上。

相比传统框架，Aifei 具备以下优势：

- 更少的 Token 消耗
- 更短的上下文长度
- 更高的注意力浓度
- 更低的上下文噪音
- 更稳定的生成模式
- 更统一的结构表达

在实际使用中，大模型只需围绕 Service、SQL 与数据生成代码，即可完成完整业务逻辑，实现真正意义上的 AI Coding。

后续官方会逐步推出 AI Coding 相关资源，如 skills。

当下需要体验的同学，可以让大模型参考样例代码直接生成业务逻辑。Just Service 之下，已可获得稳定且高质量的生成结果。

## 构建与测试

使用完整 JDK（包含 `javac`）和 Maven，在项目根目录构建并运行全部测试：

```bash
mvn clean install
```

仅验证对象创建与代理相关模块：

```bash
mvn -pl aifei,aifei-enjoy,aifei-proxy -am clean test
```

验证 JDK 8、17、21、25 兼容性时，分别将 `JAVA_HOME` 指向对应 JDK 后运行上述测试命令。测试覆盖 Lambda 与反射两种模式、构造器访问限制、异常传播、类加载器隔离，以及代理行为。JPMS 测试在 JDK 8 上跳过，在 JDK 9 及以上版本检查模块导出与读取关系。

## 更多内容

为尽早发布，当前文档优先覆盖核心理念与快速上手。HIO、AI Coding 实践、完整工程示例等内容将在后续持续补充。

如需提前体验更完整的企业级实现，可订阅官方唯一 VIP 会员：[Aifei VIP 订阅](https://aifei.cn)



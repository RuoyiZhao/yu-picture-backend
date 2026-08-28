# Yu Picture Backend

一个功能完善的图片管理后端系统，支持用户管理、图片上传存储、空间管理、AI图像处理等功能。

## 项目简介

Yu Picture Backend 是基于 Spring Boot 开发的图片管理平台后端服务，提供完整的图片生命周期管理功能，包括上传、存储、搜索、审核、AI处理等。系统支持多级空间管理，满足个人和团队的图片管理需求。

## 技术栈

### 核心框架
- **Spring Boot 2.7.6** - 核心框架
- **Java 8** - 开发语言
- **Maven** - 项目构建工具

### 数据库相关
- **MySQL** - 关系型数据库
- **MyBatis Plus 3.5.9** - ORM框架
- **ShardingSphere 5.2.0** - 分库分表中间件
- **Redis** - 缓存数据库
- **Caffeine 2.9.3** - 本地缓存

### 认证授权
- **Sa-Token 1.39.0** - 权限认证框架
- **Sa-Token Redis Jackson** - Redis集成

### 对象存储
- **腾讯云 COS 5.6.227** - 对象存储服务

### AI服务
- **阿里云 AI** - 图像处理服务（AI扩图等）

### 工具库
- **Hutool 5.8.26** - Java工具类库
- **Jsoup 1.15.3** - HTML解析
- **Lombok** - 代码简化
- **Knife4j 4.4.0** - API文档

### 其他
- **Spring AOP** - 切面编程
- **Commons Pool2** - Redis连接池

## 项目结构

```
yu-picture-backend/
├── src/main/java/com/yupi/yupicturebackend/
│   ├── YuPictureBackendApplication.java    # 启动类
│   ├── annotation/                          # 自定义注解
│   ├── aop/                                 # 切面
│   ├── api/                                 # 外部API调用
│   │   ├── aliyunai/                       # 阿里云AI接口
│   │   └── imagesearch/                    # 图片搜索接口
│   ├── common/                              # 通用类
│   ├── config/                              # 配置类
│   ├── constant/                            # 常量
│   ├── controller/                          # 控制器
│   ├── demos/                               # 示例代码
│   ├── exception/                           # 异常处理
│   ├── manager/                             # 业务管理器
│   │   ├── auth/                           # 认证管理
│   │   ├── sharding/                       # 分库分表
│   │   └── upload/                         # 上传策略
│   ├── mapper/                              # 数据访问层
│   ├── model/                               # 数据模型
│   │   ├── dto/                            # 数据传输对象
│   │   ├── entity/                         # 实体类
│   │   ├── enums/                          # 枚举类
│   │   └── vo/                             # 视图对象
│   ├── service/                             # 服务层
│   └── utils/                               # 工具类
├── src/main/resources/
│   ├── application.yml                      # 配置文件
│   ├── application-prod.yml                 # 生产环境配置
│   ├── biz/                                 # 业务配置
│   ├── generator/                           # 代码生成器配置
│   └── static/                              # 静态资源
├── sql/
│   └── create_table.sql                     # 数据库建表脚本
└── pom.xml                                  # Maven配置文件
```

## 核心功能

### 用户管理
- 用户注册/登录
- 用户信息管理
- 角色权限控制（user/admin）
- 用户头像/简介管理

### 图片管理
- 图片上传（支持多种上传方式）
- 图片信息管理（名称、简介、分类、标签）
- 图片元数据提取（尺寸、格式、大小、主色调）
- 图片搜索（按名称、简介、分类、标签）
- 图片审核机制（待审核/通过/拒绝）
- 图片分页查询
- AI扩图功能（集成阿里云AI）

### 空间管理
- 多级空间支持（普通版/专业版/旗舰版）
- 空间类型（私有/团队）
- 空间配额管理（数量、大小限制）
- 空间成员管理
- 空间权限控制（viewer/editor/admin）
- 空间统计分析

### 文件管理
- 文件上传到腾讯云COS
- 文件下载
- 文件预览
- 支持多种文件格式

### 权限认证
- 基于Sa-Token的认证授权
- 支持空间级别的权限控制
- Redis会话管理
- 自定义权限注解

### 缓存策略
- Redis分布式缓存
- Caffeine本地缓存
- 多级缓存提升性能

## 数据库设计

### 用户表 (user)
- 用户基本信息
- 账号密码
- 用户角色
- 创建/更新时间

### 图片表 (picture)
- 图片基本信息
- 图片元数据（尺寸、格式、大小）
- 分类标签
- 审核状态
- 空间关联

### 空间表 (space)
- 空间基本信息
- 空间级别（普通版/专业版/旗舰版）
- 空间类型（私有/团队）
- 配额管理
- 使用统计

### 空间用户表 (space_user)
- 空间成员关联
- 成员角色（viewer/editor/admin）
- 唯一索引保证用户在同一空间只有一个角色

## 空间级别配置

| 级别 | 名称 | 最大图片数量 | 最大总大小 |
|------|------|-------------|-----------|
| 0 | 普通版 | 100 | 100 MB |
| 1 | 专业版 | 1,000 | 1 GB |
| 2 | 旗舰版 | 10,000 | 10 GB |

## 快速开始

### 环境要求
- JDK 8+
- Maven 3.6+
- MySQL 5.7+
- Redis 3.0+
- 腾讯云COS账号
- 阿里云AI账号（可选，用于AI功能）

### 安装步骤

1. **克隆项目**
```bash
git clone <repository-url>
cd yu-picture-backend
```

2. **配置数据库**
```bash
# 创建数据库
mysql -u root -p
source sql/create_table.sql
```

3. **修改配置文件**
编辑 `src/main/resources/application.yml`，配置以下信息：
- 数据库连接信息
- Redis连接信息
- 腾讯云COS配置
- 阿里云AI配置（可选）

4. **编译项目**
```bash
mvn clean install
```

5. **运行项目**
```bash
mvn spring-boot:run
```

6. **访问API文档**
启动成功后，访问 Knife4j API文档：
```
http://localhost:8080/doc.html
```

## 配置说明

### application.yml 主要配置项

```yaml
# 数据库配置
spring:
  datasource:
    url: jdbc:mysql://localhost:3306/yu_picture
    username: root
    password: your_password

# Redis配置
  redis:
    host: localhost
    port: 6379
    password: your_redis_password

# 腾讯云COS配置
cos:
  client:
    secretId: your_secret_id
    secretKey: your_secret_key
    region: your_region
    bucket: your_bucket

# 阿里云AI配置
aliYunAi:
  apiKey: your_api_key
```

## API接口

### 用户相关
- `POST /user/register` - 用户注册
- `POST /user/login` - 用户登录
- `GET /user/get` - 获取当前用户信息
- `POST /user/update` - 更新用户信息
- `GET /user/search` - 搜索用户

### 图片相关
- `POST /picture/upload` - 上传图片
- `POST /picture/add` - 添加图片
- `GET /picture/get` - 获取图片详情
- `POST /picture/update` - 更新图片信息
- `POST /picture/delete` - 删除图片
- `GET /picture/list/page` - 分页获取图片列表
- `GET /picture/search` - 搜索图片
- `POST /picture/audit` - 审核图片

### 空间相关
- `POST /space/add` - 创建空间
- `GET /space/get` - 获取空间详情
- `POST /space/update` - 更新空间信息
- `POST /space/delete` - 删除空间
- `GET /space/list/page` - 分页获取空间列表
- `POST /space/edit` - 编辑空间

### 文件相关
- `POST /file/upload` - 文件上传
- `GET /file/download` - 文件下载

## 开发指南

### 代码生成
项目集成了代码生成器，位于 `generator/` 目录，可根据数据库表自动生成实体类、Mapper、Service等代码。

### 异常处理
统一异常处理机制，自定义业务异常 `BusinessException`，错误码定义在 `ErrorCode` 中。

### 权限注解
- `@AuthCheck` - 用户认证检查
- `@LoginCheck` - 登录检查
- `@SaSpaceCheckPermission` - 空间权限检查

### 缓存使用
- 使用 `@Cacheable` 注解实现方法缓存
- 支持Redis和Caffeine多级缓存
- 自定义缓存管理器

## 部署说明

### 打包部署
```bash
mvn clean package
java -jar target/yu-picture-backend-0.0.1-SNAPSHOT.jar
```

### Docker部署（可选）
```dockerfile
FROM openjdk:8-jre-alpine
COPY target/yu-picture-backend-0.0.1-SNAPSHOT.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app.jar"]
```

## 注意事项

1. **数据库初始化**：首次运行前需执行 `sql/create_table.sql` 初始化数据库
2. **配置安全**：生产环境请修改默认密码和密钥
3. **COS配置**：确保腾讯云COS存储桶已创建且权限配置正确
4. **Redis配置**：Redis服务需提前启动
5. **AI功能**：如需使用AI扩图功能，需配置阿里云AI的API Key

## 常见问题

### 启动失败
- 检查数据库连接配置是否正确
- 确认Redis服务是否启动
- 检查端口8080是否被占用

### 文件上传失败
- 检查腾讯云COS配置是否正确
- 确认存储桶权限设置
- 检查网络连接

### AI功能不可用
- 确认阿里云AI API Key配置正确
- 检查API调用额度是否充足

## 贡献指南

欢迎提交Issue和Pull Request来帮助改进项目。

## 许可证

本项目采用 MIT 许可证。

## 联系方式

如有问题或建议，请通过以下方式联系：
- 提交Issue
- 发送邮件

---

**注意**：本项目仅供学习和参考使用，请勿用于商业用途。

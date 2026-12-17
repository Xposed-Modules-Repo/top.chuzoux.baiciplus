# 百词斩伪登录 LSP模块

这是一个基于LSPosed/EdXposed的Xposed模块，用于Hook百词斩应用，实现伪登录和自定义用户信息。

## 功能特性

- ✅ 伪登录（无需真实账号）
- ✅ 自定义用户名称
- ✅ 自定义BczID
- ✅ 自定义大学年级（1-4年级）
- ✅ 自定义累计学习单词数
- ✅ 自定义坚持天数
- ✅ 修改学习日历，支持单日、多选和跨月范围
- ✅ 图形化配置界面

### 修改我的日历

在百词斩 7.8.12 的「我的」页面长按设置按钮，选择「修改我的日历」。选择日期后勾选要覆盖的项目，填写完成状态、新学词数、复习词数或学习时长，保存并重新进入学习日历。范围模式依次点选起止日期，可翻月，包含首尾两天。

未勾选的项目保留原值。选择「恢复选中」可移除所选日期的全部自定义内容，也可以「全部恢复」。记录保存在百词斩本机应用数据中，同一安装内共用。修改只影响日历展示，不会生成单词明细列表、提交补签、消耗铜板或改变个人页统计。

## 环境要求

- Android 7.0+ (API 24+)
- LSPosed 或 EdXposed 框架
- 百词斩 v7.8.12

## 安装步骤

### 1. 准备环境

确保你的设备已经安装：
- Magisk（用于安装LSPosed）
- LSPosed 框架

### 2. 编译模块

```bash
# 克隆或下载本项目
cd 百词斩

# 使用Android Studio打开项目并编译
# 或使用命令行编译
./gradlew assembleRelease
```

编译完成后，APK文件位于：
`app/build/outputs/apk/release/app-release.apk`

### 3. 安装和激活

1. 安装编译好的APK
2. 打开LSPosed管理器
3. 进入"模块"页面，启用"百词斩伪登录"模块
4. 进入"作用域"，勾选"百词斩"应用
5. 重启百词斩应用

### 4. 配置模块

1. 打开"百词斩伪登录"应用
2. 开启"启用模块"开关
3. 填写自定义信息：
   - **用户名称**：自定义显示的用户名
   - **BczID**：建议填写8-10位数字
   - **大学几年级**：1-4（对应大一到大四）
   - **累计学习单词数**：自定义累计学习的单词数量
   - **坚持天数**：自定义连续学习天数
4. 点击"保存配置"
5. 重启百词斩应用

## 使用说明

### 配置示例

```
启用模块：✅ 开启
用户名称：学霸小明
BczID：123456789
大学几年级：3
累计学习单词数：5000
坚持天数：365
```

### 注意事项

⚠️ **重要提示**：
- 本模块仅用于学习和研究目的
- 请勿用于任何商业用途或违法行为
- 数据仅在本地修改，不会同步到服务器
- 建议设置合理的数值，避免数据异常

### Hook原理

模块通过Hook以下关键类和方法：

1. **用户信息类** (`com.jiongji.andriod.card.user.UserInfo`)
   - `getUserName()` - 用户名
   - `getBczId()` - 百词斩ID
   - `getGrade()` - 年级信息

2. **登录管理类** (`com.jiongji.andriod.card.login.LoginManager`)
   - `isLogin()` - 登录状态检查
   - `isLoggedIn()` - 登录验证

3. **学习数据类** (`com.jiongji.andriod.card.study.StudyData`)
   - `getTotalWords()` - 累计单词数
   - `getContinueDays()` - 坚持天数
   - `getTotalDays()` - 总学习天数

## 开发说明

### 项目结构

```
百词斩/
├── app/
│   ├── src/
│   │   ├── main/
│   │   │   ├── assets/
│   │   │   │   └── xposed_init          # Xposed入口声明
│   │   │   ├── java/com/example/baicizhan/lsp/
│   │   │   │   ├── XposedInit.kt        # Hook核心逻辑
│   │   │   │   ├── ConfigManager.kt     # 配置管理
│   │   │   │   └── ui/
│   │   │   │       └── MainActivity.kt  # 配置界面
│   │   │   ├── AndroidManifest.xml      # 应用清单
│   │   │   └── res/                     # 资源文件
│   │   └── build.gradle                 # 模块构建配置
│   └── proguard-rules.pro               # 混淆规则
├── build.gradle                         # 项目构建配置
├── settings.gradle                      # 项目设置
└── README.md                            # 本文档
```

### 核心文件说明

#### XposedInit.kt
Xposed模块的入口类，实现`IXposedHookLoadPackage`接口，负责：
- 检测目标应用包名
- 加载配置
- 执行Hook操作

#### ConfigManager.kt
配置管理类，负责：
- 加载和保存配置
- 使用XSharedPreferences实现跨进程配置读取
- 设置文件权限确保Hook进程可读

#### MainActivity.kt
图形化配置界面，提供：
- 开关控制
- 输入框配置
- 配置保存和验证

### 如何修改Hook目标

如果需要适配其他版本的百词斩，需要：

1. 反编译目标APK：
```bash
# 使用jadx反编译
jadx 百词斩_x.x.x.apk
```

2. 查找关键类和方法：
   - 用户信息相关类
   - 登录管理相关类
   - 学习数据相关类

3. 修改`XposedInit.kt`中的类名和方法名：
```kotlin
// 示例：修改类名
val userInfoClass = XposedHelpers.findClass(
    "新的类名路径",  // 修改这里
    lpparam.classLoader
)

// 示例：修改方法名
XposedHelpers.findAndHookMethod(
    userInfoClass,
    "新的方法名",  // 修改这里
    object : XC_MethodHook() {
        // ...
    }
)
```

### 调试方法

1. 查看Xposed日志：
```bash
# LSPosed日志
adb logcat | grep "BaiCiZhanLSP"

# 或在LSPosed管理器中查看模块日志
```

2. 常见问题排查：
   - Hook不生效：检查LSPosed是否正确激活模块
   - 配置不生效：检查配置文件权限和XSharedPreferences
   - 应用闪退：检查Hook的类名和方法名是否正确

## 技术栈

- **语言**：Kotlin
- **框架**：Xposed Framework
- **依赖**：
  - Xposed API 82
  - Android SDK 34
  - Kotlin 1.9.20

## 更新日志

### v1.0 (2026-06-24)
- ✨ 初始版本发布
- ✅ 支持伪登录功能
- ✅ 支持自定义用户信息
- ✅ 支持自定义学习数据
- ✅ 提供图形化配置界面

## 许可证

本项目基于 [GPL-3.0](LICENSE) 协议开源。

    BaiCiPLUS - 百词斩伪登录 LSPosed/Xposed 模块
    Copyright (C) 2026  chuzouX

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>.

任何使用、修改、分发本项目的行为均须遵守 GPL-3.0 协议：衍生作品必须以相同协议开源并附带源码。本项目仅供学习和研究使用，请勿用于非法用途。

## 免责声明

- 本项目仅供学习交流使用
- 使用本模块造成的任何后果由使用者自行承担
- 作者不对使用本模块产生的任何问题负责
- 请尊重原应用开发者的劳动成果

## 联系方式

如有问题或建议，请提交Issue。

---

**⚠️ 请合理使用，尊重知识产权！**

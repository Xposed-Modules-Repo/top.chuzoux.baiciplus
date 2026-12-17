# BaiCiPLUS

一个基于 LSPosed / Xposed 的百词斩增强模块，支持在百词斩应用内自定义个人资料、学习数据、铜板显示、学习日历记录以及禁用更新提示（适配百词斩 v7.8.12）。

## 效果截图

| 个人主页效果 | 应用内配置弹窗 |
| :---: | :---: |
| <img src="docs/screenshots/profile.jpg" width="260" alt="个人主页效果" /> | <img src="docs/screenshots/config.png" width="260" alt="应用内配置弹窗" /> |

| 修改我的日历 | 学习日历与单词列表效果 |
| :---: | :---: |
| <img src="docs/screenshots/calendar_editor.png" width="260" alt="修改我的日历" /> | <img src="docs/screenshots/calendar_result.png" width="260" alt="学习日历与单词列表效果" /> |

## 功能特性

- ✅ **自定义个人资料**：自定义头像、用户名称、BczID、年级
- ✅ **自定义学习数据**：自定义累计学习单词数、坚持天数、铜板数量（仅本地显示）
- ✅ **修改我的日历**：支持单日、多选、跨月范围修改学习计划完成状态、新学词数、复习词数与学习时长
- ✅ **每日单词列表展示**：内置 250+ 个 A–Z 英语四级常用词，按设置的新学词数随机生成对应数量的单词列表，消除「无学习记录」提示
- ✅ **禁用应用更新**：阻止百词斩的新版本提示与更新包下载
- ✅ **应用内配置入口**：在百词斩「我」页面长按右上角设置图标即可打开配置弹窗
- ✅ **LSPosed 推荐作用域**：已声明百词斩（`com.jiongji.andriod.card`）为推荐作用域应用

### 修改我的日历

在百词斩 7.8.12 的「我」页面长按右上角设置按钮，点击「修改我的日历」：
- 支持 **单日 / 多选 / 范围** 三种日期选择模式（范围模式依次点选起止日期，可跨月，包含首尾两天）。
- 勾选需要覆盖的项目，填写学习计划完成状态、新学词数、复习词数或学习时长，保存后重新进入学习日历即可生效。
- 填写「新学」词数（> 0）后，进入学习日历对应日期会自动从内置四级词库中按日期随机抽取对应数量的单词展示在下方列表中。
- 未勾选的项目保留原值；支持「恢复选中」与「全部恢复」。
- 所有修改仅保存在本机，不提交补签、不消耗铜板，也不会同步至服务器。

## 环境要求

- Android 7.0+ (API 24+)
- LSPosed / EdXposed / LSPatch 框架
- 百词斩 v7.8.12

## 安装与使用

### 1. 安装和激活

1. 从 [Releases](https://github.com/chuzouX/BaiCiPLUS/releases) 下载并安装最新 APK
2. 打开 LSPosed 管理器，启用 **BaiCiPLUS** 模块
3. 在作用域中勾选推荐应用 **百词斩**（`com.jiongji.andriod.card`）
4. 强制停止并重新启动百词斩

### 2. 打开配置

1. 打开百词斩，进入底部「我」页面
2. **长按右上角设置（齿轮）按钮**，弹出 **BaiCiPLUS 配置** 窗口
3. 按需修改头像、名称、BczID、年级、单词数、坚持天数、铜板或「修改我的日历」
4. 点击「保存」，重新进入个人主页或学习日历即可生效

## 从源码编译

```bash
git clone https://github.com/chuzouX/BaiCiPLUS.git
cd BaiCiPLUS
./gradlew assembleDebug
```

编译产物位于 `app/build/outputs/apk/debug/app-debug.apk`。

## 更新日志

### v2.0
- ✨ 新增「修改我的日历」功能（单日 / 多选 / 跨月范围）
- ✨ 内置 250+ 个 A–Z 英语四级单词，按新学词数在学习日历中随机展示单词列表
- 🐛 修复弹窗在宿主应用中向右溢出屏幕及模式切换栏不可见的布局问题
- 🔧 配置百词斩为 LSPosed 作用域推荐应用
- 🎨 更换全新自适应应用图标
- ❤️ 在软件主页添加微信 / 支付宝捐赠二维码

### v1.0 (2026-06-24)
- ✨ 初始版本发布，支持自定义用户信息、学习数据与图形化配置界面

## 许可证

本项目基于 [GPL-3.0](LICENSE) 协议开源。

    BaiCiPLUS - 百词斩增强 LSPosed/Xposed 模块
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

## 免责声明

- 本项目仅供学习交流与技术研究使用，请勿用于任何商业用途或违法行为
- 所有修改仅作用于本地客户端显示，不会改变或同步服务器真实数据
- 使用本模块造成的任何后果由使用者自行承担，请尊重原应用开发者的劳动成果

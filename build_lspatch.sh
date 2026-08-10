#!/bin/bash

# BaiCiPLUS LSPatch Release 构建脚本
# 此脚本用于准备发布用的 LSPatch 嵌入版本

set -e

echo "=========================================="
echo "  BaiCiPLUS LSPatch Release 构建工具"
echo "=========================================="
echo ""

# 颜色定义
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
NC='\033[0m' # No Color

# 检查 xposed_init 文件
echo -e "${YELLOW}[1/5] 检查 xposed_init 配置...${NC}"
XPOSED_INIT="app/src/main/assets/xposed_init"
if [ ! -f "$XPOSED_INIT" ]; then
    echo -e "${RED}错误: xposed_init 文件不存在${NC}"
    exit 1
fi

EXPECTED_CONTENT="com.chuzoux.baiciplus.XposedInit"
ACTUAL_CONTENT=$(cat "$XPOSED_INIT" | tr -d '\r\n')

if [ "$ACTUAL_CONTENT" != "$EXPECTED_CONTENT" ]; then
    echo -e "${RED}错误: xposed_init 内容不正确${NC}"
    echo "期望: $EXPECTED_CONTENT"
    echo "实际: $ACTUAL_CONTENT"
    exit 1
fi
echo -e "${GREEN}✓ xposed_init 配置正确${NC}"

# 检查 Gradle 配置
echo -e "${YELLOW}[2/5] 检查 Gradle 依赖配置...${NC}"
BUILD_GRADLE="app/build.gradle"
if grep -q "implementation.*xposed.*api" "$BUILD_GRADLE"; then
    echo -e "${RED}错误: Xposed API 使用了 implementation，必须改为 compileOnly${NC}"
    echo "请修改 app/build.gradle 中的依赖配置"
    exit 1
fi

if ! grep -q "compileOnly.*xposed.*api" "$BUILD_GRADLE"; then
    echo -e "${RED}错误: 未找到 Xposed API 依赖${NC}"
    exit 1
fi
echo -e "${GREEN}✓ Gradle 配置正确${NC}"

# 检查混淆规则
echo -e "${YELLOW}[3/5] 检查混淆规则...${NC}"
PROGUARD_RULES="app/proguard-rules.pro"
if ! grep -q "com.chuzoux.baiciplus.XposedInit" "$PROGUARD_RULES"; then
    echo -e "${RED}警告: proguard-rules.pro 中未找到 XposedInit keep 规则${NC}"
    echo "建议添加: -keep class com.chuzoux.baiciplus.XposedInit { *; }"
fi
echo -e "${GREEN}✓ 混淆规则检查完成${NC}"

# 清理旧构建
echo -e "${YELLOW}[4/5] 清理旧构建...${NC}"
if [ -d "app/build" ]; then
    rm -rf app/build
    echo "已清理 app/build 目录"
fi
./gradlew clean
echo -e "${GREEN}✓ 清理完成${NC}"

# 构建 Release APK
echo -e "${YELLOW}[5/5] 构建 Release APK...${NC}"
./gradlew assembleRelease

# 检查构建结果
RELEASE_APK="app/build/outputs/apk/release/app-release.apk"
if [ ! -f "$RELEASE_APK" ]; then
    echo -e "${RED}错误: 构建失败，未找到 APK 文件${NC}"
    exit 1
fi

APK_SIZE=$(du -h "$RELEASE_APK" | cut -f1)
echo -e "${GREEN}✓ 构建成功${NC}"
echo ""
echo "=========================================="
echo -e "${GREEN}构建完成！${NC}"
echo "=========================================="
echo ""
echo "输出文件: $RELEASE_APK"
echo "文件大小: $APK_SIZE"
echo ""
echo "下一步操作："
echo "1. 使用 LSPatch Manager 打开修补工具"
echo "2. 选择百词斩 v7.8.12 原始 APK"
echo "3. 选择嵌入模块模式（Embedded modules）"
echo "4. 添加模块: $RELEASE_APK"
echo "5. 开始修补并等待完成"
echo ""
echo "详细说明请参考: LSPATCH_GUIDE.md"
echo ""

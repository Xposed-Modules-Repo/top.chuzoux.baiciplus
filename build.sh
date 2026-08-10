#!/bin/bash

# 百词斩LSP模块构建脚本

echo "=========================================="
echo "  百词斩LSP模块 - 自动构建脚本"
echo "=========================================="
echo ""

# 检查gradlew是否存在
if [ ! -f "./gradlew" ]; then
    echo "❌ 错误：未找到gradlew"
    echo "请在项目根目录运行此脚本"
    exit 1
fi

# 添加执行权限
chmod +x ./gradlew

echo "🔧 开始构建..."
echo ""

# 清理旧的构建文件
echo "[1/4] 清理旧构建..."
./gradlew clean
if [ $? -ne 0 ]; then
    echo "❌ 清理失败"
    exit 1
fi

echo "✅ 清理完成"
echo ""

# 构建Debug版本
echo "[2/4] 构建Debug版本..."
./gradlew assembleDebug
if [ $? -ne 0 ]; then
    echo "❌ Debug构建失败"
    exit 1
fi

echo "✅ Debug版本构建完成"
echo ""

# 构建Release版本
echo "[3/4] 构建Release版本..."
./gradlew assembleRelease
if [ $? -ne 0 ]; then
    echo "❌ Release构建失败"
    exit 1
fi

echo "✅ Release版本构建完成"
echo ""

# 显示输出文件
echo "[4/4] 构建完成！"
echo ""
echo "📦 输出文件："
echo ""
echo "  Debug版本:"
echo "  app/build/outputs/apk/debug/app-debug.apk"
echo ""
echo "  Release版本:"
echo "  app/build/outputs/apk/release/app-release.apk"
echo ""

# 询问是否安装
read -p "是否安装到设备？(y/n): " INSTALL
if [ "$INSTALL" = "y" ] || [ "$INSTALL" = "Y" ]; then
    echo ""
    echo "📱 正在安装Release版本..."
    adb install -r app/build/outputs/apk/release/app-release.apk
    if [ $? -eq 0 ]; then
        echo "✅ 安装成功！"
        echo ""
        echo "💡 后续步骤："
        echo "  1. 打开LSPosed管理器"
        echo "  2. 启用'百词斩伪登录'模块"
        echo "  3. 选择作用域'百词斩'"
        echo "  4. 打开'百词斩伪登录'配置应用"
        echo "  5. 填写配置并保存"
        echo "  6. 重启百词斩应用"
    else
        echo "❌ 安装失败"
        echo ""
        echo "请检查："
        echo "  - 设备是否已连接"
        echo "  - USB调试是否开启"
        echo "  - 是否允许安装未知来源应用"
    fi
fi

echo ""

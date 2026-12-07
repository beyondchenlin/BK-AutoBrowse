# BK 智能浏览助手（开发预览版）

> **最新需求基线 2.0：** 正式选型改为 ClipPilot（视频浏览助手）。查看[完整产品需求](docs/prd/PRD-v2.0.md)和[双轮审查](docs/prd/REVIEW-v2.0.md)。新底座尚未迁移，以下为当前实际运行的 0.1.1 历史代码说明，不作为新版技术选型依据。

当前源码由 [AutoSlide](https://github.com/tianxing-ovo/AutoSlide) 派生。现有代码保持 Apache-2.0（阿帕奇二点零开源许可证）与原作者署名；新上游的公开再分发范围及许可将在迁移前单独核实。

**新特性（0.1.1）**：用户主动限定抖音、快手、微信视频号、小红书四个平台的浏览范围；每条停留至少 10 秒，单次最多 30 分钟或 100 次手势尝试；限定模式只允许向上翻页；微信视频号采用保守的前台页面控件检查，无法确认时停止。

**当前边界**：仅完成第一阶段的包名范围控制与基础微信页面保护，没有自动多平台切换、用户兴趣识别或经真机验收的四平台视频页规则。不会自动点赞、评论、关注、私信，也不承诺防封或提升账号权重。

**安装和测试**：使用本仓库开发分支自动构建的调试安装包。进入设置选“浏览范围”→勾选平台→点击“启用限定”→手动进入视频页→展开悬浮面板→点击**下箭头**执行向上翻页；需要停止可点音量键或息屏。

**研发资料**：[源码调研](docs/SOURCE_RESEARCH.md) · [真机验收矩阵](docs/ACCEPTANCE.md)

---

# 安卓自动滑动器APP [AutoSlide]

[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](https://opensource.org/licenses/Apache-2.0)
[![Version](https://img.shields.io/github/v/release/tianxing-ovo/AutoSlide?label=Version)](https://github.com/tianxing-ovo/AutoSlide/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/tianxing-ovo/AutoSlide/total?cacheSeconds=86400)](https://github.com/tianxing-ovo/AutoSlide/releases)
[![Latest Downloads](https://img.shields.io/github/downloads/tianxing-ovo/AutoSlide/latest/total?cacheSeconds=86400)](https://github.com/tianxing-ovo/AutoSlide/releases/latest)

[简体中文](README.md) | [English](README.en.md)

一款适用于自动化测试与内容浏览的安卓自动滑动工具

## 功能特性

- **停顿模式**：提供⌈不停顿/固定时间/随机时间⌋三种停顿模式
- **滑动速度**：提供多档速度并按平滑曲线控制手势时长
- **滑动方向**：支持上下左右四个方向
- **自定义轨迹**：长按方向按钮录制对应方向的滑动路径并在自动滑动时回放
- **底板透明度**：支持悬浮窗底板透明度无极调节与实时预览
- **悬浮窗控制**：通过悬浮球启停滑动并在运行时自动收缩面板
- **通知栏磁贴**：通过系统快捷设置一键开关悬浮窗服务
- **安全停止**：支持音量键强停与息屏自动停止
- **权限管理**：支持⌈手动开启/Shizuku/ADB⌋三种方式开启无障碍服务

## 截图展示

![](assets/screenshot.png)

## 快速开始

### 前提条件

- Android 8.0 及以上版本

### 安装步骤

1. 从[发布页面](https://github.com/tianxing-ovo/AutoSlide/releases/)下载最新的APK文件
2. 打开下载的APK文件并按照屏幕上的指示安装应用程序
3. 启动应用并授予必要的权限以确保其正常运行

## 贡献代码

欢迎提交 Issue 与 Pull Request

## 许可证

本项目采用 [Apache License 2.0](LICENSE)

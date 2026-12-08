# BK 智能浏览助手（0.2.21-dev 内部开发版）

本地工程基于 ClipPilot（视频浏览助手）原生安卓架构。首期平台为抖音、快手、哔哩哔哩、小红书；浏览模块的视频号适配延至后续阶段。0.2.21-dev完成四路自有测试流、独立配额、内容定向、评论辅助和系统栏回归；最终复核157项安卓单元测试、静态检查、代码规范检查和调试构建通过。真实平台规则与实体手机仍未验收，正式产品真实平台自动执行保持关闭。

- 上游：https://github.com/QianqianTech/ClipPilot
- 固定源码提交：fbb31fb4ec7951dcc2a7df2a524d3f8795c20fb9
- 兼容性修复基线：4a457d804b25d5b526535493daace9ea1149a066
- [当前需求基线2.1](docs/prd/PRD-v2.1.md)
- [2.1范围审查](docs/prd/REVIEW-v2.1.md)
- [0.2.5界面实施及验收](docs/prd/IMPLEMENTATION-0.2.5-preview.md)
- [0.2.6中文与交互可靠性验收](docs/prd/IMPLEMENTATION-0.2.6-preview.md)
- [0.2.7独立本地研究计划验收](docs/prd/IMPLEMENTATION-0.2.7-preview.md)
- [0.2.21-dev内部研发实施与最终复核](docs/prd/IMPLEMENTATION-0.2.21-dev.md)
- [历次实施与验收报告索引](docs/prd/README.md)
- [原始上游说明](docs/upstream-clippilot/README.md)
- [许可状态](LICENSE-STATUS.md)
- [历史底座资料](docs/legacy-autoslide/README-HISTORY.md)

新版统一固定底部导航、平台入口、任务配置、记录及进度、单次只读页面核对、草稿与设置。保留原有明确授权、停止、内容绑定、复制审核和人工发布流程；诊断信息移入详情。二期飞书排期与四平台视频发布仅为规划，不在首期界面增加占位，不实施发布执行链路。

调试包名 com.bk.autobrowse.debug；公开再分发许可范围待核实。当前本地提交为65cfcb4，标签v0.2.21-dev.1仅存在本地，未推送公开远端；本版不是正式发行版。

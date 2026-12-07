# BK 智能浏览助手（0.2.4 开发预览）

本地工程基于 ClipPilot（视频浏览助手）原生安卓架构。当前首期平台为抖音、快手、哔哩哔哩（B站）、小红书；视频号延至二期或三期。新版已完成范围调整、113项安卓单元测试、9项离线证据审查测试及构建；真实平台规则未验收，自动执行关闭。

- 上游：https://github.com/QianqianTech/ClipPilot
- 固定源码提交：fbb31fb4ec7951dcc2a7df2a524d3f8795c20fb9
- 兼容性修复基线：4a457d804b25d5b526535493daace9ea1149a066
- [当前需求基线2.1](docs/prd/PRD-v2.1.md)
- [2.1范围审查](docs/prd/REVIEW-v2.1.md)
- [历次实施与验收报告索引](docs/prd/README.md)
- [原始上游说明](docs/upstream-clippilot/README.md)
- [许可状态](LICENSE-STATUS.md)
- [历史底座资料](docs/legacy-autoslide/README-HISTORY.md)

0.2.4统一首期应用入口、分享来源提示、只读检查范围和证据审核，排除已推迟的微信平台。现有单次只读页面候选、非视频拦截、明确状态提示、单条分享文本或笔记的草稿生成及人工确认复制能力保留。实际发布由本人在目标平台操作。真实平台适配和正式签名仍待验收。

调试包名 com.bk.autobrowse.debug；公开再分发许可范围待核实。新源码仅本地提交，未推送；本版不是正式发行版。
